package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;

import java.util.List;
import java.util.Optional;

/**
 * Directed transition out of a {@link QuestGraphNode}.
 */
public record BranchTransition(
        String targetNodeId,
        String triggerName,
        int priority,
        long elapsedTicksRequired,
        Optional<QuestCondition> requiredCondition,
        String circumstanceStatusRequired,
        List<NarrativeConsequenceSpec> consequences,
        int objectiveIndex) {

    public BranchTransition(
            String targetNodeId,
            String triggerName,
            int priority,
            long elapsedTicksRequired,
            Optional<QuestCondition> requiredCondition,
            String circumstanceStatusRequired,
            List<NarrativeConsequenceSpec> consequences) {
        this(targetNodeId, triggerName, priority, elapsedTicksRequired, requiredCondition,
                circumstanceStatusRequired, consequences, -1);
    }

    public static final Codec<BranchTransition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            dev.otectus.mcaquests.network.QuestWireLimits.boundedRequiredCodec(
                    dev.otectus.mcaquests.network.QuestWireLimits.MAX_NODE_ID_CHARS, "transition.target")
                    .fieldOf("target").forGetter(BranchTransition::targetNodeId),
            StrictCodecs.strictOptional(Codec.STRING, "trigger", "all_required_complete")
                    .forGetter(BranchTransition::triggerName),
            StrictCodecs.strictOptional(Codec.INT, "priority", 0).forGetter(BranchTransition::priority),
            StrictCodecs.strictOptional(Codec.LONG, "elapsed_ticks", 0L)
                    .forGetter(BranchTransition::elapsedTicksRequired),
            StrictCodecs.strictOptional(ConditionTypes.CODEC, "condition").forGetter(BranchTransition::requiredCondition),
            StrictCodecs.strictOptional(Codec.STRING, "circumstance_status", "")
                    .forGetter(BranchTransition::circumstanceStatusRequired),
            StrictCodecs.strictOptional(NarrativeConsequenceSpec.CODEC.listOf(), "consequences", List.of())
                    .forGetter(BranchTransition::consequences),
            StrictCodecs.strictOptional(Codec.INT, "objective_index", -1)
                    .forGetter(BranchTransition::objectiveIndex)
    ).apply(instance, BranchTransition::new));

    public TransitionTrigger trigger() {
        return TransitionTrigger.byName(triggerName);
    }
}
