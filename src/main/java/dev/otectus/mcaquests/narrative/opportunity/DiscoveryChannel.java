package dev.otectus.mcaquests.narrative.opportunity;

/**
 * How a player naturally discovers a dynamic opportunity in the world.
 */
public enum DiscoveryChannel {
    DIRECT_OFFER("direct_offer"),
    CONVERSATION("conversation"),
    NOTICEBOARD("noticeboard"),
    CORRESPONDENCE("correspondence"),
    EXPLORATION("exploration"),
    AUTONOMOUS_RUMOR("autonomous_rumor");

    private final String serializedName;

    DiscoveryChannel(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    /** Whether talking directly to the giver villager may surface this offer on their menu. */
    public boolean surfacesOnVillagerMenu() {
        return this == DIRECT_OFFER || this == CONVERSATION || this == AUTONOMOUS_RUMOR;
    }

    /** Whether settlement boards / opportunities UI list this without walking up to the NPC. */
    public boolean surfacesInOpportunitiesBoard() {
        return this != EXPLORATION;
    }

    public static DiscoveryChannel byName(String name) {
        if (name == null) {
            return DIRECT_OFFER;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (DiscoveryChannel value : values()) {
            if (value.serializedName.equals(norm)) {
                return value;
            }
        }
        return DIRECT_OFFER;
    }
}
