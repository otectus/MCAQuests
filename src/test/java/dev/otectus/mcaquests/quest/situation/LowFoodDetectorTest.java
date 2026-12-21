package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression tests for the 2.0.4 {@code low_food} ("Empty Granaries") transition guard: first
 * sightings, empty tax storage buildings, flat low stock, and world reloads must never cry wolf,
 * while genuine downward drops from stocked food fire once and re-arm on recovery.
 */
class LowFoodDetectorTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static TownsteadSignalStateSavedData reloaded(TownsteadSignalStateSavedData data) {
        return TownsteadSignalStateSavedData.load(
                data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
    }

    @Test
    @DisplayName("first sighting at zero or empty storage stays silent across scans and reloads")
    void emptyStorageNeverCriesWolf() {
        TownsteadSignalStateSavedData state = new TownsteadSignalStateSavedData();
        List<Integer> thresholds = List.of(16);

        assertTrue(SituationDetectors.observeLowFoodDrop(state, "7", 0, thresholds).isEmpty(),
                "first sighting at 0 must only seed the baseline");
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "7", 0, thresholds).isEmpty(),
                "continued 0 food in an emerald-only tax storage must not fire");

        // Partial stocking that never exceeded threshold still does not trigger when consumed.
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "7", 10, thresholds).isEmpty());
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "7", 4, thresholds).isEmpty());

        TownsteadSignalStateSavedData afterReload = reloaded(state);
        assertTrue(SituationDetectors.observeLowFoodDrop(afterReload, "7", 4, thresholds).isEmpty(),
                "re-entering the world must not replay a famine");
        assertTrue(SituationDetectors.observeLowFoodDrop(afterReload, "7", 0, thresholds).isEmpty(),
                "dropping from an already-low persisted baseline must not fire");
    }

    @Test
    @DisplayName("crossing downward from stocked food fires once, stays quiet while low, and re-arms on recovery")
    void genuineDropFiresOnceAndRearmsAfterRecovery() {
        TownsteadSignalStateSavedData state = new TownsteadSignalStateSavedData();
        List<Integer> thresholds = List.of(16);

        // First sighting with stocked granary seeds quietly.
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "3", 32, thresholds).isEmpty());
        // Still above threshold after minor withdrawal.
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "3", 20, thresholds).isEmpty());

        // Crosses from 20 -> 14: genuine shortage!
        assertEquals(OptionalInt.of(20), SituationDetectors.observeLowFoodDrop(state, "3", 14, thresholds));

        // Staying low or draining further must not re-fire, even after save/reload.
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "3", 14, thresholds).isEmpty());
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "3", 6, thresholds).isEmpty());
        TownsteadSignalStateSavedData afterReload = reloaded(state);
        assertTrue(SituationDetectors.observeLowFoodDrop(afterReload, "3", 6, thresholds).isEmpty());

        // Restocking above threshold re-arms the detector silently.
        assertTrue(SituationDetectors.observeLowFoodDrop(afterReload, "3", 24, thresholds).isEmpty());
        // A second genuine drop fires again.
        assertEquals(OptionalInt.of(24), SituationDetectors.observeLowFoodDrop(afterReload, "3", 16, thresholds));
    }

    @Test
    @DisplayName("multi-threshold packs fire only when each threshold is crossed downward")
    void multipleThresholdsFireIndependentlyOnCrossing() {
        TownsteadSignalStateSavedData state = new TownsteadSignalStateSavedData();
        List<Integer> thresholds = List.of(16, 32);

        assertTrue(SituationDetectors.observeLowFoodDrop(state, "5", 40, thresholds).isEmpty());
        // Crosses 32 (40 -> 25)
        assertEquals(OptionalInt.of(40), SituationDetectors.observeLowFoodDrop(state, "5", 25, thresholds));
        // Flat at 25 -> quiet
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "5", 25, thresholds).isEmpty());
        // Crosses 16 (25 -> 10)
        assertEquals(OptionalInt.of(25), SituationDetectors.observeLowFoodDrop(state, "5", 10, thresholds));
        // Still below both -> quiet
        assertTrue(SituationDetectors.observeLowFoodDrop(state, "5", 2, thresholds).isEmpty());
    }
}
