package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.List;
import java.util.Optional;

/**
 * Data-driven definition of a circumstance type loaded from {@code data/<ns>/mcaquests/circumstances/*.json}.
 */
public record CircumstanceTypeDefinition(
        ResourceLocation id,
        boolean enabled,
        CircumstanceCategory category,
        CircumstanceScope defaultScope,
        int defaultSeverity,
        int defaultUrgency,
        long defaultDurationTicks,
        long cooldownTicks,
        int maxStage,
        List<CircumstanceEscalationRule> escalationRules,
        List<String> autoClearConditions,
        List<String> contradictionChecks,
        List<String> potentialConsequences,
        List<String> tags,
        Optional<String> titleKey,
        Optional<String> descriptionKey) {

    public static final Codec<CircumstanceTypeDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(CircumstanceTypeDefinition::id),
            StrictCodecs.strictOptional(Codec.BOOL, "enabled", true).forGetter(CircumstanceTypeDefinition::enabled),
            CircumstanceCategory.CODEC.fieldOf("category").forGetter(CircumstanceTypeDefinition::category),
            StrictCodecs.strictOptional(CircumstanceScope.CODEC, "default_scope", CircumstanceScope.SETTLEMENT)
                    .forGetter(CircumstanceTypeDefinition::defaultScope),
            StrictCodecs.strictOptional(Codec.intRange(1, 100), "default_severity", 40)
                    .forGetter(CircumstanceTypeDefinition::defaultSeverity),
            StrictCodecs.strictOptional(Codec.intRange(0, 100), "default_urgency", 35)
                    .forGetter(CircumstanceTypeDefinition::defaultUrgency),
            StrictCodecs.strictOptional(Codec.LONG, "default_duration_ticks", 72000L)
                    .forGetter(CircumstanceTypeDefinition::defaultDurationTicks),
            StrictCodecs.strictOptional(Codec.LONG, "cooldown_ticks", 48000L)
                    .forGetter(CircumstanceTypeDefinition::cooldownTicks),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "max_stage", 3)
                    .forGetter(CircumstanceTypeDefinition::maxStage),
            StrictCodecs.strictOptional(CircumstanceEscalationRule.CODEC.listOf(), "escalation_rules", List.of())
                    .forGetter(CircumstanceTypeDefinition::escalationRules),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "auto_clear_conditions", List.of())
                    .forGetter(CircumstanceTypeDefinition::autoClearConditions),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "contradiction_checks", List.of())
                    .forGetter(CircumstanceTypeDefinition::contradictionChecks),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "potential_consequences", List.of())
                    .forGetter(CircumstanceTypeDefinition::potentialConsequences),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "tags", List.of())
                    .forGetter(CircumstanceTypeDefinition::tags),
            StrictCodecs.strictOptional(Codec.STRING, "title_key").forGetter(CircumstanceTypeDefinition::titleKey),
            StrictCodecs.strictOptional(Codec.STRING, "description_key")
                    .forGetter(CircumstanceTypeDefinition::descriptionKey)
    ).apply(instance, CircumstanceTypeDefinition::new));

    public String resolvedTitleKey() {
        return titleKey.orElse("mcaquests.circumstance." + id.getNamespace() + "." + id.getPath().replace('/', '.'));
    }

    public String resolvedDescriptionKey() {
        return descriptionKey.orElse(resolvedTitleKey() + ".desc");
    }
}
