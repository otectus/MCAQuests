package dev.otectus.mcaquests.narrative.graph;

/**
 * Resolution kind when a branching quest reaches a terminal node.
 */
public enum OutcomeKind {
    NONE("none", false),
    SUCCESS("success", true),
    PARTIAL_SUCCESS("partial_success", true),
    NEGOTIATED("negotiated", true),
    FAILURE("failure", true),
    ABANDONED("abandoned", true);

    private final String serializedName;
    private final boolean terminal;

    OutcomeKind(String serializedName, boolean terminal) {
        this.serializedName = serializedName;
        this.terminal = terminal;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isTerminal() {
        return terminal;
    }

    public boolean isPositiveCompletion() {
        return this == SUCCESS || this == PARTIAL_SUCCESS || this == NEGOTIATED;
    }

    public static boolean isSupportedName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (OutcomeKind v : values()) {
            if (v.serializedName.equals(norm)) {
                return true;
            }
        }
        return false;
    }

    public static OutcomeKind byName(String name) {
        if (name == null) {
            return NONE;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (OutcomeKind v : values()) {
            if (v.serializedName.equals(norm)) {
                return v;
            }
        }
        return NONE;
    }
}
