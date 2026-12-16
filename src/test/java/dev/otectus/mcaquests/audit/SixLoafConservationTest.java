package dev.otectus.mcaquests.audit;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.ContractClass;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.LossBearer;
import dev.otectus.mcaquests.narrative.economy.PendingTransferJournal;
import dev.otectus.mcaquests.narrative.simulation.ActiveTripRecord;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Automated verification of the Five Six-Loaf Conservation Runs (Audit §16.2 / §17):
 * physical stock conservation, split &amp; late delivery, autonomous carrier disruption &amp; single
 * recovery/write-off, PendingTransferJournal crash recovery, and hysteresis.
 */
class SixLoafConservationTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("Six-Loaf Run 1 & 2: single-owner settlement conservation, split delivery, and Late Arrival immunity")
    void singleOwnerConservationSplitAndLateArrival() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID primaryRx = UUID.randomUUID();
        UUID deputyRx = UUID.randomUUID();
        var orderOpt = ledger.openOrUpdateOrder(
                "order-six-loaf-1", "cause-bread-shortage", "food_shortage",
                "oakhaven", OVERWORLD, "#mcaquests:approved_staple_rations", "loaves",
                2, ContractClass.RECURRING, LossBearer.SETTLEMENT,
                6, 12, 2,
                0, 4, 6, 3L, 2L, 1L, true, true,
                primaryRx, deputyRx, "institution", 1L, 5L);
        assertTrue(orderOpt.isPresent());

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID playerLate = UUID.randomUUID();

        // Player A delivers 4 of 6
        var resA = ledger.commitPlayerDelivery(
                "order-six-loaf-1", playerA, "nonce-a1", 4, orderOpt.get().revision(),
                1L, 100L, playerA.toString(), playerA.toString(), playerA.toString(),
                primaryRx.toString(), false, null);
        assertTrue(resA.committed());
        assertEquals(2, resA.availableUnits());
        assertEquals(12L, resA.coinsPaid());

        // Duplicate replay of same nonce pays same cached amount and adds 0 stock
        var replayA = ledger.commitPlayerDelivery(
                "order-six-loaf-1", playerA, "nonce-a1", 4, 0,
                1L, 105L, playerA.toString(), playerA.toString(), playerA.toString(),
                primaryRx.toString(), false, null);
        assertTrue(replayA.deduplicatedReplay());
        assertEquals(2, replayA.availableUnits());

        // Player B offers 3 against remaining 2 -> partial share refusal without taking anything
        var partialB = ledger.commitPlayerDelivery(
                "order-six-loaf-1", playerB, "nonce-b-over", 3, resA.currentRevision(),
                1L, 110L, playerB.toString(), playerB.toString(), playerB.toString(),
                primaryRx.toString(), false, null);
        assertFalse(partialB.committed());
        assertTrue(partialB.partialShareOffer());
        assertEquals(2, partialB.availableUnits());

        // Player B accepts remaining 2 -> order closes cleanly at exactly 6 loaves total
        var resB = ledger.commitPlayerDelivery(
                "order-six-loaf-1", playerB, "nonce-b2", 2, resA.currentRevision(),
                1L, 120L, playerB.toString(), playerB.toString(), playerB.toString(),
                primaryRx.toString(), false, null);
        assertTrue(resB.committed());
        assertEquals(0, resB.availableUnits());
        assertFalse(ledger.order("order-six-loaf-1").orElseThrow().isOpen());

        // Player C arrives late -> rejected cleanly with solvedElsewhere + dated receipt, 0 added units
        var late = ledger.commitPlayerDelivery(
                "order-six-loaf-1", playerLate, "nonce-c-late", 1, 0,
                1L, 140L, playerLate.toString(), playerLate.toString(), playerLate.toString(),
                primaryRx.toString(), false, null);
        assertFalse(late.committed());
        assertTrue(late.alreadyClosed());
        assertNotNull(late.receipt());
        assertEquals(6, ledger.order("order-six-loaf-1").orElseThrow().physicalStock());
    }

    @Test
    @DisplayName("Six-Loaf Run 3: autonomous carrier loss spawns recoverable escrow once, blocks duplicate claims")
    void autonomousCarrierDisruptionAndSingleRecovery() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID rx = UUID.randomUUID();
        var order = ledger.openOrUpdateOrder(
                "order-carrier", "cause-grain", "food_shortage", "millbrook", OVERWORLD,
                "minecraft:bread", "loaves", 2, ContractClass.RECURRING, LossBearer.SETTLEMENT,
                6, 12, 2, 0, 2, 6, 3L, 2L, 1L, true, false,
                rx, null, "institution", 1L, 6L).orElseThrow();
        assertTrue(ledger.bookAutonomousCarrier("order-carrier", 6));

        ActiveTripRecord trip = new ActiveTripRecord(
                UUID.randomUUID(), "order-carrier", "carrier:tom", "Caravan Tom",
                OVERWORLD, "greendale", "millbrook", new BlockPos(10, 64, 10), new BlockPos(500, 64, 500),
                6, 3L, 100L, 4000L);
        var settle = ledger.settleAutonomousCarrierDelivery(
                "order-carrier", "greendale", "carrier:tom", rx.toString(),
                6, 4, 2L, trip);
        assertTrue(settle.settled());
        assertEquals(4, settle.unitsDelivered());
        assertEquals(2, settle.unitsMissing());
        assertEquals(6L, settle.remainingEscrowCoins()); // 2 missing * (2 source + 1 carrier)

        UUID recoverer = UUID.randomUUID();
        var recover1 = ledger.recoverMissingCargo("order-carrier", trip, recoverer, "rec-1", true, 2L, 500L);
        assertTrue(recover1.committed());
        assertEquals(6L, recover1.coinsPaid());
        assertEquals(6, ledger.order("order-carrier").orElseThrow().physicalStock());
        assertEquals(0, ledger.order("order-carrier").orElseThrow().uncoveredDemand());

        // Second recovery attempt is refused cleanly without paying a penny or reviving units
        var recover2 = ledger.recoverMissingCargo("order-carrier", trip, recoverer, "rec-2", true, 2L, 600L);
        assertFalse(recover2.committed());
        assertTrue(recover2.alreadyClosed());
        assertEquals(1, ledger.blockedDuplicateSettlements());
    }

    @Test
    @DisplayName("Six-Loaf Run 4: PendingTransferJournal crash recovery & NBT save/load durability")
    void crashJournalRecoveryAndNbtRoundTrip() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID p = UUID.randomUUID();
        PendingTransferJournal entry = new PendingTransferJournal(
                UUID.randomUUID(), "order-crash", p, "nonce-crash",
                "maker", "courier", p.toString(), "rx", 3, 15L,
                new CompoundTag(), PendingTransferJournal.Phase.ITEMS_WITHDRAWN, 250L);
        ledger.recordPendingTransfer(entry);

        // Save to NBT and reload as if server restarted mid-transaction
        CompoundTag saved = ledger.save(new CompoundTag());
        OrderSettlementLedger reloaded = OrderSettlementLedger.load(saved);
        assertEquals(1, reloaded.pendingTransfers().size());

        int recovered = reloaded.recoverPendingTransfers(null, j -> true);
        assertEquals(1, recovered);
        assertEquals(0, reloaded.pendingTransfers().size());
    }

    @Test
    @DisplayName("Six-Loaf Run 5: hysteresis band (openBelow vs restoreTarget) & cause cooldown suppress flap")
    void hysteresisBandAndCooldownPreventFlapping() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID rx = UUID.randomUUID();
        // Physical stock 10 sits above openBelow=6 while unmitigated/outside emergency -> refused!
        var tooHigh = ledger.openOrUpdateOrder(
                "order-hyst-skip", "cause-hyst-1", "food_shortage", "stoneford", OVERWORLD,
                "minecraft:bread", "loaves", 1, ContractClass.ONE_OFF, LossBearer.SETTLEMENT,
                6, 12, 2, 10, 2, 4, 2L, 0L, 0L, true, true,
                rx, null, "institution", 1L, 4L);
        assertTrue(tooHigh.isEmpty());

        // Stock drops to 3 (<= openBelow 6) -> opens cleanly, capped at restoreTarget - stock = 9
        var opened = ledger.openOrUpdateOrder(
                "order-hyst-open", "cause-hyst-2", "food_shortage", "stoneford", OVERWORLD,
                "minecraft:bread", "loaves", 1, ContractClass.ONE_OFF, LossBearer.SETTLEMENT,
                6, 12, 2, 3, 2, 10, 2L, 0L, 0L, true, true,
                rx, null, "institution", 1L, 4L);
        assertTrue(opened.isPresent());
        assertEquals(9, opened.get().initialDemand());

        // Cooldown recorded -> reopening inside cooldown window stays blocked
        ledger.recordCauseCooldown("stoneford", "food_shortage", 5L);
        var duringCooldown = ledger.openOrUpdateOrder(
                "order-hyst-cd", "cause-hyst-3", "food_shortage", "stoneford", OVERWORLD,
                "minecraft:bread", "loaves", 1, ContractClass.ONE_OFF, LossBearer.SETTLEMENT,
                6, 12, 2, 2, 2, 4, 2L, 0L, 0L, true, true,
                rx, null, "institution", 3L, 6L);
        assertTrue(duringCooldown.isEmpty());
    }

    @Test
    @DisplayName("Consumer cursor tracking advances monotonically over receipts without re-processing")
    void receiptConsumerCursorsAdvanceMonotonically() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID rx = UUID.randomUUID();
        var order = ledger.openOrUpdateOrder(
                "order-cursor", "cause-c", "tool_shortage", "oakhaven", OVERWORLD,
                "minecraft:iron_pickaxe", "tools", 1, ContractClass.ONE_OFF, LossBearer.SETTLEMENT,
                6, 12, 1, 0, 1, 2, 5L, 0L, 0L, true, true,
                rx, null, "institution", 1L, 5L).orElseThrow();
        UUID player = UUID.randomUUID();
        var c = ledger.commitPlayerDelivery("order-cursor", player, "nc1", 2, order.revision(),
                1L, 100L, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
        assertTrue(c.committed());

        List<DeliverySettledReceipt> unread = ledger.readReceiptsSince("kingdoms:treasury", 10);
        assertEquals(1, unread.size());
        ledger.advanceConsumerCursor("kingdoms:treasury", unread.get(0).eventId());
        assertTrue(ledger.readReceiptsSince("kingdoms:treasury", 10).isEmpty());
    }
}
