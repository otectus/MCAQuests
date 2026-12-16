package dev.otectus.mcaquests.narrative.commerce;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * In-mod Shop Counter & Commercial Partnership prototype ({@code mcaquests_shop_counters}, Runecraft §10 — Commerce).
 *
 * <p>Enforces three strict anti-exploit / integrity invariants:
 * <ol>
 *   <li>Only items inside the explicitly bound stock container {@code (dimension, containerPos)} may
 *       be sold or drawn; arbitrary nearby chests are NEVER tapped.</li>
 *   <li>Clerks & partners draw only from buffered {@code cashReserve} up to {@code wageCap}; uncapped
 *       negative debt is rejected.</li>
 *   <li>Each shift appends an itemized {@link ShiftStatement} preserving sales, wages, net margin,
 *       and unpaid variance without fabricating ghost revenue.</li>
 * </ol>
 */
public final class ShopCounterService extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_shop_counters";
    public static final SavedData.Factory<ShopCounterService> FACTORY =
            new SavedData.Factory<>(ShopCounterService::new, ShopCounterService::load, null);
    private static final int MAX_STATEMENTS_PER_COUNTER = 24;

    public record ShiftStatement(
            long businessDay,
            int unitsSold,
            long grossRevenue,
            long wagePaid,
            long restockCost,
            long netOwnerMargin,
            boolean wageCappedOrDeferred) {

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putLong("day", businessDay);
            nbt.putInt("sold", unitsSold);
            nbt.putLong("gross", grossRevenue);
            nbt.putLong("wage", wagePaid);
            nbt.putLong("restock", restockCost);
            nbt.putLong("net", netOwnerMargin);
            nbt.putBoolean("capped", wageCappedOrDeferred);
            return nbt;
        }

        public static ShiftStatement load(CompoundTag nbt) {
            return new ShiftStatement(
                    nbt.getLong("day"),
                    nbt.getInt("sold"),
                    nbt.getLong("gross"),
                    nbt.getLong("wage"),
                    nbt.getLong("restock"),
                    nbt.getLong("net"),
                    nbt.getBoolean("capped"));
        }
    }

    public static final class ShopCounter {
        private final String counterId;
        private final UUID ownerId;
        private final String stockDimension;
        private BlockPos stockContainerPos;
        private final long wageCapPerShift;
        private long cashReserve;
        private int boundStockUnits;
        private final List<ShiftStatement> statements = new ArrayList<>();

        public ShopCounter(String counterId, UUID ownerId, String stockDimension,
                           BlockPos stockContainerPos, long wageCapPerShift,
                           long initialCashReserve, int initialStockUnits) {
            this.counterId = counterId;
            this.ownerId = ownerId;
            this.stockDimension = stockDimension;
            this.stockContainerPos = stockContainerPos.immutable();
            this.wageCapPerShift = Math.max(0L, wageCapPerShift);
            this.cashReserve = Math.max(0L, initialCashReserve);
            this.boundStockUnits = Math.max(0, initialStockUnits);
        }

        public String counterId() { return counterId; }
        public UUID ownerId() { return ownerId; }
        public String stockDimension() { return stockDimension; }
        public BlockPos stockContainerPos() { return stockContainerPos; }
        public long wageCapPerShift() { return wageCapPerShift; }
        public long cashReserve() { return cashReserve; }
        public int boundStockUnits() { return boundStockUnits; }
        public List<ShiftStatement> statements() { return Collections.unmodifiableList(statements); }

        public boolean isBoundContainer(ResourceLocation dim, BlockPos pos) {
            return dim != null && pos != null
                    && stockDimension.equals(dim.toString())
                    && stockContainerPos.equals(pos);
        }

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putString("id", counterId);
            nbt.putUUID("owner", ownerId);
            nbt.putString("dim", stockDimension);
            nbt.putInt("x", stockContainerPos.getX());
            nbt.putInt("y", stockContainerPos.getY());
            nbt.putInt("z", stockContainerPos.getZ());
            nbt.putLong("wage_cap", wageCapPerShift);
            nbt.putLong("cash", cashReserve);
            nbt.putInt("stock", boundStockUnits);
            ListTag list = new ListTag();
            for (ShiftStatement s : statements) list.add(s.save());
            nbt.put("statements", list);
            return nbt;
        }

        public static ShopCounter load(CompoundTag nbt) {
            ShopCounter sc = new ShopCounter(
                    nbt.getString("id"),
                    nbt.getUUID("owner"),
                    nbt.getString("dim"),
                    new BlockPos(nbt.getInt("x"), nbt.getInt("y"), nbt.getInt("z")),
                    nbt.getLong("wage_cap"),
                    nbt.getLong("cash"),
                    nbt.getInt("stock"));
            ListTag list = nbt.getList("statements", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) sc.statements.add(ShiftStatement.load(list.getCompound(i)));
            return sc;
        }
    }

    private final Map<String, ShopCounter> counters = new LinkedHashMap<>();

    public ShopCounterService() {
    }

    public static ShopCounterService get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized ShopCounter openCounter(String counterId, UUID ownerId, ResourceLocation dim,
                                                BlockPos boundContainer, long wageCap,
                                                long cashReserve, int stockUnits) {
        ShopCounter sc = new ShopCounter(counterId, ownerId, dim.toString(), boundContainer,
                wageCap, cashReserve, stockUnits);
        counters.put(counterId, sc);
        setDirty();
        return sc;
    }

    @Nullable
    public synchronized ShopCounter availableCounter(String prefix,
            dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine sim) {
        for (var counter : counters.values()) {
            if (counter.counterId.startsWith(prefix) && counter.boundStockUnits > 0
                    && !sim.hasShipment(counter.counterId)) return counter;
        }
        return null;
    }

    public synchronized int deposit(String counterId, UUID owner, ResourceLocation dim, BlockPos pos, int units) {
        if (units <= 0) return 0;
        var counter = counters.get(counterId);
        if (counter == null) counter = openCounter(counterId, owner, dim, pos, 0, 0, 0);
        if (!counter.ownerId.equals(owner) || !counter.stockDimension.equals(dim.toString())) return 0;
        // After withdrawing the entire consignment the owner can move to a replacement board.
        if (counter.boundStockUnits == 0) counter.stockContainerPos = pos.immutable();
        if (!counter.isBoundContainer(dim, pos)) return 0;
        int accepted = Math.min(units, Math.max(0, 64 - counter.boundStockUnits));
        counter.boundStockUnits += accepted;
        setDirty();
        return accepted;
    }

    public synchronized int collect(String counterId, UUID owner) {
        var counter = counters.get(counterId);
        if (counter == null || !counter.ownerId.equals(owner)) return 0;
        int coins = (int) Math.min(64L, counter.cashReserve);
        counter.cashReserve -= coins;
        setDirty();
        return coins;
    }

    public synchronized Optional<ShopCounter> counter(String counterId) {
        return Optional.ofNullable(counters.get(counterId));
    }

    /** Rejects attempts to draw stock from any container other than the counter's explicitly bound chest. */
    public synchronized int withdrawStockFromContainer(String counterId, ResourceLocation dim, BlockPos pos, int requested) {
        ShopCounter sc = counters.get(counterId);
        if (sc == null || requested <= 0 || !sc.isBoundContainer(dim, pos)) {
            return 0;
        }
        int taken = Math.min(requested, sc.boundStockUnits);
        sc.boundStockUnits -= taken;
        setDirty();
        return taken;
    }

    /** Settles one staffed shift: sells only bounded stock and caps wages at both cashReserve and wageCapPerShift. */
    public synchronized Optional<ShiftStatement> settleShift(
            String counterId, long businessDay, int buyerDemand, long unitPrice,
            long requestedWage, long restockSpend,
            @Nullable ResourceLocation sourceDim, @Nullable BlockPos sourceContainerPos) {
        ShopCounter sc = counters.get(counterId);
        if (sc == null) {
            return Optional.empty();
        }
        boolean validSource = sourceDim == null && sourceContainerPos == null
                ? true
                : sc.isBoundContainer(sourceDim, sourceContainerPos);
        int sold = validSource ? Math.min(Math.max(0, buyerDemand), sc.boundStockUnits) : 0;
        sc.boundStockUnits -= sold;
        long gross = sold * Math.max(0L, unitPrice);
        sc.cashReserve += gross;

        long cappedWage = Math.min(Math.max(0L, requestedWage), sc.wageCapPerShift);
        long payableWage = Math.min(cappedWage, sc.cashReserve);
        sc.cashReserve -= payableWage;

        long actualRestock = Math.min(Math.max(0L, restockSpend), sc.cashReserve);
        sc.cashReserve -= actualRestock;

        long netMargin = gross - payableWage - actualRestock;
        boolean wageCapped = payableWage < requestedWage;
        ShiftStatement statement = new ShiftStatement(
                businessDay, sold, gross, payableWage, actualRestock, netMargin, wageCapped);
        sc.statements.add(statement);
        while (sc.statements.size() > MAX_STATEMENTS_PER_COUNTER) {
            sc.statements.remove(0);
        }
        setDirty();
        return Optional.of(statement);
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (ShopCounter sc : counters.values()) list.add(sc.save());
        tag.put("counters", list);
        return tag;
    }

    public static ShopCounterService load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static ShopCounterService load(CompoundTag tag) {
        ShopCounterService svc = new ShopCounterService();
        ListTag list = tag.getList("counters", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ShopCounter sc = ShopCounter.load(list.getCompound(i));
            svc.counters.put(sc.counterId(), sc);
        }
        return svc;
    }
}
