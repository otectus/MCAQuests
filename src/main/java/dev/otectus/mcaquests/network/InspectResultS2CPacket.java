package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.guidance.ActionLens;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the Action Lens's answer about what the player was looking at (1.9.0).
 *
 * @param sequence the request's sequence number, so a stale answer is recognised and dropped
 */
public record InspectResultS2CPacket(int sequence, ActionLens.Result result) implements CustomPacketPayload {

    public static final Type<InspectResultS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "inspect_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, InspectResultS2CPacket> STREAM_CODEC =
            CustomPacketPayload.codec(InspectResultS2CPacket::encode, InspectResultS2CPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.sequence);
        buf.writeVarInt(this.result.verdict().ordinal());
        NetComponents.write(buf, this.result.headline());
        buf.writeVarInt(this.result.lines().size());
        this.result.lines().forEach(line -> NetComponents.write(buf, line));
    }

    public static InspectResultS2CPacket decode(RegistryFriendlyByteBuf buf) {
        int sequence = buf.readVarInt();
        ActionLens.Verdict verdict = ActionLens.Verdict.byOrdinal(buf.readVarInt());
        Component headline = NetComponents.read(buf);
        int size = buf.readVarInt();
        if (size < 0 || size > 3) {
            throw new io.netty.handler.codec.DecoderException("lens line count out of bounds: " + size);
        }
        List<Component> lines = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            lines.add(NetComponents.read(buf));
        }
        return new InspectResultS2CPacket(sequence, new ActionLens.Result(verdict, headline, lines));
    }
}
