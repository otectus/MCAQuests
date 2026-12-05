package dev.otectus.mcaquests.api.guide;

/**
 * What kind of number an objective's progress is (1.9.0): whether it can fall, reset, or is kept.
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum ProgressKind {

    /** Credited for good as it is earned. */
    ACCUMULATED,
    /** What the player is carrying now; it falls if the goods are lost or spent. */
    POSSESSION,
    /** A condition that has to stay true; it can reset. */
    MAINTAINED,
    /** Whole completed intervals, such as work shifts. */
    INTERVAL,
    /** A village project's shared total. */
    SHARED,
    /** A single event: done or not. */
    ONCE;

    private static final ProgressKind[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static ProgressKind byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.kind." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
