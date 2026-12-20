package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.RewardTypes;

import java.util.List;

/**
 * A stage or branch node within a {@link QuestGraphDefinition}.
 */
public record QuestGraphNode(
        String nodeId,
        String titleKey,
        String summaryKey,
        String executionModeName,
        String objectiveModeName,
        int requiredObjectiveCount,
        List<Integer> objectiveIndices,
        List<NarrativeChoice> choices,
        List<BranchTransition> transitions,
        List<ObjectiveSubstitutionRule> substitutions,
        String terminalOutcomeName,
        List<NarrativeConsequenceSpec> entryConsequences,
        List<QuestReward> outcomeRewards,
        String completeDialogueKey) {

    public QuestGraphNode(
            String nodeId,
            String titleKey,
            String summaryKey,
            String executionModeName,
            String objectiveModeName,
            int requiredObjectiveCount,
            List<Integer> objectiveIndices,
            List<NarrativeChoice> choices,
            List<BranchTransition> transitions,
            List<ObjectiveSubstitutionRule> substitutions,
            String terminalOutcomeName,
            List<NarrativeConsequenceSpec> entryConsequences) {
        this(nodeId, titleKey, summaryKey, executionModeName, objectiveModeName, requiredObjectiveCount,
                objectiveIndices, choices, transitions, substitutions, terminalOutcomeName, entryConsequences,
                List.of(), "");
    }

    public static final Codec<QuestGraphNode> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            dev.otectus.mcaquests.network.QuestWireLimits.boundedRequiredCodec(
                    dev.otectus.mcaquests.network.QuestWireLimits.MAX_NODE_ID_CHARS, "node.id")
                    .fieldOf("id").forGetter(QuestGraphNode::nodeId),
            StrictCodecs.strictOptional(Codec.STRING, "title_key", "").forGetter(QuestGraphNode::titleKey),
            StrictCodecs.strictOptional(Codec.STRING, "summary_key", "").forGetter(QuestGraphNode::summaryKey),
            StrictCodecs.strictOptional(Codec.STRING, "execution_mode", "sequential")
                    .forGetter(QuestGraphNode::executionModeName),
            StrictCodecs.strictOptional(Codec.STRING, "objective_mode", "all")
                    .forGetter(QuestGraphNode::objectiveModeName),
            StrictCodecs.strictOptional(Codec.INT, "required_count", 0)
                    .forGetter(QuestGraphNode::requiredObjectiveCount),
            StrictCodecs.strictOptional(Codec.INT.listOf(), "objective_indices", List.of())
                    .forGetter(QuestGraphNode::objectiveIndices),
            StrictCodecs.strictOptional(NarrativeChoice.CODEC.listOf(), "choices", List.of())
                    .forGetter(QuestGraphNode::choices),
            StrictCodecs.strictOptional(BranchTransition.CODEC.listOf(), "transitions", List.of())
                    .forGetter(QuestGraphNode::transitions),
            StrictCodecs.strictOptional(ObjectiveSubstitutionRule.CODEC.listOf(), "substitutions", List.of())
                    .forGetter(QuestGraphNode::substitutions),
            StrictCodecs.strictOptional(Codec.STRING, "terminal_outcome", "none")
                    .forGetter(QuestGraphNode::terminalOutcomeName),
            StrictCodecs.strictOptional(NarrativeConsequenceSpec.CODEC.listOf(), "consequences", List.of())
                    .forGetter(QuestGraphNode::entryConsequences),
            StrictCodecs.strictOptional(RewardTypes.CODEC.listOf(), "outcome_rewards", List.of())
                    .forGetter(QuestGraphNode::outcomeRewards),
            StrictCodecs.strictOptional(Codec.STRING, "complete_dialogue_key", "")
                    .forGetter(QuestGraphNode::completeDialogueKey)
    ).apply(instance, QuestGraphNode::new));

    public NodeExecutionMode executionMode() {
        return NodeExecutionMode.byName(executionModeName);
    }

    public ObjectiveMode objectiveMode() {
        return ObjectiveMode.byName(objectiveModeName);
    }

    public OutcomeKind terminalOutcome() {
        return OutcomeKind.byName(terminalOutcomeName);
    }

    public boolean isTerminal() {
        return terminalOutcome().isTerminal() || (choices.isEmpty() && transitions.isEmpty());
    }
}
