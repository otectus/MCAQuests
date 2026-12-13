package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server to client (protocol 22): subtle notification for significant narrative developments,
 * gated client-side by {@code narrativeNotificationsMode}.
 */
public record S2CNarrativeNotificationPacket(Component title, Component body, String kind) {

    public static void encode(S2CNarrativeNotificationPacket msg, FriendlyByteBuf buf) {
        buf.writeComponent(msg.title);
        buf.writeComponent(msg.body);
        buf.writeUtf(msg.kind, 32);
    }

    public static S2CNarrativeNotificationPacket decode(FriendlyByteBuf buf) {
        return new S2CNarrativeNotificationPacket(buf.readComponent(), buf.readComponent(), buf.readUtf(32));
    }

    public static void handle(S2CNarrativeNotificationPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> QuestClientHandlers.showNarrativeToast(msg.title, msg.body, msg.kind)));
        context.setPacketHandled(true);
    }
}
