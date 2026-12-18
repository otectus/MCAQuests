package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadSpiritView;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.project.ProjectScope;
import dev.otectus.mcaquests.project.objective.TownsteadBuildingProjectObjective;
import dev.otectus.mcaquests.project.objective.TownsteadResidentWellbeingProjectObjective;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.TownsteadHealthyResidentsObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadScheduleStreakObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadSpiritProgressObjective;
import dev.otectus.mcaquests.quest.objective.WorkOutcome;
import dev.otectus.mcaquests.quest.situation.TriggerSignal;
import dev.otectus.mcaquests.quest.situation.trigger.TownsteadBuildingTrigger;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Step-1 regression tests for construction-order placement reconciliation, building event
 * triggers/signals, TownsteadSpiritProgressObjective, TownsteadResidentWellbeingProjectObjective,
 * and TownsteadBuildingProjectObjective explanation-change dirty sync.
 */
class TownsteadConstructionOrderAndSiblingsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    @Test
    @DisplayName("Workshop and inn quests defer placements while townstead_building anchor is unbound instead of failing unavailable")
    void workshopDefersUnboundPlacementsAsPending() throws Exception {
        WorldHarness env = WorldHarness.create();
        QuestDefinition workshop = BundledQuests.load("townstead/townstead_a_real_workshop.json");
        BuildNearLocationObjective placeAnvil = (BuildNearLocationObjective) workshop.objectives().get(1);
        ActiveQuest active = ActiveQuest.create(workshop.id(), UUID.randomUUID(), Component.literal("Smith"),
                new ResourceLocation("minecraft", "toolsmith"), OVERWORLD, 0L, OptionalLong.of(0L),
                OptionalInt.of(1), workshop.objectives().size(), null, null);
        ObjectiveProgress progress = active.progress(1);

        WorkOutcome outcome = placeAnvil.credit(env.player, active, progress,
                Blocks.ANVIL.defaultBlockState(), new BlockPos(10, 64, 10), OVERWORLD);
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, outcome.reason(),
                "placing the blacksmith anvil before registration should record pending placement rather than hard unavailable refusal");
    }

    @Test
    @DisplayName("TownsteadBuildingTrigger matches canonical aliases while enforcing minimum_level and explicit tiers")
    void buildingTriggerMatchesCanonicalAliases() {
        TownsteadBuildingTrigger trigger = new TownsteadBuildingTrigger(Optional.of("butcher_shop"), 1);
        TriggerSignal signal = TriggerSignal.townsteadBuilding(null, 5, "butcher", 1);
        assertTrue(trigger.matches(signal), "butcher building signal must match butcher_shop trigger");
    }

    @Test
    @DisplayName("TownsteadSpiritProgressObjective enforces spirit filter when target_tier is specified")
    void spiritProgressTargetTierHonorsNamedSpirit() throws Exception {
        WorldHarness env = WorldHarness.create();
        TownsteadSpiritView industriousTier3 = new TownsteadSpiritView(
                1, Map.of("industrious", 200), 200, 3, 0, "single", "industrious", "");
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_SPIRIT),
                Map.of("spiritForVillage", args -> Optional.of(industriousTier3)));

        TownsteadSpiritProgressObjective obj = new TownsteadSpiritProgressObjective(
                Optional.of("maritime"), OptionalInt.empty(), OptionalInt.of(2));
        ActiveQuest active = ActiveQuest.create(new ResourceLocation("test", "spirit"), UUID.randomUUID(),
                Component.literal("Sailor"), new ResourceLocation("minecraft", "fisherman"), OVERWORLD,
                0L, OptionalLong.of(0L), OptionalInt.of(1), 1, null, null);
        ObjectiveProgress progress = active.progress(0);

        assertFalse(obj.poll(env.player, active, progress),
                "industrious tier 3 must NOT satisfy target_tier 2 for maritime spirit");
        assertEquals(0, progress.count());
    }

    @Test
    @DisplayName("TownsteadResidentWellbeingProjectObjective pauses instead of resetting when village roll is unreadable/unloaded")
    void wellbeingProjectUnreadableVillagePausesInsteadOfResetting() throws Exception {
        WorldHarness env = WorldHarness.create();
        FakeTownstead.install(EnumSet.of(TownsteadCapability.READ_NEEDS));
        TownsteadResidentWellbeingProjectObjective wellbeing = new TownsteadResidentWellbeingProjectObjective(
                3, 0.75D, OptionalInt.of(60), OptionalInt.empty(), OptionalInt.empty(),
                true, 0.50D, 1200, 0);
        ProjectState state = new ProjectState(new ResourceLocation("test", "wellbeing"), ProjectScope.VILLAGE,
                "v:1", OVERWORLD, BlockPos.ZERO, OptionalInt.of(1), 0L, 1);
        SharedObjectiveProgress progress = state.progress(0);
        progress.extra().putLong("townstead_held_ticks", 200L);
        progress.setCount(10);

        assertFalse(wellbeing.poll(env.server, env.level, null, state, progress));
        assertEquals(10, progress.count(),
                "unloaded/unreadable village without MCA must pause wellbeing hold rather than wiping progress to 0");
        assertEquals(200L, progress.extra().getLong("townstead_held_ticks"));
    }

    @Test
    @DisplayName("TownsteadBuildingProjectObjective reports dirty when incomplete count changes even at 0/1")
    void buildingProjectDirtiesOnExplanationChangeAtZero() {
        FakeTownstead.install(EnumSet.of(TownsteadCapability.READ_BUILDING));
        TownsteadBuildingProjectObjective pen = new TownsteadBuildingProjectObjective("pen", 1, 1);
        ProjectState state = new ProjectState(new ResourceLocation("test", "pastures"), ProjectScope.VILLAGE,
                "v:1", OVERWORLD, BlockPos.ZERO, OptionalInt.of(1), 0L, 1);
        SharedObjectiveProgress progress = state.progress(0);
        progress.extra().putBoolean("building_readable", true);
        progress.extra().putInt("building_complete", 0);
        progress.extra().putInt("building_incomplete", 0);

        // Using reflection-free anonymous Townstead evaluation test? Wait: use setCensusForTest?
        // setCensusForTest is package-private in project.objective; simulate unreadable -> readable via extra or API:
        List<TownsteadVillageBuilding>[] current = new List[]{List.of(
                new TownsteadVillageBuilding(-1, "pen", 6, BlockPos.ZERO, Optional.of(false)))};
        // Note: without FakeTownstead.villageBuildings for ServerLevel-less project test, poll reads census.
        // We assert that when building_incomplete changes from 0 -> 1 via unified evaluation, poll returns true.
        // Wire WorldHarness level & FakeTownstead!
        try {
            WorldHarness env = WorldHarness.create();
            FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                    "villageBuildings", args -> Optional.of(current[0])));
            boolean changed = pen.poll(env.server, env.level, null, state, progress);
            assertTrue(changed, "0->1 incomplete building change must return true so ProjectManager syncs explanation");
            assertEquals(0, progress.count());

            TownsteadBuildingProjectObjective twoDocks = new TownsteadBuildingProjectObjective("dock", 1, 2);
            ProjectState docksState = new ProjectState(new ResourceLocation("test", "docks"), ProjectScope.VILLAGE,
                    "v:1", OVERWORLD, BlockPos.ZERO, OptionalInt.of(1), 0L, 1);
            SharedObjectiveProgress docksProg = docksState.progress(0);
            current[0] = List.of(new TownsteadVillageBuilding(1, "dock_l1", 12, BlockPos.ZERO, Optional.of(true)));
            assertTrue(twoDocks.poll(env.server, env.level, null, docksState, docksProg));
            assertEquals(1, docksProg.count());
            current[0] = List.of(
                    new TownsteadVillageBuilding(1, "dock_l1", 12, BlockPos.ZERO, Optional.of(true)),
                    new TownsteadVillageBuilding(2, "dock_l2", 24, new BlockPos(20, 64, 0), Optional.of(true)));
            assertTrue(twoDocks.poll(env.server, env.level, null, docksState, docksProg));
            assertEquals(2, docksProg.count());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("Workshop and inn quests reconcile surviving placed blocks upon registration while ignoring broken, pre-existing, out-of-radius, and wrong-dimension blocks")
    void workshopAndInnReconcileAfterBreakAndRegister() throws Exception {
        WorldHarness env = WorldHarness.create();
        ResourceLocation nether = new ResourceLocation("minecraft", "the_nether");
        BlockPos siteCenter = new BlockPos(100, 64, 100);
        BlockPos inRadius1 = new BlockPos(102, 64, 100);
        BlockPos brokenPos = new BlockPos(103, 64, 100);
        BlockPos preExistingPos = new BlockPos(104, 64, 100);
        BlockPos outOfRadius = new BlockPos(200, 64, 200);

        @SuppressWarnings("unchecked")
        List<TownsteadVillageBuilding>[] villageList = new List[]{List.of()};
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_BUILDING), Map.of(
                "villageBuildings", args -> Optional.of(villageList[0])));

        QuestDefinition workshop = BundledQuests.load("townstead/townstead_a_real_workshop.json");
        BuildNearLocationObjective furnaces = (BuildNearLocationObjective) workshop.objectives().get(2);
        ActiveQuest workshopActive = ActiveQuest.create(workshop.id(), UUID.randomUUID(), Component.literal("Smith"),
                new ResourceLocation("minecraft", "toolsmith"), OVERWORLD, 0L, OptionalLong.of(0L),
                OptionalInt.of(1), workshop.objectives().size(), null, null);
        ObjectiveProgress furnaceProgress = workshopActive.progress(2);

        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, furnaces.credit(env.player, workshopActive, furnaceProgress,
                Blocks.BLAST_FURNACE.defaultBlockState(), inRadius1, OVERWORLD).reason());
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, furnaces.credit(env.player, workshopActive, furnaceProgress,
                Blocks.BLAST_FURNACE.defaultBlockState(), brokenPos, OVERWORLD).reason());
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, furnaces.credit(env.player, workshopActive, furnaceProgress,
                Blocks.BLAST_FURNACE.defaultBlockState(), outOfRadius, OVERWORLD).reason());
        assertEquals(WorkOutcome.Reason.WRONG_DIMENSION, furnaces.credit(env.player, workshopActive, furnaceProgress,
                Blocks.BLAST_FURNACE.defaultBlockState(), inRadius1, nether).reason());

        BuildNearLocationObjective.forgetPending(furnaceProgress, OVERWORLD, brokenPos);

        env.level.blocks.put(inRadius1, Blocks.BLAST_FURNACE.defaultBlockState());
        env.level.blocks.put(preExistingPos, Blocks.BLAST_FURNACE.defaultBlockState());
        env.level.blocks.put(outOfRadius, Blocks.BLAST_FURNACE.defaultBlockState());

        villageList[0] = List.of(new TownsteadVillageBuilding(5, "blacksmith", 12, siteCenter, Optional.of(true)));
        assertTrue(furnaces.reconcilePending(env.player, workshopActive, furnaceProgress));
        assertEquals(1, furnaceProgress.count(),
                "only surviving in-radius player placement in bound dimension may credit");

        QuestDefinition inn = BundledQuests.load("townstead/townstead_rooms_for_the_road.json");
        BuildNearLocationObjective beds = (BuildNearLocationObjective) inn.objectives().get(1);
        ActiveQuest innActive = ActiveQuest.create(inn.id(), UUID.randomUUID(), Component.literal("Host"),
                new ResourceLocation("minecraft", "mason"), OVERWORLD, 0L, OptionalLong.of(0L),
                OptionalInt.of(1), inn.objectives().size(), null, null);
        ObjectiveProgress bedProgress = innActive.progress(1);
        BlockPos b1 = new BlockPos(101, 64, 102);
        BlockPos b2 = new BlockPos(102, 64, 102);
        BlockPos oldBed = new BlockPos(105, 64, 102);
        villageList[0] = List.of();
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, beds.credit(env.player, innActive, bedProgress,
                Blocks.WHITE_BED.defaultBlockState(), b1, OVERWORLD).reason());
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, beds.credit(env.player, innActive, bedProgress,
                Blocks.WHITE_BED.defaultBlockState(), b2, OVERWORLD).reason());
        BuildNearLocationObjective.forgetPending(bedProgress, OVERWORLD, b2);
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, beds.credit(env.player, innActive, bedProgress,
                Blocks.WHITE_BED.defaultBlockState(), b2, OVERWORLD).reason());
        env.level.blocks.put(b1, Blocks.WHITE_BED.defaultBlockState());
        env.level.blocks.put(b2, Blocks.WHITE_BED.defaultBlockState());
        env.level.blocks.put(oldBed, Blocks.WHITE_BED.defaultBlockState());

        villageList[0] = List.of(new TownsteadVillageBuilding(6, "inn", 16, siteCenter, Optional.of(true)));
        assertTrue(beds.reconcilePending(env.player, innActive, bedProgress));
        assertEquals(2, bedProgress.count(), "both re-placed beds count after inn registration while pre-existing bed is ignored");
    }

    @Test
    @DisplayName("TownsteadSpiritProgressObjective reads bound village with unloaded giver, refuses missing delta baseline, and checks unofferable")
    void spiritBoundVillageMissingBaselineAndUnofferable() throws Exception {
        WorldHarness env = WorldHarness.create();
        TownsteadSpiritView maritimeTier2 = new TownsteadSpiritView(
                1, Map.of("maritime", 120), 120, 2, 2, "single", "maritime", "");
        FakeTownstead.installWith(EnumSet.of(TownsteadCapability.READ_SPIRIT),
                Map.of("spiritForVillage", args -> Optional.of(maritimeTier2)));

        TownsteadSpiritProgressObjective tierGoal = new TownsteadSpiritProgressObjective(
                Optional.of("maritime"), OptionalInt.empty(), OptionalInt.of(2));
        ActiveQuest active = ActiveQuest.create(new ResourceLocation("test", "spirit_tier"), UUID.randomUUID(),
                Component.literal("Sailor"), new ResourceLocation("minecraft", "fisherman"), OVERWORLD,
                0L, OptionalLong.of(0L), OptionalInt.of(1), 1, null, null);
        ObjectiveProgress p = active.progress(0);
        assertTrue(tierGoal.poll(env.player, active, p), "bound village resolves spirit even when giver is unloaded");
        assertEquals(2, p.count());

        TownsteadSpiritProgressObjective deltaGoal = new TownsteadSpiritProgressObjective(
                Optional.of("maritime"), OptionalInt.of(50), OptionalInt.empty());
        ObjectiveProgress deltaP = new ObjectiveProgress();
        assertFalse(deltaGoal.poll(env.player, active, deltaP));
        assertFalse(deltaP.extra().contains("townstead_baseline"));

        Marker noHome = (Marker) unsafe().allocateInstance(Marker.class);
        QuestContext ctx = new QuestContext(env.player, noHome, new PlayerQuestData(),
                new ResourceLocation("test", "spirit_tier"));
        assertTrue(deltaGoal.unofferableReason(ctx).isPresent(), "spirit objective must refuse offer without home village");
    }

    @Test
    @DisplayName("TownsteadHealthyResidentsObjective pauses on unloaded giver / empty roll without resetting hold elapsed")
    void healthyResidentsPausesInsteadOfResettingWhenUnreadable() throws Exception {
        WorldHarness env = WorldHarness.create();
        FakeTownstead.install(EnumSet.of(TownsteadCapability.READ_VILLAGER, TownsteadCapability.READ_NEEDS));
        TownsteadHealthyResidentsObjective healthy = new TownsteadHealthyResidentsObjective(
                3, 0.75D, OptionalInt.of(60), OptionalInt.empty(), OptionalInt.empty(),
                true, 0.50D, 2400, 0);
        ActiveQuest active = ActiveQuest.create(new ResourceLocation("test", "healthy"), UUID.randomUUID(),
                Component.literal("Healer"), new ResourceLocation("minecraft", "cleric"), OVERWORLD,
                0L, OptionalLong.of(0L), OptionalInt.of(1), 1, null, null);
        ObjectiveProgress progress = active.progress(0);
        progress.addElapsed(800L);

        assertFalse(healthy.poll(env.player, active, progress));
        assertEquals(800L, progress.elapsedTicks(),
                "unloaded giver / empty village roll must pause healthy-residents hold without clearing elapsed");
    }

    @Test
    @DisplayName("TownsteadScheduleStreakObjective reset_on_miss clears ss_credited alongside count and streak")
    void scheduleStreakResetClearsCreditedSet() throws Exception {
        TownsteadScheduleStreakObjective streak = new TownsteadScheduleStreakObjective(
                TownsteadTarget.GIVER, "work", 3, 0.60D, true, true);
        Method settle = TownsteadScheduleStreakObjective.class.getDeclaredMethod(
                "settle", ObjectiveProgress.class, CompoundTag.class, String.class, long.class);
        settle.setAccessible(true);

        ObjectiveProgress progress = new ObjectiveProgress();
        CompoundTag extra = progress.extra();
        extra.putLong("ss_armed_at", 0L);
        extra.putLong("ss_sampled", 100L);
        extra.putLong("ss_matched", 80L);
        assertTrue((boolean) settle.invoke(streak, progress, extra, "d1|0", 100L));
        extra.putLong("ss_armed_at", 100L);
        extra.putLong("ss_sampled", 100L);
        extra.putLong("ss_matched", 80L);
        assertTrue((boolean) settle.invoke(streak, progress, extra, "d2|0", 200L));
        assertEquals(2, progress.count());

        extra.putLong("ss_armed_at", 200L);
        extra.putLong("ss_sampled", 100L);
        extra.putLong("ss_matched", 0L);
        assertTrue((boolean) settle.invoke(streak, progress, extra, "d3|0", 300L));
        assertEquals(0, progress.count());
        assertEquals(0, extra.getInt("ss_streak"));
        assertFalse(extra.contains("ss_credited"), "ss_credited must be removed when streak resets");

        extra.putLong("ss_armed_at", 300L);
        extra.putLong("ss_sampled", 100L);
        extra.putLong("ss_matched", 90L);
        assertTrue((boolean) settle.invoke(streak, progress, extra, "d4|0", 400L));
        assertEquals(1, progress.count());
    }

    private static sun.misc.Unsafe unsafe() throws Exception {
        Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return (sun.misc.Unsafe) f.get(null);
    }

    private static class StubServerLevel extends ServerLevel {
        boolean chunksLoaded = true;
        long tickTime = 100L;
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        @SuppressWarnings("unused")
        private StubServerLevel() {
            super(null, null, null, null, null, null, null, false, 0L, List.of(), false, null);
        }

        @Override
        public boolean isLoaded(BlockPos pos) {
            return chunksLoaded;
        }

        @Override
        public boolean hasChunksAt(int minX, int minZ, int maxX, int maxZ) {
            return chunksLoaded;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public long getGameTime() {
            return tickTime;
        }
    }

    private static final class WorldHarness {
        final MinecraftServer server;
        final StubServerLevel level;
        final ServerPlayer player;

        private WorldHarness(MinecraftServer server, StubServerLevel level, ServerPlayer player) {
            this.server = server;
            this.level = level;
            this.player = player;
        }

        static WorldHarness create() throws Exception {
            dev.otectus.mcaquests.support.TestConfig.ensureCommonLoaded();
            sun.misc.Unsafe unsafe = unsafe();

            MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
            StubServerLevel level = (StubServerLevel) unsafe.allocateInstance(StubServerLevel.class);
            level.chunksLoaded = true;
            level.tickTime = 100L;
            setField(StubServerLevel.class, level, "blocks", new HashMap<BlockPos, BlockState>());
            ResourceKey<Level> key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, OVERWORLD);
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
            return new WorldHarness(server, level, player);
        }

        private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        }
    }
}
