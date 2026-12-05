package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import dev.otectus.mcaquests.quest.guidance.GuideDetail;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client: the full guide for the one task whose detail page this player has open (1.9.0).
 *
 * <p>Sent to that player only, and only while the page is open: every objective's instruction, what
 * counts, supplies, people and places, the pack's hints, and the last few things that counted or were
 * refused. Bounded on both ends: {@code GuideDetail} caps its lists when it is built and refuses an
 * oversized one when it is read.
 */
public record GuideDetailS2CPacket(GuideDetail detail) {

    public static void encode(GuideDetailS2CPacket msg, FriendlyByteBuf buf) {
        GuideDetail.encode(buf, msg.detail);
    }

    public static GuideDetailS2CPacket decode(FriendlyByteBuf buf) {
        return new GuideDetailS2CPacket(GuideDetail.decode(buf));
    }

    public static void handle(GuideDetailS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> QuestClientHandlers.setGuideDetail(msg.detail)));
        context.setPacketHandled(true);
    }
}
