package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client (protocol 22): subtle notification for significant narrative developments,
 * gated client-side by {@code narrativeNotificationsMode}.
 */
public record S2CNarrativeNotificationPacket(Component title, Component body, String kind) implements CustomPacketPayload {

    public static final Type<S2CNarrativeNotificationPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "narrative_notification"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CNarrativeNotificationPacket> STREAM_CODEC =
            CustomPacketPayload.codec(S2CNarrativeNotificationPacket::encode, S2CNarrativeNotificationPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        NetComponents.write(buf, this.title);
        NetComponents.write(buf, this.body);
        buf.writeUtf(this.kind, 32);
    }

    public static S2CNarrativeNotificationPacket decode(RegistryFriendlyByteBuf buf) {
        return new S2CNarrativeNotificationPacket(
                NetComponents.read(buf),
                NetComponents.read(buf),
                buf.readUtf(32));
    }
}
