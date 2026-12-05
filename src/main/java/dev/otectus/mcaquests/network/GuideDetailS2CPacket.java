package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.guidance.GuideDetail;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the full guide for the one task whose detail page this player has open (1.9.0).
 *
 * <p>Sent to that player only, and only while the page is open: every objective's instruction, what
 * counts, supplies, people and places, the pack's hints, and the last few things that counted or were
 * refused. Bounded on both ends: {@code GuideDetail} caps its lists when it is built and refuses an
 * oversized one when it is read.
 */
public record GuideDetailS2CPacket(GuideDetail detail) implements CustomPacketPayload {

    public static final Type<GuideDetailS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "guide_detail"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GuideDetailS2CPacket> STREAM_CODEC =
            CustomPacketPayload.codec(GuideDetailS2CPacket::encode, GuideDetailS2CPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        GuideDetail.encode(buf, this.detail);
    }

    public static GuideDetailS2CPacket decode(RegistryFriendlyByteBuf buf) {
        return new GuideDetailS2CPacket(GuideDetail.decode(buf));
    }
}
