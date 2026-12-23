package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.project.ProjectManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server-side credit for event-driven <em>project</em> objectives — kills, block placement, and
 * profession talks happening inside an active project's village/scope (spec 0.4.0). Kept separate from
 * {@code QuestProgressEvents} so the per-player quest path is untouched; Forge dispatches to both.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class ProjectProgressEvents {

    private ProjectProgressEvents() {
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onEntityKilled(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()) {
            return;
        }
        // Same credit rule as the quest kill objectives use, so a project and a quest counting the same
        // mob never disagree about whose kill it was (QuestProgressEvents.creditedPlayer).
        QuestProgressEvents.creditedPlayer(event)
                .ifPresent(player -> ProjectManager.onProjectKill(player, event.getEntity()));
    }

    // Project placement credit arrives through PlacementEvidence (1.8.1), which normalises a multi-block
    // placement into logical objects and commits only what survived every listener's veto. This class
    // used to read Forge's placement event directly, saw one block of a multi-placement, and ignored
    // cancellation altogether, so a claim-protected placement could still count for a project.

    // Project talk credit is dispatched by QuestEventHandlers, which owns the single empty-hand /
    // non-canceled "this counts as a conversation" gate for both quest and project objectives. Having a
    // second EntityInteract listener here would have applied a different (looser) rule to projects.
}
