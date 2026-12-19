package dev.otectus.mcaquests.narrative.graph;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestGraphLifecycleTest {

    @Test
    void choiceWithoutTransitionCannotBeAnsweredAgainAfterReload() {
        var state = new ActiveGraphState("decision", 20L);
        state.setChoicePending(true);
        assertFalse(state.choiceAnswered());
        state.recordChoice("decision", "accept");
        assertTrue(ActiveGraphState.load(state.save()).choiceAnswered());
        state.transitionTo("next", 30L);
        assertFalse(state.choiceAnswered());
    }

    @Test
    void liveAlternativeDoesNotAddEarlierInventorySnapshotsToTheBill() {
        var active = Set.of(1, 2);
        var previous = Set.of(0);
        for (int held : active) {
            var decision = new QuestGraphEngine.ObjectiveDecision(active, Set.of(held), previous,
                    ObjectiveMode.ANY, 1);
            assertEquals(Set.of(0, held), decision.completionIndices());
            assertEquals(decision.completionIndices(), decision.visibleIndices());
        }
    }

    @Test
    void alternativesAreSelectedDeterministicallyByObjectiveIndex() {
        Set<Integer> eligible = new LinkedHashSet<>(List.of(8, 5, 2));
        Set<Integer> satisfied = Set.of(8, 5, 2);

        assertEquals(Set.of(2), QuestGraphEngine.selectSatisfiedIndices(
                ObjectiveMode.ANY, 1, eligible, satisfied));
        assertEquals(new LinkedHashSet<>(List.of(2, 5)), QuestGraphEngine.selectSatisfiedIndices(
                ObjectiveMode.WEIGHTED, 2, eligible, satisfied));
        assertTrue(QuestGraphEngine.selectSatisfiedIndices(
                ObjectiveMode.ALL, 3, eligible, Set.of(2, 5)).isEmpty());
    }

    @Test
    void commitmentsAndEntryReceiptsSurviveReloadWithoutReplaying() {
        ActiveGraphState state = new ActiveGraphState("entry", 40L);
        assertTrue(state.markNodeEntered("entry"));
        assertFalse(state.markNodeEntered("entry"));
        assertTrue(state.commitObjectives(List.of(4, 1)));
        state.transitionTo("terminal", 80L);
        assertTrue(state.markNodeEntered("terminal"));

        CompoundTag saved = state.save();
        ActiveGraphState loaded = ActiveGraphState.load(saved);

        assertEquals(Set.of(1, 4), loaded.committedObjectiveIndices());
        assertTrue(loaded.wasNodeEntered("entry"));
        assertTrue(loaded.wasNodeEntered("terminal"));
        assertFalse(loaded.markNodeEntered("terminal"));
        assertFalse(loaded.commitObjectives(List.of(1, 4)));
        loaded.transitionTo("entry", 100L);
        assertTrue(loaded.markNodeEntered("entry"));
        assertFalse(loaded.markNodeEntered("entry"));
    }
}
