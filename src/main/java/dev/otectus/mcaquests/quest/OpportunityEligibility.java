package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadContentGate;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.quest.condition.HistoryScope;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.AnyOfCondition;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import dev.otectus.mcaquests.quest.condition.leaf.AdvancementCondition;
import dev.otectus.mcaquests.quest.condition.leaf.ApprenticeshipCondition;
import dev.otectus.mcaquests.quest.condition.leaf.AudienceStandingCondition;
import dev.otectus.mcaquests.quest.condition.leaf.BiomeCondition;
import dev.otectus.mcaquests.quest.condition.leaf.CircumstanceActiveCondition;
import dev.otectus.mcaquests.quest.condition.leaf.CompatCapabilityCondition;
import dev.otectus.mcaquests.quest.condition.leaf.DimensionCondition;
import dev.otectus.mcaquests.quest.condition.leaf.FtbqChapterCompletedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.FtbqQuestCompletedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.FtbqTaskCompletedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.ItemHeldCondition;
import dev.otectus.mcaquests.quest.condition.leaf.KnowledgeFlagCondition;
import dev.otectus.mcaquests.quest.condition.leaf.PlayerLevelCondition;
import dev.otectus.mcaquests.quest.condition.leaf.ProfessionRecognitionCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestAbandonedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestCompletedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestDeclinedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestFailedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.QuestNotCompletedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.RandomChanceCondition;
import dev.otectus.mcaquests.quest.condition.leaf.TimeCondition;
import dev.otectus.mcaquests.quest.condition.leaf.TownsteadAvailableCondition;
import dev.otectus.mcaquests.quest.condition.leaf.VerbUnlockedCondition;
import dev.otectus.mcaquests.quest.condition.leaf.WeatherCondition;
import dev.otectus.mcaquests.quest.condition.leaf.WorldHistoryCondition;
import dev.otectus.mcaquests.quest.external.ExternalContracts;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.BreedAnimalsObjective;
import dev.otectus.mcaquests.quest.objective.CraftCommissionObjective;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.EnterStructureObjective;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.FtbqCompleteQuestObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObtainItemObjective;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.ProfessionCommissionObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.ReachLocationObjective;
import dev.otectus.mcaquests.quest.objective.SleepOrRestObjective;
import dev.otectus.mcaquests.quest.objective.TameAnimalObjective;
import dev.otectus.mcaquests.quest.objective.UseItemObjective;
import dev.otectus.mcaquests.quest.objective.VisitBiomeObjective;
import dev.otectus.mcaquests.quest.objective.VisitDimensionObjective;
import dev.otectus.mcaquests.quest.objective.WorkstationCraftObjective;
import dev.otectus.mcaquests.quest.reward.FactionStandingReward;
import dev.otectus.mcaquests.quest.reward.HeartsReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.SocialInvitationReward;
import dev.otectus.mcaquests.quest.reward.TownsteadReward;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Single authoritative server policy for opportunity discovery, board preview, issuer resolution,
 * and acceptance validation (HIGH-03, HIGH-04, HIGH-05, MED-04 / T2.1).
 *
 * <p>Both {@code WorldAffairsSync.buildSnapshot} (preview) and {@code QuestManager.acceptOpportunity}
 * (commit) evaluate through this class so displayed Join/Accept eligibility always matches what the
 * server will actually admit, and no player UUID is ever substituted as an MCA villager issuer.
 */
public final class OpportunityEligibility {

    public enum Source {
        BOARD,
        VILLAGER_OFFER,
        ORDINARY_OFFER
    }

    /**
     * Structured outcome describing whether an opportunity can be accepted now, its authoritative
     * recovery/denial reason key, observed revision, and resolved issuer entity (when actor-bound).
     */
    public record Evaluation(
            boolean eligible,
            String reasonKey,
            String detail,
            Source source,
            @Nullable UUID opportunityId,
            int observedRevision,
            @Nullable Entity resolvedIssuer,
            @Nullable UUID issuerUuid,
            @Nullable ResourceLocation dimension,
            OptionalInt settlementId,
            boolean retryable) {

        public static Evaluation allow(Source source, QuestOpportunity opp,
                                       @Nullable Entity issuer, UUID issuerUuid) {
            return new Evaluation(true, "", "", source, opp.opportunityId(), opp.revision(),
                    issuer, issuerUuid, opp.dimension(), opp.settlementId(), false);
        }

        public static Evaluation deny(Source source, @Nullable QuestOpportunity opp,
                                      String reasonKey, String detail, boolean retryable) {
            return new Evaluation(false, reasonKey, detail, source,
                    opp == null ? null : opp.opportunityId(),
                    opp == null ? 0 : opp.revision(),
                    null, null,
                    opp == null ? null : opp.dimension(),
                    opp == null ? OptionalInt.empty() : opp.settlementId(),
                    retryable);
        }
    }

    private OpportunityEligibility() {
    }

    /**
     * Deterministic tie-breaking comparator for local villager opportunity offers:
     * assigned to this exact villager first, then higher priority, oldest creation tick, then UUID.
     */
    public static Comparator<QuestOpportunity> villagerOfferComparator(UUID villagerUuid) {
        return Comparator
                .comparing((QuestOpportunity o) -> !villagerUuid.equals(o.giverNpcUuid()))
                .thenComparing(Comparator.comparingInt(QuestOpportunity::priority).reversed())
                .thenComparingLong(QuestOpportunity::createdTick)
                .thenComparing(QuestOpportunity::opportunityId);
    }

    /**
     * Returns true when {@code def} depends on a real MCA villager issuer for giver constraints,
     * turn-in routing, templates, objectives, rewards, or actor-dependent conditions.
     *
     * <p>Conservative allowlist: only demonstrably self-contained giverless quests return {@code false}.
     * Any quest returning {@code true} MUST bind an actual loaded eligible MCA villager or be denied
     * with {@code issuer_unavailable} — never substituting the player's own UUID.
     */
    public static boolean requiresIssuer(QuestDefinition def) {
        if (def == null) {
            return true;
        }
        TurnInMode turnIn = def.turnIn().mode();
        if (turnIn != TurnInMode.SELF_COMPLETE
                && turnIn != TurnInMode.ANY_VILLAGER
                && turnIn != TurnInMode.SPECIFIED_PROFESSION) {
            return true; // ORIGINAL_GIVER and SAME_PROFESSION strictly require a real giver
        }
        if (!def.giver().professions().isEmpty()
                || def.giver().minHearts() > Integer.MIN_VALUE
                || def.giver().maxHearts() < Integer.MAX_VALUE) {
            return true;
        }
        if (def.isTemplate() || def.chain().isPresent() || def.institutionalCommission()) {
            return true;
        }
        if (def.effectiveConditions().isPresent() && requiresActorCondition(def.effectiveConditions().get())) {
            return true;
        }
        for (QuestObjective obj : def.objectives()) {
            if (!isGiverlessObjective(obj)) {
                return true;
            }
        }
        for (QuestReward reward : def.rewards()) {
            if (reward instanceof HeartsReward
                    || reward instanceof TownsteadReward
                    || reward instanceof FactionStandingReward
                    || reward instanceof SocialInvitationReward) {
                return true;
            }
        }
        return false;
    }

    /** Returns true when {@code condition} (or any nested child) requires a real villager actor. */
    public static boolean requiresActorCondition(QuestCondition condition) {
        if (condition instanceof AllOfCondition all) {
            for (QuestCondition child : all.conditions()) {
                if (requiresActorCondition(child)) return true;
            }
            return false;
        }
        if (condition instanceof AnyOfCondition any) {
            for (QuestCondition child : any.conditions()) {
                if (requiresActorCondition(child)) return true;
            }
            return false;
        }
        if (condition instanceof NotCondition not) {
            return requiresActorCondition(not.condition());
        }
        if (condition instanceof QuestCompletedCondition q) {
            return q.scope() != HistoryScope.GLOBAL;
        }
        if (condition instanceof QuestNotCompletedCondition q) {
            return q.scope() != HistoryScope.GLOBAL;
        }
        if (condition instanceof QuestFailedCondition q) {
            return q.scope() != HistoryScope.GLOBAL;
        }
        if (condition instanceof QuestAbandonedCondition q) {
            return q.scope() != HistoryScope.GLOBAL;
        }
        if (condition instanceof QuestDeclinedCondition q) {
            return q.scope() != HistoryScope.GLOBAL;
        }
        return !(condition instanceof AdvancementCondition
                || condition instanceof ApprenticeshipCondition
                || condition instanceof AudienceStandingCondition
                || condition instanceof BiomeCondition
                || condition instanceof CircumstanceActiveCondition
                || condition instanceof CompatCapabilityCondition
                || condition instanceof DimensionCondition
                || condition instanceof FtbqChapterCompletedCondition
                || condition instanceof FtbqQuestCompletedCondition
                || condition instanceof FtbqTaskCompletedCondition
                || condition instanceof ItemHeldCondition
                || condition instanceof KnowledgeFlagCondition
                || condition instanceof PlayerLevelCondition
                || condition instanceof ProfessionRecognitionCondition
                || condition instanceof RandomChanceCondition
                || condition instanceof TimeCondition
                || condition instanceof TownsteadAvailableCondition
                || condition instanceof VerbUnlockedCondition
                || condition instanceof WeatherCondition
                || condition instanceof WorldHistoryCondition);
    }

    private static boolean isGiverlessObjective(QuestObjective obj) {
        if (obj instanceof ItemDeliveryObjective delivery) {
            return !delivery.destination().isTransfer();
        }
        if (obj instanceof ReachLocationObjective reach) {
            return reach.location().type() == LocationAnchor.Type.COORDS;
        }
        return obj instanceof KillEntityObjective
                || obj instanceof BreakBlockObjective
                || obj instanceof PlaceBlockObjective
                || obj instanceof CraftItemObjective
                || obj instanceof FishItemObjective
                || obj instanceof ObtainItemObjective
                || obj instanceof BreedAnimalsObjective
                || obj instanceof TameAnimalObjective
                || obj instanceof CraftCommissionObjective
                || obj instanceof ProfessionCommissionObjective
                || obj instanceof FtbqCompleteQuestObjective
                || obj instanceof VisitBiomeObjective
                || obj instanceof VisitDimensionObjective
                || obj instanceof EnterStructureObjective
                || obj instanceof UseItemObjective
                || obj instanceof InteractBlockObjective
                || obj instanceof WorkstationCraftObjective
                || obj instanceof SleepOrRestObjective;
    }

    /**
     * Authoritative board evaluation shared by {@code WorldAffairsSync} and {@code QuestManager.acceptOpportunity}.
     */
    public static Evaluation evaluateBoard(MinecraftServer server,
                                           ServerPlayer player,
                                           PlayerQuestData data,
                                           QuestOpportunity opp,
                                           @Nullable Integer expectedRevision) {
        if (server == null || player == null || data == null || opp == null) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.unknown", "missing_context", false);
        }
        if (data.isReadOnlyPreserved()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content", "read_only_save", false);
        }
        if (!McaQuestsConfig.COMMON.enableEmergentNarrative.get()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content", "narrative_disabled", false);
        }
        if (expectedRevision != null && opp.revision() != expectedRevision) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.changed", "revision_conflict", true);
        }
        if (!opp.discoveryChannel().surfacesInOpportunitiesBoard()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "channel_not_board:" + opp.discoveryChannel().serializedName(), false);
        }
        long now = server.overworld().getGameTime();
        if (!opp.status().isLive()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "not_live:" + opp.status().serializedName(), false);
        }
        Optional<Circumstance> parent = CircumstanceSavedData.get(server).get(opp.circumstanceId());
        if (parent.isEmpty() || !parent.get().status().isLive()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "circumstance_closed", false);
        }
        if (opp.isExpired(now)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "opportunity_expired", false);
        }
        if (!opp.canAcceptMoreClaimants(player.getUUID(), now)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    opp.claimedByPlayers().contains(player.getUUID()) ? "already_claimed" : "claim_capacity_full", false);
        }

        Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(opp.questDefinitionId());
        if (defOpt.isEmpty()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content", "missing_definition", false);
        }
        QuestDefinition def = defOpt.get();
        if (!def.enabled() || ExternalContracts.isExternalDefinition(def.id()) || def.institutionalCommission()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content", "definition_not_offerable", false);
        }
        if (data.activeCount() >= McaQuestsConfig.COMMON.maxActiveQuestsPerPlayer.get()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "player_cap_reached", true);
        }

        ServerLevel oppLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, opp.dimension()));
        boolean needsIssuer = requiresIssuer(def);
        int maxPerVillager = McaQuestsConfig.COMMON.maxActiveQuestsPerVillager.get();

        // Case 1: Opportunity has an explicitly assigned issuer UUID — resolve ONLY that exact UUID in oppLevel.
        if (opp.giverNpcUuid() != null) {
            Entity assigned = oppLevel == null ? null : oppLevel.getEntity(opp.giverNpcUuid());
            if (assigned == null || !assigned.isAlive() || assigned.isRemoved()
                    || !McaCompat.isMcaVillager(assigned)) {
                if (needsIssuer) {
                    return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.issuer_unavailable",
                            "assigned_issuer_unavailable", true);
                }
                // Self-contained work whose optional named issuer isn't loaded may still run giverless.
                return evaluateGiverless(player, data, opp, oppLevel, def, now);
            }
            return evaluateWithResolvedIssuer(player, data, opp, oppLevel, def, assigned, maxPerVillager);
        }

        // Case 2: Unassigned opportunity.
        if (!needsIssuer) {
            return evaluateGiverless(player, data, opp, oppLevel, def, now);
        }

        // Actor-bound unassigned opportunity: pick deterministic loaded eligible local resident by UUID.
        if (oppLevel == null) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.issuer_unavailable",
                    "opportunity_level_unavailable", true);
        }
        List<Entity> residents = loadedSettlementResidents(oppLevel, opp);
        residents.sort(Comparator.comparing(Entity::getUUID));
        Evaluation lastActorDenial = null;
        for (Entity candidate : residents) {
            Evaluation candidateEval = evaluateWithResolvedIssuer(
                    player, data, opp, oppLevel, def, candidate, maxPerVillager);
            if (candidateEval.eligible()) {
                return candidateEval;
            }
            if (lastActorDenial == null) {
                lastActorDenial = candidateEval;
            }
        }
        if (residents.isEmpty()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.issuer_unavailable",
                    "no_loaded_local_issuer", true);
        }
        return lastActorDenial != null
                ? lastActorDenial
                : Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.issuer_unavailable",
                        "no_eligible_local_issuer", true);
    }

    private static Evaluation evaluateWithResolvedIssuer(ServerPlayer player,
                                                         PlayerQuestData data,
                                                         QuestOpportunity opp,
                                                         ServerLevel oppLevel,
                                                         QuestDefinition def,
                                                         Entity issuer,
                                                         int maxPerVillager) {
        if (CrimeBridge.refusesService(player, issuer)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "crime_refused", false);
        }
        if (data.byVillager(issuer.getUUID()).size() >= maxPerVillager) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "giver_cap_reached", true);
        }
        OfferFilters.Pass pass = OfferFilters.Pass.of(player, issuer, data);
        OfferFilters.Result filterResult = OfferFilters.explain(pass, def);
        if (!filterResult.passes()) {
            String reason = filterResult.reason() == null ? "ineligible" : filterResult.reason();
            boolean retryable = reason.startsWith("UNRESOLVABLE_TARGET")
                    || reason.startsWith("VILLAGE_CHECK_PENDING");
            String key = reason.startsWith("CONTENT_DISABLED")
                    || reason.startsWith("TOWNSTEAD_SYSTEM_OFF")
                    || reason.startsWith("INTEGRATION_UNAVAILABLE")
                    || reason.startsWith("CAPITALS_UNAVAILABLE")
                    ? "mcaquests.ui.recovery.paused_content"
                    : "mcaquests.ui.recovery.intake_closed";
            return Evaluation.deny(Source.BOARD, opp, key, reason, retryable);
        }
        Optional<Component> preAcceptBlock = QuestManager.preAcceptFailure(
                player, issuer, oppLevel, opp.settlementId(), def);
        if (preAcceptBlock.isPresent()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "pre_accept:" + preAcceptBlock.get().getString(), true);
        }
        return Evaluation.allow(Source.BOARD, opp, issuer, issuer.getUUID());
    }

    private static Evaluation evaluateGiverless(ServerPlayer player,
                                                PlayerQuestData data,
                                                QuestOpportunity opp,
                                                @Nullable ServerLevel oppLevel,
                                                QuestDefinition def,
                                                long now) {
        UUID scopeUuid = ActiveQuest.BOARD_ISSUER_UUID;
        if (OfferFilters.alreadyActive(data, def, scopeUuid)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "ALREADY_ACTIVE", false);
        }
        if (data.history().onCooldown(def.id(), scopeUuid, now)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "ON_COOLDOWN", false);
        }
        if (def.repeat().type() == RepeatRule.RepeatType.ONCE
                && QuestManager.onceCompletionCount(data, def, scopeUuid) != 0) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "COMPLETED_ONCE", false);
        }
        if (QuestManager.completedThisPeriod(player, data, def, scopeUuid)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "COMPLETED_PERIOD", false);
        }
        if (!TownsteadContentGate.allowsQuest(def.id(), def.category(), def.offerGroup())) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content", "CONTENT_DISABLED", false);
        }
        Optional<TownsteadFeatureAvailability.Blocker> switchedOff = TownsteadFeatureGates.forQuest(def);
        if (switchedOff.isPresent()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content",
                    "TOWNSTEAD_SYSTEM_OFF", false);
        }
        Optional<IntegrationRequirements.Unavailable> unbound = IntegrationRequirements.unavailable(def);
        if (unbound.isPresent()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content",
                    "INTEGRATION_UNAVAILABLE", false);
        }
        if (!CapitalsQuestRequirements.allowsOffer(def)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.paused_content",
                    "CAPITALS_UNAVAILABLE", false);
        }
        QuestContext context = new QuestContext(player, player, data, def.id());
        if (!def.effectiveConditions().map(c -> c.test(context)).orElse(true)) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed", "LOCKED", false);
        }
        for (int index : QuestGraphEngine.initialObjectiveIndices(def)) {
            if (JourneyActivation.waiting(def, null, index)) continue;
            QuestObjective objective = def.objectives().get(index);
            if (objective.isTriviallySatisfied(context)) {
                return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                        "ALREADY_SATISFIED", false);
            }
        }
        Optional<String> unofferable = OfferFilters.unofferableReason(context, def);
        if (unofferable.isPresent()) {
            return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                    "UNRESOLVABLE_TARGET:" + unofferable.get(), true);
        }
        if (oppLevel != null) {
            Optional<Component> preAcceptBlock = QuestManager.preAcceptFailure(
                    player, null, oppLevel, opp.settlementId(), def);
            if (preAcceptBlock.isPresent()) {
                return Evaluation.deny(Source.BOARD, opp, "mcaquests.ui.recovery.intake_closed",
                        "pre_accept:" + preAcceptBlock.get().getString(), true);
            }
        }
        return Evaluation.allow(Source.BOARD, opp, null, ActiveQuest.BOARD_ISSUER_UUID);
    }

    /**
     * Collects already-loaded adult MCA villagers residing in the opportunity's settlement without
     * ever force-loading chunks.
     */
    private static List<Entity> loadedSettlementResidents(ServerLevel level, QuestOpportunity opp) {
        List<Entity> out = new ArrayList<>();
        OptionalInt targetSettlement = opp.settlementId();
        if (opp.anchorPos() != null && level.isLoaded(opp.anchorPos())) {
            AABB box = new AABB(opp.anchorPos()).inflate(64.0);
            for (Entity entity : level.getEntities((Entity) null, box, McaCompat::isMcaVillager)) {
                if (!entity.isAlive() || entity.isRemoved()) continue;
                if (targetSettlement.isPresent()) {
                    OptionalInt home = McaCompat.getHomeVillageId(entity);
                    if (home.isEmpty() || home.getAsInt() != targetSettlement.getAsInt()) {
                        continue;
                    }
                }
                out.add(entity);
            }
            return out;
        }
        if (targetSettlement.isPresent()) {
            int wantId = targetSettlement.getAsInt();
            for (Entity entity : level.getAllEntities()) {
                if (!entity.isAlive() || entity.isRemoved() || !McaCompat.isMcaVillager(entity)) continue;
                OptionalInt home = McaCompat.getHomeVillageId(entity);
                if (home.isPresent() && home.getAsInt() == wantId) {
                    out.add(entity);
                }
            }
        }
        return out;
    }

    /**
     * Checks whether a saved {@code OfferSession.Slot} carrying an explicit opportunity reference is
     * still valid for this villager and player right now.
     */
    public static boolean isSlotOpportunityStillValid(MinecraftServer server,
                                                      UUID playerId,
                                                      Entity villager,
                                                      UUID opportunityId,
                                                      int expectedRevision,
                                                      long now) {
        if (server == null || opportunityId == null) {
            return false;
        }
        QuestOpportunity opp = OpportunitySavedData.get(server).get(opportunityId).orElse(null);
        if (opp == null || !opp.status().isLive() || opp.revision() != expectedRevision) {
            return false;
        }
        if (!opp.discoveryChannel().surfacesOnVillagerMenu()) {
            return false;
        }
        if (!opp.canAcceptMoreClaimants(playerId, now)) {
            return false;
        }
        Optional<Circumstance> parent = CircumstanceSavedData.get(server).get(opp.circumstanceId());
        if (parent.isEmpty() || !parent.get().status().isLive()) {
            return false;
        }
        if (opp.giverNpcUuid() != null) {
            return opp.giverNpcUuid().equals(villager.getUUID());
        }
        if (!opp.dimension().equals(villager.level().dimension().location())) {
            return false;
        }
        if (opp.settlementId().isPresent()) {
            OptionalInt home = McaCompat.getHomeVillageId(villager);
            return home.isPresent() && home.getAsInt() == opp.settlementId().getAsInt();
        }
        return true;
    }
}
