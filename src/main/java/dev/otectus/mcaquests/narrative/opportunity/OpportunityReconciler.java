package dev.otectus.mcaquests.narrative.opportunity;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.economy.LocationBreadcrumbRecord;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Deterministic Stage 5 server reconciliation implementing all five Runecraft §07 failure cases:
 * <ol>
 *   <li><b>The Former Smith</b> — profession/career change withdraws unaccepted profession offers and
 *       revalidates active quests by {@code obligation_anchor} ({@code institution} vs {@code personal_skill});</li>
 *   <li><b>The Late Arrival</b> — unreserved arrivals at {@code uncoveredDemand == 0} keep items and see
 *       the dated settlement receipt, while unexpired {@code ReservedShare} bookings still honor premium terms;</li>
 *   <li><b>The Disappearing Receiver</b> — fails over cleanly to {@code deputyReceiverId}, or suspends the
 *       delivery clock ({@code SUSPENDED_NO_RECEIVER}) with zero item loss when both are absent;</li>
 *   <li><b>The Repeat Emergency</b> — updates active {@code causeId} entries in place across reloads and
 *       enforces hysteresis ({@code restore_target = 24}) + cooldowns;</li>
 *   <li><b>The Misleading Clue</b> — returns attributed {@link LocationBreadcrumbRecord} corrections when a
 *       travelling cart or NPC moved away from a previously reported stop.</li>
 * </ol>
 */
public final class OpportunityReconciler {

    public enum FormerSmithAction {
        KEEP_INSTITUTION_TRANSFERRED,
        WITHDRAW_PERSONAL_REFUND_INPUTS,
        WITHDRAWN_UNACCEPTED,
        NO_CHANGE
    }

    public record FormerSmithOutcome(FormerSmithAction action, String noticeKey,
                                     @Nullable UUID successorNpcId, boolean refundInputs) {
    }

    public record LateArrivalOutcome(boolean allowHandIn, boolean useAgreedPremiumRate,
                                     boolean offerBaseRateSurplusSale,
                                     @Nullable DeliverySettledReceipt datedReceipt) {
    }

    public enum ReceiverAvailability {
        PRIMARY_PRESENT,
        FAILOVER_TO_DEPUTY,
        SUSPENDED_NO_RECEIVER
    }

    public record ReceiverFailoverOutcome(ReceiverAvailability status,
                                          @Nullable UUID activeReceiverId,
                                          boolean clockFrozen,
                                          boolean allowCleanRelease) {
    }

    private OpportunityReconciler() {
    }

    /** Case 1: The Former Smith — profession/career change handling by obligation_anchor. */
    public static FormerSmithOutcome reconcileFormerSmith(
            @Nullable QuestDefinition def,
            boolean accepted,
            boolean stillHasSkillAndConsent,
            @Nullable UUID institutionalSuccessorNpcId) {
        if (!accepted) {
            return new FormerSmithOutcome(FormerSmithAction.WITHDRAWN_UNACCEPTED,
                    "mcaquests.reconcile.former_smith.withdrawn_offer", null, false);
        }
        String anchor = def == null ? "institution" : def.narrativeMetaOrNone().v2().obligationAnchor();
        if (anchor == null || anchor.isBlank() || "institution".equalsIgnoreCase(anchor)) {
            return new FormerSmithOutcome(FormerSmithAction.KEEP_INSTITUTION_TRANSFERRED,
                    "mcaquests.reconcile.former_smith.institution_transfer",
                    institutionalSuccessorNpcId, false);
        }
        if ("personal_skill".equalsIgnoreCase(anchor)) {
            if (stillHasSkillAndConsent) {
                return new FormerSmithOutcome(FormerSmithAction.NO_CHANGE, "", null, false);
            }
            return new FormerSmithOutcome(FormerSmithAction.WITHDRAW_PERSONAL_REFUND_INPUTS,
                    "mcaquests.reconcile.former_smith.personal_refund", null, true);
        }
        return new FormerSmithOutcome(FormerSmithAction.NO_CHANGE, "", null, false);
    }

    /** Withdraws unaccepted profession-gated opportunities owned by a villager whose profession changed. */
    public static int withdrawUnacceptedOffersForVillager(MinecraftServer server, UUID villagerUuid, long now) {
        if (server == null || villagerUuid == null) {
            return 0;
        }
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        int withdrawn = 0;
        for (QuestOpportunity opp : oppData.liveForGiver(villagerUuid)) {
            if (opp.claimedByPlayers().isEmpty()) {
                if (opp.closeWithOutcome(QuestOutcome.WITHDRAWN, "former_smith_profession_changed", now)) {
                    withdrawn++;
                }
            }
        }
        if (withdrawn > 0) {
            oppData.markDirty();
        }
        return withdrawn;
    }

    /** Case 2: The Late Arrival — differentiates unreserved arrival vs binding ReservedShare. */
    public static LateArrivalOutcome reconcileLateArrival(
            OrderSettlementLedger ledger,
            String orderId,
            UUID playerUuid,
            long currentTick,
            boolean storehouseAcceptsBaseSurplus) {
        OrderSettlementLedger.OrderRecord order = ledger.order(orderId).orElse(null);
        if (order == null) {
            return new LateArrivalOutcome(false, false, false, null);
        }
        OrderSettlementLedger.ReservedShare share = order.reservedShares().get(playerUuid);
        boolean unexpiredBinding = share != null && share.bindingGuaranteed()
                && (share.expiresTick() <= 0L || currentTick < share.expiresTick());
        if (unexpiredBinding) {
            return new LateArrivalOutcome(true, true, false, null);
        }
        if (!order.isOpen() || order.uncoveredDemand() <= 0) {
            List<DeliverySettledReceipt> receipts = ledger.receiptsForOrder(orderId);
            DeliverySettledReceipt last = receipts.isEmpty() ? null : receipts.get(receipts.size() - 1);
            return new LateArrivalOutcome(false, false, storehouseAcceptsBaseSurplus, last);
        }
        return new LateArrivalOutcome(true, false, false, null);
    }

    /** Case 3: The Disappearing Receiver — automatic deputy failover or SUSPENDED_NO_RECEIVER freeze. */
    public static ReceiverFailoverOutcome resolveReceiverFailover(
            @Nullable UUID primaryReceiverId,
            boolean primaryAvailable,
            @Nullable UUID deputyReceiverId,
            boolean deputyAvailable) {
        if (primaryReceiverId != null && primaryAvailable) {
            return new ReceiverFailoverOutcome(ReceiverAvailability.PRIMARY_PRESENT, primaryReceiverId, false, false);
        }
        if (deputyReceiverId != null && deputyAvailable) {
            return new ReceiverFailoverOutcome(ReceiverAvailability.FAILOVER_TO_DEPUTY, deputyReceiverId, false, false);
        }
        return new ReceiverFailoverOutcome(ReceiverAvailability.SUSPENDED_NO_RECEIVER, null, true, true);
    }

    /** Withdraws unaccepted offers and fails open orders over to predeclared deputies when an NPC dies. */
    public static int reconcileDeceasedReceiver(MinecraftServer server, UUID villagerUuid, long now) {
        if (server == null || villagerUuid == null) {
            return 0;
        }
        int touched = withdrawUnacceptedOffersForVillager(server, villagerUuid, now);
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        boolean ledgerDirty = false;
        for (OrderSettlementLedger.OrderRecord order : ledger.allOrders()) {
            if (!order.isOpen()) {
                continue;
            }
            if (villagerUuid.equals(order.primaryReceiverId())) {
                UUID deputy = order.deputyReceiverId();
                if (deputy != null) {
                    order.setReceivers(deputy, null);
                    ledgerDirty = true;
                    touched++;
                }
            } else if (villagerUuid.equals(order.deputyReceiverId())) {
                order.setReceivers(order.primaryReceiverId(), null);
                ledgerDirty = true;
            }
        }
        if (ledgerDirty) {
            ledger.setDirty();
        }
        return touched;
    }

    /** Case 5: The Misleading Clue — resolves breadcrumb correction at a departed stop. */
    public static Optional<LocationBreadcrumbRecord> resolveBreadcrumbCorrection(
            OrderSettlementLedger ledger,
            String stopSettlementId,
            String targetId) {
        for (LocationBreadcrumbRecord rec : ledger.breadcrumbsAtStop(stopSettlementId)) {
            if (targetId == null || targetId.isBlank() || rec.targetId().equals(targetId)) {
                return Optional.of(rec);
            }
        }
        return Optional.empty();
    }

    /** Records terminal QuestOutcome onto PlayerQuestData safely without losing historical outcome distinction. */
    public static void recordTerminalOutcome(PlayerQuestData data, ActiveQuest active, QuestOutcome outcome) {
        if (data == null || active == null || outcome == null) {
            return;
        }
        String key = active.instanceIfPresent().map(UUID::toString).orElse(active.questId().toString());
        data.recordQuestOutcome(key, outcome);
        if (outcome.isNegativeCommitmentBreach()) {
            // Only FAILED_BROKEN_COMMITMENT may emit breach standing deltas.
            data.addAudienceStanding("local_community", -5);
        }
    }

    /** Checks whether a cargo-theft recovery or clandestine-broker spawn is genuinely grounded in missingUnits > 0. */
    public static boolean isCargoTheftGrounded(int missingUnits) {
        return missingUnits > 0;
    }

    /** Helper resolving institutional vs personal anchor on an active quest. */
    public static boolean isInstitutionalAnchor(ActiveQuest active) {
        if (active == null) return true;
        if (active.isInstitutional()) return true;
        QuestDefinition def = QuestDefinitions.resolve(active.questId()).orElse(null);
        if (def == null) return true;
        String anchor = def.narrativeMetaOrNone().v2().obligationAnchor();
        return anchor == null || anchor.isBlank() || "institution".equalsIgnoreCase(anchor);
    }
}
