package dev.otectus.mcaquests.quest.guidance;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Which task recommendations put forward, and when they change their mind (1.9.0).
 *
 * <p>A pure function over ranked candidates, so the rule can be read and tested without a server.
 * Each candidate has a {@link Tier}; the lowest tier wins, and quest-log order breaks a tie, which
 * makes the answer deterministic.
 *
 * <p>The current pick is sticky. It is replaced only when another task is in a strictly better tier,
 * and, unless that tier is {@link Tier#URGENT}, only after the pick has stood for {@link #DWELL_TICKS}.
 * Distance alone never moves it: a task does not become the recommendation because the player drifted
 * a few blocks closer to it than to the one they were doing.
 */
public final class AutoFocus {

    /** How long a pick stands before a better-tier task may replace it, unless that task is urgent. */
    public static final long DWELL_TICKS = 100L;

    private AutoFocus() {
    }

    /** Why a task is worth recommending. Lower is better. */
    public enum Tier {
        /** A danger already being handled: an escort, a defence or a protection under way nearby. */
        URGENT("mcaquests.guide.auto.urgent"),
        /** The task the player advanced a moment ago. */
        JUST_ADVANCED("mcaquests.guide.auto.advanced"),
        /** Finished, with somebody who can take it close by. */
        READY_HERE("mcaquests.guide.auto.ready"),
        /** Something to do close by. */
        NEARBY("mcaquests.guide.auto.nearby"),
        /** Something to do, with a place to go. */
        ACTIONABLE_PLACE("mcaquests.guide.auto.next"),
        /** Something to do, anywhere. */
        ACTIONABLE("mcaquests.guide.auto.next"),
        /** Nothing to do but wait. */
        WAITING("mcaquests.guide.auto.waiting"),
        /** Paused, unavailable or lost. */
        STUCK("mcaquests.guide.auto.waiting");

        private final String reasonKey;

        Tier(String reasonKey) {
            this.reasonKey = reasonKey;
        }

        /** The translation key of the sentence that tells the player why this task was picked. */
        public String reasonKey() {
            return reasonKey;
        }

        boolean useful() {
            return ordinal() < WAITING.ordinal();
        }
    }

    /** One task, ranked. */
    public record Candidate(String key, Tier tier) {
    }

    /**
     * The pick.
     *
     * @param index    index into the candidates, or -1 when there are none
     * @param switched whether this differs from the previous pick
     */
    public record Choice(int index, boolean switched) {
    }

    /**
     * Picks a task.
     *
     * @param previousKey   the instance key of the last pick, or {@code null}
     * @param previousSince the game time the last pick was made
     */
    public static Choice choose(List<Candidate> candidates, @Nullable String previousKey,
                                long previousSince, long now) {
        if (candidates.isEmpty()) {
            return new Choice(-1, previousKey != null);
        }
        int best = 0;
        int previous = -1;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate candidate = candidates.get(i);
            if (candidate.tier().ordinal() < candidates.get(best).tier().ordinal()) {
                best = i;
            }
            if (candidate.key().equals(previousKey)) {
                previous = i;
            }
        }
        if (previous < 0) {
            return new Choice(best, true);
        }
        Tier held = candidates.get(previous).tier();
        Tier offered = candidates.get(best).tier();
        if (offered.ordinal() >= held.ordinal()) {
            return new Choice(previous, false); // nothing strictly better: the pick stands
        }
        boolean heldIsUseless = !held.useful() && offered.useful();
        boolean urgent = offered == Tier.URGENT;
        boolean dwelt = now - previousSince >= DWELL_TICKS;
        return heldIsUseless || urgent || dwelt ? new Choice(best, true) : new Choice(previous, false);
    }
}
