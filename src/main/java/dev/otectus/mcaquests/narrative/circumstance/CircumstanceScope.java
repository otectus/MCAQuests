package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;

/**
 * Spatial or social scope of a {@link Circumstance}.
 */
public enum CircumstanceScope {
    WORLD("world"),
    DIMENSION("dimension"),
    SETTLEMENT("settlement"),
    FACTION("faction"),
    FAMILY("family"),
    NPC("npc"),
    REGION("region");

    public static final Codec<CircumstanceScope> CODEC = Codec.STRING.comapFlatMap(raw -> {
        String key = raw.toLowerCase(Locale.ROOT);
        for (CircumstanceScope v : values()) {
            if (v.serializedName.equals(key)) {
                return DataResult.success(v);
            }
        }
        return DataResult.error(() -> "Unknown circumstance scope: " + raw);
    }, CircumstanceScope::serializedName);

    private final String serializedName;

    CircumstanceScope(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }
}
