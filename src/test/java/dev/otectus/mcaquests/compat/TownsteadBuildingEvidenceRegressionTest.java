package dev.otectus.mcaquests.compat;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.project.ProjectScope;
import dev.otectus.mcaquests.project.objective.TownsteadBuildingProjectObjective;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective;
import dev.otectus.mcaquests.quest.situation.SignalContext;
import dev.otectus.mcaquests.quest.situation.SituationSignalType;
import dev.otectus.mcaquests.quest.situation.TriggerSignal;
import dev.otectus.mcaquests.quest.situation.trigger.TownsteadBuildingTrigger;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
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
 * Step-1 regression tests for building evidence resolution, canonical alias/tier matching,
 * Townstead 0.7.6 blocks2 NBT vs BlockPos.CODEC, negative synthetic IDs, and unified evaluation.
 */
class TownsteadBuildingEvidenceRegressionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    @Test
    @DisplayName("Townstead 0.7.6 blocks2 compound tags fail BlockPos.CODEC while 0.8.1 int-arrays decode, and 8-cap starves single-material docks")
    void syntheticBlocks2CompoundVsCodecAndEightPositionCap() {
        List<BlockPos> penPositions = List.of(
                new BlockPos(-5462, 151, -8305),
                new BlockPos(-5461, 151, -8305),
                new BlockPos(-5460, 151, -8305),
                new BlockPos(-5462, 151, -8304),
                new BlockPos(-5462, 151, -8303),
                new BlockPos(-5462, 151, -8302)
        );

        // Townstead 0.7.6 EnclosureBuildingSync / DockBuildingSync format: CompoundTag{x,y,z}
        ListTag legacy076List = new ListTag();
        for (BlockPos pos : penPositions) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("x", pos.getX());
            entry.putInt("y", pos.getY());
            entry.putInt("z", pos.getZ());
            legacy076List.add(entry);
        }

        // Townstead 0.8.1 McaBuildingNbt format: IntArrayTag [x, y, z]
        ListTag modern081List = new ListTag();
        for (BlockPos pos : penPositions) {
            modern081List.add(new IntArrayTag(new int[]{pos.getX(), pos.getY(), pos.getZ()}));
        }

        int compoundDecoded = 0;
        for (int i = 0; i < legacy076List.size(); i++) {
            if (BlockPos.CODEC.parse(NbtOps.INSTANCE, legacy076List.get(i)).result().isPresent()) {
                compoundDecoded++;
            }
        }
        int intArrayDecoded = 0;
        for (int i = 0; i < modern081List.size(); i++) {
            if (BlockPos.CODEC.parse(NbtOps.INSTANCE, modern081List.get(i)).result().isPresent()) {
                intArrayDecoded++;
            }
        }

        assertEquals(0, compoundDecoded, "Real BlockPos.CODEC rejects all 6 Townstead 0.7.6 {x,y,z} compounds");
        assertEquals(6, intArrayDecoded, "Real BlockPos.CODEC accepts all 6 [I; x, y, z] int-arrays");

        // Even with a compound reader, 0.7.6 DockBuildingSync caps each block ID to 8 positions:
        // a single-material dock_l2 (requires 24) / dock_l3 (requires 48) is undercounted to 8.
        int cappedSingleMaterialDock = Math.min(8, 28);
        assertEquals(8, cappedSingleMaterialDock);
        assertTrue(cappedSingleMaterialDock < 24, "8-position per-ID cap falls short of dock_l2 minimum (24)");
    }

    @Test
    @DisplayName("TownsteadVillageBuilding applies canonical aliases to both sides while preserving explicit tiers and custom ids")
    void aliasAndExplicitTierMatching() {
        BlockPos center = new BlockPos(10, 64, 10);

        TownsteadVillageBuilding butcher = new TownsteadVillageBuilding(1, "butcher", 6, center, Optional.of(true));
        assertTrue(butcher.matches("butcher_shop"), "butcher must match butcher_shop");
        assertTrue(butcher.matches("butchershop"), "butcher must match butchershop");
        assertTrue(butcher.matches("butcher"), "butcher must match butcher");
        assertFalse(butcher.matches("dock"), "unrelated building must not match");

        TownsteadVillageBuilding butcherShop = new TownsteadVillageBuilding(2, "butcher_shop", 6, center, Optional.of(true));
        assertTrue(butcherShop.matches("butcher"), "butcher_shop must match butcher");

        TownsteadVillageBuilding butcherTier2 = new TownsteadVillageBuilding(3, "butcher_l2", 8, center, Optional.of(true));
        assertTrue(butcherTier2.matches("butcher_shop"), "untiered selector matches any tier in family");
        assertTrue(butcherTier2.matches("butcher_shop_l2"), "tier-qualified alias must match same tier");
        assertFalse(butcherTier2.matches("butcher_l1"), "explicit tier _l1 must not match _l2");
        assertFalse(butcherTier2.matches("butcher_shop_l1"), "explicit alias tier _l1 must not match _l2");

        TownsteadVillageBuilding dockTier2 = new TownsteadVillageBuilding(4, "dock_l2", 24, center, Optional.of(true));
        assertTrue(dockTier2.matches("dock"));
        assertTrue(dockTier2.matches("dock_l2"));
        assertFalse(dockTier2.matches("dock_l1"), "dock_l2 must not match explicit dock_l1 selector");
        assertFalse(dockTier2.matches("dock_l3"), "dock_l2 must not match explicit dock_l3 selector");

        TownsteadVillageBuilding fisher = new TownsteadVillageBuilding(5, "fishermans_hut", 8, center, Optional.of(true));
        assertTrue(fisher.matches("fisherman_hut"));

        TownsteadVillageBuilding custom = new TownsteadVillageBuilding(6, "thirdparty:windmill_l2", 12, center, Optional.of(true));
        assertTrue(custom.matches("thirdparty:windmill"));
        assertTrue(custom.matches("thirdparty:windmill_l2"));
        assertFalse(custom.matches("thirdparty:windmill_l1"));
        assertFalse(custom.matches("pen"));
    }

    @Test
    @DisplayName("Valid negative synthetic building IDs stay distinct and never collapse")
    void negativeSyntheticIdsArePreserved() {
        TownsteadVillageBuilding first = new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(false));
        TownsteadVillageBuilding second = new TownsteadVillageBuilding(-2, "pen", 6, new BlockPos(-5400, 151, -8300), Optional.of(false));
        assertEquals(-1, first.id());
        assertEquals(-2, second.id());
        assertNotEquals(first.id(), second.id());
    }

    @Test
    @DisplayName("TownsteadEvaluation.buildingsIn uses the unified dimension-scoped evaluation instead of bypassing api.v1")
    void buildingsInDelegatesToUnifiedEvaluation() throws Exception {
        ServerLevel level = mockLevel(new ResourceLocation("minecraft", "overworld"));
        List<TownsteadVillageBuilding> apiBuildings = List.of(
                new TownsteadVillageBuilding(-1, "pen", 6, new BlockPos(-5462, 151, -8305), Optional.of(true)),
                new TownsteadVillageBuilding(10, "butcher", 8, new BlockPos(-5440, 151, -8290), Optional.of(true))
        );
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> {
                    ResourceLocation dim = (ResourceLocation) args[1];
                    int villageId = (int) args[2];
                    if (new ResourceLocation("minecraft", "overworld").equals(dim) && villageId == 7) {
                        return Optional.of(apiBuildings);
                    }
                    return Optional.empty();
                }
        ));

        TownsteadEvaluation eval = new TownsteadEvaluation();
        List<TownsteadVillageBuilding> direct = eval.buildingsIn(level, 7);
        List<TownsteadVillageBuilding> scoped = eval.villageBuildings(level.getServer(),
                new ResourceLocation("minecraft", "overworld"), 7).orElse(List.of());
        assertEquals(2, scoped.size());
        assertEquals(2, direct.size(), "buildingsIn must share the unified villageBuildings evaluation");
        assertEquals(Optional.of(true), direct.get(0).complete());
    }

    @Test
    @DisplayName("TownsteadEvaluation keeps missing-center, unreadable, empty, and negative synthetic IDs distinct")
    void evaluationSeparatesMissingCenterUnreadableAndEmpty() throws Exception {
        ResourceLocation overworld = new ResourceLocation("minecraft", "overworld");
        ServerLevel level = mockLevel(overworld);

        TownsteadVillageBuilding noCenter = new TownsteadVillageBuilding(-1, "pen", 6, null, Optional.of(true));
        TownsteadVillageBuilding noCenter2 = new TownsteadVillageBuilding(-2, "pen", 6, null, Optional.of(true));
        assertFalse(noCenter.hasCenter());
        assertTrue(noCenter.centerOpt().isEmpty(), "missing center must never become BlockPos.ZERO");
        assertNotEquals(noCenter.id(), noCenter2.id(), "negative synthetic IDs must stay distinct");

        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.empty()
        ));
        TownsteadEvaluation.VillageBuildingReport unreadable = new TownsteadEvaluation().evaluateVillageBuildings(level, 7);
        assertFalse(unreadable.readable(), "unreadable census must never be flattened to empty");

        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.of(List.of())
        ));
        TownsteadEvaluation.VillageBuildingReport genuinelyEmpty = new TownsteadEvaluation().evaluateVillageBuildings(level, 7);
        assertTrue(genuinelyEmpty.readable());
        assertTrue(genuinelyEmpty.buildings().isEmpty());
    }

    @Test
    @DisplayName("Canonical aliases (butcher/butcher_shop) work across objectives, anchors, projects, and triggers while preserving explicit tiers")
    void aliasesWorkAcrossBuildingSurfacesWithoutBlurringTiers() throws Exception {
        ResourceLocation overworld = new ResourceLocation("minecraft", "overworld");
        StubWorld world = StubWorld.create(overworld);
        BlockPos butcherPos = new BlockPos(-5440, 151, -8290);

        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.of(List.of(
                        new TownsteadVillageBuilding(10, "butcher", 8, butcherPos, Optional.of(true)),
                        new TownsteadVillageBuilding(11, "dock_l2", 24, new BlockPos(-5410, 64, -8280), Optional.of(true)),
                        new TownsteadVillageBuilding(12, "thirdparty:windmill_l2", 12, new BlockPos(-5420, 70, -8270), Optional.of(true))
                ))
        ));

        QuestDefinition smokehouse = BundledQuests.load("townstead/townstead_smokehouse_first_fire.json");
        TownsteadBuildingRegisteredObjective obj = (TownsteadBuildingRegisteredObjective) smokehouse.objectives().get(0);
        ActiveQuest active = ActiveQuest.create(smokehouse.id(), UUID.randomUUID(), Component.literal("Bram"),
                new ResourceLocation("minecraft", "butcher"), overworld, 0L, OptionalLong.of(0L),
                OptionalInt.of(7), 1, null, null);
        ObjectiveProgress objProgress = active.progress(0);
        obj.freezeBaseline(world.player, active, objProgress, world.level);
        assertFalse(obj.poll(world.player, active, objProgress));
        // Now clear baseline to simulate a post-accept butcher registration
        objProgress.extra().remove(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING);
        // Simulate empty baseline snapshot at accept
        objProgress.extra().put(TownsteadBuildingRegisteredObjective.K_PRE_EXISTING, new CompoundTag());
        assertTrue(obj.poll(world.player, active, objProgress),
                "butcher registration must credit butcher_shop objective via canonical alias");
        assertEquals(1, objProgress.count());

        TownsteadBuildingProjectObjective projectObj = new TownsteadBuildingProjectObjective("butcher_shop", 1, 1);
        ProjectState projectState = new ProjectState(new ResourceLocation("mcaquests", "test_proj"), ProjectScope.VILLAGE,
                "v:7", overworld, BlockPos.ZERO, OptionalInt.of(7), 0L, 1);
        SharedObjectiveProgress sharedProgress = projectState.progress(0);
        assertTrue(projectObj.poll(world.server, world.level, null, projectState, sharedProgress),
                "project objective butcher_shop must count MCA type butcher");
        assertEquals(1, sharedProgress.count());

        LocationAnchor butcherAnchor = LocationAnchor.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"anchor\":\"townstead_building\",\"building_type\":\"butcher_shop\",\"minimum_level\":1}"))
                .result().orElseThrow();
        LocationAnchor.Binding anchorBinding = butcherAnchor.binding(world.player, active);
        assertEquals(LocationAnchor.Binding.Status.BOUND, anchorBinding.status());
        assertEquals(Optional.of(butcherPos), anchorBinding.location().map(l -> l.pos()));

        TownsteadBuildingTrigger butcherTrigger = new TownsteadBuildingTrigger(Optional.of("butcher_shop"), 1);
        TriggerSignal butcherSignal = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, world.level, 7,
                null, null, 0f, 1, false, SignalContext.identity(null, "butcher"));
        assertTrue(butcherTrigger.matches(butcherSignal),
                "building situation trigger butcher_shop must match MCA type butcher");

        TownsteadBuildingTrigger dockTier1Only = new TownsteadBuildingTrigger(Optional.of("dock_l1"), 1);
        TriggerSignal dockTier2Signal = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, world.level, 7,
                null, null, 0f, 2, false, SignalContext.identity(null, "dock_l2"));
        assertFalse(dockTier1Only.matches(dockTier2Signal),
                "explicit dock_l1 trigger selector must not match dock_l2");

        TownsteadBuildingTrigger customWrongNs = new TownsteadBuildingTrigger(Optional.of("other:windmill"), 1);
        TriggerSignal customRightNs = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, world.level, 7,
                null, null, 0f, 2, false, SignalContext.identity(null, "thirdparty:windmill_l2"));
        assertFalse(customWrongNs.matches(customRightNs),
                "unrelated namespaced custom ids must remain distinct");
    }

    @Test
    @DisplayName("LegacySyntheticBuildingVerifier verifies live enclosures/docks and rejects broken, suppressed, stale, ambiguous, or unloaded ones")
    void legacyVerifierCoversValidAndFailureCases(@TempDir Path tempDir) throws Exception {
        Path goodClasses = compileLegacyTownsteadStubs(tempDir.resolve("good"), true);
        ResourceLocation overworld = new ResourceLocation("minecraft", "overworld");
        StubWorld world = StubWorld.create(overworld);

        BoundingBox penBox = new BoundingBox(-5465, 150, -8308, -5459, 153, -8302);
        BlockPos penCenter = penBox.getCenter();
        long[] fencePositions = new long[]{new BlockPos(-5465, 151, -8305).asLong()};

        try (LegacyVerifierHarness harness = LegacyVerifierHarness.create(goodClasses)) {
            harness.setOverlay(7, -1, "enclosure", "pen", penBox, Map.of("minecraft:oak_fence", fencePositions));
            harness.setEnclosureScan(penBox, "pen");
            harness.setEnclosureSuppressed(false);

            TownsteadBridge.LegacyVerification ok = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.VERIFIED, ok.status());
            assertTrue(ok.reason().startsWith("legacy_07x_enclosure_verified"));

            // Demolished / unclosed enclosure -> REJECTED
            world.level.tickTime += 25L;
            harness.setEnclosureScan(null, null);
            TownsteadBridge.LegacyVerification broken = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, broken.status());
            assertEquals("legacy_synthetic_enclosure_broken", broken.reason());

            // Ambiguous / distant overlay bounds -> REJECTED
            world.level.tickTime += 25L;
            BoundingBox farBox = new BoundingBox(100, 64, 100, 106, 67, 106);
            harness.setOverlay(7, -1, "enclosure", "pen", farBox, Map.of("minecraft:oak_fence", fencePositions));
            harness.setEnclosureScan(farBox, "pen");
            TownsteadBridge.LegacyVerification ambiguous = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, ambiguous.status());
            assertEquals("legacy_synthetic_ambiguous_bounds", ambiguous.reason());

            // Mismatched / stale overlay type -> REJECTED
            world.level.tickTime += 25L;
            harness.setOverlay(7, -1, "enclosure", "garden", penBox, Map.of("minecraft:oak_fence", fencePositions));
            TownsteadBridge.LegacyVerification staleType = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, staleType.status());
            assertEquals("legacy_synthetic_type_mismatch", staleType.reason());

            // Suppressed enclosure -> REJECTED
            world.level.tickTime += 25L;
            harness.setOverlay(7, -1, "enclosure", "pen", penBox, Map.of("minecraft:oak_fence", fencePositions));
            harness.setEnclosureScan(penBox, "pen");
            harness.setEnclosureSuppressed(true);
            TownsteadBridge.LegacyVerification suppressed = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, suppressed.status());
            assertEquals("legacy_synthetic_suppressed", suppressed.reason());

            // Unloaded chunks -> UNLOADED_CHUNKS
            world.level.tickTime += 25L;
            harness.setEnclosureSuppressed(false);
            world.level.chunksLoaded = false;
            TownsteadBridge.LegacyVerification unloaded = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.UNLOADED_CHUNKS, unloaded.status());
            assertEquals("legacy_synthetic_unloaded_chunks", unloaded.reason());

            // 8-per-block-id cap single-material dock_l3 verified vs stale dock tier rejected vs suppressed dock
            world.level.chunksLoaded = true;
            world.level.tickTime += 25L;
            BlockPos dockSurfacePos = new BlockPos(-5410, 64, -8280);
            BoundingBox dockBox = new BoundingBox(-5414, 63, -8284, -5406, 65, -8276);
            world.level.blocks.put(dockSurfacePos, Blocks.OAK_SLAB.defaultBlockState());
            harness.setOverlay(7, -2, "dock", "dock_l3", dockBox,
                    Map.of("minecraft:oak_slab", new long[]{dockSurfacePos.asLong()}));
            harness.setDockScan(dockBox, 3);
            harness.setDockSuppressed(false);
            TownsteadBridge.LegacyVerification dockOk = harness.verify(
                    world.level, 7, new Object(), new Object(), -2, "dock_l3",
                    Optional.of(dockBox), Optional.of(dockSurfacePos), OptionalInt.of(8), true);
            assertEquals(TownsteadBridge.LegacyVerification.Status.VERIFIED, dockOk.status());
            assertEquals("legacy_07x_dock_verified:tier_3", dockOk.reason());

            world.level.tickTime += 25L;
            harness.setDockScan(dockBox, 2);
            TownsteadBridge.LegacyVerification staleDockTier = harness.verify(
                    world.level, 7, new Object(), new Object(), -2, "dock_l3",
                    Optional.of(dockBox), Optional.of(dockSurfacePos), OptionalInt.of(8), true);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, staleDockTier.status());
            assertEquals("legacy_synthetic_stale_dock_tier", staleDockTier.reason());

            world.level.tickTime += 25L;
            harness.setDockSuppressed(true);
            TownsteadBridge.LegacyVerification dockSuppressed = harness.verify(
                    world.level, 7, new Object(), new Object(), -2, "dock_l3",
                    Optional.of(dockBox), Optional.of(dockSurfacePos), OptionalInt.of(8), true);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, dockSuppressed.status());
            assertEquals("legacy_synthetic_suppressed", dockSuppressed.reason());

            // Suppression check throwing at runtime fails closed -> UNAVAILABLE
            world.level.tickTime += 25L;
            harness.setThrowSuppression(true);
            TownsteadBridge.LegacyVerification suppressionThrows = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.UNAVAILABLE, suppressionThrows.status());
        }

        // Missing suppression method signature on EnclosureSuppression fails closed (Handles.create rejects -> UNAVAILABLE)
        Path brokenSuppressionClasses = compileLegacyTownsteadStubs(tempDir.resolve("bad_suppression"), false);
        try (LegacyVerifierHarness badHarness = LegacyVerifierHarness.create(brokenSuppressionClasses)) {
            badHarness.setOverlay(7, -1, "enclosure", "pen", penBox, Map.of("minecraft:oak_fence", fencePositions));
            badHarness.setEnclosureScan(penBox, "pen");
            TownsteadBridge.LegacyVerification failClosed = badHarness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertNotEquals(TownsteadBridge.LegacyVerification.Status.VERIFIED, failClosed.status(),
                    "corrupt/drifted suppression method must fail closed instead of bypassing suppression");
            assertEquals(TownsteadBridge.LegacyVerification.Status.NOT_APPLICABLE, failClosed.status());
        }
    }

    @Test
    @DisplayName("LegacySyntheticBuildingVerifier verifies chunk-boundary sealed pen and rejects broken fence without touching unloaded chunks")
    void chunkBoundaryPenVerifiesSealedEnclosureAndRejectsBrokenFenceWithoutTouchingUnloadedChunks(
            @TempDir Path tempDir) throws Exception {
        Path classes = compileLegacyTownsteadStubs(tempDir.resolve("chunk_boundary"), true);
        ResourceLocation overworld = new ResourceLocation("minecraft", "overworld");
        StubWorld world = StubWorld.create(overworld);

        BoundingBox penBox = new BoundingBox(32, -61, 22, 36, -60, 26);
        for (int dx = 32; dx <= 36; dx++) {
            for (int dz = 22; dz <= 26; dz++) {
                world.level.blocks.put(new BlockPos(dx, -61, dz), Blocks.OAK_PLANKS.defaultBlockState());
                if (dx == 32 || dx == 36 || dz == 22 || dz == 26) {
                    BlockState wall = (dx == 34 && dz == 26)
                            ? Blocks.OAK_FENCE_GATE.defaultBlockState()
                            : Blocks.OAK_FENCE.defaultBlockState();
                    world.level.blocks.put(new BlockPos(dx, -60, dz), wall);
                }
            }
        }
        world.level.blocks.put(new BlockPos(34, -60, 24), Blocks.HAY_BLOCK.defaultBlockState());
        world.level.loadedBounds = new BoundingBox(0, -64, 0, 47, 128, 47);

        BlockPos penCenter = penBox.getCenter();
        long[] fencePositions = new long[]{new BlockPos(32, -60, 24).asLong()};

        try (LegacyVerifierHarness harness = LegacyVerifierHarness.create(classes)) {
            harness.setOverlay(7, -1, "enclosure", "pen", penBox, Map.of("minecraft:oak_fence", fencePositions));
            harness.setEnclosureScan(penBox, "pen");
            harness.setEnclosureSuppressed(false);

            assertFalse(world.level.hasChunksAt(penBox.minX() - 48, penBox.minZ() - 48, penBox.maxX() + 48, penBox.maxZ() + 48),
                    "48-block radius around border pen must be unloaded");

            TownsteadBridge.LegacyVerification ok = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.VERIFIED, ok.status(),
                    "sealed pen inside loaded bounds must verify even when +/-48 chunks are unloaded");
            assertEquals("legacy_07x_enclosure_verified:pen", ok.reason());
            assertEquals(1, harness.getEnclosureScanCalls());

            world.level.tickTime += 25L;
            world.level.blocks.put(new BlockPos(36, -60, 24), Blocks.AIR.defaultBlockState());
            TownsteadBridge.LegacyVerification broken = harness.verify(
                    world.level, 7, new Object(), new Object(), -1, "pen",
                    Optional.of(penBox), Optional.of(penCenter), OptionalInt.of(0), false);
            assertEquals(TownsteadBridge.LegacyVerification.Status.REJECTED, broken.status());
            assertEquals("legacy_synthetic_enclosure_broken", broken.reason());
            assertEquals(1, harness.getEnclosureScanCalls(),
                    "broken perimeter inside loaded allowed bounds must reject without invoking EnclosureScanner.scan");
        }
    }

    private static Path compileLegacyTownsteadStubs(Path dir, boolean validSuppressionMethod) throws IOException {
        Path src = dir.resolve("src");
        Path out = dir.resolve("classes");
        Files.createDirectories(out);
        List<Path> files = new ArrayList<>();

        files.add(writeSource(src, "com/aetherianartificer/townstead/TestStubState.java", """
                package com.aetherianartificer.townstead;
                import net.minecraft.world.level.levelgen.structure.BoundingBox;
                import java.util.*;
                public final class TestStubState {
                    public static final Map<Integer, Map<Integer, Object>> OVERLAYS = new HashMap<>();
                    public static BoundingBox enclosureBox;
                    public static String enclosureType;
                    public static boolean enclosureSuppressed;
                    public static BoundingBox dockBox;
                    public static int dockTier;
                    public static boolean dockSuppressed;
                    public static boolean throwSuppression;
                    public static int enclosureScanCalls;
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/compat/mca/SyntheticBuildingTypes.java", """
                package com.aetherianartificer.townstead.compat.mca;
                public final class SyntheticBuildingTypes {
                    public static boolean isSynthetic(String type) {
                        return "pen".equals(type) || (type != null && type.startsWith("dock"));
                    }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/village/TownsteadVillageSavedData.java", """
                package com.aetherianartificer.townstead.village;
                import com.aetherianartificer.townstead.TestStubState;
                import net.minecraft.server.MinecraftServer;
                import net.minecraft.server.level.ServerLevel;
                import java.util.Map;
                public class TownsteadVillageSavedData {
                    private static final TownsteadVillageSavedData INSTANCE = new TownsteadVillageSavedData();
                    public static TownsteadVillageSavedData get(MinecraftServer server) { return INSTANCE; }
                    public VillageRecord getRecord(ServerLevel level, int villageId) { return new VillageRecord(villageId); }
                    public static final class VillageRecord {
                        private final int villageId;
                        public VillageRecord(int villageId) { this.villageId = villageId; }
                        @SuppressWarnings("unchecked")
                        public Map<Integer, BuildingOverlay> buildings() {
                            return (Map<Integer, BuildingOverlay>) (Map<?, ?>) TestStubState.OVERLAYS.getOrDefault(villageId, Map.of());
                        }
                    }
                    public record BuildingOverlay(String kind, String type, int[] bounds, Map<String, long[]> blockPositions) {}
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/Enclosure.java", """
                package com.aetherianartificer.townstead.enclosure;
                import net.minecraft.world.level.levelgen.structure.BoundingBox;
                public record Enclosure(BoundingBox bounds) {}
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/EnclosureBlocks.java", """
                package com.aetherianartificer.townstead.enclosure;
                import net.minecraft.tags.BlockTags;
                import net.minecraft.world.level.block.state.BlockState;
                public final class EnclosureBlocks {
                    public static boolean isPerimeter(BlockState state) {
                        return state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS);
                    }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/EnclosureScanner.java", """
                package com.aetherianartificer.townstead.enclosure;
                import com.aetherianartificer.townstead.TestStubState;
                import net.minecraft.core.BlockPos;
                import net.minecraft.server.level.ServerLevel;
                public final class EnclosureScanner {
                    public static Enclosure scan(ServerLevel level, BlockPos pos) {
                        TestStubState.enclosureScanCalls++;
                        return TestStubState.enclosureBox == null ? null : new Enclosure(TestStubState.enclosureBox);
                    }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/EnclosureTypeIndex.java", """
                package com.aetherianartificer.townstead.enclosure;
                public final class EnclosureTypeIndex {
                    public record Spec(String buildingType) {}
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/EnclosureClassifier.java", """
                package com.aetherianartificer.townstead.enclosure;
                import com.aetherianartificer.townstead.TestStubState;
                public final class EnclosureClassifier {
                    public static EnclosureTypeIndex.Spec classify(Enclosure e) {
                        return TestStubState.enclosureType == null ? null : new EnclosureTypeIndex.Spec(TestStubState.enclosureType);
                    }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/enclosure/EnclosureSuppression.java",
                validSuppressionMethod ? """
                package com.aetherianartificer.townstead.enclosure;
                import com.aetherianartificer.townstead.TestStubState;
                import net.minecraft.server.level.ServerLevel;
                import net.minecraft.world.level.levelgen.structure.BoundingBox;
                public final class EnclosureSuppression {
                    public static boolean isSuppressed(ServerLevel level, Object village, BoundingBox bounds) {
                        if (TestStubState.throwSuppression) throw new IllegalStateException("boom");
                        return TestStubState.enclosureSuppressed;
                    }
                }
                """ : """
                package com.aetherianartificer.townstead.enclosure;
                public final class EnclosureSuppression {
                    public static boolean wrongSignature(Object onlyOne) { return false; }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/dock/Dock.java", """
                package com.aetherianartificer.townstead.dock;
                import net.minecraft.world.level.levelgen.structure.BoundingBox;
                public record Dock(BoundingBox bounds, int tier) {}
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/dock/DockScanner.java", """
                package com.aetherianartificer.townstead.dock;
                import com.aetherianartificer.townstead.TestStubState;
                import net.minecraft.core.BlockPos;
                import net.minecraft.server.level.ServerLevel;
                import net.minecraft.world.level.block.Blocks;
                import net.minecraft.world.level.block.state.BlockState;
                public final class DockScanner {
                    public static boolean isDockSurface(BlockState state) { return !state.isAir() && !state.is(Blocks.VOID_AIR); }
                    public static Dock scanForReport(ServerLevel level, BlockPos pos, int radius) {
                        return TestStubState.dockBox == null ? null : new Dock(TestStubState.dockBox, TestStubState.dockTier);
                    }
                }
                """));
        files.add(writeSource(src, "com/aetherianartificer/townstead/dock/DockSuppression.java", """
                package com.aetherianartificer.townstead.dock;
                import com.aetherianartificer.townstead.TestStubState;
                import net.minecraft.server.level.ServerLevel;
                import net.minecraft.world.level.levelgen.structure.BoundingBox;
                public final class DockSuppression {
                    public static boolean isSuppressed(ServerLevel level, Object village, BoundingBox bounds) {
                        if (TestStubState.throwSuppression) throw new IllegalStateException("boom");
                        return TestStubState.dockSuppressed;
                    }
                }
                """));

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(null, null, null)) {
            List<String> opts = List.of("-d", out.toString(), "-cp", System.getProperty("java.class.path"));
            Boolean ok = compiler.getTask(null, fm, null, opts, null, fm.getJavaFileObjectsFromPaths(files)).call();
            assertTrue(Boolean.TRUE.equals(ok), "fake 0.7.6 Townstead stubs must compile cleanly");
        }
        return out;
    }

    private static Path writeSource(Path root, String rel, String code) throws IOException {
        Path file = root.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, code);
        return file;
    }

    private static final class LegacyVerifierHarness implements AutoCloseable {
        private final Class<?> verifierClass;
        private final Class<?> stateClass;
        private final Class<?> overlayClass;
        private final Method verifyMethod;

        private LegacyVerifierHarness(Class<?> verifierClass, Class<?> stateClass, Class<?> overlayClass, Method verifyMethod) {
            this.verifierClass = verifierClass;
            this.stateClass = stateClass;
            this.overlayClass = overlayClass;
            this.verifyMethod = verifyMethod;
        }

        static LegacyVerifierHarness create(Path stubClassesDir) throws Exception {
            ClassLoader parent = TownsteadBuildingEvidenceRegressionTest.class.getClassLoader();
            ClassLoader child = new ClassLoader(parent) {
                @Override
                protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                    if (name.startsWith("com.aetherianartificer.townstead.")) {
                        synchronized (getClassLoadingLock(name)) {
                            Class<?> loaded = findLoadedClass(name);
                            if (loaded == null) {
                                Path file = stubClassesDir.resolve(name.replace('.', '/') + ".class");
                                if (!Files.isRegularFile(file)) {
                                    throw new ClassNotFoundException(name);
                                }
                                try {
                                    byte[] bytes = Files.readAllBytes(file);
                                    loaded = defineClass(name, bytes, 0, bytes.length);
                                } catch (IOException e) {
                                    throw new ClassNotFoundException(name, e);
                                }
                            }
                            if (resolve) resolveClass(loaded);
                            return loaded;
                        }
                    }
                    if (name.equals("dev.otectus.mcaquests.compat.townstead.LegacySyntheticBuildingVerifier")
                            || name.startsWith("dev.otectus.mcaquests.compat.townstead.LegacySyntheticBuildingVerifier$")) {
                        synchronized (getClassLoadingLock(name)) {
                            Class<?> loaded = findLoadedClass(name);
                            if (loaded == null) {
                                String res = name.replace('.', '/') + ".class";
                                try (var in = parent.getResourceAsStream(res)) {
                                    if (in == null) throw new ClassNotFoundException(name);
                                    byte[] bytes = in.readAllBytes();
                                    loaded = defineClass(name, bytes, 0, bytes.length);
                                } catch (IOException e) {
                                    throw new ClassNotFoundException(name, e);
                                }
                            }
                            if (resolve) resolveClass(loaded);
                            return loaded;
                        }
                    }
                    return super.loadClass(name, resolve);
                }
            };
            Class<?> verifierCls = Class.forName("dev.otectus.mcaquests.compat.townstead.LegacySyntheticBuildingVerifier", true, child);
            Class<?> stateCls = Class.forName("com.aetherianartificer.townstead.TestStubState", true, child);
            Class<?> overlayCls = Class.forName("com.aetherianartificer.townstead.village.TownsteadVillageSavedData$BuildingOverlay", true, child);
            Method verify = verifierCls.getDeclaredMethod("verify", ServerLevel.class, int.class, Object.class, Object.class,
                    int.class, String.class, Optional.class, Optional.class, OptionalInt.class, boolean.class);
            verify.setAccessible(true);
            return new LegacyVerifierHarness(verifierCls, stateCls, overlayCls, verify);
        }

        @SuppressWarnings("unchecked")
        void setOverlay(int villageId, int buildingId, String kind, String type, BoundingBox box, Map<String, long[]> pos)
                throws Exception {
            Map<Integer, Map<Integer, Object>> map = (Map<Integer, Map<Integer, Object>>) stateClass.getField("OVERLAYS").get(null);
            int[] arr = new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
            Object overlay = overlayClass.getConstructor(String.class, String.class, int[].class, Map.class)
                    .newInstance(kind, type, arr, pos);
            map.computeIfAbsent(villageId, k -> new HashMap<>()).put(buildingId, overlay);
        }

        void setEnclosureScan(BoundingBox box, String type) throws Exception {
            stateClass.getField("enclosureBox").set(null, box);
            stateClass.getField("enclosureType").set(null, type);
        }

        void setEnclosureSuppressed(boolean v) throws Exception {
            stateClass.getField("enclosureSuppressed").set(null, v);
        }

        void setDockScan(BoundingBox box, int tier) throws Exception {
            stateClass.getField("dockBox").set(null, box);
            stateClass.getField("dockTier").set(null, tier);
        }

        void setDockSuppressed(boolean v) throws Exception {
            stateClass.getField("dockSuppressed").set(null, v);
        }

        void setThrowSuppression(boolean v) throws Exception {
            stateClass.getField("throwSuppression").set(null, v);
        }

        int getEnclosureScanCalls() throws Exception {
            return stateClass.getField("enclosureScanCalls").getInt(null);
        }

        TownsteadBridge.LegacyVerification verify(ServerLevel level, int villageId, Object village, Object building,
                                                  int buildingId, String rawType, Optional<BoundingBox> bounds,
                                                  Optional<BlockPos> center, OptionalInt blockCount, boolean hasCap)
                throws Exception {
            return (TownsteadBridge.LegacyVerification) verifyMethod.invoke(
                    null, level, villageId, village, building, buildingId, rawType, bounds, center, blockCount, hasCap);
        }

        @Override
        public void close() {
            // Isolated per-loader classloader; garbage collected cleanly after close.
        }
    }

    private static class StubServerLevel extends ServerLevel {
        boolean loaded = true;
        boolean chunksLoaded = true;
        @javax.annotation.Nullable
        BoundingBox loadedBounds;
        long tickTime = 100L;
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        @SuppressWarnings("unused")
        private StubServerLevel() {
            super(null, null, null, null, null, null, null, false, 0L, List.of(), false, null);
        }

        @Override
        public boolean isLoaded(BlockPos pos) {
            return loaded && chunksLoaded && (loadedBounds == null || loadedBounds.isInside(pos));
        }

        @Override
        public boolean hasChunksAt(int minX, int minZ, int maxX, int maxZ) {
            if (!chunksLoaded) {
                return false;
            }
            if (loadedBounds == null) {
                return true;
            }
            return minX >= loadedBounds.minX() && maxX <= loadedBounds.maxX()
                    && minZ >= loadedBounds.minZ() && maxZ <= loadedBounds.maxZ();
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (!isLoaded(pos)) {
                throw new AssertionError("Attempted to inspect unloaded block at " + pos);
            }
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public long getGameTime() {
            return tickTime;
        }
    }

    private static final class StubWorld {
        final MinecraftServer server;
        final StubServerLevel level;
        final ServerPlayer player;

        private StubWorld(MinecraftServer server, StubServerLevel level, ServerPlayer player) {
            this.server = server;
            this.level = level;
            this.player = player;
        }

        static StubWorld create(ResourceLocation dimensionId) throws Exception {
            Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);

            MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
            StubServerLevel level = (StubServerLevel) unsafe.allocateInstance(StubServerLevel.class);
            level.loaded = true;
            level.chunksLoaded = true;
            level.tickTime = 100L;
            setField(StubServerLevel.class, level, "blocks", new HashMap<BlockPos, BlockState>());
            ResourceKey<Level> key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimensionId);
            setField(Level.class, level, "dimension", key);
            setField(ServerLevel.class, level, "server", server);
            @SuppressWarnings("unchecked")
            net.minecraft.world.level.entity.PersistentEntitySectionManager<Entity> entityManager =
                    (net.minecraft.world.level.entity.PersistentEntitySectionManager<Entity>)
                            unsafe.allocateInstance(net.minecraft.world.level.entity.PersistentEntitySectionManager.class);
            @SuppressWarnings("unchecked")
            net.minecraft.world.level.entity.LevelEntityGetter<Entity> entityGetter =
                    (net.minecraft.world.level.entity.LevelEntityGetter<Entity>) java.lang.reflect.Proxy.newProxyInstance(
                            net.minecraft.world.level.entity.LevelEntityGetter.class.getClassLoader(),
                            new Class<?>[]{net.minecraft.world.level.entity.LevelEntityGetter.class},
                            (proxy, method, args) -> "getAll".equals(method.getName()) ? List.of() : null);
            setField(net.minecraft.world.level.entity.PersistentEntitySectionManager.class,
                    entityManager, "entityGetter", entityGetter);
            setField(ServerLevel.class, level, "entityManager", entityManager);
            setField(MinecraftServer.class, server, "levels", Map.of(key, level));

            ServerPlayer player = (ServerPlayer) unsafe.allocateInstance(ServerPlayer.class);
            setField(Player.class, player, "inventory", new Inventory(player));
            setField(Entity.class, player, "uuid", UUID.randomUUID());
            setField(Entity.class, player, "level", level);
            setField(ServerPlayer.class, player, "server", server);
            return new StubWorld(server, level, player);
        }
    }

    @SuppressWarnings("unchecked")
    private static ServerLevel mockLevel(ResourceLocation dimensionId) throws Exception {
        Field theUnsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);

        MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
        ServerLevel level = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        ResourceKey<Level> key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimensionId);

        setField(Level.class, level, "dimension", key);
        setField(ServerLevel.class, level, "server", server);
        setField(MinecraftServer.class, server, "levels", Map.of(key, level));
        return level;
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
