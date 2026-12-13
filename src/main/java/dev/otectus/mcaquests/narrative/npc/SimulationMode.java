package dev.otectus.mcaquests.narrative.npc;

/**
 * Distinguishes physically delegated NPC actions (owned by companion mods when available) from
 * bounded abstract off-screen progression.
 */
public enum SimulationMode {
    PHYSICAL_DELEGATED("physical_delegated"),
    ABSTRACT_OFFSCREEN("abstract_offscreen");

    private final String serializedName;

    SimulationMode(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static SimulationMode byName(String name) {
        if (name == null) {
            return ABSTRACT_OFFSCREEN;
        }
        String norm = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (SimulationMode m : values()) {
            if (m.serializedName.equals(norm)) {
                return m;
            }
        }
        return ABSTRACT_OFFSCREEN;
    }
}
