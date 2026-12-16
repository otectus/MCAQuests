package dev.otectus.mcaquests.narrative.epistemic;

import java.util.Locale;

/**
 * Three-tier provenance-strict epistemic memory model (Runecraft §06 / Conversations 2.0.0).
 */
public enum EpistemicTier {
    DIRECT_WITNESS("direct_witness"),
    ATTRIBUTED_RUMOR("attributed_rumor"),
    PUBLIC_OUTCOME("public_outcome");

    private final String serializedName;

    EpistemicTier(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static EpistemicTier byName(String raw) {
        if (raw != null) {
            String norm = raw.trim().toLowerCase(Locale.ROOT);
            for (EpistemicTier t : values()) {
                if (t.serializedName.equals(norm)) {
                    return t;
                }
            }
        }
        return PUBLIC_OUTCOME;
    }
}
