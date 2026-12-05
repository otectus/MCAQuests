package dev.otectus.mcaquests.api.guide;

import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a guide provider may read while describing one objective of one accepted quest (1.9.0).
 *
 * <p>Read-only by contract: a provider describes state, it never changes it. It must not write to
 * {@link #progress}, bind a target, advance a timer, spawn anybody or move goods.
 *
 * @param definition the accepted definition, with any template already resolved
 * @param index      the objective's position in {@link #definition}
 * @param detail     true when the player has opened this quest's detail page, so a provider may spend
 *                   more on rosters and lists than it should on the once-a-second summary
 */
public record GuideContext(ServerPlayer player, ServerLevel level, ActiveQuest active,
                           QuestDefinition definition, int index, QuestObjective objective,
                           ObjectiveProgress progress, boolean detail) {
}
