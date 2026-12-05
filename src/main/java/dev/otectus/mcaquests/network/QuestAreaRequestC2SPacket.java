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
 * Client to server: "show me where this quest's work counts" (1.8.1). Names one of the player's own
 * quests by giver and id, as {@link QuestTrackC2SPacket} does; the server re-resolves it against its
 * own state, answers only for a quest the player holds, and replies with the same
 * {@link ProjectScopeS2CPacket} a project's build area uses.
 */
public record QuestAreaRequestC2SPacket(UUID villagerUuid, ResourceLocation questId) implements CustomPacketPayload {

    public static final Type<QuestAreaRequestC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "quest_area_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestAreaRequestC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(QuestAreaRequestC2SPacket::encode, QuestAreaRequestC2SPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUUID(this.villagerUuid);
        buf.writeResourceLocation(this.questId);
    }

    public static QuestAreaRequestC2SPacket decode(RegistryFriendlyByteBuf buf) {
        return new QuestAreaRequestC2SPacket(buf.readUUID(), buf.readResourceLocation());
    }

    public static void handle(QuestAreaRequestC2SPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !PacketRequests.allow(player)) {
            return;
        }
        QuestManager.sendQuestArea(player, msg.villagerUuid, msg.questId);
    }
}
