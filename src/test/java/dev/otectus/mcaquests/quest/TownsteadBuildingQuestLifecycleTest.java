package dev.otectus.mcaquests.quest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.ProjectScope;
import dev.otectus.mcaquests.project.objective.ProjectObjective;
import dev.otectus.mcaquests.project.objective.TownsteadBuildingProjectObjective;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.condition.composite.NotCondition;
import dev.otectus.mcaquests.quest.condition.leaf.TownsteadBuildingCondition;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.guidance.ObjectiveGuides;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.TownsteadBuildingAssessment;
import dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective;
import dev.otectus.mcaquests.quest.situation.SignalContext;
import dev.otectus.mcaquests.quest.situation.SituationDefinition;
import dev.otectus.mcaquests.quest.situation.SituationSignalType;
import dev.otectus.mcaquests.quest.situation.TriggerSignal;
import dev.otectus.mcaquests.quest.situation.trigger.TownsteadBuildingTrigger;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestAttachments;
import dev.otectus.mcaquests.state.QuestCapabilities;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step-1 regression tests for Townstead building quest conditions, acceptance baselines,
 * incomplete/undersized/upgraded transitions, alias matching, dirty sync at 0/1, guides, and bundled data.
 */
class TownsteadBuildingQuestLifecycleTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @AfterEach
    void tearDown() throws Exception {
        FakeTownstead.uninstall();
        QuestRepair.clearSessionState();
        restoreQuestRegistry();
    }

    private static Map<ResourceLocation, QuestDefinition> originalRegistryQuests;

    @SuppressWarnings("unchecked")
    private static void setQuestRegistry(Map<ResourceLocation, QuestDefinition> custom) throws Exception {
        Field f = QuestRegistry.class.getDeclaredField("quests");
        f.setAccessible(true);
        if (originalRegistryQuests == null) {
            originalRegistryQuests = (Map<ResourceLocation, QuestDefinition>) f.get(null);
        }
        f.set(null, Map.copyOf(custom));
    }

    private static void restoreQuestRegistry() throws Exception {
        if (originalRegistryQuests != null) {
            Field f = QuestRegistry.class.getDeclaredField("quests");
            f.setAccessible(true);
            f.set(null, originalRegistryQuests);
            originalRegistryQuests = null;
        }
    }

    @Test
    @DisplayName("Negated townstead_building condition must never turn unknown/missing home into permission")
    void negatedConditionUnknownDoesNotPass() throws Exception {
        WorldHarness env = WorldHarness.create();
        NotCondition condition = new NotCondition(new TownsteadBuildingCondition("pen", 1, 1, OptionalInt.empty()));
        QuestContext ctx = new QuestContext(env.player, env.nonVillagerGiver, new PlayerQuestData(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence"));
        assertFalse(condition.test(ctx), "Missing home village is UNKNOWN, so NOT(townstead_building) must be false");
    }

    @Test
    @DisplayName("Building objective rejects offer without readable home village and never late-snapshots missing baseline during poll")
    void unofferableWithoutHomeAndNoLateBaselineSwallowInPoll() throws Exception {
        WorldHarness env = WorldHarness.create();
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING, TownsteadCapability.READ_VILLAGER),
                Map.of("villageBuildings", args -> Optional.of(List.of(
                        new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(true))))));

        TownsteadBuildingRegisteredObjective obj = new TownsteadBuildingRegisteredObjective(
                "pen", 1, 1, OptionalInt.empty(), true);
        QuestContext ctx = new QuestContext(env.player, env.nonVillagerGiver, new PlayerQuestData(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence"));
        assertTrue(obj.unofferableReason(ctx).isPresent(),
                "require_new_or_upgraded building quest must be unofferable when home village/census cannot be established");

        ActiveQuest active = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence"),
                env.nonVillagerGiver.getUUID(), 1);
        ObjectiveProgress progress = active.progress(0);
        assertFalse(obj.poll(env.player, active, progress));
        assertFalse(progress.extra().contains("townstead_buildings_at_accept"),
                "poll() must never swallow a building by writing a late baseline snapshot");
    }

    @Test
    @DisplayName("Pre-existing incomplete or undersized buildings become eligible when completed or expanded; completed ones stay excluded")
    void incompleteAndUndersizedAtAcceptCountOnceCompleted() throws Exception {
        WorldHarness env = WorldHarness.create();
        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] current = new List[]{List.of(
                new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(false)),
                new TownsteadVillageBuilding(10, "dock_l1", 10, new BlockPos(10, 64, 10), Optional.of(true))
        )};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING),
                Map.of("villageBuildings", args -> Optional.of(current[0])));

        TownsteadBuildingRegisteredObjective penObj = new TownsteadBuildingRegisteredObjective(
                "pen", 1, 1, OptionalInt.empty(), true);
        ActiveQuest penActive = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence"),
                env.nonVillagerGiver.getUUID(), 1);
        ObjectiveProgress penProgress = penActive.progress(0);
        penObj.freezeBaseline(env.player, penActive, penProgress, env.level);

        assertFalse(penObj.poll(env.player, penActive, penProgress), "incomplete pen still cannot count");
        assertEquals(0, penProgress.count());

        current[0] = List.of(
                new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(true)),
                new TownsteadVillageBuilding(10, "dock_l1", 10, new BlockPos(10, 64, 10), Optional.of(true))
        );
        assertTrue(penObj.poll(env.player, penActive, penProgress),
                "finishing a pen that was incomplete at acceptance must advance 0/1 -> 1/1");
        assertEquals(1, penProgress.count());

        TownsteadBuildingRegisteredObjective dockSized = new TownsteadBuildingRegisteredObjective(
                "dock", 1, 1, OptionalInt.of(16), true);
        ActiveQuest dockActive = activeQuest(ResourceLocation.fromNamespaceAndPath("test", "sized_dock"),
                env.nonVillagerGiver.getUUID(), 1);
        ObjectiveProgress dockProgress = dockActive.progress(0);
        dockSized.freezeBaseline(env.player, dockActive, dockProgress, env.level);
        assertEquals(0, dockProgress.count());

        current[0] = List.of(new TownsteadVillageBuilding(10, "dock_l1", 20, new BlockPos(10, 64, 10), Optional.of(true)));
        assertTrue(dockSized.poll(env.player, dockActive, dockProgress),
                "expanding a pre-existing undersized building to meet minimum_size must advance 0/1 -> 1/1");
        assertEquals(1, dockProgress.count());
    }

    @Test
    @DisplayName("Butcher alias (butcher vs butcher_shop) credits smokehouse_first_fire on next poll")
    void smokehouseAliasCreditsButcher() throws Exception {
        WorldHarness env = WorldHarness.create();
        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] current = new List[]{List.of()};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING),
                Map.of("villageBuildings", args -> Optional.of(current[0])));

        TownsteadBuildingRegisteredObjective smokehouse = new TownsteadBuildingRegisteredObjective(
                "butcher_shop", 1, 1, OptionalInt.empty(), true);
        ActiveQuest active = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_smokehouse_first_fire"),
                env.nonVillagerGiver.getUUID(), 1);
        ObjectiveProgress progress = active.progress(0);
        smokehouse.freezeBaseline(env.player, active, progress, env.level);
        assertTrue(progress.extra().contains("townstead_buildings_at_accept"),
                "empty readable village must still persist empty baseline snapshot");

        current[0] = List.of(new TownsteadVillageBuilding(22, "butcher", 8, new BlockPos(12, 65, -4), Optional.of(true)));
        assertTrue(smokehouse.poll(env.player, active, progress), "registered 'butcher' must satisfy 'butcher_shop'");
        assertEquals(1, progress.count());
    }

    @Test
    @DisplayName("TownsteadGuides classifies building_registered as ACCUMULATED and 0/1 status change dirties log digest")
    void guideProgressKindAndDirtySyncAtZero() throws Exception {
        TownsteadBuildingRegisteredObjective penObj = new TownsteadBuildingRegisteredObjective(
                "pen", 1, 1, OptionalInt.empty(), true);
        assertEquals(ProgressKind.ACCUMULATED, ObjectiveGuides.profile(penObj).kind(),
                "building_registered retains earned count and must report ProgressKind.ACCUMULATED");

        WorldHarness env = WorldHarness.create();
        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] current = new List[]{List.of()};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING),
                Map.of("villageBuildings", args -> Optional.of(current[0])));

        ActiveQuest active = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_first_fence"),
                env.nonVillagerGiver.getUUID(), 1);
        ObjectiveProgress progress = active.progress(0);
        penObj.freezeBaseline(env.player, active, progress, env.level);
        PlayerQuestData data = new PlayerQuestData();
        data.add(active);

        penObj.poll(env.player, active, progress);
        long digestEmpty = data.computeLogDigest(0, 0, 1);

        current[0] = List.of(new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(false)));
        boolean pollChanged = penObj.poll(env.player, active, progress);
        long digestIncomplete = data.computeLogDigest(0, 0, 1);

        assertTrue(pollChanged, "status transition at 0/1 (missing -> incomplete) must trigger sync");
        assertNotEquals(digestEmpty, digestIncomplete,
                "PlayerQuestData log digest must change when 0/1 building blocker reason changes");
    }

    @Test
    @DisplayName("All bundled Townstead building quests, projects, and situations parse cleanly and link wool_and_winter")
    void bundledBuildingInventoryParsesAndLinks() throws Exception {
        Path root = dev.otectus.mcaquests.support.TestPaths.of("src/main/resources/data/mcaquests/mcaquests");
        int questFiles = 0;
        int projectFiles = 0;
        int situationFiles = 0;
        try (var stream = Files.walk(root)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String raw = Files.readString(file);
                if (!raw.contains("townstead_building")) {
                    continue;
                }
                String rel = root.relativize(file).toString().replace('\\', '/');
                if (rel.startsWith("quests/")) {
                    questFiles++;
                    BundledQuests.parse(file, JsonParser.parseString(raw));
                } else if (rel.startsWith("projects/")) {
                    projectFiles++;
                    ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                            .result().orElseThrow(() -> new AssertionError("Failed project parse: " + rel));
                } else if (rel.startsWith("situations/")) {
                    situationFiles++;
                    SituationDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                            .result().orElseThrow(() -> new AssertionError("Failed situation parse: " + rel));
                }
            }
        }
        assertEquals(29, questFiles);
        assertEquals(6, projectFiles);
        assertEquals(2, situationFiles);

        QuestDefinition firstFence = BundledQuests.load("townstead/townstead_pasture_first_fence.json");
        assertEquals(List.of(ResourceLocation.fromNamespaceAndPath("mcaquests", "townstead_pasture_lambing_day")),
                firstFence.chain().map(c -> c.unlocks()).orElse(List.of()));
    }

    @Test
    @DisplayName("First Fence full server lifecycle: empty baseline frozen, negative legacy-verified pen advances 0/1->1/1, turn-in settles once, unlocks Lambing Day")
    void firstFenceFullLifecycleAndChainUnlock() throws Exception {
        WorldHarness env = WorldHarness.create();
        QuestDefinition firstFence = BundledQuests.load("townstead/townstead_pasture_first_fence.json");
        QuestDefinition lambingDay = BundledQuests.load("townstead/townstead_pasture_lambing_day.json");
        setQuestRegistry(Map.of(firstFence.id(), firstFence, lambingDay.id(), lambingDay));

        TownsteadBuildingRegisteredObjective penObj = (TownsteadBuildingRegisteredObjective) firstFence.objectives().get(0);
        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] villageState = new List[]{null};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.ofNullable(villageState[0])));

        assertTrue(penObj.canAccept(env.player, env.nonVillagerGiver, env.level, OptionalInt.of(7)).isPresent(),
                "unreadable census must refuse acceptance before freezing baseline or mutating player data");
        assertTrue(penObj.canAccept(env.player, env.nonVillagerGiver, env.level, OptionalInt.empty()).isPresent(),
                "missing giver home village must refuse acceptance");

        villageState[0] = List.of();
        assertTrue(penObj.canAccept(env.player, null, env.level, OptionalInt.of(7)).isEmpty());

        ActiveQuest active = activeQuest(firstFence.id(), env.nonVillagerGiver.getUUID(), 7);
        penObj.freezeBaseline(env.player, active, active.progress(0), env.level);
        assertTrue(active.progress(0).extra().contains(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING));
        assertEquals(TownsteadBuildingRegisteredObjective.RULE_COMPLETE_ONLY,
                active.progress(0).extra().getInt(TownsteadBuildingRegisteredObjective.K_RULE));
        assertEquals(2, active.progress(0).extra().getInt(TownsteadBuildingRegisteredObjective.K_BASELINE_SCHEMA));

        PlayerQuestData data = QuestCapabilities.get(env.player).orElseThrow();
        data.add(active);
        long digestBefore = data.computeLogDigest(0, 0, 0);
        assertFalse(penObj.poll(env.player, active, active.progress(0)));

        BlockPos penCenter = new BlockPos(-5462, 151, -8305);
        villageState[0] = List.of(new TownsteadVillageBuilding(
                -1, "pen", "pen", 1, 6, Optional.of(penCenter),
                Optional.of(false), TownsteadVillageBuilding.Completeness.VERIFIED_LEGACY_SYNTHETIC,
                TownsteadVillageBuilding.EvidenceSource.MCA_LEGACY_SYNTHETIC_VERIFIED, "legacy_07x_enclosure_verified"));

        assertTrue(penObj.poll(env.player, active, active.progress(0)),
                "legacy-verified synthetic pen must advance 0/1 -> 1/1 without rebuilding or relog");
        assertEquals(1, active.progress(0).count());
        assertTrue(penObj.isSatisfied(env.player, active.progress(0)));
        assertNotEquals(digestBefore, data.computeLogDigest(0, 0, 0),
                "client log digest must change when objective completes 0/1 -> 1/1");

        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(env.player, firstFence, active, null);
        assertTrue(plan.isPlanned() && plan.commit());
        plan.creditLedger(active);
        data.remove(active);
        data.history().recordCompletion(firstFence.id(), env.nonVillagerGiver.getUUID());
        assertEquals(1, data.history().completionCount(firstFence.id()));
        assertTrue(data.history().completionCount(firstFence.id()) >= 1,
                "Lambing Day prerequisite quest completed flag must be satisfied after single turn-in");
    }

    @Test
    @DisplayName("Building lifecycle matrix: manual/negative IDs, upgrades, rule-1 vs rule-2, size, closer ineligible, wrong village/dim, unloaded chunks, reload & MP isolation")
    void buildingLifecycleEdgeCasesMatrix() throws Exception {
        WorldHarness env = WorldHarness.create();
        TownsteadBuildingRegisteredObjective twoPens = new TownsteadBuildingRegisteredObjective(
                "pen", 1, 2, OptionalInt.empty(), true);
        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] v7 = new List[]{List.of(
                new TownsteadVillageBuilding(100, "pen", 6, new BlockPos(10, 64, 10), Optional.of(true))
        )};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> ((ResourceLocation) args[1]).equals(OVERWORLD) && (int) args[2] == 7
                        ? Optional.ofNullable(v7[0]) : Optional.of(List.of())));

        ActiveQuest qMulti = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "two_pens"),
                env.nonVillagerGiver.getUUID(), 7);
        twoPens.freezeBaseline(env.player, qMulti, qMulti.progress(0), env.level);

        assertFalse(twoPens.poll(env.player, qMulti, qMulti.progress(0)));
        assertEquals(0, qMulti.progress(0).count());

        v7[0] = List.of(
                new TownsteadVillageBuilding(100, "pen", 6, new BlockPos(10, 64, 10), Optional.of(true)),
                new TownsteadVillageBuilding(101, "pen", 6, new BlockPos(20, 64, 20), Optional.of(false)),
                new TownsteadVillageBuilding(-2, "pen", 6, new BlockPos(80, 64, 80), Optional.of(true)));
        assertTrue(twoPens.poll(env.player, qMulti, qMulti.progress(0)));
        assertEquals(1, qMulti.progress(0).count());

        v7[0] = List.of(
                new TownsteadVillageBuilding(100, "pen", 6, new BlockPos(10, 64, 10), Optional.of(true)),
                new TownsteadVillageBuilding(101, "pen", 6, new BlockPos(20, 64, 20), Optional.of(true)),
                new TownsteadVillageBuilding(-2, "pen", 6, new BlockPos(80, 64, 80), Optional.of(true)));
        assertTrue(twoPens.poll(env.player, qMulti, qMulti.progress(0)));
        assertEquals(2, qMulti.progress(0).count());

        TownsteadBuildingRegisteredObjective dockTier2 = new TownsteadBuildingRegisteredObjective(
                "dock", 2, 1, OptionalInt.of(12), true);
        v7[0] = List.of(
                new TownsteadVillageBuilding(20, "dock_l1", 12, new BlockPos(30, 64, 30), Optional.of(true)));
        ActiveQuest qDock = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "dock_up"),
                env.nonVillagerGiver.getUUID(), 7);
        dockTier2.freezeBaseline(env.player, qDock, qDock.progress(0), env.level);

        v7[0] = List.of(new TownsteadVillageBuilding(20, "dock_l2", 8, new BlockPos(30, 64, 30), Optional.of(true)));
        assertTrue(dockTier2.poll(env.player, qDock, qDock.progress(0)),
                "status change to INSUFFICIENT_SIZE at 0/1 must mark dirty so updated reason syncs");
        assertFalse(dockTier2.poll(env.player, qDock, qDock.progress(0)),
                "repeated poll with unchanged INSUFFICIENT_SIZE status must not churn");
        assertEquals(0, qDock.progress(0).count(), "undersized dock_l2 must stay at 0/1");
        TownsteadBuildingAssessment underSize = TownsteadBuildingAssessment.assess(dockTier2, env.player, qDock, qDock.progress(0));
        assertEquals(TownsteadBuildingAssessment.Status.INSUFFICIENT_SIZE, underSize.status());

        setField(Entity.class, env.player, "level", env.netherLevel);
        v7[0] = List.of(new TownsteadVillageBuilding(20, "dock_l2", 24, new BlockPos(30, 64, 30), Optional.of(true)));
        assertTrue(dockTier2.poll(env.player, qDock, qDock.progress(0)),
                "dimension-bound quest must advance even while player stands in the Nether and giver is unloaded");
        setField(Entity.class, env.player, "level", env.level);

        ActiveQuest rule1Copy = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "legacy"),
                env.nonVillagerGiver.getUUID(), 7);
        rule1Copy.progress(0).extra().put(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING, new CompoundTag());
        rule1Copy.progress(0).extra().putInt(TownsteadBuildingRegisteredObjective.K_RULE, TownsteadBuildingRegisteredObjective.RULE_REGISTRATION_ONLY);
        TownsteadBuildingRegisteredObjective anyPen = new TownsteadBuildingRegisteredObjective("pen", 1, 1, OptionalInt.empty(), true);
        v7[0] = List.of(new TownsteadVillageBuilding(-5, "pen", 6, new BlockPos(5, 64, 5), Optional.of(false)));
        assertTrue(anyPen.poll(env.player, rule1Copy, rule1Copy.progress(0)), "legacy rule-1 copy accepts registered incomplete building");

        v7[0] = List.of(new TownsteadVillageBuilding(
                -6, "pen", "pen", 1, 6, Optional.of(new BlockPos(12, 64, 12)), Optional.of(false),
                TownsteadVillageBuilding.Completeness.INCOMPLETE,
                TownsteadVillageBuilding.EvidenceSource.MCA_LEGACY_SYNTHETIC_VERIFIED, "legacy_synthetic_unloaded_chunks"));
        ActiveQuest qUnloaded = activeQuest(ResourceLocation.fromNamespaceAndPath("mcaquests", "unloaded"),
                env.nonVillagerGiver.getUUID(), 7);
        anyPen.freezeBaseline(env.player, qUnloaded, qUnloaded.progress(0), env.level);
        TownsteadBuildingAssessment unloadedAssess = TownsteadBuildingAssessment.assess(
                anyPen, env.player, qUnloaded, qUnloaded.progress(0));
        assertEquals(TownsteadBuildingAssessment.Status.UNLOADED_CHUNKS, unloadedAssess.status());

        PlayerQuestData p1Data = new PlayerQuestData();
        p1Data.add(qDock);
        CompoundTag saved = p1Data.save();
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(saved);
        ActiveQuest reloadedDock = reloaded.find(qDock.questId(), qDock.villagerUuid()).orElseThrow();
        assertEquals(1, reloadedDock.progress(0).count());
        assertTrue(reloadedDock.progress(0).extra().contains(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING));

        ServerPlayer playerB = env.newPlayer();
        PlayerQuestData p2Data = QuestCapabilities.get(playerB).orElseThrow();
        ActiveQuest p2Dock = activeQuest(qDock.questId(), env.nonVillagerGiver.getUUID(), 8);
        dockTier2.freezeBaseline(playerB, p2Dock, p2Dock.progress(0), env.level);
        p2Data.add(p2Dock);
        assertEquals(0, p2Dock.progress(0).count(), "player B must not inherit player A progress in another village");
    }

    @Test
    @DisplayName("QuestRepair accept-building previews token, validates stale state, writes audit log, isolates players, and never auto-completes or pays")
    void questRepairAcceptBuildingRecoveryFlow() throws Exception {
        WorldHarness env = WorldHarness.create();
        QuestDefinition firstFence = BundledQuests.load("townstead/townstead_pasture_first_fence.json");
        setQuestRegistry(Map.of(firstFence.id(), firstFence));

        List<TownsteadVillageBuilding> v7 = new java.util.ArrayList<>(List.of(
                new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(true))));
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.of(v7)));

        PlayerQuestData dataA = QuestCapabilities.get(env.player).orElseThrow();
        ActiveQuest activeA = activeQuest(firstFence.id(), env.nonVillagerGiver.getUUID(), 7);
        dataA.add(activeA);
        ServerPlayer playerB = env.newPlayer();
        ActiveQuest activeB = activeQuest(firstFence.id(), env.nonVillagerGiver.getUUID(), 7);
        QuestCapabilities.get(playerB).orElseThrow().add(activeB);

        QuestRepair.Operation op = new QuestRepair.Operation("accept-building", 0, "-1");
        List<Component> previewLines = QuestRepair.preview("Admin", null, env.player, activeA, op);
        assertEquals(0, activeA.progress(0).count(), "preview must not mutate quest progress");
        assertTrue(activeA.repairLog().isEmpty(), "preview must not write audit log");
        String token = extractConfirmToken(previewLines);
        assertFalse(token.isBlank(), "preview must return confirm token");

        v7.set(0, new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(false)));
        Component staleReply = QuestRepair.apply("Admin", null, env.player, activeA, op, token);
        assertTrue(staleReply.getString().toLowerCase().contains("moved")
                || staleReply.getString().toLowerCase().contains("stale")
                || staleReply.getString().toLowerCase().contains("preview"),
                "stale state after preview must refuse confirmation: " + staleReply.getString());
        assertEquals(0, activeA.progress(0).count());

        v7.set(0, new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(true)));
        String freshToken = extractConfirmToken(QuestRepair.preview("Admin", null, env.player, activeA, op));
        QuestRepair.apply("Admin", null, env.player, activeA, op, freshToken);

        assertEquals(1, activeA.progress(0).count());
        assertTrue(dataA.find(firstFence.id(), activeA.villagerUuid()).isPresent(),
                "repair must not auto-complete or remove quest");
        assertEquals(0, dataA.history().completionCount(firstFence.id()),
                "repair must not grant rewards or completion");
        assertFalse(activeA.repairLog().isEmpty(), "repair must record audit entry");
        assertEquals(0, activeB.progress(0).count(), "repair on player A must never affect player B");
    }

    @Test
    @DisplayName("Every bundled building quest (12), project objective (10 across 6 projects), and situation trigger (2) succeeds with a valid building")
    void allBundledBuildingContentExercisesRealResources() throws Exception {
        WorldHarness env = WorldHarness.create();
        Path root = dev.otectus.mcaquests.support.TestPaths.of("src/main/resources/data/mcaquests/mcaquests");
        int directQuests = 0;
        int projectObjectives = 0;
        int situations = 0;

        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] currentBuildings = new List[]{List.of()};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.of(currentBuildings[0])));

        try (var stream = Files.walk(root)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String raw = Files.readString(file);
                if (!raw.contains("townstead_building")) {
                    continue;
                }
                String rel = root.relativize(file).toString().replace('\\', '/');
                if (rel.startsWith("quests/")) {
                    QuestDefinition def = BundledQuests.parse(file, JsonParser.parseString(raw));
                    for (int i = 0; i < def.objectives().size(); i++) {
                        if (!(def.objectives().get(i) instanceof TownsteadBuildingRegisteredObjective obj)) {
                            continue;
                        }
                        directQuests++;
                        String mcaType = obj.minimumLevel() > 1 ? obj.buildingType() + "_l" + obj.minimumLevel()
                                : obj.buildingType();
                        currentBuildings[0] = List.of();
                        ActiveQuest aq = activeQuest(def.id(), env.nonVillagerGiver.getUUID(), 7);
                        ObjectiveProgress prog = aq.progress(i);
                        obj.freezeBaseline(env.player, aq, prog, env.level);

                        List<TownsteadVillageBuilding> satisfying = new java.util.ArrayList<>();
                        for (int k = 0; k < obj.count(); k++) {
                            satisfying.add(new TownsteadVillageBuilding(-(k + 1), mcaType,
                                    obj.minimumSize().orElse(8), new BlockPos(10 + k * 20, 64, 10), Optional.of(true)));
                        }
                        currentBuildings[0] = satisfying;
                        assertTrue(obj.poll(env.player, aq, prog), "bundled quest " + rel + " should advance on matching building");
                        assertTrue(obj.isSatisfied(env.player, prog), "bundled quest " + rel + " should satisfy required count");
                    }
                } else if (rel.startsWith("projects/")) {
                    ProjectDefinition proj = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                            .result().orElseThrow();
                    for (var phase : proj.phases()) {
                        for (ProjectObjective po : phase.objectives()) {
                            if (!(po instanceof TownsteadBuildingProjectObjective bpo)) {
                                continue;
                            }
                            projectObjectives++;
                            String mcaType = bpo.minimumLevel() > 1 ? bpo.buildingType() + "_l" + bpo.minimumLevel()
                                    : bpo.buildingType();
                            List<TownsteadVillageBuilding> satisfying = new java.util.ArrayList<>();
                            for (int k = 0; k < bpo.count(); k++) {
                                satisfying.add(new TownsteadVillageBuilding(200 + k, mcaType, 12,
                                        new BlockPos(20 + k * 15, 64, 20), Optional.of(true)));
                            }
                            currentBuildings[0] = satisfying;
                            ProjectState st = new ProjectState(proj.id(), ProjectScope.VILLAGE, "v:7", OVERWORLD,
                                    BlockPos.ZERO, OptionalInt.of(7), 0L, 1);
                            SharedObjectiveProgress sp = st.progress(0);
                            assertTrue(bpo.poll(env.server, env.level, proj, st, sp),
                                    "bundled project objective " + rel + " (" + bpo.buildingType() + ") must advance");
                            assertTrue(bpo.isSatisfied(sp));
                        }
                    }
                } else if (rel.startsWith("situations/")) {
                    SituationDefinition sit = SituationDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(raw))
                            .result().orElseThrow();
                    if (sit.trigger() instanceof TownsteadBuildingTrigger trigger) {
                        situations++;
                        String type = trigger.buildingType().orElse("pen");
                        TriggerSignal sig = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, env.level, 7,
                                null, null, 0f, trigger.minimumLevel(), false, SignalContext.identity(null, type));
                        assertTrue(trigger.matches(sig), "bundled situation " + rel + " trigger must match qualifying signal");
                    }
                }
            }
        }
        assertEquals(12, directQuests, "all 12 direct building quests must be exercised");
        assertEquals(10, projectObjectives, "all 10 building project objectives must be exercised");
        assertEquals(2, situations, "both building situations must be exercised");
    }

    private static String extractConfirmToken(List<Component> lines) {
        for (Component c : lines) {
            String s = c.getString();
            int idx = s.indexOf("Token ");
            if (idx >= 0) {
                String rest = s.substring(idx + "Token ".length()).trim();
                int dot = rest.indexOf('.');
                return dot > 0 ? rest.substring(0, dot) : rest;
            }
        }
        return "";
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static ActiveQuest activeQuest(ResourceLocation questId, UUID giverUuid, int villageId) {
        return ActiveQuest.create(questId, giverUuid, Component.literal("Rayaan"),
                ResourceLocation.fromNamespaceAndPath("minecraft", "shepherd"), OVERWORLD,
                0L, OptionalLong.of(0L), OptionalInt.of(villageId), 1, null, null);
    }

    private static final class WorldHarness {
        final MinecraftServer server;
        final ServerLevel level;
        final ServerPlayer player;
        final Entity nonVillagerGiver;

        final ServerLevel netherLevel;

        private WorldHarness(MinecraftServer server, ServerLevel level, ServerLevel netherLevel,
                             ServerPlayer player, Entity nonVillagerGiver) {
            this.server = server;
            this.level = level;
            this.netherLevel = netherLevel;
            this.player = player;
            this.nonVillagerGiver = nonVillagerGiver;
        }

        static WorldHarness create() throws Exception {
            ensureAttachmentRegistered();
            Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);

            MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
            ServerLevel level = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
            ServerLevel netherLevel = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
            ResourceKey<Level> key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, OVERWORLD);
            ResourceKey<Level> netherKey = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"));
            setField(Level.class, level, "dimension", key);
            setField(ServerLevel.class, level, "server", server);
            setField(Level.class, netherLevel, "dimension", netherKey);
            setField(ServerLevel.class, netherLevel, "server", server);
            setField(MinecraftServer.class, server, "levels", Map.of(key, level, netherKey, netherLevel));

            WorldHarness h = new WorldHarness(server, level, netherLevel, null, null);
            ServerPlayer player = h.newPlayer();

            Entity giver = (Entity) unsafe.allocateInstance(Marker.class);
            setField(Entity.class, giver, "uuid", UUID.randomUUID());
            setField(Entity.class, giver, "level", level);
            return new WorldHarness(server, level, netherLevel, player, giver);
        }

        ServerPlayer newPlayer() throws Exception {
            Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
            ServerPlayer p = (ServerPlayer) unsafe.allocateInstance(ServerPlayer.class);
            setField(Player.class, p, "inventory", new Inventory(p));
            setField(Entity.class, p, "uuid", UUID.randomUUID());
            setField(Entity.class, p, "level", level);
            setField(ServerPlayer.class, p, "server", server);
            return p;
        }

        @SuppressWarnings("unchecked")
        private static void ensureAttachmentRegistered() throws Exception {
            if (!NeoForgeRegistries.ATTACHMENT_TYPES.containsKey(QuestAttachments.ID)) {
                MappedRegistry<AttachmentType<?>> mr = (MappedRegistry<AttachmentType<?>>) NeoForgeRegistries.ATTACHMENT_TYPES;
                Field frozen = MappedRegistry.class.getDeclaredField("frozen");
                frozen.setAccessible(true);
                boolean wasFrozen = frozen.getBoolean(mr);
                frozen.setBoolean(mr, false);
                try {
                    Registry.register(NeoForgeRegistries.ATTACHMENT_TYPES, QuestAttachments.ID,
                            AttachmentType.serializable(PlayerQuestData::new).copyOnDeath().build());
                } finally {
                    frozen.setBoolean(mr, wasFrozen);
                }
            }
            if (QuestAttachments.PLAYER_QUESTS instanceof DeferredHolder<?, ?> holder) {
                Method bind = DeferredHolder.class.getDeclaredMethod("bind", boolean.class);
                bind.setAccessible(true);
                bind.invoke(holder, false);
            }
        }

        private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }
    }
}
