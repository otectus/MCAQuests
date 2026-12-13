package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;

/**
 * Origin and authority classification of a {@link Circumstance}.
 */
public enum CircumstanceProvenance {
    /** Directly observed in live Minecraft/MCA world state (e.g. active raid, villager death, low food). */
    OBSERVED_WORLD("observed_world"),
    /** Supplied by an authoritative external companion simulation (e.g. Kingdoms, Crime, Townstead). */
    EXTERNAL_SIMULATION("external_simulation"),
    /** Synthesized by the narrative director when world state does not contradict it. */
    GENERATED_NARRATIVE("generated_narrative");

    public static final Codec<CircumstanceProvenance> CODEC = Codec.STRING.comapFlatMap(raw -> {
        String key = raw.toLowerCase(Locale.ROOT);
        for (CircumstanceProvenance v : values()) {
            if (v.serializedName.equals(key)) {
                return DataResult.success(v);
            }
        }
        return DataResult.error(() -> "Unknown circumstance provenance: " + raw);
    }, CircumstanceProvenance::serializedName);

    private final String serializedName;

    CircumstanceProvenance(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isAuthoritative() {
        return this == OBSERVED_WORLD || this == EXTERNAL_SIMULATION;
    }
}
