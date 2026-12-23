package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.compat.mobcompat.MobCompatArchetype;
import dev.otectus.mcaquests.narrative.civic.CouncilProposalSavedData;
import dev.otectus.mcaquests.narrative.commerce.ShopCounterService;
import dev.otectus.mcaquests.narrative.simulation.ActiveTripRecord;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VillageEconomyTest {
    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation DIM = ResourceLocation.tryParse("minecraft:overworld");

    @Test
    void aReloadAndAnIncomingCarrierRespectBothPlayersAndOutstandingShares() {
        var refs = new SettlementRegistrySavedData();
        var village = refs.resolveOrRegister(DIM, OptionalInt.of(1), null, BlockPos.ZERO, 64);
        var other = refs.resolveOrRegister(DIM, OptionalInt.of(2), null, BlockPos.ZERO.east(), 64);
        assertNotEquals(village.canonicalId(), other.canonicalId());
        var ledger = new OrderSettlementLedger();
        assertTrue(VillageEconomy.request(ledger, village, 24, 1).isEmpty());
        var order = VillageEconomy.request(ledger, village, 0, 1).orElseThrow();
        var buyer = UUID.randomUUID();
        var supplier = UUID.randomUUID();
        assertTrue(ledger.reserveShare(buyer, order.orderId(), 2, order.revision(), 6000).reserved());
        var shops = new ShopCounterService();
        String counter = VillageEconomy.counterId(other.canonicalId(), supplier);
        assertEquals(6, shops.deposit(counter, supplier, DIM, BlockPos.ZERO, 6));
        assertEquals(0, shops.deposit(counter, buyer, DIM, BlockPos.ZERO, 1));
        assertTrue(ledger.bookAutonomousCarrier(order.orderId(), 4));
        var sim = new RegionalSimulationEngine();
        sim.registerTrip(new ActiveTripRecord(UUID.randomUUID(), order.orderId(), counter, "", DIM,
                other.canonicalId(), village.canonicalId(), BlockPos.ZERO, BlockPos.ZERO.east(), 4, 1, 10, 100));
        sim.stepTrips(10);
        assertTrue(ledger.commitPlayerDelivery(order.orderId(), supplier, "gift", 1, order.revision(),
                1, 20, "", "", "", "", false, null).committed());
        var loaded = OrderSettlementLedger.load(ledger.save(new CompoundTag()));
        var same = VillageEconomy.request(loaded, village, 0, 1).orElseThrow();
        assertEquals(5, same.uncoveredDemand());
        var trips = RegionalSimulationEngine.load(sim.save(new CompoundTag()));
        var counters = ShopCounterService.load(shops.save(new CompoundTag()));
        assertEquals(1, trips.stepTrips(100, t -> VillageEconomy.settle(loaded, counters, same, t, 1)));
        assertEquals(0, trips.stepTrips(101, t -> fail("already settled")));
        assertEquals(0, trips.allTrips().get(0).missingUnits());
        assertEquals(3, trips.allTrips().get(0).deliveredUnits());
        assertEquals(2, same.uncoveredDemand());
        assertEquals(3, counters.counter(counter).orElseThrow().boundStockUnits());
        assertEquals(0, counters.collect(counter, buyer));
        assertEquals(0, counters.deposit(counter, supplier, DIM, BlockPos.ZERO.east(), 1));
        assertEquals(3, counters.withdrawStockFromContainer(counter, DIM, BlockPos.ZERO, 3));
        assertEquals(1, counters.deposit(counter, supplier, DIM, BlockPos.ZERO.east(), 1));
        assertEquals(3, counters.collect(counter, supplier));
        assertEquals(0, counters.collect(counter, supplier));
        assertTrue(loaded.commitPlayerDelivery(same.orderId(), buyer, "reserved", 2, same.revision(),
                1, 200, "", "", "", "", false, null).committed());
        assertEquals(0, same.escrowCoins());
        assertEquals(6, same.physicalStock());
        assertTrue(VillageEconomy.request(loaded, village, 0, 1).isEmpty());
        assertNotEquals(same.orderId(), VillageEconomy.request(loaded, village, 0, 2).orElseThrow().orderId());
        assertEquals(1, loaded.allOrders().size());
    }

    @Test
    void votesSurviveReloadAndHunterIsAnIllager() {
        var council = new CouncilProposalSavedData();
        council.submitCompetingProposal("route", "docket", "a", "road", "a", "b", 500, 10);
        UUID voter = UUID.randomUUID();
        assertTrue(council.voteOnce("route", voter, 20));
        var reloaded = CouncilProposalSavedData.load(council.save(new CompoundTag()));
        assertFalse(reloaded.voteOnce("route", voter, 30));
        assertEquals(1, reloaded.proposal("route").orElseThrow().votesFor());
        assertFalse(reloaded.completeInfrastructureProposal(null, "route", voter, 30));
        assertTrue(reloaded.adoptWinningProposal("docket", "route", 40).isPresent());
        assertTrue(reloaded.completeInfrastructureProposal(null, "route", voter, 50));
        var closed = CouncilProposalSavedData.load(reloaded.save(new CompoundTag()));
        assertTrue(closed.proposal("route").orElseThrow().workOrder().singlePayoutSettled());
        assertTrue(closed.adoptWinningProposal("docket", "route", 60).isEmpty());
        assertFalse(closed.completeInfrastructureProposal(null, "route", voter, 70));
        assertTrue(MobCompatArchetype.classify("mcamobcompat:hunters_return", "hunters_return:hunter", "hostile").isIllagerFamily());
    }

    @Test
    void interruptedPaymentCannotWithdrawTwiceAndKeepsThePayoutDue() {
        var ref = new SettlementRegistrySavedData().resolveOrRegister(DIM, OptionalInt.of(10), null, BlockPos.ZERO, 64);
        var ledger = new OrderSettlementLedger();
        var order = VillageEconomy.request(ledger, ref, 0, 1).orElseThrow();
        UUID owner = UUID.randomUUID();
        var withdrawals = new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(IllegalStateException.class, () -> ledger.commitPlayerDelivery(order.orderId(), owner,
                "spot:interrupted", 1, order.revision(), 1, 5, "", "", "", "", false, null,
                withdrawals::incrementAndGet, amount -> { throw new IllegalStateException("payout interrupted"); }));
        var reloaded = OrderSettlementLedger.load(ledger.save(new CompoundTag()));
        var due = reloaded.pendingTransfers().get(0);
        assertEquals(PendingTransferJournal.Phase.PAYOUT_DUE, due.phase());
        assertEquals(2, due.owedCoins());
        assertTrue(reloaded.hasCommittedNonce(due));
        var retry = reloaded.commitPlayerDelivery(order.orderId(), owner, "spot:interrupted", 1,
                order.revision(), 1, 6, "", "", "", "", false, null, withdrawals::incrementAndGet,
                amount -> fail("replay should not grant currency"));
        assertTrue(retry.deduplicatedReplay());
        assertEquals(1, withdrawals.get());
        assertEquals(1, reloaded.recoverPendingTransfers(null, due::equals));
        assertEquals(0, reloaded.recoverPendingTransfers(null, ignored -> fail("repeated recovery")));
    }

    @Test
    void onlyTheLastCustodianOwnsCommissionedProperty() {
        var property = new dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData();
        var maker = UUID.randomUUID();
        var holder = UUID.randomUUID();
        var heir = UUID.randomUUID();
        var work = property.registerCommission(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLOCK),
                maker, "Maker", OptionalInt.empty(), 1, java.util.List.of());
        property.recordStage(work.artifactUuid(),
                dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData.LifecycleStage.SERVICE,
                holder, "Owner", OptionalInt.empty(), 2, "mcaquests.heirloom.stage.custody");
        assertTrue(property.propertyOf(maker).isEmpty());
        assertEquals(java.util.List.of(work.artifactUuid()), property.propertyOf(holder));
        dev.otectus.mcaquests.narrative.succession.HeirPropertyTransfer.transferHeirloomProperty(
                property, work.artifactUuid(), holder, heir, "Child", OptionalInt.empty(), 3);
        assertTrue(property.propertyOf(holder).isEmpty());
        assertEquals(java.util.List.of(work.artifactUuid()), property.propertyOf(heir));
    }

    @Test
    void fieldworkToolsAndPreviouslySavedVerbFlagsAreRecognized() {
        var data = new dev.otectus.mcaquests.state.PlayerQuestData();
        data.addKnowledgeFlag("verb:decipher");
        data.addKnowledgeFlag("verb:unknown");
        var saved = data.save();
        saved.remove("unlocked_verbs");
        var loaded = new dev.otectus.mcaquests.state.PlayerQuestData();
        loaded.load(saved);
        assertTrue(loaded.hasUnlockedVerb("decipher"));
        assertFalse(loaded.hasUnlockedVerb("unknown"));
        var empty = net.minecraft.world.item.ItemStack.EMPTY;
        assertTrue(dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective.method(empty, false).isEmpty());
        assertEquals("trained_reading", dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective
                .method(empty, true).orElseThrow().serializedName());
        var tool = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHARCOAL);
        assertEquals("physical_rubbing", dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective
                .method(tool, false).orElseThrow().serializedName());
    }

    @Test
    void projectDonationForwardsMatchingShortageWithoutCoinPayoutOrBreakingReservations() {
        var refs = new SettlementRegistrySavedData();
        var village = refs.resolveOrRegister(DIM, OptionalInt.of(77), null, BlockPos.ZERO, 64);
        var ledger = new OrderSettlementLedger();
        var order = VillageEconomy.request(ledger, village, 0, 1).orElseThrow();
        assertEquals(6, order.uncoveredDemand());
        assertEquals(12L, order.escrowCoins());
        assertTrue(ledger.bookAutonomousCarrier(order.orderId(), 5));

        UUID reserver = UUID.randomUUID();
        assertTrue(ledger.reserveShare(reserver, order.orderId(), 2, order.revision(), 6000).reserved());

        // Non-matching item (oak logs) must not affect a bread shortage.
        int wrongItem = ledger.creditProjectDonation(
                village.canonicalId(), DIM,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 1),
                10, UUID.randomUUID().toString(), 1L, null);
        assertEquals(0, wrongItem);
        assertEquals(6, order.uncoveredDemand());

        // Matching bread donation credits only up to unreserved units (4 of 6), shrinks carrier booking and escrow,
        // pays 0 extra coins, and leaves the 2 reserved units intact for reserver.
        java.util.concurrent.atomic.AtomicInteger callbackUnits = new java.util.concurrent.atomic.AtomicInteger();
        int credited = ledger.creditProjectDonation(
                village.canonicalId(), DIM,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 1),
                10, UUID.randomUUID().toString(), 1L, (rec, u) -> callbackUnits.addAndGet(u));
        assertEquals(4, credited);
        assertEquals(4, callbackUnits.get());
        assertEquals(4, order.physicalStock());
        assertEquals(2, order.uncoveredDemand());
        assertEquals(2, order.carrierBookedUnits());
        assertEquals(4L, order.escrowCoins());
        assertTrue(order.isOpen(), "order stays open while reserved shares remain");

        // Once reservation expires, remaining bread donation closes the shortage cleanly.
        assertEquals(1, ledger.releaseExpiredReservations(6000, 1));
        int closing = ledger.creditProjectDonation(
                village.canonicalId(), DIM,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 1),
                2, "project-donor", 1L, null);
        assertEquals(2, closing);
        assertEquals(0, order.uncoveredDemand());
        assertEquals(0L, order.escrowCoins());
        assertFalse(order.isOpen());
        assertEquals("project-donor", order.solvedElsewhereBy());
    }
}
