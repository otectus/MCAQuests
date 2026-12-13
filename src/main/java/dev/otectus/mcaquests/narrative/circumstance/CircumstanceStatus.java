package dev.otectus.mcaquests.narrative.circumstance;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import java.util.Locale;

/**
 * Lifecycle state of a persistent world {@link Circumstance}.
 */
public enum CircumstanceStatus {
    EMERGING("emerging", true),
    ACTIVE("active", true),
    ESCALATING("escalating", true),
    RESOLVING("resolving", true),
    RESOLVED("resolved", false),
    EXPIRED("expired", false),
    RETIRED("retired", false);

    public static final Codec<CircumstanceStatus> CODEC = Codec.STRING.comapFlatMap(raw -> {
        String key = raw.toLowerCase(Locale.ROOT);
        for (CircumstanceStatus v : values()) {
            if (v.serializedName.equals(key)) {
                return DataResult.success(v);
            }
        }
        return DataResult.error(() -> "Unknown circumstance status: " + raw);
    }, CircumstanceStatus::serializedName);

    private final String serializedName;
    private final boolean live;

    CircumstanceStatus(String serializedName, boolean live) {
        this.serializedName = serializedName;
        this.live = live;
    }

    public String serializedName() {
        return serializedName;
    }

    /** True while the circumstance can still generate, sustain, or transform opportunities. */
    public boolean isLive() {
        return live;
    }

    public boolean isTerminal() {
        return !live;
    }
}
