package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.compat.VillageFoodReading;
import dev.otectus.mcaquests.compat.VillageFoodReading.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pantry orders read village food without mistaking an unreadable granary for an empty one (2.0.5). */
class PantryFoodReadingTest {

    private static VillageFoodReading reading(Status status, int food) {
        return new VillageFoodReading(status, food, -1, 1, 4, status == Status.COMPLETE ? 4 : 3, 1L, "test");
    }

    @Test
    @DisplayName("no granary is 0 food, so villages without storage still post pantry orders")
    void absentIsZero() {
        assertEquals(OptionalInt.of(0), VillageEconomy.pantryFood(reading(Status.ABSENT, 0)));
    }

    @Test
    @DisplayName("a complete reading is used as read, including a real zero")
    void completeIsUsed() {
        assertEquals(OptionalInt.of(40), VillageEconomy.pantryFood(reading(Status.COMPLETE, 40)));
        assertEquals(OptionalInt.of(0), VillageEconomy.pantryFood(reading(Status.COMPLETE, 0)));
    }

    @Test
    @DisplayName("a partial or unavailable reading skips the observation instead of ordering against 0")
    void unreadableSkips() {
        assertTrue(VillageEconomy.pantryFood(reading(Status.PARTIAL, 0)).isEmpty());
        assertTrue(VillageEconomy.pantryFood(VillageFoodReading.unavailable("x")).isEmpty());
    }
}
