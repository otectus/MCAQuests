package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server: "show me where this quest's work counts" (1.8.1). Names one of the player's own
 * quests by giver and id, as {@link QuestTrackC2SPacket} does; the server re-resolves it against its
 * own state, answers only for a quest the player holds, and replies with the same
 * {@link ProjectScopeS2CPacket} a project's build area uses.
 */
public record QuestAreaRequestC2SPacket(UUID villagerUuid, ResourceLocation questId) {

    public static void encode(QuestAreaRequestC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.villagerUuid);
        buf.writeResourceLocation(msg.questId);
    }

    public static QuestAreaRequestC2SPacket decode(FriendlyByteBuf buf) {
        return new QuestAreaRequestC2SPacket(buf.readUUID(), buf.readResourceLocation());
    }

    public static void handle(QuestAreaRequestC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                QuestManager.sendQuestArea(player, msg.villagerUuid, msg.questId);
            }
        });
        context.setPacketHandled(true);
    }
}
