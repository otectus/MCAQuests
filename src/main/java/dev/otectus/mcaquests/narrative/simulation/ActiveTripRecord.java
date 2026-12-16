package dev.otectus.mcaquests.narrative.simulation;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Compact LOD 1 trip state for involved-but-distant carriers and deliveries (Runecraft §17).
 * Transitions cleanly to LOD 0 when observed by any player without duplicating entities or rerolling settled cargo losses.
 */
public final class ActiveTripRecord {

    public enum Stage {
        BOOKED("booked"),
        EN_ROUTE("en_route"),
        DISRUPTED("disrupted"),
        ARRIVED("arrived"),
        CANCELLED("cancelled");

        private final String serializedName;

        Stage(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static Stage byName(String raw) {
            for (Stage s : values()) {
                if (s.serializedName.equalsIgnoreCase(raw)) {
                    return s;
                }
            }
            return BOOKED;
        }
    }

    private final UUID tripId;
    private final String orderId;
    private final String carrierId;
    private final String carrierName;
    private final ResourceLocation dimension;
    private final String originSettlementId;
    private final String destinationSettlementId;
    private BlockPos currentPos;
    private final BlockPos destinationPos;
    private int bookedUnits;
    private int deliveredUnits;
    private int missingUnits;
    private long unitRate;
    private long departureTick;
    private long expectedArrivalTick;
    private long nextDecisionTick;
    private Stage stage;
    private boolean outcomeSettled;
    private boolean physicallyInstantiated;
    private final Set<UUID> observers = new LinkedHashSet<>();
    private long lossEscrowCoins;
    private boolean recoveryPaidOnce;
    private boolean lossWrittenOff;

    public ActiveTripRecord(UUID tripId,
                            String orderId,
                            String carrierId,
                            String carrierName,
                            ResourceLocation dimension,
                            String originSettlementId,
                            String destinationSettlementId,
                            BlockPos currentPos,
                            BlockPos destinationPos,
                            int bookedUnits,
                            long unitRate,
                            long departureTick,
                            long expectedArrivalTick) {
        this.tripId = tripId;
        this.orderId = orderId == null ? "" : orderId;
        this.carrierId = carrierId == null ? "" : carrierId;
        this.carrierName = carrierName == null ? "Carrier" : carrierName;
        this.dimension = dimension == null ? ResourceLocation.withDefaultNamespace("overworld") : dimension;
        this.originSettlementId = originSettlementId == null ? "" : originSettlementId;
        this.destinationSettlementId = destinationSettlementId == null ? "" : destinationSettlementId;
        this.currentPos = currentPos == null ? BlockPos.ZERO : currentPos;
        this.destinationPos = destinationPos == null ? BlockPos.ZERO : destinationPos;
        this.bookedUnits = Math.max(0, bookedUnits);
        this.unitRate = Math.max(0L, unitRate);
        this.departureTick = departureTick;
        this.expectedArrivalTick = Math.max(departureTick, expectedArrivalTick);
        this.nextDecisionTick = departureTick;
        this.stage = Stage.BOOKED;
    }

    public UUID tripId() { return tripId; }
    public String orderId() { return orderId; }
    public String carrierId() { return carrierId; }
    public String carrierName() { return carrierName; }
    public ResourceLocation dimension() { return dimension; }
    public String originSettlementId() { return originSettlementId; }
    public String destinationSettlementId() { return destinationSettlementId; }
    public BlockPos currentPos() { return currentPos; }
    public BlockPos destinationPos() { return destinationPos; }
    public int bookedUnits() { return bookedUnits; }
    public int deliveredUnits() { return deliveredUnits; }
    public int missingUnits() { return missingUnits; }
    public long unitRate() { return unitRate; }
    public long departureTick() { return departureTick; }
    public long expectedArrivalTick() { return expectedArrivalTick; }
    public long nextDecisionTick() { return nextDecisionTick; }
    public Stage stage() { return stage; }
    public boolean outcomeSettled() { return outcomeSettled; }
    public boolean physicallyInstantiated() { return physicallyInstantiated; }
    public Set<UUID> observers() { return Set.copyOf(observers); }
    public long lossEscrowCoins() { return lossEscrowCoins; }
    public boolean recoveryPaidOnce() { return recoveryPaidOnce; }
    public boolean lossWrittenOff() { return lossWrittenOff; }

    public int currentLod() {
        if (!observers.isEmpty() || physicallyInstantiated) {
            return 0;
        }
        return 1;
    }

    public boolean isLive() {
        return stage != Stage.ARRIVED && stage != Stage.CANCELLED;
    }

    public void addObserver(UUID playerId) {
        if (playerId != null) {
            observers.add(playerId);
            physicallyInstantiated = true;
        }
    }

    public void removeObserver(UUID playerId) {
        if (playerId != null) {
            observers.remove(playerId);
            if (observers.isEmpty()) {
                physicallyInstantiated = false;
            }
        }
    }

    public void shrinkBookedUnits(int newRemainingNeed) {
        if (stage == Stage.BOOKED && !outcomeSettled) {
            this.bookedUnits = Math.max(0, Math.min(this.bookedUnits, newRemainingNeed));
            if (this.bookedUnits == 0) {
                this.stage = Stage.CANCELLED;
            }
        }
    }

    public void setCurrentPos(BlockPos pos) {
        if (pos != null) {
            this.currentPos = pos;
        }
    }

    public void recordDisruption(int missing, long escrowCoins, BlockPos incidentPos) {
        if (outcomeSettled) {
            return; // Never reroll an already settled cargo loss!
        }
        this.missingUnits = Math.max(0, Math.min(bookedUnits, missing));
        this.deliveredUnits = Math.max(0, bookedUnits - this.missingUnits);
        this.lossEscrowCoins = Math.max(0L, escrowCoins);
        if (incidentPos != null) {
            this.currentPos = incidentPos;
        }
        this.stage = this.missingUnits > 0 ? Stage.DISRUPTED : Stage.EN_ROUTE;
        this.outcomeSettled = true;
    }

    /** A deferred counter sale never removes declined units from the origin. */
    public void closeCounterSale(int sold, long nowTick) {
        if (outcomeSettled) return;
        bookedUnits = Math.max(0, Math.min(bookedUnits, sold));
        markArrived(bookedUnits, nowTick);
    }

    public void markArrived(int delivered, long nowTick) {
        this.deliveredUnits = Math.max(0, Math.min(bookedUnits, delivered));
        this.missingUnits = Math.max(0, bookedUnits - this.deliveredUnits);
        this.currentPos = this.destinationPos;
        this.stage = Stage.ARRIVED;
        this.nextDecisionTick = nowTick;
        this.outcomeSettled = true;
    }

    public void markEnRoute(long nextCheckTick) {
        if (this.stage == Stage.BOOKED) {
            this.stage = Stage.EN_ROUTE;
        }
        this.nextDecisionTick = Math.max(nextCheckTick, this.departureTick);
    }

    public boolean markRecoveryPaidOnce() {
        if (recoveryPaidOnce || lossWrittenOff || missingUnits <= 0) {
            return false;
        }
        recoveryPaidOnce = true;
        deliveredUnits += missingUnits;
        missingUnits = 0;
        lossEscrowCoins = 0L;
        return true;
    }

    public void markLossWrittenOff() {
        this.lossWrittenOff = true;
        this.lossEscrowCoins = 0L;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("trip_id", tripId);
        tag.putString("order_id", orderId);
        tag.putString("carrier_id", carrierId);
        tag.putString("carrier_name", carrierName);
        tag.putString("dimension", dimension.toString());
        tag.putString("origin", originSettlementId);
        tag.putString("dest", destinationSettlementId);
        tag.putInt("cx", currentPos.getX());
        tag.putInt("cy", currentPos.getY());
        tag.putInt("cz", currentPos.getZ());
        tag.putInt("dx", destinationPos.getX());
        tag.putInt("dy", destinationPos.getY());
        tag.putInt("dz", destinationPos.getZ());
        tag.putInt("booked", bookedUnits);
        tag.putInt("delivered", deliveredUnits);
        tag.putInt("missing", missingUnits);
        tag.putLong("unit_rate", unitRate);
        tag.putLong("depart", departureTick);
        tag.putLong("arrival", expectedArrivalTick);
        tag.putLong("next_decision", nextDecisionTick);
        tag.putString("stage", stage.serializedName());
        tag.putBoolean("settled", outcomeSettled);
        tag.putBoolean("physical", physicallyInstantiated);
        tag.putLong("escrow", lossEscrowCoins);
        tag.putBoolean("recovery_paid", recoveryPaidOnce);
        tag.putBoolean("written_off", lossWrittenOff);
        if (!observers.isEmpty()) {
            ListTag obs = new ListTag();
            observers.forEach(u -> obs.add(StringTag.valueOf(u.toString())));
            tag.put("observers", obs);
        }
        return tag;
    }

    @Nullable
    public static ActiveTripRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("trip_id")) {
            return null;
        }
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        ActiveTripRecord record = new ActiveTripRecord(
                tag.getUUID("trip_id"),
                tag.getString("order_id"),
                tag.getString("carrier_id"),
                tag.getString("carrier_name"),
                dim,
                tag.getString("origin"),
                tag.getString("dest"),
                new BlockPos(tag.getInt("cx"), tag.getInt("cy"), tag.getInt("cz")),
                new BlockPos(tag.getInt("dx"), tag.getInt("dy"), tag.getInt("dz")),
                tag.getInt("booked"),
                tag.getLong("unit_rate"),
                tag.getLong("depart"),
                tag.getLong("arrival"));
        record.deliveredUnits = Math.max(0, tag.getInt("delivered"));
        record.missingUnits = Math.max(0, tag.getInt("missing"));
        record.nextDecisionTick = tag.getLong("next_decision");
        record.stage = Stage.byName(tag.getString("stage"));
        record.outcomeSettled = tag.getBoolean("settled");
        record.physicallyInstantiated = tag.getBoolean("physical");
        record.lossEscrowCoins = Math.max(0L, tag.getLong("escrow"));
        record.recoveryPaidOnce = tag.getBoolean("recovery_paid");
        record.lossWrittenOff = tag.getBoolean("written_off");
        ListTag obs = tag.getList("observers", Tag.TAG_STRING);
        for (int i = 0; i < obs.size(); i++) {
            try { record.observers.add(UUID.fromString(obs.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        return record;
    }
}
