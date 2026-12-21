package dev.otectus.mcaquests.compat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link McaCompat#resolveVillageFoodCount} distinguishes "no observable food storage" from
 * "loaded storage containers currently holding 0 food" (2.0.4).
 */
class McaVillageFoodCountTest {

    @Test
    @DisplayName("village with no storage buildings and empty tax buffer reports empty, never 0")
    void noStorageBuildingWithEmptyBufferIsEmpty() {
        assertTrue(McaCompat.resolveVillageFoodCount(false, true, 0, 0L, 0L).isEmpty());
    }

    @Test
    @DisplayName("village with no storage buildings still reports positive edible tax buffer")
    void noStorageBuildingWithEdibleBufferReportsBuffer() {
        assertEquals(OptionalInt.of(12), McaCompat.resolveVillageFoodCount(false, true, 0, 0L, 12L));
    }

    @Test
    @DisplayName("unreadable or unloaded storage building reports empty instead of undercounting")
    void unreadableStorageIsEmpty() {
        assertTrue(McaCompat.resolveVillageFoodCount(true, false, 2, 10L, 0L).isEmpty());
        assertTrue(McaCompat.resolveVillageFoodCount(true, false, 0, 0L, 8L).isEmpty());
    }

    @Test
    @DisplayName("loaded storage building with containers sums container food and buffer food")
    void loadedStorageContainersReportTotal() {
        assertEquals(OptionalInt.of(0), McaCompat.resolveVillageFoodCount(true, true, 4, 0L, 0L));
        assertEquals(OptionalInt.of(38), McaCompat.resolveVillageFoodCount(true, true, 4, 32L, 6L));
    }

    @Test
    @DisplayName("storage building with zero observed containers falls back to positive buffer or empty")
    void storageBuildingWithoutContainersDoesNotFabricateZero() {
        assertTrue(McaCompat.resolveVillageFoodCount(true, true, 0, 0L, 0L).isEmpty());
        assertEquals(OptionalInt.of(5), McaCompat.resolveVillageFoodCount(true, true, 0, 0L, 5L));
    }
}
