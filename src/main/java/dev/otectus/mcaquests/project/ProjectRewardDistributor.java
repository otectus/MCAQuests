package dev.otectus.mcaquests.project;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.project.state.BankedReward;
import dev.otectus.mcaquests.project.state.PendingReward;
import dev.otectus.mcaquests.project.state.ProjectSavedData;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.reputation.ReputationService;
import dev.otectus.mcaquests.quest.reward.HeartsReward;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import dev.otectus.mcaquests.quest.reward.HeartsWithParticipantsReward;
import dev.otectus.mcaquests.quest.reward.HeartsWithSponsorReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.UnlockReward;
import dev.otectus.mcaquests.quest.reward.VillageReputationReward;
import dev.otectus.mcaquests.quest.title.TitleService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Distributes a completed phase's rewards to the right recipients (spec 0.4.0). Reuses the existing
 * {@link QuestReward} types via {@code grant(player, sponsor)} for normal rewards, and special-cases the
 * project rewards that need scope/participant context. Online players are paid immediately; offline
 * players have rewards queued with their original instance context for login; unloaded villagers have hearts
 * queued via MCA. Called exactly once per phase (guarded by {@code ProjectState.tryMarkPhaseDistributed}).
 */
public final class ProjectRewardDistributor {

    private ProjectRewardDistributor() {
    }

    /**
     * What one attempt at a player-targeted reward achieved, so the caller can decide whether the owed
     * entry may be dropped, retried, or has to be held for an operator.
     *
     * <p>The distinction that matters is whether the reward's own grant callback ran. Everything before
     * it — resolving the definition, the instance, the anchor dimension, a target villager — can be
     * retried safely; once the callback has thrown we do not know how much of the reward it already
     * paid, and retrying could pay it twice.
     */
    public enum DeliveryOutcome {
        /** Paid, or deliberately not payable (config disabled): nothing is owed any more. */
        DELIVERED,
        /**
         * Nothing was attempted and nothing failed — the reward is simply not deliverable yet, like a
         * banked claim with no village in range. Retried freely, and never counted as an attempt.
         * {@code grantPlayerReward} never returns this.
         */
        DEFERRED,
        /** Failed before any reward side effect. Safe to retry, up to the caller's cap. */
        FAILED_UNAPPLIED,
        /** The grant callback threw; it may have paid part of the reward. Never retried automatically. */
        FAILED_UNKNOWN
    }

    public static void distribute(MinecraftServer server, ServerLevel level, ProjectSavedData data,
                                  ProjectState state, ProjectDefinition def, int phaseIndex) {
        ProjectPhase phase = def.phase(phaseIndex);
        List<SharedReward> rewards = phase.rewards();
        Entity sponsor = ProjectManager.resolveSponsor(server, state);
        Set<UUID> phaseContributors = state.currentPhaseContributors();
        UUID top = topContributor(state);

        for (int ri = 0; ri < rewards.size(); ri++) {
            SharedReward shared = rewards.get(ri);
            QuestReward reward = shared.reward();

            if (reward instanceof UnlockReward unlock) {
                ProjectManager.seedFollowUp(server, level, data, state, unlock.target());
                continue;
            }
            if (reward instanceof VillageReputationReward rep) {
                // The legacy shared reward, reinterpreted per §29.4: `sponsor_village` used to mean
                // "add this to the village's one number", which under per-player standing can only
                // sensibly mean "credit everyone who helped". Other shared targets keep their own
                // recipient sets, which is why the target is consulted rather than assumed.
                var outcome = dev.otectus.mcaquests.quest.reputation.ReputationOutcome
                        .ofShorthand(rep.amount())
                        .withDefaultRecipients(recipientsKindFor(shared.target()))
                        .withDefaultIncident(dev.otectus.mcaquests.quest.reputation
                                .QuestReputationBlock.Incidents.PROJECT_PHASE_COMPLETED);
                Collection<UUID> recipients = shared.target() == SharedRewardTarget.SPONSOR_VILLAGE
                        ? state.participants() : recipientsFor(shared.target(), state, phaseContributors, top);
                ProjectReputation.applyTo(server, level, state, def, outcome, "reward:" + ri,
                        phaseIndex, recipients);
                continue;
            }

            // Roll and resolve a randomized reward once, here, before any recipient is paid, so everyone who
            // helped — including anyone offline who collects it later — receives the same item and amount.
            if (reward instanceof CurrencyReward currency) {
                CurrencyReward.FrozenCurrency frozen = currency.freeze(level.getRandom());
                state.freezeCurrencyReward(phaseIndex, ri, frozen.amount(), frozen.itemId());
            }

            Collection<UUID> recipients = recipientsFor(shared.target(), state, phaseContributors, top);
            if (canQueueOffline(reward)) {
                // Before any entry is queued, so the instance snapshot each one carries has it too.
                recordRewardFingerprint(state, phaseIndex, ri, reward);
            }
            for (UUID pid : recipients) {
                ServerPlayer player = server.getPlayerList().getPlayer(pid);
                if (player != null) {
                    grantPlayerReward(level, state, player, reward, sponsor,
                            state.frozenReward(phaseIndex, ri), state.frozenRewardItem(phaseIndex, ri));
                } else if (canQueueOffline(reward)) {
                    data.addPending(pid, PendingReward.ofPhase(state, phaseIndex, ri));
                }
            }
        }
    }

    /**
     * Maps a shared-reward target onto a reputation recipient set (§29.4).
     *
     * <p>{@code sponsor_village} is the interesting case. Under the old shared score it meant "add
     * this to the village's single number", which per-player standing simply cannot express. §29.4
     * directs it to be read as "everyone who took part", which is the closest thing to what the
     * author meant, and warns once so they can state it explicitly.
     */
    private static dev.otectus.mcaquests.quest.reputation.ReputationOutcome.Recipients recipientsKindFor(
            SharedRewardTarget target) {
        return switch (target) {
            case CONTRIBUTORS, TOP_CONTRIBUTOR ->
                    dev.otectus.mcaquests.quest.reputation.ReputationOutcome.Recipients.PHASE_CONTRIBUTORS;
            case ALL_PARTICIPANTS ->
                    dev.otectus.mcaquests.quest.reputation.ReputationOutcome.Recipients.ALL_PARTICIPANTS;
            case SPONSOR_VILLAGE -> {
                if (!sponsorVillageWarned) {
                    sponsorVillageWarned = true;
                    dev.otectus.mcaquests.McaQuests.LOGGER.warn(
                            "[MCA: Quests] a project reward targets 'sponsor_village' with "
                            + "village_reputation. Village standing is per player from 1.1.0, so it is "
                            + "credited to every participant instead. State an explicit \"recipients\" "
                            + "in the project's reputation block to be unambiguous.");
                }
                yield dev.otectus.mcaquests.quest.reputation.ReputationOutcome.Recipients.ALL_PARTICIPANTS;
            }
        };
    }

    /** One warning per session is enough to be useful without being noise. */
    private static boolean sponsorVillageWarned;

    private static final int VILLAGE_RESOLUTION_RADIUS = 128; // matches mcaquests:village_reputation §16.1
    private static final double VILLAGER_RESOLUTION_RADIUS = 16; // matches mcaquests:hearts §16.2

    /**
     * Retries a banked FTB-claim reward (spec 1.0.0 §16, task M3.1) against the player's current
     * surroundings — called from {@code ProjectManager.deliverPending} on login and once per in-game day
     * while online. Returns {@code true} once a target resolved and the reward was delivered (safe to
     * drop from the pending list); {@code false} if it is still undeliverable (stays banked, retried
     * again next time). Fail-safe per §10.2: any {@link Throwable} is logged at DEBUG and degrades to
     * the documented default ({@code false} — "still banked"), so a failure here can never escape into
     * the caller's login/tick path.
     */
    public static boolean attemptBankedDelivery(MinecraftServer server, ServerLevel level, ServerPlayer player,
                                                BankedReward reward) {
        try {
            return switch (reward.type()) {
                case REPUTATION -> deliverBankedReputation(server, level, player, reward);
                case HEARTS -> deliverBankedHearts(level, player, reward);
                case TITLE -> deliverBankedTitle(level, player, reward);
            };
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] banked {} delivery failed for {}; staying banked",
                    reward.type(), player.getGameProfile().getName(), t);
            return false;
        }
    }

    private static boolean deliverBankedReputation(MinecraftServer server, ServerLevel level, ServerPlayer player,
                                                   BankedReward reward) {
        OptionalInt villageId = McaCompat.findNearestVillageId(level, player.blockPosition(), VILLAGE_RESOLUTION_RADIUS);
        if (villageId.isEmpty()) {
            return false;
        }
        dev.otectus.mcaquests.quest.reputation.QuestReputation.award(
                dev.otectus.mcaquests.compat.ReputationAward.builder(server, player.getUUID(),
                                level.dimension().location(), villageId.getAsInt(),
                                dev.otectus.mcaquests.quest.reputation.QuestReputation.SOURCE)
                        .delta(reward.amount()).build());
        return true;
    }

    /**
     * Re-derives the multiplier/clamp at delivery time (task M3.2 finding: the configured
     * {@code heartsRewardMultiplier}/min/max clamp lives in {@link HeartsReward#effectiveAmount()}, not
     * in {@link McaCompat#addHearts}) rather than banking the already-clamped value, so a config change
     * between claim and delivery is honoured exactly like every other hearts path.
     */
    private static boolean deliverBankedHearts(ServerLevel level, ServerPlayer player, BankedReward reward) {
        int amount = new HeartsReward(reward.amount()).effectiveAmount();
        return switch (reward.target()) {
            case "SPOUSE" -> deliverSpouseHearts(player, amount);
            case "VILLAGE_RESIDENTS" -> deliverVillageResidentHearts(level, player, amount);
            default -> deliverNearestVillagerHearts(player, amount); // NEAREST_VILLAGER + unknown fallback
        };
    }

    /** Filter spouses before choosing the nearest candidate, so another friend cannot block delivery. */
    private static boolean deliverSpouseHearts(ServerPlayer player, int amount) {
        Optional<Entity> candidate = McaCompat.nearestSpouseWithin(player, VILLAGER_RESOLUTION_RADIUS);
        if (candidate.isEmpty()) {
            return false;
        }
        McaCompat.addHearts(player, candidate.get(), amount);
        return true;
    }

    /**
     * Genuinely nearest-by-distance among <em>adult</em> MCA villagers (spec §16.2: "nearest loaded adult
     * MCA villager"), via {@link McaCompat#nearestAdultVillagerWithin} (task M3.2) — aligned with the
     * {@code mcaquests:hearts} reward's own {@code NEAREST_VILLAGER} claim path so claim-now and
     * deliver-later agree on what "nearest" means.
     */
    private static boolean deliverNearestVillagerHearts(ServerPlayer player, int amount) {
        Optional<Entity> candidate = McaCompat.nearestAdultVillagerWithin(player, VILLAGER_RESOLUTION_RADIUS);
        if (candidate.isEmpty()) {
            return false;
        }
        McaCompat.addHearts(player, candidate.get(), amount);
        return true;
    }

    /** Mirrors {@link #grantParticipantHearts}'s live-then-push pattern for every resident of the nearest village. */
    private static boolean deliverVillageResidentHearts(ServerLevel level, ServerPlayer player, int amount) {
        OptionalInt villageId = McaCompat.findNearestVillageId(level, player.blockPosition(), VILLAGE_RESOLUTION_RADIUS);
        if (villageId.isEmpty()) {
            return false;
        }
        int id = villageId.getAsInt();
        for (UUID residentUuid : McaCompat.villageResidentUuids(level, id)) {
            McaCompat.awardHearts(level, residentUuid, player, amount);
        }
        return true;
    }

    private static boolean deliverBankedTitle(ServerLevel level, ServerPlayer player, BankedReward reward) {
        if (!"VILLAGE".equals(reward.titleScope())) {
            TitleService.grantGlobal(player, reward.titleId());
            return true;
        }
        OptionalInt villageId = McaCompat.findNearestVillageId(level, player.blockPosition(), VILLAGE_RESOLUTION_RADIUS);
        if (villageId.isEmpty()) {
            return false;
        }
        TitleService.grantVillage(player, villageId.getAsInt(), reward.titleId());
        return true;
    }

    /**
     * Grants the {@code rewardIndex} reward of {@code phase} to a returning player (login delivery).
     * Every way this can fail short of the grant callback itself is a pre-flight failure the caller may
     * retry later — a phase index that no longer exists after a datapack edit, or an anchor dimension
     * that a removed mod took with it, can both come back.
     */
    public static DeliveryOutcome grantPending(ServerLevel level, ProjectState state, ServerPlayer player,
                                               ProjectDefinition def, int phase, int rewardIndex) {
        if (phase < 0 || phase >= def.phaseCount()) {
            return DeliveryOutcome.FAILED_UNAPPLIED;
        }
        List<SharedReward> rewards = def.phase(phase).rewards();
        if (rewardIndex < 0 || rewardIndex >= rewards.size()) {
            return DeliveryOutcome.FAILED_UNAPPLIED;
        }
        ServerLevel anchorLevel = player.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, state.anchorDimension()));
        if (anchorLevel == null) {
            McaQuests.LOGGER.warn("[MCA: Quests] pending project reward dimension is unavailable: {}",
                    state.anchorDimension());
            return DeliveryOutcome.FAILED_UNAPPLIED;
        }
        QuestReward reward = rewards.get(rewardIndex).reward();
        if (rewardChangedSinceOwed(state, phase, rewardIndex, reward)) {
            // A datapack edit changed this reward row after it was owed (1.7.0). Paying the new row would
            // pay something nobody earned, so it is held for an operator instead of retried.
            McaQuests.LOGGER.warn("[MCA: Quests] owed reward {} of phase {} of '{}' changed since it was owed; "
                    + "held for an operator", rewardIndex, phase, state.projectId());
            return DeliveryOutcome.FAILED_UNKNOWN;
        }
        Entity sponsor = ProjectManager.resolveSponsor(player.getServer(), state);
        // Reads the amount and item frozen when the phase was distributed, so a player who was offline
        // then is paid exactly what everyone else was — never a fresh roll or switched currency on login.
        return grantPlayerReward(anchorLevel, state, player, reward, sponsor,
                state.frozenReward(phase, rewardIndex), state.frozenRewardItem(phase, rewardIndex));
    }

    private static final String K_REWARD_FINGERPRINTS = "reward_fp";

    /** Remembers what an owed reward row was, so a later edit to it is not paid in its place (1.7.0). */
    static void recordRewardFingerprint(ProjectState state, int phase, int rewardIndex, QuestReward reward) {
        dev.otectus.mcaquests.quest.DefinitionFingerprint.of(dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward)
                .ifPresent(fp -> {
                    net.minecraft.nbt.CompoundTag recorded = state.extra().getCompound(K_REWARD_FINGERPRINTS);
                    recorded.putString(phase + ":" + rewardIndex, fp);
                    state.extra().put(K_REWARD_FINGERPRINTS, recorded);
                });
    }

    /** True only when both sides have a fingerprint and they differ; an unrecorded row is paid as before. */
    static boolean rewardChangedSinceOwed(ProjectState state, int phase, int rewardIndex, QuestReward reward) {
        String recorded = state.extra().getCompound(K_REWARD_FINGERPRINTS).getString(phase + ":" + rewardIndex);
        if (recorded.isEmpty()) {
            return false;
        }
        return dev.otectus.mcaquests.quest.DefinitionFingerprint.of(dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward)
                .map(now -> !now.equals(recorded)).orElse(false);
    }

    private static Collection<UUID> recipientsFor(SharedRewardTarget target, ProjectState state,
                                                  Set<UUID> phaseContributors, @Nullable UUID top) {
        return switch (target) {
            case CONTRIBUTORS -> phaseContributors;
            case ALL_PARTICIPANTS -> state.participants();
            case TOP_CONTRIBUTOR -> top == null ? List.of() : List.of(top);
            case SPONSOR_VILLAGE -> List.of(); // village-level rewards (reputation) handled above
        };
    }

    private static DeliveryOutcome grantPlayerReward(ServerLevel level, ProjectState state, ServerPlayer player,
                                                     QuestReward reward, @Nullable Entity sponsor,
                                                     OptionalInt frozenAmount, Optional<String> frozenItem) {
        try {
            grantPlayerRewardUnchecked(level, state, player, reward, sponsor, frozenAmount, frozenItem);
            return DeliveryOutcome.DELIVERED;
        } catch (Exception | LinkageError failure) {
            McaQuests.LOGGER.error("[MCA: Quests] project '{}' reward {} failed for {}; continuing distribution",
                    state.projectId(), reward.getClass().getSimpleName(), player.getUUID(), failure);
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mcaquests.reward.failed",
                    net.minecraft.network.chat.Component.literal(reward.getClass().getSimpleName())));
            // The grant may have paid part of itself before throwing, so this is never retried blindly.
            return DeliveryOutcome.FAILED_UNKNOWN;
        }
    }

    private static void grantPlayerRewardUnchecked(ServerLevel level, ProjectState state, ServerPlayer player,
                                                   QuestReward reward, @Nullable Entity sponsor,
                                                   OptionalInt frozenAmount, Optional<String> frozenItem) {
        if (!rewardEnabled(reward)) {
            return;
        }
        if (reward instanceof HeartsWithParticipantsReward hearts) {
            grantParticipantHearts(level, state, player, hearts);
        } else if (reward instanceof HeartsWithSponsorReward hearts) {
            grantSponsorHearts(level, state, player, hearts, sponsor);
        } else if (reward instanceof HeartsReward hearts) {
            grantSponsorHearts(level, state, player, new HeartsWithSponsorReward(hearts.amount()), sponsor);
        } else if (reward instanceof CurrencyReward currency && frozenAmount.isPresent()) {
            currency.grantFrozen(player, frozenAmount.getAsInt(), frozenItem);
        } else {
            reward.grant(player, sponsor, new QuestReward.RewardContext(
                    state.sponsors().stream().findFirst().orElse(new UUID(0, 0)),
                    net.minecraft.network.chat.Component.empty(), state.anchorDimension(), state.villageId(),
                    state.projectId()));
        }
    }

    /**
     * Pays the sponsor hearts, and pays them <em>somewhere</em> when the sponsor is gone.
     *
     * <p>A project whose sponsor died before the phase completed — exactly the case {@code sponsor.on_death}
     * turn-to-village exists for — resolved to a null villager, and {@code HeartsWithSponsorReward.grant}
     * no-ops on null: the reward was silently dropped. It now falls back the way the other two hearts
     * rewards do, banking against every villager who ever sponsored this instance (so an unloaded one is
     * queued rather than lost, via {@code PendingHeartsData}).
     */
    private static void grantSponsorHearts(ServerLevel level, ProjectState state, ServerPlayer player,
                                           HeartsWithSponsorReward reward, @Nullable Entity sponsor) {
        if (sponsor != null) {
            reward.grant(player, sponsor);
            return;
        }
        Set<UUID> sponsors = new LinkedHashSet<>(state.sponsors());
        if (sponsors.isEmpty()) {
            McaQuests.LOGGER.debug("[MCA: Quests] project '{}' pays hearts_with_sponsor with no sponsor "
                    + "recorded at all; nothing to credit", state.projectId());
            return;
        }
        McaQuests.LOGGER.debug("[MCA: Quests] project '{}' has no loaded sponsor; banking "
                + "hearts_with_sponsor against {} recorded sponsor(s)", state.projectId(), sponsors.size());
        int amount = reward.effectiveAmount();
        for (UUID sponsorUuid : sponsors) {
            McaCompat.awardHearts(level, sponsorUuid, player, amount);
        }
    }

    private static void grantParticipantHearts(ServerLevel level, ProjectState state, ServerPlayer player,
                                               HeartsWithParticipantsReward reward) {
        int amount = reward.effectiveAmount();
        Set<UUID> villagers = new LinkedHashSet<>(state.sponsors());
        if (reward.includeResidents() && state.villageId().isPresent()) {
            villagers.addAll(McaCompat.villageResidentUuids(level, state.villageId().getAsInt()));
        }
        for (UUID villagerUuid : villagers) {
            McaCompat.awardHearts(level, villagerUuid, player, amount);
        }
    }

    private static boolean canQueueOffline(QuestReward reward) {
        return true; // the persisted instance snapshot retains every target needed on the next login
    }

    static boolean rewardEnabled(QuestReward reward) {
        return !(reward instanceof dev.otectus.mcaquests.quest.reward.CommandReward)
                || dev.otectus.mcaquests.McaQuestsConfig.COMMON.allowProjectCommandRewards.get();
    }

    @Nullable
    static UUID topContributor(ProjectState state) {
        Map<UUID, Long> totals = new java.util.HashMap<>();
        for (SharedObjectiveProgress progress : state.progress()) {
            progress.contributions().forEach((uuid, amount) -> totals.merge(uuid, (long) amount, Long::sum));
        }
        UUID best = null;
        long bestAmount = 0;
        for (Map.Entry<UUID, Long> entry : totals.entrySet()) {
            if (entry.getValue() > bestAmount || (entry.getValue() == bestAmount && best != null
                    && entry.getKey().compareTo(best) < 0)) {
                bestAmount = entry.getValue();
                best = entry.getKey();
            }
        }
        return best;
    }
}
