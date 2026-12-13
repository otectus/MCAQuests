package dev.otectus.mcaquests.api.event;

import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Fired when an active quest is withdrawn cleanly without completing, failing, or being abandoned
 * by the player (for example, when its giver changes profession or its underlying world opportunity is
 * retired without fault).
 */
public class QuestWithdrawnEvent extends QuestEvent {

    /** Why the quest was withdrawn. */
    public enum Reason {
        GIVER_PROFESSION_CHANGED,
        CIRCUMSTANCE_RESOLVED,
        OPPORTUNITY_RETIRED
    }

    private final Reason reason;

    public QuestWithdrawnEvent(ServerPlayer player, @Nullable Entity villager,
                               QuestDefinition definition, Reason reason) {
        super(player, villager, definition);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
