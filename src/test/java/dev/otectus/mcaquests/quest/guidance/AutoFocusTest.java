package dev.otectus.mcaquests.quest.guidance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** G03: recommendations are deterministic and do not jump between tasks on small changes. */
class AutoFocusTest {

    private static AutoFocus.Candidate c(String key, AutoFocus.Tier tier) {
        return new AutoFocus.Candidate(key, tier);
    }

    @Test
    @DisplayName("the best tier wins, and quest-log order breaks a tie")
    void deterministic() {
        List<AutoFocus.Candidate> candidates = List.of(c("a", AutoFocus.Tier.ACTIONABLE),
                c("b", AutoFocus.Tier.NEARBY), c("c", AutoFocus.Tier.NEARBY));
        AutoFocus.Choice choice = AutoFocus.choose(candidates, null, 0L, 0L);
        assertEquals(1, choice.index());
        assertTrue(choice.switched());
    }

    @Test
    @DisplayName("a pick stands against an equal tier, however the distances change")
    void stickyAgainstEquals() {
        List<AutoFocus.Candidate> candidates = List.of(c("a", AutoFocus.Tier.NEARBY), c("b", AutoFocus.Tier.NEARBY));
        AutoFocus.Choice choice = AutoFocus.choose(candidates, "b", 0L, 10_000L);
        assertEquals(1, choice.index());
        assertFalse(choice.switched());
    }

    @Test
    @DisplayName("a better tier replaces the pick only after it has stood a while")
    void dwellBeforeSwitching() {
        List<AutoFocus.Candidate> candidates = List.of(c("a", AutoFocus.Tier.READY_HERE), c("b", AutoFocus.Tier.NEARBY));
        assertEquals(1, AutoFocus.choose(candidates, "b", 0L, AutoFocus.DWELL_TICKS - 1).index());
        AutoFocus.Choice later = AutoFocus.choose(candidates, "b", 0L, AutoFocus.DWELL_TICKS);
        assertEquals(0, later.index());
        assertTrue(later.switched());
    }

    @Test
    @DisplayName("somebody in danger takes over at once")
    void urgentPreempts() {
        List<AutoFocus.Candidate> candidates = List.of(c("a", AutoFocus.Tier.URGENT), c("b", AutoFocus.Tier.NEARBY));
        assertEquals(0, AutoFocus.choose(candidates, "b", 0L, 1L).index());
    }

    @Test
    @DisplayName("a pick that can no longer be worked on gives way at once")
    void stuckGivesWay() {
        List<AutoFocus.Candidate> candidates = List.of(c("a", AutoFocus.Tier.ACTIONABLE), c("b", AutoFocus.Tier.STUCK));
        assertEquals(0, AutoFocus.choose(candidates, "b", 0L, 1L).index());
    }

    @Test
    @DisplayName("a pick that is no longer a task is replaced")
    void vanishedPick() {
        AutoFocus.Choice choice = AutoFocus.choose(List.of(c("a", AutoFocus.Tier.WAITING)), "gone", 0L, 1L);
        assertEquals(0, choice.index());
        assertTrue(choice.switched());
        assertEquals(-1, AutoFocus.choose(List.of(), "gone", 0L, 1L).index());
    }
}
