package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server: the player asked the villager they are talking to a question about a quest (1.9.0).
 *
 * <p>The villager is re-resolved from the player's own world and reach, and the quest is looked up in
 * the player's own state by its instance key, so a question can only be asked of a villager who is
 * actually there about a quest the player actually holds. The answer comes back on the quest screen.
 */
public record QuestHintC2SPacket(UUID villagerUuid, String instanceKey, HintQuestion question) {

    private static final int MAX_KEY = 256;

    public static void encode(QuestHintC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.villagerUuid);
        buf.writeUtf(msg.instanceKey, MAX_KEY);
        buf.writeVarInt(msg.question.ordinal());
    }

    public static QuestHintC2SPacket decode(FriendlyByteBuf buf) {
        return new QuestHintC2SPacket(buf.readUUID(), buf.readUtf(MAX_KEY), HintQuestion.byOrdinal(buf.readVarInt()));
    }

    public static void handle(QuestHintC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                QuestManager.askHint(player, msg.villagerUuid, msg.instanceKey, msg.question);
            }
        });
        context.setPacketHandled(true);
    }
}
