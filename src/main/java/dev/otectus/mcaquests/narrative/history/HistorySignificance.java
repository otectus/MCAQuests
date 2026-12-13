package dev.otectus.mcaquests.narrative.history;

/**
 * Narrative significance tier used to filter storage, chronicles, and compaction retention.
 */
public enum HistorySignificance {
    MINOR("minor", 1),
    NOTABLE("notable", 2),
    MAJOR("major", 3),
    EPOCH("epoch", 4);

    private final String serializedName;
    private final int level;

    HistorySignificance(String serializedName, int level) {
        this.serializedName = serializedName;
        this.level = level;
    }

    public String serializedName() {
        return serializedName;
    }

    public int level() {
        return level;
    }

    public static HistorySignificance byName(String name) {
        if (name == null) return NOTABLE;
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (HistorySignificance v : values()) {
            if (v.serializedName.equals(norm)) return v;
        }
        return NOTABLE;
    }

    public static HistorySignificance fromThresholdLevel(int level) {
        return switch (Math.max(1, Math.min(4, level))) {
            case 1 -> MINOR;
            case 2 -> NOTABLE;
            case 3 -> MAJOR;
            default -> EPOCH;
        };
    }
}
