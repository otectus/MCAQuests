package dev.otectus.mcaquests.api.guide;

/**
 * What a guide's destination is, to the task (1.9.0). One coordinate cannot say all of these.
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum TargetRole {

    /** What the player interacts with now. */
    ACTION_TARGET,
    /** The next known transition on the way: a portal. */
    TRAVEL_LEG,
    /** The person or place the task concerns. */
    FINAL_SUBJECT,
    /** A place from which the subject can be reached. */
    APPROACH,
    /** A suggestion for where goods or creatures may be found; never a requirement. */
    SUGGESTED_SOURCE,
    /** An area with incomplete evidence, to search. */
    SEARCH_REGION,
    /** The area the objective's own rule accepts. */
    SUCCESS_REGION;

    private static final TargetRole[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static TargetRole byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.role." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
