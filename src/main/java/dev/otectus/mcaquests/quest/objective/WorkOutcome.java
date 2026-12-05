package dev.otectus.mcaquests.quest.objective;

/**
 * What became of one piece of positional work offered to an objective (1.8.1): credited, not relevant,
 * or refused for a stated reason.
 *
 * <p>Until 1.8.1 a personal build objective that refused a block simply returned, so "I placed eight
 * bricks and nothing happened" had no answer anywhere — not for the player, not in a log, not for an
 * operator. The reasons below are the server's own, in the order the checks run, and the same value
 * feeds the action-bar explanation ({@code QuestWorkFeedback}), {@code /mcaquests debug active} and the
 * tests. The enum names are internal; players are only ever shown translated sentences.
 *
 * @param blocksOutside how far outside the area the work was, for {@link Reason#OUTSIDE_AREA}; else 0
 */
public record WorkOutcome(Kind kind, Reason reason, int blocksOutside) {

    public enum Kind {
        /** Counted. */
        CREDITED,
        /** Nothing this objective asks about (the wrong material, or the objective is already done). */
        IRRELEVANT,
        /** The right kind of work, refused for {@link #reason()}. */
        REFUSED
    }

    /** Why work was refused. Only the ones a placement or a kill can meet are used today. */
    public enum Reason {
        NONE,
        WRONG_MATERIAL,
        OUTSIDE_AREA,
        WRONG_DIMENSION,
        ALREADY_COUNTED,
        DESTINATION_PENDING,
        DESTINATION_UNAVAILABLE,
        DEFINITION_CHANGED,
        REQUIRED_CONTENT_UNAVAILABLE,
        ACTION_CANCELED
    }

    public static final WorkOutcome CREDITED = new WorkOutcome(Kind.CREDITED, Reason.NONE, 0);
    public static final WorkOutcome SATISFIED = new WorkOutcome(Kind.IRRELEVANT, Reason.NONE, 0);
    public static final WorkOutcome WRONG_MATERIAL = new WorkOutcome(Kind.IRRELEVANT, Reason.WRONG_MATERIAL, 0);

    public static WorkOutcome refused(Reason reason) {
        return new WorkOutcome(Kind.REFUSED, reason, 0);
    }

    public static WorkOutcome outside(int blocks) {
        return new WorkOutcome(Kind.REFUSED, Reason.OUTSIDE_AREA, Math.max(1, blocks));
    }

    public boolean credited() {
        return kind == Kind.CREDITED;
    }

    public boolean refused() {
        return kind == Kind.REFUSED;
    }
}
