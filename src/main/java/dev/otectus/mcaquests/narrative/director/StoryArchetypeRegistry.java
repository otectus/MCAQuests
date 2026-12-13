package dev.otectus.mcaquests.narrative.director;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Atomic, reloadable registry of {@link StoryArchetypeDefinition}s.
 */
public final class StoryArchetypeRegistry {

    private static volatile Map<ResourceLocation, StoryArchetypeDefinition> archetypes = Map.of();
    private static volatile int generation;

    private StoryArchetypeRegistry() {
    }

    public static void replaceAll(Map<ResourceLocation, StoryArchetypeDefinition> next) {
        archetypes = Collections.unmodifiableMap(new LinkedHashMap<>(next));
        generation++;
    }

    public static Optional<StoryArchetypeDefinition> get(ResourceLocation id) {
        return id == null ? Optional.empty() : Optional.ofNullable(archetypes.get(id));
    }

    public static Collection<StoryArchetypeDefinition> all() {
        return archetypes.values();
    }

    public static int size() {
        return archetypes.size();
    }

    public static int generation() {
        return generation;
    }
}
