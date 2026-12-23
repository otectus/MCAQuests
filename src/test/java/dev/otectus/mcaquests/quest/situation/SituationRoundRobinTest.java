package dev.otectus.mcaquests.quest.situation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies round-robin cursor rotation in {@link SituationDetectors} so later-joining players
 * are never starved when occupied villages exceed {@code townsteadMaxVillagesPerPass} (MQ-008).
 */
class SituationRoundRobinTest {

    @Test
    @DisplayName("budget=2 over 5 distinct villages visits all 5 fairly across 3 passes and wraps cleanly")
    void roundRobinCoversAllVillagesWithoutStarvation() {
        List<String> villages = List.of("v1", "v2", "v3", "v4", "v5");
        int cursor = 0;

        var pass1 = SituationDetectors.selectRoundRobin(villages, 2, cursor);
        assertEquals(List.of("v1", "v2"), pass1.items());
        cursor = pass1.nextCursor();

        var pass2 = SituationDetectors.selectRoundRobin(villages, 2, cursor);
        assertEquals(List.of("v3", "v4"), pass2.items());
        cursor = pass2.nextCursor();

        var pass3 = SituationDetectors.selectRoundRobin(villages, 2, cursor);
        assertEquals(List.of("v5", "v1"), pass3.items());

        Set<String> covered = new LinkedHashSet<>();
        covered.addAll(pass1.items());
        covered.addAll(pass2.items());
        covered.addAll(pass3.items());
        assertEquals(Set.of("v1", "v2", "v3", "v4", "v5"), covered);
    }
}
