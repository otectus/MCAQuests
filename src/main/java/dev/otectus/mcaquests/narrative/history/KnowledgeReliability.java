package dev.otectus.mcaquests.narrative.history;

/**
 * Epistemic reliability tier distinguishing objective recorded facts from rumors or claims.
 */
public enum KnowledgeReliability {
    VERIFIED_FACT("verified_fact"),
    OFFICIAL_LEDGER("official_ledger"),
    WITNESS_ACCOUNT("witness_account"),
    RUMOR_HEARSAY("rumor_hearsay");

    private final String serializedName;

    KnowledgeReliability(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static KnowledgeReliability byName(String name) {
        if (name == null) return VERIFIED_FACT;
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (KnowledgeReliability v : values()) {
            if (v.serializedName.equals(norm)) return v;
        }
        return VERIFIED_FACT;
    }
}
