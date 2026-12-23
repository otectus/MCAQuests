package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.integration.SettlementIdentityRef;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.commerce.ShopCounterService;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.OrderRecord;
import dev.otectus.mcaquests.narrative.simulation.ActiveTripRecord;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import dev.otectus.mcaquests.quest.reward.CurrencyProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/** Trading posts are local. Only prepaid stock and verified routes participate off screen. */
public final class VillageEconomy {
    private VillageEconomy() {}

    static final String BREAD = "minecraft:bread";
    private static final String PANTRY = "pantry:";
    private static final int FLOOR = 18;
    private static final int TARGET = 24;

    public static List<LivingEntity> residents(ServerLevel level, BlockPos pos, int village) {
        var people = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(48),
                e -> e.isAlive() && McaCompat.isMcaVillager(e) && McaCompat.isAdult(e)
                        && McaCompat.getHomeVillageId(e).orElse(-1) == village);
        people.sort(Comparator.comparing(LivingEntity::getUUID));
        return people;
    }

    public static boolean currencyAvailable() {
        return CurrencyProvider.currencyItem().filter(item -> item != Items.BREAD).isPresent();
    }

    public static void observe(ServerLevel level, BlockPos pos, String key) {
        MinecraftServer server = level.getServer();
        var ref = SettlementRegistrySavedData.get(server).resolve(key).orElse(null);
        if (ref == null || ref.localVillageId().isEmpty() || !ref.dimension().equals(level.dimension().location())
                || !currencyAvailable()) return;
        int village = ref.localVillageId().getAsInt();
        if (!McaCompat.villageExists(level, village)) return;
        // Confirmed absence of a granary is 0 food (so villages without storage still post pantry
        // orders); a store that could not be read completely is not, so this observation is skipped
        // rather than ordering bread against chests it could not see (2.0.5).
        var reading = McaCompat.readVillageFood(level, village);
        OptionalInt observed = pantryFood(reading);
        if (observed.isEmpty()) return;
        int villageFood = observed.getAsInt();
        var ledger = OrderSettlementLedger.get(server);
        var clock = BusinessClockSavedData.get(server);
        var sim = RegionalSimulationEngine.get(server);
        var external = ledger.effectiveQuantities(server, ref, BuiltInRegistries.ITEM.getKey(Items.BREAD), null);
        int reserve = sim.coalesceSettlementPeriod(key, clock.processedBusinessPeriods());
        int stock = Math.min(TARGET, Math.max(villageFood, external.physicalStock())) + Math.min(TARGET, reserve);
        long day = clock.currentBusinessDay();
        ledger.releaseExpiredReservations(level.getGameTime(), day);
        var order = request(ledger, ref, stock, day).orElse(null);
        if (order == null) return;
        if (order.primaryReceiverId() == null) {
            var people = residents(level, pos, village);
            dev.otectus.mcaquests.narrative.social.NpcRetirementService.get(server).forEstablishment(key)
                    .ifPresent(retirement -> {
                        people.removeIf(npc -> npc.getUUID().equals(retirement.retireeUuid()));
                        people.sort(Comparator.comparing(npc -> !npc.getUUID().equals(retirement.successorUuid())));
                    });
            if (!people.isEmpty()) {
                var first = dev.otectus.mcaquests.compat.McaVillagerRef.of(people.get(0));
                var deputy = people.size() > 1 ? dev.otectus.mcaquests.compat.McaVillagerRef.of(people.get(1)) : null;
                order.setReceiversWithNames(
                        first.uuid(), first.displayName().getString(),
                        deputy == null ? null : deputy.uuid(),
                        deputy == null ? "" : deputy.displayName().getString());
                ledger.setDirty();
            }
        }
    }

    /** Food a pantry observation may use: the stored food, 0 for no granary, empty for an unreadable store. */
    static OptionalInt pantryFood(dev.otectus.mcaquests.compat.VillageFoodReading reading) {
        return switch (reading.status()) {
            case COMPLETE -> OptionalInt.of(reading.physicalFood());
            case ABSENT -> OptionalInt.of(0);
            case PARTIAL, UNAVAILABLE -> OptionalInt.empty();
        };
    }

    static Optional<OrderRecord> request(OrderSettlementLedger ledger, SettlementIdentityRef ref, int stock, long day) {
        String key = ref.canonicalId();
        String cause = PANTRY + key;
        var previous = ledger.orderByCause(cause).orElse(null);
        if (ledger.isMitigated(key, "food_supply") || ledger.isMitigated(key, "food_shortage")) {
            if (previous != null && previous.isOpen()) ledger.reduceDemand(previous, 0, day);
            return Optional.empty();
        }
        if (previous != null && previous.isOpen()) {
            // Never reset partially delivered quantities on repeated reads. Honour guaranteed shares.
            ledger.reduceDemand(previous, Math.max(0, TARGET - stock), day);
            return previous.isOpen() ? Optional.of(previous) : Optional.empty();
        }
        if (previous != null && day <= previous.solvedElsewhereDay()) return Optional.empty();
        return ledger.openOrUpdateOrder(UUID.randomUUID().toString(), cause, "food_shortage", key,
                ref.dimension(), BREAD, BREAD, 1, OrderSettlementLedger.ContractClass.RECURRING,
                OrderSettlementLedger.LossBearer.SETTLEMENT, FLOOR, TARGET, 1, stock, FLOOR, 6,
                2, 1, 1, true, true, null, null, "institution", day, day + 3);
    }

    public static void received(MinecraftServer server, OrderRecord order, int units) {
        if (!order.causeId().startsWith(PANTRY) || units <= 0) return;
        var sim = RegionalSimulationEngine.get(server);
        long period = BusinessClockSavedData.get(server).processedBusinessPeriods();
        int stock = sim.coalesceSettlementPeriod(order.settlementId(), period);
        sim.upsertQuietSettlement(order.settlementId(), stock + units, 0, 1, period);
    }

    /**
     * Forwards items already consumed by a village-scoped community project donation into any open
     * matching {@link OrderSettlementLedger} shortage for that village (e.g., an active pantry bread
     * shortage), without double-consuming items or duplicating coin rewards.
     */
    public static int forwardProjectDonation(MinecraftServer server,
                                             net.minecraft.resources.ResourceLocation dimension,
                                             java.util.OptionalInt villageId,
                                             java.util.Map<net.minecraft.world.item.Item, Integer> donatedItems,
                                             UUID contributor) {
        if (server == null || dimension == null || villageId == null || villageId.isEmpty()
                || donatedItems == null || donatedItems.isEmpty()) {
            return 0;
        }
        String vidKey = dimension + "|" + villageId.getAsInt();
        var ref = SettlementRegistrySavedData.get(server).resolve(vidKey).orElse(null);
        if (ref == null) {
            return 0;
        }
        var ledger = OrderSettlementLedger.get(server);
        long day = BusinessClockSavedData.get(server).currentBusinessDay();
        String actor = contributor == null ? "" : contributor.toString();
        int credited = 0;
        for (var entry : donatedItems.entrySet()) {
            net.minecraft.world.item.Item item = entry.getKey();
            Integer count = entry.getValue();
            if (item == null || count == null || count <= 0) {
                continue;
            }
            credited += ledger.creditProjectDonation(
                    ref.canonicalId(), dimension, new net.minecraft.world.item.ItemStack(item, 1),
                    count, actor, day, (order, units) -> received(server, order, units));
        }
        return credited;
    }

    public static void tick(MinecraftServer server, long now, long day) {
        var ledger = OrderSettlementLedger.get(server);
        ledger.releaseExpiredReservations(now, day);
        // Finish already dispatched trips even if the operator disables future dispatch.
        boolean dispatch = McaQuestsConfig.COMMON.enableOffscreenSimulation.get() && currencyAvailable();
        var sim = RegionalSimulationEngine.get(server);
        var shops = ShopCounterService.get(server);
        sim.stepTrips(now, trip -> {
            if (!trip.carrierId().startsWith(PANTRY)) return trip.bookedUnits();
            var order = ledger.order(trip.orderId()).orElse(null);
            int delivered = currencyAvailable() ? settle(ledger, shops, order, trip, day) : 0;
            if (delivered == 0 && order != null) ledger.bookAutonomousCarrier(order.orderId(), 0);
            if (delivered > 0) received(server, order, delivered);
            return delivered;
        });
        if (!dispatch || now % 200 != 0 || !McaQuestsConfig.COMMON.enableNpcAutonomy.get()) return;
        var registry = SettlementRegistrySavedData.get(server);
        for (OrderRecord order : ledger.allOrders()) {
            if (!order.isOpen() || !order.causeId().startsWith(PANTRY) || order.unreservedAvailableUnits() == 0
                    || sim.findLiveTripForOrder(order.orderId()).isPresent()) continue;
            var destination = registry.resolve(order.settlementId()).orElse(null);
            if (destination == null) continue;
            for (var edge : sim.neighborsOf(order.settlementId())) {
                var source = registry.resolve(edge.toSettlement()).orElse(null);
                if (source == null || !edge.verifiedByMap() || !source.dimension().equals(destination.dimension())) continue;
                var shop = shops.availableCounter(PANTRY + source.canonicalId() + "|", sim);
                if (shop == null) continue;
                int units = Math.min(shop.boundStockUnits(), order.unreservedAvailableUnits());
                ledger.bookAutonomousCarrier(order.orderId(), units);
                sim.registerTrip(new ActiveTripRecord(UUID.randomUUID(), order.orderId(), shop.counterId(), "",
                        source.dimension(), source.canonicalId(), destination.canonicalId(), shop.stockContainerPos(),
                        destination.anchorPos(), units, order.carrierShare(), now + 200, now + 200 + edge.baseTravelTicks()));
                break;
            }
        }
    }

    // A counter is locked for one trip. Unsold units stay at the source if a player arrives first.
    static int settle(OrderSettlementLedger ledger, ShopCounterService shops, OrderRecord order,
                      ActiveTripRecord trip, long day) {
        if (order == null || !order.isOpen() || trip.outcomeSettled()
                || !trip.orderId().equals(order.orderId()) || !trip.destinationSettlementId().equals(order.settlementId())
                || !trip.dimension().equals(order.dimension())) return 0;
        int demand = Math.min(order.unreservedAvailableUnits(), Math.min(order.carrierBookedUnits(), trip.bookedUnits()));
        var shop = shops.counter(trip.carrierId()).orElse(null);
        ledger.bookAutonomousCarrier(order.orderId(), 0);
        if (shop == null || demand <= 0) return 0;
        int sold = shops.settleShift(shop.counterId(), day, demand, order.sourceSettlementShare(), 0, 0,
                trip.dimension(), shop.stockContainerPos()).orElseThrow().unitsSold();
        if (sold == 0) return 0;
        ledger.settleAutonomousCarrierDelivery(order.orderId(), shop.ownerId().toString(), "carrier",
                order.settlementId(), sold, sold, day, null);
        return sold;
    }

    public static String counterId(String key, UUID player) {
        return PANTRY + key + "|" + player;
    }
}
