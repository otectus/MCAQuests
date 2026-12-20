package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client to server (protocol 25): asks for a fresh bounded world-affairs snapshot when opening
 * Opportunities, Chronicle, or branching quest details, gated by the shared request budget.
 */
public record C2SRequestWorldAffairsPacket() implements CustomPacketPayload {

    public static final Type<C2SRequestWorldAffairsPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "request_world_affairs"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SRequestWorldAffairsPacket> STREAM_CODEC =
            CustomPacketPayload.codec(C2SRequestWorldAffairsPacket::encode, C2SRequestWorldAffairsPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
    }

    public static C2SRequestWorldAffairsPacket decode(RegistryFriendlyByteBuf buf) {
        return new C2SRequestWorldAffairsPacket();
    }

    public static void handle(C2SRequestWorldAffairsPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer sender)
                || !PacketRequests.allow(sender)
                || sender.isRemoved()) {
            return;
        }
        WorldAffairsSync.markDirty(sender);
    }
}
