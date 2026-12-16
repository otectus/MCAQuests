package dev.otectus.mcaquests.narrative.simulation;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 3-LOD regional route &amp; trip simulation engine (Runecraft §17).
 *
 * <ul>
 *   <li>LOD 0: active observed entities/carts pause background progression while any player observes them;</li>
 *   <li>LOD 1: compact {@link ActiveTripRecord} advances at departure/arrival/disruption ticks with ZERO chunk tickets;</li>
 *   <li>LOD 2: {@link RouteEdge} neighbor graph executes bounded O(deg) updates without O(N^2) settlement scans.</li>
 * </ul>
 */
public final class RegionalSimulationEngine extends SavedData {

    public static final String DATA_NAME = "mcaquests_regional_sim";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<RegionalSimulationEngine> FACTORY =
            new SavedData.Factory<>(RegionalSimulationEngine::new, RegionalSimulationEngine::load, null);
    private static final int MAX_FINISHED_TRIPS = 256;

    public record RouteEdge(String fromSettlement, String toSettlement, long baseTravelTicks, boolean verifiedByMap) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("from", fromSettlement);
            tag.putString("to", toSettlement);
            tag.putLong("ticks", baseTravelTicks);
            tag.putBoolean("verified", verifiedByMap);
            return tag;
        }

        @Nullable
        public static RouteEdge load(CompoundTag tag) {
            if (tag == null || !tag.contains("from", Tag.TAG_STRING)) {
                return null;
            }
            return new RouteEdge(
                    tag.getString("from"),
                    tag.getString("to"),
                    Math.max(100L, tag.getLong("ticks")),
                    tag.getBoolean("verified"));
        }
    }

    public record QuietSettlementNode(String settlementId, int stock, int productionPerPeriod,
                                      int consumptionPerPeriod, long lastCoalescedPeriod) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", settlementId);
            tag.putInt("stock", stock);
            tag.putInt("prod", productionPerPeriod);
            tag.putInt("cons", consumptionPerPeriod);
            tag.putLong("period", lastCoalescedPeriod);
            return tag;
        }

        @Nullable
        public static QuietSettlementNode load(CompoundTag tag) {
            if (tag == null || !tag.contains("id", Tag.TAG_STRING)) {
                return null;
            }
            return new QuietSettlementNode(
                    tag.getString("id"),
                    Math.max(0, tag.getInt("stock")),
                    tag.getInt("prod"),
                    tag.getInt("cons"),
                    tag.getLong("period"));
        }
    }

    public record Telemetry(
            int lod0Count,
            int lod1Count,
            int lod2SettlementCount,
            long lastTickDurationNs,
            int queueDepth,
            long oldestDueActionAgeTicks,
            int forcedChunkTickets,
            int savedPayloadBytes,
            int blockedDuplicateSettlements,
            boolean ambientGossipThrottled) {
    }

    private final Map<UUID, ActiveTripRecord> trips = new LinkedHashMap<>();
    private final Map<String, Set<RouteEdge>> adjacency = new LinkedHashMap<>();
    private final Map<String, QuietSettlementNode> lod2Settlements = new LinkedHashMap<>();
    private transient long lastTickDurationNs = 0L;
    private transient long lastOldestDueAgeTicks = 0L;
    private transient boolean ambientGossipThrottled = false;

    public static RegionalSimulationEngine get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void registerRoute(String fromSettlement, String toSettlement,
                                           long baseTravelTicks, boolean verifiedByMap) {
        if (fromSettlement == null || toSettlement == null || fromSettlement.isBlank() || toSettlement.isBlank()) {
            return;
        }
        RouteEdge forward = new RouteEdge(fromSettlement, toSettlement, Math.max(100L, baseTravelTicks), verifiedByMap);
        RouteEdge reverse = new RouteEdge(toSettlement, fromSettlement, Math.max(100L, baseTravelTicks), verifiedByMap);
        adjacency.computeIfAbsent(fromSettlement, k -> new LinkedHashSet<>()).removeIf(e -> e.toSettlement().equals(toSettlement));
        adjacency.get(fromSettlement).add(forward);
        adjacency.computeIfAbsent(toSettlement, k -> new LinkedHashSet<>()).removeIf(e -> e.toSettlement().equals(fromSettlement));
        adjacency.get(toSettlement).add(reverse);
        setDirty();
    }

    /** Updates public route travel time ONLY when a verified map/project callback authorizes it (T10 / §04). */
    public synchronized boolean updateVerifiedRouteTravelTicks(String fromSettlement, String toSettlement, long newTicks) {
        boolean updated = false;
        Set<RouteEdge> forwardEdges = adjacency.get(fromSettlement);
        if (forwardEdges != null) {
            for (RouteEdge edge : new ArrayList<>(forwardEdges)) {
                if (edge.toSettlement().equals(toSettlement)) {
                    forwardEdges.remove(edge);
                    forwardEdges.add(new RouteEdge(fromSettlement, toSettlement, Math.max(100L, newTicks), true));
                    updated = true;
                }
            }
        }
        Set<RouteEdge> reverseEdges = adjacency.get(toSettlement);
        if (reverseEdges != null) {
            for (RouteEdge edge : new ArrayList<>(reverseEdges)) {
                if (edge.toSettlement().equals(fromSettlement)) {
                    reverseEdges.remove(edge);
                    reverseEdges.add(new RouteEdge(toSettlement, fromSettlement, Math.max(100L, newTicks), true));
                    updated = true;
                }
            }
        }
        if (updated) {
            setDirty();
        }
        return updated;
    }

    /** O(deg) neighbor query — never executes O(N^2) pairwise settlement scans. */
    public synchronized Set<RouteEdge> neighborsOf(String settlementId) {
        Set<RouteEdge> edges = adjacency.get(settlementId);
        return edges == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(edges));
    }

    public synchronized void upsertQuietSettlement(String settlementId, int stock,
                                                   int productionPerPeriod, int consumptionPerPeriod,
                                                   long currentPeriod) {
        if (settlementId == null || settlementId.isBlank()) {
            return;
        }
        lod2Settlements.put(settlementId, new QuietSettlementNode(
                settlementId, Math.max(0, stock), productionPerPeriod, consumptionPerPeriod, currentPeriod));
        setDirty();
    }

    /**
     * Coalesces constant-rate routine periods in O(1) per settlement up to {@code targetPeriod}
     * without running per-tick loops or loading chunks.
     */
    public synchronized int coalesceSettlementPeriod(String settlementId, long targetPeriod) {
        QuietSettlementNode node = lod2Settlements.get(settlementId);
        if (node == null || targetPeriod <= node.lastCoalescedPeriod()) {
            return node == null ? 0 : node.stock();
        }
        long periods = targetPeriod - node.lastCoalescedPeriod();
        long net = (long) (node.productionPerPeriod() - node.consumptionPerPeriod()) * periods;
        int nextStock = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, node.stock() + net));
        lod2Settlements.put(settlementId, new QuietSettlementNode(
                node.settlementId(), nextStock, node.productionPerPeriod(), node.consumptionPerPeriod(), targetPeriod));
        setDirty();
        return nextStock;
    }

    public synchronized void registerTrip(ActiveTripRecord trip) {
        if (trip != null) {
            trips.put(trip.tripId(), trip);
            setDirty();
        }
    }

    public synchronized Optional<ActiveTripRecord> trip(UUID tripId) {
        return Optional.ofNullable(trips.get(tripId));
    }

    public synchronized Optional<ActiveTripRecord> findLiveTripForOrder(String orderId) {
        for (ActiveTripRecord trip : trips.values()) {
            if (trip.isLive() && trip.orderId().equals(orderId)) {
                return Optional.of(trip);
            }
        }
        return Optional.empty();
    }

    public synchronized List<ActiveTripRecord> allTrips() {
        return List.copyOf(trips.values());
    }

    /** Transitions an unobserved LOD 1 trip into LOD 0 without instantiating duplicates or rerolling losses. */
    public synchronized Optional<ActiveTripRecord> observeTripLod0(UUID tripId, UUID playerId) {
        ActiveTripRecord trip = trips.get(tripId);
        if (trip == null) {
            return Optional.empty();
        }
        trip.addObserver(playerId);
        setDirty();
        return Optional.of(trip);
    }

    /** Releases a player observer; returns trip to LOD 1 ONLY when zero observers remain. */
    public synchronized void releaseTripObserver(UUID tripId, UUID playerId) {
        ActiveTripRecord trip = trips.get(tripId);
        if (trip != null) {
            trip.removeObserver(playerId);
            setDirty();
        }
    }

    /**
     * Evaluates LOD 1 trip decision boundaries with zero chunk loading.
     * LOD 0 trips (observed by any player) pause background progression cleanly.
     */
    public synchronized int stepTrips(long nowTick) {
        return stepTrips(nowTick, ActiveTripRecord::bookedUnits);
    }

    public synchronized boolean hasShipment(String counter) {
        return trips.values().stream().anyMatch(t -> t.isLive() && t.carrierId().equals(counter));
    }

    public synchronized int stepTrips(long nowTick, java.util.function.ToIntFunction<ActiveTripRecord> onArrival) {
        long startNs = System.nanoTime();
        int advanced = 0;
        long maxDueAge = 0L;
        for (ActiveTripRecord trip : trips.values()) {
            if (!trip.isLive()) {
                continue;
            }
            if (trip.currentLod() == 0) {
                // LOD 0 stays physically driven while any player observes it.
                continue;
            }
            if (nowTick < trip.nextDecisionTick()) {
                continue;
            }
            maxDueAge = Math.max(maxDueAge, nowTick - trip.nextDecisionTick());
            if (trip.stage() == ActiveTripRecord.Stage.BOOKED && nowTick >= trip.departureTick()) {
                trip.markEnRoute(trip.expectedArrivalTick());
                advanced++;
            } else if ((trip.stage() == ActiveTripRecord.Stage.EN_ROUTE || trip.stage() == ActiveTripRecord.Stage.BOOKED)
                    && nowTick >= trip.expectedArrivalTick()) {
                int toDeliver = trip.outcomeSettled() ? trip.deliveredUnits() : onArrival.applyAsInt(trip);
                if (trip.carrierId().startsWith("pantry:")) trip.closeCounterSale(toDeliver, nowTick);
                else trip.markArrived(toDeliver, nowTick);
                advanced++;
            }
        }
        pruneFinishedTrips();
        lastOldestDueAgeTicks = maxDueAge;
        lastTickDurationNs = System.nanoTime() - startNs;
        ambientGossipThrottled = lastTickDurationNs > 10_000_000L;
        if (advanced > 0) {
            setDirty();
        }
        return advanced;
    }

    public synchronized boolean shouldThrottleAmbientGossip() {
        return ambientGossipThrottled;
    }

    public synchronized void setHighLoadThrottleForTest(boolean throttled) {
        this.ambientGossipThrottled = throttled;
    }

    public synchronized Telemetry telemetry(int blockedDuplicateSettlements) {
        int lod0 = 0;
        int lod1 = 0;
        int queueDepth = 0;
        for (ActiveTripRecord trip : trips.values()) {
            if (trip.isLive()) {
                queueDepth++;
                if (trip.currentLod() == 0) {
                    lod0++;
                } else {
                    lod1++;
                }
            }
        }
        // Forced chunk tickets is strictly 0 by design: LOD 1/2 never load or ticket chunks.
        return new Telemetry(
                lod0,
                lod1,
                lod2Settlements.size(),
                lastTickDurationNs,
                queueDepth,
                lastOldestDueAgeTicks,
                0,
                estimatePayloadBytes(),
                blockedDuplicateSettlements,
                ambientGossipThrottled);
    }

    private int estimatePayloadBytes() {
        return 64 + trips.size() * 192 + lod2Settlements.size() * 72 + adjacency.size() * 64;
    }

    private void pruneFinishedTrips() {
        if (trips.size() <= MAX_FINISHED_TRIPS) {
            return;
        }
        var it = trips.entrySet().iterator();
        while (it.hasNext() && trips.size() > MAX_FINISHED_TRIPS) {
            if (!it.next().getValue().isLive()) {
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
        ListTag tripList = new ListTag();
        trips.values().forEach(t -> tripList.add(t.save()));
        tag.put("trips", tripList);

        ListTag edgeList = new ListTag();
        for (Set<RouteEdge> edges : adjacency.values()) {
            for (RouteEdge edge : edges) {
                edgeList.add(edge.save());
            }
        }
        tag.put("routes", edgeList);

        ListTag quietList = new ListTag();
        lod2Settlements.values().forEach(n -> quietList.add(n.save()));
        tag.put("lod2_settlements", quietList);
        return tag;
    }

    public static RegionalSimulationEngine load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static RegionalSimulationEngine load(CompoundTag tag) {
        RegionalSimulationEngine engine = new RegionalSimulationEngine();
        ListTag tripList = tag.getList("trips", Tag.TAG_COMPOUND);
        for (int i = 0; i < tripList.size(); i++) {
            ActiveTripRecord loaded = ActiveTripRecord.load(tripList.getCompound(i));
            if (loaded != null) {
                engine.trips.put(loaded.tripId(), loaded);
            }
        }
        ListTag edgeList = tag.getList("routes", Tag.TAG_COMPOUND);
        for (int i = 0; i < edgeList.size(); i++) {
            RouteEdge loaded = RouteEdge.load(edgeList.getCompound(i));
            if (loaded != null) {
                engine.adjacency.computeIfAbsent(loaded.fromSettlement(), k -> new LinkedHashSet<>()).add(loaded);
            }
        }
        ListTag quietList = tag.getList("lod2_settlements", Tag.TAG_COMPOUND);
        for (int i = 0; i < quietList.size(); i++) {
            QuietSettlementNode node = QuietSettlementNode.load(quietList.getCompound(i));
            if (node != null) {
                engine.lod2Settlements.put(node.settlementId(), node);
            }
        }
        return engine;
    }
}
