package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.api.economy.MarketQuantities;
import dev.otectus.mcaquests.api.integration.EconomyMarketContract;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.SettlementIdentityRef;
import dev.otectus.mcaquests.narrative.simulation.ActiveTripRecord;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Single-owner economic accounting ledger for Runecraft-aligned opportunities, spot deliveries,
 * bounded player share reservations, autonomous carrier dispatches, and crash-safe two-phase commits
 * (Runecraft §03, §04, §05, §16).
 */
public final class OrderSettlementLedger extends SavedData {

    public static final String DATA_NAME = "mcaquests_order_ledger";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<OrderSettlementLedger> FACTORY =
            new SavedData.Factory<>(OrderSettlementLedger::new, OrderSettlementLedger::load, null);
    private static final int MAX_RECEIPTS = 512;
    private static final int MAX_NONCE_HISTORY = 1024;

    public enum ContractClass {
        ONE_OFF("one_off"),
        RECURRING("recurring"),
        EMERGENCY("emergency");

        private final String serializedName;

        ContractClass(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() { return serializedName; }

        public static ContractClass byName(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (ContractClass c : values()) {
                    if (c.serializedName.equals(n)) return c;
                }
            }
            return ONE_OFF;
        }
    }

    public enum LossBearer {
        SETTLEMENT("settlement"),
        CARRIER("carrier"),
        SHARED("shared");

        private final String serializedName;

        LossBearer(String serializedName) { this.serializedName = serializedName; }

        public String serializedName() { return serializedName; }

        public static LossBearer byName(String raw) {
            if (raw != null) {
                String n = raw.trim().toLowerCase(Locale.ROOT);
                for (LossBearer b : values()) {
                    if (b.serializedName.equals(n)) return b;
                }
            }
            return SETTLEMENT;
        }
    }

    public record ReservedShare(UUID playerUuid, int units, long unitPrice, long expiresTick,
                                int revisionAtBooking, boolean bindingGuaranteed) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", playerUuid);
            tag.putInt("units", units);
            tag.putLong("price", unitPrice);
            tag.putLong("expires", expiresTick);
            tag.putInt("rev", revisionAtBooking);
            tag.putBoolean("binding", bindingGuaranteed);
            return tag;
        }

        @Nullable
        public static ReservedShare load(CompoundTag tag) {
            if (tag == null || !tag.hasUUID("player")) return null;
            return new ReservedShare(
                    tag.getUUID("player"),
                    tag.getInt("units"),
                    tag.getLong("price"),
                    tag.getLong("expires"),
                    tag.getInt("rev"),
                    tag.getBoolean("binding"));
        }
    }

    public static final class OrderRecord {
        private final String orderId;
        private final String causeId;
        private final String causeCategory;
        private final String settlementId;
        private final ResourceLocation dimension;
        private final String commodityKey;
        private final String unitName;
        private final int contractTier;
        private final ContractClass contractClass;
        private final LossBearer lossBearer;
        private final int openBelow;
        private final int restoreTarget;
        private final int cooldownDays;
        private int physicalStock;
        private int protectedReserve;
        private int initialDemand;
        private int uncoveredDemand;
        private int carrierBookedUnits;
        private long unitPayoutDirect;
        private long sourceSettlementShare;
        private long carrierShare;
        private long escrowCoins;
        private long contractualLossLiability;
        private int revision;
        private boolean allowPartialShare;
        private boolean allowZeroMenuSpotDelivery;
        private boolean open;
        @Nullable private UUID primaryReceiverId;
        @Nullable private UUID deputyReceiverId;
        private String primaryReceiverName = "";
        private String deputyReceiverName = "";
        private String obligationAnchor = "institution";
        private long expiresBusinessDay;
        private String solvedElsewhereBy = "";
        private long solvedElsewhereDay = 0L;
        @Nullable private String lastReceiptEventId;
        private final Map<UUID, ReservedShare> reservedShares = new LinkedHashMap<>();

        public OrderRecord(String orderId, String causeId, String causeCategory, String settlementId,
                           ResourceLocation dimension, String commodityKey, String unitName,
                           int contractTier, ContractClass contractClass, LossBearer lossBearer,
                           int openBelow, int restoreTarget, int cooldownDays,
                           int physicalStock, int protectedReserve, int initialDemand,
                           long unitPayoutDirect, long sourceSettlementShare, long carrierShare,
                           boolean allowPartialShare, boolean allowZeroMenuSpotDelivery,
                           @Nullable UUID primaryReceiverId, @Nullable UUID deputyReceiverId,
                           String obligationAnchor, long expiresBusinessDay) {
            this.orderId = orderId;
            this.causeId = causeId == null ? "" : causeId;
            this.causeCategory = causeCategory == null ? "" : causeCategory;
            this.settlementId = settlementId;
            this.dimension = dimension == null ? ResourceLocation.withDefaultNamespace("overworld") : dimension;
            this.commodityKey = commodityKey == null ? "" : commodityKey;
            this.unitName = unitName == null || unitName.isBlank() ? "unit" : unitName;
            this.contractTier = Math.max(1, Math.min(5, contractTier));
            this.contractClass = contractClass == null ? ContractClass.ONE_OFF : contractClass;
            this.lossBearer = lossBearer == null ? LossBearer.SETTLEMENT : lossBearer;
            this.openBelow = Math.max(0, openBelow);
            this.restoreTarget = Math.max(this.openBelow, restoreTarget);
            this.cooldownDays = Math.max(0, cooldownDays);
            this.physicalStock = Math.max(0, physicalStock);
            this.protectedReserve = Math.max(0, protectedReserve);
            this.initialDemand = Math.max(0, initialDemand);
            this.uncoveredDemand = this.initialDemand;
            this.unitPayoutDirect = Math.max(0L, unitPayoutDirect);
            this.sourceSettlementShare = Math.max(0L, sourceSettlementShare);
            this.carrierShare = Math.max(0L, carrierShare);
            this.escrowCoins = Math.max(0L, (long) this.initialDemand * Math.max(this.unitPayoutDirect, this.sourceSettlementShare + this.carrierShare));
            this.revision = 1;
            this.allowPartialShare = allowPartialShare;
            this.allowZeroMenuSpotDelivery = allowZeroMenuSpotDelivery;
            this.open = this.uncoveredDemand > 0;
            this.primaryReceiverId = primaryReceiverId;
            this.deputyReceiverId = deputyReceiverId;
            this.obligationAnchor = obligationAnchor == null || obligationAnchor.isBlank() ? "institution" : obligationAnchor;
            this.expiresBusinessDay = expiresBusinessDay;
        }

        public String orderId() { return orderId; }
        public String causeId() { return causeId; }
        public String causeCategory() { return causeCategory; }
        public String settlementId() { return settlementId; }
        public ResourceLocation dimension() { return dimension; }
        public String commodityKey() { return commodityKey; }
        public String unitName() { return unitName; }
        public int contractTier() { return contractTier; }
        public ContractClass contractClass() { return contractClass; }
        public LossBearer lossBearer() { return lossBearer; }
        public int openBelow() { return openBelow; }
        public int restoreTarget() { return restoreTarget; }
        public int cooldownDays() { return cooldownDays; }
        public int physicalStock() { return physicalStock; }
        public int protectedReserve() { return protectedReserve; }
        public int initialDemand() { return initialDemand; }
        public int uncoveredDemand() { return uncoveredDemand; }
        public int carrierBookedUnits() { return carrierBookedUnits; }
        public long unitPayoutDirect() { return unitPayoutDirect; }
        public long sourceSettlementShare() { return sourceSettlementShare; }
        public long carrierShare() { return carrierShare; }
        public long escrowCoins() { return escrowCoins; }
        public long contractualLossLiability() { return contractualLossLiability; }
        public int revision() { return revision; }
        public boolean allowPartialShare() { return allowPartialShare; }
        public boolean allowZeroMenuSpotDelivery() { return allowZeroMenuSpotDelivery; }
        public boolean isOpen() { return open; }
        @Nullable public UUID primaryReceiverId() { return primaryReceiverId; }
        @Nullable public UUID deputyReceiverId() { return deputyReceiverId; }
        public String primaryReceiverName() { return primaryReceiverName; }
        public String deputyReceiverName() { return deputyReceiverName; }
        public void setReceiverNames(String primaryName, String deputyName) {
            this.primaryReceiverName = primaryName == null ? "" : primaryName;
            this.deputyReceiverName = deputyName == null ? "" : deputyName;
        }
        public void setReceivers(@Nullable UUID primary, @Nullable UUID deputy) {
            this.primaryReceiverId = primary;
            this.deputyReceiverId = deputy;
            this.revision++;
        }

        /**
         * Atomically updates primary and deputy receiver IDs together with their display names and
         * advances the order revision once (MED-18 / T2.2).
         */
        public void setReceiversWithNames(@Nullable UUID primary, String primaryName,
                                          @Nullable UUID deputy, String deputyName) {
            this.primaryReceiverId = primary;
            this.primaryReceiverName = primary == null || primaryName == null ? "" : primaryName;
            this.deputyReceiverId = deputy;
            this.deputyReceiverName = deputy == null || deputyName == null ? "" : deputyName;
            this.revision++;
        }

        /**
         * Reconciles a deceased primary or deputy receiver atomically: promotes a live deputy with
         * their exact name and clears the deputy slot; clears a dead primary when no deputy exists
         * so the next local observation can select a qualified resident.
         */
        public boolean onReceiverDeceased(UUID deceasedId) {
            if (deceasedId == null) {
                return false;
            }
            if (deceasedId.equals(primaryReceiverId)) {
                if (deputyReceiverId != null && !deputyReceiverId.equals(deceasedId)) {
                    setReceiversWithNames(deputyReceiverId, deputyReceiverName, null, "");
                } else {
                    setReceiversWithNames(null, "", null, "");
                }
                return true;
            }
            if (deceasedId.equals(deputyReceiverId)) {
                setReceiversWithNames(primaryReceiverId, primaryReceiverName, null, "");
                return true;
            }
            return false;
        }
        public String obligationAnchor() { return obligationAnchor; }
        public long expiresBusinessDay() { return expiresBusinessDay; }
        public String solvedElsewhereBy() { return solvedElsewhereBy; }
        public long solvedElsewhereDay() { return solvedElsewhereDay; }
        @Nullable public String lastReceiptEventId() { return lastReceiptEventId; }
        public Map<UUID, ReservedShare> reservedShares() { return Collections.unmodifiableMap(reservedShares); }

        public int totalReservedUnits() {
            int sum = 0;
            for (ReservedShare share : reservedShares.values()) {
                sum += share.units();
            }
            return sum;
        }

        public int unreservedAvailableUnits() {
            return Math.max(0, uncoveredDemand - totalReservedUnits());
        }

        public int availableForPlayer(UUID playerId) {
            ReservedShare mine = reservedShares.get(playerId);
            int unreserved = unreservedAvailableUnits();
            return mine == null ? unreserved : mine.units() + unreserved;
        }

        public MarketQuantities toMarketQuantities() {
            int surplus = Math.max(0, physicalStock - protectedReserve);
            return new MarketQuantities(physicalStock, surplus, uncoveredDemand, escrowCoins, protectedReserve, restoreTarget);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("order_id", orderId);
            tag.putString("cause_id", causeId);
            tag.putString("cause_category", causeCategory);
            tag.putString("settlement", settlementId);
            tag.putString("dimension", dimension.toString());
            tag.putString("commodity", commodityKey);
            tag.putString("unit", unitName);
            tag.putInt("tier", contractTier);
            tag.putString("contract_class", contractClass.serializedName());
            tag.putString("loss_bearer", lossBearer.serializedName());
            tag.putInt("open_below", openBelow);
            tag.putInt("restore_target", restoreTarget);
            tag.putInt("cooldown_days", cooldownDays);
            tag.putInt("stock", physicalStock);
            tag.putInt("protected", protectedReserve);
            tag.putInt("initial", initialDemand);
            tag.putInt("uncovered", uncoveredDemand);
            tag.putInt("carrier_booked", carrierBookedUnits);
            tag.putLong("payout_direct", unitPayoutDirect);
            tag.putLong("split_source", sourceSettlementShare);
            tag.putLong("split_carrier", carrierShare);
            tag.putLong("escrow", escrowCoins);
            tag.putLong("loss_liability", contractualLossLiability);
            tag.putInt("revision", revision);
            tag.putBoolean("partial", allowPartialShare);
            tag.putBoolean("spot", allowZeroMenuSpotDelivery);
            tag.putBoolean("open", open);
            if (primaryReceiverId != null) tag.putUUID("primary_rx", primaryReceiverId);
            if (deputyReceiverId != null) tag.putUUID("deputy_rx", deputyReceiverId);
            if (!primaryReceiverName.isEmpty()) tag.putString("primary_name", primaryReceiverName);
            if (!deputyReceiverName.isEmpty()) tag.putString("deputy_name", deputyReceiverName);
            tag.putString("anchor", obligationAnchor);
            tag.putLong("expires_day", expiresBusinessDay);
            if (!solvedElsewhereBy.isEmpty()) tag.putString("solved_by", solvedElsewhereBy);
            if (solvedElsewhereDay > 0L) tag.putLong("solved_day", solvedElsewhereDay);
            if (lastReceiptEventId != null) tag.putString("last_receipt", lastReceiptEventId);
            if (!reservedShares.isEmpty()) {
                ListTag shares = new ListTag();
                reservedShares.values().forEach(s -> shares.add(s.save()));
                tag.put("shares", shares);
            }
            return tag;
        }

        @Nullable
        public static OrderRecord load(CompoundTag tag) {
            if (tag == null || !tag.contains("order_id", Tag.TAG_STRING)) return null;
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
            OrderRecord rec = new OrderRecord(
                    tag.getString("order_id"),
                    tag.getString("cause_id"),
                    tag.getString("cause_category"),
                    tag.getString("settlement"),
                    dim,
                    tag.getString("commodity"),
                    tag.getString("unit"),
                    tag.getInt("tier"),
                    ContractClass.byName(tag.getString("contract_class")),
                    LossBearer.byName(tag.getString("loss_bearer")),
                    tag.getInt("open_below"),
                    tag.getInt("restore_target"),
                    tag.getInt("cooldown_days"),
                    tag.getInt("stock"),
                    tag.getInt("protected"),
                    tag.getInt("initial"),
                    tag.getLong("payout_direct"),
                    tag.getLong("split_source"),
                    tag.getLong("split_carrier"),
                    tag.getBoolean("partial"),
                    tag.getBoolean("spot"),
                    tag.hasUUID("primary_rx") ? tag.getUUID("primary_rx") : null,
                    tag.hasUUID("deputy_rx") ? tag.getUUID("deputy_rx") : null,
                    tag.getString("anchor"),
                    tag.getLong("expires_day"));
            rec.uncoveredDemand = Math.max(0, tag.getInt("uncovered"));
            rec.carrierBookedUnits = Math.max(0, tag.getInt("carrier_booked"));
            rec.escrowCoins = Math.max(0L, tag.getLong("escrow"));
            rec.contractualLossLiability = Math.max(0L, tag.getLong("loss_liability"));
            rec.revision = Math.max(1, tag.getInt("revision"));
            rec.open = tag.getBoolean("open");
            rec.primaryReceiverName = tag.getString("primary_name");
            rec.deputyReceiverName = tag.getString("deputy_name");
            rec.solvedElsewhereBy = tag.getString("solved_by");
            rec.solvedElsewhereDay = tag.getLong("solved_day");
            if (tag.contains("last_receipt", Tag.TAG_STRING)) {
                rec.lastReceiptEventId = tag.getString("last_receipt");
            }
            ListTag shares = tag.getList("shares", Tag.TAG_COMPOUND);
            for (int i = 0; i < shares.size(); i++) {
                ReservedShare s = ReservedShare.load(shares.getCompound(i));
                if (s != null) {
                    rec.reservedShares.put(s.playerUuid(), s);
                }
            }
            return rec;
        }
    }

    public record ReservationResponse(
            boolean reserved,
            boolean partialOffer,
            boolean revisionMismatch,
            boolean alreadySolvedElsewhere,
            int reservedOrAvailableUnits,
            int currentRevision,
            long unitPrice,
            String detail,
            @Nullable DeliverySettledReceipt solvingReceipt) {
    }

    public record CommitResult(
            boolean committed,
            boolean deduplicatedReplay,
            boolean partialShareOffer,
            boolean revisionConflict,
            boolean alreadyClosed,
            int availableUnits,
            int currentRevision,
            long coinsPaid,
            String reason,
            @Nullable DeliverySettledReceipt receipt) {
    }

    public record CarrierSettlementResult(
            boolean settled,
            int unitsDelivered,
            int unitsMissing,
            long sourceSettlementCoinsPaid,
            long carrierCoinsPaid,
            long remainingEscrowCoins,
            @Nullable DeliverySettledReceipt receipt) {
    }

    private final Map<String, OrderRecord> orders = new LinkedHashMap<>();
    private final Map<String, String> causeToOrderId = new LinkedHashMap<>();
    private final Map<UUID, PendingTransferJournal> pendingTransfers = new LinkedHashMap<>();
    private final List<DeliverySettledReceipt> receipts = new ArrayList<>();
    private final Map<String, DeliverySettledReceipt> receiptsByEventId = new LinkedHashMap<>();
    private final Map<String, String> nonceToEventId = new LinkedHashMap<>();
    private final Map<String, String> consumerCursors = new LinkedHashMap<>();
    private final Map<String, Set<String>> mitigatedCausesBySettlement = new LinkedHashMap<>();
    private final Map<String, Long> cooldownUntilBusinessDay = new LinkedHashMap<>();
    private final Map<String, LocationBreadcrumbRecord> breadcrumbs = new LinkedHashMap<>();
    private int receiptSequence = 1;
    private int blockedDuplicateSettlements = 0;

    public static OrderSettlementLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized boolean isMitigated(String settlementId, String causeCategory) {
        if (settlementId == null || causeCategory == null || causeCategory.isBlank()) return false;
        Set<String> flags = mitigatedCausesBySettlement.get(settlementId);
        return flags != null && flags.contains(causeCategory);
    }

    public synchronized boolean hasReceiptEventId(String eventId) {
        return eventId != null && !eventId.isBlank() && receiptsByEventId.containsKey(eventId);
    }

    public synchronized void recordMitigation(String settlementId, String causeCategory) {
        if (settlementId == null || settlementId.isBlank() || causeCategory == null || causeCategory.isBlank()) {
            return;
        }
        mitigatedCausesBySettlement.computeIfAbsent(settlementId, k -> new LinkedHashSet<>()).add(causeCategory);
        setDirty();
    }

    public synchronized void clearMitigation(String settlementId, String causeCategory) {
        Set<String> flags = mitigatedCausesBySettlement.get(settlementId);
        if (flags != null && flags.remove(causeCategory)) {
            setDirty();
        }
    }

    public synchronized void recordCauseCooldown(String settlementId, String causeCategory, long untilBusinessDay) {
        if (settlementId != null && causeCategory != null && !causeCategory.isBlank()) {
            cooldownUntilBusinessDay.put(settlementId + "|" + causeCategory, untilBusinessDay);
            setDirty();
        }
    }

    /**
     * Opens or updates an order strictly by {@code causeId} (protecting "The Repeat Emergency" across
     * {@code /reload} and restarts), respecting hysteresis ({@code openBelow} / {@code restoreTarget}),
     * cooldowns, and permanent preventative mitigations.
     */
    public synchronized Optional<OrderRecord> openOrUpdateOrder(
            String orderId,
            String causeId,
            String causeCategory,
            String settlementId,
            ResourceLocation dimension,
            String commodityKey,
            String unitName,
            int contractTier,
            ContractClass contractClass,
            LossBearer lossBearer,
            int openBelow,
            int restoreTarget,
            int cooldownDays,
            int physicalStock,
            int protectedReserve,
            int maxUnits,
            long unitPayoutDirect,
            long sourceSettlementShare,
            long carrierShare,
            boolean allowPartialShare,
            boolean allowZeroMenuSpotDelivery,
            @Nullable UUID primaryReceiverId,
            @Nullable UUID deputyReceiverId,
            String obligationAnchor,
            long currentBusinessDay,
            long expiresBusinessDay) {

        if (isMitigated(settlementId, causeCategory)) {
            return Optional.empty();
        }
        String cdKey = settlementId + "|" + causeCategory;
        Long cooldownEnd = cooldownUntilBusinessDay.get(cdKey);
        if (cooldownEnd != null && currentBusinessDay < cooldownEnd) {
            return Optional.empty();
        }

        // Hysteresis gate: do not open new emergency/shortage orders when stock is >= openBelow.
        if (physicalStock >= openBelow) {
            return Optional.empty();
        }

        // Deduplicate by causeId: update existing open order in place rather than spawning duplicate orders.
        if (causeId != null && !causeId.isBlank()) {
            String existingOrderId = causeToOrderId.get(causeId);
            if (existingOrderId != null) {
                OrderRecord existing = orders.get(existingOrderId);
                if (existing != null && existing.isOpen()) {
                    int newNeed = Math.min(maxUnits, Math.max(0, restoreTarget - physicalStock));
                    existing.physicalStock = Math.max(0, physicalStock);
                    existing.uncoveredDemand = Math.max(existing.uncoveredDemand, newNeed);
                    existing.revision++;
                    setDirty();
                    return Optional.of(existing);
                }
            }
        }

        int needed = Math.min(maxUnits, Math.max(0, restoreTarget - physicalStock));
        if (needed <= 0) {
            return Optional.empty();
        }
        OrderRecord rec = new OrderRecord(
                orderId, causeId, causeCategory, settlementId, dimension, commodityKey, unitName,
                contractTier, contractClass, lossBearer, openBelow, restoreTarget, cooldownDays,
                physicalStock, protectedReserve, needed, unitPayoutDirect, sourceSettlementShare, carrierShare,
                allowPartialShare, allowZeroMenuSpotDelivery, primaryReceiverId, deputyReceiverId,
                obligationAnchor, expiresBusinessDay);
        // Only the current pantry order is actionable. Completed receipts have their own bounded history.
        if (causeId != null && causeId.startsWith("pantry:")) {
            String previous = causeToOrderId.get(causeId);
            if (previous != null && !orderId.equals(previous)) orders.remove(previous);
        }
        orders.put(orderId, rec);
        if (causeId != null && !causeId.isBlank()) {
            causeToOrderId.put(causeId, orderId);
        }
        setDirty();
        return Optional.of(rec);
    }

    public synchronized Optional<OrderRecord> order(String orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    public synchronized Optional<OrderRecord> orderByCause(String causeId) {
        String id = causeToOrderId.get(causeId);
        return id == null ? Optional.empty() : Optional.ofNullable(orders.get(id));
    }

    public synchronized List<OrderRecord> allOrders() {
        return List.copyOf(orders.values());
    }

    public synchronized List<OrderRecord> openOrdersForSettlement(String settlementId) {
        List<OrderRecord> out = new ArrayList<>();
        for (OrderRecord rec : orders.values()) {
            if (rec.isOpen() && rec.settlementId().equals(settlementId)) {
                out.add(rec);
            }
        }
        return out;
    }

    synchronized void reduceDemand(OrderRecord order, int need, long day) {
        int remaining = Math.max(order.totalReservedUnits(), need);
        if (remaining >= order.uncoveredDemand) return;
        order.uncoveredDemand = remaining;
        order.carrierBookedUnits = Math.min(order.carrierBookedUnits, remaining);
        order.escrowCoins = remaining * Math.max(order.unitPayoutDirect, order.sourceSettlementShare + order.carrierShare);
        if (remaining == 0) {
            order.open = false;
            order.solvedElsewhereDay = day;
        }
        order.revision++;
        setDirty();
    }

    /**
     * Atomically credits items already consumed by a village community project donation against any open
     * matching shortage order in the same settlement. Strictly zero-payout (no coin reward duplication),
     * strictly bounded by {@link OrderRecord#unreservedAvailableUnits()} (never breaks another player's
     * reserved share), and never touches player inventory (zero double-consumption).
     *
     * @return total units credited across matching open orders
     */
    public synchronized int creditProjectDonation(
            String settlementId,
            ResourceLocation dimension,
            net.minecraft.world.item.ItemStack donatedSample,
            int units,
            String actorId,
            long currentBusinessDay,
            @Nullable java.util.function.BiConsumer<OrderRecord, Integer> onCredited) {
        if (settlementId == null || settlementId.isBlank() || dimension == null
                || donatedSample == null || donatedSample.isEmpty() || units <= 0) {
            return 0;
        }
        int remaining = units;
        int totalCredited = 0;
        for (OrderRecord rec : orders.values()) {
            if (remaining <= 0) {
                break;
            }
            if (!rec.isOpen() || !rec.settlementId().equals(settlementId) || !rec.dimension().equals(dimension)) {
                continue;
            }
            if (!SpotDeliveryBridge.matchesCommodity(rec.commodityKey(), donatedSample)) {
                continue;
            }
            int available = rec.unreservedAvailableUnits();
            if (available <= 0) {
                continue;
            }
            int credit = Math.min(remaining, available);
            rec.physicalStock += credit;
            rec.uncoveredDemand = Math.max(0, rec.uncoveredDemand - credit);
            rec.carrierBookedUnits = Math.min(rec.carrierBookedUnits, rec.uncoveredDemand);
            rec.escrowCoins = rec.uncoveredDemand * Math.max(rec.unitPayoutDirect, rec.sourceSettlementShare + rec.carrierShare);
            if (rec.uncoveredDemand == 0) {
                rec.open = false;
                if (rec.solvedElsewhereBy.isEmpty() && actorId != null) {
                    rec.solvedElsewhereBy = actorId;
                }
                rec.solvedElsewhereDay = currentBusinessDay;
            }
            rec.revision++;
            setDirty();
            if (onCredited != null) {
                onCredited.accept(rec, credit);
            }
            remaining -= credit;
            totalCredited += credit;
        }
        return totalCredited;
    }

    public synchronized boolean bookAutonomousCarrier(String orderId, int units) {
        OrderRecord rec = orders.get(orderId);
        if (rec == null || !rec.isOpen()) return false;
        int capped = Math.max(0, Math.min(rec.uncoveredDemand(), units));
        rec.carrierBookedUnits = capped;
        rec.revision++;
        setDirty();
        return true;
    }

    /** Bounded share reservation checking live demand, revision match, and partial-share offer (§16). */
    public synchronized ReservationResponse reserveShare(
            UUID playerUuid,
            String orderId,
            int requestedUnits,
            int expectedRevision,
            long expiresTick) {
        OrderRecord rec = orders.get(orderId);
        if (rec == null) {
            return new ReservationResponse(false, false, false, false, 0, 0, 0L, "order_missing", null);
        }
        if (expectedRevision > 0 && rec.revision() != expectedRevision) {
            return new ReservationResponse(false, false, true, !rec.isOpen(),
                    rec.unreservedAvailableUnits(), rec.revision(), rec.unitPayoutDirect(),
                    "stale_order_revision", lastReceiptFor(rec));
        }
        if (!rec.isOpen() || rec.uncoveredDemand() <= 0) {
            return new ReservationResponse(false, false, false, true, 0, rec.revision(),
                    rec.unitPayoutDirect(), "solved_elsewhere", lastReceiptFor(rec));
        }
        int openUnreserved = rec.unreservedAvailableUnits();
        if (openUnreserved <= 0) {
            return new ReservationResponse(false, false, false, false, 0, rec.revision(),
                    rec.unitPayoutDirect(), "fully_reserved", null);
        }
        if (requestedUnits > openUnreserved) {
            return new ReservationResponse(false, true, false, false, openUnreserved, rec.revision(),
                    rec.unitPayoutDirect(), "partial_share_offer", null);
        }
        int qty = Math.max(1, requestedUnits);
        ReservedShare share = new ReservedShare(playerUuid, qty, rec.unitPayoutDirect(), expiresTick, rec.revision(), true);
        rec.reservedShares.put(playerUuid, share);
        rec.revision++;
        setDirty();
        return new ReservationResponse(true, false, false, false, qty, rec.revision(),
                rec.unitPayoutDirect(), "reserved", null);
    }

    /** Releases expired player share reservations back to uncovered demand without penalty. */
    public synchronized int releaseExpiredReservations(long currentTick, long currentBusinessDay) {
        int released = 0;
        for (OrderRecord rec : orders.values()) {
            boolean changed = false;
            var it = rec.reservedShares.entrySet().iterator();
            while (it.hasNext()) {
                ReservedShare share = it.next().getValue();
                if (share.expiresTick() > 0L && currentTick >= share.expiresTick()) {
                    it.remove();
                    released++;
                    changed = true;
                }
            }
            if (rec.isOpen() && rec.expiresBusinessDay() > 0L && currentBusinessDay >= rec.expiresBusinessDay()
                    && !rec.reservedShares.isEmpty()) {
                reduceDemand(rec, 0, currentBusinessDay);
            }
            if (rec.isOpen() && rec.expiresBusinessDay() > 0L && currentBusinessDay >= rec.expiresBusinessDay()
                    && rec.reservedShares.isEmpty()) {
                rec.open = false;
                if (!rec.causeCategory().isBlank() && rec.cooldownDays() > 0) {
                    recordCauseCooldown(rec.settlementId(), rec.causeCategory(), currentBusinessDay + rec.cooldownDays());
                }
                changed = true;
            }
            if (changed) {
                rec.revision++;
                if (!rec.isOpen()) {
                    rec.carrierBookedUnits = 0;
                    rec.escrowCoins = 0;
                }
                setDirty();
            }
        }
        return released;
    }

    /**
     * Single-owner atomic delivery settlement enforcing nonce idempotency, revision checks, partial-share
     * offers, autonomous carrier dispatch shrinking, and write-ahead {@link PendingTransferJournal}.
     */
    public synchronized CommitResult commitPlayerDelivery(
            String orderId,
            UUID playerUuid,
            String clientActionNonce,
            int offeredUnits,
            int expectedRevision,
            long currentBusinessDay,
            long currentTick,
            String makerId,
            String courierId,
            String payeeId,
            String receiverId,
            boolean honorExpiredOrClosedReservedShareCheck,
            @Nullable CompoundTag withdrawnItemsSnapshot) {

        return commitPlayerDelivery(orderId, playerUuid, clientActionNonce, offeredUnits, expectedRevision,
                currentBusinessDay, currentTick, makerId, courierId, payeeId, receiverId,
                honorExpiredOrClosedReservedShareCheck, withdrawnItemsSnapshot, () -> {}, coins -> {});
    }

    synchronized CommitResult commitPlayerDelivery(
            String orderId,
            UUID playerUuid,
            String clientActionNonce,
            int offeredUnits,
            int expectedRevision,
            long currentBusinessDay,
            long currentTick,
            String makerId,
            String courierId,
            String payeeId,
            String receiverId,
            boolean honorExpiredOrClosedReservedShareCheck,
            @Nullable CompoundTag withdrawnItemsSnapshot,
            Runnable withdraw, java.util.function.LongConsumer payout) {

        String nonceKey = playerUuid + "|" + (clientActionNonce == null ? "" : clientActionNonce);
        if (clientActionNonce != null && !clientActionNonce.isBlank()) {
            String existingEventId = nonceToEventId.get(nonceKey);
            if (existingEventId != null) {
                blockedDuplicateSettlements++;
                DeliverySettledReceipt prev = receiptsByEventId.get(existingEventId);
                OrderRecord rec = orders.get(orderId);
                return new CommitResult(true, true, false, false, false,
                        rec == null ? 0 : rec.uncoveredDemand(),
                        rec == null ? 0 : rec.revision(),
                        prev == null ? 0L : prev.amountPaid(),
                        "duplicate_nonce_replay", prev);
            }
        }

        OrderRecord rec = orders.get(orderId);
        if (rec == null) {
            return new CommitResult(false, false, false, false, true, 0, 0, 0L, "order_missing", null);
        }

        ReservedShare playerShare = rec.reservedShares.get(playerUuid);
        boolean hasValidReservedShare = playerShare != null && (playerShare.expiresTick() <= 0L || currentTick < playerShare.expiresTick());

        // Stale UI / board revision check (§16) — unless player explicitly holds an active reserved share matched to it
        if (expectedRevision > 0 && rec.revision() != expectedRevision && !(hasValidReservedShare && playerShare.revisionAtBooking() == expectedRevision)) {
            return new CommitResult(false, false, false, true, !rec.isOpen(),
                    rec.availableForPlayer(playerUuid), rec.revision(), 0L, "revision_conflict", lastReceiptFor(rec));
        }

        // "The Late Arrival" (§07): closed/filled order refuses unreserved hand-in cleanly without taking items.
        if ((!rec.isOpen() || rec.uncoveredDemand() <= 0) && !hasValidReservedShare) {
            return new CommitResult(false, false, false, false, true,
                    0, rec.revision(), 0L, "solved_elsewhere", lastReceiptFor(rec));
        }

        int allowedUnits = hasValidReservedShare
                ? Math.max(playerShare.units(), playerShare.units() + rec.unreservedAvailableUnits())
                : rec.unreservedAvailableUnits();
        if (allowedUnits <= 0 && hasValidReservedShare && honorExpiredOrClosedReservedShareCheck) {
            allowedUnits = playerShare.units();
        }
        if (offeredUnits <= 0) {
            return new CommitResult(false, false, false, false, false, allowedUnits, rec.revision(), 0L, "zero_units", null);
        }
        if (offeredUnits > allowedUnits) {
            // Two players offering against smaller open quantity: return explicit PARTIAL_SHARE_OFFER without taking items.
            return new CommitResult(false, false, true, false, false, allowedUnits, rec.revision(), 0L,
                    "partial_share_offer", null);
        }

        long rate = hasValidReservedShare ? playerShare.unitPrice() : rec.unitPayoutDirect();
        long owedCoins = (long) offeredUnits * rate;

        // Two-phase PendingTransferJournal before mutating order/escrow balances
        UUID journalId = UUID.randomUUID();
        PendingTransferJournal journal = new PendingTransferJournal(
                journalId, orderId, playerUuid,
                clientActionNonce == null ? "" : clientActionNonce,
                makerId == null || makerId.isBlank() ? playerUuid.toString() : makerId,
                courierId == null || courierId.isBlank() ? playerUuid.toString() : courierId,
                payeeId == null || payeeId.isBlank() ? playerUuid.toString() : payeeId,
                receiverId == null ? "" : receiverId,
                offeredUnits,
                owedCoins,
                withdrawnItemsSnapshot == null ? new CompoundTag() : withdrawnItemsSnapshot.copy(),
                PendingTransferJournal.Phase.ITEMS_WITHDRAWN,
                currentTick);
        pendingTransfers.put(journalId, journal.withPhase(PendingTransferJournal.Phase.PREPARED));
        setDirty();
        withdraw.run();
        pendingTransfers.put(journalId, journal);

        rec.physicalStock += offeredUnits;
        rec.uncoveredDemand = Math.max(0, rec.uncoveredDemand - offeredUnits);
        rec.escrowCoins = Math.max(0L, rec.escrowCoins - owedCoins);
        if (rec.carrierBookedUnits > 0) {
            // Shrink autonomous carrier's morning dispatch to match remaining uncovered need (§03).
            rec.carrierBookedUnits = Math.min(rec.carrierBookedUnits, rec.uncoveredDemand);
        }
        if (playerShare != null) {
            int left = playerShare.units() - offeredUnits;
            if (left <= 0) {
                rec.reservedShares.remove(playerUuid);
            } else {
                rec.reservedShares.put(playerUuid, new ReservedShare(
                        playerUuid, left, playerShare.unitPrice(), playerShare.expiresTick(),
                        rec.revision() + 1, playerShare.bindingGuaranteed()));
            }
        }
        if (rec.uncoveredDemand == 0) {
            rec.open = false;
            if (rec.solvedElsewhereBy.isEmpty()) {
                rec.solvedElsewhereBy = journal.payeeId();
                rec.solvedElsewhereDay = currentBusinessDay;
            }
        }
        rec.revision++;

        DeliverySettledReceipt receipt = emitReceipt(
                rec,
                currentBusinessDay,
                playerUuid.toString(),
                journal.makerId(),
                journal.courierId(),
                journal.payeeId(),
                journal.receiverId(),
                offeredUnits,
                owedCoins);

        if (clientActionNonce != null && !clientActionNonce.isBlank()) {
            recordNonce(nonceKey, receipt.eventId());
        }
        pendingTransfers.put(journalId, journal.withPhase(PendingTransferJournal.Phase.PAYOUT_DUE));
        payout.accept(owedCoins);
        pendingTransfers.remove(journalId);
        setDirty();

        return new CommitResult(true, false, false, false, false,
                rec.uncoveredDemand(), rec.revision(), owedCoins, "committed", receipt);
    }

    /**
     * Autonomous NPC carrier settlement (Six-Loaf Test §05 / §16).
     * Delivered units settle immediately; missing units remain in recoverable escrow until returned or written off.
     */
    public synchronized CarrierSettlementResult settleAutonomousCarrierDelivery(
            String orderId,
            String sourceSettlementActorId,
            String carrierActorId,
            String receiverId,
            int dispatchedUnits,
            int deliveredUnits,
            long currentBusinessDay,
            @Nullable ActiveTripRecord tripRecord) {
        OrderRecord rec = orders.get(orderId);
        if (rec == null || dispatchedUnits <= 0) {
            return new CarrierSettlementResult(false, 0, 0, 0L, 0L, 0L, null);
        }
        int actualDelivered = Math.max(0, Math.min(dispatchedUnits, deliveredUnits));
        int missing = Math.max(0, dispatchedUnits - actualDelivered);
        long sourcePay = (long) actualDelivered * rec.sourceSettlementShare();
        long carrierPay = (long) actualDelivered * rec.carrierShare();
        long totalPaid = sourcePay + carrierPay;
        long recoverableEscrow = (long) missing * (rec.sourceSettlementShare() + rec.carrierShare());

        rec.physicalStock += actualDelivered;
        rec.uncoveredDemand = Math.max(0, rec.uncoveredDemand - actualDelivered);
        rec.carrierBookedUnits = Math.max(0, rec.carrierBookedUnits - actualDelivered);
        rec.escrowCoins = Math.max(recoverableEscrow, rec.escrowCoins - totalPaid);
        if (rec.uncoveredDemand == 0 && missing == 0) {
            rec.open = false;
        }
        if (missing == 0 && rec.uncoveredDemand == 0) {
            rec.solvedElsewhereBy = carrierActorId;
            rec.solvedElsewhereDay = currentBusinessDay;
        }
        rec.revision++;

        if (tripRecord != null && missing > 0) {
            tripRecord.recordDisruption(missing, recoverableEscrow, tripRecord.currentPos());
        } else if (tripRecord != null) {
            tripRecord.markArrived(actualDelivered, currentBusinessDay * 24000L);
        }

        DeliverySettledReceipt receipt = emitReceipt(
                rec,
                currentBusinessDay,
                carrierActorId,
                sourceSettlementActorId,
                carrierActorId,
                carrierActorId,
                receiverId,
                actualDelivered,
                totalPaid);
        setDirty();
        return new CarrierSettlementResult(true, actualDelivered, missing, sourcePay, carrierPay, recoverableEscrow, receipt);
    }

    /**
     * Recovers missing transit cargo strictly ONCE against the recoverable escrow of {@code tripRecord}.
     * Subsequent attempts or rediscovery after write-off are refused cleanly without reviving settled claims.
     */
    public synchronized CommitResult recoverMissingCargo(
            String orderId,
            ActiveTripRecord tripRecord,
            UUID recovererPlayerUuid,
            String nonce,
            boolean drawOnUncollectedCarriageFee,
            long currentBusinessDay,
            long currentTick) {
        if (tripRecord == null || tripRecord.recoveryPaidOnce() || tripRecord.lossWrittenOff() || tripRecord.missingUnits() <= 0) {
            blockedDuplicateSettlements++;
            return new CommitResult(false, false, false, false, true, 0, 0, 0L, "recovery_claim_already_closed", null);
        }
        OrderRecord rec = orders.get(orderId);
        if (rec == null) {
            return new CommitResult(false, false, false, false, true, 0, 0, 0L, "order_missing", null);
        }
        int units = tripRecord.missingUnits();
        long carriageComponent = drawOnUncollectedCarriageFee ? (long) units * rec.carrierShare() : 0L;
        long settlementComponent = (long) units * rec.sourceSettlementShare();
        long payout = settlementComponent + carriageComponent;
        if (payout <= 0L) {
            payout = (long) units * rec.unitPayoutDirect();
        }
        if (!tripRecord.markRecoveryPaidOnce()) {
            blockedDuplicateSettlements++;
            return new CommitResult(false, false, false, false, true, 0, rec.revision(), 0L, "recovery_claim_already_closed", null);
        }
        rec.physicalStock += units;
        rec.uncoveredDemand = Math.max(0, rec.uncoveredDemand - units);
        rec.carrierBookedUnits = Math.max(0, rec.carrierBookedUnits - units);
        rec.escrowCoins = Math.max(0L, rec.escrowCoins - payout);
        if (rec.uncoveredDemand == 0) {
            rec.open = false;
        }
        rec.revision++;

        DeliverySettledReceipt receipt = emitReceipt(
                rec,
                currentBusinessDay,
                recovererPlayerUuid.toString(),
                tripRecord.originSettlementId(),
                recovererPlayerUuid.toString(),
                recovererPlayerUuid.toString(),
                rec.primaryReceiverId() != null ? rec.primaryReceiverId().toString() : "",
                units,
                payout);
        if (nonce != null && !nonce.isBlank()) {
            recordNonce(recovererPlayerUuid + "|" + nonce, receipt.eventId());
        }
        setDirty();
        return new CommitResult(true, false, false, false, false,
                rec.uncoveredDemand(), rec.revision(), payout, "cargo_recovered", receipt);
    }

    /** Confirms unrecovered cargo loss written off: records loss liability, retires claim, and caps replacement at missingUnits. */
    public synchronized int confirmTransitLossWrittenOff(String orderId, ActiveTripRecord tripRecord, long currentBusinessDay) {
        OrderRecord rec = orders.get(orderId);
        if (rec == null || tripRecord == null || tripRecord.lossWrittenOff() || tripRecord.missingUnits() <= 0) {
            return 0;
        }
        int missing = tripRecord.missingUnits();
        long lossCoins = (long) missing * (rec.sourceSettlementShare() + rec.carrierShare());
        rec.contractualLossLiability += lossCoins;
        rec.carrierBookedUnits = Math.max(0, rec.carrierBookedUnits - missing);
        tripRecord.markLossWrittenOff();
        int reopenCap = Math.min(missing, Math.max(0, rec.restoreTarget() - rec.physicalStock()));
        rec.uncoveredDemand = Math.max(rec.uncoveredDemand, reopenCap);
        rec.open = reopenCap > 0;
        rec.revision++;
        setDirty();
        return reopenCap;
    }

    /** Syncs quantities from external EconomyMarketContract SPI when installed, falling back gracefully when absent. */
    public synchronized MarketQuantities effectiveQuantities(MinecraftServer server,
                                                             SettlementIdentityRef settlement,
                                                             ResourceLocation commodityId,
                                                             @Nullable String orderId) {
        if (server != null && settlement != null && commodityId != null) {
            for (EconomyMarketContract contract : IntegrationContracts.marketContracts()) {
                Optional<MarketQuantities> read = contract.readQuantities(server, settlement, commodityId);
                if (read.isPresent()) {
                    return read.get();
                }
            }
        }
        OrderRecord rec = orderId == null ? null : orders.get(orderId);
        return rec != null ? rec.toMarketQuantities() : MarketQuantities.EMPTY;
    }

    public synchronized boolean isDynamicPricingActive() {
        for (EconomyMarketContract contract : IntegrationContracts.marketContracts()) {
            if (contract.isDynamicPricingEnabled()) {
                return true;
            }
        }
        return false;
    }

    public synchronized void recordPendingTransfer(PendingTransferJournal entry) {
        if (entry != null) {
            pendingTransfers.put(entry.journalId(), entry);
            setDirty();
        }
    }

    synchronized boolean hasCommittedNonce(PendingTransferJournal transfer) {
        return !transfer.clientActionNonce().isBlank()
                && nonceToEventId.containsKey(transfer.playerUuid() + "|" + transfer.clientActionNonce());
    }

    public synchronized List<PendingTransferJournal> pendingTransfers() {
        return List.copyOf(pendingTransfers.values());
    }

    /**
     * Crash recovery run on server startup: completes coin disbursement or rolls back unsettled
     * item withdrawals before reopening any order shares.
     */
    public synchronized int recoverPendingTransfers(@Nullable MinecraftServer server,
                                                    java.util.function.Function<PendingTransferJournal, Boolean> payoutOrRefundHandler) {
        if (pendingTransfers.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (UUID id : new ArrayList<>(pendingTransfers.keySet())) {
            PendingTransferJournal entry = pendingTransfers.get(id);
            if (entry == null) continue;
            if (entry.phase() == PendingTransferJournal.Phase.COINS_PAID || entry.phase() == PendingTransferJournal.Phase.REFUNDED) {
                pendingTransfers.remove(id);
                recovered++;
                continue;
            }
            boolean handled = payoutOrRefundHandler != null && Boolean.TRUE.equals(payoutOrRefundHandler.apply(entry));
            if (handled) {
                pendingTransfers.remove(id);
                recovered++;
            }
        }
        if (recovered > 0) {
            setDirty();
        }
        return recovered;
    }

    public synchronized List<DeliverySettledReceipt> receiptsForOrder(String orderId) {
        List<DeliverySettledReceipt> out = new ArrayList<>();
        for (DeliverySettledReceipt r : receipts) {
            if (r.orderId().equals(orderId)) out.add(r);
        }
        return out;
    }

    public synchronized Optional<DeliverySettledReceipt> receiptByEventId(String eventId) {
        return Optional.ofNullable(receiptsByEventId.get(eventId));
    }

    public enum ReceiptPageStatus {
        OK,
        GAP
    }

    /**
     * Explicit paged receipt result so consumers can distinguish "caught up" from an evicted cursor
     * past {@link #MAX_RECEIPTS} without triggering implicit replay (LOW-02 / T3.4).
     */
    public record ReceiptPage(
            ReceiptPageStatus status,
            @Nullable String oldestId,
            @Nullable String newestId,
            List<DeliverySettledReceipt> rows,
            String diagnostic) {

        public boolean hasGap() {
            return status == ReceiptPageStatus.GAP;
        }
    }

    private final Map<String, String> lastCursorGaps = new LinkedHashMap<>();

    public synchronized ReceiptPage readReceiptPage(String consumerId, int limit) {
        String oldestId = receipts.isEmpty() ? null : receipts.get(0).eventId();
        String newestId = receipts.isEmpty() ? null : receipts.get(receipts.size() - 1).eventId();
        String cursor = consumerId == null ? "" : consumerCursors.getOrDefault(consumerId, "");
        int pageCap = Math.max(1, limit);

        if (cursor.isEmpty()) {
            if (consumerId != null) {
                lastCursorGaps.remove(consumerId);
            }
            List<DeliverySettledReceipt> out = new ArrayList<>(Math.min(pageCap, receipts.size()));
            for (int i = 0; i < receipts.size() && out.size() < pageCap; i++) {
                out.add(receipts.get(i));
            }
            return new ReceiptPage(ReceiptPageStatus.OK, oldestId, newestId, Collections.unmodifiableList(out), "");
        }

        int cursorIdx = indexOfReceipt(cursor);
        if (cursorIdx < 0) {
            String diag = "Receipt cursor '" + cursor + "' for consumer '" + consumerId
                    + "' was evicted or is unknown (retained range: "
                    + (oldestId == null ? "<empty>" : oldestId + ".." + newestId)
                    + "); explicit baseline resync required.";
            if (consumerId != null) {
                String prev = lastCursorGaps.put(consumerId, diag);
                if (!diag.equals(prev)) {
                    dev.otectus.mcaquests.McaQuests.LOGGER.warn("[MCA: Quests] {}", diag);
                }
            }
            return new ReceiptPage(ReceiptPageStatus.GAP, oldestId, newestId, List.of(), diag);
        }

        if (consumerId != null) {
            lastCursorGaps.remove(consumerId);
        }
        List<DeliverySettledReceipt> out = new ArrayList<>(Math.min(pageCap, Math.max(0, receipts.size() - cursorIdx - 1)));
        for (int i = cursorIdx + 1; i < receipts.size() && out.size() < pageCap; i++) {
            out.add(receipts.get(i));
        }
        return new ReceiptPage(ReceiptPageStatus.OK, oldestId, newestId, Collections.unmodifiableList(out), "");
    }

    /**
     * Legacy incremental reader. Delegates to {@link #readReceiptPage(String, int)} and surfaces
     * evicted-cursor gaps through {@link #lastCursorGap(String)} and a single warning log instead
     * of replaying or silently stalling (LOW-02).
     */
    public synchronized List<DeliverySettledReceipt> readReceiptsSince(String consumerId, int limit) {
        return new ArrayList<>(readReceiptPage(consumerId, limit).rows());
    }

    public synchronized Optional<String> lastCursorGap(String consumerId) {
        return consumerId == null ? Optional.empty() : Optional.ofNullable(lastCursorGaps.get(consumerId));
    }

    /**
     * Advances a consumer cursor strictly forward to a known retained receipt ID. Rejects unknown
     * IDs, evicted cursors awaiting resync, and backwards positions (LOW-02).
     */
    public synchronized boolean tryAdvanceConsumerCursor(String consumerId, String lastProcessedEventId) {
        if (consumerId == null || consumerId.isBlank()
                || lastProcessedEventId == null || lastProcessedEventId.isBlank()) {
            return false;
        }
        int targetIdx = indexOfReceipt(lastProcessedEventId);
        if (targetIdx < 0) {
            return false;
        }
        String current = consumerCursors.getOrDefault(consumerId, "");
        if (!current.isEmpty()) {
            int currentIdx = indexOfReceipt(current);
            if (currentIdx < 0) {
                return false;
            }
            if (targetIdx < currentIdx) {
                return false;
            }
        }
        consumerCursors.put(consumerId, lastProcessedEventId);
        lastCursorGaps.remove(consumerId);
        setDirty();
        return true;
    }

    /**
     * Recovers a consumer cursor after a {@link ReceiptPageStatus#GAP} once the consumer confirms
     * its reconciled baseline ({@code null}/blank resets to start of retained window; otherwise must
     * match a retained receipt ID).
     */
    public synchronized boolean acknowledgeResyncedCursor(String consumerId, @Nullable String baselineEventId) {
        if (consumerId == null || consumerId.isBlank()) {
            return false;
        }
        if (baselineEventId == null || baselineEventId.isBlank()) {
            consumerCursors.remove(consumerId);
            lastCursorGaps.remove(consumerId);
            setDirty();
            return true;
        }
        if (indexOfReceipt(baselineEventId) < 0) {
            return false;
        }
        consumerCursors.put(consumerId, baselineEventId);
        lastCursorGaps.remove(consumerId);
        setDirty();
        return true;
    }

    public synchronized void advanceConsumerCursor(String consumerId, String lastProcessedEventId) {
        tryAdvanceConsumerCursor(consumerId, lastProcessedEventId);
    }

    private int indexOfReceipt(String eventId) {
        if (eventId == null || eventId.isEmpty() || !receiptsByEventId.containsKey(eventId)) {
            return -1;
        }
        for (int i = 0; i < receipts.size(); i++) {
            if (receipts.get(i).eventId().equals(eventId)) {
                return i;
            }
        }
        return -1;
    }

    public synchronized String consumerCursor(String consumerId) {
        return consumerCursors.getOrDefault(consumerId, "");
    }

    public synchronized void recordBreadcrumb(LocationBreadcrumbRecord breadcrumb) {
        if (breadcrumb != null) {
            breadcrumbs.put(breadcrumb.breadcrumbKey(), breadcrumb);
            setDirty();
        }
    }

    public synchronized List<LocationBreadcrumbRecord> breadcrumbsAtStop(String stopSettlementId) {
        List<LocationBreadcrumbRecord> out = new ArrayList<>();
        for (LocationBreadcrumbRecord b : breadcrumbs.values()) {
            if (b.stopSettlementId().equals(stopSettlementId)) {
                out.add(b);
            }
        }
        return out;
    }

    public synchronized int blockedDuplicateSettlements() {
        return blockedDuplicateSettlements;
    }

    private DeliverySettledReceipt emitReceipt(OrderRecord rec, long businessDay, String actorId,
                                               String makerId, String courierId, String payeeId,
                                               String receiverId, int quantity, long amountPaid) {
        String eventId = String.format(Locale.ROOT, "delivery-%04d", receiptSequence++);
        DeliverySettledReceipt receipt = new DeliverySettledReceipt(
                DeliverySettledReceipt.CURRENT_SCHEMA,
                eventId,
                DeliverySettledReceipt.KIND_DELIVERY_SETTLED,
                rec.causeId(),
                rec.orderId(),
                rec.revision(),
                rec.settlementId(),
                businessDay,
                actorId,
                makerId,
                courierId,
                payeeId,
                receiverId,
                quantity,
                rec.unitName(),
                amountPaid,
                rec.physicalStock(),
                rec.uncoveredDemand(),
                "participants",
                quantity,
                rec.uncoveredDemand());
        rec.lastReceiptEventId = eventId;
        receipts.add(receipt);
        receiptsByEventId.put(eventId, receipt);
        while (receipts.size() > MAX_RECEIPTS) {
            DeliverySettledReceipt evicted = receipts.remove(0);
            receiptsByEventId.remove(evicted.eventId());
        }
        return receipt;
    }

    @Nullable
    private DeliverySettledReceipt lastReceiptFor(OrderRecord rec) {
        if (rec.lastReceiptEventId != null && receiptsByEventId.containsKey(rec.lastReceiptEventId)) {
            return receiptsByEventId.get(rec.lastReceiptEventId);
        }
        for (int i = receipts.size() - 1; i >= 0; i--) {
            if (receipts.get(i).orderId().equals(rec.orderId())) {
                return receipts.get(i);
            }
        }
        return null;
    }

    private void recordNonce(String nonceKey, String eventId) {
        nonceToEventId.put(nonceKey, eventId);
        while (nonceToEventId.size() > MAX_NONCE_HISTORY) {
            var it = nonceToEventId.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        tag.putInt("receipt_seq", receiptSequence);
        tag.putInt("blocked_dupes", blockedDuplicateSettlements);

        ListTag orderList = new ListTag();
        orders.values().forEach(o -> orderList.add(o.save()));
        tag.put("orders", orderList);

        ListTag pendingList = new ListTag();
        pendingTransfers.values().forEach(p -> pendingList.add(p.save()));
        tag.put("pending_transfers", pendingList);

        ListTag receiptList = new ListTag();
        receipts.forEach(r -> receiptList.add(r.save()));
        tag.put("receipts", receiptList);

        CompoundTag nonces = new CompoundTag();
        nonceToEventId.forEach(nonces::putString);
        tag.put("nonces", nonces);

        CompoundTag cursors = new CompoundTag();
        consumerCursors.forEach(cursors::putString);
        tag.put("cursors", cursors);

        CompoundTag mit = new CompoundTag();
        mitigatedCausesBySettlement.forEach((k, set) -> {
            ListTag l = new ListTag();
            set.forEach(s -> l.add(StringTag.valueOf(s)));
            mit.put(k, l);
        });
        tag.put("mitigated", mit);

        CompoundTag cds = new CompoundTag();
        cooldownUntilBusinessDay.forEach(cds::putLong);
        tag.put("cooldowns", cds);

        ListTag crumbs = new ListTag();
        breadcrumbs.values().forEach(b -> crumbs.add(b.save()));
        tag.put("breadcrumbs", crumbs);
        return tag;
    }

    public static OrderSettlementLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static OrderSettlementLedger load(CompoundTag tag) {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        ledger.receiptSequence = Math.max(1, tag.contains("receipt_seq", Tag.TAG_INT) ? tag.getInt("receipt_seq") : 1);
        ledger.blockedDuplicateSettlements = Math.max(0, tag.getInt("blocked_dupes"));

        ListTag orderList = tag.getList("orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < orderList.size(); i++) {
            OrderRecord rec = OrderRecord.load(orderList.getCompound(i));
            if (rec != null) {
                ledger.orders.put(rec.orderId(), rec);
                if (!rec.causeId().isEmpty()) {
                    ledger.causeToOrderId.put(rec.causeId(), rec.orderId());
                }
            }
        }
        ListTag pendingList = tag.getList("pending_transfers", Tag.TAG_COMPOUND);
        for (int i = 0; i < pendingList.size(); i++) {
            PendingTransferJournal pt = PendingTransferJournal.load(pendingList.getCompound(i));
            if (pt != null) ledger.pendingTransfers.put(pt.journalId(), pt);
        }
        ListTag receiptList = tag.getList("receipts", Tag.TAG_COMPOUND);
        for (int i = 0; i < receiptList.size(); i++) {
            DeliverySettledReceipt r = DeliverySettledReceipt.load(receiptList.getCompound(i));
            if (r != null) {
                ledger.receipts.add(r);
                ledger.receiptsByEventId.put(r.eventId(), r);
            }
        }
        CompoundTag nonces = tag.getCompound("nonces");
        for (String k : nonces.getAllKeys()) ledger.nonceToEventId.put(k, nonces.getString(k));
        CompoundTag cursors = tag.getCompound("cursors");
        for (String k : cursors.getAllKeys()) ledger.consumerCursors.put(k, cursors.getString(k));
        CompoundTag mit = tag.getCompound("mitigated");
        for (String k : mit.getAllKeys()) {
            ListTag l = mit.getList(k, Tag.TAG_STRING);
            Set<String> set = new LinkedHashSet<>();
            for (int i = 0; i < l.size(); i++) set.add(l.getString(i));
            ledger.mitigatedCausesBySettlement.put(k, set);
        }
        CompoundTag cds = tag.getCompound("cooldowns");
        for (String k : cds.getAllKeys()) ledger.cooldownUntilBusinessDay.put(k, cds.getLong(k));
        ListTag crumbs = tag.getList("breadcrumbs", Tag.TAG_COMPOUND);
        for (int i = 0; i < crumbs.size(); i++) {
            LocationBreadcrumbRecord b = LocationBreadcrumbRecord.load(crumbs.getCompound(i));
            if (b != null) ledger.breadcrumbs.put(b.breadcrumbKey(), b);
        }
        return ledger;
    }
}
