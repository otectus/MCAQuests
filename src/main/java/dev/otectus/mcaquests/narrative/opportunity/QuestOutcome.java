package dev.otectus.mcaquests.narrative.opportunity;

import java.util.Locale;

/**
 * Six explicit terminal outcomes replacing coarse pass/fail accounting in 2.0.0 (Runecraft §07).
 * Only {@link #FAILED_BROKEN_COMMITMENT} emits negative promise-breach standing.
 */
public enum QuestOutcome {
    /** Entire agreed share delivered and settled. */
    FULFILLED("fulfilled", true, false),
    /** Partial units delivered and paid per unit prior to expiry or release. */
    PARTLY_FULFILLED("partly_fulfilled", true, false),
    /** Unreserved demand closed by an NPC carrier or rival supplier with zero player penalty. */
    SOLVED_ELSEWHERE("solved_elsewhere", false, false),
    /** Cancelled by issuer role change, treaty, or shop closure with deposit/input refund. */
    WITHDRAWN("withdrawn", false, false),
    /** Reservation clock elapsed without delivery, releasing locked share and funds back to the order. */
    EXPIRED("expired", false, false),
    /** Explicit breach of a sworn obligation or entrusted custody; sole outcome emitting breach standing. */
    FAILED_BROKEN_COMMITMENT("failed_broken_commitment", false, true);

    private final String serializedName;
    private final boolean paidPerUnit;
    private final boolean negativeCommitmentBreach;

    QuestOutcome(String serializedName, boolean paidPerUnit, boolean negativeCommitmentBreach) {
        this.serializedName = serializedName;
        this.paidPerUnit = paidPerUnit;
        this.negativeCommitmentBreach = negativeCommitmentBreach;
    }

    public String serializedName() {
        return serializedName;
    }

    public boolean isPaidPerUnit() {
        return paidPerUnit;
    }

    /** True only for {@link #FAILED_BROKEN_COMMITMENT}; all non-breach closures carry zero standing penalty. */
    public boolean isNegativeCommitmentBreach() {
        return negativeCommitmentBreach;
    }

    public static QuestOutcome byName(String raw) {
        if (raw == null || raw.isBlank()) {
            return EXPIRED;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (QuestOutcome outcome : values()) {
            if (outcome.serializedName.equals(norm)) {
                return outcome;
            }
        }
        return EXPIRED;
    }
}
