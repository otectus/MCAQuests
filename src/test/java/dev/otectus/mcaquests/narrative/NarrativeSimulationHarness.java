package dev.otectus.mcaquests.narrative;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.api.narrative.HistoricalRecordView;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceStatus;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.director.NarrativeWeights;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventFilter;
import dev.otectus.mcaquests.narrative.event.NarrativeEventSavedData;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.narrative.graph.DelayedConsequenceSavedData;
import dev.otectus.mcaquests.narrative.history.HistoricalRecord;
import dev.otectus.mcaquests.narrative.history.HistorySignificance;
import dev.otectus.mcaquests.narrative.history.KnowledgeReliability;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.narrative.npc.NpcAutonomySavedData;
import dev.otectus.mcaquests.narrative.npc.NpcEndeavor;
import dev.otectus.mcaquests.narrative.npc.NpcMemoryEntry;
import dev.otectus.mcaquests.narrative.npc.NpcMotivationEngine;
import dev.otectus.mcaquests.narrative.npc.NpcNarrativeProfile;
import dev.otectus.mcaquests.narrative.npc.NpcProfileSavedData;
import dev.otectus.mcaquests.narrative.npc.SimulationMode;
import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategory;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import dev.otectus.mcaquests.support.TestPaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Deterministic, server-free simulation harness exercising persistent circumstances, event-driven
 * storytelling, narrative weighting, opportunity allocation, NPC autonomy, history compaction, and
 * NBT persistence/recovery across multi-day simulated timelines.
 */
public final class NarrativeSimulationHarness {

    public static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final Path DATA = TestPaths.of("src", "main", "resources", "data", "mcaquests", "mcaquests");

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
        NarrativeEventTypes.bootstrap();
    }

    public record SnapshotBundle(
            long gameTime,
            CompoundTag circumstancesTag,
            CompoundTag opportunitiesTag,
            CompoundTag autonomyTag,
            CompoundTag profilesTag,
            CompoundTag historyTag,
            CompoundTag delayedTag,
            Map<UUID, CompoundTag> playerTags) {
    }

    private final Random rng;
    private long gameTime;
    private int cursor;

    public CircumstanceSavedData circumstances = new CircumstanceSavedData();
    public OpportunitySavedData opportunities = new OpportunitySavedData();
    public NpcAutonomySavedData autonomy = new NpcAutonomySavedData();
    public NpcProfileSavedData profiles = new NpcProfileSavedData();
    public WorldHistorySavedData history = new WorldHistorySavedData();
    public DelayedConsequenceSavedData delayed = new DelayedConsequenceSavedData();
    public NarrativeEventSavedData eventQueue = new NarrativeEventSavedData();
    public final Map<UUID, PlayerQuestData> players = new LinkedHashMap<>();

    public final Map<ResourceLocation, CircumstanceTypeDefinition> circumstanceTypes;
    public final Map<ResourceLocation, ProfessionCategory> professionCategories;
    public final Map<ResourceLocation, StoryArchetypeDefinition> archetypes;
    public final Map<ResourceLocation, DialogueTemplateDefinition> dialogues;

    private final ResourceLocation listenerId = ResourceLocation.fromNamespaceAndPath(
            "mcaquests", "sim_harness_" + UUID.randomUUID().toString().substring(0, 8));

    public NarrativeSimulationHarness(long seed) {
        this.rng = new Random(seed);
        this.gameTime = 1000L;
        this.circumstanceTypes = loadDir("circumstances", CircumstanceTypeDefinition.CODEC, CircumstanceTypeDefinition::id);
        this.professionCategories = loadDir("profession_categories", ProfessionCategory.CODEC, ProfessionCategory::id);
        this.archetypes = loadDir("story_archetypes", StoryArchetypeDefinition.CODEC, StoryArchetypeDefinition::id);
        this.dialogues = loadDir("narrative_dialogue", DialogueTemplateDefinition.CODEC, DialogueTemplateDefinition::id);
    }

    public void attachEventListener() {
        NarrativeEventBus.subscribe(listenerId, NarrativeEventFilter.any(), (srv, ev) -> handleEvent(ev));
    }

    public void detachEventListener() {
        NarrativeEventBus.unsubscribe(listenerId);
    }

    public UUID spawnVirtualVillager(int settlementId, String name, String professionId, String personality) {
        UUID npcId = new UUID(rng.nextLong(), rng.nextLong());
        NpcNarrativeProfile profile = profiles.getOrCreate(npcId);
        profile.updateIdentity(name, ResourceLocation.tryParse(professionId), OptionalInt.of(settlementId), gameTime);
        NpcMotivationEngine.deriveFromTraitsPure(profile, professionId, personality, "adult", 10, true, gameTime);
        profiles.markDirty();
        return npcId;
    }

    public UUID addPlayer() {
        UUID id = new UUID(rng.nextLong(), rng.nextLong());
        players.put(id, new PlayerQuestData());
        return id;
    }

    public Optional<Circumstance> openCircumstance(ResourceLocation typeId, int settlementId,
                                                   CircumstanceProvenance provenance, int severity,
                                                   int urgency, String extKey) {
        CircumstanceTypeDefinition def = circumstanceTypes.get(typeId);
        CircumstanceCategory cat = def != null ? def.category() : CircumstanceCategory.CUSTOM;
        CircumstanceScope scope = def != null ? def.defaultScope() : CircumstanceScope.SETTLEMENT;
        long dur = def != null ? def.defaultDurationTicks() : 72000L;
        long cd = def != null ? def.cooldownTicks() : 48000L;
        return CircumstanceManager.openOrUpdatePure(
                circumstances,
                null,
                new CircumstanceManager.OpenSpec(
                        typeId, cat, provenance, scope, OVERWORLD,
                        settlementId >= 0 ? OptionalInt.of(settlementId) : OptionalInt.empty(),
                        null, null, new BlockPos(settlementId * 64, 64, 0),
                        severity, urgency, dur, cd, "mcaquests", extKey, null),
                gameTime, 128, 6);
    }

    public void stepTicks(long deltaTicks) {
        this.gameTime += deltaTicks;
        NarrativeEventBus.drainBudget(null, 32);

        List<Circumstance> live = circumstances.allLive();
        live.sort(Comparator.comparing(c -> c.id().toString()));
        int evalCap = Math.min(live.size(), 16);
        int evaluated = 0;
        if (!live.isEmpty()) {
            for (int i = 0; i < evalCap; i++) {
                Circumstance c = live.get((cursor + i) % live.size());
                evaluateCircumstanceTick(c);
                if (c.isLive()) {
                    generateOpportunitiesFor(c);
                }
                evaluated++;
            }
            cursor = (cursor + evaluated) % live.size();
        }

        advanceAutonomousEndeavors();
        advanceDelayedConsequences();
        expireOpportunities();
    }

    public void advanceDays(int days, long stepSizeTicks) {
        long target = gameTime + days * 24000L;
        while (gameTime < target) {
            stepTicks(stepSizeTicks);
        }
    }

    private void handleEvent(NarrativeEvent ev) {
        ResourceLocation circType = switch (ev.typeId().getPath()) {
            case "settlement_shortage" -> ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage");
            case "crime_committed", "caravan_attacked" -> ResourceLocation.fromNamespaceAndPath("mcaquests", "criminal_activity");
            case "trade_disrupted" -> ResourceLocation.fromNamespaceAndPath("mcaquests", "disrupted_trade_route");
            case "npc_injured" -> ResourceLocation.fromNamespaceAndPath("mcaquests", "injured_villager");
            default -> ResourceLocation.fromNamespaceAndPath("mcaquests", "resource_shortage");
        };
        int sid = ev.settlementId().orElse(-1);
        openCircumstance(circType, sid,
                ev.authoritative() ? CircumstanceProvenance.EXTERNAL_SIMULATION : CircumstanceProvenance.GENERATED_NARRATIVE,
                60, 65, ev.dedupeKey());
    }

    private void evaluateCircumstanceTick(Circumstance c) {
        if (!c.isLive()) return;
        if (c.isExpiredAt(gameTime)) {
            c.markTerminal(CircumstanceStatus.EXPIRED, "expired", gameTime);
            circumstances.markUpdated(c);
            return;
        }
        CircumstanceTypeDefinition def = circumstanceTypes.get(c.typeId());
        if (def != null && c.stage() < def.maxStage()) {
            long elapsed = Math.max(0L, gameTime - c.createdTick());
            for (var rule : def.escalationRules()) {
                if (rule.matches(c.stage(), elapsed, c.severity())) {
                    c.setStage(Math.max(c.stage() + 1, rule.toStage()), gameTime);
                    c.applyDelta(0, rule.severityDelta(), rule.urgencyDelta(), gameTime);
                    c.setStatus(CircumstanceStatus.ESCALATING, gameTime);
                    circumstances.markUpdated(c);
                    break;
                }
            }
        }
    }

    private int generateOpportunitiesFor(Circumstance c) {
        int settleId = c.settlementId().orElse(-1);
        if (settleId >= 0 && opportunities.liveForSettlement(OVERWORLD, settleId).size() >= 8) {
            return 0;
        }
        List<StoryArchetypeDefinition> eligible = new ArrayList<>();
        for (StoryArchetypeDefinition a : archetypes.values()) {
            if (a.enabled() && c.severity() >= a.minSeverity() && c.severity() <= a.maxSeverity()
                    && (a.triggerCircumstanceTypes().isEmpty() || a.triggerCircumstanceTypes().contains(c.typeId()))) {
                eligible.add(a);
            }
        }
        if (eligible.isEmpty()) return 0;

        int created = 0;
        eligible.sort(Comparator.<StoryArchetypeDefinition>comparingDouble(a -> {
            boolean recentHist = settleId >= 0 && history.hasMatchingRecord("", "", null, settleId);
            boolean combat = a.lifestyleTags().contains("combat");
            var ctx = new NarrativeWeights.Context(
                    c.severity(), c.urgency(), false, true, false, false,
                    0, 0, recentHist, true, 0.0, 0, 1, combat);
            return -NarrativeWeights.evaluate(a, ctx, combat ? 1.0 : 1.15).totalWeight();
        }));

        for (StoryArchetypeDefinition arch : eligible) {
            for (StoryArchetypeDefinition.OpportunityBlueprint bp : arch.opportunities()) {
                if (opportunities.hasLiveMatch(c.id(), arch.id(), bp.approachId())) {
                    continue;
                }
                OpportunityOwnership own = OpportunityOwnership.byName(bp.ownership());
                DiscoveryChannel ch = DiscoveryChannel.byName(bp.discoveryChannel());
                int maxP = own == OpportunityOwnership.SHARED_COOPERATIVE ? 4 : 1;
                UUID giver = !c.affectedNpcs().isEmpty() ? c.affectedNpcs().iterator().next() : null;
                QuestOpportunity opp = new QuestOpportunity(
                        UUID.randomUUID(), arch.id(), c.id(), bp.questDefinitionId(),
                        bp.approachId(), bp.competingGroupId(), own, ch, bp.informalInvitation(),
                        OpportunityStatus.AVAILABLE, OVERWORLD, c.settlementId(), null, giver, c.anchorPos(),
                        bp.priority(), c.urgency(), gameTime, gameTime, gameTime + bp.durationTicks(), maxP);
                opportunities.put(opp);
                c.addOpportunityId(opp.opportunityId());
                circumstances.markUpdated(c);
                created++;
            }
            if (arch.autonomousResolution().isPresent()
                    && arch.autonomousResolution().get().enabled()
                    && (gameTime - c.createdTick()) >= arch.autonomousResolution().get().minElapsedTicks()
                    && !autonomy.hasActiveForCircumstance(c.id())) {
                var ar = arch.autonomousResolution().get();
                NpcEndeavor endeavor = new NpcEndeavor(
                        UUID.randomUUID(), UUID.randomUUID(), c.id(), arch.id(), "autonomous",
                        SimulationMode.ABSTRACT_OFFSCREEN, OVERWORLD, c.settlementId(),
                        gameTime, ar.durationTicks(), ar.successChance(), ar.outcomeTag(), ar.severityDelta());
                autonomy.put(endeavor);
            }
            break;
        }
        return created;
    }

    private void advanceAutonomousEndeavors() {
        for (NpcEndeavor e : autonomy.active()) {
            if (!e.isDueAt(gameTime)) continue;
            boolean ok = rng.nextDouble() <= e.successChance();
            e.markCompleted(ok, gameTime);
            autonomy.put(e);
            if (ok) {
                circumstances.get(e.circumstanceId()).ifPresent(c -> {
                    if (c.isLive()) {
                        c.applyDelta(50, e.severityDelta(), -15, gameTime);
                        if (c.progress() >= 100 || c.severity() <= 10) {
                            c.markTerminal(CircumstanceStatus.RESOLVED, e.outcomeTag(), gameTime);
                            recordCircumstanceHistory(c);
                        }
                        circumstances.markUpdated(c);
                    }
                });
            }
        }
    }

    private void advanceDelayedConsequences() {
        for (DelayedConsequenceSavedData.Entry entry : delayed.selectDueForWorld(gameTime, 16)) {
            if (!delayed.markWorldApplying(entry.id())) {
                continue;
            }
            if (entry.circumstanceId() != null) {
                circumstances.get(entry.circumstanceId()).ifPresent(c -> {
                    if (c.isLive()) {
                        c.applyDelta(entry.spec().circumstanceProgressDelta(),
                                entry.spec().circumstanceSeverityDelta(), -10, gameTime);
                        if (c.progress() >= 100 || c.severity() <= 10) {
                            c.markTerminal(CircumstanceStatus.RESOLVED, entry.spec().outcomeTag(), gameTime);
                            recordCircumstanceHistory(c);
                        }
                        circumstances.markUpdated(c);
                    }
                });
            }
            delayed.markWorldDone(entry.id());
            delayed.acknowledgePersonal(entry.id());
        }
    }

    private void expireOpportunities() {
        for (QuestOpportunity o : opportunities.allLive()) {
            Circumstance parent = circumstances.get(o.circumstanceId()).orElse(null);
            if (parent == null || !parent.isLive()) {
                o.transitionStatus(OpportunityStatus.RETIRED, "circumstance_resolved", gameTime);
                opportunities.markDirty();
            } else if (o.expiresTick() > 0 && gameTime >= o.expiresTick()) {
                o.transitionStatus(OpportunityStatus.EXPIRED, "expired", gameTime);
                opportunities.markDirty();
            }
        }
    }

    public boolean tryClaimOpportunity(UUID opportunityId, UUID playerId) {
        Optional<QuestOpportunity> opt = opportunities.get(opportunityId);
        if (opt.isEmpty()) return false;
        QuestOpportunity opp = opt.get();
        if (!opp.tryClaim(playerId, UUID.randomUUID(), gameTime)) {
            return false;
        }
        opportunities.markDirty();
        if (!opp.competingGroupId().isBlank()) {
            for (QuestOpportunity sibling : opportunities.liveForCircumstance(opp.circumstanceId())) {
                if (!sibling.opportunityId().equals(opp.opportunityId())
                        && opp.competingGroupId().equals(sibling.competingGroupId())) {
                    sibling.transitionStatus(OpportunityStatus.RETIRED, "lost_competition", gameTime);
                    opportunities.markDirty();
                }
            }
        }
        return true;
    }

    public void resolveOpportunityContribution(UUID opportunityId, UUID playerId, UUID npcId,
                                               int progressDelta, int severityDelta, String outcomeTag) {
        QuestOpportunity opp = opportunities.get(opportunityId).orElseThrow();
        opp.transitionStatus(OpportunityStatus.COMPLETED, outcomeTag, gameTime);
        opportunities.markDirty();
        circumstances.get(opp.circumstanceId()).ifPresent(c -> {
            if (c.isLive()) {
                c.applyDelta(progressDelta, severityDelta, -10, gameTime);
                if (c.progress() >= 100 || c.severity() <= 10) {
                    c.markTerminal(CircumstanceStatus.RESOLVED, outcomeTag, gameTime);
                    recordCircumstanceHistory(c, Set.of(playerId), Set.of(npcId));
                }
                circumstances.markUpdated(c);
            }
        });
        NpcNarrativeProfile profile = profiles.getOrCreate(npcId);
        profile.recordMemory(new NpcMemoryEntry(
                gameTime, playerId, opp.questDefinitionId().toString(), 15, "mcaquests.memory.helped_with_quest"));
        profiles.markDirty();
    }

    private void recordCircumstanceHistory(Circumstance c) {
        recordCircumstanceHistory(c, Set.of(), c.affectedNpcs());
    }

    private void recordCircumstanceHistory(Circumstance c, Set<UUID> playerIds, Set<UUID> npcIds) {
        history.append(new HistoricalRecord(
                UUID.randomUUID(), gameTime, c.dimension(), c.settlementId(),
                HistorySignificance.NOTABLE, KnowledgeReliability.VERIFIED_FACT,
                c.category().serializedName(),
                "mcaquests.history.circumstance." + c.typeId().getPath(),
                playerIds, npcIds, c.id(), null,
                Set.of("circumstance:" + c.typeId(), "outcome:" + c.resolvedOutcome()), "mcaquests"), 512);
    }

    public List<HistoricalRecordView> historyViews(int limit) {
        return history.recent(limit).stream().map(HistoricalRecord::toView).toList();
    }

    public SnapshotBundle saveSnapshot() {
        Map<UUID, CompoundTag> pTags = new LinkedHashMap<>();
        players.forEach((id, data) -> pTags.put(id, data.save()));
        return new SnapshotBundle(
                gameTime,
                circumstances.save(new CompoundTag(), RegistryAccess.EMPTY),
                opportunities.save(new CompoundTag(), RegistryAccess.EMPTY),
                autonomy.save(new CompoundTag(), RegistryAccess.EMPTY),
                profiles.save(new CompoundTag(), RegistryAccess.EMPTY),
                history.save(new CompoundTag(), RegistryAccess.EMPTY),
                delayed.save(new CompoundTag(), RegistryAccess.EMPTY),
                pTags);
    }

    public void loadSnapshot(SnapshotBundle bundle) {
        this.gameTime = bundle.gameTime();
        this.circumstances = CircumstanceSavedData.load(bundle.circumstancesTag());
        this.opportunities = OpportunitySavedData.load(bundle.opportunitiesTag());
        this.autonomy = NpcAutonomySavedData.load(bundle.autonomyTag());
        this.profiles = NpcProfileSavedData.load(bundle.profilesTag());
        this.history = WorldHistorySavedData.load(bundle.historyTag());
        this.delayed = DelayedConsequenceSavedData.load(bundle.delayedTag());
        this.players.clear();
        bundle.playerTags().forEach((id, tag) -> {
            PlayerQuestData pd = new PlayerQuestData();
            pd.load(tag);
            players.put(id, pd);
        });
    }

    public long gameTime() {
        return gameTime;
    }

    private static <T> Map<ResourceLocation, T> loadDir(String folder, Codec<T> codec,
                                                        java.util.function.Function<T, ResourceLocation> idFn) {
        Map<ResourceLocation, T> map = new LinkedHashMap<>();
        Path dir = DATA.resolve(folder);
        if (!Files.isDirectory(dir)) {
            return map;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path f : walk.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonElement el = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
                codec.parse(JsonOps.INSTANCE, el).result().ifPresent(val -> map.put(idFn.apply(val), val));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed loading simulation data from " + dir, e);
        }
        return map;
    }
}
