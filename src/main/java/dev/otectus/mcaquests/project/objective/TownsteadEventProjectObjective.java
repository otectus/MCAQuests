package dev.otectus.mcaquests.project.objective;

import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import net.minecraft.server.MinecraftServer;

/**
 * A project objective credited by Townstead's events (1.8.2). A project is one shared record per village, so
 * it receives each event once, however many players are watching it.
 */
public interface TownsteadEventProjectObjective extends TownsteadProjectObjective {

    /** Credits one fact; true only when shared progress changed. */
    boolean onTownsteadEvent(MinecraftServer server, ProjectDefinition definition, ProjectState state,
                             SharedObjectiveProgress progress, TownsteadEventFact fact);
}
