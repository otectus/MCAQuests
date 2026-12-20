package dev.otectus.mcaquests.narrative.graph;

/**
 * Trigger governing an automatic edge transition between nodes in a {@link QuestGraphDefinition}.
 */
public enum TransitionTrigger {
    ALL_REQUIRED_COMPLETE("all_required_complete"),
    ANY_OBJECTIVE_COMPLETE("any_objective_complete"),
    OBJECTIVE_COMPLETE("objective_complete"),
    PLAYER_CHOICE("player_choice"),
    CIRCUMSTANCE_CHANGED("circumstance_changed"),
    TIME_ELAPSED("time_elapsed"),
    CONDITION_MET("condition_met");

    private final String serializedName;

    TransitionTrigger(String serializedName) {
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
        for (TransitionTrigger v : values()) {
            if (v.serializedName.equals(norm)) {
                return true;
            }
        }
        return false;
    }

    public static TransitionTrigger byName(String name) {
        if (name == null) {
            return ALL_REQUIRED_COMPLETE;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (TransitionTrigger v : values()) {
            if (v.serializedName.equals(norm)) {
                return v;
            }
        }
        return ALL_REQUIRED_COMPLETE;
    }
}
