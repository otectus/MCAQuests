package dev.otectus.mcaquests.quest.condition;

/**
 * Companion interface for conditions whose absence or unreadable upstream state must stay distinct
 * from {@code false}, keeping {@link QuestCondition}'s three-method public contract unchanged.
 */
public interface TriStateCondition {

    /** Tri-state evaluation so negated conditions never mistake missing/unreadable state for absence. */
    enum Outcome {
        TRUE,
        FALSE,
        UNKNOWN
    }

    Outcome evaluateOutcome(QuestContext context);

    static Outcome evaluate(QuestCondition condition, QuestContext context) {
        if (condition instanceof TriStateCondition tri) {
            return tri.evaluateOutcome(context);
        }
        return condition.test(context) ? Outcome.TRUE : Outcome.FALSE;
    }
}
