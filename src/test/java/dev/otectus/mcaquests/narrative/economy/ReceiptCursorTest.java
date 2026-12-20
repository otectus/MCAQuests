package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.ContractClass;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.LossBearer;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.ReceiptPage;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.ReceiptPageStatus;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies explicit paged receipt reading, cursor eviction GAP detection at receipt 513 without
 * implicit replay, forward-only known-ID cursor validation, and baseline resync recovery (LOW-02 / T3.4).
 */
class ReceiptCursorTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");

    @Test
    @DisplayName("evicted receipt cursor at 513 returns GAP with no implicit replay and recovers only after baseline resync (LOW-02)")
    void cursorEvictionAt513ReturnsGapUntilResynced() {
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID rx = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        var order = ledger.openOrUpdateOrder(
                "order-bulk", "cause-bulk", "food_shortage", "oakhaven", OVERWORLD,
                "minecraft:bread", "loaves", 1, ContractClass.ONE_OFF, LossBearer.SETTLEMENT,
                1000, 2000, 1, 0, 1, 600, 2L, 0L, 0L, true, true,
                rx, null, "institution", 1L, 30L).orElseThrow();

        // Emit first two receipts and advance consumer to delivery-0001.
        var r1 = ledger.commitPlayerDelivery("order-bulk", player, "n-1", 1, 0,
                1L, 100L, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
        assertTrue(r1.committed());
        var r2 = ledger.commitPlayerDelivery("order-bulk", player, "n-2", 1, 0,
                1L, 101L, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
        assertTrue(r2.committed());

        // Duplicate spot delivery nonce must remain idempotent without extra payment.
        var dup = ledger.commitPlayerDelivery("order-bulk", player, "n-2", 1, 0,
                1L, 102L, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
        assertTrue(dup.deduplicatedReplay());

        ReceiptPage page1 = ledger.readReceiptPage("treasury", 10);
        assertEquals(ReceiptPageStatus.OK, page1.status());
        assertEquals(2, page1.rows().size());
        String firstId = page1.rows().get(0).eventId();
        String secondId = page1.rows().get(1).eventId();

        // Unknown IDs are rejected; forward advance succeeds; backwards advance is rejected.
        assertFalse(ledger.tryAdvanceConsumerCursor("treasury", "delivery-unknown"));
        assertTrue(ledger.tryAdvanceConsumerCursor("treasury", secondId));
        assertFalse(ledger.tryAdvanceConsumerCursor("treasury", firstId),
                "backwards cursor movement must be rejected");

        // Second consumer anchored at firstId before eviction.
        assertTrue(ledger.tryAdvanceConsumerCursor("slow_consumer", firstId));

        // Emit 511 more receipts -> total 513 emitted -> MAX_RECEIPTS (512) evicts firstId!
        for (int i = 3; i <= 513; i++) {
            var res = ledger.commitPlayerDelivery("order-bulk", player, "n-" + i, 1, 0,
                    1L, 100L + i, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
            assertTrue(res.committed(), "delivery " + i);
        }

        // Slow consumer's cursor was evicted -> explicit GAP, empty rows (no implicit replay!).
        ReceiptPage gap = ledger.readReceiptPage("slow_consumer", 25);
        assertEquals(ReceiptPageStatus.GAP, gap.status());
        assertTrue(gap.hasGap());
        assertTrue(gap.rows().isEmpty(), "GAP must not implicitly replay retained receipts");
        assertNotNull(gap.oldestId());
        assertNotNull(gap.newestId());
        assertFalse(gap.diagnostic().isEmpty());
        assertTrue(ledger.lastCursorGap("slow_consumer").isPresent());

        // Legacy reader also returns empty and leaves explicit diagnostic recorded.
        assertTrue(ledger.readReceiptsSince("slow_consumer", 25).isEmpty());
        assertTrue(ledger.lastCursorGap("slow_consumer").isPresent());

        // Normal advance is rejected while cursor is evicted; only explicit baseline resync recovers it.
        assertFalse(ledger.tryAdvanceConsumerCursor("slow_consumer", gap.newestId()));
        assertFalse(ledger.acknowledgeResyncedCursor("slow_consumer", "delivery-missing"));
        assertTrue(ledger.acknowledgeResyncedCursor("slow_consumer", gap.newestId()));
        assertTrue(ledger.lastCursorGap("slow_consumer").isEmpty());

        // After resync, next receipt is delivered cleanly with OK status and survives save/reload.
        var r514 = ledger.commitPlayerDelivery("order-bulk", player, "n-514", 1, 0,
                1L, 700L, player.toString(), player.toString(), player.toString(), rx.toString(), false, null);
        assertTrue(r514.committed());

        OrderSettlementLedger reloaded = OrderSettlementLedger.load(ledger.save(new CompoundTag()));
        ReceiptPage resumed = reloaded.readReceiptPage("slow_consumer", 10);
        assertEquals(ReceiptPageStatus.OK, resumed.status());
        assertEquals(1, resumed.rows().size());
        assertEquals(r514.receipt().eventId(), resumed.rows().get(0).eventId());
    }
}
