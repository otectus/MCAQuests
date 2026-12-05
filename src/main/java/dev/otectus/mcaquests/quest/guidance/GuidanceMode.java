package dev.otectus.mcaquests.quest.guidance;

import java.util.Locale;

/**
 * How a player wants to be guided (1.9.0).
 *
 * <p>Before 1.9.0 there was one nullable "tracked quest", and null had to mean both "pick for me" and
 * "show nothing": the follow key documented its last step as turning the beacon off, while the
 * selector answered a null by marking the first quest that could name a place. The three states are
 * now three values.
 *
 * <p>The ordinal is on the wire and the lower-case name is in the save; entries are appended only.
 */
public enum GuidanceMode {

    /** The mod recommends a task from the player's active work, and says why. */
    AUTO,
    /** Follow exactly this quest or project, and optionally exactly this objective. Never substituted. */
    FOCUS,
    /** No automatic world marker, outline, or exported map point. The journal still answers. */
    OFF;

    private static final GuidanceMode[] VALUES = values();

    public static GuidanceMode byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : AUTO;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static GuidanceMode byId(String id) {
        for (GuidanceMode mode : VALUES) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return AUTO;
    }
}
