package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.block.NoticeBoardBlockEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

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
        List<Component> corrections) {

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

        public static void encode(FriendlyByteBuf buf, NoticeEntry e) {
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

        public static NoticeEntry decode(FriendlyByteBuf buf) {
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

    public static void encode(S2COpenNoticeBoardPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(bounded(msg.settlementName, 128), 128);
        buf.writeUtf(bounded(msg.boardMode, 32), 32);
        buf.writeVarLong(msg.observedBusinessDay);
        buf.writeUtf(bounded(msg.plaqueText, 256), 256);
        buf.writeCollection(msg.entries, NoticeEntry::encode);
        buf.writeCollection(msg.corrections, FriendlyByteBuf::writeComponent);
    }

    public static S2COpenNoticeBoardPacket decode(FriendlyByteBuf buf) {
        return new S2COpenNoticeBoardPacket(
                buf.readUtf(128),
                buf.readUtf(32),
                buf.readVarLong(),
                buf.readUtf(256),
                PacketCollections.readList(buf, NoticeEntry::decode),
                PacketCollections.readList(buf, FriendlyByteBuf::readComponent));
    }

    public static void handle(S2COpenNoticeBoardPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT, () -> () -> dev.otectus.mcaquests.client.QuestClientHandlers.openNoticeBoard(msg)));
        context.setPacketHandled(true);
    }
}
