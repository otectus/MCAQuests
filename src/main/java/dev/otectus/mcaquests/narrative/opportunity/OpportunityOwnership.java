package dev.otectus.mcaquests.narrative.opportunity;

/**
 * Multiplayer ownership model for a {@link QuestOpportunity}.
 */
public enum OpportunityOwnership {
    PERSONAL("personal"),
    SHARED_COOPERATIVE("shared_cooperative"),
    SETTLEMENT_WIDE("settlement_wide"),
    FACTION("faction"),
    COMPETITIVE("competitive");

    private final String serializedName;

    OpportunityOwnership(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean allowsMultipleClaimants() {
        return this == SHARED_COOPERATIVE || this == SETTLEMENT_WIDE || this == FACTION;
    }

    public static OpportunityOwnership byName(String name) {
        if (name == null) {
            return PERSONAL;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (OpportunityOwnership value : values()) {
            if (value.serializedName.equals(norm)) {
                return value;
            }
        }
        return PERSONAL;
    }
}
