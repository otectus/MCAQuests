package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.block.NoticeBoardBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server-to-client packet opening a physical settlement Notice Board view with six-field offer cards,
 * live vs. timestamped status, and attributed breadcrumb corrections (Runecraft §03 / §07 / §15).
 */
public record S2COpenNoticeBoardPacket(
        String settlementName,
        String boardMode,
        long observedBusinessDay,
        String plaqueText,
        List<NoticeEntry> entries,
        List<Component> corrections) implements CustomPacketPayload {

    public static final Type<S2COpenNoticeBoardPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "open_notice_board"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2COpenNoticeBoardPacket> STREAM_CODEC =
            CustomPacketPayload.codec(S2COpenNoticeBoardPacket::encode, S2COpenNoticeBoardPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static String bounded(String text, int limit) {
        if (text == null) return "";
        if (text.length() <= limit) return text;
        int end = Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit;
        return text.substring(0, end);
    }

    public record NoticeEntry(
            String orderId,
            String what,
            int remainingUnits,
            int reservedShare,
            String whereReceiver,
            String deputyName,
            long expiresBusinessDay,
            long unitPay,
            boolean shareGuaranteed,
            boolean coveredByInboundShipment,
            long observedBusinessDay,
            String lastReceiptLine) {

        public static void encode(RegistryFriendlyByteBuf buf, NoticeEntry e) {
            buf.writeUtf(bounded(e.orderId, 128), 128);
            buf.writeUtf(bounded(e.what, 128), 128);
            buf.writeVarInt(e.remainingUnits);
            buf.writeVarInt(e.reservedShare);
            buf.writeUtf(bounded(e.whereReceiver, 128), 128);
            buf.writeUtf(bounded(e.deputyName, 128), 128);
            buf.writeVarLong(e.expiresBusinessDay);
            buf.writeVarLong(e.unitPay);
            buf.writeBoolean(e.shareGuaranteed);
            buf.writeBoolean(e.coveredByInboundShipment);
            buf.writeVarLong(e.observedBusinessDay);
            buf.writeUtf(bounded(e.lastReceiptLine, 256), 256);
        }

        public static NoticeEntry decode(RegistryFriendlyByteBuf buf) {
            return new NoticeEntry(
                    buf.readUtf(128),
                    buf.readUtf(128),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readUtf(128),
                    buf.readUtf(128),
                    buf.readVarLong(),
                    buf.readVarLong(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readVarLong(),
                    buf.readUtf(256));
        }
    }

    public static S2COpenNoticeBoardPacket fromBoard(
            NoticeBoardBlockEntity board,
            List<NoticeBoardBlockEntity.NoticeSnapshotEntry> entries,
            List<Component> corrections) {
        List<NoticeEntry> wire = entries.stream()
                .map(e -> new NoticeEntry(
                        e.orderId(), e.summaryTitle(), e.remainingUnits(), e.reservedShare(),
                        e.receiverName(), e.deputyName(), e.expiresBusinessDay(), e.unitPay(),
                        e.shareGuaranteed(), e.coveredByInboundShipment(), e.observedBusinessDay(),
                        e.lastReceiptLine()))
                .toList();
        return new S2COpenNoticeBoardPacket(
                board.settlementName(),
                board.boardMode().serializedName(),
                board.lastObservedBusinessDay(),
                board.plaqueText(),
                wire,
                corrections);
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(bounded(this.settlementName, 128), 128);
        buf.writeUtf(bounded(this.boardMode, 32), 32);
        buf.writeVarLong(this.observedBusinessDay);
        buf.writeUtf(bounded(this.plaqueText, 256), 256);
        buf.writeCollection(this.entries, (b, e) -> NoticeEntry.encode((RegistryFriendlyByteBuf) b, e));
        buf.writeCollection(this.corrections, NetComponents::write);
    }

    public static S2COpenNoticeBoardPacket decode(RegistryFriendlyByteBuf buf) {
        return new S2COpenNoticeBoardPacket(
                buf.readUtf(128),
                buf.readUtf(32),
                buf.readVarLong(),
                buf.readUtf(256),
                PacketCollections.readRegistryList(buf, NoticeEntry::decode),
                PacketCollections.readList(buf, NetComponents::read));
    }
}
