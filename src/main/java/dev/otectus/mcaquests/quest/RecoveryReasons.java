package dev.otectus.mcaquests.quest;

import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * Approved recovery and eligibility feedback translation keys (HV-02, MED-02, LOW-06 / T4.2).
 *
 * <p>Every bare {@code reasonKey} transported on the wire must resolve without placeholders. Any
 * unknown or unrecognized key falls back cleanly to {@link #UNKNOWN} so neither client nor server
 * ever renders raw keys or crashes on missing format arguments.
 */
public final class RecoveryReasons {

    public static final String CHANGED = "mcaquests.ui.recovery.changed";
    public static final String ISSUER_UNAVAILABLE = "mcaquests.ui.recovery.issuer_unavailable";
    public static final String INTAKE_CLOSED = "mcaquests.ui.recovery.intake_closed";
    public static final String PAUSED_CONTENT = "mcaquests.ui.recovery.paused_content";
    public static final String STORED = "mcaquests.ui.recovery.stored";
    public static final String REVIEW = "mcaquests.ui.recovery.review";
    public static final String RETRY_PAID = "mcaquests.ui.recovery.retry_paid";
    public static final String RETRY_REFUSED = "mcaquests.ui.recovery.retry_refused";
    public static final String DISMISSED = "mcaquests.ui.recovery.dismissed";
    public static final String UNKNOWN = "mcaquests.ui.recovery.unknown";

    /** Bare non-parameterized keys approved for wire {@code reasonKey} fields on both sides. */
    private static final Set<String> APPROVED_BARE_KEYS = Set.of(
            CHANGED,
            ISSUER_UNAVAILABLE,
            INTAKE_CLOSED,
            PAUSED_CONTENT,
            STORED,
            REVIEW,
            UNKNOWN,
            "mcaquests.button.claimed",
            "mcaquests.toast.narrative.opportunity_unavailable.body",
            "mcaquests.ui.choice.denied",
            "mcaquests.ui.choice.locked_condition"
    );

    private RecoveryReasons() {
    }

    /**
     * Validates a bare wire {@code reasonKey}, substituting {@link #UNKNOWN} for null, blank,
     * parameterized, or unrecognized keys.
     */
    public static String sanitizeBareKey(@Nullable String reasonKey) {
        if (reasonKey == null || reasonKey.isBlank()) {
            return UNKNOWN;
        }
        return APPROVED_BARE_KEYS.contains(reasonKey) ? reasonKey : UNKNOWN;
    }

    /** True when {@code reasonKey} is explicitly in the approved bare wire key set. */
    public static boolean isApprovedBareKey(@Nullable String reasonKey) {
        return reasonKey != null && APPROVED_BARE_KEYS.contains(reasonKey);
    }

    /** Translates a bare wire {@code reasonKey} with guaranteed safe fallback. */
    public static Component translateBare(@Nullable String reasonKey) {
        return Component.translatable(sanitizeBareKey(reasonKey));
    }
}
