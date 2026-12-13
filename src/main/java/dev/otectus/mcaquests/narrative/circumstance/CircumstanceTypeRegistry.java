package dev.otectus.mcaquests.narrative.circumstance;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Atomic, reloadable registry of {@link CircumstanceTypeDefinition}s.
 */
public final class CircumstanceTypeRegistry {

    private static volatile Map<ResourceLocation, CircumstanceTypeDefinition> definitions = Map.of();
    private static volatile int generation;

    private CircumstanceTypeRegistry() {
    }

    public static void replaceAll(Map<ResourceLocation, CircumstanceTypeDefinition> next) {
        definitions = Collections.unmodifiableMap(new LinkedHashMap<>(next));
        generation++;
    }

    public static Optional<CircumstanceTypeDefinition> get(ResourceLocation id) {
        return id == null ? Optional.empty() : Optional.ofNullable(definitions.get(id));
    }

    public static Collection<CircumstanceTypeDefinition> all() {
        return definitions.values();
    }

    public static int size() {
        return definitions.size();
    }

    public static int generation() {
        return generation;
    }

    public static boolean contains(ResourceLocation id) {
        return id != null && definitions.containsKey(id);
    }
}
