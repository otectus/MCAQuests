package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server (protocol 25): attempt to complete one exact active quest instance (HIGH-11 / T4.1).
 * Fully validated server-side.
 */
public record QuestTurnInC2SPacket(UUID villagerUuid, ResourceLocation questId, UUID instance) {

    public static void encode(QuestTurnInC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.villagerUuid);
        buf.writeResourceLocation(msg.questId);
        buf.writeUUID(msg.instance);
    }

    public static QuestTurnInC2SPacket decode(FriendlyByteBuf buf) {
        return new QuestTurnInC2SPacket(buf.readUUID(), buf.readResourceLocation(), buf.readUUID());
    }

    public static void handle(QuestTurnInC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer player = context.getSender();
            if (player != null && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                    && msg.villagerUuid != null && msg.questId != null && msg.instance != null) {
                QuestManager.turnInFromPacket(player, msg.villagerUuid, msg.questId, msg.instance);
            }
        });
        context.setPacketHandled(true);
    }
}
