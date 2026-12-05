package dev.otectus.mcaquests.api.guide;

/**
 * How fresh the reading behind a guide is (1.9.0).
 *
 * <p>The ordinal is on the wire, so entries are <b>appended</b>, never reordered or removed.
 */
public enum ObservationQuality {

    /** Read from live state this pass. */
    CURRENT,
    /** A provider's or a search's cached answer. */
    CACHED,
    /** A last-known record that may be out of date. */
    AGED,
    /** Not observed. */
    UNKNOWN;

    private static final ObservationQuality[] VALUES = values();

    /** Decodes an ordinal off the wire, defaulting to the first entry rather than throwing. */
    public static ObservationQuality byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : VALUES[0];
    }
}
