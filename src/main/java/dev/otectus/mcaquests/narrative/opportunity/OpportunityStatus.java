package dev.otectus.mcaquests.narrative.opportunity;

/**
 * Lifecycle state of a dynamic {@link QuestOpportunity}.
 */
public enum OpportunityStatus {
    AVAILABLE("available", true),
    CLAIMED("claimed", true),
    IN_PROGRESS("in_progress", true),
    ESCALATED("escalated", true),
    COMPLETED("completed", false),
    EXPIRED("expired", false),
    RETIRED("retired", false),
    FAILED("failed", false);

    private final String serializedName;
    private final boolean live;

    OpportunityStatus(String serializedName, boolean live) {
        this.serializedName = serializedName;
        this.live = live;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isLive() {
        return live;
    }

    public boolean isTerminal() {
        return !live;
    }

    public static OpportunityStatus byName(String name) {
        if (name == null) {
            return AVAILABLE;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (OpportunityStatus value : values()) {
            if (value.serializedName.equals(norm)) {
                return value;
            }
        }
        return AVAILABLE;
    }
}
