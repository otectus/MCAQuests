package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Branching directed quest graph definition attached optionally to a {@code QuestDefinition}.
 */
public record QuestGraphDefinition(
        String entryNodeId,
        List<QuestGraphNode> nodes,
        boolean allowDynamicSubstitution) {

    public static final Codec<QuestGraphDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("entry").forGetter(QuestGraphDefinition::entryNodeId),
            QuestGraphNode.CODEC.listOf().fieldOf("nodes").forGetter(QuestGraphDefinition::nodes),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_dynamic_substitution", true)
                    .forGetter(QuestGraphDefinition::allowDynamicSubstitution)
    ).apply(instance, QuestGraphDefinition::new));

    public Optional<QuestGraphNode> node(String nodeId) {
        if (nodeId == null || nodeId.isEmpty()) {
            return Optional.empty();
        }
        for (QuestGraphNode node : nodes) {
            if (node.nodeId().equals(nodeId)) {
                return Optional.of(node);
            }
        }
        return Optional.empty();
    }

    /**
     * Validates structural integrity: unique node IDs, existing entry node, valid outgoing edges,
     * objective index bounds, absence of directed cycles, and reachability of a terminal node.
     */
    public List<String> validate(int objectiveCount) {
        List<String> errors = new ArrayList<>();
        if (nodes.isEmpty()) {
            errors.add("graph has no nodes");
            return errors;
        }
        Map<String, QuestGraphNode> byId = new LinkedHashMap<>();
        for (QuestGraphNode node : nodes) {
            if (node.nodeId() == null || node.nodeId().isBlank()) {
                errors.add("graph node has blank id");
                continue;
            }
            if (byId.put(node.nodeId(), node) != null) {
                errors.add("duplicate node id '" + node.nodeId() + "'");
            }
            for (int idx : node.objectiveIndices()) {
                if (idx < 0 || (objectiveCount > 0 && idx >= objectiveCount)) {
                    errors.add("node '" + node.nodeId() + "' references out-of-range objective index " + idx);
                }
            }
            for (ObjectiveSubstitutionRule sub : node.substitutions()) {
                if (sub.targetObjectiveIndex() < 0
                        || (objectiveCount > 0 && sub.targetObjectiveIndex() >= objectiveCount)) {
                    errors.add("node '" + node.nodeId() + "' substitution has invalid target_objective "
                            + sub.targetObjectiveIndex());
                }
                if (sub.replacementObjectiveIndex() >= 0 && objectiveCount > 0
                        && sub.replacementObjectiveIndex() >= objectiveCount) {
                    errors.add("node '" + node.nodeId() + "' substitution has invalid replacement_objective "
                            + sub.replacementObjectiveIndex());
                }
            }
        }
        if (!byId.containsKey(entryNodeId)) {
            errors.add("entry node '" + entryNodeId + "' not found");
            return errors;
        }
        for (QuestGraphNode node : nodes) {
            for (NarrativeChoice choice : node.choices()) {
                if (!choice.nextNodeId().isBlank() && !byId.containsKey(choice.nextNodeId())) {
                    errors.add("choice '" + choice.choiceId() + "' on node '" + node.nodeId()
                            + "' targets missing node '" + choice.nextNodeId() + "'");
                }
            }
            for (BranchTransition tr : node.transitions()) {
                if (!byId.containsKey(tr.targetNodeId())) {
                    errors.add("transition on node '" + node.nodeId()
                            + "' targets missing node '" + tr.targetNodeId() + "'");
                }
            }
        }
        // DFS cycle check + terminal reachability check
        Map<String, Integer> state = new HashMap<>();
        boolean[] sawTerminal = new boolean[]{false};
        detectCycles(entryNodeId, byId, state, sawTerminal, errors);
        if (!sawTerminal[0]) {
            errors.add("no terminal node reachable from entry node '" + entryNodeId + "'");
        }
        for (String nodeId : byId.keySet()) {
            if (!state.containsKey(nodeId)) {
                errors.add("unreachable graph branch node '" + nodeId + "' from entry node '" + entryNodeId + "'");
            }
        }
        return errors;
    }

    private static void detectCycles(String nodeId, Map<String, QuestGraphNode> byId,
                                     Map<String, Integer> state, boolean[] sawTerminal, List<String> errors) {
        Integer mark = state.get(nodeId);
        if (Integer.valueOf(1).equals(mark)) {
            errors.add("cycle detected reaching node '" + nodeId + "'");
            return;
        }
        if (Integer.valueOf(2).equals(mark)) {
            return;
        }
        state.put(nodeId, 1);
        QuestGraphNode node = byId.get(nodeId);
        if (node != null) {
            if (node.isTerminal()) {
                sawTerminal[0] = true;
            }
            Set<String> outgoing = new HashSet<>();
            for (NarrativeChoice c : node.choices()) {
                if (!c.nextNodeId().isBlank()) {
                    outgoing.add(c.nextNodeId());
                } else if (c.outcome().isTerminal()) {
                    sawTerminal[0] = true;
                }
            }
            for (BranchTransition t : node.transitions()) {
                outgoing.add(t.targetNodeId());
            }
            for (String next : outgoing) {
                if (byId.containsKey(next)) {
                    detectCycles(next, byId, state, sawTerminal, errors);
                }
            }
        }
        state.put(nodeId, 2);
    }
}
