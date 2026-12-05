package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import dev.otectus.mcaquests.quest.guidance.ActionLens;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: the Action Lens's answer about what the player was looking at (1.9.0).
 *
 * @param sequence the request's sequence number, so a stale answer is recognised and dropped
 */
public record InspectResultS2CPacket(int sequence, ActionLens.Result result) {

    public static void encode(InspectResultS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.sequence);
        buf.writeVarInt(msg.result.verdict().ordinal());
        buf.writeComponent(msg.result.headline());
        buf.writeVarInt(msg.result.lines().size());
        msg.result.lines().forEach(buf::writeComponent);
    }

    public static InspectResultS2CPacket decode(FriendlyByteBuf buf) {
        int sequence = buf.readVarInt();
        ActionLens.Verdict verdict = ActionLens.Verdict.byOrdinal(buf.readVarInt());
        Component headline = buf.readComponent();
        int size = buf.readVarInt();
        if (size < 0 || size > 3) {
            throw new io.netty.handler.codec.DecoderException("lens line count out of bounds: " + size);
        }
        List<Component> lines = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            lines.add(buf.readComponent());
        }
        return new InspectResultS2CPacket(sequence, new ActionLens.Result(verdict, headline, lines));
    }

    public static void handle(InspectResultS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> QuestClientHandlers.setLensResult(msg.sequence, msg.result)));
        context.setPacketHandled(true);
    }
}
