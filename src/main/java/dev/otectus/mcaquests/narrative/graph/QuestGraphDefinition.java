package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.network.QuestWireLimits;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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

    /** Structured graph validation issue carrying field path and reason (T3.1, HV-04). */
    public record GraphIssue(String fieldPath, String reason) {
    }

    public static final Codec<QuestGraphDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            QuestWireLimits.boundedRequiredCodec(QuestWireLimits.MAX_NODE_ID_CHARS, "graph.entry")
                    .fieldOf("entry").forGetter(QuestGraphDefinition::entryNodeId),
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
     * Validates structural integrity: bounded non-blank IDs (128 UTF-16 code units), unique node and
     * per-node choice IDs, supported execution/objective/outcome/trigger enums, existing entry and
     * outgoing targets, objective and substitution bounds (including zero-sized lists), iterative
     * cycle detection, and terminal reachability (MED-09, MED-10).
     */
    public List<String> validate(int objectiveCount) {
        List<GraphIssue> detailed = validateDetailed(objectiveCount);
        List<String> out = new ArrayList<>(detailed.size());
        for (GraphIssue issue : detailed) {
            out.add(issue.reason());
        }
        return out;
    }

    public List<GraphIssue> validateDetailed(int objectiveCount) {
        List<GraphIssue> issues = new ArrayList<>();
        if (nodes == null || nodes.isEmpty()) {
            issues.add(new GraphIssue("narrative.graph.nodes", "graph has no nodes"));
            return issues;
        }
        if (!QuestWireLimits.isValidRequiredId(entryNodeId, QuestWireLimits.MAX_NODE_ID_CHARS)) {
            issues.add(new GraphIssue("narrative.graph.entry",
                    entryNodeId == null || entryNodeId.isBlank()
                            ? "entry node id must not be blank"
                            : "entry node id exceeds " + QuestWireLimits.MAX_NODE_ID_CHARS + " UTF-16 code units"));
        }

        Map<String, QuestGraphNode> byId = new LinkedHashMap<>();
        for (int nIdx = 0; nIdx < nodes.size(); nIdx++) {
            QuestGraphNode node = nodes.get(nIdx);
            String nodePath = "narrative.graph.nodes[" + nIdx + "]";
            if (node.nodeId() == null || node.nodeId().isBlank()) {
                issues.add(new GraphIssue(nodePath + ".id", "graph node has blank id"));
                continue;
            }
            if (node.nodeId().length() > QuestWireLimits.MAX_NODE_ID_CHARS) {
                issues.add(new GraphIssue(nodePath + ".id",
                        "node id '" + node.nodeId() + "' exceeds "
                                + QuestWireLimits.MAX_NODE_ID_CHARS + " UTF-16 code units"));
            }
            if (byId.put(node.nodeId(), node) != null) {
                issues.add(new GraphIssue(nodePath + ".id", "duplicate node id '" + node.nodeId() + "'"));
            }
            if (!NodeExecutionMode.isSupportedName(node.executionModeName())) {
                issues.add(new GraphIssue(nodePath + ".execution_mode",
                        "node '" + node.nodeId() + "' has unsupported execution_mode '"
                                + node.executionModeName() + "'"));
            }
            if (!ObjectiveMode.isSupportedName(node.objectiveModeName())) {
                issues.add(new GraphIssue(nodePath + ".objective_mode",
                        "node '" + node.nodeId() + "' has unsupported objective_mode '"
                                + node.objectiveModeName() + "'"));
            }
            if (!OutcomeKind.isSupportedName(node.terminalOutcomeName())) {
                issues.add(new GraphIssue(nodePath + ".terminal_outcome",
                        "node '" + node.nodeId() + "' has unsupported terminal_outcome '"
                                + node.terminalOutcomeName() + "'"));
            }
            if (node.requiredObjectiveCount() < 0) {
                issues.add(new GraphIssue(nodePath + ".required_count",
                        "node '" + node.nodeId() + "' has negative required_count " + node.requiredObjectiveCount()));
            }
            for (int i = 0; i < node.objectiveIndices().size(); i++) {
                int idx = node.objectiveIndices().get(i);
                if (idx < 0 || idx >= objectiveCount) {
                    issues.add(new GraphIssue(nodePath + ".objective_indices[" + i + "]",
                            "node '" + node.nodeId() + "' references out-of-range objective index " + idx
                                    + " (quest has " + objectiveCount + " objective(s))"));
                }
            }
            for (int s = 0; s < node.substitutions().size(); s++) {
                ObjectiveSubstitutionRule sub = node.substitutions().get(s);
                String subPath = nodePath + ".substitutions[" + s + "]";
                if (sub.targetObjectiveIndex() < 0 || sub.targetObjectiveIndex() >= objectiveCount) {
                    issues.add(new GraphIssue(subPath + ".target_objective",
                            "node '" + node.nodeId() + "' substitution has invalid target_objective "
                                    + sub.targetObjectiveIndex()));
                }
                if (sub.replacementObjectiveIndex() >= 0 && sub.replacementObjectiveIndex() >= objectiveCount) {
                    issues.add(new GraphIssue(subPath + ".replacement_objective",
                            "node '" + node.nodeId() + "' substitution has invalid replacement_objective "
                                    + sub.replacementObjectiveIndex()));
                }
            }
        }

        if (entryNodeId == null || !byId.containsKey(entryNodeId)) {
            issues.add(new GraphIssue("narrative.graph.entry", "entry node '" + entryNodeId + "' not found"));
            return issues;
        }

        for (int nIdx = 0; nIdx < nodes.size(); nIdx++) {
            QuestGraphNode node = nodes.get(nIdx);
            String nodePath = "narrative.graph.nodes[" + nIdx + "]";
            Set<String> choiceIds = new HashSet<>();
            for (int cIdx = 0; cIdx < node.choices().size(); cIdx++) {
                NarrativeChoice choice = node.choices().get(cIdx);
                String choicePath = nodePath + ".choices[" + cIdx + "]";
                if (choice.choiceId() == null || choice.choiceId().isBlank()) {
                    issues.add(new GraphIssue(choicePath + ".id",
                            "node '" + node.nodeId() + "' has blank choice id"));
                } else {
                    if (choice.choiceId().length() > QuestWireLimits.MAX_CHOICE_ID_CHARS) {
                        issues.add(new GraphIssue(choicePath + ".id",
                                "choice '" + choice.choiceId() + "' on node '" + node.nodeId()
                                        + "' exceeds " + QuestWireLimits.MAX_CHOICE_ID_CHARS + " UTF-16 code units"));
                    }
                    if (!choiceIds.add(choice.choiceId())) {
                        issues.add(new GraphIssue(choicePath + ".id",
                                "node '" + node.nodeId() + "' has duplicate choice id '" + choice.choiceId() + "'"));
                    }
                }
                if (!OutcomeKind.isSupportedName(choice.outcomeName())) {
                    issues.add(new GraphIssue(choicePath + ".outcome",
                            "choice '" + choice.choiceId() + "' on node '" + node.nodeId()
                                    + "' has unsupported outcome '" + choice.outcomeName() + "'"));
                }
                if (choice.nextNodeId() != null && !choice.nextNodeId().isBlank()) {
                    if (choice.nextNodeId().length() > QuestWireLimits.MAX_NODE_ID_CHARS) {
                        issues.add(new GraphIssue(choicePath + ".next_node",
                                "choice '" + choice.choiceId() + "' on node '" + node.nodeId()
                                        + "' next_node exceeds " + QuestWireLimits.MAX_NODE_ID_CHARS
                                        + " UTF-16 code units"));
                    }
                    if (!byId.containsKey(choice.nextNodeId())) {
                        issues.add(new GraphIssue(choicePath + ".next_node",
                                "choice '" + choice.choiceId() + "' on node '" + node.nodeId()
                                        + "' targets missing node '" + choice.nextNodeId() + "'"));
                    }
                }
            }
            for (int tIdx = 0; tIdx < node.transitions().size(); tIdx++) {
                BranchTransition tr = node.transitions().get(tIdx);
                String trPath = nodePath + ".transitions[" + tIdx + "]";
                if (!TransitionTrigger.isSupportedName(tr.triggerName())) {
                    issues.add(new GraphIssue(trPath + ".trigger",
                            "transition on node '" + node.nodeId() + "' has unsupported trigger '"
                                    + tr.triggerName() + "'"));
                }
                if (tr.elapsedTicksRequired() < 0) {
                    issues.add(new GraphIssue(trPath + ".elapsed_ticks",
                            "transition on node '" + node.nodeId() + "' has negative elapsed_ticks "
                                    + tr.elapsedTicksRequired()));
                }
                if (tr.trigger() == TransitionTrigger.OBJECTIVE_COMPLETE
                        && (tr.objectiveIndex() < 0 || tr.objectiveIndex() >= objectiveCount)) {
                    issues.add(new GraphIssue(trPath + ".objective_index",
                            "transition on node '" + node.nodeId() + "' references out-of-range objective_index "
                                    + tr.objectiveIndex()));
                } else if (tr.objectiveIndex() >= objectiveCount) {
                    issues.add(new GraphIssue(trPath + ".objective_index",
                            "transition on node '" + node.nodeId() + "' references out-of-range objective_index "
                                    + tr.objectiveIndex()));
                }
                if (tr.targetNodeId() == null || tr.targetNodeId().isBlank()) {
                    issues.add(new GraphIssue(trPath + ".target",
                            "transition on node '" + node.nodeId() + "' has blank target"));
                } else {
                    if (tr.targetNodeId().length() > QuestWireLimits.MAX_NODE_ID_CHARS) {
                        issues.add(new GraphIssue(trPath + ".target",
                                "transition on node '" + node.nodeId() + "' target exceeds "
                                        + QuestWireLimits.MAX_NODE_ID_CHARS + " UTF-16 code units"));
                    }
                    if (!byId.containsKey(tr.targetNodeId())) {
                        issues.add(new GraphIssue(trPath + ".target",
                                "transition on node '" + node.nodeId()
                                        + "' targets missing node '" + tr.targetNodeId() + "'"));
                    }
                }
            }
        }

        // Iterative explicit-stack 3-color DFS: detects cycles and terminal reachability safely even
        // on deeply nested graphs without risking JVM StackOverflowError (T3.1).
        Map<String, Integer> state = new HashMap<>();
        boolean[] sawTerminal = new boolean[]{false};
        detectCyclesIterative(entryNodeId, byId, state, sawTerminal, issues);
        if (!sawTerminal[0]) {
            issues.add(new GraphIssue("narrative.graph",
                    "no terminal node reachable from entry node '" + entryNodeId + "'"));
        }
        for (String nodeId : byId.keySet()) {
            if (!state.containsKey(nodeId)) {
                issues.add(new GraphIssue("narrative.graph.nodes",
                        "unreachable graph branch node '" + nodeId + "' from entry node '" + entryNodeId + "'"));
            }
        }
        return issues;
    }

    private record TraversalFrame(String nodeId, Iterator<String> outgoing) {
    }

    private static void detectCyclesIterative(String entryNodeId,
                                              Map<String, QuestGraphNode> byId,
                                              Map<String, Integer> state,
                                              boolean[] sawTerminal,
                                              List<GraphIssue> issues) {
        Deque<TraversalFrame> stack = new ArrayDeque<>();
        state.put(entryNodeId, 1);
        stack.push(new TraversalFrame(entryNodeId, outgoingOf(byId.get(entryNodeId), byId, sawTerminal).iterator()));

        while (!stack.isEmpty()) {
            TraversalFrame top = stack.peek();
            if (top.outgoing.hasNext()) {
                String next = top.outgoing.next();
                Integer mark = state.get(next);
                if (Integer.valueOf(1).equals(mark)) {
                    issues.add(new GraphIssue("narrative.graph",
                            "cycle detected reaching node '" + next + "'"));
                } else if (mark == null) {
                    state.put(next, 1);
                    stack.push(new TraversalFrame(next, outgoingOf(byId.get(next), byId, sawTerminal).iterator()));
                }
            } else {
                state.put(top.nodeId, 2);
                stack.pop();
            }
        }
    }

    private static Set<String> outgoingOf(QuestGraphNode node, Map<String, QuestGraphNode> byId,
                                          boolean[] sawTerminal) {
        Set<String> outgoing = new LinkedHashSet<>();
        if (node == null) {
            return outgoing;
        }
        if (node.isTerminal()) {
            sawTerminal[0] = true;
        }
        for (NarrativeChoice c : node.choices()) {
            if (c.nextNodeId() != null && !c.nextNodeId().isBlank()) {
                if (byId.containsKey(c.nextNodeId())) {
                    outgoing.add(c.nextNodeId());
                }
            } else if (c.outcome().isTerminal()) {
                sawTerminal[0] = true;
            }
        }
        for (BranchTransition t : node.transitions()) {
            if (t.targetNodeId() != null && byId.containsKey(t.targetNodeId())) {
                outgoing.add(t.targetNodeId());
            }
        }
        return outgoing;
    }
}
