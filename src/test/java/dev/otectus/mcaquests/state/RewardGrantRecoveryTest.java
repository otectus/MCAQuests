package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies T1.4 reward recovery ledger, malformed held-entry validation, branch outcome row freezing,
 * and post-success idempotency tracking (HIGH-09, MED-15, MED-16, LOW-01, LOW-06).
 */
class RewardGrantRecoveryTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("grant ledger persists rows, promotes interrupted APPLYING to REVIEW on load, and prunes only paid terminal instances")
    void ledgerRoundTripAndPruning() {
        UUID liveInst = UUID.randomUUID();
        UUID paidTerminal = UUID.randomUUID();
        UUID unpaidTerminal = UUID.randomUUID();

        RewardGrantLedger ledger = new RewardGrantLedger();
        ledger.put(new RewardGrantLedger.Row(liveInst, RewardGrantLedger.Source.BASE, "", 0, "fp0",
                RewardGrantLedger.Status.APPLYING, OptionalInt.of(12), Optional.of("minecraft:emerald")));
        ledger.put(new RewardGrantLedger.Row(paidTerminal, RewardGrantLedger.Source.NODE, "branch_a", 1, "fp1",
                RewardGrantLedger.Status.PAID, OptionalInt.empty(), Optional.empty()));
        ledger.put(new RewardGrantLedger.Row(unpaidTerminal, RewardGrantLedger.Source.NODE, "branch_b", 0, "fp2",
                RewardGrantLedger.Status.UNPAID, OptionalInt.of(5), Optional.empty()));

        PlayerQuestData data = new PlayerQuestData();
        for (RewardGrantLedger.Row row : ledger.all()) {
            data.rewardGrants().put(row);
        }
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());

        assertEquals(RewardGrantLedger.Status.REVIEW,
                reloaded.rewardGrants().get(liveInst, RewardGrantLedger.Source.BASE, "", 0).orElseThrow().status(),
                "interrupted APPLYING rows must load as REVIEW rather than re-running blindly");
        assertEquals(OptionalInt.of(12),
                reloaded.rewardGrants().get(liveInst, RewardGrantLedger.Source.BASE, "", 0).orElseThrow().frozen());
        assertEquals(Optional.of("minecraft:emerald"),
                reloaded.rewardGrants().get(liveInst, RewardGrantLedger.Source.BASE, "", 0).orElseThrow().frozenItem());

        // Exceed soft cap so pruning triggers; oldest reconciled PAID terminal row must be pruned while
        // pinned live instances and unreconciled UNPAID rows are never pruned.
        for (int i = 0; i < RewardGrantLedger.SOFT_MAX_ROWS; i++) {
            reloaded.rewardGrants().put(new RewardGrantLedger.Row(
                    UUID.randomUUID(), RewardGrantLedger.Source.BASE, "", 0, "fp-fill-" + i,
                    RewardGrantLedger.Status.PAID, OptionalInt.empty(), Optional.empty()));
        }
        reloaded.rewardGrants().pruneTerminalInstances(Set.of(liveInst));
        assertTrue(reloaded.rewardGrants().get(liveInst, RewardGrantLedger.Source.BASE, "", 0).isPresent(),
                "pinned live instance row stays");
        assertTrue(reloaded.rewardGrants().get(unpaidTerminal, RewardGrantLedger.Source.NODE, "branch_b", 0).isPresent(),
                "unreconciled UNPAID row stays even when instance is no longer active");
        assertTrue(reloaded.rewardGrants().get(paidTerminal, RewardGrantLedger.Source.NODE, "branch_a", 1).isEmpty(),
                "reconciled PAID terminal row is pruned once soft cap is exceeded");
    }

    @Test
    @DisplayName("malformed held reward indices and node locators are preserved as invalid instead of coerced to index 0 (LOW-01)")
    void malformedHeldRewardsArePreservedAndFlaggedInvalid() {
        CompoundTag missingIndex = new CompoundTag();
        missingIndex.putString("quest", "test:q");
        missingIndex.putString("type", "test:reward");
        HeldQuestReward loadedMissing = HeldQuestReward.load(missingIndex).orElseThrow();
        assertFalse(loadedMissing.hasValidLocator());
        assertTrue(loadedMissing.malformedReason().contains("missing_or_invalid_index"));

        CompoundTag negativeIndex = missingIndex.copy();
        negativeIndex.putInt("index", -4);
        HeldQuestReward loadedNeg = HeldQuestReward.load(negativeIndex).orElseThrow();
        assertFalse(loadedNeg.hasValidLocator());
        assertTrue(loadedNeg.malformedReason().contains("negative_index"));

        CompoundTag wrongTypeIndex = missingIndex.copy();
        wrongTypeIndex.putString("index", "zero");
        HeldQuestReward loadedWrongType = HeldQuestReward.load(wrongTypeIndex).orElseThrow();
        assertFalse(loadedWrongType.hasValidLocator());
        assertTrue(loadedWrongType.malformedReason().contains("missing_or_invalid_index"));

        CompoundTag nodeWithoutId = missingIndex.copy();
        nodeWithoutId.putInt("index", 0);
        nodeWithoutId.putString("source", "node");
        HeldQuestReward loadedMissingNode = HeldQuestReward.load(nodeWithoutId).orElseThrow();
        assertFalse(loadedMissingNode.hasValidLocator());
        assertTrue(loadedMissingNode.malformedReason().contains("missing_node_id"));

        CompoundTag validNode = nodeWithoutId.copy();
        validNode.putString("node", "good_ending");
        validNode.putString("status", "review");
        HeldQuestReward loadedValid = HeldQuestReward.load(validNode).orElseThrow();
        assertTrue(loadedValid.hasValidLocator());
        assertEquals(RewardGrantLedger.Source.NODE, loadedValid.source());
        assertEquals("good_ending", loadedValid.nodeId());
        assertTrue(loadedValid.requiresReview());
    }

    @Test
    @DisplayName("branch outcome frozen reward terms round-trip through ActiveQuest NBT (MED-15)")
    void activeQuestFreezesNodeRewards() {
        ActiveQuest active = new ActiveQuest(ResourceLocation.fromNamespaceAndPath("test", "branch_quest"),
                UUID.randomUUID(), net.minecraft.network.chat.Component.literal("Mira"),
                null, ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 10L, java.util.List.of(), null, null);
        active.freezeNodeCurrencyReward("ending_a", 0, 24, Optional.of("minecraft:emerald"));
        active.freezeNodeReward("ending_a", 2, 1);

        ActiveQuest reloaded = ActiveQuest.load(active.save());
        assertEquals(OptionalInt.of(24), reloaded.frozenNodeReward("ending_a", 0));
        assertEquals(Optional.of("minecraft:emerald"), reloaded.frozenNodeRewardItem("ending_a", 0));
        assertEquals(OptionalInt.of(1), reloaded.frozenNodeReward("ending_a", 2));
        assertEquals(OptionalInt.empty(), reloaded.frozenNodeReward("ending_b", 0));
    }

    @Test
    @DisplayName("guarded reward runner reports UNPAID vs UNCERTAIN_EXTERNAL without masking exceptions (HIGH-09)")
    void guardedRunnerDistinguishesCleanUnpaidFromUncertainExternal() {
        RewardEconomyGuard.beginRowObservation();
        assertThrows(RewardEconomyGuard.UnpaidRewardException.class, () ->
                RewardEconomyGuard.runGuarded(null, null, "skill:smithing", true, () -> {
                    throw new RewardEconomyGuard.UnpaidRewardException("provider declined cleanly");
                }));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.UNPAID, RewardEconomyGuard.endRowObservation());

        RewardEconomyGuard.beginRowObservation();
        assertThrows(IllegalStateException.class, () ->
                RewardEconomyGuard.runGuarded(null, null, "skill:smithing", true, () -> {
                    throw new IllegalStateException("remote hook crashed mid-call");
                }));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.UNCERTAIN_EXTERNAL, RewardEconomyGuard.endRowObservation());

        RewardEconomyGuard.beginRowObservation();
        assertThrows(IllegalStateException.class, () ->
                RewardEconomyGuard.runGuarded(null, null, "recognition:smith", false, () -> {
                    throw new IllegalStateException("local validation failed before mutation");
                }));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.UNPAID, RewardEconomyGuard.endRowObservation());

        RewardEconomyGuard.beginRowObservation();
        assertEquals(RewardEconomyGuard.ExecutionOutcome.APPLIED,
                RewardEconomyGuard.runGuarded(null, null, "recognition:smith", false, () -> {}));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.APPLIED, RewardEconomyGuard.endRowObservation());
    }
}
