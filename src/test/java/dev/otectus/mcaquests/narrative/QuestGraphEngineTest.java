package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.graph.ActiveGraphState;
import dev.otectus.mcaquests.narrative.graph.BranchTransition;
import dev.otectus.mcaquests.narrative.graph.DelayedConsequenceSavedData;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.NarrativeConsequenceSpec;
import dev.otectus.mcaquests.narrative.graph.OutcomeKind;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestGraphEngineTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("valid DAG passes validation while cycles and broken targets fail clearly")
    void graphValidation() {
        QuestGraphNode start = new QuestGraphNode(
                "start", "node.start", "", "sequential", "all", 0, List.of(0),
                List.of(new NarrativeChoice("negotiate", "choice.neg", "", Optional.empty(), Optional.empty(),
                        "settled", "negotiated", List.of())),
                List.of(new BranchTransition("resolved", "all_required_complete", 10, 0L,
                        Optional.empty(), "", List.of())),
                List.of(), "none", List.of());
        QuestGraphNode settled = new QuestGraphNode(
                "settled", "node.settled", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "negotiated", List.of());
        QuestGraphNode resolved = new QuestGraphNode(
                "resolved", "node.resolved", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "success", List.of());

        QuestGraphDefinition valid = new QuestGraphDefinition("start", List.of(start, settled, resolved), true);
        assertTrue(valid.validate(1).isEmpty(), "Valid DAG should produce no validation errors");

        QuestGraphNode loopA = new QuestGraphNode(
                "a", "a", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(new BranchTransition("b", "condition_met", 1, 0L, Optional.empty(), "", List.of())),
                List.of(), "none", List.of());
        QuestGraphNode loopB = new QuestGraphNode(
                "b", "b", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(new BranchTransition("a", "condition_met", 1, 0L, Optional.empty(), "", List.of())),
                List.of(), "none", List.of());
        QuestGraphDefinition cyclic = new QuestGraphDefinition("a", List.of(loopA, loopB), false);
        List<String> cycleErrors = cyclic.validate(1);
        assertFalse(cycleErrors.isEmpty());
        assertTrue(cycleErrors.stream().anyMatch(e -> e.contains("cycle detected")));
    }

    @Test
    @DisplayName("active graph state and delayed consequences survive NBT round-trips")
    void activeGraphAndDelayedConsequenceRoundTrip() {
        ActiveGraphState state = new ActiveGraphState("start", 100L);
        state.applySubstitution(0, 2);
        state.recordChoice("start", "negotiate");
        state.transitionTo("settled", 450L);
        state.markOutcome(OutcomeKind.NEGOTIATED);

        ActiveGraphState reloaded = ActiveGraphState.load(state.save());
        assertEquals("settled", reloaded.currentNodeId());
        assertEquals(OutcomeKind.NEGOTIATED, reloaded.resolvedOutcome());
        assertTrue(reloaded.isObjectiveDisabled(0));
        assertEquals(2, reloaded.substitutedObjectives().get(0));
        assertEquals("negotiate", reloaded.chosenBranches().get("start"));
        assertEquals(List.of("start", "settled"), reloaded.visitedNodes());

        DelayedConsequenceSavedData delayed = new DelayedConsequenceSavedData();
        delayed.schedule(new DelayedConsequenceSavedData.Entry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "emergent_arc"),
                UUID.randomUUID(),
                OptionalInt.of(5),
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                5000L,
                new NarrativeConsequenceSpec(2400L, "trade_boomed", 25, -20, "commerce",
                        15, "mcaquests:merchant_expansion", "known_truce", "msg.key")));
        DelayedConsequenceSavedData reloadedDelayed = DelayedConsequenceSavedData.load(
                delayed.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertEquals(1, reloadedDelayed.size());
        assertTrue(reloadedDelayed.selectDueForWorld(4000L, 10).isEmpty());
        List<DelayedConsequenceSavedData.Entry> due = reloadedDelayed.selectDueForWorld(5000L, 10);
        assertEquals(1, due.size());
        assertEquals("trade_boomed", due.get(0).spec().outcomeTag());
        assertEquals(1, reloadedDelayed.size(), "selection must be non-destructive until acknowledged");
        assertTrue(reloadedDelayed.markWorldApplying(due.get(0).id()));
        reloadedDelayed.markWorldDone(due.get(0).id());
        assertEquals(1, reloadedDelayed.size(), "personal phase stays retained until player acknowledges");
        reloadedDelayed.acknowledgePersonal(due.get(0).id());
        assertEquals(0, reloadedDelayed.size());
    }
}
