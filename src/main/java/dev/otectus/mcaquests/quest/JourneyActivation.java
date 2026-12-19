package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.ReachLocationObjective;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/** Sequential legs only for the same escort subject on a declared local route. */
public final class JourneyActivation {
    private JourneyActivation() {}

    public static boolean waiting(QuestDefinition def, @Nullable ActiveQuest active, int index) {
        if (!def.offerShaping().localRoute() || !(def.objectives().get(index) instanceof EscortEntityObjective next))
            return false;
        for (int i = 0; i < index; i++) {
            if (def.objectives().get(i) instanceof EscortEntityObjective prior
                    && prior.villager().equals(next.villager()) && (active == null || active.progress(i).count() == 0))
                return true;
        }
        return false;
    }

    static boolean bindRequiredSites(ServerPlayer player, ActiveQuest active, QuestDefinition def) {
        for (int index : dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.activeObjectiveIndices(def, active)) {
            if (waiting(def, active, index)) continue;
            var objective = def.objectives().get(index);
            if (!(objective instanceof ReachLocationObjective || objective instanceof EscortEntityObjective)) continue;
            for (var anchor : QuestManager.acceptedAnchors(objective)) {
                if (!anchor.residentSite()) continue;
                var progress = active.progress(index);
                java.util.UUID owner = null;
                if (objective instanceof EscortEntityObjective escort && escort.villager().equals(
                        anchor.villager().orElse(dev.otectus.mcaquests.quest.target.VillagerTarget.SELF))) {
                    var subject = escort.villager().resolve(player, active, player.serverLevel(), progress.targetUuid());
                    if (subject.isEmpty()) return false;
                    owner = subject.get().getUUID();
                    progress.setTargetUuid(owner);
                }
                if (dev.otectus.mcaquests.quest.target.ResidentSite.resolve(anchor, player, active, owner, true)
                        .destination().isEmpty()) return false;
            }
        }
        return true;
    }

    public static void start(ServerPlayer player, ActiveQuest active, QuestDefinition def, int index) {
        if (waiting(def, active, index)) return;
        var objective = def.objectives().get(index);
        var progress = active.progress(index);
        if (objective instanceof ReachLocationObjective reach) {
            ObjectiveSupport.recordDeparture(progress, player);
            if (reach.location().residentSite()) reach.poll(player, active, progress, player.serverLevel());
        } else if (objective instanceof EscortEntityObjective escort && !escort.isStaged()) {
            escort.villager().resolve(player, active, player.serverLevel(), progress.targetUuid()).ifPresent(subject -> {
                progress.setTargetUuid(subject.getUUID());
                ObjectiveSupport.recordDeparture(progress, subject);
            });
        }
    }
}
