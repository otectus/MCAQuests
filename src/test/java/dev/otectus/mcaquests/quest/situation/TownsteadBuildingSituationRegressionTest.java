package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalKeys;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import dev.otectus.mcaquests.quest.situation.trigger.TownsteadBuildingTrigger;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for per-village building snapshot diffing, negative synthetic IDs,
 * same-ID upgrades, reorder/removal/reload stability, event-plus-poll deduplication, and
 * trigger alias/tier matching.
 */
class TownsteadBuildingSituationRegressionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("Reordering the same buildings in a village registry must not change its building signature")
    void registerSignatureIsOrderIndependent() {
        TownsteadVillageBuilding pen = new TownsteadVillageBuilding(-1, "pen", 6, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding dock = new TownsteadVillageBuilding(10, "dock_l1", 12, BlockPos.ZERO, Optional.of(true));

        int orderA = TownsteadSituationDetector.registerSignature(List.of(pen, dock));
        int orderB = TownsteadSituationDetector.registerSignature(List.of(dock, pen));
        assertEquals(orderA, orderB,
                "registry HashMap iteration reorder must never look like a new building");
    }

    @Test
    @DisplayName("Per-village building snapshots stay quiet on empty first sighting, reorder, removal, and reload; negative IDs and upgrades emit once")
    void perVillageSnapshotDiffsAndDedup() {
        TownsteadSignalStateSavedData state = new TownsteadSignalStateSavedData();
        String vKey = TownsteadSignalKeys.village((ServerLevel) null, 7);

        // First sighting (even empty) is silent
        assertEquals(List.of(), state.observeBuildingSnapshot(vKey, List.of(), 1));

        // Multiple negative synthetic IDs each produce a diff sorted by id
        TownsteadVillageBuilding penA = new TownsteadVillageBuilding(-2, "pen", 6, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding penB = new TownsteadVillageBuilding(-1, "pen", 6, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding dock1 = new TownsteadVillageBuilding(10, "dock_l1", 12, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding incompleteInn = new TownsteadVillageBuilding(11, "inn", 4, BlockPos.ZERO, Optional.of(false));

        List<TownsteadSignalStateSavedData.BuildingDiff> added = state.observeBuildingSnapshot(
                vKey, List.of(penB, dock1, penA, incompleteInn),
                TownsteadSituationDetector.registerSignature(List.of(penB, dock1, penA, incompleteInn)));
        assertEquals(List.of(
                new TownsteadSignalStateSavedData.BuildingDiff(-2, "pen", 1, false),
                new TownsteadSignalStateSavedData.BuildingDiff(-1, "pen", 1, false),
                new TownsteadSignalStateSavedData.BuildingDiff(10, "dock", 1, false)),
                added, "incomplete building must wait, while both negative synthetic IDs and dock emit");

        // Reorder stays quiet
        List<TownsteadVillageBuilding> reordered = List.of(incompleteInn, penA, dock1, penB);
        assertEquals(List.of(), state.observeBuildingSnapshot(
                vKey, reordered, TownsteadSituationDetector.registerSignature(reordered)));

        // Removal stays quiet
        List<TownsteadVillageBuilding> afterRemove = List.of(penB, dock1);
        assertEquals(List.of(), state.observeBuildingSnapshot(
                vKey, afterRemove, TownsteadSituationDetector.registerSignature(afterRemove)));

        // Save/load reload keeps snapshot intact and stays quiet
        TownsteadSignalStateSavedData reloaded = TownsteadSignalStateSavedData.load(
                state.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertEquals(List.of(), reloaded.observeBuildingSnapshot(
                vKey, afterRemove, TownsteadSituationDetector.registerSignature(afterRemove)),
                "reloaded snapshot must not replay prior additions");

        // Incomplete-to-complete transition and same-ID in-place dock upgrade emit cleanly once
        TownsteadVillageBuilding completeInn = new TownsteadVillageBuilding(11, "inn", 8, BlockPos.ZERO, Optional.of(true));
        TownsteadVillageBuilding dock2 = new TownsteadVillageBuilding(10, "dock_l2", 24, BlockPos.ZERO, Optional.of(true));
        List<TownsteadVillageBuilding> upgradedList = List.of(penB, dock2, completeInn);
        List<TownsteadSignalStateSavedData.BuildingDiff> upgrades = reloaded.observeBuildingSnapshot(
                vKey, upgradedList, TownsteadSituationDetector.registerSignature(upgradedList));
        assertEquals(List.of(
                new TownsteadSignalStateSavedData.BuildingDiff(10, "dock", 2, true),
                new TownsteadSignalStateSavedData.BuildingDiff(11, "inn", 1, false)),
                upgrades);

        // Event + poll deduplication: same upgrade sent to EventSignals after snapshot already saw it emits 0 extra signals
        List<TriggerSignal> fired = new ArrayList<>();
        EnumSet<SituationSignalType> wanted = EnumSet.allOf(SituationSignalType.class);
        TownsteadEventSignals events = new TownsteadEventSignals(reloaded, wanted::contains, fired::add);
        events.buildingChange(null, 7, OptionalInt.of(10), "dock", 2,
                Optional.of(upgradedList), OptionalInt.of(TownsteadSituationDetector.registerSignature(upgradedList)));
        assertTrue(fired.isEmpty(), "event arriving after poll already observed dock_l2 must be suppressed");

        // Reverse order: event sees new butcher -3 first -> poll afterwards sees -3 -> fires once total
        TownsteadVillageBuilding butcher = new TownsteadVillageBuilding(-3, "butcher", 8, BlockPos.ZERO, Optional.of(true));
        List<TownsteadVillageBuilding> withButcher = List.of(penB, dock2, completeInn, butcher);
        int butcherSig = TownsteadSituationDetector.registerSignature(withButcher);
        events.buildingChange(null, 7, OptionalInt.of(-3), "butcher", 1, Optional.of(withButcher), OptionalInt.of(butcherSig));
        assertEquals(1, fired.size());
        assertEquals(List.of(), reloaded.observeBuildingSnapshot(vKey, withButcher, butcherSig),
                "poll arriving after event already recorded building -3 must emit nothing");
    }

    @Test
    @DisplayName("TownsteadBuildingTrigger applies canonical aliases and honors explicit tier qualification")
    void triggerAliasAndTierSemantics() {
        TownsteadBuildingTrigger smokehouse = new TownsteadBuildingTrigger(Optional.of("butcher_shop"), 1);
        TriggerSignal butcherAdded = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, null, 7,
                null, null, 0f, 1, false, SignalContext.identity(null, "butcher"));
        assertTrue(smokehouse.matches(butcherAdded));

        TownsteadBuildingTrigger dockTier1Only = new TownsteadBuildingTrigger(Optional.of("dock_l1"), 1);
        TriggerSignal dockTier2Upgraded = new TriggerSignal(SituationSignalType.TOWNSTEAD_BUILDING, null, 7,
                null, null, 0f, 2, false, SignalContext.identity(null, "dock_l2"));
        assertFalse(dockTier1Only.matches(dockTier2Upgraded), "explicit dock_l1 trigger must not match dock_l2");

        TownsteadBuildingTrigger dockFamilyTier2Plus = new TownsteadBuildingTrigger(Optional.of("dock"), 2);
        assertTrue(dockFamilyTier2Plus.matches(dockTier2Upgraded));
    }
}
