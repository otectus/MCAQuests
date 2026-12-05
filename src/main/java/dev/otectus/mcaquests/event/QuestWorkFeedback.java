package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.objective.AreaObjective;
import dev.otectus.mcaquests.quest.objective.WorkOutcome;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Why a block a player just placed, or a foe they just defeated, did not count for one of their own
 * quests — told once, on the action bar (1.8.1).
 *
 * <p>The personal counterpart of the project feedback 1.7.0 added. A build objective that refused a
 * placement used to return in silence, so "I placed eight bricks at the well and nothing happened" had
 * no explanation anywhere. The same restraint applies here as there:
 * <ul>
 *   <li>only work that <em>could</em> have counted is explained — the right material, the right foe —
 *       so building a house next to an active quest says nothing;</li>
 *   <li>nothing is said when the same action counted for something, so one bad brick in a bulk
 *       placement does not shout over seven good ones;</li>
 *   <li>the quest the player is following is preferred, then the most actionable reason;</li>
 *   <li>at most one line every two seconds per player.</li>
 * </ul>
 *
 * <p>Every refusal is also remembered, without being sent, as the objective's last rejection for
 * {@code /mcaquests debug active} — bounded, never saved, and only ever shown to operators.
 */
public final class QuestWorkFeedback {

    /** Most actionable first, for choosing between candidates of equal standing. */
    private static int rank(WorkOutcome.Reason reason) {
        return switch (reason) {
            case OUTSIDE_AREA -> 0;
            case WRONG_DIMENSION -> 1;
            case ALREADY_COUNTED -> 2;
            case DESTINATION_PENDING -> 3;
            case DESTINATION_UNAVAILABLE -> 4;
            case DEFINITION_CHANGED -> 5;
            case REQUIRED_CONTENT_UNAVAILABLE -> 6;
            default -> 7;
        };
    }

    private static final long MIN_INTERVAL_TICKS = 40L;
    private static final Map<UUID, Long> LAST_SENT = new HashMap<>();

    /** The last refusal per player / quest copy / objective, for operator inspection. */
    public record Rejection(WorkOutcome.Reason reason, int blocksOutside, long gameTime) {
    }

    private static final Map<String, Rejection> LAST_REJECTION = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Rejection> eldest) {
            return size() > 1024;
        }
    };

    @Nullable
    private WorkOutcome best;
    @Nullable
    private ActiveQuest bestQuest;
    @Nullable
    private AreaObjective bestObjective;
    private int bestIndex = -1;
    private boolean bestTracked;
    private final boolean kills;

    QuestWorkFeedback(boolean kills) {
        this.kills = kills;
    }

    /** A refusal of relevant work by {@code objective} (index {@code index}) of {@code active}. */
    void offer(ServerPlayer player, ActiveQuest active, int index, @Nullable AreaObjective objective,
               WorkOutcome outcome) {
        if (!outcome.refused()) {
            return;
        }
        remember(player, active, index, outcome, player.level().getGameTime());
        boolean tracked = QuestCapabilities.get(player).map(data -> data.isTracked(active)).orElse(false);
        if (best != null && (bestTracked && !tracked
                || bestTracked == tracked && rank(best.reason()) <= rank(outcome.reason()))) {
            return;
        }
        best = outcome;
        bestQuest = active;
        bestObjective = objective;
        bestIndex = index;
        bestTracked = tracked;
    }

    /** Sends the chosen explanation, unless the same action counted for something. */
    void send(ServerPlayer player, boolean anyCredited) {
        if (best == null || bestQuest == null || anyCredited) {
            return;
        }
        Component message = message(player, bestQuest, bestObjective, best);
        if (message == null) {
            return;
        }
        // Kept for the journal's detail page and for "why did that not count?" (1.9.0), whether or
        // not the action-bar line below is throttled away.
        dev.otectus.mcaquests.quest.guidance.ProgressLog.rejected(player,
                dev.otectus.mcaquests.quest.QuestManager.logInstanceKey(bestQuest), message);
        long now = player.level().getGameTime();
        Long last = LAST_SENT.get(player.getUUID());
        if (last != null && now >= last && now - last < MIN_INTERVAL_TICKS) {
            return;
        }
        if (LAST_SENT.size() > 256) {
            LAST_SENT.clear();
        }
        LAST_SENT.put(player.getUUID(), now);
        player.displayClientMessage(message, true);
    }

    @Nullable
    private Component message(ServerPlayer player, ActiveQuest active, @Nullable AreaObjective objective,
                              WorkOutcome outcome) {
        Optional<QuestDefinition> def = QuestDefinitions.resolve(active.questId()).map(active::resolve);
        Component title = def.map(d -> d.title(active.textResolver(player))).orElse(Component.empty());
        String kind = kills ? "defend" : "place";
        return switch (outcome.reason()) {
            case OUTSIDE_AREA -> {
                boolean showExact = bestIndex >= 0 && def.map(d ->
                        dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.effectiveReveal(
                                d.guidanceMeta(), bestIndex)
                        == dev.otectus.mcaquests.quest.guidance.GuidanceMeta.Reveal.STANDARD).orElse(true);
                yield showExact
                        ? Component.translatable("mcaquests.work." + kind + ".outside", title, outcome.blocksOutside())
                        : Component.translatable("mcaquests.work.unavailable", title);
            }
            case ALREADY_COUNTED -> Component.translatable("mcaquests.work.place.already_counted", title);
            case WRONG_DIMENSION -> {
                Component where = objective == null ? Component.empty()
                        : objective.location().binding(player, active).location()
                                .map(bound -> DisplayNames.name(bound.dimension()))
                                .orElse(Component.empty());
                yield Component.translatable("mcaquests.work.dimension", title, where);
            }
            case DESTINATION_PENDING -> Component.translatable("mcaquests.work.pending", title);
            case DESTINATION_UNAVAILABLE -> Component.translatable("mcaquests.work.unavailable", title);
            case DEFINITION_CHANGED, REQUIRED_CONTENT_UNAVAILABLE ->
                    Component.translatable("mcaquests.work.paused", title);
            default -> null;
        };
    }

    private static void remember(ServerPlayer player, ActiveQuest active, int index, WorkOutcome outcome, long now) {
        LAST_REJECTION.put(key(player.getUUID(), active.instance(), index),
                new Rejection(outcome.reason(), outcome.blocksOutside(), now));
    }

    /** The last refusal recorded for one objective of one copy, if any since the server started. */
    public static Optional<Rejection> lastRejection(UUID player, UUID instance, int index) {
        return Optional.ofNullable(LAST_REJECTION.get(key(player, instance, index)));
    }

    private static String key(UUID player, UUID instance, int index) {
        return player + "|" + instance + "|" + index;
    }

    public static void clearSessionState() {
        LAST_SENT.clear();
        LAST_REJECTION.clear();
    }
}
