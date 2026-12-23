package dev.otectus.mcaquests.block;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.economy.LocationBreadcrumbRecord;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Persisted state for a settlement {@link NoticeBoardBlock}.
 *
 * <p>Local settlement boards display live {@code uncoveredDemand} (or "Covered by a shipment · due tomorrow"
 * while an inbound carrier is booked); remote boards display the observation quantity paired with an
 * explicit business-day stamp (Runecraft §03).
 */
public final class NoticeBoardBlockEntity extends BlockEntity {

    public enum BoardMode {
        LIVE_LOCAL("live_local"),
        REMOTE_TIMESTAMPED("remote_timestamped");

        private final String serializedName;

        BoardMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static BoardMode byName(String raw) {
            return "remote_timestamped".equalsIgnoreCase(raw) ? REMOTE_TIMESTAMPED : LIVE_LOCAL;
        }
    }

    public record NoticeSnapshotEntry(
            String orderId,
            String summaryTitle,
            int remainingUnits,
            int reservedShare,
            String receiverName,
            String deputyName,
            long expiresBusinessDay,
            long unitPay,
            boolean shareGuaranteed,
            boolean coveredByInboundShipment,
            long observedBusinessDay,
            String lastReceiptLine) {
    }

    private String settlementKey = "";
    private String settlementName = "";
    private BoardMode boardMode = BoardMode.LIVE_LOCAL;
    private long lastObservedBusinessDay = 1L;
    private String plaqueText = "";
    private String citedCauseId = "";
    private final List<String> cachedNoticeLines = new ArrayList<>();

    public NoticeBoardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.NOTICE_BOARD_BE.get(), pos, state);
    }

    public String settlementKey() { return settlementKey; }
    public String settlementName() { return settlementName; }
    public BoardMode boardMode() { return boardMode; }
    public long lastObservedBusinessDay() { return lastObservedBusinessDay; }
    public String plaqueText() { return plaqueText; }
    public String citedCauseId() { return citedCauseId; }

    public void bindSettlement(String key, String displayName, BoardMode mode, long businessDay) {
        if (settlementKey.equals(key) && settlementName.equals(displayName) && boardMode == mode
                && lastObservedBusinessDay == Math.max(1L, businessDay)) return;
        this.settlementKey = key == null ? "" : key;
        this.settlementName = displayName == null ? "" : displayName;
        this.boardMode = mode == null ? BoardMode.LIVE_LOCAL : mode;
        this.lastObservedBusinessDay = Math.max(1L, businessDay);
        setChanged();
    }

    public void setPlaqueText(String text, @Nullable String citedCauseId) {
        if (citedCauseId != null && !citedCauseId.isBlank()) {
            this.citedCauseId = citedCauseId;
        }
        this.plaqueText = text == null ? "" : text;
        setChanged();
    }

    public List<NoticeSnapshotEntry> buildEntries(MinecraftServer server) {
        return buildEntries(server, null);
    }

    public List<NoticeSnapshotEntry> buildEntries(MinecraftServer server, @Nullable java.util.UUID viewer) {
        if (server == null) {
            return List.of();
        }
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        BusinessClockSavedData clock = BusinessClockSavedData.get(server);
        long nowDay = clock.currentBusinessDay();
        if (boardMode == BoardMode.LIVE_LOCAL && lastObservedBusinessDay != nowDay) {
            lastObservedBusinessDay = nowDay;
            setChanged();
        }
        List<NoticeSnapshotEntry> entries = new ArrayList<>();
        for (OrderSettlementLedger.OrderRecord rec : ledger.allOrders()) {
            if (!settlementKey.isBlank() && !settlementKey.equals(rec.settlementId())) {
                continue;
            }
            if (!rec.isOpen()) {
                continue;
            }
            boolean inboundCovered = rec.carrierBookedUnits() > 0 && rec.carrierBookedUnits() >= rec.uncoveredDemand();
            var mine = rec.reservedShares().get(viewer);
            String lastReceipt = "";
            if (rec.lastReceiptEventId() != null) {
                var receipt = ledger.receiptByEventId(rec.lastReceiptEventId()).orElse(null);
                if (receipt != null) {
                    var who = dev.otectus.mcaquests.narrative.economy.SpotDeliveryBridge.supplier(server, receipt.actorId());
                    lastReceipt = receipt.businessDay() + " · ×" + receipt.quantity()
                            + (!(who.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents)
                                    ? " · " + who.getString() : "");
                }
            }
            entries.add(new NoticeSnapshotEntry(
                    rec.orderId(),
                    rec.commodityKey().isBlank() ? rec.causeCategory() : rec.commodityKey(),
                    rec.uncoveredDemand(),
                    mine == null ? 0 : mine.units(),
                    rec.primaryReceiverName(),
                    rec.deputyReceiverName(),
                    rec.expiresBusinessDay(),
                    rec.unitPayoutDirect(),
                    mine != null,
                    inboundCovered,
                    boardMode == BoardMode.LIVE_LOCAL ? nowDay : lastObservedBusinessDay,
                    lastReceipt));
        }
        return entries;
    }

    public List<Component> buildBreadcrumbCorrections(MinecraftServer server) {
        if (server == null || settlementKey.isBlank()) {
            return List.of();
        }
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        List<Component> lines = new ArrayList<>();
        for (LocationBreadcrumbRecord rec : ledger.breadcrumbsAtStop(settlementKey)) {
            lines.add(Component.translatable("mcaquests.notice_board.breadcrumb",
                    rec.attributedSpeaker().isBlank() ? Component.translatable("mcaquests.board.clerk") : rec.attributedSpeaker(),
                    rec.targetDisplayName(),
                    rec.nextSettlementId(),
                    rec.observedBusinessDay()));
        }
        return lines;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("settlement_key", settlementKey);
        tag.putString("settlement_name", settlementName);
        tag.putString("board_mode", boardMode.serializedName());
        tag.putLong("observed_day", lastObservedBusinessDay);
        if (!plaqueText.isEmpty()) tag.putString("plaque", plaqueText);
        if (!citedCauseId.isEmpty()) tag.putString("cited_cause_id", citedCauseId);
        if (!cachedNoticeLines.isEmpty()) {
            ListTag list = new ListTag();
            cachedNoticeLines.forEach(s -> list.add(net.minecraft.nbt.StringTag.valueOf(s)));
            tag.put("cached_lines", list);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settlementKey = tag.getString("settlement_key");
        settlementName = tag.getString("settlement_name");
        boardMode = BoardMode.byName(tag.getString("board_mode"));
        lastObservedBusinessDay = Math.max(1L, tag.contains("observed_day", Tag.TAG_LONG) ? tag.getLong("observed_day") : 1L);
        plaqueText = tag.getString("plaque");
        citedCauseId = tag.getString("cited_cause_id");
        cachedNoticeLines.clear();
        ListTag list = tag.getList("cached_lines", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            cachedNoticeLines.add(list.getString(i));
        }
    }
}
