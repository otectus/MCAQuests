package dev.otectus.mcaquests.narrative.npc;

/**
 * Categorized personal/professional life drivers behind NPC stories and autonomy.
 */
public enum MotivationCategory {
    IMMEDIATE_NEED("immediate_need"),
    LONG_TERM_ASPIRATION("long_term_aspiration"),
    PROFESSIONAL_AMBITION("professional_ambition"),
    PERSONAL_OBLIGATION("personal_obligation"),
    FAMILY_CONCERN("family_concern"),
    SOCIAL_RELATIONSHIP("social_relationship"),
    FINANCIAL_CONCERN("financial_concern"),
    RELIGIOUS_INTEREST("religious_interest"),
    PERSONAL_RIVALRY("personal_rivalry"),
    SAFETY_FEAR("safety_fear");

    private final String serializedName;

    MotivationCategory(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static MotivationCategory byName(String name) {
        if (name == null) {
            return IMMEDIATE_NEED;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (MotivationCategory v : values()) {
            if (v.serializedName.equals(norm)) {
                return v;
            }
        }
        return IMMEDIATE_NEED;
    }
}
