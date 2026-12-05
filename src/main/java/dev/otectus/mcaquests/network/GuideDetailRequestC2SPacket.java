package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client to server: this player has a task's detail page open (1.9.0), or has closed it when the key
 * is empty.
 *
 * <p>The request does no work. It names a task by its instance key and the server notes it; the page
 * is built on the next guidance pass, for a task the walk finds among the player's own, and sent as
 * {@link GuideDetailS2CPacket}. An open page renews the request every couple of seconds and it lapses
 * on its own, so a client that vanishes mid-read costs the server nothing afterwards. A key naming a
 * task that is not the sender's matches nothing and is answered with silence.
 */
public record GuideDetailRequestC2SPacket(String instanceKey) implements CustomPacketPayload {

    public static final Type<GuideDetailRequestC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "guide_detail_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GuideDetailRequestC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(GuideDetailRequestC2SPacket::encode, GuideDetailRequestC2SPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static final int MAX_KEY = 256;

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(this.instanceKey == null ? "" : this.instanceKey, MAX_KEY);
    }

    public static GuideDetailRequestC2SPacket decode(RegistryFriendlyByteBuf buf) {
        return new GuideDetailRequestC2SPacket(buf.readUtf(MAX_KEY));
    }

    public static void handle(GuideDetailRequestC2SPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !PacketRequests.allow(player)) {
            return;
        }
        GuidanceService.requestDetail(player, msg.instanceKey);
    }
}
