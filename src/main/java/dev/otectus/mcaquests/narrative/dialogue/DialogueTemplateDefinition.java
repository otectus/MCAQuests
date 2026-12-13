package dev.otectus.mcaquests.narrative.dialogue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Data-driven contextual dialogue template loaded from
 * {@code data/<ns>/mcaquests/narrative_dialogue/*.json}. Always stores translation keys rather
 * than inline English literals so full multi-locale parity is enforced.
 */
public record DialogueTemplateDefinition(
        ResourceLocation id,
        boolean enabled,
        List<String> circumstanceCategories,
        List<String> speakerRoles,
        List<String> allowedKnowledgeScopes,
        String tone,
        String lineKey,
        String rumorFrameKey,
        String topicTag,
        int weight) {

    public static final Codec<DialogueTemplateDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("id").forGetter(DialogueTemplateDefinition::id),
            StrictCodecs.strictOptional(Codec.BOOL, "enabled", true).forGetter(DialogueTemplateDefinition::enabled),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "circumstance_categories", List.of())
                    .forGetter(DialogueTemplateDefinition::circumstanceCategories),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "speaker_roles", List.of())
                    .forGetter(DialogueTemplateDefinition::speakerRoles),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "knowledge_scopes", List.of())
                    .forGetter(DialogueTemplateDefinition::allowedKnowledgeScopes),
            StrictCodecs.strictOptional(Codec.STRING, "tone", "neutral").forGetter(DialogueTemplateDefinition::tone),
            Codec.STRING.fieldOf("line_key").forGetter(DialogueTemplateDefinition::lineKey),
            StrictCodecs.strictOptional(Codec.STRING, "rumor_frame_key",
                    "mcaquests.dialogue.narrative.rumor_frame")
                    .forGetter(DialogueTemplateDefinition::rumorFrameKey),
            StrictCodecs.strictOptional(Codec.STRING, "topic_tag", "general")
                    .forGetter(DialogueTemplateDefinition::topicTag),
            StrictCodecs.strictOptional(Codec.INT, "weight", 10).forGetter(DialogueTemplateDefinition::weight)
    ).apply(instance, DialogueTemplateDefinition::new));

    public boolean matches(String category, String role, KnowledgeScope scope) {
        if (!enabled) {
            return false;
        }
        if (!circumstanceCategories.isEmpty() && !circumstanceCategories.contains(category)) {
            return false;
        }
        if (!speakerRoles.isEmpty() && !speakerRoles.contains(role)) {
            return false;
        }
        if (!allowedKnowledgeScopes.isEmpty() && !allowedKnowledgeScopes.contains(scope.serializedName())) {
            return false;
        }
        return true;
    }
}
