package dev.otectus.mcaquests.narrative.opportunity;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.event.OpportunityEvent;
import dev.otectus.mcaquests.api.narrative.NarrativeApi;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.director.NarrativeWeights;
import dev.otectus.mcaquests.narrative.director.OpportunityTrace;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.quest.OfferFilters;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Generates, indexes, allocates, synchronizes, and retires dynamic quest opportunities derived from
 * persistent world circumstances and story archetypes.
 */
public final class OpportunityManager implements NarrativeDirector.CycleDelegate {

    public static final OpportunityManager INSTANCE = new OpportunityManager();
    private static boolean bootstrapped;

    public record ClaimResult(boolean accepted, String reason, @Nullable QuestOpportunity opportunity) {
        public static ClaimResult ok(QuestOpportunity opp) { return new ClaimResult(true, "", opp); }
        public static ClaimResult denied(String reason) { return new ClaimResult(false, reason, null); }
    }

    public record VillagerOfferReservation(boolean matched, boolean accepted,
                                           @Nullable UUID opportunityId, String reason) {
        static VillagerOfferReservation unmatched() {
            return new VillagerOfferReservation(false, false, null, "");
        }
    }

    private OpportunityManager() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        NarrativeDirector.registerDelegate(INSTANCE);
        NarrativeApi.wireInternalHooks(
                server -> OpportunitySavedData.get(server).allLive().stream().map(QuestOpportunity::toView).toList(),
                null,
                null,
                null);
    }

    @Override
    public int onCircumstanceCycle(MinecraftServer server, Circumstance circumstance,
                                   List<StoryArchetypeDefinition> eligibleArchetypes, Random rng, long now) {
        if (!circumstance.status().isLive()) {
            return 0;
        }
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        int maxPerSettlement = Math.max(1, (int) Math.round(
                McaQuestsConfig.COMMON.maxActiveOpportunitiesPerSettlement.get()
                        * McaQuestsConfig.COMMON.opportunityDensityMultiplier.get()));
        if (circumstance.settlementId().isPresent()) {
            int currentCount = oppData.liveForSettlement(circumstance.dimension(), circumstance.settlementId().getAsInt()).size();
            if (currentCount >= maxPerSettlement) {
                return 0;
            }
        }

        List<ScoredArchetype> scored = new ArrayList<>();
        for (StoryArchetypeDefinition def : eligibleArchetypes) {
            boolean allExisting = true;
            for (StoryArchetypeDefinition.OpportunityBlueprint bp : def.opportunities()) {
                if (!oppData.hasLiveMatch(circumstance.id(), def.id(), bp.approachId())) {
                    allExisting = false;
                    break;
                }
            }
            if (allExisting) {
                continue;
            }
            boolean combatOriented = def.lifestyleTags().contains("combat");
            int unresolvedCount = circumstance.settlementId().isPresent()
                    ? oppData.liveForSettlement(circumstance.dimension(), circumstance.settlementId().getAsInt()).size()
                    : 0;
            NarrativeWeights.Context weightCtx = new NarrativeWeights.Context(
                    circumstance.severity(),
                    circumstance.urgency(),
                    false,
                    true,
                    false,
                    false,
                    0,
                    0,
                    false,
                    def.triggerCircumstanceTypes().contains(circumstance.typeId()),
                    0.0,
                    0,
                    unresolvedCount,
                    combatOriented);
            NarrativeWeights.WeightResult breakdown = NarrativeWeights.evaluate(def, weightCtx);
            if (breakdown.totalWeight() > 0.0) {
                scored.add(new ScoredArchetype(def, breakdown));
            }
        }
        if (scored.isEmpty()) {
            return 0;
        }
        scored.sort(Comparator.comparingDouble((ScoredArchetype s) -> s.breakdown().totalWeight()).reversed());
        ScoredArchetype chosen = weightedPick(scored, rng);
        StoryArchetypeDefinition archetype = chosen.definition();

        int created = 0;
        for (StoryArchetypeDefinition.OpportunityBlueprint bp : archetype.opportunities()) {
            if (circumstance.settlementId().isPresent()
                    && oppData.liveForSettlement(circumstance.dimension(), circumstance.settlementId().getAsInt()).size() >= maxPerSettlement) {
                break;
            }
            if (oppData.hasLiveMatch(circumstance.id(), archetype.id(), bp.approachId())) {
                continue;
            }
            if (QuestDefinitions.resolve(bp.questDefinitionId()).isEmpty()) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, archetype.id(), circumstance.id(),
                        circumstance.settlementId(), false, "missing_quest_def:" + bp.questDefinitionId(),
                        chosen.breakdown().totalWeight(), chosen.breakdown().breakdown()));
                continue;
            }
            UUID giverNpc = selectSuitableGiver(server, circumstance, archetype, bp);
            OpportunityOwnership ownership = OpportunityOwnership.byName(bp.ownership());
            if (!McaQuestsConfig.COMMON.allowSharedCompetitiveOpportunities.get()
                    && (ownership == OpportunityOwnership.SHARED_COOPERATIVE
                    || ownership == OpportunityOwnership.COMPETITIVE)) {
                ownership = OpportunityOwnership.PERSONAL;
            }
            int maxParticipants = ownership.allowsMultipleClaimants()
                    ? McaQuestsConfig.COMMON.maxCooperativeParticipants.get()
                    : 1;
            long expiresAt = bp.durationTicks() > 0L ? now + bp.durationTicks() : circumstance.expiresTick();
            QuestOpportunity opp = new QuestOpportunity(
                    UUID.randomUUID(),
                    archetype.id(),
                    circumstance.id(),
                    bp.questDefinitionId(),
                    bp.approachId(),
                    bp.competingGroupId(),
                    ownership,
                    DiscoveryChannel.byName(bp.discoveryChannel()),
                    bp.informalInvitation(),
                    OpportunityStatus.AVAILABLE,
                    circumstance.dimension(),
                    circumstance.settlementId(),
                    circumstance.factionId().orElse(null),
                    giverNpc,
                    circumstance.anchorPos(),
                    bp.priority(),
                    circumstance.urgency(),
                    now,
                    now,
                    expiresAt,
                    maxParticipants);
            opp.addRoleTags(bp.roleTags());
            opp.addConsequenceTags(bp.consequenceTags());
            opp.putContext("circumstance_type", circumstance.typeId().toString());
            opp.putContext("circumstance_category", circumstance.category().serializedName());
            opp.putContext("approach", bp.approachId());
            if (giverNpc != null) {
                opp.putContext("giver_npc_uuid", giverNpc.toString());
            }

            oppData.put(opp);
            CircumstanceManager.associateOpportunity(server, circumstance.id(), opp.opportunityId());
            MinecraftForge.EVENT_BUS.post(new OpportunityEvent.Created(
                    opp.opportunityId(), opp.archetypeId(), opp.circumstanceId(),
                    opp.dimension(), opp.settlementId()));
            OpportunityTrace.record(new OpportunityTrace.Entry(now, archetype.id(), circumstance.id(),
                    circumstance.settlementId(), true, "created:" + bp.approachId(),
                    chosen.breakdown().totalWeight(), chosen.breakdown().breakdown()));
            created++;
        }
        return created;
    }

    @Override
    public int onRetireStale(MinecraftServer server, long now) {
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        CircumstanceSavedData circData = CircumstanceSavedData.get(server);
        int retired = 0;
        for (QuestOpportunity opp : oppData.allLive()) {
            Optional<Circumstance> circOpt = circData.get(opp.circumstanceId());
            if (circOpt.isEmpty() || !circOpt.get().status().isLive()) {
                if (retire(server, oppData, opp, OpportunityStatus.RETIRED, "circumstance_closed", now)) {
                    retired++;
                }
                continue;
            }
            if (opp.isExpired(now) && opp.claimedByPlayers().isEmpty()) {
                if (retire(server, oppData, opp, OpportunityStatus.EXPIRED, "expired", now)) {
                    retired++;
                }
            }
        }
        if (now % 1200L == 0L) {
            oppData.pruneTerminal(now, 24000L * 7L);
        }
        return retired;
    }

    /**
     * Atomically claims an opportunity for a player (respecting ownership and revision checks).
     */
    public synchronized ClaimResult tryClaim(MinecraftServer server, UUID opportunityId,
                                           UUID playerId, @Nullable UUID questInstanceId,
                                           @Nullable Integer expectedRevision) {
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        Optional<QuestOpportunity> opt = oppData.get(opportunityId);
        if (opt.isEmpty()) {
            return ClaimResult.denied("opportunity_missing");
        }
        QuestOpportunity opp = opt.get();
        if (expectedRevision != null && opp.revision() != expectedRevision) {
            return ClaimResult.denied("revision_conflict");
        }
        long now = server.overworld().getGameTime();
        if (!opp.status().isLive()) {
            return ClaimResult.denied("opportunity_not_live:" + opp.status().serializedName());
        }
        if (opp.isExpired(now) && opp.claimedByPlayers().isEmpty()) {
            retire(server, oppData, opp, OpportunityStatus.EXPIRED, "expired_at_claim", now);
            return ClaimResult.denied("opportunity_expired");
        }
        if (!opp.tryClaim(playerId, questInstanceId, now)) {
            return ClaimResult.denied("claim_capacity_or_duplicate");
        }
        oppData.markDirty();
        MinecraftForge.EVENT_BUS.post(new OpportunityEvent.Claimed(
                opp.opportunityId(), opp.archetypeId(), opp.circumstanceId(),
                opp.dimension(), opp.settlementId(), playerId));

        // Competitive opportunities retire rivals in the same competing group immediately upon claim.
        if (opp.ownership() == OpportunityOwnership.COMPETITIVE && !opp.competingGroupId().isBlank()) {
            for (QuestOpportunity sibling : oppData.liveForCircumstance(opp.circumstanceId())) {
                if (!sibling.opportunityId().equals(opp.opportunityId())
                        && opp.competingGroupId().equals(sibling.competingGroupId())) {
                    retire(server, oppData, sibling, OpportunityStatus.RETIRED, "competing_opportunity_claimed", now);
                }
            }
        }
        return ClaimResult.ok(opp);
    }

    /**
     * Locates and claims a live opportunity matching a villager menu offer acceptance.
     */
    public synchronized Optional<UUID> claimForVillagerOffer(MinecraftServer server, ServerPlayer player,
                                                           Entity villager, ResourceLocation questId) {
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        UUID villagerUuid = villager.getUUID();
        Optional<QuestOpportunity> direct = findMatchingLiveOpportunity(oppData, villager, villagerUuid, questId);
        if (direct.isEmpty()) {
            return Optional.empty();
        }
        QuestOpportunity opp = direct.get();
        ClaimResult result = tryClaim(server, opp.opportunityId(), player.getUUID(), null, opp.revision());
        return result.accepted() ? Optional.of(opp.opportunityId()) : Optional.empty();
    }

    /** Reserves a matching offer without publishing claim side effects until acceptance commits. */
    public synchronized VillagerOfferReservation reserveForVillagerOffer(
            MinecraftServer server, ServerPlayer player, Entity villager, ResourceLocation questId) {
        OpportunitySavedData data = OpportunitySavedData.get(server);
        Optional<QuestOpportunity> direct = findMatchingLiveOpportunity(
                data, villager, villager.getUUID(), questId);
        if (direct.isEmpty()) return VillagerOfferReservation.unmatched();
        QuestOpportunity opportunity = direct.get();
        long now = server.overworld().getGameTime();
        if (!opportunity.status().isLive() || opportunity.isExpired(now)
                || !opportunity.tryClaim(player.getUUID(), null, now)) {
            return new VillagerOfferReservation(true, false, opportunity.opportunityId(),
                    "claim_capacity_or_state");
        }
        data.markDirty();
        return new VillagerOfferReservation(true, true, opportunity.opportunityId(), "");
    }

    /** Commits the reserved claim and only now publishes events and retires competitive rivals. */
    public synchronized boolean commitVillagerOfferReservation(MinecraftServer server, UUID opportunityId,
                                                               UUID playerId, UUID questInstanceId) {
        OpportunitySavedData data = OpportunitySavedData.get(server);
        QuestOpportunity opportunity = data.get(opportunityId).orElse(null);
        if (opportunity == null || !opportunity.claimedByPlayers().contains(playerId)) return false;
        long now = server.overworld().getGameTime();
        opportunity.attachQuestInstance(questInstanceId, now);
        data.markDirty();
        MinecraftForge.EVENT_BUS.post(new OpportunityEvent.Claimed(
                opportunity.opportunityId(), opportunity.archetypeId(), opportunity.circumstanceId(),
                opportunity.dimension(), opportunity.settlementId(), playerId));
        if (opportunity.ownership() == OpportunityOwnership.COMPETITIVE
                && !opportunity.competingGroupId().isBlank()) {
            for (QuestOpportunity sibling : data.liveForCircumstance(opportunity.circumstanceId())) {
                if (!sibling.opportunityId().equals(opportunity.opportunityId())
                        && opportunity.competingGroupId().equals(sibling.competingGroupId())) {
                    retire(server, data, sibling, OpportunityStatus.RETIRED,
                            "competing_opportunity_claimed", now);
                }
            }
        }
        return true;
    }

    public synchronized void rollbackVillagerOfferReservation(MinecraftServer server, UUID opportunityId,
                                                              UUID playerId, UUID questInstanceId) {
        OpportunitySavedData data = OpportunitySavedData.get(server);
        data.get(opportunityId).ifPresent(opportunity -> {
            if (opportunity.releaseClaim(playerId, questInstanceId, server.overworld().getGameTime())) {
                data.markDirty();
            }
        });
    }

    public synchronized void bindActiveQuestInstance(MinecraftServer server, UUID opportunityId, UUID instanceId) {
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        oppData.get(opportunityId).ifPresent(opp -> {
            opp.attachQuestInstance(instanceId, server.overworld().getGameTime());
            oppData.markDirty();
        });
    }

    public synchronized void onQuestCompleted(MinecraftServer server, @Nullable UUID opportunityId,
                                            UUID playerId, ResourceLocation questId) {
        if (opportunityId == null) {
            return;
        }
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        long now = server.overworld().getGameTime();
        oppData.get(opportunityId).ifPresent(opp -> {
            if (!opp.status().isLive()) {
                return;
            }
            opp.transitionStatus(OpportunityStatus.COMPLETED, "quest_completed", now);
            oppData.markDirty();
            MinecraftForge.EVENT_BUS.post(new OpportunityEvent.Resolved(
                    opp.opportunityId(), opp.archetypeId(), opp.circumstanceId(),
                    opp.dimension(), opp.settlementId(), "completed", playerId, null));
            // Completing a key opportunity positively advances or resolves the underlying circumstance.
            CircumstanceManager.advanceOrResolveByOpportunity(server, opp.circumstanceId(),
                    "opportunity:" + opp.approachId(), playerId, 0.50);
        });
    }

    public synchronized void onQuestFailedOrAbandoned(MinecraftServer server, @Nullable UUID opportunityId,
                                                    UUID playerId, boolean abandoned) {
        if (opportunityId == null) {
            return;
        }
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        long now = server.overworld().getGameTime();
        oppData.get(opportunityId).ifPresent(opp -> {
            if (!opp.status().isLive()) {
                return;
            }
            opp.releaseClaim(playerId, now);
            if (!abandoned && opp.claimedByPlayers().isEmpty()) {
                opp.transitionStatus(OpportunityStatus.FAILED, "quest_failed", now);
            }
            oppData.markDirty();
        });
    }

    /**
     * Collects eligible dynamic opportunity QuestDefinitions for villager menus through {@link OfferFilters}.
     */
    public static List<QuestDefinition> collectVillagerOffers(OfferFilters.Pass pass) {
        if (!McaQuestsConfig.COMMON.enableEmergentNarrative.get()) {
            return List.of();
        }
        MinecraftServer server = pass.player().getServer();
        if (server == null) {
            return List.of();
        }
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        List<QuestOpportunity> candidates = new ArrayList<>(oppData.liveForGiver(pass.villagerUuid()));
        Optional<Integer> home = McaCompat.getHomeVillageId(pass.villager()).stream().boxed().findFirst();
        if (home.isPresent()) {
            ResourceLocation dim = pass.villager().level().dimension().location();
            for (QuestOpportunity settlementOpp : oppData.liveForSettlement(dim, home.get())) {
                if (settlementOpp.giverNpcUuid() == null && !candidates.contains(settlementOpp)) {
                    candidates.add(settlementOpp);
                }
            }
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<QuestDefinition> out = new ArrayList<>();
        Set<ResourceLocation> seenIds = new LinkedHashSet<>();
        for (QuestOpportunity opp : candidates) {
            if (!opp.discoveryChannel().surfacesOnVillagerMenu()) {
                continue;
            }
            if (!opp.canAcceptMoreClaimants(pass.player().getUUID())) {
                continue;
            }
            if (!seenIds.add(opp.questDefinitionId())) {
                continue;
            }
            Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(opp.questDefinitionId());
            if (defOpt.isPresent() && OfferFilters.passes(pass, defOpt.get())) {
                out.add(defOpt.get());
            }
        }
        return out;
    }

    private static Optional<QuestOpportunity> findMatchingLiveOpportunity(OpportunitySavedData oppData,
                                                                            Entity villager,
                                                                            UUID villagerUuid,
                                                                            ResourceLocation questId) {
        for (QuestOpportunity opp : oppData.liveForGiver(villagerUuid)) {
            if (opp.questDefinitionId().equals(questId)) {
                return Optional.of(opp);
            }
        }
        for (QuestOpportunity opp : oppData.liveForQuest(questId)) {
            if (opp.giverNpcUuid() == null && opp.dimension().equals(villager.level().dimension().location())) {
                return Optional.of(opp);
            }
        }
        return Optional.empty();
    }

    @Nullable
    private static UUID selectSuitableGiver(MinecraftServer server, Circumstance circumstance,
                                            StoryArchetypeDefinition archetype,
                                            StoryArchetypeDefinition.OpportunityBlueprint bp) {
        if (!circumstance.affectedNpcs().isEmpty()) {
            return circumstance.affectedNpcs().iterator().next();
        }
        ServerLevel level = null;
        for (ServerLevel sl : server.getAllLevels()) {
            if (sl.dimension().location().equals(circumstance.dimension())) {
                level = sl;
                break;
            }
        }
        if (level == null || circumstance.anchorPos() == null) {
            return null;
        }
        // Only inspects already-loaded entities in a bounded radius; never force-loads chunks.
        if (!level.isLoaded(circumstance.anchorPos())) {
            return null;
        }
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(circumstance.anchorPos()).inflate(64.0);
        List<String> roleProfs = archetype.participantRoles().stream()
                .filter(r -> r.roleId().equals(bp.giverRole()))
                .flatMap(r -> r.professionCategories().stream())
                .toList();
        for (Entity entity : level.getEntities((Entity) null, box, McaCompat::isMcaVillager)) {
            if (!McaCompat.isAdult(entity)) {
                continue;
            }
            if (roleProfs.isEmpty()) {
                return entity.getUUID();
            }
            Optional<ResourceLocation> prof = McaCompat.getProfessionId(entity);
            if (prof.isPresent()) {
                String pPath = prof.get().getPath();
                if (roleProfs.stream().anyMatch(tag -> pPath.contains(tag))) {
                    return entity.getUUID();
                }
            }
        }
        return null;
    }

    private static boolean retire(MinecraftServer server, OpportunitySavedData oppData,
                                  QuestOpportunity opp, OpportunityStatus terminalStatus,
                                  String reason, long now) {
        if (!opp.transitionStatus(terminalStatus, reason, now)) {
            return false;
        }
        oppData.markDirty();
        MinecraftForge.EVENT_BUS.post(new OpportunityEvent.Retired(
                opp.opportunityId(), opp.archetypeId(), opp.circumstanceId(),
                opp.dimension(), opp.settlementId(), reason));
        return true;
    }

    private record ScoredArchetype(StoryArchetypeDefinition definition, NarrativeWeights.WeightResult breakdown) {}

    private static ScoredArchetype weightedPick(List<ScoredArchetype> scored, Random rng) {
        double total = 0.0;
        for (ScoredArchetype s : scored) {
            total += Math.max(0.01, s.breakdown().totalWeight());
        }
        double roll = rng.nextDouble() * total;
        double acc = 0.0;
        for (ScoredArchetype s : scored) {
            acc += Math.max(0.01, s.breakdown().totalWeight());
            if (acc >= roll) {
                return s;
            }
        }
        return scored.get(0);
    }
}
