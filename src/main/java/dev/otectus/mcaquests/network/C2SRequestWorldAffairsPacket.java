package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client to server (protocol 25): asks for a fresh bounded world-affairs snapshot when opening
 * Opportunities, Chronicle, or branching quest details, gated by the shared request budget (MED-01).
 */
public record C2SRequestWorldAffairsPacket() {

    public static void encode(C2SRequestWorldAffairsPacket msg, FriendlyByteBuf buf) {
    }

    public static C2SRequestWorldAffairsPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestWorldAffairsPacket();
    }

    public static void handle(C2SRequestWorldAffairsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer sender = context.getSender();
            if (sender != null && !sender.isRemoved()) {
                WorldAffairsSync.markDirty(sender);
            }
        });
        context.setPacketHandled(true);
    }
}
