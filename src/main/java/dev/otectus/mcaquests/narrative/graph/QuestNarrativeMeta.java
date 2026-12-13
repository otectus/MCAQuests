package dev.otectus.mcaquests.narrative.graph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Optional 2.0.0 emergent narrative metadata attached to a {@code QuestDefinition}.
 */
public record QuestNarrativeMeta(
        Optional<ResourceLocation> archetypeId,
        String circumstanceCategory,
        List<String> lifestyleTags,
        boolean allowRandomDirectOffer,
        boolean allowEmergentOpportunity,
        String ownership,
        String discoveryChannel,
        boolean informalInvitation,
        String explorationPromptKey,
        Optional<QuestGraphDefinition> graph) {

    public static final QuestNarrativeMeta NONE = new QuestNarrativeMeta(
            Optional.empty(), "", List.of(), true, true, "personal", "direct_offer",
            false, "", Optional.empty());

    public static final Codec<QuestNarrativeMeta> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(ResourceLocation.CODEC, "archetype").forGetter(QuestNarrativeMeta::archetypeId),
            StrictCodecs.strictOptional(Codec.STRING, "circumstance_category", "")
                    .forGetter(QuestNarrativeMeta::circumstanceCategory),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "lifestyle_tags", List.of())
                    .forGetter(QuestNarrativeMeta::lifestyleTags),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_random_direct_offer", true)
                    .forGetter(QuestNarrativeMeta::allowRandomDirectOffer),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_emergent_opportunity", true)
                    .forGetter(QuestNarrativeMeta::allowEmergentOpportunity),
            StrictCodecs.strictOptional(Codec.STRING, "ownership", "personal")
                    .forGetter(QuestNarrativeMeta::ownership),
            StrictCodecs.strictOptional(Codec.STRING, "discovery_channel", "direct_offer")
                    .forGetter(QuestNarrativeMeta::discoveryChannel),
            StrictCodecs.strictOptional(Codec.BOOL, "informal_invitation", false)
                    .forGetter(QuestNarrativeMeta::informalInvitation),
            StrictCodecs.strictOptional(Codec.STRING, "exploration_prompt_key", "")
                    .forGetter(QuestNarrativeMeta::explorationPromptKey),
            StrictCodecs.strictOptional(QuestGraphDefinition.CODEC, "graph").forGetter(QuestNarrativeMeta::graph)
    ).apply(instance, QuestNarrativeMeta::new));
}
