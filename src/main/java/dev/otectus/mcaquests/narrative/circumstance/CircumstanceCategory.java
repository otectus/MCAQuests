package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;

/**
 * Thematic domain of a circumstance or narrative event.
 */
public enum CircumstanceCategory {
    FOOD_SUPPLY("food_supply", false),
    RESOURCE_SHORTAGE("resource_shortage", false),
    INFRASTRUCTURE("infrastructure", false),
    SAFETY("safety", true),
    CRIME("crime", true),
    HEALTH("health", false),
    ECONOMY("economy", false),
    SOCIAL("social", false),
    FAMILY("family", false),
    PROFESSION("profession", false),
    POLITICS("politics", false),
    CONFLICT("conflict", true),
    RELIGION("religion", false),
    SCHOLARSHIP("scholarship", false),
    EXPLORATION("exploration", true),
    CELEBRATION("celebration", false),
    MIGRATION("migration", false),
    CUSTOM("custom", false);

    public static final Codec<CircumstanceCategory> CODEC = Codec.STRING.comapFlatMap(raw -> {
        String key = raw.toLowerCase(Locale.ROOT);
        for (CircumstanceCategory v : values()) {
            if (v.serializedName.equals(key)) {
                return DataResult.success(v);
            }
        }
        return DataResult.error(() -> "Unknown circumstance category: " + raw);
    }, CircumstanceCategory::serializedName);

    private final String serializedName;
    private final boolean combatOriented;

    CircumstanceCategory(String serializedName, boolean combatOriented) {
        this.serializedName = serializedName;
        this.combatOriented = combatOriented;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isCombatOriented() {
        return combatOriented;
    }
}
