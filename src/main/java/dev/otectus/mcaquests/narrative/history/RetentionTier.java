package dev.otectus.mcaquests.narrative.history;

import java.util.Locale;

/**
 * Three-tier retention ladder governing Chronicle compaction (Runecraft §14).
 */
public enum RetentionTier {
    KEEP_BRIEFLY("keep_briefly", 1),
    CONDENSED_LOCAL("condensed_local", 2),
    LANDMARK("landmark", 3);

    private final String serializedName;
    private final int priority;

    RetentionTier(String serializedName, int priority) {
        this.serializedName = serializedName;
        this.priority = priority;
    }

    public String serializedName() {
        return serializedName;
    }

    public int priority() {
        return priority;
    }

    public static RetentionTier inferDefault(HistorySignificance sig) {
        if (sig == null) return KEEP_BRIEFLY;
        return switch (sig) {
            case EPOCH, MAJOR -> LANDMARK;
            case NOTABLE -> CONDENSED_LOCAL;
            case MINOR -> KEEP_BRIEFLY;
        };
    }

    public static RetentionTier byName(String name, HistorySignificance fallbackSig) {
        if (name == null || name.isBlank()) {
            return inferDefault(fallbackSig);
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (RetentionTier t : values()) {
            if (t.serializedName.equals(lower) || t.name().equalsIgnoreCase(lower)) {
                return t;
            }
        }
        return inferDefault(fallbackSig);
    }
}
