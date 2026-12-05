package dev.otectus.mcaquests.api.guide;

/**
 * What is known about where an objective happens (1.9.0).
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum LocationState {

    /** It has no place: it can be done anywhere. */
    NONE,
    /** A loaded person or creature, followed as they move. */
    LIVE,
    /** A verified fixed position. */
    FIXED,
    /** A search result: a region, not a doorstep. */
    APPROXIMATE,
    /** Where somebody was last seen or is known to live; they may have moved. */
    LAST_KNOWN,
    /** A search for it is queued or running. */
    SEARCHING,
    /** The search could not run yet: the server's search queue is full or it failed and will retry. */
    DEFERRED,
    /** Nothing is known, and the searched area held no match. */
    UNKNOWN,
    /** The mod cannot determine it: a modded dimension's entrance, an add-on objective with no location. */
    UNSUPPORTED,
    /** The quest keeps it back on purpose: finding it is the task. */
    WITHHELD;

    private static final LocationState[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static LocationState byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.location." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
