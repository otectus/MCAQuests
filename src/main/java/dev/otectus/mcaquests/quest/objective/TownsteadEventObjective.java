package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.level.ServerPlayer;

/**
 * A Townstead objective credited by Townstead's own events rather than by looking (1.8.2): work performed, a
 * hangout visit that succeeded, a conversation between villagers. Those are things that happened, not states,
 * and polling cannot see them.
 *
 * <p>The event reaches the objective through the same path every other event credit takes, so a paused quest,
 * a drifted definition or a switched-off system is never credited. An objective is asked once per event per
 * quest copy; it decides whether the fact is its own and returns true only when progress changed.
 */
public interface TownsteadEventObjective extends TownsteadObjective {

    /** Credits one fact. Must be cheap: it runs inside Townstead's event dispatch, on the server thread. */
    boolean onTownsteadEvent(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                             TownsteadEventFact fact);
}
