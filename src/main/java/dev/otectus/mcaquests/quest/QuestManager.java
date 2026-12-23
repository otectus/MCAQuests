package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.api.ExternalSignalObjective;
import dev.otectus.mcaquests.api.QuestCompletionReceipt;
import dev.otectus.mcaquests.api.QuestDialogueHooks;
import dev.otectus.mcaquests.api.event.QuestAbandonedEvent;
import dev.otectus.mcaquests.api.event.QuestAcceptedEvent;
import dev.otectus.mcaquests.api.event.QuestDeclinedEvent;
import dev.otectus.mcaquests.api.event.QuestCompletedEvent;
import dev.otectus.mcaquests.api.event.QuestCompletionReceiptReadyEvent;
import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.api.event.QuestReadyEvent;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadContentGate;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.compat.McaVillagerSnapshot;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.compat.KingdomIntegration;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.profession.ProfessionEligibility;
import dev.otectus.mcaquests.profession.ProfessionMatcher;
import dev.otectus.mcaquests.project.ProjectManager;
import dev.otectus.mcaquests.project.ProjectMenuSessions;
import dev.otectus.mcaquests.project.state.ProjectSavedData;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.quest.dialogue.VoicePool;
import dev.otectus.mcaquests.quest.dialogue.VoicePools;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import dev.otectus.mcaquests.quest.kingdom.KingdomQuestLifecycle;
import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.QuestCard;
import dev.otectus.mcaquests.network.QuestLogSyncS2CPacket;
import dev.otectus.mcaquests.network.QuestMenuDataS2CPacket;
import dev.otectus.mcaquests.network.QuestMenusStaleS2CPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.QuestReadyToastS2CPacket;
import dev.otectus.mcaquests.network.VillagerMenuContext;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.delivery.DeliveryRequest;
import dev.otectus.mcaquests.quest.delivery.DeliveryResult;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.delivery.DeliveryView;
import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.TownsteadObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.VillagerTargeted;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.quest.situation.DynamicOfferSource;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.situation.SituationFocus;
import dev.otectus.mcaquests.quest.situation.SituationIds;
import dev.otectus.mcaquests.quest.situation.SituationManager;
import dev.otectus.mcaquests.quest.situation.SituationOffer;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.situation.state.SituationSavedData;
import dev.otectus.mcaquests.quest.reward.CurrencyProvider;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import dev.otectus.mcaquests.quest.reward.ItemPoolReward;
import dev.otectus.mcaquests.quest.reward.ItemReward;
import dev.otectus.mcaquests.quest.reward.ItemRewardDelivery;
import dev.otectus.mcaquests.quest.reward.HeartsReward;
import dev.otectus.mcaquests.quest.reward.FactionStandingReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.TownsteadReward;
import dev.otectus.mcaquests.quest.template.PlaceholderResolver;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.TemplateSpec;
import dev.otectus.mcaquests.quest.escort.EscortHoldRegistry;
import dev.otectus.mcaquests.quest.turnin.GiverPresence;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.GuidanceSelection;
import dev.otectus.mcaquests.state.CompletionReceiptDurability;
import dev.otectus.mcaquests.state.OfferSession;
import dev.otectus.mcaquests.state.DeadGiversData;
import dev.otectus.mcaquests.state.HeldQuestReward;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import dev.otectus.mcaquests.state.QuestHistory;
import dev.otectus.mcaquests.state.VillagerProfessionsData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.function.IntPredicate;

/**
 * Server-authoritative quest controller: builds the menu view, and handles accept / decline /
 * turn-in / abandon (spec sections 5, 18, 19, 26). Every client-driven entry point re-resolves and
 * re-validates against server state; the client is never trusted. Reads MCA state via
 * {@link McaCompat} only.
 */
public final class QuestManager {

    private QuestManager() {
    }

    /** Formats a villager's spoken quest line as "Name: line" with plain white name and grey spoken text, leaving system notices bare. */
    public static Component formatSpokenChatLine(@Nullable Component speakerName, Component line) {
        if (speakerName == null || speakerName.getString().isBlank()) {
            return line;
        }
        return Component.empty()
                .append(speakerName.copy())
                .append(": ")
                .append(line.copy().withStyle(style -> style.getColor() == null ? style.withColor(ChatFormatting.GRAY) : style));
    }

    // ---------------------------------------------------------------- packet entry points

    public static void openFromPacket(ServerPlayer player, UUID villagerUuid) {
        Entity villager = resolve(player, villagerUuid);
        if (villager != null) {
            sendMenu(player, villager);
        }
    }

    /** Used by the Phase 0 debug interaction. */
    public static void open(ServerPlayer player, Entity villager) {
        sendMenu(player, villager);
    }

    public static void acceptFromPacket(ServerPlayer player, UUID villagerUuid, ResourceLocation questId, boolean accept) {
        Entity villager = resolve(player, villagerUuid);
        if (villager == null) {
            return;
        }
        if (accept) {
            accept(player, villager, questId);
        } else {
            decline(player, villager, questId);
        }
        resendCurrentMenu(player, villager);
        syncLog(player);
    }

    public static void turnInFromPacket(ServerPlayer player, UUID villagerUuid, ResourceLocation questId) {
        Entity villager = resolve(player, villagerUuid);
        if (villager == null) {
            return;
        }
        // Reject ambiguous legacy server calls without an exact instance when multiple active copies exist (HIGH-11).
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isPresent()) {
            long matches = dataOpt.get().active().stream()
                    .filter(aq -> aq.questId().equals(questId) && !aq.rewardClaimed())
                    .count();
            if (matches > 1) {
                resendCurrentMenu(player, villager);
                syncLog(player);
                return;
            }
        }
        turnIn(player, villager, questId, null);
        resendCurrentMenu(player, villager);
        syncLog(player);
    }

    /**
     * Exact-instance turn-in from protocol 25 {@link dev.otectus.mcaquests.network.QuestTurnInC2SPacket}
     * (HIGH-11 / T4.1): completes ONLY the named active copy or leaves the menu refreshed cleanly.
     */
    public static void turnInFromPacket(ServerPlayer player, UUID villagerUuid,
                                        ResourceLocation questId, UUID instance) {
        if (player == null || !player.isAlive() || player.isRemoved() || player.isSpectator()
                || villagerUuid == null || questId == null || instance == null) {
            return;
        }
        Entity villager = resolve(player, villagerUuid);
        if (villager == null) {
            return;
        }
        turnIn(player, villager, questId, instance);
        resendCurrentMenu(player, villager);
        syncLog(player);
    }

    public static void abandonFromPacket(ServerPlayer player, UUID villagerUuid, ResourceLocation questId) {
        Entity villager = resolve(player, villagerUuid);
        if (villager == null) {
            return;
        }
        abandon(player, villager, questId);
        resendCurrentMenu(player, villager);
        syncLog(player);
    }

    /**
     * Abandon driven from the quest log screen, where there is no villager interaction to validate
     * against: the giver may be dead, unloaded, or in another dimension. {@code find} is the
     * authorization — a client can only abandon a quest it actually holds — and the giver is resolved
     * best-effort purely so listeners see it when it happens to be around.
     */
    /**
     * Follows one of this player's active quests, or returns to recommendations when either argument
     * is {@code null}. The pre-1.9.0 entry point, kept for the callers that only know a quest and its
     * giver: following the quest already being followed un-follows it, which is what lets one pin
     * button do both jobs.
     */
    public static void track(ServerPlayer player, @Nullable UUID villagerUuid,
                             @Nullable ResourceLocation questId) {
        QuestCapabilities.get(player).ifPresent(data -> {
            if (villagerUuid == null || questId == null) {
                select(player, GuidanceMode.AUTO, null, null, "", "");
                return;
            }
            boolean already = data.find(questId, villagerUuid).map(data::isTracked).orElse(false);
            if (already) {
                select(player, GuidanceMode.AUTO, null, null, "", "");
            } else {
                select(player, GuidanceMode.FOCUS, villagerUuid, questId, "", "");
            }
        });
    }

    /**
     * Sets how this player is guided (1.9.0): recommendations, one exact task, or nothing.
     *
     * <p>Everything is looked up in the player's own state rather than taken from the packet. A focus
     * on a quest they do not hold, or on a project they are not part of, changes nothing; an objective
     * key that is not one of the accepted copy's is dropped, leaving the focus on the quest. So a
     * client cannot use a focus to learn about a task that is not theirs.
     *
     * <p>Re-syncs the log immediately rather than waiting for the next poll, because the pin is a
     * button and a button that takes a second to visibly do anything reads as broken.
     *
     * @param objectiveKey the objective to follow within the quest or project, or empty for its next step
     * @param projectKey   a project instance key to follow instead of a quest, or empty
     */
    public static void select(ServerPlayer player, GuidanceMode mode, @Nullable UUID villagerUuid,
                              @Nullable ResourceLocation questId, String objectiveKey, String projectKey) {
        QuestCapabilities.get(player).ifPresent(data -> {
            GuidanceSelection chosen = null;
            if (mode == GuidanceMode.OFF) {
                chosen = GuidanceSelection.OFF;
            } else if (mode == GuidanceMode.AUTO) {
                chosen = GuidanceSelection.AUTO;
            } else if (projectKey != null && !projectKey.isEmpty()) {
                if (dev.otectus.mcaquests.project.ProjectManager.isParticipant(player, projectKey)) {
                    chosen = GuidanceSelection.project(projectKey, objectiveKey == null ? "" : objectiveKey);
                }
            } else if (villagerUuid != null && questId != null) {
                ActiveQuest quest = data.find(questId, villagerUuid).orElse(null);
                if (quest != null) {
                    String key = objectiveKey == null ? "" : objectiveKey;
                    if (!key.isEmpty() && !dev.otectus.mcaquests.quest.guidance.GuidancePlanner
                            .hasObjectiveKey(quest, key)) {
                        key = "";
                    }
                    chosen = GuidanceSelection.quest(quest, key);
                }
            }
            if (chosen == null) {
                return; // a focus on something this player does not hold: nothing changes
            }
            data.setSelection(chosen);
            GuidanceService.selectionChanged(player);
            syncLog(player);
        });
    }

    /**
     * Answers a question the player put to the villager in front of them about one of their quests
     * (1.9.0), and shows the answer on the quest screen.
     *
     * <p>Read-only. Asking never accepts a quest, moves progress, picks a new target or changes what
     * the player is following; it only says what the quest's own guide already knows.
     */
    public static void askHint(ServerPlayer player, UUID villagerUuid, String instanceKey,
                               dev.otectus.mcaquests.api.guide.HintQuestion question) {
        Entity villager = resolve(player, villagerUuid);
        if (villager == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        QuestCapabilities.get(player).ifPresent(data -> {
            for (ActiveQuest active : data.active()) {
                if (logInstanceKey(active).equals(instanceKey)
                        || (active.questId() + "@" + active.villagerUuid()).equals(instanceKey)) {
                    Component answer = dev.otectus.mcaquests.quest.guidance.QuestHints.answer(player, level, data,
                            active, villager, question);
                    resendCurrentMenu(player, villager, Component.translatable("mcaquests.hint.says",
                            McaCompat.getVillagerDisplayName(villager), answer));
                    return;
                }
            }
        });
    }

    public static void abandonFromLog(ServerPlayer player, UUID villagerUuid, ResourceLocation questId) {
        QuestCapabilities.get(player).ifPresent(data -> data.find(questId, villagerUuid).ifPresent(active -> {
            abandon(player, active, resolveGiver(player, active), data);
            syncLog(player);
        }));
    }

    @Nullable
    private static Entity resolve(ServerPlayer player, UUID villagerUuid) {
        if (!(player.level() instanceof ServerLevel level)) {
            return null;
        }
        Entity entity = level.getEntity(villagerUuid);
        return (entity != null && McaCompat.canPlayerInteract(player, entity)) ? entity : null;
    }

    // ---------------------------------------------------------------- menu construction

    public static void sendMenu(ServerPlayer player, Entity villager) {
        sendMenu(player, villager, Component.empty());
    }

    /**
     * Opens the native quest menu with its offer draw restricted to an authorized commission catalogue.
     * All ordinary giver, condition, cooldown, active-cap and target checks still run here and again on
     * acceptance. The caller supplies eligibility scope, not permission to accept any quest.
     */
    public static boolean openCommissionMenu(ServerPlayer player, Entity villager,
                                             Set<ResourceLocation> allowedQuestIds) {
        if (player.getServer() == null || !player.getServer().isSameThread()
                || player.level() != villager.level() || !McaCompat.canPlayerInteract(player, villager)) {
            return false;
        }
        sendMenu(player, villager, Component.empty(), Set.copyOf(allowedQuestIds), null);
        return true;
    }

    /** Institutional counterpart with a persisted, privately validated Kingdoms owner binding. */
    public static boolean openInstitutionalCommissionMenu(ServerPlayer player, Entity villager,
                                                          Set<ResourceLocation> allowedQuestIds,
                                                          String binding) {
        if (player.getServer() == null || !player.getServer().isSameThread()
                || player.level() != villager.level() || !McaCompat.canPlayerInteract(player, villager)) {
            return false;
        }
        for (ResourceLocation questId : allowedQuestIds) {
            QuestDefinition definition = QuestDefinitions.resolve(questId).orElse(null);
            if (!InstitutionalCommissionBridge.supportedDefinition(definition)) return false;
            String refusal = InstitutionalCommissionBridge.validate(player, villager, questId, binding, false);
            if (!refusal.isEmpty()) {
                player.sendSystemMessage(InstitutionalCommissionBridge.message(refusal));
                return false;
            }
        }
        sendMenu(player, villager, Component.empty(), Set.copyOf(allowedQuestIds), binding);
        return true;
    }

    /** Keeps a curated session curated while its own buttons refresh the open screen. */
    private static void resendCurrentMenu(ServerPlayer player, Entity villager) {
        resendCurrentMenu(player, villager, Component.empty());
    }

    /** As above, with a line reporting what the button just did. */
    private static void resendCurrentMenu(ServerPlayer player, Entity villager, Component notice) {
        Optional<Set<ResourceLocation>> restriction = QuestCapabilities.get(player)
                .flatMap(data -> data.offers().find(villager.getUUID()))
                .flatMap(OfferSession::restrictedQuestIds);
        String binding = QuestCapabilities.get(player)
                .flatMap(data -> data.offers().find(villager.getUUID()))
                .flatMap(OfferSession::institutionalBinding).orElse(null);
        sendMenu(player, villager, notice, restriction.orElse(null), binding);
    }

    /**
     * The villager's screen, with a line reporting whatever the player just did.
     *
     * <p>The notice travels with the cards it changed rather than only into the chat behind the screen:
     * a delivery that was refused in silence is the failure this whole area exists to fix, and a
     * message the player cannot see is barely better than none.
     */
    public static void sendMenu(ServerPlayer player, Entity villager, Component notice) {
        sendMenu(player, villager, notice, null, null);
    }

    private static void sendMenu(ServerPlayer player, Entity villager, Component notice,
                                 @Nullable Set<ResourceLocation> allowedQuestIds,
                                 @Nullable String institutionalBinding) {
        // Co-send community-project cards first so the client cache is populated before the quest menu
        // opens (drives the "View Project" button). Individual quests stay visually unchanged.
        ProjectManager.sendProjectMenu(player, villager);

        UUID villagerUuid = villager.getUUID();
        Component name = McaCompat.getVillagerDisplayName(villager);
        Component profession = MobCompatBridge.displayRole(villager)
                .orElseGet(() -> McaCompat.getProfessionName(villager));
        int hearts = McaCompat.getHearts(player, villager);

        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        VillagerMenuContext menuContext = buildVillagerContext(player, villager);
        if (dataOpt.isEmpty()) {
            send(player, notice, QuestMenuDataS2CPacket.noQuest(villagerUuid, name, profession, hearts,
                    QuestMenuStatus.NO_QUESTS, menuContext));
            return;
        }
        PlayerQuestData data = dataOpt.get();

        // 0) MCA: Crime (1.7.1): a guard turns a wanted player away at the door, offers and turn-ins alike,
        //    and says so on the card rather than showing an empty board.
        if (CrimeBridge.refusesService(player, villager)) {
            send(player, notice, QuestMenuDataS2CPacket.cards(villagerUuid, name, profession, hearts,
                    QuestMenuStatus.NO_QUESTS, statusCard(CrimeBridge.REFUSED_KEY), menuContext));
            return;
        }

        reconcileLiveMenuVillager(player, villager, data);

        // 1) Active quests relevant here: given by this villager, turn-in-able here per their mode, or
        //    waiting on a delivery this villager is the recipient of.
        List<ActiveQuest> relevant = relevantActiveQuests(player, villager, data);
        if (!relevant.isEmpty()) {
            List<QuestCard> cards = new ArrayList<>();
            boolean anyReady = false;
            for (ActiveQuest active : relevant) {
                Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(active.questId());
                if (defOpt.isEmpty()) {
                    continue; // definition disappeared on a datapack reload; handled below if none are left
                }
                QuestDefinition def = active.resolve(defOpt.get());
                boolean complete = isComplete(player, def, active);
                boolean ready = complete && canTurnInAt(active, def, villager);
                anyReady |= ready;
                String state = ready ? QuestDefinition.READY : QuestDefinition.IN_PROGRESS;
                PlaceholderResolver resolver = active.textResolver(player);
                Component dialogue = QuestDialogueHooks.resolve(player, villager, def, state,
                        def.dialogueOr(state, def.title(resolver), resolver));
                // A finished quest brought to a villager who cannot take it showed nothing but Abandon,
                // and said nothing about where it should go. The status stays IN_PROGRESS — it genuinely
                // is not turn-in-able here — and the card carries the answer.
                if (complete && !ready) {
                    Optional<Component> hint = turnInHint(active, def);
                    if (hint.isPresent()) {
                        dialogue = Component.empty().append(dialogue).append("\n").append(hint.get());
                    }
                } else if (!complete) {
                    dialogue = appendBuildingAssessmentDialogue(player, def, active, dialogue);
                }
                cards.add(buildCard(player, villager, def, resolver, active, state, dialogue));
            }
            if (cards.isEmpty()) {
                // The definition disappeared on a datapack reload — fail gracefully (spec section 36).
                send(player, notice, QuestMenuDataS2CPacket.noQuest(villagerUuid, name, profession, hearts,
                        QuestMenuStatus.BLOCKED, menuContext));
                return;
            }
            // The menu status is a property of the whole screen, so it follows the first card, which
            // relevantActiveQuests has already sorted to be the one that can be turned in here.
            QuestMenuStatus status = anyReady ? QuestMenuStatus.READY : QuestMenuStatus.IN_PROGRESS;
            send(player, notice, QuestMenuDataS2CPacket.cards(villagerUuid, name, profession, hearts,
                    status, cards, menuContext));
            return;
        }

        // 2) Otherwise offer an eligible quest (if any and the player is under the active cap).
        if (data.activeCount() >= McaQuestsConfig.COMMON.maxActiveQuestsPerPlayer.get()) {
            // Being full is the player's own doing, not the villager having nothing: the bare NO_QUESTS
            // line read as "I do not need anything right now" and sent players round the village looking
            // for a quest none of them could have given.
            send(player, notice, QuestMenuDataS2CPacket.cards(villagerUuid, name, profession, hearts,
                    QuestMenuStatus.NO_QUESTS, statusCard("mcaquests.status.at_cap"), menuContext));
            return;
        }
        // The offers this villager is currently showing this player. Drawn once and remembered, so
        // reopening the menu shows the same quests, the same numbers and the same words — and so a
        // decline has somewhere to be recorded (0.8.0 recomputed all of it on every open, which is why
        // declining an offer brought the very same three straight back).
        List<OfferSessionService.Offer> offers = allowedQuestIds == null
                ? OfferSessionService.currentOffers(player, villager, data)
                : institutionalBinding == null
                ? OfferSessionService.currentOffers(player, villager, data, allowedQuestIds)
                : OfferSessionService.currentOffers(player, villager, data, allowedQuestIds,
                        institutionalBinding);
        if (offers.isEmpty()) {
            // "I do not need anything right now" is true but unhelpful when the reason is "you did that
            // yesterday" or "not until you have done something else first". Every quest already authors a
            // `cooldown` and a `locked` line for exactly this, and both were parsed and never shown.
            List<QuestCard> explanation = allowedQuestIds == null
                    ? whyNothingIsOffered(player, villager, data) : List.of();
            send(player, notice, explanation.isEmpty()
                    ? QuestMenuDataS2CPacket.noQuest(villagerUuid, name, profession, hearts,
                            QuestMenuStatus.NO_QUESTS, menuContext)
                    : QuestMenuDataS2CPacket.cards(villagerUuid, name, profession, hearts,
                            QuestMenuStatus.NO_QUESTS, explanation, menuContext));
            return;
        }
        List<QuestCard> cards = new ArrayList<>();
        for (OfferSessionService.Offer offer : offers) {
            cards.add(buildCard(player, villager, offer.definition(), offer.resolver(), null,
                    QuestDefinition.OFFER, offer.dialogue(player, villager)));
        }
        // What this villager says on opening the menu, before the offers themselves. Deterministic per
        // villager per day, like the offers below it, so reopening the menu does not re-greet you.
        Component greeting = VoicePools.pick(VoicePool.GREETING,
                new QuestContext(player, villager, data, NO_QUESTS_CARD)).orElse(Component.empty());
        send(player, notice, QuestMenuDataS2CPacket.cards(villagerUuid, name, profession, hearts, greeting,
                QuestMenuStatus.OFFER, cards, menuContext));
    }

    /**
     * Collects non-empty contextual facts for the CINEMATIC quest-giver header from MCA family/village
     * handles, village reputation, and installed optional integrations (Crime, Kingdoms, Townstead,
     * MobCompat) without emitting empty placeholders.
     */
    private static VillagerMenuContext buildVillagerContext(ServerPlayer player, Entity villager) {
        Component relationship = Component.empty();
        if (McaCompat.isPlayerSpouse(player, villager)) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.spouse");
        } else if (McaCompat.isFamilyOfPlayer(player, villager, "child")) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.child");
        } else if (McaCompat.isFamilyOfPlayer(player, villager, "parent")) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.parent");
        } else if (McaCompat.isFamilyOfPlayer(player, villager, "sibling")) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.sibling");
        } else if (McaCompat.isFamilyOfPlayer(player, villager, "grandparent")) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.grandparent");
        } else if (McaCompat.isFamilyOfPlayer(player, villager, "any")) {
            relationship = Component.translatable("mcaquests.gui.cinematic.rel.family");
        }

        Component settlement = McaCompat.getHomeVillageName(villager)
                .filter(s -> !s.isBlank())
                .map(s -> (Component) Component.literal(s))
                .orElse(Component.empty());

        Component standing = Component.empty();
        boolean crisisActive = false;
        OptionalInt homeVillageId = McaCompat.getHomeVillageId(villager);
        if (homeVillageId.isPresent() && player.level() instanceof ServerLevel serverLevel) {
            int vid = homeVillageId.getAsInt();
            int rep = dev.otectus.mcaquests.quest.reputation.QuestReputation.score(
                    player, dev.otectus.mcaquests.quest.reputation.QuestReputation.inLevel(serverLevel, vid));
            String tierName = dev.otectus.mcaquests.quest.reputation.ReputationTiers.getDefault()
                    .tierFor(rep).name();
            if (!tierName.isBlank()) {
                standing = Component.translatable("mcaquests.gui.cinematic.standing", tierName, rep);
            }
            if (!SituationSavedData.get(serverLevel.getServer())
                    .openInstancesInVillage(serverLevel.dimension().location(), vid).isEmpty()) {
                crisisActive = true;
            }
        }

        List<Component> badges = new ArrayList<>();
        String crestKind = "default";

        if (crisisActive) {
            badges.add(Component.translatable("mcaquests.gui.cinematic.badge.situation"));
            crestKind = "crisis";
        }
        CrimeBridge.queries().ifPresent(crime -> {
            try {
                if (crime.isWanted(player)) {
                    badges.add(Component.translatable("mcaquests.gui.cinematic.badge.wanted"));
                } else if (crime.band(player).filter("outlaw"::equalsIgnoreCase).isPresent()) {
                    badges.add(Component.translatable("mcaquests.gui.cinematic.badge.outlaw"));
                }
            } catch (Throwable ignored) {
            }
        });
        if (KingdomIntegration.available()) {
            Optional<dev.otectus.mcaquests.state.KingdomBindingSnapshot> kingdom =
                    KingdomIntegration.capture("menu", Optional.empty(), player, villager);
            if (kingdom.isPresent()) {
                badges.add(Component.translatable("mcaquests.gui.cinematic.badge.kingdom",
                        DisplayNames.name(kingdom.get().kingdomId())));
                if ("default".equals(crestKind)) {
                    crestKind = "kingdom";
                }
            }
        }
        if (McaQuestsConfig.COMMON.townsteadEnabled.get() && TownsteadBridge.Holder.get().isAvailable()) {
            TownsteadEvaluation eval = new TownsteadEvaluation();
            Optional<TownsteadVillagerView> viewOpt = eval.villager(villager);
            if (viewOpt.isPresent() && viewOpt.get().hasProfession()) {
                TownsteadVillagerView view = viewOpt.get();
                badges.add(Component.translatable("mcaquests.gui.cinematic.badge.townstead",
                        TownsteadNames.profession(view.professionId()), view.professionLevel()));
                if ("default".equals(crestKind)) {
                    crestKind = "townstead";
                }
            }
        }
        MobCompatBridge.badge(villager).ifPresent(badges::add);
        if ("default".equals(crestKind)) {
            Optional<String> mobCrest = MobCompatBridge.crestKind(villager);
            if (mobCrest.isPresent()) {
                crestKind = mobCrest.get();
            } else {
                boolean guard = McaCompat.getProfessionId(villager)
                        .map(id -> "guard".equals(id.getPath()) || "archer".equals(id.getPath()))
                        .orElse(false);
                if (guard) {
                    crestKind = "guard";
                }
            }
        }

        return new VillagerMenuContext(relationship, settlement, standing, badges, crestKind);
    }

    /** The card shown when a villager has nothing and no quest of theirs explains why. */
    private static final ResourceLocation NO_QUESTS_CARD = new ResourceLocation(McaQuests.MOD_ID, "no_quests");

    /**
     * The villager's own explanation for having nothing to offer.
     *
     * <p>Prefers a quest on cooldown over a locked one, and among quests on cooldown the one coming back
     * soonest — "come back tomorrow" is more use than "there is a thing you cannot do yet".
     *
     * <p>Rendered as a card under {@link QuestMenuStatus#NO_QUESTS}, which adds no buttons.
     *
     * <p>This used to require the chosen quest to <em>author</em> a {@code cooldown} or {@code locked}
     * line, and its own comment claimed "every quest already authors" both. None did — not one of the
     * 262 bundled quests, and neither key existed in either locale — so this method searched, found
     * candidates, rejected every one of them for having nothing to say, and returned empty every single
     * time. Every busy villager in the game said "I do not need anything right now."
     *
     * <p>The line is now looked for in three places, in order: the quest's own dialogue, the shared
     * {@link VoicePools} for that state, and — when a villager has nothing at all rather than something
     * withheld — the {@code no_quests} pool. Only if all three are silent does this return empty and
     * the flat status line show, exactly as before.
     */
    private static List<QuestCard> whyNothingIsOffered(ServerPlayer player, Entity villager,
                                                       PlayerQuestData data) {
        // Everything this villager had was turned down. Said first, because the cooldown/locked search
        // below would otherwise blame some unrelated quest for a menu the player emptied themselves.
        if (data.offers().find(villager.getUUID()).map(OfferSession::hasUntilRefreshRefusals).orElse(false)) {
            return statusCard("mcaquests.status.all_declined");
        }
        OfferFilters.Pass pass = OfferFilters.Pass.of(player, villager, data);
        PlaceholderResolver resolver = PlaceholderResolver.forPlayer(player);
        QuestDefinition soonest = null;
        long soonestRemaining = Long.MAX_VALUE;
        QuestDefinition locked = null;
        for (QuestDefinition def : QuestRegistry.all()) {
            // Only this villager's own repertoire, and only the cheap giver filters: this runs on a menu
            // that is already empty, and walking every condition of every quest in the catalogue to
            // produce one line of flavour would not be worth it.
            if (!def.enabled() || !givenBy(def, pass)) {
                continue;
            }
            Optional<Long> remaining = data.history()
                    .cooldownRemaining(def.id(), pass.villagerUuid(), pass.now());
            if (remaining.isPresent() && remaining.get() < soonestRemaining) {
                soonestRemaining = remaining.get();
                soonest = def;
            }
            if (locked == null
                    && !data.history().onCooldown(def.id(), pass.villagerUuid(), pass.now())
                    && !OfferFilters.alreadyActive(data, def, pass.villagerUuid())
                    && !def.effectiveConditions().map(c -> c.test(pass.contextFor(def))).orElse(true)) {
                locked = def;
            }
        }
        QuestDefinition chosen = soonest != null ? soonest : locked;
        if (chosen == null) {
            return sharedVoiceCard(player, villager, data, VoicePool.NO_QUESTS);
        }
        String state = soonest != null ? QuestDefinition.COOLDOWN : QuestDefinition.LOCKED;
        QuestContext context = pass.contextFor(chosen);
        Component line = chosen.dialogue().containsKey(state)
                ? chosen.dialogueOr(state, chosen.title(resolver), resolver)
                : VoicePools.pick(state, context).orElse(null);
        if (line == null) {
            return sharedVoiceCard(player, villager, data, VoicePool.NO_QUESTS);
        }
        // Informational only: this card is the villager explaining why they have nothing, so it
        // carries no objectives, no rewards and no difficulty badge for a quest you cannot take.
        return List.of(new QuestCard(chosen.id(), chosen.title(resolver), Component.empty(),
                QuestDialogueHooks.resolve(player, villager, chosen, state, line),
                List.of(), List.of(), List.of(), ""));
    }

    /**
     * A card carrying only a shared voice line, for a villager with nothing to point at.
     *
     * <p>The card's id is synthetic because there is no quest behind it. Nothing consults it: the
     * NO_QUESTS status renders no buttons, so no packet is ever sent naming it.
     */
    private static List<QuestCard> sharedVoiceCard(ServerPlayer player, Entity villager,
                                                   PlayerQuestData data, String state) {
        QuestContext context = new QuestContext(player, villager, data, NO_QUESTS_CARD);
        return VoicePools.pick(state, context)
                .map(line -> List.of(new QuestCard(NO_QUESTS_CARD, Component.empty(), Component.empty(),
                        line, List.of(), List.of(), List.of(), "")))
                .orElseGet(List::of);
    }

    /**
     * A card carrying one flat explanatory line, for a state the villager is not really speaking about.
     *
     * <p>Same shape as {@link #sharedVoiceCard}: a synthetic id, no objectives and no rewards, rendered
     * under NO_QUESTS, which adds no buttons.
     */
    private static List<QuestCard> statusCard(String translationKey) {
        return List.of(new QuestCard(NO_QUESTS_CARD, Component.empty(), Component.empty(),
                Component.translatable(translationKey), List.of(), List.of(), List.of(), ""));
    }

    /**
     * Where a finished quest may be handed in, for a villager who cannot take it.
     *
     * <p>Empty for the two modes that can never reach this card: {@code any_villager} is turn-in-able
     * wherever the player is standing, and {@code self_complete} never goes through a menu at all. Empty
     * too for a {@code specified_profession} quest that names no profession — a datapack the validator
     * now rejects, but one an existing save may still be holding.
     */
    private static Optional<Component> turnInHint(ActiveQuest active, QuestDefinition def) {
        return switch (def.turnIn().mode()) {
            case ORIGINAL_GIVER -> Optional.of(Component.translatable("mcaquests.hint.turn_in.original_giver",
                    active.villagerName()));
            case SAME_PROFESSION -> Optional.of(Component.translatable("mcaquests.hint.turn_in.same_profession"));
            case SPECIFIED_PROFESSION -> def.turnIn().professions().isEmpty()
                    ? Optional.empty()
                    : Optional.of(Component.translatable("mcaquests.hint.turn_in.specified_profession",
                            professionList(def.turnIn().professions())));
            case ANY_VILLAGER, SELF_COMPLETE -> Optional.empty();
        };
    }

    /** The professions of a {@code specified_profession} turn-in, named and comma-separated. */
    private static Component professionList(List<ResourceLocation> professions) {
        MutableComponent list = Component.empty();
        for (int i = 0; i < professions.size(); i++) {
            if (i > 0) {
                list.append(", ");
            }
            list.append(DisplayNames.name(professions.get(i)));
        }
        return list;
    }

    /** Whether this villager is one of the givers {@code def} names — the cheap half of the gate. */
    private static boolean givenBy(QuestDefinition def, OfferFilters.Pass pass) {
        if (!dev.otectus.mcaquests.profession.ProfessionEligibility.matchesGiver(
                        def.giver(), pass.profession(), pass.matching())
                || (def.giver().adultOnly() && !pass.adult())
                || !def.giver().acceptsHearts(pass.hearts())) {
            return false;
        }
        Optional<MobCompatBridge.ProxyCharacterInfo> mcInfo =
                MobCompatBridge.characterInfo(pass.snapshot(), pass.villager());
        boolean targeted = MobCompatCharacterCondition.isMobCompatTargeted(def);
        if (targeted) {
            return mcInfo.isPresent() && MobCompatCharacterCondition.matchesCharacterConditions(
                    def.effectiveConditions().orElse(null), mcInfo.get());
        }
        if (mcInfo.isPresent()) {
            MobCompatBridge.ProxyCharacterInfo ci = mcInfo.get();
            if (ci.isActiveOutlaw()
                    || (!ci.isResidentReleased()
                    && ci.archetype().isSpeciesExclusive()
                    && MobCompatBridge.speciesExclusiveOffersEnabled())) {
                return false;
            }
        }
        return true;
    }

    private static QuestCard buildCard(ServerPlayer player, @Nullable Entity villager, QuestDefinition def,
                                       PlaceholderResolver resolver, @Nullable ActiveQuest active,
                                       String dialogueState) {
        // An add-on (e.g. MCA: Conversations) may voice this line in the villager's personality; falls back to
        // the quest's own static dialogue text when none is registered (QuestDialogueHooks).
        return buildCard(player, villager, def, resolver, active, dialogueState,
                QuestDialogueHooks.resolve(player, villager, def, dialogueState,
                        def.dialogueOr(dialogueState, def.title(resolver), resolver)));
    }

    /**
     * As above, with the dialogue line already decided.
     *
     * <p>Offer cards take this path, because their line was voiced once when the offer was drawn. Resolving
     * it per render is what made a villager re-tell all three of their offers every time the menu was
     * reopened — the "the story changes but the quests do not" half of the reported decline bug.
     */
    private static QuestCard buildCard(ServerPlayer player, @Nullable Entity villager, QuestDefinition def,
                                       PlaceholderResolver resolver, @Nullable ActiveQuest active,
                                       String dialogueState, Component dialogue) {
        // Situation offers reuse the chain-label slot for a "village needs help" tag so the player can tell
        // an emergent, time-limited request from a standing offer (0.8.0).
        boolean situation = def.category().map(SituationOffer.CATEGORY::equals).orElse(false);
        Component label = situation ? Component.translatable("mcaquests.situation.card_tag") : chainLabel(def, resolver);
        List<CardObjective> objectives = objectiveLines(player, def, active, villager);
        QuestMenuStatus state = cardState(dialogueState);
        // Materialize missing instance IDs when projecting any active card so protocol 25 exact-instance
        // turn-in and delivery actions always bind to one unambiguous copy (HIGH-11 / T4.1).
        Optional<UUID> instance = active == null ? Optional.empty() : Optional.of(active.instance());
        boolean deliverCompletes = active != null && villager != null
                && state == QuestMenuStatus.IN_PROGRESS
                && deliveryWouldComplete(player, def, active, villager, objectives);
        return new QuestCard(def.id(), def.title(resolver), label, dialogue,
                objectives, rewardLines(def, active),
                rewardIcons(def, active), difficultyLabel(def), instance, state, deliverCompletes);
    }

    /**
     * The dialogue state a card was built for, as the state the card is <em>in</em>.
     *
     * <p>They have always been the same fact under two names, and the client needed the second one:
     * the menu's single global status was what drew Complete on an in-progress card as soon as any
     * other card on the screen was ready.
     */
    private static QuestMenuStatus cardState(String dialogueState) {
        return switch (dialogueState) {
            case QuestDefinition.OFFER -> QuestMenuStatus.OFFER;
            case QuestDefinition.READY -> QuestMenuStatus.READY;
            case QuestDefinition.IN_PROGRESS -> QuestMenuStatus.IN_PROGRESS;
            // cooldown / locked / anything else is an explanation, not a quest you can act on.
            default -> QuestMenuStatus.NO_QUESTS;
        };
    }

    /**
     * Whether paying this card's one outstanding delivery would finish the quest here.
     *
     * <p>The basis for <b>Deliver &amp; complete</b>, and deliberately narrow. Everything else on the
     * quest must already be satisfied, nothing may be paused, this villager must be allowed to take the
     * reward, and there must be <em>exactly one</em> outstanding obligation that the player can pay in
     * full right now — a second one would need a second transaction, and the combined action names only
     * one objective. With several outstanding, each is paid by its own Deliver button and the card then
     * becomes ready in the ordinary way.
     */
    private static boolean deliveryWouldComplete(ServerPlayer player, QuestDefinition def, ActiveQuest active,
                                                 Entity villager, List<CardObjective> lines) {
        if (!(player.level() instanceof ServerLevel level) || !canTurnInAt(active, def, villager)
                || CapitalsQuestRequirements.unavailableReason(def).isPresent()
                || lines.size() != def.objectives().size()) {
            // A mismatched line count means a prepended capitals notice, which is a paused quest anyway.
            return false;
        }
        int payable = 0;
        for (int i = 0; i < def.objectives().size(); i++) {
            QuestObjective objective = def.objectives().get(i);
            ObjectiveProgress progress = active.progress(i);
            if (objective.unavailableReason(player, active, progress, level).isPresent()) {
                return false;
            }
            if (objective.isSatisfied(player, progress)) {
                continue;
            }
            CardObjective line = lines.get(i);
            if (!line.delivery().actionable() || line.remaining() <= 0
                    || line.deliverableNow() < line.remaining()) {
                return false;
            }
            payable++;
        }
        return payable == 1;
    }

    /** The relationship-arc context line for the UI (arc / "Part 2 of 4" / chapter), or empty for standalone quests. */
    private static Component chainLabel(QuestDefinition def, PlaceholderResolver resolver) {
        return def.chain().flatMap(chain -> chain.label(resolver)).orElse(Component.empty());
    }

    private static boolean isChainContinuation(QuestDefinition def) {
        return def.chain().map(chain -> chain.stage() > 1).orElse(false);
    }

    // ---------------------------------------------------------------- actions

    public static boolean accept(ServerPlayer player, Entity villager, ResourceLocation questId) {
        Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(questId);
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (defOpt.isEmpty() || dataOpt.isEmpty()) {
            return false;
        }
        QuestDefinition def = defOpt.get();
        PlayerQuestData data = dataOpt.get();
        if (data.isReadOnlyPreserved()) {
            return false;
        }
        if (dev.otectus.mcaquests.compat.CrimeBridge.refusesService(player, villager)) {
            return false; // MCA: Crime (1.7.1): a crafted accept packet from a wanted player is refused too
        }
        UUID villagerUuid = villager.getUUID();
        boolean wasInSession = OfferSessionService.slotFor(data, villagerUuid, questId).isPresent();
        reconcileLiveMenuVillager(player, villager, data);
        OfferSession offerSession = data.offers().find(villagerUuid).orElse(null);

        OfferSession.Slot selectedSlot = offerSession == null ? null : offerSession.slots().stream()
                .filter(slot -> slot.questId().equals(questId))
                .findFirst()
                .orElse(null);
        // Re-validate server-side; never trust the client's offered id. Against this villager's actual
        // offer set, not the eligible pool: a crafted packet could otherwise accept a quest that was
        // declined, or that this villager never drew, simply because it would have been offerable.
        if (selectedSlot == null) {
            if (wasInSession && McaQuestsConfig.COMMON.questChatMessages.get()) {
                player.sendSystemMessage(Component.translatable("mcaquests.message.offer_gone",
                        def.title(PlaceholderResolver.forPlayer(player))));
            }
            return false;
        }
        String institutionalBinding = offerSession.institutionalBinding().orElse(null);
        if (def.institutionalCommission()) {
            if (institutionalBinding == null || !InstitutionalCommissionBridge.supportedDefinition(def)
                    || offerSession.packGeneration() != QuestRegistry.generation()
                    || offerSession.restrictedQuestIds().filter(ids -> ids.contains(questId)).isEmpty()) {
                return false;
            }
        } else if (institutionalBinding != null) {
            return false;
        }
        // ...and re-run the offer gate at this exact moment. A session remembers its cards for up to
        // offerRefreshTicks, and the world moves under them: a situation closes, a cooldown starts. An
        // offer that has gone says so rather than leaving a button that silently does nothing.
        OfferFilters.Pass acceptPass = OfferFilters.Pass.of(player, villager, data);
        OfferFilters.Result offerable = OfferFilters.explain(acceptPass, def);
        if (!offerable.passes()) {
            if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                if (offerable.reason().startsWith("UNRESOLVABLE_TARGET")) {
                    Optional<Component> unresolvable = OfferFilters.unofferableComponent(
                            acceptPass.contextFor(def), def);
                    if (unresolvable.isPresent()) {
                        player.sendSystemMessage(formatSpokenChatLine(McaCompat.getVillagerDisplayName(villager),
                                Component.translatable("mcaquests.message.target_gone", unresolvable.get())));
                        return false;
                    }
                }
                player.sendSystemMessage(Component.translatable("mcaquests.message.offer_gone",
                        def.title(PlaceholderResolver.forPlayer(player))));
            }
            return false;
        }
        if (data.activeCount() >= McaQuestsConfig.COMMON.maxActiveQuestsPerPlayer.get()
                || data.byVillager(villagerUuid).size() >= McaQuestsConfig.COMMON.maxActiveQuestsPerVillager.get()) {
            return false;
        }

        // For a template quest, freeze the resolved values now (deterministic — identical to the offer
        // shown today) so objectives/rewards never reroll for this accepted copy.
        ResolvedTemplate frozen = null;
        QuestDefinition accepted = def;
        String mcaName = McaCompat.getPlayerName(player);
        PlaceholderResolver resolver = PlaceholderResolver.forPlayerName(mcaName);
        if (def.isTemplate()) {
            TemplateSpec spec = def.template().get();
            // Prefer the values the player was actually shown. This used to re-resolve from scratch and
            // rely on the resolution being deterministic per world day — which stops being true the moment
            // the day ticks over between the menu opening and Accept being clicked, at which point the
            // quest quietly became a different quest with different numbers.
            Optional<ResolvedTemplate> values = OfferSessionService
                    .slotFor(data, villagerUuid, questId)
                    .map(OfferSession.Slot::frozenValues)
                    .filter(java.util.Objects::nonNull)
                    .or(() -> spec.resolveValues(new QuestContext(player, villager, data, def.id())));
            Optional<TemplateSpec.Concrete> concrete = values.flatMap(spec::toConcrete);
            if (values.isEmpty() || concrete.isEmpty()) {
                return false; // pool empty or substitution failed — cannot accept this template now
            }
            frozen = values.get();
            accepted = def.withConcrete(concrete.get());
            resolver = new PlaceholderResolver(frozen, mcaName);
        }

        if (accepted != def && !OfferFilters.passes(acceptPass, accepted)) return false;
        if (!CapitalsQuestRequirements.allowsOffer(accepted)) {
            return false;
        }

        // A situation offer is anchored to its open instance: start time = the instance's open time so
        // the quest's deadline lands on the situation's master deadline, and the link lets completion /
        // expiry resolve the shared situation (0.8.0). A situation that closed between offer and accept
        // can no longer be accepted.
        long now = ((ServerLevel) player.level()).getGameTime();
        long startTime = now;
        // The world clock as well as game time: deadline_time is a time of day, so it has to be measured
        // on the clock sleeping and /time set move (1.5.1).
        long startDayTime = ((ServerLevel) player.level()).getDayTime();
        UUID situationLink = null;
        long situationPausedTicks = 0L;
        if (SituationIds.isSyntheticId(questId)) {
            MinecraftServer server = player.getServer();
            Optional<SituationInstance> instanceOpt = server == null
                    ? Optional.empty() : findOpenSituation(server, villager, questId);
            if (instanceOpt.isEmpty()) {
                return false;
            }
            startTime = instanceOpt.get().openGameTime();
            situationPausedTicks = instanceOpt.get().suspendedTicks(now);
            // Wind the world clock back by the same amount, so an anchored quest's time-of-day deadline
            // is the one the situation opened on rather than the one this player happened to accept on.
            startDayTime -= now - startTime;
            situationLink = instanceOpt.get().instanceId();
        }

        // Freeze the giver's village too: hearts, reputation and village-scoped titles must still land
        // when the quest is finished somewhere the giver's chunk is not loaded.
        OptionalInt villageId = dev.otectus.mcaquests.quest.reputation.QuestReputation.resolve(villager)
                .map(community -> OptionalInt.of(community.villageId()))
                .orElseGet(OptionalInt::empty);

        ServerLevel acceptLevel = villager.level() instanceof ServerLevel villagerWorld
                ? villagerWorld : (ServerLevel) player.level();
        Optional<Component> preAcceptBlock = preAcceptFailure(player, villager, acceptLevel, OptionalInt.empty(), accepted);
        if (preAcceptBlock.isPresent()) {
            if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                player.sendSystemMessage(formatSpokenChatLine(McaCompat.getVillagerDisplayName(villager),
                        Component.translatable("mcaquests.message.target_gone", preAcceptBlock.get())));
            }
            return false;
        }

        // This is the last authorization read before acceptance. The offer may have been open while a
        // service suspension, restitution requirement, or contract cancellation changed in Kingdoms.
        if (institutionalBinding != null) {
            String refusal = InstitutionalCommissionBridge.validate(
                    player, villager, questId, institutionalBinding, false);
            if (!refusal.isEmpty()) {
                player.sendSystemMessage(InstitutionalCommissionBridge.message(refusal));
                return false;
            }
        }

        ActiveQuest active = ActiveQuest.create(questId, villagerUuid,
                McaCompat.getVillagerDisplayName(villager),
                McaCompat.getProfessionId(villager).orElse(null),
                player.level().dimension().location(),
                startTime, OptionalLong.of(startDayTime), villageId,
                accepted.objectives().size(), frozen, situationLink);
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialize(active, accepted, now);
        bindVillagerTargets(player, villager, accepted, active);
        // Validate the exact resolved copy and its locked targets before any external callback.
        if (!JourneyActivation.bindRequiredSites(player, active, accepted)
                || !KingdomQuestLifecycle.bindAtAccept(accepted, active, player, villager)) {
            if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                player.sendSystemMessage(Component.translatable("mcaquests.message.offer_gone", accepted.title(resolver)));
            }
            return false;
        }
        // Exact slot provenance (HIGH-05): reserve ONLY the opportunity recorded in the offered slot
        // at its observed revision. An ordinary non-opportunity slot never claims an unrelated opportunity.
        UUID reservedOpportunity = null;
        if (selectedSlot.hasOpportunity() && player.getServer() != null) {
            var reservation = dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .reserveExactOpportunity(player.getServer(), selectedSlot.opportunityId(),
                            player.getUUID(), selectedSlot.opportunityRevision());
            if (!reservation.accepted()) {
                if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                    player.sendSystemMessage(Component.translatable("mcaquests.ui.recovery.changed"));
                }
                return false;
            }
            reservedOpportunity = reservation.opportunityId();
            active.setOpportunityId(reservedOpportunity);
        }
        if (institutionalBinding != null) {
            Optional<UUID> instance = active.bindInstitutional(institutionalBinding, accepted);
            if (instance.isEmpty() || !InstitutionalCommissionBridge.accepted(
                    player, villager, questId, institutionalBinding, instance.get())) {
                player.sendSystemMessage(Component.translatable("mcaquests.commission.accept_failed"));
                if (reservedOpportunity != null && player.getServer() != null) {
                    dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                            .rollbackVillagerOfferReservation(player.getServer(), reservedOpportunity,
                                    player.getUUID(), active.instance());
                }
                return false;
            }
        }
        // What this copy was accepted against, so a later datapack edit cannot reinterpret its progress.
        QuestDrift.capture(active, accepted);
        active.addSituationSuspendedTicks(situationPausedTicks);
        freezeRandomizedRewards(player, accepted, active);
        bindDestinations(player, villager, accepted, active);
        if (reservedOpportunity != null && player.getServer() != null
                && !dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                        .commitVillagerOfferReservation(player.getServer(), reservedOpportunity,
                                player.getUUID(), active.instance())) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .rollbackVillagerOfferReservation(player.getServer(), reservedOpportunity,
                            player.getUUID(), active.instance());
            return false;
        }
        data.add(active);
        if (villager.isAlive() && player.getServer() != null) {
            dev.otectus.mcaquests.state.DeadGiversData.get(player.getServer()).clearDeath(villagerUuid);
        }
        dev.otectus.mcaquests.quest.guide.GuideProgressEvaluator.evaluateRetroactive(player, active);
        // 1.9.0: acceptance no longer pins a quest. A focus on another task is kept and guidance off
        // stays off; under recommendations a quest just accepted is put forward first, because a quest
        // you accept is almost always the one you mean to do next.
        if (McaQuestsConfig.COMMON.autoTrackNewQuests.get()) {
            GuidanceService.noteAccepted(player, active);
        }
        // Where the giver stood when the quest was accepted: the first lead for the hand-in, should
        // they be in an unloaded chunk when it is finished (1.9.0).
        if (villager.level() instanceof ServerLevel acceptedIn
                && McaQuestsConfig.COMMON.guidanceRememberWhereabouts.get()) {
            data.knownPlaces().observe(villager.getUUID(), active.villagerName().getString(),
                    acceptedIn.dimension().location(), villager.blockPosition(), acceptedIn.getGameTime(),
                    dev.otectus.mcaquests.state.KnownPlaces.Source.ACCEPTED);
        }
        if (active.isInstitutional()
                && !CompletionReceiptDurability.flushInstitutionalAcceptance(player, active)) {
            player.sendSystemMessage(Component.translatable("mcaquests.commission.unverified_save"));
            return false;
        }
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.activateInitialNode(
                player, active, accepted, now);
        if (situationLink != null && player.getServer() != null) {
            SituationSavedData.get(player.getServer()).recordParticipant(situationLink, player.getUUID());
            SituationManager.refreshParticipantRequirements(player, situationLink, data.active());
        }
        MinecraftForge.EVENT_BUS.post(new QuestAcceptedEvent(player, villager, accepted));
        TownsteadLifecycle.dispatch(player, active, villager, TownsteadLifecycle.Phase.ACCEPTED);
        if (McaQuestsConfig.COMMON.followGiverAfterAccept.get()
                && accepted.objectives().stream().noneMatch(EscortEntityObjective.class::isInstance)) {
            McaCompat.setQuestGiverFollow(player, villager, true);
        }
        if (McaQuestsConfig.COMMON.questChatMessages.get()) {
            Component systemFallback = Component.translatable("mcaquests.message.quest_accepted", accepted.title(resolver));
            Component acceptLine = accepted.dialogueOr(QuestDefinition.ACCEPT, systemFallback, resolver);
            Component resolved = QuestDialogueHooks.resolve(player, villager, accepted, QuestDefinition.ACCEPT, acceptLine);
            player.sendSystemMessage(resolved == systemFallback
                    ? resolved
                    : formatSpokenChatLine(McaCompat.getVillagerDisplayName(villager), resolved));
        }
        return true;
    }

    /**
     * Turns an offer down.
     *
     * <p>Until 1.4.3 this did nothing at all. The client sent a real decision and the server dropped it,
     * then re-rendered a menu that was recomputed from a seed nothing about the refusal had changed — so
     * the same three quests came straight back, and the reporter watched a villager re-voice all three
     * offers while refusing to withdraw any of them.
     *
     * <p>What it does now, in order:
     *
     * <ol>
     *   <li>Checks the quest is actually in this villager's offer set for this player. A client can only
     *   decline something it was genuinely offered, exactly as {@code accept} re-validates its id.</li>
     *   <li>Records the refusal and refills that one slot — never the others.</li>
     *   <li>Records {@link QuestHistory.Outcome#DECLINED}, so a pack can offer the gentler version next
     *   time through the {@code mcaquests:quest_declined} condition.</li>
     *   <li>Says the {@code decline} line the quest's author wrote, which had been parsed and thrown away
     *   since the dialogue format was introduced.</li>
     *   <li>Posts {@link QuestDeclinedEvent}.</li>
     * </ol>
     *
     * <p><b>Declining is free.</b> No hearts, no reputation, no failure, no effect on completion counts.
     * The complaint was that it did nothing, not that it should hurt. Declining a situation offer refuses
     * it for this player only and never resolves, fails or cancels the situation for anyone else.
     */
    public static boolean decline(ServerPlayer player, Entity villager, ResourceLocation questId) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(questId);
        if (dataOpt.isEmpty() || defOpt.isEmpty()) {
            return false;
        }
        PlayerQuestData data = dataOpt.get();
        reconcileLiveMenuVillager(player, villager, data);
        if (!OfferSessionService.decline(player, villager, data, questId)) {
            return false; // not on this villager's menu — idempotent, and never trusts the client
        }
        QuestDefinition def = defOpt.get();
        data.history().recordOutcome(def.id(), villager.getUUID(), QuestHistory.Outcome.DECLINED);
        if (McaQuestsConfig.COMMON.questChatMessages.get()) {
            PlaceholderResolver resolver = PlaceholderResolver.forPlayer(player);
            Component systemFallback = Component.translatable("mcaquests.message.quest_declined", def.title(resolver));
            Component declineLine = def.dialogueOr(QuestDefinition.DECLINE, systemFallback, resolver);
            Component resolved = QuestDialogueHooks.resolve(player, villager, def, QuestDefinition.DECLINE, declineLine);
            player.sendSystemMessage(resolved == systemFallback
                    ? resolved
                    : formatSpokenChatLine(McaCompat.getVillagerDisplayName(villager), resolved));
        }
        MinecraftForge.EVENT_BUS.post(new QuestDeclinedEvent(player, villager, def));
        return true;
    }

    public static boolean turnIn(ServerPlayer player, Entity villager, ResourceLocation questId) {
        return turnIn(player, villager, questId, null);
    }

    /**
     * As {@link #turnIn(ServerPlayer, Entity, ResourceLocation)}, for one particular copy when
     * {@code instance} names one (1.8.0).
     *
     * <p>Deliver &amp; complete pays a delivery request that names its copy, and then finishes the quest.
     * With two copies of one quest held at once, finishing "the first complete copy of this quest" could
     * finish the other one — which the player did not ask for and whose own goods it would take — and
     * leave the copy they had just paid still open. A named copy is completed or nothing is.
     */
    public static boolean turnIn(ServerPlayer player, Entity villager, ResourceLocation questId,
                                 @Nullable UUID instance) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(questId);
        if (dataOpt.isEmpty() || defOpt.isEmpty()) {
            return false;
        }
        PlayerQuestData data = dataOpt.get();
        if (data.isReadOnlyPreserved()) {
            return false;
        }
        QuestDefinition base = defOpt.get();
        if (dev.otectus.mcaquests.compat.CrimeBridge.refusesService(player, villager)) {
            return false; // MCA: Crime (1.7.1): nothing is failed or lost; the quest waits for the warrant
        }
        reconcileLiveMenuVillager(player, villager, data);
        for (ActiveQuest candidate : new ArrayList<>(data.active())) {
            if (candidate.questId().equals(questId) && !candidate.rewardClaimed()
                    && (instance == null || candidate.isInstance(instance))) {
                reconcileActiveQuestGiverProfession(player, candidate, data, true);
            }
        }
        // Find a completable copy of this quest that may be turned in at THIS villager (mode-aware). Each
        // copy resolves its own template values, so completion is checked against its concrete objectives.
        Optional<ActiveQuest> activeOpt = selectTurnInCopy(data.active(), questId, instance,
                aq -> canTurnInAt(aq, base, villager) && isComplete(player, aq.resolve(base), aq));
        return activeOpt.filter(active ->
                completeQuest(player, villager, active.resolve(base), active, data)).isPresent();
    }

    /**
     * The copy a turn-in means: the one {@code instance} names when it names one, otherwise the first
     * unclaimed copy of {@code questId} that {@code completable} accepts. A named copy that cannot be
     * completed is not swapped for another one.
     */
    static Optional<ActiveQuest> selectTurnInCopy(List<ActiveQuest> active, ResourceLocation questId,
                                                  @Nullable UUID instance,
                                                  java.util.function.Predicate<ActiveQuest> completable) {
        return active.stream()
                .filter(aq -> aq.questId().equals(questId) && !aq.rewardClaimed())
                .filter(aq -> instance == null || aq.isInstance(instance))
                .filter(completable)
                .findFirst();
    }

    /** Auto-completion for {@link TurnInMode#SELF_COMPLETE} quests; called from the progress tick. */
    public static void selfComplete(ServerPlayer player, ActiveQuest active) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(active.questId());
        if (dataOpt.isEmpty() || defOpt.isEmpty() || active.rewardClaimed()
                || !dataOpt.get().active().contains(active)) {
            return;
        }
        QuestDefinition def = active.resolve(defOpt.get());
        if (def.turnIn().mode() != TurnInMode.SELF_COMPLETE || !isComplete(player, def, active)) {
            return;
        }
        completeQuest(player, resolveGiver(player, active), def, active, dataOpt.get());
        syncLog(player);
    }

    /**
     * Rolls every randomized reward on a freshly accepted quest and stores the result on {@code active},
     * so the amount the player is shown is the amount they are eventually paid. Runs once, here, at the
     * single point a quest becomes active — the menu, the log, reconnects, and turn-in all read the stored
     * value, so there is no way to reroll a payout by reopening the UI or retrying a packet.
     *
     * <p>A quest whose {@code currency} reward declares no difficulty inherits the quest's own
     * {@code difficulty} band, which is what lets a datapack set difficulty once at the top level.
     */
    private static void freezeRandomizedRewards(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        freezeRandomizedRewards(player.getRandom(), def, active);
    }

    /** Freezes randomized currency/item-pool outcome rewards once on first binding of {@code node}. */
    public static void freezeNodeRewards(RandomSource random, QuestDefinition def, ActiveQuest active,
                                         dev.otectus.mcaquests.narrative.graph.QuestGraphNode node) {
        if (random == null || def == null || active == null || node == null || node.outcomeRewards().isEmpty()) {
            return;
        }
        List<QuestReward> rewards = node.outcomeRewards();
        for (int i = 0; i < rewards.size(); i++) {
            if (rewards.get(i) instanceof CurrencyReward currency) {
                CurrencyReward effective = inheritDifficulty(currency, def);
                CurrencyReward.FrozenCurrency frozen = effective.freeze(random);
                active.freezeNodeCurrencyReward(node.nodeId(), i, frozen.amount(), frozen.itemId());
            } else if (rewards.get(i) instanceof ItemPoolReward pool) {
                int choice = pool.pick(random);
                if (choice >= 0) {
                    active.freezeNodeReward(node.nodeId(), i, choice);
                }
            }
        }
    }

    static void freezeRandomizedRewards(RandomSource random, QuestDefinition def, ActiveQuest active) {
        List<QuestReward> rewards = def.rewards();
        for (int i = 0; i < rewards.size(); i++) {
            if (rewards.get(i) instanceof CurrencyReward currency) {
                CurrencyReward effective = inheritDifficulty(currency, def);
                CurrencyReward.FrozenCurrency frozen = effective.freeze(random);
                active.freezeCurrencyReward(i, frozen.amount(), frozen.itemId());
            } else if (rewards.get(i) instanceof ItemPoolReward pool) {
                int choice = pool.pick(random);
                if (choice >= 0) {
                    active.freezeReward(i, choice);
                }
            }
        }
    }

    /**
     * Binds every villager-targeted objective to one concrete villager, once, at accept time — the same
     * freeze-and-never-reroll contract {@link #freezeRandomizedRewards} gives payouts.
     *
     * <p>This is what makes a family quest name a real person. {@code "mode": "family"} resolves through
     * MCA's family tree, which <em>prefers whichever relative is currently loaded</em>; without a binding a
     * giver with two children could have the quest log naming one, the highlight glowing another, and the
     * hand-off crediting either. Binding reads the persistent family tree, so it works even when the
     * relative is nowhere near a loaded chunk.
     *
     * <p>Only {@code family} mode is bound here: {@code self} and {@code uuid} already name one villager,
     * and {@code profession} deliberately stays live so a quest does not dead-end when the smith it happened
     * to pick wanders off. Anything that cannot resolve now is left unbound and binds lazily on its first
     * resolution (see {@code ObjectiveSupport.resolveLocked}), which is also how quests accepted before
     * this existed pick up a binding.
     */
    /**
     * Fixes where each anchored objective's work happens, now, from the giver the player is talking to
     * and the world they are both in (1.8.1).
     *
     * <p>A village anchor used to be resolved again on every poll — through a giver who could unload,
     * and for {@code nearest_village} then from the player's own position — so the same accepted job
     * could come to mean a different village. Binding here means walking away, an unloaded giver and a
     * restart all leave it where it was. A village search that cannot finish this tick keeps its origin
     * and finishes later from there. Cure objectives also read the villager's infection now, so a cure
     * given in the first second after accepting is not lost.
     */
    private static void bindDestinations(ServerPlayer player, Entity villager, QuestDefinition def,
                                         ActiveQuest active) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            QuestObjective objective = objectives.get(i);
            if (JourneyActivation.waiting(def, active, i)
                    || (active.graphState() != null && !dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                            .activeObjectiveIndices(def, active).contains(i))) continue;
            if (active.graphState() == null) JourneyActivation.start(player, active, def, i);
            for (dev.otectus.mcaquests.quest.target.LocationAnchor anchor : acceptedAnchors(objective)) {
                try {
                    anchor.bindAtAccept(player, active, villager, level);
                } catch (RuntimeException failure) {
                    // Binding is an improvement, never a reason to refuse the quest: an anchor that could
                    // not bind now binds on first use, as before 1.8.1.
                    McaQuests.LOGGER.warn("[MCA: Quests] Could not bind the destination of '{}' objective[{}] "
                            + "at acceptance; it will be bound on first use", def.id(), i, failure);
                }
            }
            if (objective instanceof dev.otectus.mcaquests.quest.objective.CureVillagerObjective cure) {
                cure.prime(player, active, active.progress(i), level);
            }
        }
    }

    /** The anchors an objective's own work is measured against (not navigation-only source hints). */
    static List<dev.otectus.mcaquests.quest.target.LocationAnchor> acceptedAnchors(QuestObjective objective) {
        if (objective instanceof dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective build) {
            return List.of(build.location());
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.DefendLocationObjective defend) {
            return List.of(defend.location());
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.ReachLocationObjective reach) {
            return List.of(reach.location());
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.EscortEntityObjective escort) {
            return List.of(escort.destination());
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.BreedAnimalsObjective breed) {
            return breed.near().stream().toList();
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.TameAnimalObjective tame) {
            return tame.near().stream().toList();
        }
        if (objective instanceof dev.otectus.mcaquests.quest.objective.InstallAtSiteObjective install) {
            return List.of(install.location());
        }
        return List.of();
    }

    private static void bindVillagerTargets(ServerPlayer player, Entity villager, QuestDefinition def,
                                            ActiveQuest active) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            QuestObjective objective = objectives.get(i);
            VillagerTarget selector;
            if (objective instanceof VillagerTargeted targeted) {
                selector = targeted.targetSelector();
            } else if (objective instanceof dev.otectus.mcaquests.quest.objective.TradeWithVillagerObjective trade
                    && trade.villager().isPresent()) {
                // Every named trade partner, not only an office holder (1.8.1): a family merchant is bound
                // at accept like every other family target, so the person traded with is the person asked.
                selector = trade.villager().get();
            } else {
                continue;
            }
            switch (selector.mode()) {
                // Binds the relative who satisfies the target's own require, not merely the first entry
                // in MCA's walk. Without the filter this wrote whatever came back — including a UUID with
                // no body anywhere in the world — into the objective's progress, permanently.
                //
                // selectRelativeForBinding, not selectRelative: the gate that let this quest be offered
                // ran when the villager's offers were drawn, and since 1.4.3 those are remembered rather
                // than recomputed. A "require": "nearby" relative has usually stopped being nearby by the
                // time the player accepts, and binding nothing left the objective uncreditable in
                // silence. Failing to bind at all is now a WARN, because it means the quest is about
                // somebody who cannot be found and the player should be told, not left at 0/1.
                case FAMILY -> {
                    java.util.Optional<UUID> bound = selector.selectRelativeForBinding(villager, level);
                    if (bound.isPresent()) {
                        active.progress(i).setTargetUuid(bound.get());
                    } else {
                        McaQuests.LOGGER.warn("[MCA: Quests] Quest '{}' objective[{}] names a {} of its "
                                        + "giver requiring '{}', and no such relative could be bound at "
                                        + "accept. The objective will report its target as unavailable "
                                        + "rather than sitting at 0.", def.id(), i,
                                selector.effectiveRelation(), selector.effectiveRequire());
                    }
                }
                // A situation offer's focal villager is fixed the moment the quest is accepted, so a
                // second infection opening later cannot silently re-point a quest already in progress.
                case SITUATION_FOCUS -> SituationFocus
                        .focalVillager(level.getServer(), active.situationInstance().orElse(null))
                        .ifPresent(active.progress(i)::setTargetUuid);
                // The person holding the office at accept, not the office. A crown that changes hands
                // mid-quest must not silently re-point an escort at whoever is on the throne now.
                case CAPITAL_ROLE -> selector.selectRelativeForBinding(villager, level)
                        .ifPresent(active.progress(i)::setTargetUuid);
                default -> {
                }
            }
        }
        freezeTownsteadBaselines(player, def, active, level);
    }

    /**
     * Takes the starting reading for every objective that measures a change, at the moment of accepting
     * rather than on the first poll a second later -- long enough for a player to hand over the bread
     * that the quest is about to ask them for (Townstead spec 5.2).
     */
    private static void freezeTownsteadBaselines(ServerPlayer player, QuestDefinition def,
                                                 ActiveQuest active, ServerLevel level) {
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            if (objectives.get(i) instanceof TownsteadObjective townstead) {
                townstead.freezeBaseline(player, active, active.progress(i), level);
            }
        }
    }

    /**
     * Plans the one transaction that pays every outstanding item delivery on this quest, telling the
     * player when a hand-over is refused for a reason they can do something about.
     *
     * <p>The planning itself belongs to {@link DeliveryService#planTurnIn}, so turn-in reserves goods
     * under the same slot policy, the same outstanding-units clamp and the same ledger rules as the
     * Deliver button and MCA's Gift. What stays here is the one thing that is the quest manager's:
     * committing that transaction at the right point of the turn-in, between claiming the reward slot
     * and paying the rewards.
     */
    private static dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan prepareSettlement(
            ServerPlayer player, QuestDefinition def, ActiveQuest active, @Nullable Entity giver) {
        dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan settlement =
                dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan.planTurnIn(player, def, active, giver);
        if (!settlement.isPlanned() && settlement.refusedDestination() != null) {
            player.sendSystemMessage(settlement.refusedDestination().refusalReason(player, giver));
        }
        return settlement;
    }

    /**
     * True when every Townstead reward on this quest could be applied right now. Only consulted when
     * {@code rewardFailureBlocksCompletion} is on; otherwise a reward that cannot apply logs once and
     * the turn-in proceeds.
     */
    private static boolean townsteadRewardsCanApply(ServerPlayer player, QuestDefinition def,
                                                    @Nullable Entity giver) {
        for (QuestReward reward : def.rewards()) {
            if (reward instanceof TownsteadReward townstead
                    && townstead.enabledByConfig()
                    && !townstead.canApply(player, giver)) {
                return false;
            }
        }
        return true;
    }

    /** What the quest knew about its giver, for the rewards that can still be granted without it. */
    private static QuestReward.RewardContext rewardContext(ActiveQuest active, QuestDefinition def) {
        return new QuestReward.RewardContext(active.villagerUuid(), active.villagerName(),
                active.dimension(), active.villageId(), def.id(),
                // This copy of the quest, so a reward whose effect must land once per acceptance —
                // and again on the next acceptance of a repeatable quest — has an identity to key on
                // (1.7.0). Minted here rather than read through instanceIfPresent(): this runs inside
                // the turn-in, which is already writing the quest state, and a key that fell back to
                // "no instance" would make two runs of a repeatable quest look like one operation.
                java.util.Optional.of(active.instance()));
    }

    /**
     * Runs one reward's grant with its failures contained. The objective items are already consumed and
     * {@code rewardClaimed} is already set by the time rewards run, so a reward that throws — an add-on's,
     * most plausibly — used to strand the quest claimed but un-completable. The rest are still paid.
     *
     * <p>Since 1.7.0 the failed reward is also <b>held</b> on the player ({@link HeldQuestReward}) rather
     * than lost, so an operator can pay it once the cause is fixed ({@code /mcaquests rewards retry}). It
     * is never retried automatically: a reward that threw may already have paid part of itself.
     */
    /** Structured outcome for operator held-reward retries (LOW-06, HIGH-09). */
    public enum RetryStatus {
        PAID,
        REFUSED_NOT_FOUND,
        REFUSED_INVALID,
        REFUSED_UNLOADED,
        REFUSED_DRIFTED,
        REFUSED_NEEDS_REVIEW,
        REFUSED_ALREADY_PAID,
        FAILED_AGAIN
    }

    public record RetryResult(RetryStatus status, Component message) {
        public boolean paid() {
            return status == RetryStatus.PAID;
        }
    }

    private static final class ActiveRowFrame {
        final dev.otectus.mcaquests.state.RewardGrantLedger.Source source;
        final String nodeId;
        final int index;
        final OptionalInt frozen;
        final Optional<String> frozenItem;
        final boolean retrying;
        boolean heldUnpaidDuringRun;

        ActiveRowFrame(dev.otectus.mcaquests.state.RewardGrantLedger.Source source, String nodeId, int index,
                       OptionalInt frozen, Optional<String> frozenItem, boolean retrying) {
            this.source = source;
            this.nodeId = nodeId == null ? "" : nodeId;
            this.index = index;
            this.frozen = frozen == null ? OptionalInt.empty() : frozen;
            this.frozenItem = frozenItem == null ? Optional.empty() : frozenItem;
            this.retrying = retrying;
        }
    }

    private static final ThreadLocal<ActiveRowFrame> ACTIVE_REWARD_ROW = new ThreadLocal<>();

    /**
     * Server-owned reward row executor for both base and graph node outcome rewards (HIGH-09, MED-15).
     * Persists APPLYING before execution and PAID / UNPAID / REVIEW afterwards.
     */
    private static void grantRewardRow(ServerPlayer player, PlayerQuestData data,
                                       @Nullable Entity grantVillager, QuestDefinition def,
                                       ActiveQuest active,
                                       dev.otectus.mcaquests.state.RewardGrantLedger.Source source,
                                       String nodeId, int rewardIndex, QuestReward reward,
                                       QuestReward.RewardContext context) {
        UUID instance = active.instance();
        String safeNode = nodeId == null ? "" : nodeId;
        if (data.rewardGrants().isPaid(instance, source, safeNode, rewardIndex)) {
            return; // duplicate PAID is a no-op
        }
        String fingerprint = DefinitionFingerprint.of(
                dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward).orElse("");
        OptionalInt frozen = OptionalInt.empty();
        Optional<String> frozenItem = Optional.empty();
        Runnable runner;
        if (reward instanceof CurrencyReward currency) {
            OptionalInt frozenAmount = source == dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE
                    ? active.frozenReward(rewardIndex)
                    : active.frozenNodeReward(safeNode, rewardIndex);
            if (frozenAmount.isPresent()) {
                Optional<String> fItem = source == dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE
                        ? active.frozenRewardItem(rewardIndex)
                        : active.frozenNodeRewardItem(safeNode, rewardIndex);
                frozen = frozenAmount;
                frozenItem = fItem;
                final int amt = frozenAmount.getAsInt();
                final Optional<String> fi = fItem;
                runner = () -> currency.grantFrozen(player, amt, fi);
            } else {
                CurrencyReward effective = inheritDifficulty(currency, def);
                runner = () -> effective.grant(player, grantVillager, context);
            }
        } else if (reward instanceof ItemPoolReward pool) {
            OptionalInt frozenChoice = source == dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE
                    ? active.frozenReward(rewardIndex)
                    : active.frozenNodeReward(safeNode, rewardIndex);
            int choice = pool.clamp(frozenChoice.isPresent() ? frozenChoice.getAsInt()
                    : pool.pick(player.getRandom()));
            frozen = OptionalInt.of(choice);
            runner = () -> pool.grantChoice(player, choice);
        } else {
            runner = () -> reward.grant(player, grantVillager, context);
        }

        var applyingRow = new dev.otectus.mcaquests.state.RewardGrantLedger.Row(
                instance, source, safeNode, rewardIndex, fingerprint,
                dev.otectus.mcaquests.state.RewardGrantLedger.Status.APPLYING, frozen, frozenItem);
        data.rewardGrants().put(applyingRow);

        ActiveRowFrame frame = new ActiveRowFrame(source, safeNode, rewardIndex, frozen, frozenItem, false);
        ActiveRowFrame previous = ACTIVE_REWARD_ROW.get();
        ACTIVE_REWARD_ROW.set(frame);
        dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.beginRowObservation();
        try {
            runner.run();
            dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.endRowObservation();
            if (frame.heldUnpaidDuringRun) {
                data.rewardGrants().put(applyingRow.withStatus(
                        dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID));
            } else {
                data.rewardGrants().put(applyingRow.withStatus(
                        dev.otectus.mcaquests.state.RewardGrantLedger.Status.PAID));
            }
        } catch (Throwable t) {
            var observed = dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.endRowObservation();
            boolean cleanUnpaid = t instanceof dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.UnpaidRewardException
                    || observed == dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.ExecutionOutcome.UNPAID;
            var nextStatus = cleanUnpaid
                    ? dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID
                    : dev.otectus.mcaquests.state.RewardGrantLedger.Status.REVIEW;
            data.rewardGrants().put(applyingRow.withStatus(nextStatus));
            McaQuests.LOGGER.error("[MCA: Quests] reward {} ({}:{}#{}) of '{}' threw ({}); continuing with the rest",
                    rewardName(reward), source.serializedName(), safeNode, rewardIndex, def.id(),
                    nextStatus.serializedName(), t);
            data.tryHoldReward(new HeldQuestReward(def.id(),
                    Optional.of(instance), rewardIndex, rewardName(reward), fingerprint,
                    frozen, player.level().getGameTime(), String.valueOf(t),
                    Optional.of(context), frozenItem, source, safeNode, nextStatus, ""));
            if (nextStatus == dev.otectus.mcaquests.state.RewardGrantLedger.Status.REVIEW) {
                player.sendSystemMessage(Component.translatable("mcaquests.ui.recovery.review"));
            } else {
                player.sendSystemMessage(Component.translatable("mcaquests.reward.failed",
                        Component.literal(rewardName(reward))));
            }
        } finally {
            if (previous != null) {
                ACTIVE_REWARD_ROW.set(previous);
            } else {
                ACTIVE_REWARD_ROW.remove();
            }
        }
    }

    private static int countPotentiallyHeldRows(QuestDefinition def, List<QuestReward> nodeRewards) {
        int count = 0;
        for (QuestReward reward : def.rewards()) {
            if (!(reward instanceof FactionStandingReward)) {
                count++;
            }
        }
        count += nodeRewards.size();
        return count;
    }

    private static void pruneReconciledGrantRows(PlayerQuestData data) {
        java.util.Set<UUID> pinned = new java.util.HashSet<>();
        for (ActiveQuest aq : data.active()) {
            aq.instanceIfPresent().ifPresent(pinned::add);
        }
        for (HeldQuestReward held : data.heldRewards()) {
            held.instance().ifPresent(pinned::add);
        }
        data.rewardGrants().pruneTerminalInstances(pinned);
    }

    /**
     * What accepting the current definition would do to each drifted copy of a player's quest (1.7.0).
     * Read-only. Progress is kept by position, so the lines say which count lands on which objective.
     */
    public static List<Component> previewRebase(ServerPlayer player, ResourceLocation questId) {
        List<Component> out = new ArrayList<>();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        QuestDefinition base = QuestDefinitions.resolve(questId).orElse(null);
        if (data == null || base == null) {
            out.add(Component.literal("Nothing to rebase: " + player.getScoreboardName() + " has no loaded quest '"
                    + questId + "'."));
            return out;
        }
        for (ActiveQuest active : data.active()) {
            if (!active.questId().equals(questId)) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            boolean drifted = QuestDrift.drifted(active, def);
            out.add(Component.literal(questId + " from " + active.villagerUuid() + ": "
                    + (drifted ? "DRIFTED — accepted with " + active.objectiveFingerprints().size()
                    + " objective(s), the definition now has " + def.objectives().size()
                    : "matches its definition; nothing to do")));
            if (!drifted) {
                continue;
            }
            for (int i = 0; i < def.objectives().size(); i++) {
                out.add(Component.literal("  [" + i + "] progress " + active.progress(i).count() + " -> ")
                        .append(def.objectives().get(i).describe()));
            }
        }
        if (out.isEmpty()) {
            out.add(Component.literal(player.getScoreboardName() + " holds no copy of '" + questId + "'."));
        } else {
            out.add(Component.literal("Back up the world first. To accept the current definition, keeping each "
                    + "count at its position: /mcaquests quest rebase " + player.getScoreboardName() + " "
                    + questId + " confirm"));
        }
        return out;
    }

    /** Accepts the current definition for every drifted copy of the quest (1.7.0). */
    public static Component applyRebase(ServerPlayer player, ResourceLocation questId) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        QuestDefinition base = QuestDefinitions.resolve(questId).orElse(null);
        if (data == null || base == null) {
            return Component.literal("Nothing was changed: no loaded quest '" + questId + "'.");
        }
        int rebased = 0;
        for (ActiveQuest active : data.active()) {
            if (active.questId().equals(questId)) {
                QuestDefinition def = active.resolve(base);
                if (QuestDrift.drifted(active, def)) {
                    QuestDrift.capture(active, def);
                    rebased++;
                }
            }
        }
        if (rebased > 0) {
            McaQuests.LOGGER.info("[MCA: Quests] rebased {} copy(ies) of '{}' for {} onto the current definition",
                    rebased, questId, player.getScoreboardName());
            syncLog(player);
        }
        return Component.literal("Rebased " + rebased + " copy(ies) of '" + questId + "' for "
                + player.getScoreboardName() + ".");
    }

    /**
     * What releasing each held copy of a player's quest would do (1.8.0). Read-only.
     *
     * <p>A copy is held when an item hand-over for it failed and could not be verified undone: nothing was
     * credited for it, and the goods may or may not have left the player. Only an operator who has looked
     * at the inventories can say which, so the preview names what happened and asks them to look first.
     */
    public static List<Component> previewRelease(ServerPlayer player, ResourceLocation questId) {
        List<Component> out = new ArrayList<>();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data != null) {
            for (ActiveQuest active : data.active()) {
                if (active.questId().equals(questId) && active.transactionFault().isPresent()) {
                    out.add(Component.literal(questId + " copy " + active.instance() + " from "
                            + active.villagerUuid() + ": HELD — " + active.transactionFault().get()
                            + (active.rewardClaimed() ? " (its turn-in claim is still set; no reward was paid)" : "")));
                }
            }
        }
        if (out.isEmpty()) {
            out.add(Component.literal(player.getScoreboardName() + " holds no copy of '" + questId
                    + "' that is held for review."));
        } else {
            out.add(Component.literal("Check " + player.getScoreboardName() + "'s inventory and the recipient's first: "
                    + "the failed hand-over credited nothing, and releasing refunds and charges nothing. To let the "
                    + "copy take deliveries and be turned in again: /mcaquests quest release "
                    + player.getScoreboardName() + " " + questId + " confirm"));
        }
        return out;
    }

    /** Releases every held copy of the quest (1.8.0): clears the hold and a turn-in claim it left set. */
    public static Component applyRelease(ServerPlayer player, ResourceLocation questId) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        int released = 0;
        if (data != null) {
            for (ActiveQuest active : data.active()) {
                if (active.questId().equals(questId) && active.transactionFault().isPresent()) {
                    McaQuests.LOGGER.info("[MCA: Quests] releasing {}'s held copy {} of '{}' ({})",
                            player.getScoreboardName(), active.instance(), questId, active.transactionFault().get());
                    active.setTransactionFault(null);
                    active.setRewardClaimed(false);
                    active.setReadyNotified(false);
                    released++;
                }
            }
        }
        if (released > 0) {
            syncLog(player);
        }
        return Component.literal("Released " + released + " held copy(ies) of '" + questId + "' for "
                + player.getScoreboardName() + ".");
    }

    /**
     * Pays one held reward again from the current definition (1.7.0, hardened in 2.0.3).
     * Delegating adapter preserving the historical component-returning signature.
     */
    public static Component retryHeldReward(ServerPlayer player, int heldIndex) {
        return retryHeldRewardDetailed(player, heldIndex).message();
    }

    /**
     * Structured operator retry for one held reward. Validates index bounds, source locator,
     * REVIEW vs UNPAID status, definition presence, fingerprint equality, and guard dedup state
     * before confirming payment. Never auto-retries uncertain external REVIEW entries.
     */
    public static RetryResult retryHeldRewardDetailed(ServerPlayer player, int heldIndex) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        int displayNum = heldIndex + 1;
        if (data == null || heldIndex < 0 || heldIndex >= data.heldRewards().size()) {
            return new RetryResult(RetryStatus.REFUSED_NOT_FOUND,
                    Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "not_found"));
        }
        HeldQuestReward held = data.heldRewards().get(heldIndex);
        if (!held.hasValidLocator()) {
            return new RetryResult(RetryStatus.REFUSED_INVALID,
                    Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum,
                            "invalid_locator:" + held.malformedReason()));
        }
        if (held.requiresReview()) {
            return new RetryResult(RetryStatus.REFUSED_NEEDS_REVIEW,
                    Component.translatable("mcaquests.ui.recovery.review"));
        }
        if (held.instance().isPresent()) {
            var existingRow = data.rewardGrants().get(
                    held.instance().get(), held.source(), held.nodeId(), held.rewardIndex());
            if (existingRow.isPresent()) {
                var st = existingRow.get().status();
                if (st == dev.otectus.mcaquests.state.RewardGrantLedger.Status.PAID) {
                    return new RetryResult(RetryStatus.REFUSED_ALREADY_PAID,
                            Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "already_paid"));
                }
                if (st == dev.otectus.mcaquests.state.RewardGrantLedger.Status.REVIEW
                        || st == dev.otectus.mcaquests.state.RewardGrantLedger.Status.APPLYING) {
                    return new RetryResult(RetryStatus.REFUSED_NEEDS_REVIEW,
                            Component.translatable("mcaquests.ui.recovery.review"));
                }
            }
        }
        QuestDefinition def = QuestDefinitions.resolve(held.questId()).orElse(null);
        List<QuestReward> targetRewards = null;
        if (def != null) {
            if (held.source() == dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE) {
                targetRewards = def.rewards();
            } else {
                targetRewards = def.narrativeMeta()
                        .flatMap(dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta::graph)
                        .flatMap(g -> g.node(held.nodeId()))
                        .map(dev.otectus.mcaquests.narrative.graph.QuestGraphNode::outcomeRewards)
                        .orElse(null);
            }
        }
        if (def == null || targetRewards == null
                || held.rewardIndex() < 0 || held.rewardIndex() >= targetRewards.size()) {
            return new RetryResult(RetryStatus.REFUSED_UNLOADED,
                    Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "unloaded"));
        }
        QuestReward reward = targetRewards.get(held.rewardIndex());
        String nowFp = DefinitionFingerprint.of(
                dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward).orElse("");
        if (held.fingerprint().isEmpty() || !held.fingerprint().equals(nowFp)) {
            return new RetryResult(RetryStatus.REFUSED_DRIFTED,
                    Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "definition_changed"));
        }
        dev.otectus.mcaquests.state.RewardGrantLedger.Row applyingRow = held.instance().map(inst ->
                new dev.otectus.mcaquests.state.RewardGrantLedger.Row(
                        inst, held.source(), held.nodeId(), held.rewardIndex(), nowFp,
                        dev.otectus.mcaquests.state.RewardGrantLedger.Status.APPLYING,
                        held.frozen(), held.frozenItem())).orElse(null);
        if (applyingRow != null) {
            data.rewardGrants().put(applyingRow);
        }
        ActiveRowFrame frame = new ActiveRowFrame(held.source(), held.nodeId(), held.rewardIndex(),
                held.frozen(), held.frozenItem(), true);
        ActiveRowFrame previous = ACTIVE_REWARD_ROW.get();
        ACTIVE_REWARD_ROW.set(frame);
        dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.beginRowObservation();
        try {
            if (reward instanceof CurrencyReward currency && held.frozen().isPresent()) {
                currency.grantFrozen(player, held.frozen().getAsInt(), held.frozenItem());
            } else if (reward instanceof CurrencyReward currency) {
                inheritDifficulty(currency, def).grant(player, null);
            } else if (reward instanceof ItemPoolReward pool && held.frozen().isPresent()) {
                pool.grantChoice(player, pool.clamp(held.frozen().getAsInt()));
            } else if (held.context().isPresent()) {
                QuestReward.RewardContext context = held.context().get();
                ServerLevel level = context.level(player);
                Entity giver = level == null ? null : level.getEntity(context.giverUuid());
                reward.grant(player, giver, context);
            } else {
                reward.grant(player, null);
            }
            var observed = dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.endRowObservation();
            if (observed == dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.ExecutionOutcome.ALREADY_PAID) {
                if (applyingRow != null) {
                    data.rewardGrants().put(applyingRow.withStatus(
                            dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID));
                }
                return new RetryResult(RetryStatus.REFUSED_ALREADY_PAID,
                        Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "already_paid"));
            }
            if (frame.heldUnpaidDuringRun) {
                if (applyingRow != null) {
                    data.rewardGrants().put(applyingRow.withStatus(
                            dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID));
                }
                return new RetryResult(RetryStatus.FAILED_AGAIN,
                        Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum, "still_unpaid"));
            }
            if (applyingRow != null) {
                data.rewardGrants().put(applyingRow.withStatus(
                        dev.otectus.mcaquests.state.RewardGrantLedger.Status.PAID));
            }
            data.removeHeldReward(heldIndex);
            return new RetryResult(RetryStatus.PAID,
                    Component.translatable("mcaquests.ui.recovery.retry_paid",
                            displayNum, held.rewardType(), player.getScoreboardName()));
        } catch (Throwable t) {
            var observed = dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.endRowObservation();
            boolean cleanUnpaid = t instanceof dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.UnpaidRewardException
                    || observed == dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard.ExecutionOutcome.UNPAID;
            var nextStatus = cleanUnpaid
                    ? dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID
                    : dev.otectus.mcaquests.state.RewardGrantLedger.Status.REVIEW;
            if (applyingRow != null) {
                data.rewardGrants().put(applyingRow.withStatus(nextStatus));
            }
            McaQuests.LOGGER.error("[MCA: Quests] retried reward {} of '{}' threw again ({})", held.rewardType(),
                    held.questId(), nextStatus.serializedName(), t);
            return new RetryResult(nextStatus == dev.otectus.mcaquests.state.RewardGrantLedger.Status.REVIEW
                    ? RetryStatus.REFUSED_NEEDS_REVIEW : RetryStatus.FAILED_AGAIN,
                    Component.translatable("mcaquests.ui.recovery.retry_refused", displayNum,
                            nextStatus.serializedName()));
        } finally {
            if (previous != null) {
                ACTIVE_REWARD_ROW.set(previous);
            } else {
                ACTIVE_REWARD_ROW.remove();
            }
        }
    }

    /**
     * Holds one reward that reported, rather than threw, a failure that a later attempt could fix (1.8.2):
     * works for both base rewards and graph node outcome rewards via the active row locator.
     */
    public static void holdUnpaidReward(ServerPlayer player, QuestReward reward, QuestReward.RewardContext context,
                                        String error) {
        if (context == null || context.instance().isEmpty()) {
            return;
        }
        ActiveRowFrame frame = ACTIVE_REWARD_ROW.get();
        if (frame != null) {
            frame.heldUnpaidDuringRun = true;
            if (frame.retrying) {
                return; // already held; retry will leave existing entry in place
            }
            QuestCapabilities.get(player).ifPresent(data -> data.tryHoldReward(new HeldQuestReward(
                    context.questId(), context.instance(), frame.index, rewardName(reward),
                    DefinitionFingerprint.of(dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward).orElse(""),
                    frame.frozen, player.level().getGameTime(), error, Optional.of(context),
                    frame.frozenItem, frame.source, frame.nodeId,
                    dev.otectus.mcaquests.state.RewardGrantLedger.Status.UNPAID, "")));
            return;
        }
        QuestDefinition def = QuestDefinitions.resolve(context.questId()).orElse(null);
        int index = def == null ? -1 : def.rewards().indexOf(reward);
        if (index < 0) {
            McaQuests.LOGGER.debug("[MCA: Quests] reward {} of '{}' could not be held: it is no longer in the definition",
                    rewardName(reward), context.questId());
            return;
        }
        QuestCapabilities.get(player).ifPresent(data -> data.tryHoldReward(new HeldQuestReward(context.questId(),
                context.instance(), index, rewardName(reward),
                DefinitionFingerprint.of(dev.otectus.mcaquests.quest.reward.RewardTypes.CODEC, reward).orElse(""),
                OptionalInt.empty(), player.level().getGameTime(), error, Optional.of(context))));
    }

    private static String rewardName(QuestReward reward) {
        try {
            return reward.type().id().toString();
        } catch (Throwable t) {
            return reward.getClass().getSimpleName();
        }
    }

    /** {@code currency} with the quest's difficulty band filled in when it declares none of its own. */
    private static CurrencyReward inheritDifficulty(CurrencyReward currency, QuestDefinition def) {
        return currency.withFallbackDifficulty(def.difficulty());
    }

    /**
     * Atomic, idempotent completion. Claims the reward slot first (blocks packet-spam dup), consumes
     * objective items, then grants rewards (hearts last), records cooldown/completion, and removes the
     * quest. {@code grantVillager} receives the hearts reward (may be null if the giver is gone).
     */
    private static boolean completeQuest(ServerPlayer player, Entity grantVillager,
                                         QuestDefinition def, ActiveQuest active, PlayerQuestData data) {
        if (active.rewardClaimed() || !data.active().contains(active)) {
            return false;
        }
        if (reconcileActiveQuestGiverProfession(player, active, data, true)) {
            return false;
        }
        QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
        if (!active.institutionalShapeMatches(current)) {
            if (active.isInstitutional() || (current != null && current.institutionalCommission())) {
                player.sendSystemMessage(Component.translatable("mcaquests.commission.terms_unavailable"));
            }
            return false;
        }
        boolean institutional = active.isInstitutional();
        boolean external = active.isExternal();
        if (institutional) {
            Entity issuer = resolveGiver(player, active);
            if (issuer == null) {
                player.sendSystemMessage(Component.translatable("mcaquests.commission.issuer_unavailable"));
                return false;
            }
            String refusal = InstitutionalCommissionBridge.validate(player, issuer, active.questId(),
                    active.institutionalBinding(), true);
            if (!refusal.isEmpty()) {
                player.sendSystemMessage(InstitutionalCommissionBridge.message(refusal));
                return false;
            }
            ItemReward payment = (ItemReward) def.rewards().get(0);
            if (!ItemRewardDelivery.canFitExactly(player, payment.item(), payment.count())) {
                player.sendSystemMessage(Component.translatable("mcaquests.commission.make_room"));
                return false;
            }
        }
        if (KingdomQuestLifecycle.activeStatus(def, active, player, resolveGiver(player, active))
                != KingdomQuestLifecycle.ActiveStatus.ALLOW) {
            return false;
        }
        if (active.transactionFault().isPresent()) {
            // Held after a hand-over that could not be verified undone (1.8.0); an operator releases it.
            player.sendSystemMessage(DeliveryResult.TRANSFER_UNRESOLVED.message());
            return false;
        }
        // Optional strictness (Townstead spec 5.5). Off by default, because refusing a turn-in the
        // player has already earned is worse than quietly skipping the villager-facing half of the
        // reward -- but a server that would rather the quest waited can say so.
        if (McaQuestsConfig.COMMON.townsteadRewardFailureBlocksCompletion.get()
                && !townsteadRewardsCanApply(player, def, grantVillager)) {
            return false;
        }
        long now = ((ServerLevel) player.level()).getGameTime();
        if (institutional && (!data.hasActiveCompletionReceiptConsumer(
                dev.otectus.mcaquests.api.McaQuestsApi.institutionalCompletionConsumer(), now)
                || !data.canCaptureCompletionReceipt(now))) {
            player.sendSystemMessage(Component.translatable("mcaquests.commission.receipts_unavailable"));
            return false;
        }
        // A polling add-on opts this player into receipts. Standalone MCA: Quests never accumulates an
        // outbox merely because a possible future consumer could be installed. Once subscribed, refuse
        // before delivery or rewards rather than evict evidence its frozen consumer cohort has not acked.
        boolean captureCompletionReceipt = institutional || external || data.shouldCaptureCompletionReceipt(now);
        if (captureCompletionReceipt && !data.canCaptureCompletionReceipt(active, now)) {
            McaQuests.LOGGER.error("[MCA: Quests] Refusing completion of '{}' for {}: completion receipt "
                    + "outbox status is {}", def.id(), player.getUUID(), data.completionReceiptStatus());
            player.sendSystemMessage(Component.translatable("mcaquests.message.completion_receipts_unavailable"));
            return false;
        }
        // Reserve held-reward recovery capacity before irreversible item consumption (MED-16).
        Optional<dev.otectus.mcaquests.narrative.graph.QuestGraphNode> currentNodeOpt =
                dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.currentNode(def, active);
        List<QuestReward> nodeRewards = currentNodeOpt
                .map(dev.otectus.mcaquests.narrative.graph.QuestGraphNode::outcomeRewards)
                .orElse(List.of());
        String currentNodeId = currentNodeOpt
                .map(dev.otectus.mcaquests.narrative.graph.QuestGraphNode::nodeId)
                .orElse("");
        if (!data.canHoldRewards(countPotentiallyHeldRows(def, nodeRewards))) {
            player.sendSystemMessage(Component.translatable("mcaquests.reward.held_capacity_full"));
            return false;
        }
        // Plan every owed consuming row (item deliveries, craft commissions, profession commissions)
        // in one shared atomic transaction so readiness and turn-in always agree (HIGH-07 / T1.5).
        dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan settlement =
                prepareSettlement(player, def, active, grantVillager);
        if (!settlement.isPlanned()) {
            return false;
        }
        if (external) {
            int externalCharges = settlement.externalDeliveryChargeCount();
            if (!data.externalContracts().canAppend(externalCharges)) {
                McaQuests.LOGGER.error("[MCA: Quests] External contract delivery receipts for {} are full; refusing turn-in for {}",
                        player.getScoreboardName(), active.externalBinding());
                player.sendSystemMessage(Component.translatable("mcaquests.commission.receipts_unavailable"));
                return false;
            }
        }
        active.setRewardClaimed(true);
        if (!settlement.commit()) {
            // Nothing is credited and nothing is paid on any failed commit. The provisional claim is
            // released only when every inventory was verified back to how it was (1.8.0): a hand-over
            // that could not be verified undone may already have taken goods, so the claim stays and the
            // copy is held for an operator rather than reset into a retry that could charge them again.
            if (settlement.outcome() == dev.otectus.mcaquests.quest.objective.InventoryTransfer.Outcome.AMBIGUOUS) {
                DeliveryService.holdForReview(player, active, "turn-in", settlement.failureDetail());
                player.sendSystemMessage(DeliveryResult.TRANSFER_UNRESOLVED.message());
                syncLog(player);
                return false;
            }
            active.setRewardClaimed(false);
            if (settlement.outcome() == dev.otectus.mcaquests.quest.objective.InventoryTransfer.Outcome.RESTORED) {
                player.sendSystemMessage(DeliveryResult.TRANSFER_FAILED.message());
            }
            return false;
        }
        // Record verified units moved, settled commission receipts, external receipts, and heirloom
        // custody only after the commit succeeded; never rolled back on later policy refusal.
        settlement.creditAfterCommit(player, active);
        // Faction standing is all-or-nothing and may still refuse the completion (1.6.6). It is asked only
        // once the hand-over has committed, been verified and been credited (1.8.0): asked before, a
        // hand-over that then failed left standing granted for a turn-in that never happened, and the
        // retry granted it again. If it refuses now, the goods stay paid in the ledger and the retry
        // does not charge them twice.
        QuestReward.RewardContext context = rewardContext(active, def);
        if (!grantFactionRewards(player, grantVillager, def, active, context)) {
            active.setRewardClaimed(false);
            player.sendSystemMessage(Component.translatable("mcaquests.reward.faction_standing_unavailable"));
            syncLog(player);
            return false;
        }

        // Apply non-inventory effects ONLY for owed indices; suppress the legacy second void
        // commission-consumption pass because deliveries and commissions settled atomically above.
        settlement.applyOwedNonInventoryEffects(player, def, active);
        currentNodeOpt.ifPresent(node -> freezeNodeRewards(player.getRandom(), def, active, node));
        List<QuestReward> rewards = def.rewards();
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            if (reward instanceof HeartsReward) {
                continue; // hearts run last, below
            }
            if (active.isInstitutional() && reward instanceof ItemReward item) {
                if (!ItemRewardDelivery.grantExactly(player, item.item(), item.count())) {
                    DeliveryService.holdForReview(player, active, "institutional-payout",
                            "ItemRewardDelivery.grantExactly returned false after delivery commit");
                    player.sendSystemMessage(Component.translatable("mcaquests.commission.payment_failed"));
                    syncLog(player);
                    return false;
                }
                continue;
            }
            if (reward instanceof FactionStandingReward) {
                continue; // granted durably before delivery consumption; see grantFactionRewards
            }
            grantRewardRow(player, data, grantVillager, def, active,
                    dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE, "", i, reward, context);
        }
        for (int i = 0; i < nodeRewards.size(); i++) {
            QuestReward reward = nodeRewards.get(i);
            if (reward instanceof HeartsReward) {
                continue; // hearts run last across both base and branch rewards
            }
            grantRewardRow(player, data, grantVillager, def, active,
                    dev.otectus.mcaquests.state.RewardGrantLedger.Source.NODE, currentNodeId, i, reward, context);
        }
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            if (reward instanceof HeartsReward) {
                grantRewardRow(player, data, grantVillager, def, active,
                        dev.otectus.mcaquests.state.RewardGrantLedger.Source.BASE, "", i, reward, context);
            }
        }
        for (int i = 0; i < nodeRewards.size(); i++) {
            QuestReward reward = nodeRewards.get(i);
            if (reward instanceof HeartsReward) {
                grantRewardRow(player, data, grantVillager, def, active,
                        dev.otectus.mcaquests.state.RewardGrantLedger.Source.NODE, currentNodeId, i, reward, context);
            }
        }
        pruneReconciledGrantRows(data);
        grantQuestReputation(player, grantVillager, def, active, "complete");
        TownsteadLifecycle.dispatch(player, active, grantVillager, TownsteadLifecycle.Phase.COMPLETED);

        data.history().recordCompletion(def.id(), active.villagerUuid());
        if (active.isExternal()) {
            dev.otectus.mcaquests.quest.external.ExternalContracts.completed(player, data, active);
        }
        // The journal's archive counts completions; one left open now shows this one (1.7.1).
        JournalService.markDirty(player.getUUID());
        switch (def.repeat().type()) {
            case COOLDOWN -> data.history().setCooldownUntil(def.id(), active.villagerUuid(), now + def.cooldownTicks(), now);
            case ONCE -> data.history().setCooldownUntil(def.id(), active.villagerUuid(), Long.MAX_VALUE, now);
            case REPEATABLE -> { /* immediately available again */ }
            // A period rule records the calendar period it was finished in, and additionally arms the
            // fallback cooldown. Both, deliberately: the token is the real rule, and the cooldown is
            // what still holds the quest back if the calendar becomes unreadable before the next offer.
            case PERIOD -> {
                data.history().recordPeriod(def.id(), active.villagerUuid(),
                        def.repeat().scope() == RepeatRule.RepeatScope.GIVER,
                        periodToken(player, def).orElse(""));
                data.history().setCooldownUntil(def.id(), active.villagerUuid(),
                        now + def.repeat().fallbackCooldownTicks(), now);
            }
        }
        data.remove(active);
        releaseEscortMovement(player, def, active, data);
        releaseUnboundHolds(player, data);
        // Capture only after the authoritative history/cooldown transition and active removal. The API
        // hides this object until the complete player snapshot is reread from the on-disk .dat file.
        if (captureCompletionReceipt) {
            QuestCompletionReceipt completionReceipt =
                    data.captureCompletionReceipt(player.getUUID(), active, now);
            if (CompletionReceiptDurability.flushPending(player, data)) {
                MinecraftForge.EVENT_BUS.post(new QuestCompletionReceiptReadyEvent(player, completionReceipt));
            }
        }
        if (external) {
            CompletionReceiptDurability.flushExternalDeliveries(player, data);
        }
        MinecraftForge.EVENT_BUS.post(new QuestCompletedEvent(player, grantVillager, def));
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.onQuestCompleted(
                player.getServer(), player, active, def, now);
        if (player.getServer() != null && active.opportunityId() != null) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .onQuestTerminal(player.getServer(), active.opportunityId(), player.getUUID(),
                            active.instanceIfPresent().orElse(null), def.id(),
                            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.TerminalOutcome.SUCCESS);
        }
        if (McaQuestsConfig.COMMON.questChatMessages.get()) {
            PlaceholderResolver resolver = active.textResolver(player);
            Component systemFallback = Component.translatable("mcaquests.message.quest_completed", def.title(resolver));
            String dialogueKey = dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                    .currentNode(def, active)
                    .map(dev.otectus.mcaquests.narrative.graph.QuestGraphNode::completeDialogueKey)
                    .filter(k -> !k.isBlank() && def.dialogue().containsKey(k))
                    .orElse(QuestDefinition.COMPLETE);
            Component completeLine = def.dialogueOr(dialogueKey, systemFallback, resolver);
            Component resolved = QuestDialogueHooks.resolve(player, grantVillager, def, dialogueKey, completeLine);
            Component speaker = grantVillager != null ? McaCompat.getVillagerDisplayName(grantVillager) : active.villagerName();
            player.sendSystemMessage(resolved == systemFallback
                    ? resolved
                    : formatSpokenChatLine(speaker, resolved));
        }
        // A situation offer resolves its shared situation on the first participant's completion (0.8.0).
        active.situationInstance().ifPresent(instanceId -> {
            if (player.getServer() != null) {
                SituationManager.resolveSuccess(player.getServer(), instanceId, player);
            }
        });
        return true;
    }

    /**
     * Faction writes are a completion prerequisite: each uses a stable receipt id and crosses Kingdoms'
     * durability fence before objective items are consumed or the active quest can be removed.
     */
    private static boolean grantFactionRewards(ServerPlayer player, @Nullable Entity villager,
                                               QuestDefinition def, ActiveQuest active,
                                               QuestReward.RewardContext context) {
        return applyFactionRewardBatch(def.rewards(), i -> {
            FactionStandingReward faction = (FactionStandingReward) def.rewards().get(i);
            try {
                return faction.grantBound(player, villager, context, active.kingdomBinding(), i);
            } catch (Throwable failure) {
                McaQuests.LOGGER.error("[MCA: Quests] faction reward {} of '{}' was not durably applied",
                        i, def.id(), failure);
                return false;
            }
        });
    }

    static boolean applyFactionRewardBatch(List<QuestReward> rewards, IntPredicate grant) {
        for (int i = 0; i < rewards.size(); i++) {
            if (rewards.get(i) instanceof FactionStandingReward && !grant.test(i)) return false;
        }
        return true;
    }

    /**
     * Records the reputation outcome of a finished quest (spec §29.3).
     *
     * <h2>Three ways to arrive at an amount, never two applied</h2>
     *
     * <p>A quest may declare a top-level {@code reputation} block, or it may carry the legacy
     * {@code mcaquests:village_reputation} rewards, or both. When the block exists it is authoritative
     * and the legacy rewards are treated as display-only; otherwise their sum is translated into one
     * generic completion outcome. Applying both would silently double a reward the author only meant
     * once, which is exactly the sort of thing nobody notices until the numbers look wrong.
     *
     * <p>When a quest declares <b>neither</b> — which was true of 252 of the 262 bundled quests, and of
     * every quest that has ever used the documented {@code reputation} block, since none did — the
     * configured per-difficulty default applies. That is not a convenience: without it, finishing all but
     * ten of the bundled quests moved village standing by zero, and six of the seven quests gated on
     * standing were themselves among those ten. The default is a whole difficulty band rather than a flat
     * number so it lands beside the currency bands it mirrors, and setting all three to zero restores the
     * old behaviour for a pack that means it.
     *
     * <p>Failure and abandonment are unchanged and still cost nothing unless the pack says so (§29.3,
     * §33 rule 6): the default fills in a <em>reward</em>, never a penalty.
     *
     * <p>Runs inside the atomic claim flow, after the reward-claim guard and before event
     * notification, and every failure inside the bridge is contained: the player has already done the
     * work, so a reputation problem must never block the turn-in itself.
     */
    private static void grantQuestReputation(ServerPlayer player, @Nullable Entity grantVillager,
                                             QuestDefinition def, ActiveQuest active, String outcomeKey) {
        if (active.isExternal()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel)) {
            debugNoReputation(def, outcomeKey, "not a server level");
            return;
        }
        // The giver is routinely unloaded when a quest completes in the field, which used to mean no
        // reputation at all. Fall back to the village frozen at accept time, and to a resident scan for
        // quests accepted before 1.5.1 froze one. The fallback also covers a giver who is loaded but
        // resolves to no village right now -- homeless and wandered out of the fallback radius -- which
        // until 1.7.1 recorded nothing although the quest knew exactly which village it came from.
        java.util.Optional<dev.otectus.mcaquests.quest.reputation.QuestReputation.Community> community =
                reputationCommunity(dev.otectus.mcaquests.quest.reputation.QuestReputation.resolve(grantVillager),
                        active, () -> scanForCommunity(server, active));
        if (community.isEmpty()) {
            // No village resolves: nobody to have an opinion (§12.2). Worth a line, because from the
            // outside it is indistinguishable from the award simply not working.
            debugNoReputation(def, outcomeKey, "the giver belongs to no resolvable village");
            return;
        }

        java.util.Optional<dev.otectus.mcaquests.quest.reputation.ReputationOutcome> authored =
                switch (outcomeKey) {
                    case "fail" -> def.reputation().failOutcome();
                    case "abandon" -> def.reputation().abandonOutcome();
                    default -> def.reputation().completeOutcome();
                };

        dev.otectus.mcaquests.quest.reputation.ReputationOutcome outcome;
        if (authored.isPresent()) {
            outcome = authored.get();
        } else if ("complete".equals(outcomeKey)) {
            if (MobCompatBridge.isOutlaw(grantVillager)) {
                debugNoReputation(def, outcomeKey, "outlaw quest givers suppress default village reputation");
                return;
            }
            int bonus = redeemedQuestReputationBonus(def, grantVillager);
            long combined = (long) completionReputationAmount(def) + bonus;
            int amount = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, combined));
            if (amount == 0) {
                debugNoReputation(def, outcomeKey, "the quest authors no reputation outcome and the "
                        + "configured default for its difficulty band is 0");
                return;
            }
            outcome = dev.otectus.mcaquests.quest.reputation.ReputationOutcome.ofShorthand(amount)
                    .withDefaultIncident(dev.otectus.mcaquests.quest.reputation.QuestReputationBlock
                            .Incidents.QUEST_COMPLETED);
        } else {
            // §29.3, §33 rule 6: failing or abandoning costs nothing unless the pack says so.
            debugNoReputation(def, outcomeKey, "failure and abandonment cost nothing unless authored");
            return;
        }
        if (outcome.isNoOp()) {
            debugNoReputation(def, outcomeKey, "the authored outcome resolves to no change");
            return;
        }

        dev.otectus.mcaquests.quest.reputation.QuestReputation.award(
                dev.otectus.mcaquests.compat.ReputationAward
                        .builder(server, player.getUUID(), community.get().dimension(),
                                community.get().villageId(),
                                dev.otectus.mcaquests.quest.reputation.QuestReputation.SOURCE)
                        .delta(outcome.delta())
                        .incident(outcome.incident().orElse(null))
                        // The authored social profile, when the pack named one: quest completion is
                        // one social outcome however the goods arrived, so the profile rides the same
                        // single award rather than one per deposit (§16.1).
                        .incidentProfile(outcome.incidentProfile().orElse(null))
                        .visibility(outcome.visibility().orElse(null))
                        .tags(outcome.tags())
                        .dedupeKey(dev.otectus.mcaquests.quest.reputation.ReputationDedupe.quest(
                                def.id(), active.villagerUuid(), active.startGameTime(), outcomeKey))
                        .context("source_title", def.id().getPath())
                        .context("quest", def.id().toString())
                        .subject(active.villagerUuid(),
                                grantVillager != null
                                        ? dev.otectus.mcaquests.compat.McaCompat
                                                .getVillagerDisplayName(grantVillager).getString()
                                        : active.villagerName().getString(), "giver")
                        .build());
    }


    private static int redeemedQuestReputationBonus(QuestDefinition def, @Nullable Entity grantVillager) {
        int bonus = MobCompatBridge.redeemedVillagerReputationBonus();
        if (bonus <= 0) {
            return 0;
        }
        boolean redeemedGiver = grantVillager != null && MobCompatBridge.isRedeemed(grantVillager);
        boolean redeemObjective = def.objectives().stream()
                .anyMatch(dev.otectus.mcaquests.quest.objective.RedeemCharacterObjective.class::isInstance);
        return (redeemedGiver || redeemObjective) ? bonus : 0;
    }

    /**
     * The village a quest outcome's standing belongs to: the one the villager in hand resolves to, else
     * the giver's village frozen at accept, else a resident scan for a quest accepted before villages
     * were frozen. Pure apart from the scan, so the order can be asserted.
     */
    static java.util.Optional<dev.otectus.mcaquests.quest.reputation.QuestReputation.Community> reputationCommunity(
            java.util.Optional<dev.otectus.mcaquests.quest.reputation.QuestReputation.Community> fromVillager,
            ActiveQuest active,
            java.util.function.Supplier<java.util.Optional<dev.otectus.mcaquests.quest.reputation.QuestReputation.Community>> scan) {
        return fromVillager.or(active::community).or(scan);
    }

    /**
     * The standing a completed quest is worth when it says nothing about standing itself, from the
     * difficulty band it already declares for its currency reward. A quest with no declared difficulty
     * uses the medium band, which is the same fallback {@code CurrencyReward} has always used.
     */
    static int completionReputationAmount(QuestDefinition def) {
        List<dev.otectus.mcaquests.quest.reward.VillageReputationReward> legacy = def.rewards().stream()
                .filter(dev.otectus.mcaquests.quest.reward.VillageReputationReward.class::isInstance)
                .map(dev.otectus.mcaquests.quest.reward.VillageReputationReward.class::cast).toList();
        if (legacy.isEmpty()) { return defaultCompletionReputation(def); }
        long total = legacy.stream().mapToLong(dev.otectus.mcaquests.quest.reward.VillageReputationReward::amount).sum();
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, total));
    }

    private static int defaultCompletionReputation(QuestDefinition def) {
        return switch (def.difficulty().orElse(QuestDifficulty.DEFAULT)) {
            case EASY -> McaQuestsConfig.COMMON.easyQuestReputation.get();
            case MEDIUM -> McaQuestsConfig.COMMON.mediumQuestReputation.get();
            case HARD -> McaQuestsConfig.COMMON.hardQuestReputation.get();
        };
    }

    /**
     * Says, once per turn-in and only under {@code debugLogging}, why a finished quest changed nobody's
     * opinion.
     *
     * <p>Every one of these was a bare {@code return}. That is how 262 quests came to be worth no
     * standing at all without anybody noticing: the feature was not throwing, not warning, and not
     * logging — it was declining, silently, every single time.
     */
    private static void debugNoReputation(QuestDefinition def, String outcomeKey, String why) {
        if (McaQuestsConfig.COMMON.debugLogging.get()) {
            McaQuests.LOGGER.debug("[MCA: Quests] no reputation recorded for '{}' ({}): {}",
                    def.id(), outcomeKey, why);
        }
    }

    public static boolean abandon(ServerPlayer player, Entity villager, ResourceLocation questId) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isEmpty()) {
            return false;
        }
        Optional<ActiveQuest> active = dataOpt.get().find(questId, villager.getUUID());
        return active.isPresent() && abandon(player, active.get(), villager, dataOpt.get());
    }

    /**
     * Server-authoritative, idempotent abandon — the single point every abandon path routes through.
     * Removes the quest, records an ABANDONED outcome (so {@code quest_abandoned} follow-ups can branch
     * on it), releases any escort movement, and posts {@link QuestAbandonedEvent}. No cooldown and no
     * {@code failure} outcome is applied: abandoning is free, exactly as it has always been from the
     * villager menu.
     *
     * <p>{@code villager} may be null (giver dead / unloaded / in another dimension) — the stored
     * {@link ActiveQuest} carries every identity this needs, so a quest is always abandonable even when
     * its giver is unreachable. The removal happens outside the definition lookup, so a quest whose
     * definition vanished on a datapack reload still clears.
     */
    public static boolean abandon(ServerPlayer player, ActiveQuest active, @Nullable Entity villager,
                                  PlayerQuestData data) {
        if (data.isReadOnlyPreserved() || !data.active().contains(active)) {
            return false; // quarantined read-only or already reached a terminal state this tick
        }
        // The owner contract reserves civic capacity and an honor slot. Release it durably before
        // removing the native quest; a crash after that callback can only resurrect an unpayable quest,
        // and the callback is idempotent when the player retries abandonment after restart.
        if (active.isInstitutional() && !InstitutionalCommissionBridge.cancelled(player, active.questId(),
                active.institutionalBinding(), active.instance())) {
            player.sendSystemMessage(Component.translatable("mcaquests.commission.cancel_failed"));
            return false;
        }
        // Said before the quest disappears, because afterwards there is nothing left to explain it with.
        // Committed goods are already in somebody else's hands or already consumed, so abandoning does
        // not give them back; a player who is not told that reads the loss as a bug.
        warnOfKeptDeposits(player, active);
        if (active.isExternal()) {
            data.externalContracts().outcome(active.externalConsumer(), active.externalBinding(), "abandoned");
        }
        data.remove(active);
        if (player.getServer() != null && active.opportunityId() != null) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .onQuestTerminal(player.getServer(), active.opportunityId(), player.getUUID(),
                            active.instanceIfPresent().orElse(null), active.questId(),
                            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.TerminalOutcome.ABANDON);
        }
        TownsteadLifecycle.dispatch(player, active, villager, TownsteadLifecycle.Phase.ABANDONED);
        active.situationInstance().ifPresent(id ->
                SituationManager.refreshParticipantRequirements(player, id, data.active()));
        QuestDefinitions.resolve(active.questId()).ifPresent(def -> {
            releaseEscortMovement(player, active.resolve(def), active, data);
            data.history().recordOutcome(def.id(), active.villagerUuid(), QuestHistory.Outcome.ABANDONED);
            grantQuestReputation(player, villager, active.resolve(def), active, "abandon");
            MinecraftForge.EVENT_BUS.post(new QuestAbandonedEvent(player, villager, def));
        });
        // Outside the lookup on purpose: a held escortee is frozen and invulnerable, and hanging its
        // release off a definition meant a quest whose definition had been removed left the villager
        // that way for good. Release only holds no remaining active quest still binds.
        releaseUnboundHolds(player, data);
        return true;
    }

    /**
     * Tells a player what abandoning has just cost them, when it has cost them anything.
     *
     * <p>Only real deposits count. A {@code consume: false} proof objective was shown rather than given
     * — the goods never left the player's inventory — so warning about it would name a loss that did not
     * happen, and a warning that is sometimes wrong stops being read.
     *
     * <p>On the single funnel every abandon route reaches, so the villager menu, the quest log and any
     * add-on calling {@code abandon} all say it.
     */
    private static void warnOfKeptDeposits(ServerPlayer player, ActiveQuest active) {
        QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
            QuestDefinition def = active.resolve(base);
            List<QuestObjective> objectives = def.objectives();
            int kept = 0;
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective objective = objectives.get(i);
                if (!DeliveryLedger.isProofOnly(objective)) {
                    kept += DeliveryLedger.units(objective, active.progress(i));
                }
            }
            if (kept > 0) {
                player.sendSystemMessage(Component.translatable("mcaquests.message.abandon_deposits_kept",
                        kept, def.title(active.textResolver(player))));
            }
        });
    }

    /**
     * Server-authoritative, idempotent quest failure — the single point every failure path routes
     * through (deadline / time-window / weather triggers and giver death). Records a FAILED outcome
     * (so {@code quest_failed} follow-ups can branch on it), applies the {@code failure} outcome
     * (heart penalty, then a {@code retry_after} cooldown or a permanent {@code block_retry} lock),
     * notifies the player with the quest's {@code failed} dialogue (falling back to the generic
     * message), posts {@link QuestFailedEvent}, and removes the quest. No rewards are granted, so a
     * failed quest never duplicates a completion. {@code giver} may be null (dead / unloaded); pass it
     * when known to skip a re-resolve.
     */
    public static void failQuest(ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                 QuestFailedEvent.Reason reason, @Nullable Entity giver, PlayerQuestData data) {
        tryFailQuest(player, active, def, reason, giver, data);
    }

    /**
     * Fails {@code active} and returns {@code true} only when the quest copy was actually removed
     * (i.e. not already terminal, not suspended, and not blocked by an unresolved transaction).
     */
    public static boolean tryFailQuest(ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                       QuestFailedEvent.Reason reason, @Nullable Entity giver, PlayerQuestData data) {
        if (!data.active().contains(active) || data.isReadOnlyPreserved()) {
            return false; // already reached a terminal state this tick — never fail (or double-fail) twice
        }
        if (reason != QuestFailedEvent.Reason.TARGET_LOST
                && reason != QuestFailedEvent.Reason.KINGDOM_CHANGED
                && reason != QuestFailedEvent.Reason.CIVIC_BUILDING_LOST
                && isSuspended(player, def, active)) {
            // The quest cannot be played right now, so it cannot be lost right now either. Guarding the
            // funnel every failure path routes through covers deadlines, weather, and the protect /
            // escort / giver death handlers in one place.
            return false;
        }
        if (reason == QuestFailedEvent.Reason.GRAPH_FAILED && active.isInstitutional()
                && !InstitutionalCommissionBridge.cancelled(player, active.questId(),
                        active.institutionalBinding(), active.instance())) {
            player.sendSystemMessage(Component.translatable("mcaquests.commission.cancel_failed"));
            return false;
        }
        Entity resolvedGiver = giver != null ? giver : resolveGiver(player, active);
        long now = ((ServerLevel) player.level()).getGameTime();

        data.history().recordOutcome(def.id(), active.villagerUuid(), QuestHistory.Outcome.FAILED);
        if (active.isExternal()) {
            data.externalContracts().outcome(active.externalConsumer(), active.externalBinding(), "failed");
        }
        def.failure().ifPresent(failure -> {
            if (failure.failureHearts() != 0 && resolvedGiver != null) {
                McaCompat.addHearts(player, resolvedGiver, failure.failureHearts());
            } else if (failure.failureHearts() != 0 && player.getServer() != null
                    && !DeadGiversData.get(player.getServer()).isDead(active.villagerUuid())) {
                // A deadline usually runs out with the giver's chunk unloaded, and the penalty used to be
                // skipped then (1.7.1). It goes through the same pending ledger a hearts reward uses, and
                // is paid when the giver next loads; a giver who has died is owed nothing.
                ServerLevel givenIn = rewardContext(active, def).level(player);
                if (givenIn != null) {
                    McaCompat.awardHearts(givenIn, active.villagerUuid(), player, failure.failureHearts());
                }
            }
            if (failure.blockRetry()) {
                data.history().setCooldownUntil(def.id(), active.villagerUuid(), Long.MAX_VALUE, now);
            } else {
                failure.retryAfterTicks().ifPresent(retry ->
                        data.history().setCooldownUntil(def.id(), active.villagerUuid(), now + retry, now));
            }
        });
        data.remove(active);
        if (player.getServer() != null && active.opportunityId() != null) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .onQuestTerminal(player.getServer(), active.opportunityId(), player.getUUID(),
                            active.instanceIfPresent().orElse(null), def.id(),
                            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.TerminalOutcome.FAILURE);
        }
        releaseEscortMovement(player, def, active, data);
        releaseUnboundHolds(player, data);
        active.situationInstance().ifPresent(id ->
                SituationManager.refreshParticipantRequirements(player, id, data.active()));
        grantQuestReputation(player, resolvedGiver, def, active, "fail");
        // Tell the client now. The per-tick resync only runs for a player who still has active quests, so
        // failing the last one left it sitting in the log and on the tracker until the next relog.
        syncLog(player);

        TownsteadLifecycle.dispatch(player, active, resolvedGiver, TownsteadLifecycle.Phase.FAILED);
        MinecraftForge.EVENT_BUS.post(new QuestFailedEvent(player, resolvedGiver, def, reason));
        if (McaQuestsConfig.COMMON.questChatMessages.get()) {
            PlaceholderResolver failResolver = active.textResolver(player);
            Component systemFallback = Component.translatable("mcaquests.message.quest_failed", def.title(failResolver));
            if (reason == QuestFailedEvent.Reason.GIVER_DIED) {
                player.sendSystemMessage(systemFallback);
            } else {
                Component failLine = def.dialogueOr(QuestDefinition.FAILED, systemFallback, failResolver);
                Component resolved = QuestDialogueHooks.resolve(player, resolvedGiver, def, QuestDefinition.FAILED, failLine);
                Component speaker = resolvedGiver != null && resolvedGiver.getUUID().equals(active.villagerUuid())
                        ? McaCompat.getVillagerDisplayName(resolvedGiver)
                        : active.villagerName();
                player.sendSystemMessage(resolved == systemFallback
                        ? resolved
                        : formatSpokenChatLine(speaker, resolved));
            }
        }
        if (McaQuestsConfig.COMMON.debugLogging.get()) {
            McaQuests.LOGGER.debug("[MCA: Quests] Failed quest '{}' for {} (reason {}).",
                    def.id(), player.getGameProfile().getName(), reason);
        }
        if (player.getServer() != null) {
            active.instanceIfPresent().ifPresent(DeadGiversData.get(player.getServer())::releaseWatch);
        }
        return true;
    }

    // ---------------------------------------------------------------- profession reconciliation

    /** Outcome of reconciling one villager's active quests and offer session for a player. */
    public record ProfessionReconcileResult(int removedActive, boolean prunedOffers) {
        public boolean changed() {
            return removedActive > 0 || prunedOffers;
        }
    }

    /**
     * Withdraws an active quest invalidated by a villager profession change. Grants no rewards, consumes
     * no completion/failure/abandonment allowance, preserves prior history and cooldowns, and pushes an
     * immediate quest-log sync (even when this leaves {@code data.active()} empty).
     */
    public static boolean withdrawForProfessionChange(ServerPlayer player, ActiveQuest active,
                                                      @Nullable Entity giver, PlayerQuestData data) {
        if (!data.active().contains(active) || active.rewardClaimed() || active.isExternal()) {
            return false;
        }
        if (active.isInstitutional() && !InstitutionalCommissionBridge.cancelled(player, active.questId(),
                active.institutionalBinding(), active.instance())) {
            McaQuests.LOGGER.warn("[MCA: Quests] Could not cancel institutional commission '{}' during "
                    + "profession change for {}; keeping active copy",
                    active.questId(), player.getScoreboardName());
            return false;
        }
        Optional<QuestDefinition> resolvedBase = QuestDefinitions.resolve(active.questId());
        warnOfKeptDeposits(player, active);
        data.remove(active);
        if (player.getServer() != null && active.opportunityId() != null) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .onQuestTerminal(player.getServer(), active.opportunityId(), player.getUUID(),
                            active.instanceIfPresent().orElse(null), active.questId(),
                            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.TerminalOutcome.WITHDRAW);
        }
        active.situationInstance().ifPresent(id ->
                SituationManager.refreshParticipantRequirements(player, id, data.active()));
        resolvedBase.ifPresent(base -> {
            QuestDefinition resolvedDef = active.resolve(base);
            releaseEscortMovement(player, resolvedDef, active, data);
            TownsteadLifecycle.dispatch(player, active, giver, TownsteadLifecycle.Phase.ABANDONED);
            MinecraftForge.EVENT_BUS.post(new dev.otectus.mcaquests.api.event.QuestWithdrawnEvent(
                    player, giver, resolvedDef,
                    dev.otectus.mcaquests.api.event.QuestWithdrawnEvent.Reason.GIVER_PROFESSION_CHANGED));
        });
        releaseUnboundHolds(player, data);
        JournalService.markDirty(player.getUUID());
        syncLog(player);
        return true;
    }

    /** Reconciles both active quests and remembered offer slots for one villager on one player. */
    public static ProfessionReconcileResult reconcileVillagerProfession(
            ServerPlayer player, UUID villagerUuid,
            @Nullable ResourceLocation actualProfession,
            @Nullable Entity loadedVillager,
            long now, boolean notifyPlayer) {
        MinecraftServer server = player.getServer();
        VillagerProfessionsData.Entry ledgerEntry = server == null
                ? null : VillagerProfessionsData.get(server).entryOf(villagerUuid).orElse(null);
        return reconcileVillagerProfession(
                player, villagerUuid, actualProfession, loadedVillager, ledgerEntry, now, notifyPlayer);
    }

    private static ProfessionReconcileResult reconcileVillagerProfession(
            ServerPlayer player, UUID villagerUuid,
            @Nullable ResourceLocation actualProfession,
            @Nullable Entity loadedVillager,
            @Nullable VillagerProfessionsData.Entry ledgerEntry,
            long now, boolean notifyPlayer) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return new ProfessionReconcileResult(0, false);
        }
        ProfessionMatchingMode mode = profMode();
        List<ActiveQuest> invalidated = ProfessionEligibility.findInvalidatedQuests(
                data, villagerUuid, actualProfession, ledgerEntry, now, mode, QuestDefinitions::resolve);
        int removed = 0;
        for (ActiveQuest active : invalidated) {
            if (withdrawForProfessionChange(player, active, loadedVillager, data)) {
                removed++;
            }
        }
        boolean prunedOffers = OfferSessionService.reconcileProfession(
                data, villagerUuid, actualProfession, ledgerEntry, now, mode);
        if (removed > 0 && notifyPlayer && McaQuestsConfig.COMMON.questChatMessages.get()) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.giver_profession_changed"));
        }
        return new ProfessionReconcileResult(removed, prunedOffers);
    }

    /**
     * Reevaluates the single {@code active} quest against its giver's current loaded profession (or
     * persisted ledger). Returns {@code true} if the quest was invalidated and withdrawn.
     */
    public static boolean reconcileActiveQuestGiverProfession(ServerPlayer player, ActiveQuest active,
                                                             PlayerQuestData data, boolean notifyPlayer) {
        if (active.isExternal() || active.rewardClaimed() || !data.active().contains(active)) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
        if (base == null) {
            return false;
        }
        Entity loaded = resolveLoadedVillager(server, active.dimension(), active.villagerUuid());
        ResourceLocation actual = (loaded != null && McaCompat.isMcaVillager(loaded))
                ? McaCompat.getProfessionId(loaded).orElse(null) : null;
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        VillagerProfessionsData.Entry ledgerEntry = ledger.entryOf(active.villagerUuid()).orElse(null);
        if (actual == null && ledgerEntry == null) {
            return false;
        }
        long now = level.getGameTime();
        QuestDefinition def = active.resolve(base);
        if (ProfessionEligibility.isActiveQuestPermitted(active, def, actual, ledgerEntry, now, profMode())) {
            return false;
        }
        if (actual != null) {
            ledger.record(active.villagerUuid(), actual, now);
        }
        boolean withdrawn = withdrawForProfessionChange(player, active, loaded, data);
        if (withdrawn && notifyPlayer && McaQuestsConfig.COMMON.questChatMessages.get()) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.giver_profession_changed"));
        }
        return withdrawn;
    }

    /** Read-only check for delivery views/recipients: true when the giver's known profession invalidates {@code active}. */
    public static boolean isActiveQuestGiverProfessionKnownInvalid(ServerPlayer player, ActiveQuest active,
                                                                   QuestDefinition def) {
        if (active.isExternal() || active.rewardClaimed()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        Entity loaded = resolveLoadedVillager(server, active.dimension(), active.villagerUuid());
        ResourceLocation actual = (loaded != null && McaCompat.isMcaVillager(loaded))
                ? McaCompat.getProfessionId(loaded).orElse(null) : null;
        VillagerProfessionsData.Entry ledgerEntry = VillagerProfessionsData.get(server)
                .entryOf(active.villagerUuid()).orElse(null);
        if (actual == null && ledgerEntry == null) {
            return false;
        }
        return !ProfessionEligibility.isActiveQuestPermitted(
                active, def, actual, ledgerEntry, level.getGameTime(), profMode());
    }

    /**
     * Reconciles all quests and offer sessions for a player at login against loaded villagers and
     * {@link VillagerProfessionsData}, before the initial log sync.
     */
    public static void reconcilePlayerProfessionsOnLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || (data.active().isEmpty() && data.offers().view().isEmpty())) {
            return;
        }
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        long now = level.getGameTime();
        Map<UUID, ResourceLocation> villagers = new LinkedHashMap<>();
        for (ActiveQuest active : data.active()) {
            villagers.putIfAbsent(active.villagerUuid(), active.dimension());
        }
        for (UUID offeredVillager : data.offers().view().keySet()) {
            villagers.putIfAbsent(offeredVillager, null);
        }
        int totalRemoved = 0;
        for (Map.Entry<UUID, ResourceLocation> target : villagers.entrySet()) {
            UUID villagerUuid = target.getKey();
            Entity loaded = resolveLoadedVillager(server, target.getValue(), villagerUuid);
            ResourceLocation actual = (loaded != null && McaCompat.isMcaVillager(loaded))
                    ? McaCompat.getProfessionId(loaded).orElse(null) : null;
            VillagerProfessionsData.Entry ledgerEntry = ledger.entryOf(villagerUuid).orElse(null);
            if (actual == null && ledgerEntry == null) {
                continue;
            }
            ProfessionReconcileResult result = reconcileVillagerProfession(
                    player, villagerUuid, actual, loaded, ledgerEntry, now, false);
            totalRemoved += result.removedActive();
            if (actual != null && (result.changed()
                    || (ledgerEntry != null && !actual.equals(ledgerEntry.currentProfession())))) {
                ledger.record(villagerUuid, actual, now);
            }
        }
        if (totalRemoved > 0 && McaQuestsConfig.COMMON.questChatMessages.get()) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.giver_profession_changed"));
        }
    }

    /** Periodic safety pass (1 Hz) catching loaded givers whose profession changed outside the normal hook. */
    public static void reconcileLoadedGiverProfessions(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.active().isEmpty()) {
            return;
        }
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        long now = level.getGameTime();
        Map<UUID, ResourceLocation> givers = new LinkedHashMap<>();
        for (ActiveQuest active : data.active()) {
            givers.putIfAbsent(active.villagerUuid(), active.dimension());
        }
        int totalRemoved = 0;
        boolean anyChanged = false;
        for (Map.Entry<UUID, ResourceLocation> target : givers.entrySet()) {
            UUID villagerUuid = target.getKey();
            Entity loaded = resolveLoadedVillager(server, target.getValue(), villagerUuid);
            ResourceLocation actual = (loaded != null && McaCompat.isMcaVillager(loaded))
                    ? McaCompat.getProfessionId(loaded).orElse(null) : null;
            VillagerProfessionsData.Entry ledgerEntry = ledger.entryOf(villagerUuid).orElse(null);
            if (actual == null && ledgerEntry == null) {
                continue;
            }
            ProfessionReconcileResult result = reconcileVillagerProfession(
                    player, villagerUuid, actual, loaded, ledgerEntry, now, false);
            totalRemoved += result.removedActive();
            anyChanged |= result.changed();
            if (actual != null && (result.changed()
                    || (ledgerEntry != null && !actual.equals(ledgerEntry.currentProfession())))) {
                ledger.record(villagerUuid, actual, now);
            }
        }
        if (totalRemoved > 0 && McaQuestsConfig.COMMON.questChatMessages.get()) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.giver_profession_changed"));
        }
        if (anyChanged) {
            ProjectMenuSessions.refreshAll(server);
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new QuestMenusStaleS2CPacket());
        }
    }

    private static void reconcileLiveMenuVillager(ServerPlayer player, Entity villager, PlayerQuestData data) {
        MinecraftServer server = player.getServer();
        if (server == null || !(player.level() instanceof ServerLevel level) || !McaCompat.isMcaVillager(villager)) {
            return;
        }
        ResourceLocation actual = McaCompat.getProfessionId(villager).orElse(null);
        VillagerProfessionsData ledger = VillagerProfessionsData.get(server);
        VillagerProfessionsData.Entry ledgerEntry = ledger.entryOf(villager.getUUID()).orElse(null);
        if (actual == null && ledgerEntry == null) {
            return;
        }
        long now = level.getGameTime();
        ProfessionReconcileResult result = reconcileVillagerProfession(
                player, villager.getUUID(), actual, villager, ledgerEntry, now, true);
        if (actual != null && (result.changed()
                || (ledgerEntry != null && !actual.equals(ledgerEntry.currentProfession())))) {
            ledger.record(villager.getUUID(), actual, now);
        }
    }

    @Nullable
    public static Entity resolveLoadedVillager(MinecraftServer server, @Nullable ResourceLocation preferredDimension,
                                               UUID villagerUuid) {
        if (preferredDimension != null) {
            ServerLevel preferred = server.getLevel(ResourceKey.create(Registries.DIMENSION, preferredDimension));
            if (preferred != null) {
                Entity found = preferred.getEntity(villagerUuid);
                if (found != null) {
                    return found;
                }
            }
        }
        for (ServerLevel candidate : server.getAllLevels()) {
            Entity found = candidate.getEntity(villagerUuid);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static boolean giverProfessionPermitsActive(ActiveQuest active, QuestDefinition def, Entity candidateVillager) {
        if (candidateVillager.getUUID().equals(active.villagerUuid())) {
            ResourceLocation actual = McaCompat.getProfessionId(candidateVillager).orElse(null);
            if (actual != null && !ProfessionEligibility.isEligible(def, actual, profMode())) {
                return false;
            }
            if (candidateVillager.level() instanceof ServerLevel level) {
                VillagerProfessionsData.Entry ledgerEntry = VillagerProfessionsData.get(level.getServer())
                        .entryOf(active.villagerUuid()).orElse(null);
                return ProfessionEligibility.isActiveQuestPermitted(
                        active, def, actual, ledgerEntry, level.getGameTime(), profMode());
            }
            return true;
        }
        if (candidateVillager.level() instanceof ServerLevel level) {
            MinecraftServer server = level.getServer();
            Entity loaded = resolveLoadedVillager(server, active.dimension(), active.villagerUuid());
            ResourceLocation actual = (loaded != null && McaCompat.isMcaVillager(loaded))
                    ? McaCompat.getProfessionId(loaded).orElse(null) : null;
            VillagerProfessionsData.Entry ledgerEntry = VillagerProfessionsData.get(server)
                    .entryOf(active.villagerUuid()).orElse(null);
            return ProfessionEligibility.isActiveQuestPermitted(
                    active, def, actual, ledgerEntry, level.getGameTime(), profMode());
        }
        return true;
    }

    /**
     * Whether an escort is still free to choose its escortee — true only while none has been bound.
     *
     * <p>The rule on its own, because the bug it fixes is invisible at the call site: an unbound
     * selector asked a second time answers with whoever is convenient, which for a locked escort means
     * a different villager entirely.
     */
    public static boolean escorteeSelectorAllowed(@Nullable UUID lockedTargetUuid) {
        return lockedTargetUuid == null;
    }

    private static java.util.Set<UUID> boundEscortHolds(PlayerQuestData data) {
        java.util.Set<UUID> keep = new java.util.HashSet<>();
        for (ActiveQuest remaining : data.active()) {
            QuestDefinition def = QuestDefinitions.resolve(remaining.questId()).orElse(null);
            if (def == null) {
                continue;
            }
            QuestDefinition resolved = remaining.resolve(def);
            for (int i = 0; i < resolved.objectives().size(); i++) {
                if (resolved.objectives().get(i) instanceof EscortEntityObjective escort) {
                    ObjectiveProgress progress = remaining.progress(i);
                    if (escort.isHoldingUnengaged(progress) && progress.targetUuid() != null) {
                        keep.add(progress.targetUuid());
                    }
                }
            }
        }
        return keep;
    }

    /**
     * Releases every escort hold {@code player} owns that is no longer bound to a remaining active
     * staged escort, whether or not the ending quest's definition could be resolved.
     *
     * <p>A loaded escortee is released here and now, through the same three calls the normal cleanup
     * makes. One that is not loaded is queued: {@code EscortHoldEvents} releases it the moment it
     * joins a level again, which is the only point at which anything can.
     */
    private static void releaseUnboundHolds(ServerPlayer player, PlayerQuestData data) {
        java.util.Set<UUID> stillBound = boundEscortHolds(data);
        net.minecraft.server.MinecraftServer server = player.getServer();
        for (UUID held : EscortHoldRegistry.heldBy(player.getUUID())) {
            if (stillBound.contains(held)) {
                continue;
            }
            // Every level, not just the player's: an escort can end with the villager a dimension away.
            Entity escortee = null;
            if (server != null) {
                for (ServerLevel candidate : server.getAllLevels()) {
                    escortee = candidate.getEntity(held);
                    if (escortee != null) {
                        break;
                    }
                }
            }
            if (escortee instanceof LivingEntity target) {
                McaCompat.releaseVillagerHold(target);

            } else {
                EscortHoldRegistry.enqueueRelease(held, player.getUUID());
            }
        }
    }

    /**
     * Releases any escort movement the giver/escortee was under (lead {@code WALK_TARGET} or legacy
     * {@code FOLLOW}) when a quest reaches a terminal state, so a led villager doesn't keep walking after
     * the quest completes, is abandoned, or fails. Best-effort and fail-safe: only escort objectives, only
     * a currently-loaded target.
     */
    private static void releaseEscortMovement(ServerPlayer player, QuestDefinition def, ActiveQuest active,
                                              PlayerQuestData data) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        dev.otectus.mcaquests.quest.escort.EscortMovement.releaseForPlayer(player, active);
        java.util.Set<UUID> stillBound = boundEscortHolds(data);
        for (int i = 0; i < def.objectives().size(); i++) {
            if (def.objectives().get(i) instanceof EscortEntityObjective escort) {
                resolveEscortee(escort, active.progress(i), player, active, level).ifPresent(target -> {
                    if (!stillBound.contains(target.getUUID()) && EscortHoldRegistry.leaseOf(target.getUUID())
                            .map(lease -> lease.owner().equals(player.getUUID())).orElse(false)) {
                        McaCompat.releaseVillagerHold(target);   // un-freeze a still-waiting (Phase A) escortee
                    }

                });
            }
        }
    }

    /**
     * The escortee to clean up: the objective's locked target, or the selector's answer when the
     * objective never bound one.
     *
     * <p><b>A bound escort never falls back to the selector.</b> It used to, whenever the locked
     * villager was not loaded — and the selector is unbound, so it could hand back a completely
     * different villager, whom the cleanup then unfroze, un-led and took out of follow. The person
     * actually being escorted stayed exactly as the quest had left them. A locked escortee that is
     * not loaded resolves to nobody; {@code EscortHoldRegistry} is what makes sure they are still
     * released when they come back.
     */
    private static Optional<LivingEntity> resolveEscortee(EscortEntityObjective escort, ObjectiveProgress progress,
                                                          ServerPlayer player, ActiveQuest active, ServerLevel level) {
        UUID locked = progress.targetUuid();
        if (!escorteeSelectorAllowed(locked)) {
            return level.getEntity(locked) instanceof LivingEntity le ? Optional.of(le) : Optional.empty();
        }
        return escort.villager().resolve(player, active, level);
    }

    // ---------------------------------------------------------------- helpers

    public static boolean isComplete(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        if (active != null && active.isInstitutional()) {
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (!active.institutionalShapeMatches(current)
                    || resolveGiver(player, active) == null) return false;
        } else if (active != null && active.isExternal()) {
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (!active.institutionalShapeMatches(current)) return false;
        } else if (def.institutionalCommission()) {
            return false;
        }
        // A copy whose definition was edited under it is paused (1.7.0), and a paused quest is not a
        // finished one. Every progress path already refused it; this answer did not, so a reordered
        // datapack could still have its old counts read against new objectives and paid out at turn-in,
        // with a ready toast for a quest the log was showing as paused (1.7.1).
        if (active != null && active.hasLegacyPlaceholderIssuer(player.getUUID())
                && OpportunityEligibility.requiresIssuer(def)) {
            return false; // pre-2.0.3 placeholder board copy awaits issuer recovery or penalty-free release
        }
        if (active != null && QuestDrift.drifted(active, def)) {
            return false;
        }
        if (active != null && active.transactionFault().isPresent()) {
            return false; // held for an operator after a hand-over that could not be verified undone (1.8.0)
        }
        if (CapitalsQuestRequirements.unavailableReason(def).isPresent()) {
            return false;
        }
        if (KingdomQuestLifecycle.activeStatus(def, active, player, resolveGiver(player, active))
                != KingdomQuestLifecycle.ActiveStatus.ALLOW) {
            return false;
        }
        if (active != null && active.isGraphQuarantined() && !active.tryRestoreGraphRecovery(def)) {
            return false;
        }
        if (active != null && active.graphState() != null
                && !dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.isReadyForCompletion(player, def, active)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        List<QuestObjective> objectives = def.objectives();
        List<Integer> owed = dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan
                .owedIndices(player, def, active);
        for (int i : owed) {
            QuestObjective objective = objectives.get(i);
            ObjectiveProgress progress = active.progress(i);
            // An objective that cannot be evaluated is not a satisfied one. Guarding here rather than at
            // each caller covers ready toasts, self-complete, settleProgress, turn-in and the log's
            // ready flag in one place -- every one of them asks this question and nothing else.
            if (objective.unavailableReason(player, active, progress, level).isPresent()) {
                return false;
            }
            if (objective instanceof dev.otectus.mcaquests.quest.objective.CraftCommissionObjective craft) {
                if (craft.consume()) {
                    continue; // verified jointly in ObjectiveSettlementPlan below (accounting for settled_rows)
                }
                if (!craft.isSatisfied(player, progress)) {
                    return false;
                }
                continue;
            }
            if (objective instanceof dev.otectus.mcaquests.quest.objective.ProfessionCommissionObjective prof) {
                if (prof.consume()) {
                    continue; // verified jointly in ObjectiveSettlementPlan below (accounting for settled_rows)
                }
                if (!prof.isSatisfied(player, progress)) {
                    return false;
                }
                continue;
            }
            if (objective instanceof ItemDeliveryObjective delivery) {
                if (delivery.consume() || delivery.destination().isTransfer()) {
                    continue; // verified jointly in ObjectiveSettlementPlan below (accounting for deposits)
                }
                if (!delivery.isSatisfied(player, progress)) {
                    return false;
                }
                continue;
            }
            if (!objective.isSatisfied(player, progress)) {
                return false;
            }
        }
        return active == null || dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan
                .planPreview(player, def, active, owed).isPlanned();
    }

    /**
     * The reason nothing about this quest can count right now, whatever its objectives say (1.9.0).
     *
     * <p>The whole-quest gates, apart from any one objective's availability: a commission whose terms
     * or issuer changed, a definition edited under an accepted copy, a hand-over held for an operator,
     * a capital the quest needs, and a kingdom or civic condition that is not currently met. Progress
     * dispatch and {@link #isComplete} already refused a quest in any of these states; guidance did
     * not ask, so a paused quest could still be drawn as a place to go and do work that would not be
     * counted.
     *
     * <p>Kept separate from {@link #suspensionReason}, which also reports the first unavailable
     * objective. One objective waiting on an optional mod does not stop the others, and the guide for
     * such a quest still points at the work that can be done.
     */
    public static Optional<Component> executionGate(ServerPlayer player, QuestDefinition def,
                                                    ActiveQuest active) {
        if (QuestCapabilities.get(player).map(PlayerQuestData::isReadOnlyPreserved).orElse(false)) {
            return Optional.of(Component.translatable("mcaquests.quest.suspended.definition_changed"));
        }
        Optional<Component> global = globalSuspension(player, def, active);
        if (global.isPresent()) {
            return global;
        }
        KingdomQuestLifecycle.ActiveStatus lifecycle =
                KingdomQuestLifecycle.activeStatus(def, active, player, resolveGiver(player, active));
        if (lifecycle != KingdomQuestLifecycle.ActiveStatus.ALLOW) {
            return Optional.of(Component.translatable("mcaquests.guide.paused.kingdom"));
        }
        return Optional.empty();
    }

    /** The suspension reasons that belong to the quest as a whole rather than to an objective. */
    private static Optional<Component> globalSuspension(ServerPlayer player, QuestDefinition def,
                                                        ActiveQuest active) {
        if (active != null && active.isInstitutional()) {
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (!active.institutionalShapeMatches(current)) {
                return Optional.of(Component.translatable("mcaquests.commission.suspended.terms_changed"));
            }
            if (resolveGiver(player, active) == null) {
                return Optional.of(Component.translatable("mcaquests.commission.suspended.issuer"));
            }
        } else if (active != null && active.isExternal()) {
            QuestDefinition current = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (!active.institutionalShapeMatches(current)) {
                return Optional.of(Component.translatable("mcaquests.quest.suspended.definition_changed"));
            }
        } else if (def.institutionalCommission()) {
            return Optional.of(Component.translatable("mcaquests.commission.suspended.ownership"));
        }
        // A datapack edit that moved this quest's objectives would reinterpret its progress (1.7.0).
        if (active != null && active.hasLegacyPlaceholderIssuer(player.getUUID())
                && OpportunityEligibility.requiresIssuer(def)) {
            return Optional.of(Component.translatable("mcaquests.ui.recovery.issuer_unavailable"));
        }
        if (active != null && QuestDrift.drifted(active, def)) {
            return Optional.of(Component.translatable("mcaquests.quest.suspended.definition_changed"));
        }
        // Held after a hand-over that could not be verified undone (1.8.0). Suspended rather than merely
        // incomplete, so its clock stops while an operator looks and a deadline cannot fail it meanwhile.
        if (active != null && active.transactionFault().isPresent()) {
            return Optional.of(Component.translatable("mcaquests.quest.suspended.transfer_held"));
        }
        if (active != null && (active.isGraphQuarantined()
                || (active.graphState() != null
                        && dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.currentNode(def, active).isEmpty()))) {
            if (!active.tryRestoreGraphRecovery(def)) {
                return Optional.of(Component.translatable("mcaquests.ui.recovery.paused_content"));
            }
        }
        return CapitalsQuestRequirements.unavailableReason(def);
    }

    /**
     * One item several delivery rows of a quest are competing for.
     *
     * @param needed      units still owed across every row that spends this item
     * @param deliverable units the player carries where the hand-over may take them
     */
    public record ItemDeficit(net.minecraft.world.item.Item item, int needed, int deliverable) {
        public int missing() {
            return Math.max(0, needed - deliverable);
        }
    }

    /**
     * The items this quest's delivery rows need more of <em>together</em> than the player can hand over
     * (1.9.0), by the same slot policy and the same per-item reservation {@link #isComplete} applies.
     *
     * <p>Two rows asking for eight bread each are each satisfied by a player carrying eight, and the
     * quest is still not finished: the hand-over cannot spend one stack twice. Every row read "done",
     * the quest had no hand-in, and nothing said why. This is the sum the log was missing.
     */
    public static List<ItemDeficit> aggregateDeficits(ServerPlayer player, QuestDefinition def,
                                                      ActiveQuest active) {
        Map<net.minecraft.world.item.Item, Integer> needed = new java.util.LinkedHashMap<>();
        List<QuestObjective> objectives = def.objectives();
        for (int i : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                .visibleObjectiveIndices(player, def, active)) {
            if (JourneyActivation.waiting(def, active, i)) continue;
            if (objectives.get(i) instanceof ItemDeliveryObjective delivery
                    && (delivery.consume() || delivery.destination().isTransfer())) {
                int owed = delivery.outstandingUnits(active.progress(i));
                if (owed > 0) {
                    needed.merge(delivery.item(), owed, Integer::sum);
                }
            }
        }
        List<ItemDeficit> deficits = new ArrayList<>();
        needed.forEach((item, owed) -> {
            int physical = InventoryTransfer.countIn(player.getInventory(),
                    InventoryTransfer.defaultSourceSlots(player.getInventory()), stack -> stack.is(item));
            int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, item);
            int carried = (int) Math.min(Integer.MAX_VALUE, (long) physical + purse);
            if (carried < owed) {
                deficits.add(new ItemDeficit(item, owed, carried));
            }
        });
        return deficits;
    }

    /**
     * The reason this quest cannot currently progress, if any -- the first objective that reports one
     * (Townstead spec 10.1). A suspended quest keeps its progress and frozen baselines, does not poll,
     * cannot complete, cannot be auto-failed, and resumes untouched when whatever it reads comes back.
     */
    public static Optional<Component> suspensionReason(ServerPlayer player, QuestDefinition def,
                                                       ActiveQuest active) {
        if (active != null && active.isGraphQuarantined()) {
            return Optional.of(Component.translatable(RecoveryReasons.PAUSED_CONTENT)
                    .append(Component.literal(" (" + active.questId() + ")")));
        }
        Optional<Component> global = globalSuspension(player, def, active);
        if (global.isPresent()) {
            return global;
        }
        ServerLevel level = (ServerLevel) player.level();
        List<QuestObjective> objectives = def.objectives();
        for (int i : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                .visibleObjectiveIndices(player, def, active)) {
            if (JourneyActivation.waiting(def, active, i)) continue;
            Optional<Component> reason = objectives.get(i)
                    .unavailableReason(player, active, active.progress(i), level);
            if (reason.isPresent()) {
                return reason;
            }
        }
        return Optional.empty();
    }

    /** True when any objective of this quest currently reports itself unavailable. */
    /**
     * True when an objective of this quest had bound a villager and that villager is now gone for good.
     *
     * <p>Distinct from {@link #isSuspended}: every lost target is also a suspension, but most suspensions
     * are temporary (a mod uninstalled, a chunk unloaded) and recover on their own. Only a pack that set
     * {@code failure.fail_on_target_lost} asks for this to end the quest instead of pausing it.
     */
    public static boolean hasLostBoundTarget(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        if (!(player.level() instanceof ServerLevel level)) {
            return false;
        }
        List<QuestObjective> objectives = def.objectives();
        for (int i : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                .visibleObjectiveIndices(player, def, active)) {
            if (JourneyActivation.waiting(def, active, i)) continue;
            if (objectives.get(i) instanceof VillagerTargeted targeted
                    && active.progress(i).targetUuid() != null
                    && ObjectiveSupport.boundTargetLost(targeted.targetSelector(), active,
                            active.progress(i), level).isPresent()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isSuspended(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        return suspensionReason(player, def, active).isPresent();
    }

    /** Whether {@code active} may be turned in at {@code villager}, honouring its turn-in mode (spec section 17). */
    public static boolean canTurnInAt(ActiveQuest active, QuestDefinition def, Entity villager) {
        if (!McaCompat.isMcaVillager(villager)) {
            return false;
        }
        boolean isGiver = villager.getUUID().equals(active.villagerUuid());
        if (active.isExternal()) {
            return isGiver;
        }
        if (!giverProfessionPermitsActive(active, def, villager)) {
            return false;
        }
        return switch (def.turnIn().mode()) {
            // The fallback is "if the original giver is gone", and it now asks. Reading the flag
            // alone let a player hand a quest to the villager beside them while the giver stood
            // there too; an unloaded giver still permits it, because nothing here can tell an
            // unloaded villager from a dead one (see GiverPresence).
            case ORIGINAL_GIVER -> isGiver
                    || (giverPresence(active, villager).permitsSameProfessionFallback(
                            McaQuestsConfig.COMMON.allowTurnInToSameProfessionIfOriginalMissing.get())
                        && sameProfessionAsGiver(active, def, villager));
            case ANY_VILLAGER -> !MobCompatBridge.isOutlaw(villager)
                    || MobCompatCharacterCondition.isMobCompatTargeted(def);
            case SAME_PROFESSION -> isGiver || sameProfessionAsGiver(active, def, villager);
            case SPECIFIED_PROFESSION -> ProfessionMatcher.matchesAny(def.turnIn().professions(),
                    McaCompat.getProfessionId(villager).orElse(null), profMode());
            case SELF_COMPLETE -> false; // completed automatically, never via the menu
        };
    }

    /** Where the giver is, read from the level the candidate villager is standing in. */
    private static GiverPresence giverPresence(ActiveQuest active, Entity villager) {
        return villager.level() instanceof ServerLevel level
                ? GiverPresence.of(level, active)
                : GiverPresence.UNLOADED_OR_UNKNOWN;
    }

    private static boolean sameProfessionAsGiver(ActiveQuest active, QuestDefinition def, Entity villager) {
        Optional<MobCompatBridge.ProxyCharacterInfo> mcInfo = MobCompatBridge.characterInfo(villager);
        if (MobCompatCharacterCondition.isMobCompatTargeted(def)) {
            return mcInfo.isPresent() && MobCompatCharacterCondition.matchesCharacterConditions(
                    def.effectiveConditions().orElse(null), mcInfo.get());
        }
        if (mcInfo.isPresent()) {
            MobCompatBridge.ProxyCharacterInfo ci = mcInfo.get();
            if (ci.isActiveOutlaw()
                    || (!ci.isResidentReleased()
                    && ci.archetype().isSpeciesExclusive()
                    && MobCompatBridge.speciesExclusiveOffersEnabled())) {
                return false;
            }
        }
        ResourceLocation giverProfession = active.villagerProfession();
        ResourceLocation actual = McaCompat.getProfessionId(villager).orElse(null);
        return giverProfession != null && actual != null
                && ProfessionMatcher.matches(giverProfession, actual, profMode());
    }

    private static ProfessionMatchingMode profMode() {
        return McaQuestsConfig.COMMON.professionMatchingMode.get();
    }

    /**
     * Active quests worth showing at this villager: ones it gave, ones ready and turn-in-able here, and
     * ones waiting for a delivery this villager is the authorized recipient of.
     *
     * <p>That third case is new, and it is the one that made a "take these to Rowan" quest impossible
     * to finish through the interface: Rowan neither gave the quest nor takes its reward, so the menu
     * she opened showed her own offers and no sign of the parcel the player was carrying for her.
     */
    private static List<ActiveQuest> relevantActiveQuests(ServerPlayer player, Entity villager, PlayerQuestData data) {
        Set<ActiveQuest> awaitingDelivery = Collections.newSetFromMap(new IdentityHashMap<>());
        awaitingDelivery.addAll(DeliveryService.recipientActives(player, villager));
        List<ActiveQuest> relevant = new ArrayList<>();
        for (ActiveQuest active : data.active()) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            boolean isGiver = active.villagerUuid().equals(villager.getUUID());
            boolean turnInableHere = isComplete(player, def, active) && canTurnInAt(active, def, villager);
            if (isGiver || turnInableHere || awaitingDelivery.contains(active)) {
                relevant.add(active);
            }
        }
        // Surface a ready, turn-in-able quest ahead of an in-progress one.
        relevant.sort(Comparator.comparingInt(active -> {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            QuestDefinition def = base == null ? null : active.resolve(base);
            boolean ready = def != null && isComplete(player, def, active) && canTurnInAt(active, def, villager);
            return ready ? 0 : 1;
        }));
        return relevant;
    }

    public static Entity resolveGiver(ServerPlayer player, ActiveQuest active) {
        if (player.level() == null || active == null
                || active.isBoardGiverless()
                || active.hasLegacyPlaceholderIssuer(player.getUUID())) {
            return null;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return null;
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, active.dimension()));
        return level != null ? level.getEntity(active.villagerUuid()) : null;
    }

    /**
     * Reconciles pre-2.0.3 board quest copies whose stored issuer was mistakenly the accepting player's
     * own UUID, rebinding them to the linked opportunity's authoritative NPC issuer when available
     * while retaining all deposits, frozen rolls, and timestamps (HIGH-04).
     */
    public static void reconcileLegacyBoardIssuersOnLogin(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        QuestCapabilities.get(player).ifPresent(data -> {
            if (data.isReadOnlyPreserved()) {
                return;
            }
            var oppData = dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData.get(server);
            for (ActiveQuest active : data.active()) {
                if (!active.hasLegacyPlaceholderIssuer(player.getUUID()) || active.opportunityId() == null) {
                    continue;
                }
                oppData.get(active.opportunityId()).ifPresent(opp -> {
                    UUID realIssuer = opp.giverNpcUuid();
                    if (realIssuer != null && !realIssuer.equals(player.getUUID())
                            && !realIssuer.equals(ActiveQuest.BOARD_ISSUER_UUID)) {
                        ServerLevel oppLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, opp.dimension()));
                        Entity loaded = oppLevel == null ? null : oppLevel.getEntity(realIssuer);
                        Component name = loaded != null ? McaCompat.getVillagerDisplayName(loaded) : null;
                        ResourceLocation prof = loaded != null ? McaCompat.getProfessionId(loaded).orElse(null) : null;
                        active.rebindLegacyBoardIssuer(realIssuer, name, prof);
                    }
                });
            }
        });
    }

    /** Shared lifecycle lookup; callers must tolerate an unloaded giver. */
    @Nullable
    public static Entity resolveGiverForLifecycle(ServerPlayer player, ActiveQuest active) {
        return resolveGiver(player, active);
    }

    /**
     * The community of a giver that is not loaded and whose quest predates the frozen village id: the
     * only way left to find it is to ask which village lists that UUID as a resident. Reached once per
     * such turn-in, never on a tick path.
     */
    private static Optional<dev.otectus.mcaquests.quest.reputation.QuestReputation.Community>
            scanForCommunity(MinecraftServer server, ActiveQuest active) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, active.dimension()));
        if (level == null) {
            return Optional.empty();
        }
        OptionalInt villageId = McaCompat.findVillageOfResident(level, active.villagerUuid());
        return villageId.isPresent()
                ? Optional.of(dev.otectus.mcaquests.quest.reputation.QuestReputation
                        .inLevel(level, villageId.getAsInt()))
                : Optional.empty();
    }

    /** The open situation instance behind a synthetic offer id, scoped to the villager's village (0.8.0). */
    private static Optional<SituationInstance> findOpenSituation(MinecraftServer server, Entity villager,
                                                                ResourceLocation syntheticId) {
        Optional<ResourceLocation> sourceId = SituationIds.sourceIdOf(syntheticId);
        java.util.OptionalInt villageId = McaCompat.getHomeVillageId(villager);
        if (sourceId.isEmpty() || villageId.isEmpty()) {
            return Optional.empty();
        }
        return SituationSavedData.get(server).openInstancesInVillage(villageId.getAsInt()).stream()
                .filter(instance -> instance.defId().equals(sourceId.get()))
                .findFirst();
    }

    /**
     * Public read-only convenience overload for add-ons: the offers {@code villager} could currently give
     * {@code player}, resolving the player's quest data internally (empty when the player has none). Lets a
     * dialogue mod ask "does this villager have work for me?" without touching {@link PlayerQuestData}.
     */
    public static List<QuestDefinition> eligibleOffers(ServerPlayer player, Entity villager) {
        return QuestCapabilities.get(player)
                .map(data -> eligibleOffers(player, villager, data))
                .orElseGet(List::of);
    }

    /** True when {@code villager} has at least one eligible offer for {@code player} right now. */
    public static boolean hasEligibleOffer(ServerPlayer player, Entity villager) {
        return !eligibleOffers(player, villager).isEmpty();
    }

    /**
     * True when {@code player} has an active quest — given by, or turn-in-able at, {@code villager} — whose
     * objectives are all satisfied (ready to hand in now). Read-only.
     */
    public static boolean hasReadyTurnIn(ServerPlayer player, Entity villager) {
        return QuestCapabilities.get(player).map(data -> data.active().stream().anyMatch(active -> {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                return false;
            }
            QuestDefinition def = active.resolve(base);
            return isComplete(player, def, active) && canTurnInAt(active, def, villager);
        })).orElse(false);
    }

    /**
     * Advances every {@link ExternalSignalObjective} in the player's active quests that matches
     * {@code signalId} (and, if the objective is villager-specific, {@code villagerUuid}) by one step, then
     * runs the same post-progress sequence as the per-tick handler (self-complete SELF_COMPLETE quests →
     * ready transitions → log sync) so a conversation-driven objective completes immediately. Generic: any
     * add-on that registers an {@code ExternalSignalObjective} type can push progress through it.
     * {@code villagerUuid} may be null when the signal is not tied to a specific villager.
     */
    public static void notifyExternalObjective(ServerPlayer player, ResourceLocation signalId,
                                               @Nullable UUID villagerUuid) {
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isEmpty()) {
            return;
        }
        PlayerQuestData data = dataOpt.get();
        boolean advanced = false;
        for (ActiveQuest active : new ArrayList<>(data.active())) {
            if (reconcileActiveQuestGiverProfession(player, active, data, true)) {
                continue;
            }
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            // The same gate every in-mod credit passes through (forActiveObjectives): a copy paused by a
            // definition edit takes no progress from an add-on either (1.7.1).
            if (CapitalsQuestRequirements.unavailableReason(def).isPresent() || QuestDrift.drifted(active, def)) {
                continue;
            }
            List<QuestObjective> objectives = def.objectives();
            for (int i = 0; i < objectives.size(); i++) {
                QuestObjective objective = objectives.get(i);
                if (objective instanceof ExternalSignalObjective signal
                        && signal.matchesSignal(signalId, villagerUuid)) {
                    ObjectiveProgress progress = active.progress(i);
                    if (objective.unavailableReason(player, active, progress, player.serverLevel()).isEmpty()
                            && progress.count() < objective.required()) {
                        progress.add(1);
                        advanced = true;
                    }
                }
            }
        }
        if (!advanced) {
            return;
        }
        settleProgress(player);
    }

    /**
     * Runs the same post-progress sequence as the per-tick handler (self-complete SELF_COMPLETE quests →
     * ready transitions → log sync), so progress pushed in outside the tick loop — an external add-on
     * signal, or a villager conversation — lands on the client immediately instead of up to a second later.
     */
    public static void settleProgress(ServerPlayer player) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return;
        }
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.evaluateAndDispatchAll(player, data);
        for (ActiveQuest active : new ArrayList<>(data.active())) {
            QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                QuestDefinition def = active.resolve(base);
                if (def.turnIn().mode() == TurnInMode.SELF_COMPLETE && !active.rewardClaimed()
                        && isComplete(player, def, active)) {
                    selfComplete(player, active);
                }
            });
        }
        checkReadyTransitions(player);
        syncLog(player);
    }

    /** Re-evaluates ready state and syncs quest log without auto-completing SELF_COMPLETE quests or paying rewards. */
    public static void syncProgressWithoutCompleting(ServerPlayer player) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return;
        }
        checkReadyTransitions(player);
        syncLog(player);
    }

    static Optional<Component> preAcceptFailure(ServerPlayer player, @javax.annotation.Nullable Entity villager,
                                                ServerLevel targetLevel, OptionalInt strictVillageId,
                                                QuestDefinition def) {
        for (QuestObjective objective : def.objectives()) {
            if (objective instanceof dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective building) {
                Optional<Component> reason = building.canAccept(player, villager, targetLevel, strictVillageId);
                if (reason.isPresent()) {
                    return reason;
                }
            }
        }
        return Optional.empty();
    }

    private static Component appendBuildingAssessmentDialogue(ServerPlayer player, QuestDefinition def,
                                                            ActiveQuest active, Component dialogue) {
        List<QuestObjective> objectives = def.objectives();
        Component out = dialogue;
        for (int i = 0; i < objectives.size(); i++) {
            if (objectives.get(i) instanceof dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective building
                    && !building.isSatisfied(player, active.progress(i))) {
                Optional<Component> explanation = dev.otectus.mcaquests.quest.objective.TownsteadBuildingAssessment
                        .assess(building, player, active, active.progress(i))
                        .explanation(building);
                if (explanation.isPresent()) {
                    out = Component.empty().append(out).append("\n").append(explanation.get());
                }
            }
        }
        return out;
    }

    static List<QuestDefinition> eligibleOffers(ServerPlayer player, Entity villager, PlayerQuestData data) {
        // One pass object for the whole sweep: the giver's profession, age, hearts and MCA snapshot are
        // read once and reused by every filter across every candidate quest (Phase 1 section 3).
        return eligibleOffers(OfferFilters.Pass.of(player, villager, data));
    }

    /** As above, reusing a {@link OfferFilters.Pass} the caller has already built. */
    static List<QuestDefinition> eligibleOffers(OfferFilters.Pass pass) {
        // MCA: Crime (1.7.1): the law does not do business with a wanted player. Decided before the
        // filters rather than inside them, because it is a property of the player and the giver's
        // office, not of any quest.
        if (dev.otectus.mcaquests.compat.CrimeBridge.refusesService(pass.player(), pass.villager())) {
            return List.of();
        }
        List<QuestDefinition> filtered = QuestRegistry.all().stream()
                .filter(def -> def.narrativeMetaOrNone().allowRandomDirectOffer())
                .filter(def -> OfferFilters.passes(pass, def))
                .sorted(Comparator.comparing(def -> def.id().toString()))
                .toList();
        // Deduplicate by quest ID BEFORE weighted selection (HIGH-05): an eligible explicit local
        // opportunity takes precedence over an identical ordinary definition rather than appearing twice.
        Map<ResourceLocation, QuestDefinition> deduped = new java.util.LinkedHashMap<>();
        for (QuestDefinition def : collapseChainsToFurthestStage(filtered)) {
            deduped.put(def.id(), def);
        }
        for (QuestDefinition def : DynamicOfferSource.collect(pass)) {
            deduped.put(def.id(), def);
        }
        for (QuestDefinition def : dev.otectus.mcaquests.narrative.opportunity.OpportunityManager
                .collectVillagerOffers(pass)) {
            deduped.put(def.id(), def);
        }
        return new ArrayList<>(deduped.values());
    }

    /**
     * Accepts a dynamic {@code QuestOpportunity} directly through the unified {@link OpportunityEligibility}
     * policy, staging all required bindings before claiming and never substituting the player as an MCA issuer.
     */
    public static boolean acceptOpportunity(ServerPlayer player, UUID opportunityId) {
        return acceptOpportunity(player, opportunityId, null).eligible();
    }

    /** Result of a revision-checked opportunity acceptance without exposing internal eligibility types in the API jar. */
    public record OpportunityAcceptResult(boolean eligible, String reasonKey, String diagnostic) {
    }

    /**
     * Revision-checked board acceptance returning a concise result for protocol 25 handlers.
     */
    public static OpportunityAcceptResult acceptOpportunity(ServerPlayer player,
                                                            UUID opportunityId,
                                                            @Nullable Integer expectedRevision) {
        OpportunityEligibility.Evaluation eval = acceptOpportunityDetailed(player, opportunityId, expectedRevision);
        return new OpportunityAcceptResult(eval.eligible(), eval.reasonKey(), eval.detail());
    }

    private static OpportunityEligibility.Evaluation acceptOpportunityDetailed(ServerPlayer player,
                                                                               UUID opportunityId,
                                                                               @Nullable Integer expectedRevision) {
        MinecraftServer server = player.getServer();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (server == null || data == null || opportunityId == null) {
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, null,
                    "mcaquests.ui.recovery.unknown", "missing_context", false);
        }
        var oppOpt = dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData.get(server).get(opportunityId);
        if (oppOpt.isEmpty()) {
            player.sendSystemMessage(Component.translatable("mcaquests.ui.recovery.intake_closed"));
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, null,
                    "mcaquests.ui.recovery.intake_closed", "opportunity_missing", false);
        }
        var opp = oppOpt.get();
        OpportunityEligibility.Evaluation eval = OpportunityEligibility.evaluateBoard(
                server, player, data, opp, expectedRevision);
        if (!eval.eligible()) {
            if (McaQuestsConfig.COMMON.questChatMessages.get() && !eval.reasonKey().isBlank()) {
                player.sendSystemMessage(Component.translatable(eval.reasonKey()));
            }
            return eval;
        }

        QuestDefinition def = QuestDefinitions.resolve(opp.questDefinitionId()).orElse(null);
        if (def == null) {
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, opp,
                    "mcaquests.ui.recovery.paused_content", "missing_definition", false);
        }
        Entity resolvedIssuer = eval.resolvedIssuer();
        ServerLevel oppLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, opp.dimension()));
        long now = ((ServerLevel) player.level()).getGameTime();
        long dayTime = ((ServerLevel) player.level()).getDayTime();

        // Shared preparation: resolve template values once and recheck the concrete definition BEFORE claim.
        ResolvedTemplate frozen = null;
        QuestDefinition accepted = def;
        String mcaName = McaCompat.getPlayerName(player);
        PlaceholderResolver resolver = PlaceholderResolver.forPlayerName(mcaName);
        if (def.isTemplate()) {
            if (resolvedIssuer == null) {
                return OpportunityEligibility.Evaluation.deny(
                        OpportunityEligibility.Source.BOARD, opp,
                        "mcaquests.ui.recovery.issuer_unavailable", "template_requires_issuer", true);
            }
            TemplateSpec spec = def.template().orElseThrow();
            OfferFilters.Pass pass = OfferFilters.Pass.of(player, resolvedIssuer, data);
            Optional<ResolvedTemplate> values = spec.resolveValues(pass.contextFor(def));
            Optional<TemplateSpec.Concrete> concrete = values.flatMap(spec::toConcrete);
            if (values.isEmpty() || concrete.isEmpty()) {
                return OpportunityEligibility.Evaluation.deny(
                        OpportunityEligibility.Source.BOARD, opp,
                        "mcaquests.ui.recovery.changed", "template_unresolvable", true);
            }
            frozen = values.get();
            accepted = def.withConcrete(concrete.get());
            resolver = new PlaceholderResolver(frozen, mcaName);
            if (!OfferFilters.passes(pass, accepted) || !CapitalsQuestRequirements.allowsOffer(accepted)) {
                return OpportunityEligibility.Evaluation.deny(
                        OpportunityEligibility.Source.BOARD, opp,
                        "mcaquests.ui.recovery.intake_closed", "concrete_ineligible", false);
            }
        }
        if (oppLevel != null && preAcceptFailure(player, resolvedIssuer, oppLevel, opp.settlementId(), accepted).isPresent()) {
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, opp,
                    "mcaquests.ui.recovery.intake_closed", "pre_accept_blocked", true);
        }

        UUID issuerUuid = resolvedIssuer != null ? resolvedIssuer.getUUID() : ActiveQuest.BOARD_ISSUER_UUID;
        Component issuerName = resolvedIssuer != null
                ? McaCompat.getVillagerDisplayName(resolvedIssuer)
                : Component.translatable("mcaquests.ui.opportunity.issuer_board");
        ResourceLocation issuerProf = resolvedIssuer != null
                ? McaCompat.getProfessionId(resolvedIssuer).orElse(null) : null;
        OptionalInt villageId = opp.settlementId();
        if (villageId.isEmpty() && resolvedIssuer != null) {
            villageId = dev.otectus.mcaquests.quest.reputation.QuestReputation.resolve(resolvedIssuer)
                    .map(c -> OptionalInt.of(c.villageId()))
                    .orElseGet(OptionalInt::empty);
        }

        ActiveQuest active = ActiveQuest.create(accepted.id(), issuerUuid, issuerName, issuerProf,
                opp.dimension(), now, OptionalLong.of(dayTime), villageId,
                accepted.objectives().size(), frozen, null);
        active.setOpportunityId(opportunityId);
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialize(active, accepted, now);
        if (resolvedIssuer != null) {
            bindVillagerTargets(player, resolvedIssuer, accepted, active);
        }
        if (!JourneyActivation.bindRequiredSites(player, active, accepted)
                || (resolvedIssuer != null && !KingdomQuestLifecycle.bindAtAccept(accepted, active, player, resolvedIssuer))) {
            if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                player.sendSystemMessage(Component.translatable("mcaquests.ui.recovery.changed"));
            }
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, opp,
                    "mcaquests.ui.recovery.changed", "binding_failed", true);
        }
        QuestDrift.capture(active, accepted);
        freezeRandomizedRewards(player, accepted, active);
        if (resolvedIssuer != null) {
            bindDestinations(player, resolvedIssuer, accepted, active);
        }
        if (oppLevel != null) {
            freezeTownsteadBaselines(player, accepted, active, oppLevel);
        }

        // Reserve and commit claim + player copy together BEFORE events, activation, or rival retirement.
        var reservation = dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                .reserveExactOpportunity(server, opportunityId, player.getUUID(), eval.observedRevision());
        if (!reservation.accepted()) {
            if (McaQuestsConfig.COMMON.questChatMessages.get()) {
                player.sendSystemMessage(Component.translatable("mcaquests.ui.recovery.changed"));
            }
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, opp,
                    "mcaquests.ui.recovery.changed", reservation.reason(), true);
        }
        if (!dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                .commitVillagerOfferReservation(server, opportunityId, player.getUUID(), active.instance())) {
            dev.otectus.mcaquests.narrative.opportunity.OpportunityManager.INSTANCE
                    .rollbackVillagerOfferReservation(server, opportunityId, player.getUUID(), active.instance());
            return OpportunityEligibility.Evaluation.deny(
                    OpportunityEligibility.Source.BOARD, opp,
                    "mcaquests.ui.recovery.changed", "commit_failed", true);
        }
        data.add(active);
        if (resolvedIssuer != null && resolvedIssuer.isAlive()) {
            dev.otectus.mcaquests.state.DeadGiversData.get(server).clearDeath(resolvedIssuer.getUUID());
        }
        if (active.graphState() == null) {
            for (int i = 0; i < accepted.objectives().size(); i++) {
                JourneyActivation.start(player, active, accepted, i);
            }
        }
        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.activateInitialNode(player, active, accepted, now);
        dev.otectus.mcaquests.quest.guide.GuideProgressEvaluator.evaluateRetroactive(player, active);
        if (McaQuestsConfig.COMMON.autoTrackNewQuests.get()) {
            GuidanceService.noteAccepted(player, active);
        }
        if (resolvedIssuer != null && resolvedIssuer.level() instanceof ServerLevel acceptedIn
                && McaQuestsConfig.COMMON.guidanceRememberWhereabouts.get()) {
            data.knownPlaces().observe(resolvedIssuer.getUUID(), active.villagerName().getString(),
                    acceptedIn.dimension().location(), resolvedIssuer.blockPosition(), acceptedIn.getGameTime(),
                    dev.otectus.mcaquests.state.KnownPlaces.Source.ACCEPTED);
        }
        if (resolvedIssuer != null) {
            MinecraftForge.EVENT_BUS.post(new QuestAcceptedEvent(player, resolvedIssuer, accepted));
            TownsteadLifecycle.dispatch(player, active, resolvedIssuer, TownsteadLifecycle.Phase.ACCEPTED);
        }
        if (McaQuestsConfig.COMMON.questChatMessages.get()) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.quest_accepted", accepted.title(resolver)));
        }
        syncLog(player);
        dev.otectus.mcaquests.narrative.WorldAffairsSync.sendTo(player);
        return eval;
    }

    /**
     * Within each chain, keep only the furthest unlocked stage so a villager never offers an earlier
     * and a later stage of the same arc at once (e.g. a still-on-cooldown stage 1 alongside stage 2).
     * Standalone quests and same-stage branches pass through unchanged. Deterministic.
     */
    private static List<QuestDefinition> collapseChainsToFurthestStage(List<QuestDefinition> defs) {
        Map<String, Integer> maxStage = new HashMap<>();
        for (QuestDefinition def : defs) {
            def.chain().ifPresent(chain -> maxStage.merge(chain.chain(), chain.stage(), Math::max));
        }
        return defs.stream()
                .filter(def -> def.chain()
                        .map(chain -> chain.stage() == maxStage.get(chain.chain()))
                        .orElse(true))
                .toList();
    }

    /**
     * Deterministic, server-authoritative offer selection from the eligible pool. Candidates are grouped
     * into priority tiers ({@link #effectivePriority}: a chain continuation defaults above standalone, and a
     * datapack can override with {@code priority}); the highest tiers fill slots first, and within a tier
     * each quest is weighted by its context-sensitive {@link QuestDefinition#effectiveWeight}. One
     * {@link McaVillagerSnapshot} is shared across the weight evaluations.
     *
     * <p>The seed is supplied rather than derived here, because <em>when</em> a villager's offers change is
     * now {@link OfferSessionService}'s decision and not a side effect of the world day rolling over.
     */
    static List<QuestDefinition> selectOffers(OfferFilters.Pass pass, List<QuestDefinition> eligible,
                                              long seed) {
        int slots = McaQuestsConfig.COMMON.offersPerVillager.get();
        ToIntFunction<QuestDefinition> weightFn = weightFn(pass);
        List<QuestDefinition> chosen = new ArrayList<>();
        List<Integer> tiers = eligible.stream().map(QuestManager::effectivePriority).distinct()
                .sorted(Comparator.reverseOrder()).toList();
        Set<String> usedGroups = new HashSet<>();
        for (int tier : tiers) {
            if (chosen.size() >= slots) {
                break;
            }
            List<QuestDefinition> bucket = eligible.stream().filter(def -> effectivePriority(def) == tier).toList();
            chosen.addAll(pickDiverse(bucket, weightFn, seed, slots - chosen.size(), usedGroups));
        }
        return chosen;
    }

    /**
     * Ranks replacement candidates for single-slot refill using the exact priority-tier and
     * offer-group diversity ordering of {@link #selectOffers}, given groups already visible on the menu.
     */
    static List<QuestDefinition> selectReplacementCandidates(OfferFilters.Pass pass, List<QuestDefinition> pool,
                                                             Set<String> alreadyUsedGroups, long seed) {
        if (pool.isEmpty()) {
            return List.of();
        }
        ToIntFunction<QuestDefinition> weightFn = weightFn(pass);
        List<Integer> tiers = pool.stream().map(QuestManager::effectivePriority).distinct()
                .sorted(Comparator.reverseOrder()).toList();
        List<QuestDefinition> ordered = new ArrayList<>(pool.size());
        for (int tier : tiers) {
            List<QuestDefinition> bucket = pool.stream().filter(def -> effectivePriority(def) == tier).toList();
            List<QuestDefinition> diverseFirst = new ArrayList<>();
            List<QuestDefinition> repeatGroups = new ArrayList<>();
            for (QuestDefinition def : bucket) {
                String group = def.offerGroup().orElse("");
                if (group.isEmpty() || !alreadyUsedGroups.contains(group)) {
                    diverseFirst.add(def);
                } else {
                    repeatGroups.add(def);
                }
            }
            if (!diverseFirst.isEmpty()) {
                ordered.addAll(WeightedPicker.pickMany(diverseFirst, weightFn, seed, diverseFirst.size()));
            }
            if (!repeatGroups.isEmpty()) {
                ordered.addAll(WeightedPicker.pickMany(repeatGroups, weightFn, seed + 17L, repeatGroups.size()));
            }
        }
        return ordered;
    }

    /** A quest's context-sensitive weight in this pass, sharing the pass's one MCA snapshot. */
    static ToIntFunction<QuestDefinition> weightFn(OfferFilters.Pass pass) {
        return def -> def.effectiveWeight(pass.contextFor(def));
    }

    /**
     * Weighted selection within one priority tier, taking at most one quest per
     * {@link QuestDefinition#offerGroup() offer group} before allowing seconds (spec §5.9).
     *
     * <p>The problem this solves is arithmetic, not aesthetic. With three slots and a catalogue in which
     * dozens of quests are "a villager needs something", plain weighted selection will regularly fill
     * every slot with the same kind of errand, and the menu stops looking like a village with things
     * going on. So the first pass draws from a pool with one representative per unused group; only if
     * slots remain does it fall back to the ordinary weighted draw over everything left.
     *
     * <p><b>Priority still wins.</b> Grouping happens inside a tier, never across tiers, so an emergency
     * cannot be crowded out by diversity. And an ungrouped quest — every pre-1.4.1 datapack — is never
     * excluded by this pass, so third-party content behaves exactly as it did.
     *
     * <p>{@code usedGroups} carries across tiers, so a need emergency at priority 8 also spends the
     * need group for the ordinary tier below it. That is deliberate: the player should not see the same
     * theme twice merely because one instance of it was urgent.
     */
    private static List<QuestDefinition> pickDiverse(List<QuestDefinition> bucket,
                                                     ToIntFunction<QuestDefinition> weightFn, long seed,
                                                     int slots, Set<String> usedGroups) {
        if (slots <= 0 || bucket.isEmpty()) {
            return List.of();
        }
        List<QuestDefinition> chosen = new ArrayList<>();
        List<QuestDefinition> remaining = new ArrayList<>(bucket);

        // First pass: at most one from each group not yet represented. Ungrouped quests all stay in the
        // pool, because "no group" is not a group and they must not shut each other out.
        while (chosen.size() < slots) {
            Set<String> seenThisPass = new HashSet<>();
            List<QuestDefinition> candidates = new ArrayList<>();
            for (QuestDefinition def : remaining) {
                String group = def.offerGroup().orElse("");
                if (group.isEmpty()) {
                    candidates.add(def);
                } else if (!usedGroups.contains(group) && seenThisPass.add(group)) {
                    candidates.add(def);
                }
            }
            if (candidates.isEmpty()) {
                break;
            }
            List<QuestDefinition> picked = WeightedPicker.pickMany(candidates, weightFn,
                    seed + chosen.size(), 1);
            if (picked.isEmpty()) {
                break;
            }
            QuestDefinition winner = picked.get(0);
            winner.offerGroup().filter(g -> !g.isEmpty()).ifPresent(usedGroups::add);
            chosen.add(winner);
            remaining.remove(winner);
        }

        // Second pass: every group has had its chance, so fill what is left on weight alone.
        if (chosen.size() < slots && !remaining.isEmpty()) {
            chosen.addAll(WeightedPicker.pickMany(remaining, weightFn, seed, slots - chosen.size()));
        }
        return chosen;
    }

    /**
     * Offer priority tier: explicit {@code priority}, else a situation offer defaults to the configured
     * {@code situationDefaultPriority} (so the village's needs stand out), else a chain continuation
     * (stage &gt; 1) defaults above standalone.
     */
    private static int effectivePriority(QuestDefinition def) {
        if (def.priority().isPresent()) {
            return def.priority().get();
        }
        if (def.category().map(SituationOffer.CATEGORY::equals).orElse(false)) {
            return McaQuestsConfig.COMMON.situationDefaultPriority.get();
        }
        return isChainContinuation(def) ? 1 : 0;
    }

    /**
     * The live Townstead calendar token for a {@code period} repeat rule, or empty when the rule is not
     * periodic or the calendar cannot be read (spec §5.6).
     */
    private static Optional<String> periodToken(ServerPlayer player, QuestDefinition def) {
        if (!def.repeat().isPeriodic()) {
            return Optional.empty();
        }
        return new TownsteadEvaluation().calendar(player.getServer())
                .flatMap(calendar -> def.repeat().period().orElseThrow().token(calendar));
    }

    /**
     * True when a {@code period} quest has already been completed in the period the world is currently
     * in (spec §5.6, §12.3).
     *
     * <p>An unreadable calendar answers <b>false</b> here rather than true. That is not a loophole: the
     * fallback cooldown armed at completion is still in force, so the quest is held back by ticks
     * instead of by a token, and the player is never permanently locked out of a seasonal quest because
     * Townstead was uninstalled for an evening.
     */
    static boolean completedThisPeriod(ServerPlayer player, PlayerQuestData data,
                                               QuestDefinition def, UUID villagerUuid) {
        if (!def.repeat().isPeriodic()) {
            return false;
        }
        String token = periodToken(player, def).orElse("");
        return data.history().completedInPeriod(def.id(), villagerUuid,
                def.repeat().scope() == RepeatRule.RepeatScope.GIVER, token);
    }

    /** ONCE-quest completion count: per-villager for chain stages (1:1 arcs), global for standalone quests. */
    static int onceCompletionCount(PlayerQuestData data, QuestDefinition def, UUID villagerUuid) {
        return def.chain().isPresent()
                ? data.history().completionCountByGiver(def.id(), villagerUuid)
                : data.history().completionCount(def.id());
    }

    /**
     * The objectives as the client renders them.
     *
     * <p>The counts used to be appended to the sentence as a literal {@code "  (3/24)"}. They are sent
     * as numbers now, so the client can draw a bar and a done/pending icon rather than parsing a
     * string it has no business parsing; the text is just the text.
     */
    private static List<CardObjective> objectiveLines(ServerPlayer player, QuestDefinition def,
                                                      @Nullable ActiveQuest active) {
        return objectiveLines(player, def, active, null);
    }

    /**
     * As above, for a screen that is standing in front of a particular villager.
     *
     * <p>{@code villager} is what turns an item obligation from a counter into an action: the delivery
     * fields say what has been handed over, what the player is carrying under the slot policy the
     * transaction will actually use, whether <em>this</em> villager may take it, and why not. Passed
     * {@code null} by the quest log, which shows the same numbers but offers no remote hand-in — a log
     * opened three villages away must not be a place goods can change hands.
     */
    private static List<CardObjective> objectiveLines(ServerPlayer player, QuestDefinition def,
                                                      @Nullable ActiveQuest active,
                                                      @Nullable Entity villager) {
        List<CardObjective> lines = new ArrayList<>();
        Optional<Component> capitals = active == null ? Optional.empty()
                : CapitalsQuestRequirements.unavailableReason(def);
        capitals.ifPresent(reason -> lines.add(new CardObjective(reason, 0, 0,
                CardObjective.State.UNAVAILABLE, ItemStack.EMPTY)));
        List<QuestObjective> objectives = def.objectives();
        Set<Integer> visibleIndices = active == null
                ? dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.initialObjectiveIndices(def)
                : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                        .visibleObjectiveIndices(player, def, active);
        for (int i = 0; i < objectives.size(); i++) {
            if (!visibleIndices.contains(i) || JourneyActivation.waiting(def, active, i)) {
                continue;
            }
            QuestObjective objective = objectives.get(i);
            // Pass the objective's own progress so a villager-targeted line names the villager the quest
            // actually bound, not whichever relative happens to be loaded when the log is rebuilt.
            Component line = active != null
                    ? objective.describe(player, active, active.progress(i), (ServerLevel) player.level())
                    : objective.describe();
            ItemStack icon = objective.icon();
            if (active == null) {
                lines.add(CardObjective.offered(line, objective.required(), icon).withSemantic(semantic(objective), i));
                continue;
            }
            if (capitals.isPresent()) {
                lines.add(new CardObjective(line, active.progress(i).count(), objective.required(),
                        CardObjective.State.UNAVAILABLE, icon));
                continue;
            }
            Optional<Component> unavailable = objective.unavailableReason(
                    player, active, active.progress(i), (ServerLevel) player.level());
            if (unavailable.isPresent()) {
                // No counter: "0/45" beside an objective nothing can advance reads as failure rather
                // than as "this is on hold", and the number would be a frozen baseline anyway.
                lines.add(new CardObjective(
                        Component.empty().append(line).append(Component.literal("  ")).append(unavailable.get()),
                        0, objective.required(), lostState(objective, active, i, player), icon)
                        .withSemantic(objective instanceof dev.otectus.mcaquests.quest.objective.ReachLocationObjective r
                                && r.location().residentSite() ? "missing_assignment" : semantic(objective), i));
                continue;
            }
            boolean done = objective.isSatisfied(player, active.progress(i));
            if (!done && objective instanceof dev.otectus.mcaquests.quest.objective.CraftCommissionObjective commission) {
                var reason = commission.inspectFirstMismatch(player);
                if (reason.isPresent()) line = line.copy().append("  ").append(reason.get());
            }
            CardObjective.State state = done ? CardObjective.State.DONE : CardObjective.State.PENDING;
            CardObjective delivery = deliveryLine(player, def, active, objective, i, line, icon,
                    state, villager).orElse(null);
            lines.add((delivery != null ? delivery
                    : new CardObjective(line, objective.current(player, active.progress(i)),
                            objective.required(), state, icon)).withSemantic(semantic(objective), i));
        }
        return lines;
    }

    private static String semantic(QuestObjective objective) {
        if (objective instanceof dev.otectus.mcaquests.quest.objective.EscortEntityObjective escort)
            return escort.lead() ? "lead" : "follow";
        if (objective instanceof dev.otectus.mcaquests.quest.objective.ReachLocationObjective reach
                && reach.location().type() == dev.otectus.mcaquests.quest.target.LocationAnchor.Type.WORKSTATION)
            return "workplace";
        if (objective instanceof dev.otectus.mcaquests.quest.objective.TownsteadStateObjective hold
                && hold.scheduledWork()) return "shift";
        return objective.type().id().getPath();
    }

    /**
     * An item obligation as a delivery row, or empty for every objective that is not one.
     *
     * <p>Three facts, kept apart because conflating the first two is the bug this exists to fix:
     * {@code delivered} comes from the ledger and means goods that have actually changed hands,
     * {@code available} comes from the inventory under the delivery slot policy, and the capability
     * says what the player may do about it here. A row that is finished carries no action at all — its
     * numbers still read 2/2, which is the point — and a row that is blocked carries the sentence
     * explaining it rather than a grey button with nothing to say.
     */
    private static Optional<CardObjective> deliveryLine(ServerPlayer player, QuestDefinition def,
                                                        ActiveQuest active, QuestObjective objective,
                                                        int index, Component line, ItemStack icon,
                                                        CardObjective.State state,
                                                        @Nullable Entity villager) {
        if (!(player.level() instanceof ServerLevel level)) {
            return Optional.empty();
        }
        DeliveryService.Obligation obligation = DeliveryService.Obligation.of(objective, index).orElse(null);
        if (obligation == null) {
            return Optional.empty();
        }
        LivingEntity here = villager instanceof LivingEntity living ? living : null;
        DeliveryView view = DeliveryService.view(player, level, active, def, obligation, here);
        boolean satisfied = view.satisfied();
        state = satisfied ? CardObjective.State.DONE : CardObjective.State.PENDING;
        if (view.inventoryProof()) {
            return Optional.of(new CardObjective(line, Math.min(view.required(), view.available()),
                    view.required(), state, icon));
        }
        if (!satisfied && !view.proofOnly() && view.available() >= view.remaining()) {
            line = line.copy().append("  ").append(Component.translatable("mcaquests.delivery.ready"));
        }
        CardObjective.Delivery capability;
        Component reason = Component.empty();
        if (satisfied) {
            // Paid, and still worth counting: "Delivered: 2 / 2" is the line a player wants after
            // handing two crossbows over one at a time. A proof objective is answered rather than
            // paid, and says so, because abandoning costs nothing that was only ever shown.
            capability = view.proofOnly() ? CardObjective.Delivery.SHOWN : CardObjective.Delivery.SETTLED;
        } else if (view.deliverableHere()) {
            capability = view.proofOnly() ? CardObjective.Delivery.SHOW_HERE
                    : CardObjective.Delivery.DELIVER_HERE;
        } else {
            capability = view.proofOnly() ? CardObjective.Delivery.SHOW_BLOCKED
                    : CardObjective.Delivery.DELIVER_BLOCKED;
            if (here != null) reason = deliveryReason(view);
        }
        return Optional.of(new CardObjective(line, view.delivered(),
                objective.required(), state, icon, view.delivered(), view.available(), capability,
                view.giftCapable() && !satisfied, reason));
    }

    /**
     * Why a delivery cannot be paid here, in words the player can act on.
     *
     * <p>The two recipient answers are rewritten on purpose. "These goods are meant for somebody else"
     * is true but useless on a card that knows exactly who: naming them turns a grey button into
     * directions.
     */
    private static Component deliveryReason(DeliveryView view) {
        DeliveryResult reason = view.reason();
        if (reason == null) {
            return Component.empty();
        }
        if (reason == DeliveryResult.WRONG_RECIPIENT || reason == DeliveryResult.RECIPIENT_UNAVAILABLE) {
            return Component.translatable("mcaquests.delivery.visit_recipient", view.recipientName());
        }
        return reason.message();
    }

    /**
     * Hands goods over from the quest menu, and finishes the quest when the player asked for both.
     *
     * <p>The villager is re-resolved from the player's own world and reach — a client-supplied id is a
     * claim, not a lookup — and everything after that belongs to {@link DeliveryService}, which owns
     * the transaction and the ledger, and to {@link #turnIn}, which owns completion. Nothing here pays
     * a reward or writes progress of its own.
     *
     * <p>The screen is re-sent with the result on it. {@code DeliveryService} deliberately does not
     * re-send it for a request that carries an id, because this is the caller that knows what to say.
     */
    public static void deliver(ServerPlayer player, UUID villagerUuid, DeliveryRequest request,
                               boolean thenComplete) {
        Entity villager = resolve(player, villagerUuid);
        if (villager == null) {
            player.sendSystemMessage(DeliveryResult.RECIPIENT_UNAVAILABLE.message());
            return;
        }
        if (!villagerUuid.equals(request.recipientUuid())) {
            return; // the packet builds both from one field; a mismatch is not a click
        }
        DeliveryService.Outcome outcome = DeliveryService.commit(player, request);
        if (thenComplete && outcome.isSuccess()) {
            // The ordinary validated completion flow, with its own eligibility, rewards and history.
            // A refusal here leaves the committed deposit exactly where it is: the goods are gone, and
            // charging for them twice on the retry is the one thing that must not happen. The copy the
            // request paid is the copy completed (1.8.0), never another copy of the same quest.
            turnIn(player, villager, request.questId(), request.instance());
        }
        // The same refresh every other button on this screen uses, so a commission board stays one: a
        // bare sendMenu drew the villager's ordinary offers once Deliver & complete had finished the
        // last curated quest (1.7.1).
        resendCurrentMenu(player, villager, outcome.message());
        syncLog(player);
    }

    /**
     * Tells "the person this was about is gone" apart from "this cannot be read right now".
     *
     * <p>Both stop an objective advancing, and the old single {@code unavailable} flag conflated them,
     * so a quest whose villager had died looked identical to one waiting on an uninstalled mod. Only
     * a villager-targeted objective can lose a person, and {@code ObjectiveSupport.boundTargetLost} is
     * the one place that decides they have — so asking it again here cannot disagree with the sentence
     * already appended to the line.
     */
    private static CardObjective.State lostState(QuestObjective objective, ActiveQuest active, int index,
                                                 ServerPlayer player) {
        if (!(objective instanceof VillagerTargeted targeted) || !(player.level() instanceof ServerLevel level)) {
            return CardObjective.State.UNAVAILABLE;
        }
        return ObjectiveSupport.boundTargetLost(targeted.targetSelector(), active, active.progress(index), level)
                .isPresent() ? CardObjective.State.LOST : CardObjective.State.UNAVAILABLE;
    }

    /**
     * Preview stacks for a card's rewards, in the order the rewards are declared.
     *
     * <p>Cosmetic only, and deliberately never consulted when granting: a reward type that shows
     * nothing (hearts, reputation, a title) contributes nothing here and the card falls back to its
     * text line, which every reward still has.
     */
    static List<ItemStack> rewardIcons(QuestDefinition def, @Nullable ActiveQuest active) {
        List<ItemStack> icons = new ArrayList<>();
        List<QuestReward> rewards = def.rewards();
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            OptionalInt frozen = active == null ? OptionalInt.empty() : active.frozenReward(i);
            List<ItemStack> preview;
            if (reward instanceof CurrencyReward currency) {
                preview = frozen.isPresent()
                        ? currency.previewIconsFrozen(frozen.getAsInt(), active.frozenRewardItem(i))
                        : inheritDifficulty(currency, def).previewIcons();
            } else if (reward instanceof ItemPoolReward pool && frozen.isPresent()) {
                // An offer shows everything the pool could give; an accepted quest shows only what it will.
                preview = pool.previewIconsFrozen(pool.clamp(frozen.getAsInt()));
            } else {
                preview = reward.previewIcons();
            }
            for (ItemStack stack : preview) {
                if (!stack.isEmpty()) {
                    icons.add(stack);
                }
            }
        }
        return icons;
    }

    /** The declared difficulty band as the client names it, or empty when the quest declares none. */
    private static String difficultyLabel(QuestDefinition def) {
        return def.difficulty()
                .map(band -> band.name().toLowerCase(java.util.Locale.ROOT))
                .orElse("");
    }

    /**
     * Reward summaries for a card. An <em>offer</em> ({@code active == null}) shows a randomized reward's
     * honest range, because no amount has been rolled yet; an <em>accepted</em> quest shows the exact
     * amount and item frozen at accept time, which is also what turn-in will pay. The player therefore never
     * sees a number or currency that differs from what they receive.
     */
    static List<Component> rewardLines(QuestDefinition def, @Nullable ActiveQuest active) {
        List<QuestReward> rewards = def.rewards();
        List<Component> lines = new ArrayList<>(rewards.size());
        for (int i = 0; i < rewards.size(); i++) {
            QuestReward reward = rewards.get(i);
            OptionalInt frozen = active == null ? OptionalInt.empty() : active.frozenReward(i);
            if (reward instanceof CurrencyReward currency) {
                Optional<Component> line = frozen.isPresent()
                        ? currency.describeFrozen(frozen.getAsInt(), active.frozenRewardItem(i))
                        : inheritDifficulty(currency, def).describeOffer();
                line.ifPresent(lines::add);
            } else if (reward instanceof ItemPoolReward pool) {
                lines.add(frozen.isPresent()
                        ? pool.describeFrozen(pool.clamp(frozen.getAsInt()))
                        : pool.describe());
            } else {
                lines.add(reward.describe());
            }
        }
        return lines;
    }


    private static void send(ServerPlayer player, QuestMenuDataS2CPacket packet) {
        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    /** The same send, with the result line attached to whichever screen shape was chosen. */
    private static void send(ServerPlayer player, Component notice, QuestMenuDataS2CPacket packet) {
        send(player, notice.getString().isEmpty() ? packet : packet.withNotice(notice));
    }

    /**
     * Detects quests whose objectives just became complete and notifies the player once (toast +
     * {@link QuestReadyEvent}); resets the flag if a possession objective later drops below target.
     */
    public static void checkReadyTransitions(ServerPlayer player) {
        QuestCapabilities.get(player).ifPresent(data -> {
            for (ActiveQuest active : data.active()) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    boolean complete = isComplete(player, def, active);
                    if (complete && !active.readyNotified()) {
                        active.setReadyNotified(true);
                        MinecraftForge.EVENT_BUS.post(new QuestReadyEvent(player, def));
                        TownsteadLifecycle.dispatch(player, active, resolveGiver(player, active),
                                TownsteadLifecycle.Phase.READY);
                        // Resolve the MCA name only here (rare ready transition), not once per tick per player.
                        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                new QuestReadyToastS2CPacket(def.title(active.textResolver(player))));
                    } else if (!complete && active.readyNotified()) {
                        active.setReadyNotified(false);
                    }
                });
            }
        });
    }

    /**
     * Who to blame when an active quest has no definition, if a compat provider can be blamed.
     *
     * <p>Two ways that happens, and both mean "paused" rather than "gone". The file failed to parse at
     * the last reload because it named content this world does not have, so {@code QuestDataLoader}
     * quarantined it; or its id sits under {@code compat/<provider>/}, the layout the conditional packs
     * use, and that pack is not mounted right now. Either way the quest keeps its progress and its
     * frozen clock, and it comes back on the reload after the content does.
     *
     * <p>Empty for an ordinary missing definition — a pack author who deleted a quest has not created a
     * compatibility problem, and calling it one would be a lie the player could not act on.
     */
    public static Optional<Component> compatSuspensionSubject(ResourceLocation questId) {
        if (QuestRegistry.isSwitchedOff(questId)) {
            // The owner turned the built-in content off (enableDefaultQuestPack). A compat pack's quest would
            // otherwise blame its mod here even with the mod installed (1.8.0).
            return Optional.empty();
        }
        Optional<dev.otectus.mcaquests.data.UnavailableContent.Entry> excluded = unavailableDescriptor(questId);
        if (excluded.isPresent()) {
            return Optional.of(Component.literal(excluded.get().why().integration().displayName()));
        }
        CompatRegistry registry = CompatRegistry.get();
        Optional<CompatProvider> byPath = providerFromQuestPath(registry, questId);
        if (byPath.isPresent()) {
            return byPath.map(CompatProvider::displayName);
        }
        if (!QuestRegistry.isQuarantined(questId)) {
            return Optional.empty();
        }
        String namespace = QuestRegistry.quarantinedNamespace(questId).orElse(questId.getNamespace());
        return Optional.of(registry.forNamespace(namespace)
                .<Component>map(CompatProvider::displayName)
                .orElse(Component.literal(namespace)));
    }

    /**
     * The descriptor the loader kept for a quest — or for the situation whose offer it is — that was
     * left out of the registry because its optional mod is not installed ({@code UnavailableContent}).
     */
    public static Optional<dev.otectus.mcaquests.data.UnavailableContent.Entry> unavailableDescriptor(
            ResourceLocation questId) {
        Optional<dev.otectus.mcaquests.data.UnavailableContent.Entry> quest = dev.otectus.mcaquests.data
                .UnavailableContent.get(dev.otectus.mcaquests.data.UnavailableContent.Kind.QUEST, questId);
        if (quest.isPresent()) {
            return quest;
        }
        return dev.otectus.mcaquests.quest.situation.SituationIds.sourceIdOf(questId).flatMap(source ->
                dev.otectus.mcaquests.data.UnavailableContent.get(
                        dev.otectus.mcaquests.data.UnavailableContent.Kind.SITUATION, source));
    }

    /** The provider owning a {@code compat/<provider>/…} quest path, when one is registered. */
    private static Optional<CompatProvider> providerFromQuestPath(CompatRegistry registry,
                                                                  ResourceLocation questId) {
        if (CapitalsQuestRequirements.isBundled(questId)) {
            return registry.provider("mcacapitals");
        }
        String path = questId.getPath();
        String prefix = "compat/";
        if (!path.startsWith(prefix)) {
            return Optional.empty();
        }
        int end = path.indexOf('/', prefix.length());
        return end < 0 ? Optional.empty() : registry.provider(path.substring(prefix.length(), end));
    }

    /**
     * Pushes the player's active-quest snapshot to the client for the quest log + HUD tracker.
     *
     * <p>Also the one place quest mutations are marked as needing new guidance. Every path that can
     * change where a player is being sent ends here — accept, turn-in, abandon, failure, follow, and
     * {@link #settleProgress} for everything that advances an objective — so marking here covers all of
     * them without six calls that could each be forgotten by the next path added. The recompute itself
     * runs once at end of tick ({@code QuestProgressEvents}), and the once-a-second pass stays as the
     * safety net for objectives nothing can mark on.
     */
    /**
     * This accepted copy's key in the synced log (1.8.2): its instance id when it has minted one, and otherwise
     * quest, giver and acceptance time together. Stable from one sync to the next, different for the same quest
     * from two givers and for a later repeat -- and taken without minting an instance id, so building the log
     * never writes to an untouched save.
     */
    public static String logInstanceKey(ActiveQuest active) {
        return active.instanceIfPresent().map(UUID::toString)
                .orElseGet(() -> active.questId() + "@" + active.villagerUuid() + "#" + active.startGameTime());
    }

    private static final Map<UUID, Long> LAST_LOG_DIGEST = new java.util.concurrent.ConcurrentHashMap<>();

    /** Drops the player's last-synced quest-log digest (logout / dimension / respawn). */
    public static void forgetLogDigest(UUID playerId) {
        LAST_LOG_DIGEST.remove(playerId);
    }

    /**
     * Syncs the player's quest log only when active state, inventory revision, registry generation,
     * or compat state has changed since the last sync (avoiding idle 1 Hz full rebuild/packet churn).
     */
    public static void syncLogIfDirty(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel)) {
            return;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.active().isEmpty()) {
            return;
        }
        long digest = computePlayerLogDigest(player, data);
        Long previous = LAST_LOG_DIGEST.get(player.getUUID());
        if (previous != null && previous == digest) {
            dev.otectus.mcaquests.debug.PerfTelemetry.recordQuestLogSuppressed();
            return;
        }
        syncLog(player);
    }

    private static long computePlayerLogDigest(ServerPlayer player, PlayerQuestData data) {
        long digest = data.computeLogDigest(
                player.getInventory().getTimesChanged(),
                CompatRegistry.get().reprobeCount(),
                QuestRegistry.generation());
        digest = 31L * digest + CurrencyProvider.generation();
        digest = 31L * digest + (player.getServer() != null
                && dev.otectus.mcaquests.compat.CrimeBridge.pausesQuests(player) ? 1L : 0L);
        return digest;
    }

    public static void syncLog(ServerPlayer player) {
        GuidanceService.markDirty(player);
        dev.otectus.mcaquests.narrative.WorldAffairsSync.markDirty(player);
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        long telemetryStart = dev.otectus.mcaquests.debug.PerfTelemetry.startTimer();
        QuestCapabilities.get(player).ifPresent(data -> {
            LAST_LOG_DIGEST.put(player.getUUID(), computePlayerLogDigest(player, data));
            List<QuestLogEntry> entries = new ArrayList<>();
            // Resolve the MCA name once, and only when there is at least one quest to render.
            String mcaName = data.active().isEmpty() ? null : McaCompat.getPlayerName(player);
            for (ActiveQuest active : data.active()) {
                QuestDefinitions.resolve(active.questId()).ifPresentOrElse(base -> {
                    QuestDefinition def = active.resolve(base);
                    java.util.OptionalLong deadline = def.failure()
                            .map(failure -> failure.deadlineGameTime(active.startGameTime(),
                                    active.startDayTime(), level.getGameTime(), level.getDayTime()))
                            .orElse(java.util.OptionalLong.empty());
                    if (deadline.isPresent()) {
                        deadline = java.util.OptionalLong.of(deadline.getAsLong() + active.suspendedTicks());
                    }
                    PlaceholderResolver resolver = active.textResolver(mcaName);
                    Optional<Component> paused = suspensionReason(player, def, active);
                    entries.add(new QuestLogEntry(active.questId(), active.villagerUuid(), def.title(resolver),
                            active.villagerName(), chainLabel(def, resolver), objectiveLines(player, def, active),
                            isComplete(player, def, active), paused.isPresent(),
                            data.isTracked(active), deadline,
                            TownsteadContextLines.forQuest(player, def, active),
                            ruleNotes(player, def, active), areaObjective(player, def, active).isPresent(),
                            logInstanceKey(active),
                            def.dialogueOr(QuestDefinition.OFFER, Component.empty(), resolver),
                            rewardLines(def, active), paused));
                }, () -> {
                    // The definition disappeared on a datapack reload (spec section 36). Still list it, under
                    // its raw id — otherwise the quest is invisible in the log yet keeps occupying an active
                    // slot, leaving the player no way to abandon it.
                    //
                    // When we know *why* it disappeared — the file is quarantined because it names content
                    // from a mod that is not installed, or it belongs to a compat pack that is not mounted —
                    // say so and mark the quest suspended rather than unknown. Suspended is the truth: the
                    // quest keeps its progress, its clock is frozen, and installing the mod brings it back.
                    Optional<Component> compat = compatSuspensionSubject(active.questId());
                    // Turned off by the owner (enableDefaultQuestPack) is its own reason, and a paused one: the
                    // outage ledger stops the quest's clock while its definition is gone (1.8.0).
                    boolean switchedOff = QuestRegistry.isSwitchedOff(active.questId());
                    List<CardObjective> lines = switchedOff
                            ? List.of(new CardObjective(Component.translatable("mcaquests.quest.suspended.builtin_off"),
                                    0, 0, CardObjective.State.UNAVAILABLE, ItemStack.EMPTY))
                            : compat.map(subject -> List.of(new CardObjective(
                                    Component.translatable("mcaquests.quest.suspended.compat", subject),
                                    0, 0, CardObjective.State.UNAVAILABLE, ItemStack.EMPTY)))
                            .orElse(List.of());
                    // A descriptor still knows the quest's own title, so a paused quest keeps its name.
                    Component title = unavailableDescriptor(active.questId())
                            .map(dev.otectus.mcaquests.data.UnavailableContent.Entry::title)
                            .orElseGet(() -> Component.translatable("mcaquests.status.unknown_quest",
                                    active.questId().toString()));
                    Optional<Component> pausedLine = !lines.isEmpty()
                            ? Optional.of(lines.get(0).text())
                            : Optional.of(Component.translatable(RecoveryReasons.PAUSED_CONTENT)
                                    .append(Component.literal(" (" + active.questId() + ")")));
                    entries.add(new QuestLogEntry(active.questId(), active.villagerUuid(), title,
                            active.villagerName(), Component.empty(), lines, false, true,
                            data.isTracked(active), java.util.OptionalLong.empty(),
                            List.of(), List.of(), false, logInstanceKey(active), Component.empty(), List.of(),
                            pausedLine));
                });
            }
            dev.otectus.mcaquests.debug.PerfTelemetry.recordQuestLogBuild(telemetryStart);
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new QuestLogSyncS2CPacket(entries));
        });
    }

    /**
     * The rules the server applies to this quest's unfinished work, as the quest log states them (1.8.1):
     * where an area objective's work counts and how it is measured, and which slots a possession or a
     * hand-in reads, so goods in a backpack are explained rather than silently not counted. Bounded by
     * {@link QuestLogEntry#MAX_NOTES}.
     */
    static List<Component> ruleNotes(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        List<Component> notes = new ArrayList<>();
        boolean possession = false;
        boolean handIn = false;
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size() && notes.size() < QuestLogEntry.MAX_NOTES; i++) {
            QuestObjective objective = objectives.get(i);
            if (objective.isSatisfied(player, active.progress(i))) {
                continue;
            }
            if (objective instanceof dev.otectus.mcaquests.quest.objective.AreaObjective area) {
                for (Component line : area.rules(player, active)) {
                    if (notes.size() < QuestLogEntry.MAX_NOTES) {
                        notes.add(line);
                    }
                }
            } else if (objective instanceof dev.otectus.mcaquests.quest.objective.ObtainItemObjective) {
                possession = true;
            } else if (objective instanceof ItemDeliveryObjective
                    || objective instanceof dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective) {
                handIn = true;
            }
        }
        if (possession && notes.size() < QuestLogEntry.MAX_NOTES) {
            notes.add(Component.translatable("mcaquests.rule.possession"));
        }
        if (handIn && notes.size() < QuestLogEntry.MAX_NOTES) {
            notes.add(Component.translatable("mcaquests.rule.hand_in"));
        }
        return notes;
    }

    /** The first unfinished area objective of this quest whose area is bound, with its index (1.8.1). */
    static Optional<Map.Entry<Integer, dev.otectus.mcaquests.quest.objective.AreaObjective>> areaObjective(
            ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            if (objectives.get(i) instanceof dev.otectus.mcaquests.quest.objective.AreaObjective area
                    && !objectives.get(i).isSatisfied(player, active.progress(i))
                    && area.location().binding(player, active).isBound()
                    && dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.effectiveReveal(def.guidanceMeta(), i)
                    == dev.otectus.mcaquests.quest.guidance.GuidanceMeta.Reveal.STANDARD) {
                return Optional.of(Map.entry(i, area));
            }
        }
        return Optional.empty();
    }

    /**
     * Answers "show me where this quest's work counts" (1.8.1) with the same outline and HUD line a
     * project's build area uses: the bound area's exact geometry, the rule lines, and the material
     * variants that count. Only the player's own quest is ever described, so the request cannot be used
     * to learn about anybody else's.
     */
    public static void sendQuestArea(ServerPlayer player, UUID villagerUuid, ResourceLocation questId) {
        QuestCapabilities.get(player).ifPresent(data -> {
            for (ActiveQuest active : data.active()) {
                if (!active.questId().equals(questId) || !active.villagerUuid().equals(villagerUuid)) {
                    continue;
                }
                QuestDefinitions.resolve(questId).map(active::resolve).ifPresent(def ->
                        areaObjective(player, def, active).ifPresent(found -> {
                            dev.otectus.mcaquests.quest.objective.AreaObjective area = found.getValue();
                            area.area(player, active).ifPresent(geometry -> {
                                List<Component> rules = area.rules(player, active);
                                MutableComponent summary = Component.empty();
                                for (int i = 0; i < rules.size(); i++) {
                                    if (i > 0) {
                                        summary.append(Component.literal(" "));
                                    }
                                    summary.append(rules.get(i));
                                }
                                QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                                        new dev.otectus.mcaquests.network.ProjectScopeS2CPacket(
                                                def.title(active.textResolver(player)), summary,
                                                outline(geometry), acceptedVariants(found.getValue())));
                            });
                        }));
                return;
            }
        });
    }

    /**
     * The outline the client draws for an area, on the same convention the server credits by. Exact
     * either way: the circle drawn is the circle credited. An approximate village centre is said in
     * words, not by dashing a boundary that is not in doubt.
     */
    static dev.otectus.mcaquests.project.scope.ScopeGeometry outline(dev.otectus.mcaquests.quest.target.ObjectiveArea area) {
        return area.metric() == dev.otectus.mcaquests.quest.target.ObjectiveArea.Metric.HORIZONTAL
                ? dev.otectus.mcaquests.project.scope.ScopeGeometry.horizontalRadius(area.dimension(), area.center(), area.radius())
                : dev.otectus.mcaquests.project.scope.ScopeGeometry.anchorRadius(area.dimension(), area.center(), area.radius());
    }

    /** What counts, by name: the block, or each member of its tag (at most eight), or the foe. */
    static List<Component> acceptedVariants(dev.otectus.mcaquests.quest.objective.AreaObjective area) {
        List<Component> out = new ArrayList<>();
        if (area instanceof dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective build) {
            if (build.block().tag().isPresent()) {
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getTag(build.block().tag().get())
                        .ifPresent(members -> members.stream().limit(8).forEach(holder ->
                                out.add(Component.translatable("mcaquests.project.buildarea.place",
                                        holder.value().getName()))));
            } else {
                out.add(Component.translatable("mcaquests.project.buildarea.place", build.block().describe()));
            }
        } else if (area instanceof dev.otectus.mcaquests.quest.objective.DefendLocationObjective defend) {
            out.add(Component.translatable("mcaquests.project.buildarea.kill", defend.threat().describe()));
        }
        return out;
    }

    // ---------------------------------------------------------------- diagnostics (/mcaquests debug)

    /**
     * Human-readable explanation of why {@code questId} is or is not offered by {@code villager} right now:
     * the per-quest gate checklist, per-villager chain progress, history counts, weight/priority, and a final
     * status. Drives {@code /mcaquests debug quest}. Read-only.
     */
    public static List<Component> explainOffer(ServerPlayer player, Entity villager, ResourceLocation questId) {
        List<Component> out = new ArrayList<>();
        QuestDefinition def = QuestDefinitions.resolve(questId).orElse(null);
        if (def == null) {
            out.add(Component.literal("Unknown quest '" + questId + "'."));
            return out;
        }
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isEmpty() || !(player.level() instanceof ServerLevel level)) {
            out.add(Component.literal("No quest data, or not on a server level."));
            return out;
        }
        PlayerQuestData data = dataOpt.get();
        UUID villagerUuid = villager.getUUID();
        long now = level.getGameTime();

        out.add(Component.literal("Quest " + questId + def.chain()
                .map(c -> " [chain '" + c.chain() + "' stage " + c.stage() + "]").orElse(" [standalone]")));

        ResourceLocation profession = McaCompat.getProfessionId(villager).orElse(null);
        out.add(line("enabled", def.enabled()));
        out.add(line("profession match", def.giver().isGeneric()
                || ProfessionMatcher.matchesAny(def.giver().professions(), profession, profMode())));
        out.add(line("adult ok", !def.giver().adultOnly() || McaCompat.isAdult(villager)));
        int hearts = McaCompat.getHearts(player, villager);
        out.add(line("hearts in range (" + hearts + ")", def.giver().acceptsHearts(hearts)));
        out.add(line(def.chain().isEmpty() ? "not already active with any villager" : "not already active here",
                !OfferFilters.alreadyActive(data, def, villagerUuid)));
        out.add(line("off cooldown", !data.history().onCooldown(questId, villagerUuid, now)));
        out.add(line("not a finished once-quest", def.repeat().type() != RepeatRule.RepeatType.ONCE
                || onceCompletionCount(data, def, villagerUuid) == 0));
        McaVillagerSnapshot snapshot = new McaVillagerSnapshot(player, villager);
        out.add(line("conditions + prerequisites", def.effectiveConditions()
                .map(c -> c.test(new QuestContext(player, villager, data, questId, snapshot))).orElse(true)));

        def.chain().ifPresent(c -> c.prerequisites().forEach(pre -> out.add(Component.literal(
                "    prereq " + pre + ": " + (data.history().completionCountByGiver(pre, villagerUuid) > 0
                        ? "completed with this villager" : "NOT completed with this villager")))));
        out.add(Component.literal("    history: completed " + data.history().completionCount(questId)
                + " (with this villager " + data.history().completionCountByGiver(questId, villagerUuid) + ")"
                + ", failed " + data.history().outcomeCount(questId, QuestHistory.Outcome.FAILED)
                + ", abandoned " + data.history().outcomeCount(questId, QuestHistory.Outcome.ABANDONED)));
        out.add(Component.literal("    priority " + effectivePriority(def) + ", effective weight "
                + def.effectiveWeight(new QuestContext(player, villager, data, questId, snapshot))
                + " (base " + def.weight() + ")"));

        List<QuestDefinition> eligible = eligibleOffers(player, villager, data);
        List<QuestDefinition> chosen = offeredNow(player, villager, data);
        out.add(status(offerStatus(player, villager, data, def, eligible, chosen)));
        return out;
    }

    /**
     * What this villager is offering the player right now, as definitions.
     *
     * <p>Reads the remembered offer set rather than re-running the draw. The debug command must answer
     * about the menu the player can actually see; re-drawing would produce a different, hypothetical
     * answer and quietly disagree with the game.
     */
    private static List<QuestDefinition> offeredNow(ServerPlayer player, Entity villager, PlayerQuestData data) {
        return OfferSessionService.currentOffers(player, villager, data).stream()
                .map(OfferSessionService.Offer::definition)
                .toList();
    }

    /**
     * One status line per relationship-chain stage this {@code villager} could give (by profession), grouped
     * by chain and ordered by stage. Drives the chain section of {@code /mcaquests debug villager}. Read-only.
     */
    public static List<Component> explainChainAvailability(ServerPlayer player, Entity villager) {
        List<Component> out = new ArrayList<>();
        Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
        if (dataOpt.isEmpty()) {
            out.add(Component.literal("No quest data for this player."));
            return out;
        }
        PlayerQuestData data = dataOpt.get();
        ResourceLocation profession = McaCompat.getProfessionId(villager).orElse(null);
        List<QuestDefinition> chainQuests = QuestRegistry.all().stream()
                .filter(def -> def.chain().isPresent())
                .filter(def -> def.giver().isGeneric()
                        || ProfessionMatcher.matchesAny(def.giver().professions(), profession, profMode()))
                .sorted(Comparator.<QuestDefinition, String>comparing(def -> def.chain().get().chain())
                        .thenComparingInt(def -> def.chain().get().stage())
                        .thenComparing(def -> def.id().toString()))
                .toList();
        if (chainQuests.isEmpty()) {
            out.add(Component.literal("chains: (none for this villager's profession)"));
            return out;
        }
        List<QuestDefinition> eligible = eligibleOffers(player, villager, data);
        List<QuestDefinition> chosen = offeredNow(player, villager, data);
        out.add(Component.literal("chains:"));
        String current = null;
        for (QuestDefinition def : chainQuests) {
            String chain = def.chain().get().chain();
            if (!chain.equals(current)) {
                current = chain;
                out.add(Component.literal("  " + chain + ":"));
            }
            out.add(Component.literal("    stage " + def.chain().get().stage() + " " + def.id().getPath()
                    + " — " + offerStatus(player, villager, data, def, eligible, chosen)));
        }
        return out;
    }

    /** Compact offer status for one quest at one villager (shared by both debug commands). */
    /**
     * Why a quest is or is not on this villager's menu, for {@code /mcaquests debug quest}.
     *
     * <p>Everything past the pool membership checks is answered by {@link OfferFilters#explain}, the same
     * chain the menu itself runs. It used to be answered by a private copy of that chain, which is exactly
     * the kind of duplication that drifts: the copy never learned about the trivially-satisfied check, so
     * the debug command would report a quest as eligible that the menu was quietly withholding.
     */
    private static String offerStatus(ServerPlayer player, Entity villager, PlayerQuestData data, QuestDefinition def,
                                      List<QuestDefinition> eligible, List<QuestDefinition> chosen) {
        if (data.hasActive(def.id(), villager.getUUID())) {
            return "ACTIVE (accepted from this villager)";
        }
        if (OfferFilters.alreadyActive(data, def, villager.getUUID())) {
            return "ACTIVE (accepted from another villager)";
        }
        if (chosen.contains(def)) {
            return "OFFERED";
        }
        if (eligible.contains(def)) {
            return "ELIGIBLE (in the pool, not drawn this slot/day)";
        }
        OfferFilters.Result result = OfferFilters.explain(OfferFilters.Pass.of(player, villager, data), def);
        if (result.passes()) {
            // It passed every per-quest filter yet is not in the pool, so the chain collapse dropped it.
            String by = def.chain().flatMap(c -> eligible.stream()
                    .filter(e -> e.chain()
                            .map(ec -> ec.chain().equals(c.chain()) && ec.stage() > c.stage()).orElse(false))
                    .map(e -> e.id().getPath()).findFirst()).orElse("a later stage");
            return "HIDDEN/SUPERSEDED (by " + by + ")";
        }
        return result.reason();
    }

    private static Component line(String label, boolean ok) {
        return Component.literal("  " + (ok ? "[ok] " : "[no] ") + label);
    }

    private static Component status(String text) {
        return Component.literal("=> " + text);
    }
}
