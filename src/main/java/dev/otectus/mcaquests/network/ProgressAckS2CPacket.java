package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.client.QuestClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: something this player just did counted (1.9.0).
 *
 * <p>One short line per objective whose earned count went up since the last guidance pass, such as
 * "The Fevered Word: 2 / 3 people". The server compares counts once per pass, so a burst of placements
 * in one tick arrives as one line with the final number rather than one per block.
 */
public record ProgressAckS2CPacket(List<Component> lines) {

    public ProgressAckS2CPacket {
        lines = lines.size() > ObjectiveGuide.MAX_LINES
                ? List.copyOf(lines.subList(0, ObjectiveGuide.MAX_LINES)) : List.copyOf(lines);
    }

    public static void encode(ProgressAckS2CPacket msg, FriendlyByteBuf buf) {
        ObjectiveGuide.writeLines(buf, msg.lines);
    }

    public static ProgressAckS2CPacket decode(FriendlyByteBuf buf) {
        return new ProgressAckS2CPacket(ObjectiveGuide.readLines(buf));
    }

    public static void handle(ProgressAckS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> QuestClientHandlers.showProgress(msg.lines)));
        context.setPacketHandled(true);
    }
}
