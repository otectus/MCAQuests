package dev.otectus.mcaquests.api.event;

import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Fired when a player selects an interactive branching narrative choice on an active quest node.
 */
public class QuestChoiceSelectedEvent extends QuestEvent {

    private final String nodeId;
    private final String choiceId;
    private final String nextNodeId;

    public QuestChoiceSelectedEvent(ServerPlayer player, @Nullable Entity villager, QuestDefinition definition,
                                    String nodeId, String choiceId, String nextNodeId) {
        super(player, villager, definition);
        this.nodeId = nodeId;
        this.choiceId = choiceId;
        this.nextNodeId = nextNodeId;
    }

    public String getNodeId() { return nodeId; }
    public String getChoiceId() { return choiceId; }
    public String getNextNodeId() { return nextNodeId; }
}
