package dev.otectus.mcaquests.compat;

/**
 * What became of one request to record a moment in Townstead's Chronicles (1.8.2).
 *
 * <p>{@link #NO_STORY} is not a failure to retry: Townstead counts the moment even when no story template
 * matched it, and its API has no idempotency key, so asking again would count it twice. Recording is
 * best-effort narrative and nothing in MCA: Quests is ever paid from it.
 */
public enum TownsteadChronicleOutcome {
    /** A story was written. */
    RECORDED,
    /** Townstead took the moment but no template produced a story from it. */
    NO_STORY,
    /** The call was refused before reaching Townstead: no actor, no capability, chronicles switched off. */
    UNAVAILABLE
}
