package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client to server (protocol 25): attempt to complete one exact active quest instance (HIGH-11 / T4.1).
 * Fully validated server-side.
 */
public record QuestTurnInC2SPacket(UUID villagerUuid, ResourceLocation questId, UUID instance)
        implements CustomPacketPayload {

    public static final Type<QuestTurnInC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "quest_turn_in"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestTurnInC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(QuestTurnInC2SPacket::encode, QuestTurnInC2SPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUUID(this.villagerUuid);
        buf.writeResourceLocation(this.questId);
        buf.writeUUID(this.instance);
    }

    public static QuestTurnInC2SPacket decode(RegistryFriendlyByteBuf buf) {
        return new QuestTurnInC2SPacket(buf.readUUID(), buf.readResourceLocation(), buf.readUUID());
    }

    public static void handle(QuestTurnInC2SPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !PacketRequests.allow(player)) {
            return;
        }
        if (player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && msg.villagerUuid != null && msg.questId != null && msg.instance != null) {
            QuestManager.turnInFromPacket(player, msg.villagerUuid, msg.questId, msg.instance);
        }
    }
}
