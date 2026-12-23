package dev.otectus.mcaquests.compat;

import java.util.OptionalInt;

/**
 * One observation of a village's food stores (2.0.5): the famine measure for {@code low_food}, the
 * pantry order and the circumstance contradictions.
 *
 * <p>A reading says <em>how much it knows</em> as well as what it counted. Only a {@link Status#COMPLETE}
 * reading, in which every container MCA's storage buildings name was read, is a fact about the village;
 * a {@link Status#PARTIAL} or {@link Status#UNAVAILABLE} reading is a gap and must never be compared
 * with anything. {@link Status#ABSENT} is confirmed absence: MCA answered and the village has no food
 * store to read, which is not the same thing as a store with nothing in it.
 *
 * <p>{@link #physicalFood} counts only what sits in storage containers. MCA's {@code storageBuffer} is a
 * queue of tax items waiting to be put into those containers, so {@link #queuedFood} is reported beside
 * it but never folded in: an item moving from the queue into a chest is not a change in the village's
 * reserves, and a queue emptying into a full chest is not a famine.
 *
 * @param status             how much of the village's storage this reading covers
 * @param physicalFood       edible items in the containers read ({@code 0} unless {@code COMPLETE})
 * @param queuedFood         edible items in MCA's tax queue, or {@code -1} when the queue did not bind
 * @param storageBuildings   storage buildings MCA reported
 * @param expectedContainers storage container positions those buildings name (each double-chest half once)
 * @param readContainers     container positions actually read
 * @param fingerprint        a stable identity for the set of buildings and containers read; two
 *                           readings are comparable only when this matches
 * @param reason             why the reading is not complete, or {@code "ok"}
 */
public record VillageFoodReading(Status status, int physicalFood, int queuedFood, int storageBuildings,
                                 int expectedContainers, int readContainers, long fingerprint,
                                 String reason) {

    public enum Status {
        /** Every expected container was read; {@link #physicalFood} is the village's real reserve (may be 0). */
        COMPLETE,
        /** MCA answered and the village has no storage building, or none with a storage container. */
        ABSENT,
        /** Some expected container could not be read (unloaded, replaced, missing block entity, split chest). */
        PARTIAL,
        /** MCA could not be asked (unbound member, unknown village, lookup failure). */
        UNAVAILABLE
    }

    public static VillageFoodReading unavailable(String reason) {
        return new VillageFoodReading(Status.UNAVAILABLE, 0, -1, 0, 0, 0, 0L, reason);
    }

    public boolean complete() {
        return status == Status.COMPLETE;
    }

    /** {@code true} for a reading that may be compared with another: complete. */
    public boolean trustworthy() {
        return status == Status.COMPLETE;
    }

    /** The stored food when the reading is complete; empty for absence and for every gap. */
    public OptionalInt stableFood() {
        return complete() ? OptionalInt.of(physicalFood) : OptionalInt.empty();
    }

    /** One line for logs and the {@code /mcaquests situation food} report. */
    public String describe() {
        return "status=" + status.name().toLowerCase(java.util.Locale.ROOT)
                + " reason=" + reason
                + " physical=" + physicalFood
                + " queued=" + (queuedFood < 0 ? "unbound" : Integer.toString(queuedFood))
                + " buildings=" + storageBuildings
                + " containers=" + readContainers + "/" + expectedContainers
                + " storage=" + Long.toHexString(fingerprint);
    }
}
