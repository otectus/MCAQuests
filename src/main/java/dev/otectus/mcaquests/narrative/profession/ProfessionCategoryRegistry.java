package dev.otectus.mcaquests.narrative.profession;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory registry of loaded {@link ProfessionCategory} definitions.
 */
public final class ProfessionCategoryRegistry {

    private static volatile Map<ResourceLocation, ProfessionCategory> categories = Collections.emptyMap();

    private ProfessionCategoryRegistry() {
    }

    public static void setCategories(Map<ResourceLocation, ProfessionCategory> loaded) {
        categories = loaded == null ? Collections.emptyMap() : Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
    }

    public static Optional<ProfessionCategory> get(ResourceLocation id) {
        return Optional.ofNullable(categories.get(id));
    }

    public static Collection<ProfessionCategory> all() {
        return categories.values();
    }

    public static List<ProfessionCategory> matchingVillagerProfession(ResourceLocation professionId) {
        if (professionId == null) {
            return List.of();
        }
        String str = professionId.toString();
        String path = professionId.getPath();
        List<ProfessionCategory> out = new ArrayList<>();
        for (ProfessionCategory c : categories.values()) {
            for (String match : c.villagerProfessionIds()) {
                if (match.equals(str) || match.equals(path)) {
                    out.add(c);
                    break;
                }
            }
        }
        return out;
    }

    public static int size() {
        return categories.size();
    }
}
