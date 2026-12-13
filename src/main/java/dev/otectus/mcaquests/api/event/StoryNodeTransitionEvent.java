package dev.otectus.mcaquests.api.event;

import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Fired when an active branching quest transitions from one narrative graph node to another.
 */
public class StoryNodeTransitionEvent extends QuestEvent {

    private final String fromNodeId;
    private final String toNodeId;
    private final String trigger;

    public StoryNodeTransitionEvent(ServerPlayer player, @Nullable Entity villager, QuestDefinition definition,
                                    String fromNodeId, String toNodeId, String trigger) {
        super(player, villager, definition);
        this.fromNodeId = fromNodeId;
        this.toNodeId = toNodeId;
        this.trigger = trigger;
    }

    public String getFromNodeId() { return fromNodeId; }
    public String getToNodeId() { return toNodeId; }
    public String getTrigger() { return trigger; }
}
