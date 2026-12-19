package dev.otectus.mcaquests.narrative.graph;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.QuestChoiceSelectedEvent;
import dev.otectus.mcaquests.api.event.StoryNodeTransitionEvent;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.JourneyActivation;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Evaluates and advances branching {@link QuestGraphDefinition}s attached to {@link ActiveQuest}s,
 * handling dynamic objective substitutions, player choices, skill checks, partial/negotiated endings,
 * and immediate or delayed narrative consequences.
 */
public final class QuestGraphEngine implements NarrativeDirector.CycleDelegate {

    public static final QuestGraphEngine INSTANCE = new QuestGraphEngine();
    private static boolean bootstrapped;

    public record ChoiceResult(boolean accepted, String reason, String nextNodeId, OutcomeKind outcome) {
        public static ChoiceResult ok(String nextNodeId, OutcomeKind outcome) {
            return new ChoiceResult(true, "", nextNodeId, outcome);
        }
        public static ChoiceResult denied(String reason) {
            return new ChoiceResult(false, reason, "", OutcomeKind.NONE);
        }
    }

    /** One server-authoritative interpretation of the current graph objective set. */
    public record ObjectiveDecision(Set<Integer> active, Set<Integer> selected,
                                    Set<Integer> obligations, ObjectiveMode mode, int requiredCount) {
        public ObjectiveDecision {
            active = Collections.unmodifiableSet(new LinkedHashSet<>(active));
            selected = Collections.unmodifiableSet(new LinkedHashSet<>(selected));
            obligations = Collections.unmodifiableSet(new LinkedHashSet<>(obligations));
        }

        public Set<Integer> completionIndices() {
            Set<Integer> result = new LinkedHashSet<>(obligations);
            result.addAll(selected);
            return Collections.unmodifiableSet(result);
        }

        public Set<Integer> visibleIndices() {
            Set<Integer> result = new LinkedHashSet<>(obligations);
            // Once enough alternatives qualify, show exactly what final submission would spend.
            result.addAll(selected.isEmpty() || mode == ObjectiveMode.ALL ? active : selected);
            return Collections.unmodifiableSet(result);
        }
    }

    private QuestGraphEngine() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        NarrativeDirector.registerDelegate(INSTANCE);
    }

    /**
     * Initializes persistent graph state on {@code active} if {@code def} declares a valid graph.
     */
    public static void initialize(ActiveQuest active, QuestDefinition def, long now) {
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        if (graphOpt.isEmpty()) {
            return;
        }
        QuestGraphDefinition graph = graphOpt.get();
        ActiveGraphState state = new ActiveGraphState(graph.entryNodeId(), now);
        graph.node(graph.entryNodeId()).ifPresent(node -> {
            if (!node.choices().isEmpty()) {
                state.setChoicePending(true);
            }
        });
        active.setGraphState(state);
    }

    /** Objective rows that exist when an authored graph first becomes active. */
    public static Set<Integer> initialObjectiveIndices(QuestDefinition def) {
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        if (graphOpt.isEmpty()) {
            return allObjectiveIndices(def);
        }
        return graphOpt.get().node(graphOpt.get().entryNodeId())
                .map(node -> validIndices(def, node.objectiveIndices()))
                .orElseGet(() -> allObjectiveIndices(def));
    }

    /** Applies initial-node effects and starts only its journey objectives, once per accepted copy. */
    public static boolean activateInitialNode(ServerPlayer player, ActiveQuest active,
                                              QuestDefinition def, long now) {
        return currentNode(def, active).map(node -> enterNode(player, active, def, node, now)).orElse(false);
    }

    /**
     * Returns the set of objective indices that should currently count toward node / quest completion.
     */
    public static Set<Integer> activeObjectiveIndices(QuestDefinition def, @Nullable ActiveQuest active) {
        Set<Integer> indices = new LinkedHashSet<>();
        if (active == null || active.graphState() == null
                || def.narrativeMeta().flatMap(QuestNarrativeMeta::graph).isEmpty()) {
            for (int i = 0; i < def.objectives().size(); i++) {
                indices.add(i);
            }
            return indices;
        }
        QuestGraphDefinition graph = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph).get();
        ActiveGraphState state = active.graphState();
        Optional<QuestGraphNode> nodeOpt = graph.node(state.currentNodeId());
        if (nodeOpt.isEmpty()) {
            for (int i = 0; i < def.objectives().size(); i++) {
                if (!state.isObjectiveDisabled(i)) {
                    indices.add(i);
                }
            }
            return indices;
        }
        QuestGraphNode node = nodeOpt.get();
        List<Integer> raw = node.objectiveIndices();
        if (raw.isEmpty() && !node.isTerminal()) {
            return indices;
        }
        for (int idx : raw) {
            if (idx >= 0 && idx < def.objectives().size()) {
                if (state.isObjectiveDisabled(idx)) {
                    Integer rep = state.substitutedObjectives().get(idx);
                    if (rep != null && rep >= 0 && rep < def.objectives().size()) {
                        indices.add(rep);
                    }
                } else {
                    indices.add(idx);
                }
            }
        }
        return indices;
    }

    /**
     * Resolves completion mode, deterministic selected alternatives and carried-forward obligations
     * from one shared server decision.
     */
    public static ObjectiveDecision objectiveDecision(ServerPlayer player, QuestDefinition def,
                                                      @Nullable ActiveQuest active) {
        if (active == null || active.graphState() == null
                || def.narrativeMeta().flatMap(QuestNarrativeMeta::graph).isEmpty()) {
            Set<Integer> all = allObjectiveIndices(def);
            return new ObjectiveDecision(all, all, Set.of(), ObjectiveMode.ALL, all.size());
        }
        Set<Integer> activeIndices = activeObjectiveIndices(def, active);
        QuestGraphNode node = currentNode(def, active).orElse(null);
        ObjectiveMode mode = node == null ? ObjectiveMode.ALL : node.objectiveMode();
        int required = requiredCount(mode, activeIndices.size(),
                node == null ? activeIndices.size() : node.requiredObjectiveCount());
        Set<Integer> satisfied = satisfiedIndices(player, def, active, activeIndices);
        Set<Integer> selected = selectSatisfiedIndices(mode, required, activeIndices, satisfied);
        Set<Integer> obligations = new LinkedHashSet<>(active.graphState().committedObjectiveIndices());
        obligations.removeIf(i -> i < 0 || i >= def.objectives().size());
        return new ObjectiveDecision(activeIndices, selected, obligations, mode, required);
    }

    public static Set<Integer> completionObjectiveIndices(ServerPlayer player, QuestDefinition def,
                                                          @Nullable ActiveQuest active) {
        if (active == null || active.graphState() == null) return allObjectiveIndices(def);
        return objectiveDecision(player, def, active).completionIndices();
    }

    public static Set<Integer> owedObjectiveIndices(ServerPlayer player, QuestDefinition def,
                                                    @Nullable ActiveQuest active) {
        if (active == null || active.graphState() == null) return allObjectiveIndices(def);
        return objectiveDecision(player, def, active).completionIndices();
    }

    public static Set<Integer> visibleObjectiveIndices(ServerPlayer player, QuestDefinition def,
                                                       @Nullable ActiveQuest active) {
        if (active == null) return initialObjectiveIndices(def);
        if (active.graphState() == null) return allObjectiveIndices(def);
        return objectiveDecision(player, def, active).visibleIndices();
    }

    /** Returns the currently active graph node for {@code active}, if any. */
    public static Optional<QuestGraphNode> currentNode(QuestDefinition def, @Nullable ActiveQuest active) {
        if (def == null || active == null || active.graphState() == null) {
            return Optional.empty();
        }
        return def.narrativeMeta()
                .flatMap(QuestNarrativeMeta::graph)
                .flatMap(graph -> graph.node(active.graphState().currentNodeId()));
    }

    /**
     * Evaluates dynamic objective substitutions and automatic branch transitions for an active quest.
     */
    public static boolean evaluateState(ServerPlayer player, PlayerQuestData data,
                                        ActiveQuest active, QuestDefinition def) {
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        ActiveGraphState state = active.graphState();
        if (graphOpt.isEmpty() || state == null) {
            return false;
        }
        QuestGraphDefinition graph = graphOpt.get();
        Optional<QuestGraphNode> nodeOpt = graph.node(state.currentNodeId());
        if (nodeOpt.isEmpty()) {
            return false;
        }
        MinecraftServer server = player.getServer();
        long now = ((ServerLevel) player.level()).getGameTime();
        Entity giver = QuestManager.resolveGiver(player, active);
        QuestContext context = new QuestContext(player, giver != null ? giver : player, data, def.id());
        QuestGraphNode node = nodeOpt.get();
        boolean changed = false;

        changed |= enterNode(player, active, def, node, now);

        Optional<Circumstance> linkedCirc = resolveLinkedCircumstance(server, active);

        // 1. Evaluate dynamic objective substitution rules
        if (graph.allowDynamicSubstitution()) {
            for (ObjectiveSubstitutionRule rule : node.substitutions()) {
                if (state.isObjectiveDisabled(rule.targetObjectiveIndex())) {
                    continue;
                }
                if (!rule.whenCircumstanceStatus().isBlank()) {
                    if (linkedCirc.isEmpty()
                            || !linkedCirc.get().status().serializedName().equals(rule.whenCircumstanceStatus())) {
                        continue;
                    }
                }
                if (rule.whenCircumstanceType().isPresent()) {
                    if (linkedCirc.isEmpty()
                            || !linkedCirc.get().typeId().equals(rule.whenCircumstanceType().get())) {
                        continue;
                    }
                }
                if (rule.requiredCondition().isPresent() && !rule.requiredCondition().get().test(context)) {
                    continue;
                }
                state.applySubstitution(rule.targetObjectiveIndex(), rule.replacementObjectiveIndex());
                changed = true;
                if (!rule.messageKey().isBlank()) {
                    player.sendSystemMessage(Component.translatable(rule.messageKey()));
                }
            }
        }

        // 2. Refresh pending choice state
        boolean hasChoices = !node.choices().isEmpty() && !state.choiceAnswered();
        if (state.isChoicePending() != hasChoices) {
            state.setChoicePending(hasChoices);
            changed = true;
        }
        if (node.isTerminal()) {
            // This node remains current. Its cost is selected live at submission. Committing every
            // eligible inventory snapshot here would accumulate multiple mutually exclusive debts.
            if (node.terminalOutcome().isTerminal() && state.resolvedOutcome() == OutcomeKind.NONE) {
                state.markOutcome(node.terminalOutcome());
                changed = true;
            }
            return changed;
        }

        // 3. Evaluate automatic transitions sorted by priority
        List<BranchTransition> transitions = node.transitions().stream()
                .sorted(Comparator.comparingInt(BranchTransition::priority).reversed())
                .toList();
        for (BranchTransition tr : transitions) {
            if (!transitionTriggered(tr, node, player, active, def, state, context, linkedCirc, now)) {
                continue;
            }
            String fromNode = state.currentNodeId();
            changed |= captureTransitionSelection(tr, node, player, active, def);
            state.transitionTo(tr.targetNodeId(), now);
            Optional<QuestGraphNode> nextNode = graph.node(tr.targetNodeId());
            if (nextNode.isPresent()) {
                if (!nextNode.get().choices().isEmpty()) {
                    state.setChoicePending(true);
                }
                if (nextNode.get().terminalOutcome().isTerminal()) {
                    state.markOutcome(nextNode.get().terminalOutcome());
                }
                changed |= enterNode(player, active, def, nextNode.get(), now);
            }
            applyConsequences(server, player, active, tr.consequences(), now);
            if (server != null) {
                MinecraftForge.EVENT_BUS.post(new StoryNodeTransitionEvent(
                        player, giver, def, fromNode, tr.targetNodeId(), tr.trigger().serializedName()));
            }
            return true;
        }
        return changed;
    }

    /**
     * Applies an explicit branching choice chosen by {@code player} on the current node.
     */
    public static ChoiceResult selectChoice(ServerPlayer player, PlayerQuestData data,
                                            ActiveQuest active, QuestDefinition def, String choiceId) {
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        ActiveGraphState state = active.graphState();
        if (graphOpt.isEmpty() || state == null) {
            return ChoiceResult.denied("no_graph");
        }
        QuestGraphDefinition graph = graphOpt.get();
        Optional<QuestGraphNode> nodeOpt = graph.node(state.currentNodeId());
        if (nodeOpt.isEmpty()) {
            return ChoiceResult.denied("missing_node");
        }
        QuestGraphNode node = nodeOpt.get();
        if (state.choiceAnswered()) return ChoiceResult.denied("already_chosen");
        NarrativeChoice chosen = null;
        for (NarrativeChoice c : node.choices()) {
            if (c.choiceId().equals(choiceId)) {
                chosen = c;
                break;
            }
        }
        if (chosen == null) {
            return ChoiceResult.denied("unknown_choice");
        }
        Entity giver = QuestManager.resolveGiver(player, active);
        QuestContext context = new QuestContext(player, giver != null ? giver : player, data, def.id());
        if (chosen.requiredCondition().isPresent() && !chosen.requiredCondition().get().test(context)) {
            return ChoiceResult.denied("condition_unmet");
        }
        boolean skillPassed = true;
        if (chosen.skillCheck().isPresent()) {
            skillPassed = evaluateSkillCheck(player, chosen.skillCheck().get());
            if (!skillPassed && "require".equalsIgnoreCase(chosen.skillCheck().get().checkMode())) {
                return ChoiceResult.denied("skill_check_failed:" + chosen.skillCheck().get().skillId());
            }
        }
        MinecraftServer server = player.getServer();
        long now = ((ServerLevel) player.level()).getGameTime();
        String fromNode = state.currentNodeId();
        state.recordChoice(fromNode, chosen.choiceId());

        if (!chosen.nextNodeId().isBlank()) {
            state.transitionTo(chosen.nextNodeId(), now);
            graph.node(chosen.nextNodeId()).ifPresent(next -> {
                if (!next.choices().isEmpty()) {
                    state.setChoicePending(true);
                }
                if (next.terminalOutcome().isTerminal()) {
                    state.markOutcome(next.terminalOutcome());
                }
                enterNode(player, active, def, next, now);
            });
        } else {
            state.setChoicePending(false);
        }
        if (chosen.outcome().isTerminal()) {
            state.markOutcome(chosen.outcome());
        }
        applyConsequences(server, player, active, chosen.consequences(), now);

        if (server != null) {
            MinecraftForge.EVENT_BUS.post(new QuestChoiceSelectedEvent(
                    player, giver, def, fromNode, chosen.choiceId(), chosen.nextNodeId()));
            if (!chosen.nextNodeId().isBlank()) {
                MinecraftForge.EVENT_BUS.post(new StoryNodeTransitionEvent(
                        player, giver, def, fromNode, chosen.nextNodeId(), "player_choice"));
            }
        }
        return ChoiceResult.ok(state.currentNodeId(), state.resolvedOutcome());
    }

    /**
     * Checks completion readiness for a branching quest: either the current node reached a positive
     * terminal outcome (e.g., {@code NEGOTIATED} / {@code PARTIAL_SUCCESS}), OR all required objectives
     * for the active node path are satisfied with no unresolved transitions/choices blocking turn-in.
     */
    public static boolean isReadyForCompletion(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        ActiveGraphState state = active.graphState();
        if (graphOpt.isEmpty() || state == null) {
            return true;
        }
        if (state.resolvedOutcome() == OutcomeKind.FAILURE || state.resolvedOutcome() == OutcomeKind.ABANDONED) {
            return false;
        }
        Optional<QuestGraphNode> nodeOpt = graphOpt.get().node(state.currentNodeId());
        if (nodeOpt.isEmpty()) {
            return false;
        }
        QuestGraphNode node = nodeOpt.get();
        if (state.resolvedOutcome().isPositiveCompletion() && (node.isTerminal() || state.choiceAnswered())
                && node.objectiveIndices().isEmpty()) {
            return true;
        }
        if (!node.choices().isEmpty() && !state.choiceAnswered()) {
            return false;
        }
        if (!node.isTerminal() && !node.transitions().isEmpty()
                && !(state.choiceAnswered() && state.resolvedOutcome().isPositiveCompletion())) {
            return false;
        }
        return !objectiveDecision(player, def, active).selected().isEmpty()
                || activeObjectiveIndices(def, active).isEmpty();
    }

    public static void onQuestCompleted(@Nullable MinecraftServer server, ServerPlayer player,
                                        ActiveQuest active, QuestDefinition def, long now) {
        // Entry effects run when a node is entered. Completion must not replay the terminal node.
    }

    @Override
    public void onDelayedConsequences(MinecraftServer server, long now, int budget) {
        DelayedConsequenceSavedData saved = DelayedConsequenceSavedData.get(server);
        List<DelayedConsequenceSavedData.Entry> due = saved.popDue(now, budget);
        for (DelayedConsequenceSavedData.Entry entry : due) {
            executeConsequenceSpec(server, entry.playerUuid(), entry.questId(),
                    entry.circumstanceId(), entry.settlementId(), entry.dimension(), entry.spec(), now);
        }
    }

    public static void applyConsequences(@Nullable MinecraftServer server, ServerPlayer player,
                                         ActiveQuest active, List<NarrativeConsequenceSpec> specs, long now) {
        if (specs == null || specs.isEmpty() || server == null) {
            return;
        }
        UUID circId = resolveLinkedCircumstance(server, active).map(Circumstance::id).orElse(null);
        for (NarrativeConsequenceSpec spec : specs) {
            if (spec.delayTicks() > 0L) {
                DelayedConsequenceSavedData.get(server).schedule(new DelayedConsequenceSavedData.Entry(
                        UUID.randomUUID(),
                        player.getUUID(),
                        active.questId(),
                        circId,
                        active.villageId(),
                        active.dimension(),
                        now + spec.delayTicks(),
                        spec));
            } else {
                executeConsequenceSpec(server, player.getUUID(), active.questId(), circId,
                        active.villageId(), active.dimension(), spec, now);
            }
        }
    }

    private static void executeConsequenceSpec(MinecraftServer server, UUID playerUuid, ResourceLocation questId,
                                               @Nullable UUID circumstanceId, OptionalInt settlementId,
                                               ResourceLocation dimension, NarrativeConsequenceSpec spec, long now) {
        if (circumstanceId != null
                && (spec.circumstanceProgressDelta() != 0 || spec.circumstanceSeverityDelta() != 0)) {
            CircumstanceSavedData data = CircumstanceSavedData.get(server);
            data.get(circumstanceId).ifPresent(c -> {
                if (c.isLive()) {
                    c.applyDelta(spec.circumstanceProgressDelta(), spec.circumstanceSeverityDelta(), 0, now);
                    if (c.progress() >= 100 || c.severity() <= 10) {
                        CircumstanceManager.resolve(server, c.id(),
                                spec.outcomeTag().isEmpty() ? "consequence_resolved" : spec.outcomeTag(), playerUuid);
                    } else {
                        data.markUpdated(c);
                    }
                }
            });
        }
        if (!spec.followUpArchetype().isBlank()) {
            ResourceLocation archId = ResourceLocation.tryParse(spec.followUpArchetype());
            if (archId != null) {
                StoryArchetypeRegistry.get(archId).ifPresent(arch -> {
                    if (!arch.triggerCircumstanceTypes().isEmpty()) {
                        ResourceLocation circType = arch.triggerCircumstanceTypes().get(0);
                        CircumstanceCategory cat = CircumstanceTypeRegistry.get(circType)
                                .map(CircumstanceTypeDefinition::category)
                                .orElse(arch.category());
                        CircumstanceManager.openOrUpdate(server, new CircumstanceManager.OpenSpec(
                                circType, cat, CircumstanceProvenance.GENERATED_NARRATIVE,
                                CircumstanceScope.SETTLEMENT, dimension, settlementId,
                                null, null, null, 35, 35, 48000L, 6000L,
                                McaQuests.MOD_ID, "followup:" + archId + ":" + questId, null));
                    }
                });
            }
        }
        if (spec.reputationDelta() != 0 && settlementId.isPresent()) {
            dev.otectus.mcaquests.quest.reputation.QuestReputation.award(
                    dev.otectus.mcaquests.compat.ReputationAward
                            .builder(server, playerUuid, dimension, settlementId.getAsInt(),
                                    dev.otectus.mcaquests.quest.reputation.QuestReputation.SOURCE)
                            .delta(spec.reputationDelta())
                            .dedupeKey("graph_consequence:" + questId + ":" + playerUuid + ":"
                                    + spec.outcomeTag())
                            .context("quest", questId.toString())
                            .build());
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
        if (player != null) {
            if (!spec.addKnowledgeFlag().isBlank()) {
                dev.otectus.mcaquests.state.QuestCapabilities.get(player).ifPresent(d ->
                        d.addKnowledgeFlag(spec.addKnowledgeFlag()));
            }
            if (!spec.messageKey().isBlank()) {
                player.sendSystemMessage(Component.translatable(spec.messageKey()));
            }
        }
    }

    private static boolean transitionTriggered(BranchTransition tr, QuestGraphNode node,
                                               ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                               ActiveGraphState state, QuestContext context,
                                               Optional<Circumstance> linkedCirc, long now) {
        if (tr.requiredCondition().isPresent() && !tr.requiredCondition().get().test(context)) {
            return false;
        }
        return switch (tr.trigger()) {
            case ALL_REQUIRED_COMPLETE -> areNodeObjectivesSatisfied(node, player, active, def);
            case ANY_OBJECTIVE_COMPLETE -> anyNodeObjectiveSatisfied(node, player, active, def);
            case OBJECTIVE_COMPLETE -> {
                int idx = tr.objectiveIndex();
                if (idx < 0 || idx >= def.objectives().size()
                        || !activeObjectiveIndices(def, active).contains(idx)) {
                    yield false;
                }
                QuestObjective obj = def.objectives().get(idx);
                ObjectiveProgress prog = active.progress(idx);
                ServerLevel level = (ServerLevel) player.level();
                yield obj.unavailableReason(player, active, prog, level).isEmpty() && obj.isSatisfied(player, prog);
            }
            case TIME_ELAPSED -> tr.elapsedTicksRequired() > 0L
                    && (now - state.enteredNodeTick()) >= tr.elapsedTicksRequired();
            case CIRCUMSTANCE_CHANGED -> {
                if (tr.circumstanceStatusRequired().isBlank()) {
                    yield linkedCirc.isPresent() && !linkedCirc.get().isLive();
                }
                yield linkedCirc.isPresent()
                        && linkedCirc.get().status().serializedName().equals(tr.circumstanceStatusRequired());
            }
            case CONDITION_MET -> tr.requiredCondition().isPresent();
            case PLAYER_CHOICE -> false;
        };
    }

    private static boolean areNodeObjectivesSatisfied(QuestGraphNode node, ServerPlayer player,
                                                      ActiveQuest active, QuestDefinition def) {
        Set<Integer> indices = activeObjectiveIndices(def, active);
        if (indices.isEmpty()) return true;
        int required = requiredCount(node.objectiveMode(), indices.size(), node.requiredObjectiveCount());
        return selectSatisfiedIndices(node.objectiveMode(), required, indices,
                satisfiedIndices(player, def, active, indices)).size() >= required;
    }

    private static boolean anyNodeObjectiveSatisfied(QuestGraphNode node, ServerPlayer player,
                                                     ActiveQuest active, QuestDefinition def) {
        ServerLevel level = (ServerLevel) player.level();
        for (int idx : activeObjectiveIndices(def, active)) {
            if (idx < 0 || idx >= def.objectives().size()) {
                continue;
            }
            QuestObjective obj = def.objectives().get(idx);
            ObjectiveProgress prog = active.progress(idx);
            if (obj.unavailableReason(player, active, prog, level).isEmpty() && obj.isSatisfied(player, prog)) {
                return true;
            }
        }
        return false;
    }

    static Set<Integer> selectSatisfiedIndices(ObjectiveMode mode, int required,
                                               Set<Integer> eligible, Set<Integer> satisfied) {
        Set<Integer> selected = new LinkedHashSet<>();
        int target = mode == ObjectiveMode.ALL ? eligible.size() : required;
        for (int index : eligible.stream().sorted().toList()) {
            if (satisfied.contains(index) && selected.size() < target) selected.add(index);
        }
        return selected.size() >= target ? selected : Set.of();
    }

    private static int requiredCount(ObjectiveMode mode, int total, int authored) {
        if (total == 0) return 0;
        return switch (mode) {
            case ALL -> total;
            case ANY -> 1;
            case WEIGHTED -> Math.max(1, Math.min(total, authored));
        };
    }

    private static Set<Integer> satisfiedIndices(ServerPlayer player, QuestDefinition def,
                                                 ActiveQuest active, Set<Integer> indices) {
        ServerLevel level = (ServerLevel) player.level();
        Set<Integer> satisfied = new LinkedHashSet<>();
        for (int idx : indices) {
            if (idx < 0 || idx >= def.objectives().size()) continue;
            QuestObjective objective = def.objectives().get(idx);
            ObjectiveProgress progress = active.progress(idx);
            if (objective.unavailableReason(player, active, progress, level).isEmpty()
                    && objective.isSatisfied(player, progress)) satisfied.add(idx);
        }
        return satisfied;
    }

    private static boolean captureSatisfiedSelection(ServerPlayer player, QuestDefinition def,
                                                     ActiveQuest active, QuestGraphNode node) {
        Set<Integer> indices = activeObjectiveIndices(def, active);
        int required = requiredCount(node.objectiveMode(), indices.size(), node.requiredObjectiveCount());
        Set<Integer> selected = selectSatisfiedIndices(node.objectiveMode(), required, indices,
                satisfiedIndices(player, def, active, indices));
        return active.graphState() != null && !selected.isEmpty()
                && active.graphState().commitObjectives(selected);
    }

    private static boolean captureTransitionSelection(BranchTransition transition, QuestGraphNode node,
                                                      ServerPlayer player, ActiveQuest active,
                                                      QuestDefinition def) {
        if (active.graphState() == null) return false;
        if (transition.trigger() == TransitionTrigger.OBJECTIVE_COMPLETE) {
            return active.graphState().commitObjectives(List.of(transition.objectiveIndex()));
        }
        if (transition.trigger() == TransitionTrigger.ANY_OBJECTIVE_COMPLETE) {
            Set<Integer> indices = activeObjectiveIndices(def, active);
            Set<Integer> selected = selectSatisfiedIndices(ObjectiveMode.ANY, 1, indices,
                    satisfiedIndices(player, def, active, indices));
            return !selected.isEmpty() && active.graphState().commitObjectives(selected);
        }
        if (transition.trigger() == TransitionTrigger.ALL_REQUIRED_COMPLETE) {
            return captureSatisfiedSelection(player, def, active, node);
        }
        return false;
    }

    private static boolean enterNode(ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                     QuestGraphNode node, long now) {
        ActiveGraphState state = active.graphState();
        if (state == null || !state.markNodeEntered(node.nodeId())) return false;
        applyConsequences(player.getServer(), player, active, node.entryConsequences(), now);
        for (int index : activeObjectiveIndices(def, active)) {
            JourneyActivation.start(player, active, def, index);
        }
        return true;
    }

    private static Set<Integer> validIndices(QuestDefinition def, Iterable<Integer> raw) {
        Set<Integer> result = new LinkedHashSet<>();
        for (Integer index : raw) {
            if (index != null && index >= 0 && index < def.objectives().size()) result.add(index);
        }
        return result;
    }

    private static Set<Integer> allObjectiveIndices(QuestDefinition def) {
        Set<Integer> result = new LinkedHashSet<>();
        for (int i = 0; i < def.objectives().size(); i++) result.add(i);
        return result;
    }

    private static boolean evaluateSkillCheck(ServerPlayer player, SkillCheckSpec spec) {
        for (ProfessionSkillProvider provider : IntegrationContracts.skillProviders()) {
            if (provider.getSkillLevel(player, spec.skillId()).orElse(0) >= spec.minLevel()) {
                return true;
            }
        }
        return false;
    }

    private static Optional<Circumstance> resolveLinkedCircumstance(@Nullable MinecraftServer server,
                                                                    ActiveQuest active) {
        if (server == null || active.opportunityId() == null) {
            return Optional.empty();
        }
        Optional<QuestOpportunity> oppOpt = OpportunitySavedData.get(server).get(active.opportunityId());
        if (oppOpt.isEmpty()) {
            return Optional.empty();
        }
        return CircumstanceSavedData.get(server).get(oppOpt.get().circumstanceId());
    }
}
