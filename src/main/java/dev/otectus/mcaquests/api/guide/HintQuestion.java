package dev.otectus.mcaquests.api.guide;

import java.util.Locale;

/**
 * A question a player can put to a villager about a quest (1.9.0).
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum HintQuestion {

    /** Where should I go? */
    WHERE,
    /** What exactly do you need? */
    WHAT,
    /** How do I do that? */
    HOW,
    /** Why did that not count? */
    WHY_NOT,
    /** Who can help me? */
    WHO,
    /** What should I do next? */
    NEXT;

    private static final HintQuestion[] VALUES = values();

    public static HintQuestion byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : NEXT;
    }

    /** The translation key of the question as the player asks it. */
    public String key() {
        return "mcaquests.hint.question." + name().toLowerCase(Locale.ROOT);
    }
}
