package dev.otectus.mcaquests.narrative.dialogue;

/**
 * Epistemic boundary defining how an NPC speaker knows about a circumstance or event.
 */
public enum KnowledgeScope {
    DIRECT_WITNESS("direct_witness", false),
    SETTLEMENT_COMMON("settlement_common", false),
    PROFESSION_NETWORK("profession_network", false),
    RUMOR_HEARSAY("rumor_hearsay", true),
    FACTION_INTERNAL("faction_internal", false),
    UNKNOWN("unknown", true);

    private final String serializedName;
    private final boolean uncertain;

    KnowledgeScope(String serializedName, boolean uncertain) {
        this.serializedName = serializedName;
        this.uncertain = uncertain;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isUncertain() {
        return uncertain;
    }

    public boolean isKnown() {
        return this != UNKNOWN;
    }

    public static KnowledgeScope byName(String name) {
        if (name == null) {
            return SETTLEMENT_COMMON;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (KnowledgeScope s : values()) {
            if (s.serializedName.equals(norm)) {
                return s;
            }
        }
        return SETTLEMENT_COMMON;
    }
}
