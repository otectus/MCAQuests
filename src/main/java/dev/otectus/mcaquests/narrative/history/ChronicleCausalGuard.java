package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Strict causal guard for Chronicle records (Runecraft §14).
 *
 * <p>Prevents ungrounded causal explanations: a record asserting a {@code citedCauseId} may only be
 * recorded as a causal claim if that cause exists in live/terminal circumstances, order ledger
 * receipts, or epistemic origin records (or explicitly lacks a causal assertion).
 */
public final class ChronicleCausalGuard {

    private ChronicleCausalGuard() {
    }

    public static boolean isGroundedCausalRecord(@Nullable MinecraftServer server, @Nullable HistoricalRecord record) {
        if (record == null) {
            return false;
        }
        String causeId = record.citedCauseId();
        boolean claimsCause = record.tags().contains("causal_claim") || (causeId != null && !causeId.isBlank());
        if (!claimsCause) {
            return true;
        }
        if (causeId == null || causeId.isBlank()) {
            return false; // Marked causal_claim but missing any citedCauseId -> ungrounded.
        }
        if (server == null) {
            return false;
        }
        // Check 1: matching circumstance UUID (live or archived)
        try {
            UUID circId = UUID.fromString(causeId);
            if (CircumstanceSavedData.get(server).get(circId).isPresent()) {
                return true;
            }
        } catch (IllegalArgumentException ignored) {
        }
        if (record.relatedCircumstanceId() != null
                && CircumstanceSavedData.get(server).get(record.relatedCircumstanceId()).isPresent()) {
            return true;
        }
        // Check 2: matching order or settled delivery receipt in OrderSettlementLedger
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        if (ledger.order(causeId).isPresent()
                || ledger.allOrders().stream().anyMatch(o -> causeId.equals(o.causeId()))
                || !ledger.receiptsForOrder(causeId).isEmpty()
                || ledger.hasReceiptEventId(causeId)) {
            return true;
        }
        // Check 3: matching origin event ID in EpistemicLedgerSavedData
        return EpistemicLedgerSavedData.get(server).hasOrigin(causeId);
    }
}
