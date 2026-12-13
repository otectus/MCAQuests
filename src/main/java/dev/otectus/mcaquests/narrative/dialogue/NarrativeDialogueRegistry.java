package dev.otectus.mcaquests.narrative.dialogue;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory registry of loaded {@link DialogueTemplateDefinition} entries.
 */
public final class NarrativeDialogueRegistry {

    private static volatile Map<ResourceLocation, DialogueTemplateDefinition> templates = Collections.emptyMap();

    private NarrativeDialogueRegistry() {
    }

    public static void setTemplates(Map<ResourceLocation, DialogueTemplateDefinition> loaded) {
        templates = loaded == null ? Collections.emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
    }

    public static Optional<DialogueTemplateDefinition> get(ResourceLocation id) {
        return Optional.ofNullable(templates.get(id));
    }

    public static Collection<DialogueTemplateDefinition> all() {
        return templates.values();
    }

    public static int size() {
        return templates.size();
    }
}
