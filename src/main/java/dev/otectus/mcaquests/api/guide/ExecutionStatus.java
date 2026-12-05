package dev.otectus.mcaquests.api.guide;

/**
 * Whether an objective can be worked on right now (1.9.0).
 *
 * <p>One of three separate statuses a guide carries, with {@link LocationState} and
 * {@link ObservationQuality}: a quest can be actionable with no location at all ("craft a compass"), or
 * have a known coordinate while a datapack edit has paused it.
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum ExecutionStatus {

    /** The player can act on it now. */
    ACTIONABLE,
    /** A condition is being observed or a timer is running; there is nothing to do but wait or keep it true. */
    WAITING,
    /** Something the player can resolve stands in the way: goods missing, a prerequisite, a journey not started. */
    BLOCKED,
    /** What it reads cannot be read: an optional mod is missing or a subject is not observable. */
    UNAVAILABLE,
    /** The whole quest is paused by a rule above its objectives: a changed definition, a held transfer. */
    PAUSED,
    /** Done. */
    COMPLETE,
    /** The person it was about is gone for good. */
    LOST;

    private static final ExecutionStatus[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static ExecutionStatus byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.status." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
