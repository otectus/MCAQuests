package dev.otectus.mcaquests.narrative.graph;

/**
 * Execution ordering semantics for a {@link QuestGraphNode}.
 */
public enum NodeExecutionMode {
    SEQUENTIAL("sequential"),
    PARALLEL("parallel"),
    OPTIONAL_SIDE("optional_side");

    private final String serializedName;

    NodeExecutionMode(String serializedName) {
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
        for (NodeExecutionMode v : values()) {
            if (v.serializedName.equals(norm)) {
                return true;
            }
        }
        return false;
    }

    public static NodeExecutionMode byName(String name) {
        if (name == null) {
            return SEQUENTIAL;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (NodeExecutionMode v : values()) {
            if (v.serializedName.equals(norm)) {
                return v;
            }
        }
        return SEQUENTIAL;
    }
}
