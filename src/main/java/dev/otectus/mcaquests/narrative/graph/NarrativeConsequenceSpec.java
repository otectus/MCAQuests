package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;

/**
 * Structured immediate or delayed consequence produced when entering a node, selecting a choice,
 * or resolving a branching quest outcome.
 */
public record NarrativeConsequenceSpec(
        long delayTicks,
        String outcomeTag,
        int circumstanceProgressDelta,
        int circumstanceSeverityDelta,
        String historyCategory,
        int reputationDelta,
        String followUpArchetype,
        String addKnowledgeFlag,
        String messageKey) {

    public static final Codec<NarrativeConsequenceSpec> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.LONG, "delay_ticks", 0L).forGetter(NarrativeConsequenceSpec::delayTicks),
            StrictCodecs.strictOptional(Codec.STRING, "outcome_tag", "").forGetter(NarrativeConsequenceSpec::outcomeTag),
            StrictCodecs.strictOptional(Codec.INT, "circumstance_progress_delta", 0)
                    .forGetter(NarrativeConsequenceSpec::circumstanceProgressDelta),
            StrictCodecs.strictOptional(Codec.INT, "circumstance_severity_delta", 0)
                    .forGetter(NarrativeConsequenceSpec::circumstanceSeverityDelta),
            StrictCodecs.strictOptional(Codec.STRING, "history_category", "").forGetter(NarrativeConsequenceSpec::historyCategory),
            StrictCodecs.strictOptional(Codec.INT, "reputation_delta", 0).forGetter(NarrativeConsequenceSpec::reputationDelta),
            StrictCodecs.strictOptional(Codec.STRING, "follow_up_archetype", "")
                    .forGetter(NarrativeConsequenceSpec::followUpArchetype),
            StrictCodecs.strictOptional(Codec.STRING, "knowledge_flag", "").forGetter(NarrativeConsequenceSpec::addKnowledgeFlag),
            StrictCodecs.strictOptional(Codec.STRING, "message_key", "").forGetter(NarrativeConsequenceSpec::messageKey)
    ).apply(instance, NarrativeConsequenceSpec::new));
}
