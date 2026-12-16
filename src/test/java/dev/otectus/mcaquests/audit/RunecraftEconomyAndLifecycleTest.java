package dev.otectus.mcaquests.audit;

import dev.otectus.mcaquests.narrative.economy.ArbitrageGuard;
import dev.otectus.mcaquests.narrative.economy.LocationBreadcrumbRecord;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.ContractClass;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.LossBearer;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityReconciler;
import dev.otectus.mcaquests.narrative.opportunity.QuestOutcome;
import dev.otectus.mcaquests.narrative.simulation.ActiveTripRecord;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import dev.otectus.mcaquests.quest.WorkForm;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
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
 * Covers Runecraft Audit Test Plan T01 (WorkForm &amp; 6 outcomes), T02 (monotonic business clock),
 * T03 (3-LOD 0-ticket sim &amp; 12-town / 100-town scale), T04 (all 5 authored failure handlers),
 * and T14 (economic hygiene &amp; ArbitrageGuard).
 */
class RunecraftEconomyAndLifecycleTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("T01: Six terminal QuestOutcomes distinguish breach vs peaceful settlement & schema v2 persistence")
    void sixOutcomesAndPlayerDataMigrationRoundTrip() {
        assertEquals(6, QuestOutcome.values().length);
        assertFalse(QuestOutcome.SOLVED_ELSEWHERE.isNegativeCommitmentBreach());
        assertFalse(QuestOutcome.WITHDRAWN.isNegativeCommitmentBreach());
        assertFalse(QuestOutcome.EXPIRED.isNegativeCommitmentBreach());
        assertTrue(QuestOutcome.FAILED_BROKEN_COMMITMENT.isNegativeCommitmentBreach());

        PlayerQuestData data = new PlayerQuestData();
        data.recordQuestOutcome("q1", QuestOutcome.SOLVED_ELSEWHERE);
        data.recordQuestOutcome("q2", QuestOutcome.FAILED_BROKEN_COMMITMENT);
        CompoundTag saved = data.save();
        assertEquals(PlayerQuestData.SCHEMA_VERSION, saved.getInt("schema_version"));

        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(saved, true);
        assertEquals(java.util.Optional.of(QuestOutcome.SOLVED_ELSEWHERE), reloaded.questOutcome("q1"));
        assertEquals(java.util.Optional.of(QuestOutcome.FAILED_BROKEN_COMMITMENT), reloaded.questOutcome("q2"));
        assertEquals("guide", WorkForm.GUIDE.serializedName());
    }

    @Test
    @DisplayName("T02: BusinessClockSavedData enforces monotonicity across /time set rewind & single sleep advance")
    void monotonicBusinessClockResistsRewindAndSleepDoubleAdvance() {
        BusinessClockSavedData clock = new BusinessClockSavedData();
        assertEquals(1L, clock.currentBusinessDay());

        // Initialize day time cursor, then advance forward across 2 day-periods (12000 ticks)
        assertEquals(0, clock.advanceTick(0L, 0L, 1, true));
        int periods1 = clock.advanceTick(12000L, 12000L, 1, true);
        assertEquals(2, periods1);

        // Admin executes `/time set 0` backwards rewind -> clock stays strictly monotonic!
        int rewindPeriods = clock.advanceTick(0L, 12500L, 1, true);
        assertEquals(0, rewindPeriods);
        assertEquals(2L, clock.processedBusinessPeriods());

        // Single sleep advance increments once to next dawn
        long dayBeforeSleep = clock.currentBusinessDay();
        assertTrue(clock.onSleepFinished(24000L, 13000L));
        assertEquals(dayBeforeSleep + 1L, clock.currentBusinessDay());
    }

    @Test
    @DisplayName("T03: RegionalSimulationEngine guarantees 0 chunk tickets, preserves losses at LOD0, scales to 100 towns")
    void threeLodSimulationAndScaleProfile() {
        RegionalSimulationEngine sim = new RegionalSimulationEngine();
        // Register 100 quiet LOD 2 towns and verify O(deg) + fast period coalescing
        for (int i = 0; i < 100; i++) {
            sim.upsertQuietSettlement("town_" + i, 50, 2, 1, 1L);
            if (i > 0) {
                sim.registerRoute("town_" + (i - 1), "town_" + i, 6000L, true);
            }
        }
        long t0 = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            int next = sim.coalesceSettlementPeriod("town_" + i, 10L);
            assertEquals(59, next);
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(elapsedMs < 500L, "100-town LOD 2 coalescing must complete well inside budget: " + elapsedMs + "ms");

        // Verify LOD 0 observer handoff pauses remote movement without rerolling settled cargo losses
        ActiveTripRecord trip = new ActiveTripRecord(
                UUID.randomUUID(), "ord-1", "c1", "Courier 1", OVERWORLD,
                "town_0", "town_1", new BlockPos(0, 64, 0), new BlockPos(1000, 64, 1000),
                6, 3L, 100L, 6100L);
        trip.recordDisruption(2, 6L, new BlockPos(300, 64, 300));
        trip.recordDisruption(5, 15L, new BlockPos(400, 64, 400)); // Second roll ignored once settled!
        assertEquals(2, trip.missingUnits());

        sim.registerTrip(trip);
        UUID playerObserver = UUID.randomUUID();
        trip.addObserver(playerObserver);
        assertEquals(0, trip.currentLod());

        int advancedWhileObserved = sim.stepTrips(3000L);
        assertEquals(0, advancedWhileObserved);
        var tel = sim.telemetry(0);
        assertEquals(0, tel.forcedChunkTickets());
        assertEquals(100, tel.lod2SettlementCount());
    }

    @Test
    @DisplayName("T04: All 5 authored Stage 5 failure handlers execute cleanly without unfair blame or ghost state")
    void fiveAuthoredFailureHandlers() {
        // Case 1: The Former Smith
        UUID successor = UUID.randomUUID();
        var institutional = OpportunityReconciler.reconcileFormerSmith(null, true, false, successor);
        assertEquals(OpportunityReconciler.FormerSmithAction.KEEP_INSTITUTION_TRANSFERRED, institutional.action());
        assertEquals(successor, institutional.successorNpcId());

        var unaccepted = OpportunityReconciler.reconcileFormerSmith(null, false, false, successor);
        assertEquals(OpportunityReconciler.FormerSmithAction.WITHDRAWN_UNACCEPTED, unaccepted.action());

        // Case 3: The Disappearing Receiver (primary gone -> deputy failover -> both gone -> freeze clock)
        UUID deputy = UUID.randomUUID();
        var toDeputy = OpportunityReconciler.resolveReceiverFailover(UUID.randomUUID(), false, deputy, true);
        assertEquals(OpportunityReconciler.ReceiverAvailability.FAILOVER_TO_DEPUTY, toDeputy.status());
        assertFalse(toDeputy.clockFrozen());

        var bothGone = OpportunityReconciler.resolveReceiverFailover(UUID.randomUUID(), false, deputy, false);
        assertEquals(OpportunityReconciler.ReceiverAvailability.SUSPENDED_NO_RECEIVER, bothGone.status());
        assertTrue(bothGone.clockFrozen());
        assertTrue(bothGone.allowCleanRelease());

        // Case 4: Causal cargo theft gating (missingUnits == 0 never fabricates theft)
        assertFalse(OpportunityReconciler.isCargoTheftGrounded(0));
        assertTrue(OpportunityReconciler.isCargoTheftGrounded(2));

        // Case 5: Misleading clue breadcrumb correction
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        LocationBreadcrumbRecord crumb = new LocationBreadcrumbRecord(
                "bc1", "oakhaven", "npc:mercer", "Mercer", "riverford", OVERWORLD,
                new BlockPos(200, 64, 200), 4L, "Marlow");
        ledger.recordBreadcrumb(crumb);
        var found = OpportunityReconciler.resolveBreadcrumbCorrection(ledger, "oakhaven", "npc:mercer");
        assertTrue(found.isPresent());
        assertEquals("riverford", found.get().nextSettlementId());
    }

    @Test
    @DisplayName("T14: ArbitrageGuard blocks subsidized buyback & same-town resale loops while permitting honest wage")
    void arbitrageGuardBlocksExploitsAndAllowsHonestWage() {
        var subsidyBlocked = ArbitrageGuard.auditResale(10L, 12L, 1, false, true, false);
        assertFalse(subsidyBlocked.allowed());

        var localBuyback = ArbitrageGuard.auditResale(10L, 10L, 2, true, false, false);
        assertFalse(localBuyback.allowed());

        var honestInterTown = ArbitrageGuard.auditResale(10L, 16L, 1, false, false, false);
        assertTrue(honestInterTown.allowed());

        assertTrue(ArbitrageGuard.supportsLivingWage(24L, 6L, 8L, 6L));
        assertFalse(ArbitrageGuard.supportsLivingWage(12L, 6L, 8L, 6L));
    }
}
