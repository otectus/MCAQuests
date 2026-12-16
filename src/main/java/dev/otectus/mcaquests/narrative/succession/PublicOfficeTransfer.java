package dev.otectus.mcaquests.narrative.succession;

import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Pathway 1 of 4: transfers institutional public-office obligations (town warden, quartermaster,
 * constable) exclusively to the appointed institutional successor without confiscating private
 * heir property or unseating independent apprentices.
 */
public final class PublicOfficeTransfer {

    public record TransferOutcome(
            boolean transferred,
            String officeRole,
            @Nullable UUID previousHolder,
            @Nullable UUID institutionalSuccessor,
            int reboundOpenOrders) {
    }

    private PublicOfficeTransfer() {
    }

    public static TransferOutcome transferOffice(
            OrderSettlementLedger ledger,
            String officeRole,
            @Nullable UUID previousHolder,
            @Nullable UUID institutionalSuccessor) {
        if (ledger == null || previousHolder == null || institutionalSuccessor == null) {
            return new TransferOutcome(false, officeRole, previousHolder, institutionalSuccessor, 0);
        }
        int rebound = 0;
        for (OrderSettlementLedger.OrderRecord order : ledger.allOrders()) {
            if (!order.isOpen() || !"institution".equalsIgnoreCase(order.obligationAnchor())) {
                continue;
            }
            if (previousHolder.equals(order.primaryReceiverId())) {
                order.setReceivers(institutionalSuccessor, order.deputyReceiverId());
                rebound++;
            }
        }
        if (rebound > 0) {
            ledger.setDirty();
        }
        return new TransferOutcome(true, officeRole == null ? "official" : officeRole,
                previousHolder, institutionalSuccessor, rebound);
    }
}
