package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Rule governing how an unresolved circumstance escalates or shifts as time passes or severity crosses thresholds.
 */
public record CircumstanceEscalationRule(
        int fromStage,
        int toStage,
        long minElapsedTicks,
        int minSeverity,
        int severityDelta,
        int urgencyDelta,
        Optional<ResourceLocation> spawnCircumstanceType,
        Optional<ResourceLocation> emitEventType,
        List<String> consequenceTags) {

    public static final Codec<CircumstanceEscalationRule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.INT, "from_stage", 1).forGetter(CircumstanceEscalationRule::fromStage),
            StrictCodecs.strictOptional(Codec.INT, "to_stage", 2).forGetter(CircumstanceEscalationRule::toStage),
            StrictCodecs.strictOptional(Codec.LONG, "min_elapsed_ticks", 12000L)
                    .forGetter(CircumstanceEscalationRule::minElapsedTicks),
            StrictCodecs.strictOptional(Codec.INT, "min_severity", 0)
                    .forGetter(CircumstanceEscalationRule::minSeverity),
            StrictCodecs.strictOptional(Codec.INT, "severity_delta", 15)
                    .forGetter(CircumstanceEscalationRule::severityDelta),
            StrictCodecs.strictOptional(Codec.INT, "urgency_delta", 15)
                    .forGetter(CircumstanceEscalationRule::urgencyDelta),
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "spawn_circumstance")
                    .forGetter(CircumstanceEscalationRule::spawnCircumstanceType),
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "emit_event")
                    .forGetter(CircumstanceEscalationRule::emitEventType),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "consequence_tags", List.of())
                    .forGetter(CircumstanceEscalationRule::consequenceTags)
    ).apply(instance, CircumstanceEscalationRule::new));

    public boolean matches(int currentStage, long elapsedTicks, int currentSeverity) {
        return currentStage == fromStage
                && elapsedTicks >= minElapsedTicks
                && currentSeverity >= minSeverity;
    }
}
