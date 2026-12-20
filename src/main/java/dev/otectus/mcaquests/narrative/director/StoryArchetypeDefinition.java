package dev.otectus.mcaquests.narrative.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.List;
import java.util.Optional;

/**
 * Data-driven emergent story archetype loaded from {@code data/<ns>/mcaquests/story_archetypes/*.json}.
 * Maps world circumstances, events, and NPC motivations into coherent multi-role opportunities.
 */
public record StoryArchetypeDefinition(
        ResourceLocation id,
        boolean enabled,
        CircumstanceCategory category,
        List<String> lifestyleTags,
        List<String> professionCategories,
        List<ResourceLocation> triggerCircumstanceTypes,
        List<ResourceLocation> triggerEventTypes,
        List<String> triggerMotivationCategories,
        int minSeverity,
        int maxSeverity,
        List<String> requiredCapabilities,
        List<RoleSelector> participantRoles,
        String locationMode,
        int baseWeight,
        List<WeightModifier> weightModifiers,
        List<OpportunityBlueprint> opportunities,
        Optional<AutonomyRule> autonomousResolution,
        List<String> consequences,
        long cooldownTicks,
        int narrativeComplexityMin) {

    public record RoleSelector(
            String roleId,
            List<String> professionCategories,
            boolean requireAdult,
            int minHearts,
            boolean allowAnyResident) {

        public static final Codec<RoleSelector> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("role").forGetter(RoleSelector::roleId),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "profession_categories", List.of())
                        .forGetter(RoleSelector::professionCategories),
                StrictCodecs.strictOptional(Codec.BOOL, "require_adult", true).forGetter(RoleSelector::requireAdult),
                StrictCodecs.strictOptional(Codec.INT, "min_hearts", Integer.MIN_VALUE)
                        .forGetter(RoleSelector::minHearts),
                StrictCodecs.strictOptional(Codec.BOOL, "allow_any_resident", false)
                        .forGetter(RoleSelector::allowAnyResident)
        ).apply(instance, RoleSelector::new));
    }

    public record WeightModifier(
            String kind,
            String key,
            double multiplier,
            double flatBonus) {

        public static final Codec<WeightModifier> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("kind").forGetter(WeightModifier::kind),
                StrictCodecs.strictOptional(Codec.STRING, "key", "").forGetter(WeightModifier::key),
                StrictCodecs.strictOptional(Codec.DOUBLE, "multiplier", 1.0).forGetter(WeightModifier::multiplier),
                StrictCodecs.strictOptional(Codec.DOUBLE, "flat_bonus", 0.0).forGetter(WeightModifier::flatBonus)
        ).apply(instance, WeightModifier::new));
    }

    public record OpportunityBlueprint(
            String approachId,
            ResourceLocation questDefinitionId,
            String competingGroupId,
            String ownership,
            String discoveryChannel,
            boolean informalInvitation,
            String giverRole,
            int priority,
            long durationTicks,
            List<String> roleTags,
            List<String> consequenceTags) {

        public static final Codec<OpportunityBlueprint> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("approach").forGetter(OpportunityBlueprint::approachId),
                ResourceLocation.CODEC.fieldOf("quest").forGetter(OpportunityBlueprint::questDefinitionId),
                StrictCodecs.strictOptional(Codec.STRING, "competing_group", "")
                        .forGetter(OpportunityBlueprint::competingGroupId),
                StrictCodecs.strictOptional(Codec.STRING, "ownership", "personal")
                        .forGetter(OpportunityBlueprint::ownership),
                StrictCodecs.strictOptional(Codec.STRING, "discovery_channel", "direct_offer")
                        .forGetter(OpportunityBlueprint::discoveryChannel),
                StrictCodecs.strictOptional(Codec.BOOL, "informal_invitation", false)
                        .forGetter(OpportunityBlueprint::informalInvitation),
                StrictCodecs.strictOptional(Codec.STRING, "giver_role", "primary")
                        .forGetter(OpportunityBlueprint::giverRole),
                StrictCodecs.strictOptional(Codec.INT, "priority", 2).forGetter(OpportunityBlueprint::priority),
                StrictCodecs.strictOptional(Codec.LONG, "duration_ticks", 24000L)
                        .forGetter(OpportunityBlueprint::durationTicks),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "role_tags", List.of())
                        .forGetter(OpportunityBlueprint::roleTags),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "consequences", List.of())
                        .forGetter(OpportunityBlueprint::consequenceTags)
        ).apply(instance, OpportunityBlueprint::new));
    }

    public record AutonomyRule(
            boolean enabled,
            long minElapsedTicks,
            long durationTicks,
            double successChance,
            String outcomeTag,
            int severityDelta,
            boolean allowCompetition) {

        public static final Codec<AutonomyRule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                StrictCodecs.strictOptional(Codec.BOOL, "enabled", true).forGetter(AutonomyRule::enabled),
                StrictCodecs.strictOptional(Codec.LONG, "min_elapsed_ticks", 12000L)
                        .forGetter(AutonomyRule::minElapsedTicks),
                StrictCodecs.strictOptional(Codec.LONG, "duration_ticks", 6000L)
                        .forGetter(AutonomyRule::durationTicks),
                StrictCodecs.strictOptional(Codec.DOUBLE, "success_chance", 0.65)
                        .forGetter(AutonomyRule::successChance),
                StrictCodecs.strictOptional(Codec.STRING, "outcome", "npc_resolved")
                        .forGetter(AutonomyRule::outcomeTag),
                StrictCodecs.strictOptional(Codec.INT, "severity_delta", -40)
                        .forGetter(AutonomyRule::severityDelta),
                StrictCodecs.strictOptional(Codec.BOOL, "allow_competition", true)
                        .forGetter(AutonomyRule::allowCompetition)
        ).apply(instance, AutonomyRule::new));
    }

    private record TailBlock(
            List<WeightModifier> weightModifiers,
            List<OpportunityBlueprint> opportunities,
            Optional<AutonomyRule> autonomousResolution,
            List<String> consequences,
            long cooldownTicks,
            int narrativeComplexityMin) {
        static final com.mojang.serialization.MapCodec<TailBlock> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                StrictCodecs.strictOptional(WeightModifier.CODEC.listOf(), "weight_modifiers", List.of())
                        .forGetter(TailBlock::weightModifiers),
                OpportunityBlueprint.CODEC.listOf().fieldOf("opportunities")
                        .forGetter(TailBlock::opportunities),
                StrictCodecs.strictOptional(AutonomyRule.CODEC, "autonomous_resolution")
                        .forGetter(TailBlock::autonomousResolution),
                StrictCodecs.strictOptional(Codec.STRING.listOf(), "consequences", List.of())
                        .forGetter(TailBlock::consequences),
                StrictCodecs.strictOptional(
                        Codec.LONG.flatXmap(
                                v -> v < 0L
                                        ? com.mojang.serialization.DataResult.error(() -> "cooldown_ticks must be >= 0 (got " + v + ")")
                                        : com.mojang.serialization.DataResult.success(v),
                                com.mojang.serialization.DataResult::success),
                        "cooldown_ticks", 24000L)
                        .forGetter(TailBlock::cooldownTicks),
                StrictCodecs.strictOptional(Codec.intRange(1, 3), "narrative_complexity_min", 1)
                        .forGetter(TailBlock::narrativeComplexityMin)
        ).apply(i, TailBlock::new));
    }

    public static final Codec<StoryArchetypeDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(StoryArchetypeDefinition::id),
            StrictCodecs.strictOptional(Codec.BOOL, "enabled", true).forGetter(StoryArchetypeDefinition::enabled),
            StrictCodecs.strictOptional(CircumstanceCategory.CODEC, "category", CircumstanceCategory.CUSTOM)
                    .forGetter(StoryArchetypeDefinition::category),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "lifestyle_tags", List.of())
                    .forGetter(StoryArchetypeDefinition::lifestyleTags),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "profession_categories", List.of())
                    .forGetter(StoryArchetypeDefinition::professionCategories),
            StrictCodecs.strictOptional(ResourceLocation.CODEC.listOf(), "trigger_circumstances", List.of())
                    .forGetter(StoryArchetypeDefinition::triggerCircumstanceTypes),
            StrictCodecs.strictOptional(ResourceLocation.CODEC.listOf(), "trigger_events", List.of())
                    .forGetter(StoryArchetypeDefinition::triggerEventTypes),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "trigger_motivations", List.of())
                    .forGetter(StoryArchetypeDefinition::triggerMotivationCategories),
            StrictCodecs.strictOptional(Codec.intRange(0, 100), "min_severity", 0)
                    .forGetter(StoryArchetypeDefinition::minSeverity),
            StrictCodecs.strictOptional(Codec.intRange(0, 100), "max_severity", 100)
                    .forGetter(StoryArchetypeDefinition::maxSeverity),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "required_capabilities", List.of())
                    .forGetter(StoryArchetypeDefinition::requiredCapabilities),
            StrictCodecs.strictOptional(RoleSelector.CODEC.listOf(), "participant_roles", List.of())
                    .forGetter(StoryArchetypeDefinition::participantRoles),
            StrictCodecs.strictOptional(Codec.STRING, "location_mode", "settlement")
                    .forGetter(StoryArchetypeDefinition::locationMode),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "base_weight", 10)
                    .forGetter(StoryArchetypeDefinition::baseWeight),
            TailBlock.MAP_CODEC.forGetter(def -> new TailBlock(
                    def.weightModifiers, def.opportunities, def.autonomousResolution,
                    def.consequences, def.cooldownTicks, def.narrativeComplexityMin))
    ).apply(instance, (id, en, cat, life, prof, tc, te, tm, minS, maxS, caps, roles, loc, bw, tail) ->
            new StoryArchetypeDefinition(id, en, cat, life, prof, tc, te, tm, minS, maxS, caps, roles, loc, bw,
                    tail.weightModifiers, tail.opportunities, tail.autonomousResolution, tail.consequences,
                    tail.cooldownTicks, tail.narrativeComplexityMin)));
}
