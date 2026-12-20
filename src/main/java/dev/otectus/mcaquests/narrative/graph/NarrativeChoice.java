package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;

import java.util.List;
import java.util.Optional;

/**
 * Explicit player decision presented on a {@link QuestGraphNode}.
 */
public record NarrativeChoice(
        String choiceId,
        String labelKey,
        String tooltipKey,
        Optional<QuestCondition> requiredCondition,
        Optional<SkillCheckSpec> skillCheck,
        String nextNodeId,
        String outcomeName,
        List<NarrativeConsequenceSpec> consequences) {

    public static final Codec<NarrativeChoice> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            dev.otectus.mcaquests.network.QuestWireLimits.boundedRequiredCodec(
                    dev.otectus.mcaquests.network.QuestWireLimits.MAX_CHOICE_ID_CHARS, "choice.id")
                    .fieldOf("id").forGetter(NarrativeChoice::choiceId),
            Codec.STRING.fieldOf("label_key").forGetter(NarrativeChoice::labelKey),
            StrictCodecs.strictOptional(Codec.STRING, "tooltip_key", "").forGetter(NarrativeChoice::tooltipKey),
            StrictCodecs.strictOptional(ConditionTypes.CODEC, "condition").forGetter(NarrativeChoice::requiredCondition),
            StrictCodecs.strictOptional(SkillCheckSpec.CODEC, "skill_check").forGetter(NarrativeChoice::skillCheck),
            StrictCodecs.strictOptional(
                    dev.otectus.mcaquests.network.QuestWireLimits.boundedOptionalCodec(
                            dev.otectus.mcaquests.network.QuestWireLimits.MAX_NODE_ID_CHARS, "choice.next_node"),
                    "next_node", "").forGetter(NarrativeChoice::nextNodeId),
            StrictCodecs.strictOptional(Codec.STRING, "outcome", "none").forGetter(NarrativeChoice::outcomeName),
            StrictCodecs.strictOptional(NarrativeConsequenceSpec.CODEC.listOf(), "consequences", List.of())
                    .forGetter(NarrativeChoice::consequences)
    ).apply(instance, NarrativeChoice::new));

    public OutcomeKind outcome() {
        return OutcomeKind.byName(outcomeName);
    }
}
