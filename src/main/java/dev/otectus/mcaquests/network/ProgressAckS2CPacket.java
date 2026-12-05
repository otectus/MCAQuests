package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: something this player just did counted (1.9.0).
 *
 * <p>One short line per objective whose earned count went up since the last guidance pass, such as
 * "The Fevered Word: 2 / 3 people". The server compares counts once per pass, so a burst of placements
 * in one tick arrives as one line with the final number rather than one per block.
 */
public record ProgressAckS2CPacket(List<Component> lines) implements CustomPacketPayload {

    public static final Type<ProgressAckS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "progress_ack"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ProgressAckS2CPacket> STREAM_CODEC =
            CustomPacketPayload.codec(ProgressAckS2CPacket::encode, ProgressAckS2CPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public ProgressAckS2CPacket {
        lines = lines.size() > ObjectiveGuide.MAX_LINES
                ? List.copyOf(lines.subList(0, ObjectiveGuide.MAX_LINES)) : List.copyOf(lines);
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        ObjectiveGuide.writeLines(buf, this.lines);
    }

    public static ProgressAckS2CPacket decode(RegistryFriendlyByteBuf buf) {
        return new ProgressAckS2CPacket(ObjectiveGuide.readLines(buf));
    }
}
