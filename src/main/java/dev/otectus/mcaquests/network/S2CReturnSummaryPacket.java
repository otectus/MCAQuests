package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Calm three-item absence summary packet (appended under protocol 23).
 */
public record S2CReturnSummaryPacket(
        long absenceDays,
        long currentBusinessDay,
        List<Component> lines) implements CustomPacketPayload {

    private static final int MAX_LINES = 3;

    public static final Type<S2CReturnSummaryPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "return_summary"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CReturnSummaryPacket> STREAM_CODEC =
            CustomPacketPayload.codec(S2CReturnSummaryPacket::encode, S2CReturnSummaryPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeVarLong(Math.max(0L, this.absenceDays));
        buf.writeVarLong(Math.max(1L, this.currentBusinessDay));
        int count = Math.min(MAX_LINES, this.lines == null ? 0 : this.lines.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            NetComponents.write(buf, this.lines.get(i));
        }
    }

    public static S2CReturnSummaryPacket decode(RegistryFriendlyByteBuf buf) {
        long absence = buf.readVarLong();
        long day = buf.readVarLong();
        int count = Math.min(MAX_LINES, Math.max(0, buf.readVarInt()));
        List<Component> lines = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            lines.add(NetComponents.read(buf));
        }
        return new S2CReturnSummaryPacket(absence, day, List.copyOf(lines));
    }
}
