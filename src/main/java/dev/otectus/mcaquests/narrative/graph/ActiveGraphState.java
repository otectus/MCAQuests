package dev.otectus.mcaquests.narrative.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-accepted-quest persistent branching graph state stored optionally inside {@code ActiveQuest}.
 */
public final class ActiveGraphState {

    private String currentNodeId;
    private long enteredNodeTick;
    private final List<String> visitedNodes = new ArrayList<>();
    private final Set<Integer> disabledObjectiveIndices = new LinkedHashSet<>();
    private final Map<Integer, Integer> substitutedObjectives = new LinkedHashMap<>();
    private final Map<String, String> chosenBranches = new LinkedHashMap<>();
    private final Set<Integer> committedObjectiveIndices = new LinkedHashSet<>();
    private final Set<String> enteredNodes = new LinkedHashSet<>();
    private String resolvedOutcome = OutcomeKind.NONE.serializedName();
    private boolean choicePending;

    public ActiveGraphState(String currentNodeId, long enteredNodeTick) {
        this.currentNodeId = currentNodeId == null ? "" : currentNodeId;
        this.enteredNodeTick = enteredNodeTick;
        if (!this.currentNodeId.isEmpty()) {
            this.visitedNodes.add(this.currentNodeId);
        }
    }

    public String currentNodeId() { return currentNodeId; }
    public long enteredNodeTick() { return enteredNodeTick; }
    public List<String> visitedNodes() { return Collections.unmodifiableList(visitedNodes); }
    public Set<Integer> disabledObjectiveIndices() { return Collections.unmodifiableSet(disabledObjectiveIndices); }
    public Map<Integer, Integer> substitutedObjectives() { return Collections.unmodifiableMap(substitutedObjectives); }
    public Map<String, String> chosenBranches() { return Collections.unmodifiableMap(chosenBranches); }
    public Set<Integer> committedObjectiveIndices() { return Collections.unmodifiableSet(committedObjectiveIndices); }
    public OutcomeKind resolvedOutcome() { return OutcomeKind.byName(resolvedOutcome); }
    public boolean isChoicePending() { return choicePending; }

    /** A choice without a destination still consumes this visit, including across a reload. */
    public boolean choiceAnswered() {
        return !choicePending && chosenBranches.containsKey(currentNodeId);
    }

    public void setChoicePending(boolean choicePending) {
        this.choicePending = choicePending;
    }

    public void transitionTo(String nextNodeId, long now) {
        if (nextNodeId == null || nextNodeId.isBlank()) {
            return;
        }
        // A new visit has its own entry receipt. Re-evaluating the same visit must not replay it.
        enteredNodes.remove(nextNodeId);
        this.currentNodeId = nextNodeId;
        this.enteredNodeTick = now;
        this.choicePending = false;
        if (!this.visitedNodes.contains(nextNodeId)) {
            this.visitedNodes.add(nextNodeId);
        }
    }

    public void recordChoice(String nodeId, String choiceId) {
        if (nodeId != null && choiceId != null) {
            chosenBranches.put(nodeId, choiceId);
            if (nodeId.equals(currentNodeId)) choicePending = false;
        }
    }

    public void markOutcome(OutcomeKind kind) {
        if (kind != null) {
            this.resolvedOutcome = kind.serializedName();
        }
    }

    /** Freezes the alternatives that actually satisfied a node for later turn-in. */
    public boolean commitObjectives(Iterable<Integer> objectiveIndices) {
        boolean changed = false;
        if (objectiveIndices != null) {
            for (Integer index : objectiveIndices) {
                if (index != null && index >= 0) {
                    changed |= committedObjectiveIndices.add(index);
                }
            }
        }
        return changed;
    }

    /** Returns true only for the first durable entry of this node on this accepted instance. */
    public boolean markNodeEntered(String nodeId) {
        return nodeId != null && !nodeId.isBlank() && enteredNodes.add(nodeId);
    }

    public boolean wasNodeEntered(String nodeId) {
        return nodeId != null && enteredNodes.contains(nodeId);
    }

    public void applySubstitution(int targetIndex, int replacementIndex) {
        if (targetIndex >= 0) {
            disabledObjectiveIndices.add(targetIndex);
            if (replacementIndex >= 0) {
                substitutedObjectives.put(targetIndex, replacementIndex);
            }
        }
    }

    public boolean isObjectiveDisabled(int objectiveIndex) {
        return disabledObjectiveIndices.contains(objectiveIndex);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("node", currentNodeId);
        tag.putLong("entered", enteredNodeTick);
        if (choicePending) tag.putBoolean("choice_pending", true);
        if (!OutcomeKind.NONE.serializedName().equals(resolvedOutcome)) {
            tag.putString("outcome", resolvedOutcome);
        }
        if (!visitedNodes.isEmpty()) {
            ListTag visited = new ListTag();
            visitedNodes.forEach(v -> visited.add(StringTag.valueOf(v)));
            tag.put("visited", visited);
        }
        if (!disabledObjectiveIndices.isEmpty()) {
            tag.put("disabled_objectives", new IntArrayTag(disabledObjectiveIndices.stream().mapToInt(i -> i).toArray()));
        }
        if (!substitutedObjectives.isEmpty()) {
            CompoundTag sub = new CompoundTag();
            substitutedObjectives.forEach((k, v) -> sub.putInt(String.valueOf(k), v));
            tag.put("substitutions", sub);
        }
        if (!chosenBranches.isEmpty()) {
            CompoundTag choices = new CompoundTag();
            chosenBranches.forEach(choices::putString);
            tag.put("choices", choices);
        }
        if (!committedObjectiveIndices.isEmpty()) {
            tag.put("committed_objectives", new IntArrayTag(
                    committedObjectiveIndices.stream().mapToInt(i -> i).toArray()));
        }
        if (!enteredNodes.isEmpty()) {
            ListTag entered = new ListTag();
            enteredNodes.forEach(v -> entered.add(StringTag.valueOf(v)));
            tag.put("entered_nodes", entered);
        }
        return tag;
    }

    public static ActiveGraphState load(CompoundTag tag) {
        ActiveGraphState state = new ActiveGraphState(tag.getString("node"), tag.getLong("entered"));
        state.visitedNodes.clear();
        ListTag visited = tag.getList("visited", Tag.TAG_STRING);
        for (int i = 0; i < visited.size(); i++) {
            state.visitedNodes.add(visited.getString(i));
        }
        if (state.visitedNodes.isEmpty() && !state.currentNodeId.isEmpty()) {
            state.visitedNodes.add(state.currentNodeId);
        }
        state.choicePending = tag.getBoolean("choice_pending");
        if (tag.contains("outcome", Tag.TAG_STRING)) {
            state.resolvedOutcome = tag.getString("outcome");
        }
        if (tag.contains("disabled_objectives", Tag.TAG_INT_ARRAY)) {
            for (int i : tag.getIntArray("disabled_objectives")) {
                state.disabledObjectiveIndices.add(i);
            }
        }
        if (tag.contains("substitutions", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("substitutions");
            for (String key : sub.getAllKeys()) {
                try {
                    state.substitutedObjectives.put(Integer.parseInt(key), sub.getInt(key));
                } catch (NumberFormatException ignored) {}
            }
        }
        if (tag.contains("choices", Tag.TAG_COMPOUND)) {
            CompoundTag choices = tag.getCompound("choices");
            for (String key : choices.getAllKeys()) {
                state.chosenBranches.put(key, choices.getString(key));
            }
        }
        if (tag.contains("committed_objectives", Tag.TAG_INT_ARRAY)) {
            for (int i : tag.getIntArray("committed_objectives")) {
                state.committedObjectiveIndices.add(i);
            }
        }
        ListTag entered = tag.getList("entered_nodes", Tag.TAG_STRING);
        for (int i = 0; i < entered.size(); i++) {
            state.enteredNodes.add(entered.getString(i));
        }
        if (!tag.contains("entered_nodes", Tag.TAG_LIST)) {
            // Pre-2.0.3 transitions already executed destination entry effects, but initialization did
            // not execute the entry node. Preserve that distinction while migrating old active copies.
            for (int i = 1; i < state.visitedNodes.size(); i++) {
                state.enteredNodes.add(state.visitedNodes.get(i));
            }
        }
        return state;
    }
}
