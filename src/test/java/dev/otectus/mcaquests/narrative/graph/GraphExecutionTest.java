package dev.otectus.mcaquests.narrative.graph;

import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.OfferShaping;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.TurnInSpec;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies predictable graph scheduling, negative terminal intent collection, non-destructive
 * graph quarantine/restore, and choice validation guards (HIGH-06, HIGH-12, HIGH-13, MED-08 / T2.3).
 */
class GraphExecutionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static QuestDefinition craftGraphDef(ResourceLocation id) {
        QuestGraphNode start = new QuestGraphNode(
                "start", "node.start", "", "sequential", "all", 0, List.of(0),
                List.of(new NarrativeChoice("yield", "choice.yield", "", Optional.empty(), Optional.empty(),
                        "failed_node", "failure", List.of())),
                List.of(new BranchTransition("done", "all_required_complete", 10, 0L,
                        Optional.empty(), "", List.of())),
                List.of(), "none", List.of());
        QuestGraphNode failed = new QuestGraphNode(
                "failed_node", "node.failed", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "failure", List.of());
        QuestGraphNode done = new QuestGraphNode(
                "done", "node.done", "", "sequential", "all", 0, List.of(),
                List.of(), List.of(), List.of(), "success", List.of());
        QuestGraphDefinition graph = new QuestGraphDefinition("start", List.of(start, failed, done), false);
        QuestNarrativeMeta meta = new QuestNarrativeMeta(
                Optional.empty(), "", List.of(), true, true, "personal", "direct_offer",
                false, "", Optional.of(graph));

        GiverSpec giver = new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE);
        CraftItemObjective craft = new CraftItemObjective(
                new ItemTarget(Optional.of(Items.BREAD), Optional.empty()), 1);
        return new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(), RepeatRule.DEFAULT,
                giver, Map.of(), List.of(craft), List.of(), TurnInSpec.DEFAULT, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), OfferShaping.NONE,
                QuestReputationBlock.NONE, Optional.empty(), Optional.of(meta));
    }

    @Test
    @DisplayName("graph-bearing craft-only quests are included in hasPollingObjectives without triggering escort ticks (HIGH-06)")
    void graphBearingQuestEnablesPollingIndex() {
        PlayerQuestData data = new PlayerQuestData();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("test", "craft_graph");
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Mira"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 10L, OptionalLong.empty(), OptionalInt.empty(),
                1, null, null);
        active.setGraphState(new ActiveGraphState("start", 10L));
        data.add(active);

        assertTrue(data.hasPollingObjectives(),
                "a craft-only or timer-only graph quest must enable the 1 Hz evaluation pass");
        assertFalse(data.hasActiveEscortObjective(),
                "graph presence must not turn on the 20 Hz escort movement loop");
    }

    @Test
    @DisplayName("QuestFailedEvent.Reason appends GRAPH_FAILED at the end preserving all existing ordinals (HIGH-12)")
    void graphFailedReasonPreservesExistingOrdinals() {
        QuestFailedEvent.Reason[] values = QuestFailedEvent.Reason.values();
        assertEquals(QuestFailedEvent.Reason.GIVER_DIED, values[0]);
        assertEquals(QuestFailedEvent.Reason.SITUATION_CLOSED, values[values.length - 2]);
        assertEquals(QuestFailedEvent.Reason.GRAPH_FAILED, values[values.length - 1]);
    }

    @Test
    @DisplayName("collectTerminalIntent queues only FAILURE and ABANDONED on non-quarantined, unclaimed copies (HIGH-12)")
    void terminalIntentCollection() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("test", "term_graph");
        QuestDefinition def = craftGraphDef(id);
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Mira"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 10L, OptionalLong.empty(), OptionalInt.empty(),
                1, null, null);
        ActiveGraphState gs = new ActiveGraphState("failed_node", 20L);
        gs.markOutcome(OutcomeKind.FAILURE);
        active.setGraphState(gs);

        List<QuestGraphEngine.TerminalIntent> intents = new ArrayList<>();
        QuestGraphEngine.collectTerminalIntent(active, def, intents);
        assertEquals(1, intents.size());
        assertEquals(OutcomeKind.FAILURE, intents.get(0).outcome());

        gs.markOutcome(OutcomeKind.ABANDONED);
        intents.clear();
        QuestGraphEngine.collectTerminalIntent(active, def, intents);
        assertEquals(1, intents.size());
        assertEquals(OutcomeKind.ABANDONED, intents.get(0).outcome());

        gs.markOutcome(OutcomeKind.SUCCESS);
        intents.clear();
        QuestGraphEngine.collectTerminalIntent(active, def, intents);
        assertTrue(intents.isEmpty(), "positive completion must not enter negative terminal dispatch");

        gs.markOutcome(OutcomeKind.FAILURE);
        active.setGraphRecovery(new ActiveQuest.GraphRecovery("failed_node", "missing_node", ""));
        QuestGraphEngine.collectTerminalIntent(active, def, intents);
        assertTrue(intents.isEmpty(), "quarantined graph copy must stay paused");
    }

    @Test
    @DisplayName("graph_recovery quarantines missing graph nodes without discarding ActiveGraphState and restores on reload (HIGH-13)")
    void graphRecoveryPreservesAndRestores() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("test", "recover_graph");
        QuestDefinition validDef = craftGraphDef(id);
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Mira"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 10L, OptionalLong.empty(), OptionalInt.empty(),
                1, null, null);
        ActiveGraphState gs = new ActiveGraphState("start", 10L);
        gs.recordChoice("intro", "help");
        gs.commitObjectives(List.of(0));
        gs.markNodeEntered("start");
        active.setGraphState(gs);

        assertFalse(active.save().contains("graph_recovery"), "healthy copy omits graph_recovery");

        active.setGraphRecovery(new ActiveQuest.GraphRecovery("start", "missing_node", "fp1"));
        ActiveQuest reloaded = ActiveQuest.load(active.save());
        assertTrue(reloaded.isGraphQuarantined());
        assertNotNull(reloaded.graphState(), "quarantine must preserve the full ActiveGraphState");
        assertEquals("help", reloaded.graphState().chosenBranches().get("intro"));
        assertTrue(reloaded.graphState().wasNodeEntered("start"));
        assertEquals("missing_node", reloaded.graphRecovery().orElseThrow().reason());

        assertTrue(reloaded.tryRestoreGraphRecovery(validDef), "returning compatible node restores cleanly");
        assertFalse(reloaded.isGraphQuarantined());
        assertEquals("start", reloaded.graphState().currentNodeId());
    }

    @Test
    @DisplayName("selectChoice enforces read-only, active membership, claim, and quarantine gates (MED-08)")
    void selectChoicePreconditionGuards() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("test", "choice_guards");
        QuestDefinition def = craftGraphDef(id);
        PlayerQuestData data = new PlayerQuestData();
        ActiveQuest active = ActiveQuest.create(id, UUID.randomUUID(), Component.literal("Mira"), null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 10L, OptionalLong.empty(), OptionalInt.empty(),
                1, null, null);
        active.setGraphState(new ActiveGraphState("start", 10L));

        assertEquals("not_active",
                QuestGraphEngine.selectChoice(null, data, active, def, "start", "yield").reason());

        data.add(active);
        active.setRewardClaimed(true);
        assertEquals("already_claimed",
                QuestGraphEngine.selectChoice(null, data, active, def, "start", "yield").reason());
        active.setRewardClaimed(false);

        active.setGraphRecovery(new ActiveQuest.GraphRecovery("missing_node", "missing_node", ""));
        active.graphState().transitionTo("missing_node", 20L);
        assertEquals("graph_paused",
                QuestGraphEngine.selectChoice(null, data, active, def, "missing_node", "yield").reason());

        active.setGraphRecovery(null);
        active.graphState().transitionTo("start", 25L);
        assertEquals("node_mismatch",
                QuestGraphEngine.selectChoice(null, data, active, def, "other_node", "yield").reason());
    }
}
