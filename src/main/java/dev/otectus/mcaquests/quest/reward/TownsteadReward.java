package dev.otectus.mcaquests.quest.reward;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadMutationResult;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import javax.annotation.Nullable;
import java.util.Optional;
import java.util.Set;

/**
 * A reward that changes Townstead state (Townstead spec §5.5).
 *
 * <h2>Why a failure here does not, by default, block a turn-in</h2>
 *
 * <p>Because the player has already done the work. If Townstead were uninstalled between accepting a
 * quest and handing it in, refusing the turn-in would leave them holding a finished quest they can
 * never complete and never get paid for — a worse outcome than quietly skipping the villager-facing
 * half of the reward. Server owners who would rather the quest waited can set
 * {@code compat.townstead.rewardFailureBlocksCompletion}, which routes through {@link #canApply}.
 *
 * <h2>Saying what happened (1.8.2)</h2>
 *
 * <p>The policy above is unchanged, but a reward that did not land in full is no longer only a DEBUG line:
 * the player is told, in words, what Townstead did with it -- "Mira took 40 of 120 Farmer experience
 * (Townstead's daily limit)", "not given: Careers is switched off in this world". A failure a later attempt
 * could fix -- the villager was not loaded, Townstead's call failed -- is also <b>held</b> for an operator
 * ({@code /mcaquests rewards retry}). Nothing of a held reward was applied, so paying it again cannot pay any
 * part twice. A daily cap is Townstead's deliberate pacing, not a debt: what it held back is reported, never
 * held or retried.
 *
 * <h2>Exactly once</h2>
 *
 * <p>{@code QuestManager.completeQuest} claims {@code ActiveQuest.rewardClaimed} — persisted, and set
 * <em>before</em> any reward runs — and returns early if it was already claimed. A duplicate turn-in packet,
 * a reconnect, or a restart all hit that latch, so a Townstead mutation cannot be applied twice from one
 * turn-in. That latch is MCA: Quests' save; it does not make Townstead's villager data part of the same
 * transaction, which is why nothing here retries on its own.
 */
public interface TownsteadReward extends QuestReward {

    /** Which villager this reward is about. Mutations need exactly one, so never {@code village_any}. */
    TownsteadTarget target();

    /** The capability this reward needs, so a missing one is reported rather than silently skipped. */
    TownsteadCapability capability();

    /** The server-owner switch that gates this kind of reward. */
    boolean enabledByConfig();

    /**
     * Applies this reward to its resolved subject: the one Townstead mutation, its result returned rather than
     * judged. Everything around it -- the config switch, the world's settings, resolving the subject, telling
     * the player -- is this interface's.
     */
    TownsteadMutationResult apply(ServerPlayer player, Entity subject);

    /** The Townstead systems this reward's mutation belongs to (1.8.2), e.g. {@code careers} for experience. */
    default Set<String> requiredSystems() {
        return Set.of();
    }

    /** The Townstead needs whose world switch this reward's mutation needs (1.8.2). */
    default Set<String> requiredNeeds() {
        return Set.of();
    }

    /** A switched-off system or need that stops this reward in this world (1.8.2). */
    default Optional<TownsteadFeatureAvailability.Blocker> featureBlocker() {
        return TownsteadFeatureAvailability.blocker(requiredSystems(), requiredNeeds());
    }

    /**
     * Whether the player is told about an outcome that fell short. A reaction is a flourish, and saying it did
     * not play would be noise; every reward that changes something a player was promised says so.
     */
    default boolean reportsOutcome() {
        return true;
    }

    /**
     * True when this reward could be applied right now. Consulted only when the server has asked for
     * reward failures to block completion; otherwise a failure is reported and the turn-in proceeds. Since
     * 1.8.2 it also checks the world's settings, so a quest is not held back waiting on a reward whose system
     * a world deliberately switched off -- and is held back, when the server asked for that, rather than
     * completing without it.
     */
    default boolean canApply(ServerPlayer player, @Nullable Entity villager) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        return bridge.isAvailable() && bridge.has(capability()) && featureBlocker().isEmpty()
                && resolveTarget(player, villager).isPresent();
    }

    /** The villager to act on, or empty when it cannot be resolved. */
    default Optional<Entity> resolveTarget(ServerPlayer player, @Nullable Entity villager) {
        ServerLevel level = villager != null && villager.level() instanceof ServerLevel villagerLevel
                ? villagerLevel
                : (player.level() instanceof ServerLevel playerLevel ? playerLevel : null);
        if (level == null) {
            return Optional.empty();
        }
        return TownsteadTargetResolver.resolveForOffer(target(), player, villager, level);
    }

    @Override
    default void grant(ServerPlayer player, @Nullable Entity villager) {
        grantTownstead(player, villager, null);
    }

    @Override
    default void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        grantTownstead(player, villager, context);
    }

    /** The shared grant path: switch, settings, subject, the mutation, then the outcome. */
    private void grantTownstead(ServerPlayer player, @Nullable Entity villager, @Nullable RewardContext context) {
        if (!enabledByConfig()) {
            return;
        }
        Optional<TownsteadFeatureAvailability.Blocker> blocked = featureBlocker();
        Entity subject = resolveTarget(player, villager).orElse(null);
        TownsteadMutationResult result;
        if (!TownsteadBridge.Holder.get().isAvailable()) {
            result = TownsteadMutationResult.failed(TownsteadMutationResult.Reason.MOD_ABSENT);
        } else if (blocked.isPresent()) {
            result = TownsteadMutationResult.failed(TownsteadMutationResult.Reason.SYSTEM_DISABLED);
        } else if (subject == null) {
            result = TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        } else {
            result = apply(player, subject);
        }
        settle(player, subject, result, blocked, context);
    }

    /**
     * Reports one outcome that fell short of what was asked: a DEBUG line always, a message to the player for
     * anything they were promised, and a held entry for a failure a retry could fix.
     */
    default void settle(ServerPlayer player, @Nullable Entity subject, TownsteadMutationResult result,
                        Optional<TownsteadFeatureAvailability.Blocker> blocker, @Nullable RewardContext context) {
        if (result.reason() == TownsteadMutationResult.Reason.NO_CHANGE
                || (result.reason() == TownsteadMutationResult.Reason.SUCCESS && !result.capped())) {
            return;
        }
        reportFailure(result);
        // An absent Townstead is the normal state of most servers, and its content is not even loaded there.
        if (!reportsOutcome() || result.reason() == TownsteadMutationResult.Reason.MOD_ABSENT) {
            return;
        }
        player.sendSystemMessage(outcomeMessage(subject, result, blocker));
        if (result.transientFailure() && context != null) {
            QuestManager.holdUnpaidReward(player, this, context, "townstead: " + result.reason().name());
        }
    }

    /** The sentence for one outcome; {@code describe()} names the reward. */
    default Component outcomeMessage(@Nullable Entity subject, TownsteadMutationResult result,
                                     Optional<TownsteadFeatureAvailability.Blocker> blocker) {
        Component reward = describe();
        Component who = subject == null ? Component.translatable("mcaquests.reward.townstead.outcome.someone")
                : McaCompat.getVillagerDisplayName(subject);
        return switch (result.reason()) {
            case SUCCESS -> Component.translatable("mcaquests.reward.townstead.outcome.capped", who,
                    result.applied(), result.requested(), reward);
            case DAILY_CAP -> Component.translatable("mcaquests.reward.townstead.outcome.daily_cap", reward, who);
            case AT_LIMIT -> Component.translatable("mcaquests.reward.townstead.outcome.at_limit", reward, who);
            case SYSTEM_DISABLED -> Component.translatable("mcaquests.reward.townstead.outcome.not_given", reward,
                    blocker.map(TownsteadFeatureAvailability.Blocker::reason).orElse(Component.empty()));
            case POLICY_DENIED -> Component.translatable("mcaquests.reward.townstead.outcome.policy", reward);
            case PREREQUISITES_UNMET -> Component.translatable("mcaquests.reward.townstead.outcome.prerequisites",
                    reward, who);
            case FEATURE_GATED -> Component.translatable("mcaquests.reward.townstead.outcome.gated", reward, who);
            case TARGET_MISSING -> Component.translatable("mcaquests.reward.townstead.outcome.held_missing", reward);
            case INTERNAL_ERROR -> Component.translatable("mcaquests.reward.townstead.outcome.held_error", reward);
            case INVALID_VALUE -> Component.translatable("mcaquests.reward.townstead.outcome.invalid", reward);
            default -> Component.translatable("mcaquests.reward.townstead.outcome.unavailable", reward);
        };
    }

    /** The reward's own description, with a note when the world's settings mean it will not be given (1.8.2). */
    default Component describeWithAvailability(Component base) {
        return featureBlocker()
                .<Component>map(blocker -> Component.translatable("mcaquests.reward.townstead.unavailable_suffix",
                        base, blocker.reason()))
                .orElse(base);
    }

    /**
     * One log line for a reward that could not be applied, at DEBUG so a server that has simply removed
     * Townstead does not fill its log with one line per completed quest.
     */
    default void reportFailure(TownsteadMutationResult result) {
        McaQuests.LOGGER.debug("[MCA: Quests] Townstead reward {} did not apply in full ({}, {} of {}); the quest "
                + "completed regardless.", type().id(), result.reason(), result.applied(), result.requested());
    }
}
