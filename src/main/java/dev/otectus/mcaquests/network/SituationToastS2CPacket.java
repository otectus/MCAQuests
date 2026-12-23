package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client: a new situation opened in a nearby village — show the "needs help" toast (0.8.0).
 *
 * <p>Carries the situation instance and definition ids since protocol 26 (2.0.5), so a client log can
 * tell one opening announced twice from two openings, and two villages behind the same title apart.
 */
public record SituationToastS2CPacket(Component title, UUID instanceId, ResourceLocation defId) {

    public static void encode(SituationToastS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeComponent(msg.title);
        buf.writeUUID(msg.instanceId);
        buf.writeResourceLocation(msg.defId);
    }

    public static SituationToastS2CPacket decode(FriendlyByteBuf buf) {
        return new SituationToastS2CPacket(buf.readComponent(), buf.readUUID(), buf.readResourceLocation());
    }

    public static void handle(SituationToastS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> QuestClientHandlers.showSituationToast(msg.title, msg.instanceId, msg.defId)));
        context.setPacketHandled(true);
    }
}
