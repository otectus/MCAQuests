package dev.otectus.mcaquests.narrative.civic;

import java.util.Objects;
import java.util.UUID;

/**
 * Durable single-owner binding between an external work system (e.g., Townstead construction/site work)
 * and a Quests world-opportunity / project milestone, keyed by one stable {@code orderId}.
 */
public record WorkOrderBinding(
        String bindingId,
        String orderId,
        String providerModId,
        String settlementId,
        String projectOrWorkKey,
        boolean singlePayoutSettled) {

    public WorkOrderBinding {
        Objects.requireNonNull(orderId, "orderId");
        bindingId = (bindingId == null || bindingId.isBlank()) ? UUID.randomUUID().toString() : bindingId;
        providerModId = providerModId == null ? "" : providerModId;
        settlementId = settlementId == null ? "" : settlementId;
        projectOrWorkKey = projectOrWorkKey == null ? "" : projectOrWorkKey;
    }

    public WorkOrderBinding markSettled() {
        return new WorkOrderBinding(bindingId, orderId, providerModId, settlementId, projectOrWorkKey, true);
    }
}
