package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.support.Guides;
import dev.otectus.mcaquests.support.TestBootstrap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which task the world marker stands on (1.9.0).
 *
 * <p>Before 1.9.0 these tests held the opposite policy: a quest that could not name a place was left
 * out, and the first quest that could took the marker even when the player was following another one.
 * That substitution is what the Wayfinder update removes (findings W01, W02), so the old tests were
 * rewritten, deliberately, to the new rule.
 */
class GuidanceSelectionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final TaskGuide FORTRESS = Guides.task("nether_relay", Guides.place("Fortress", 300, -40));
    private static final TaskGuide BREAD = Guides.placeless("bread_for_the_apprentice");

    @Test
    @DisplayName("G02: a followed task with no place keeps the marker; no other task takes it")
    void focusIsNeverSubstituted() {
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(List.of(BREAD, FORTRESS), GuidanceMode.FOCUS, 0, -1);

        assertEquals(Optional.of(BREAD), snapshot.primaryTask(), "the followed task is the primary task");
        assertEquals(Optional.empty(), snapshot.primaryGuidance(),
                "with no place there is no marker, and the fortress does not take its place");
        assertEquals(List.of(BREAD, FORTRESS), snapshot.tasks());
    }

    @Test
    @DisplayName("W06: a task with nothing to point at is carried, not left out")
    void placelessTasksAreCarried() {
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(List.of(BREAD), GuidanceMode.AUTO, 0, 0);

        assertEquals(List.of(BREAD), snapshot.tasks(), "its action line still reaches the tracker");
        assertTrue(snapshot.all().isEmpty(), "and it adds no place to the map");
    }

    @Test
    @DisplayName("G01: guidance off marks nothing and sends no place at all")
    void offMeansOff() {
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(List.of(FORTRESS, BREAD), GuidanceMode.OFF, 0, 0);

        assertEquals(-1, snapshot.primary());
        assertEquals(Optional.empty(), snapshot.primaryTask());
        assertTrue(snapshot.all().isEmpty(),
                "no coordinates travel for a player who asked not to be led; hiding them is not enough");
        assertEquals(2, snapshot.tasks().size(), "the journal still answers");
        assertEquals(GuidanceMode.OFF, snapshot.mode());
    }

    @Test
    @DisplayName("recommendations mark the recommended task, or nothing when there is none")
    void autoMarksTheRecommendation() {
        assertEquals(Optional.of(FORTRESS),
                GuidanceSnapshot.select(List.of(BREAD, FORTRESS), GuidanceMode.AUTO, -1, 1).primaryTask());
        assertEquals(Optional.empty(),
                GuidanceSnapshot.select(List.of(BREAD, FORTRESS), GuidanceMode.AUTO, -1, -1).primaryTask());
    }

    @Test
    @DisplayName("no tasks under recommendations is the empty snapshot, which takes a marker away")
    void noTasks() {
        assertSame(GuidanceSnapshot.EMPTY, GuidanceSnapshot.select(List.of(), GuidanceMode.AUTO, -1, -1));
        assertEquals(GuidanceMode.OFF, GuidanceSnapshot.select(List.of(), GuidanceMode.OFF, -1, -1).mode(),
                "a player with guidance off is told so even with nothing to show");
    }

    @Test
    @DisplayName("the cap never drops the primary task, and says how many it left out")
    void capKeepsThePrimary() {
        List<TaskGuide> many = new ArrayList<>();
        for (int i = 0; i < GuidanceSnapshot.MAX_TASKS + 10; i++) {
            many.add(Guides.placeless("q" + i));
        }
        int followed = GuidanceSnapshot.MAX_TASKS + 5;
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(many, GuidanceMode.FOCUS, followed, -1);

        assertEquals(GuidanceSnapshot.MAX_TASKS, snapshot.tasks().size());
        assertEquals(10, snapshot.hidden());
        assertEquals(Optional.of(many.get(followed)), snapshot.primaryTask());
    }

    @Test
    @DisplayName("an out-of-range marker index reads as nothing marked rather than throwing")
    void outOfRangePrimaryIsClamped() {
        GuidanceSnapshot snapshot = new GuidanceSnapshot(List.of(FORTRESS), 7, GuidanceMode.FOCUS, 0);
        assertEquals(-1, snapshot.primary());
        assertEquals(Optional.empty(), snapshot.primaryGuidance());
    }

    @Test
    @DisplayName("a task's place is identified by its accepted copy, not only by quest and giver")
    void spatialCarriesTheInstance() {
        ActiveGuidance place = FORTRESS.spatial().orElseThrow();
        assertEquals(FORTRESS.instanceKey(), place.instanceKey());
        assertEquals(FORTRESS.verb(), place.verb());
    }

    @Test
    @DisplayName("a paused task with a remembered place still sends no marker when guidance is off")
    void pausedTaskIsStillATask() {
        TaskGuide paused = Guides.task("paused_quest", Optional.empty(), ExecutionStatus.PAUSED);
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(List.of(paused), GuidanceMode.FOCUS, 0, -1);
        assertEquals(Optional.of(paused), snapshot.primaryTask());
        assertTrue(snapshot.all().isEmpty());
    }
}
