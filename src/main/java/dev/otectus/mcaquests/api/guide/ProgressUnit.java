package dev.otectus.mcaquests.api.guide;

/**
 * What an objective's counter counts (1.9.0), so "3/6" is never left to interpretation.
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum ProgressUnit {

    /** A plain count with no better name. */
    STEPS,
    /** Items. */
    ITEMS,
    /** Distinct people. */
    PEOPLE,
    /** New block positions. */
    PLACEMENTS,
    /** Blocks broken or used. */
    BLOCKS,
    /** Creatures defeated. */
    DEFEATS,
    /** Seconds. */
    SECONDS,
    /** Whole work shifts. */
    SHIFTS,
    /** Profession or career experience. */
    XP,
    /** Tiers reached. */
    TIERS,
    /** Points of a village's spirit or a similar score. */
    POINTS,
    /** Completed trades. */
    TRADES,
    /** Animals. */
    ANIMALS,
    /** Bounties cashed in. */
    BOUNTIES,
    /** Registered buildings. */
    BUILDINGS,
    /** Residents. */
    RESIDENTS,
    /** Visits or arrivals. */
    VISITS,
    /** Finished pieces of work. */
    WORK,
    /** Conversations. */
    CONVERSATIONS,
    /** Checkpoints. */
    CHECKPOINTS,
    /** Clues. */
    CLUES;

    private static final ProgressUnit[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static ProgressUnit byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }

    /** The translation key of this value's player-facing label. */
    public String key() {
        return "mcaquests.guide.unit." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** This value's player-facing label. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(key());
    }
}
