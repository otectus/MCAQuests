package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Calm three-item absence summary packet (appended at ID 39 under protocol 22).
 */
public record S2CReturnSummaryPacket(
        long absenceDays,
        long currentBusinessDay,
        List<Component> lines) {

    private static final int MAX_LINES = 3;

    public static void encode(S2CReturnSummaryPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarLong(Math.max(0L, pkt.absenceDays));
        buf.writeVarLong(Math.max(1L, pkt.currentBusinessDay));
        int count = Math.min(MAX_LINES, pkt.lines == null ? 0 : pkt.lines.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeComponent(pkt.lines.get(i));
        }
    }

    public static S2CReturnSummaryPacket decode(FriendlyByteBuf buf) {
        long absence = buf.readVarLong();
        long day = buf.readVarLong();
        int count = Math.min(MAX_LINES, Math.max(0, buf.readVarInt()));
        List<Component> lines = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            lines.add(buf.readComponent());
        }
        return new S2CReturnSummaryPacket(absence, day, List.copyOf(lines));
    }

    public static void handle(S2CReturnSummaryPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> QuestClientHandlers.openReturnSummary(pkt)));
        ctx.get().setPacketHandled(true);
    }
}
