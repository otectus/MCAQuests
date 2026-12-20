package dev.otectus.mcaquests.narrative.graph;

/**
 * How objectives mapped to a {@link QuestGraphNode} must be satisfied before leaving the node.
 */
public enum ObjectiveMode {
    ALL("all"),
    ANY("any"),
    WEIGHTED("weighted");

    private final String serializedName;

    ObjectiveMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static boolean isSupportedName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (ObjectiveMode v : values()) {
            if (v.serializedName.equals(norm)) {
                return true;
            }
        }
        return false;
    }

    public static ObjectiveMode byName(String name) {
        if (name == null) {
            return ALL;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (ObjectiveMode v : values()) {
            if (v.serializedName.equals(norm)) {
                return v;
            }
        }
        return ALL;
    }
}
