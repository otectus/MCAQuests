package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Dynamic objective substitution rule evaluated while a player holds an active branching quest.
 */
public record ObjectiveSubstitutionRule(
        String whenCircumstanceStatus,
        Optional<ResourceLocation> whenCircumstanceType,
        Optional<QuestCondition> requiredCondition,
        int targetObjectiveIndex,
        int replacementObjectiveIndex,
        String messageKey) {

    public static final Codec<ObjectiveSubstitutionRule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "when_circumstance_status", "")
                    .forGetter(ObjectiveSubstitutionRule::whenCircumstanceStatus),
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "when_circumstance_type")
                    .forGetter(ObjectiveSubstitutionRule::whenCircumstanceType),
            StrictCodecs.strictOptional(ConditionTypes.CODEC, "condition")
                    .forGetter(ObjectiveSubstitutionRule::requiredCondition),
            Codec.INT.fieldOf("target_objective").forGetter(ObjectiveSubstitutionRule::targetObjectiveIndex),
            StrictCodecs.strictOptional(Codec.INT, "replacement_objective", -1)
                    .forGetter(ObjectiveSubstitutionRule::replacementObjectiveIndex),
            StrictCodecs.strictOptional(Codec.STRING, "message_key", "")
                    .forGetter(ObjectiveSubstitutionRule::messageKey)
    ).apply(instance, ObjectiveSubstitutionRule::new));
}
