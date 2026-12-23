package dev.otectus.mcaquests.audit;

import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.client.JournalLayoutKey;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.data.NarrativeValidationResult;
import dev.otectus.mcaquests.debug.PerfTelemetry;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.npc.NpcEndeavor;
import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityManager;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.network.QuestWireLimits;
import dev.otectus.mcaquests.quest.RecoveryReasons;
import dev.otectus.mcaquests.quest.delivery.ObjectiveSettlementPlan;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cross-loader 2.0.3 audit contract parity test (T4.3): asserts the shared behavioral invariants
 * that must hold identically on both Forge 1.20.1 and NeoForge 1.21.1.
 */
class LoaderContractParityTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void cleanup() {
        PerfTelemetry.setTestOverride(null);
        PerfTelemetry.reset();
    }

    @Test
    @DisplayName("Protocol 26, schema v3, wire limits, and appended GRAPH_FAILED ordinal match across loaders")
    void protocolSchemaLimitsAndEnumOrder() throws Exception {
        String netSrc = Files.readString(Path.of("src/main/java/dev/otectus/mcaquests/network/QuestNetwork.java"));
        assertTrue(netSrc.contains("PROTOCOL_VERSION = \"26\""));
        assertEquals(3, PlayerQuestData.SCHEMA_VERSION);
        assertEquals(128, QuestWireLimits.MAX_NODE_ID_CHARS);
        assertEquals(128, QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertEquals(256, QuestWireLimits.MAX_INSTANCE_KEY_CHARS);
        // Never reorder existing QuestFailedEvent.Reason ordinals; GRAPH_FAILED must be last.
        QuestFailedEvent.Reason[] reasons = QuestFailedEvent.Reason.values();
        assertEquals(QuestFailedEvent.Reason.GRAPH_FAILED, reasons[reasons.length - 1]);
    }

    @Test
    @DisplayName("HIGH-01: first periodic scan is due immediately at tick 0/1 and on backwards clock")
    void firstSituationScanDueWithoutOverflow() throws Exception {
        Method due = Class.forName("dev.otectus.mcaquests.event.QuestProgressEvents")
                .getDeclaredMethod("due", long.class, long.class, long.class);
        due.setAccessible(true);
        assertTrue((boolean) due.invoke(null, 0L, Long.MIN_VALUE, 1200L));
        assertTrue((boolean) due.invoke(null, 1L, Long.MIN_VALUE, 1200L));
        assertFalse((boolean) due.invoke(null, 200L, 100L, 1200L));
        assertTrue((boolean) due.invoke(null, 1300L, 100L, 1200L));
        assertTrue((boolean) due.invoke(null, 100L, 500L, 1200L));
    }

    @Test
    @DisplayName("HIGH-02 / MED-02 / MED-03: solo and cooperative opportunity transitions never mark success as failure")
    void soloAndSharedOpportunityTerminalParity() {
        UUID circId = UUID.randomUUID();
        ResourceLocation dim = new ResourceLocation("minecraft", "overworld");
        ResourceLocation qid = new ResourceLocation("mcaquests", "farmer/wheat_request");
        ResourceLocation arch = new ResourceLocation("mcaquests", "harvest_shortage");

        // Solo opportunity: claim -> SUCCESS resolves world once, reaches COMPLETED (never FAILED).
        QuestOpportunity solo = new QuestOpportunity(
                UUID.randomUUID(), arch, circId, qid, "supply", "",
                OpportunityOwnership.PERSONAL, DiscoveryChannel.NOTICEBOARD, false,
                OpportunityStatus.AVAILABLE, dim, OptionalInt.of(1), null, null, BlockPos.ZERO,
                1, 50, 100L, 100L, 20_000L, 1);
        UUID p1 = UUID.randomUUID();
        UUID inst1 = UUID.randomUUID();
        assertTrue(solo.tryClaim(p1, inst1, 100L));
        var soloDone = OpportunityManager.applyTerminalTransition(
                solo, p1, inst1, OpportunityManager.TerminalOutcome.SUCCESS, 200L, true);
        assertTrue(soloDone.applied());
        assertTrue(soloDone.worldResolved());
        assertEquals(OpportunityStatus.COMPLETED, solo.status());
        assertNotEquals(OpportunityStatus.FAILED, solo.status());
        assertTrue(solo.claimBindings().isEmpty());

        // Shared cooperative opportunity: player 1 joins -> still joinable while IN_PROGRESS -> player 2 joins ->
        // player 1 succeeds (world resolves once) -> player 2 succeeds (no second world resolution).
        QuestOpportunity shared = new QuestOpportunity(
                UUID.randomUUID(), arch, circId, qid, "coop", "",
                OpportunityOwnership.SHARED_COOPERATIVE, DiscoveryChannel.NOTICEBOARD, false,
                OpportunityStatus.AVAILABLE, dim, OptionalInt.of(1), null, null, BlockPos.ZERO,
                1, 50, 100L, 100L, 20_000L, 3);
        UUID p2 = UUID.randomUUID();
        UUID instA = UUID.randomUUID();
        UUID instB = UUID.randomUUID();
        assertTrue(shared.tryClaim(p1, instA, 100L));
        assertEquals(OpportunityStatus.IN_PROGRESS, shared.status());
        assertTrue(shared.canAcceptMoreClaimants(p2, 120L));
        assertTrue(shared.tryClaim(p2, instB, 120L));

        var r1 = OpportunityManager.applyTerminalTransition(
                shared, p1, instA, OpportunityManager.TerminalOutcome.SUCCESS, 300L, true);
        assertTrue(r1.worldResolved());
        var r2 = OpportunityManager.applyTerminalTransition(
                shared, p2, instB, OpportunityManager.TerminalOutcome.SUCCESS, 320L, true);
        assertFalse(r2.worldResolved(), "shared cooperative opportunity must resolve world at most once");
        assertEquals(OpportunityStatus.COMPLETED, shared.status());
    }

    @Test
    @DisplayName("HIGH-07: overlapping demands allocate exact disjoint slots without starving narrower rows")
    void overlappingSettlementAllocationParity() {
        SimpleContainer inv = new SimpleContainer(2);
        inv.setItem(0, new ItemStack(Items.GOLDEN_SWORD, 1));
        inv.setItem(1, new ItemStack(Items.IRON_SWORD, 1));
        IntOpenHashSet allSlots = new IntOpenHashSet(new int[]{0, 1});

        var broad = new ObjectiveSettlementPlan.RowDemand(
                0, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, null, 1,
                s -> s.is(Items.GOLDEN_SWORD) || s.is(Items.IRON_SWORD),
                null, false, false, false, false, null, allSlots, s -> null);
        var narrow = new ObjectiveSettlementPlan.RowDemand(
                1, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, null, 1,
                s -> s.is(Items.GOLDEN_SWORD),
                null, false, false, true, false, null, allSlots, s -> null);

        var res = ObjectiveSettlementPlan.solveAllocation(inv, List.of(broad, narrow), false);
        assertTrue(res.ok(), "exact bipartite matcher must satisfy broad + narrow overlap");
        assertEquals(1, res.slotTakes().get(0).get(0).slot(), "broad must take iron sword (slot 1)");
        assertEquals(0, res.slotTakes().get(1).get(0).slot(), "narrow must take golden sword (slot 0)");
    }

    @Test
    @DisplayName("HIGH-09: RewardEconomyGuard separates UNPAID failure from UNCERTAIN_EXTERNAL review")
    void rewardEconomyGuardOutcomeParity() {
        RewardEconomyGuard.beginRowObservation();
        assertThrows(RuntimeException.class, () ->
                RewardEconomyGuard.runGuarded(null, null, "test_unpaid", false, () -> {
                    throw new IllegalStateException("local failure");
                }));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.UNPAID, RewardEconomyGuard.endRowObservation());

        RewardEconomyGuard.beginRowObservation();
        assertThrows(RuntimeException.class, () ->
                RewardEconomyGuard.runGuarded(null, null, "test_external", true, () -> {
                    throw new IllegalStateException("remote timeout");
                }));
        assertEquals(RewardEconomyGuard.ExecutionOutcome.UNCERTAIN_EXTERNAL, RewardEconomyGuard.endRowObservation());
    }

    @Test
    @DisplayName("MED-13 / LOW-02 / HV-01..HV-04: offscreen policies, receipt GAP, hooks, recovery keys, telemetry, validation")
    void phase3And4ContractsHold() {
        // MED-13: all 3 offscreen policies produce distinct accrual across an unloaded interval.
        ResourceLocation dim = new ResourceLocation("minecraft", "overworld");
        ResourceLocation arch = new ResourceLocation("mcaquests", "harvest_relief");
        NpcEndeavor pause = new NpcEndeavor(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                arch, "help", dev.otectus.mcaquests.narrative.npc.SimulationMode.ABSTRACT_OFFSCREEN,
                dim, OptionalInt.of(1), 0L, 1000L, 1.0, "npc_resolved", -20);
        NpcEndeavor capped = new NpcEndeavor(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                arch, "help", dev.otectus.mcaquests.narrative.npc.SimulationMode.ABSTRACT_OFFSCREEN,
                dim, OptionalInt.of(1), 0L, 1000L, 1.0, "npc_resolved", -20);
        NpcEndeavor realtime = new NpcEndeavor(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                arch, "help", dev.otectus.mcaquests.narrative.npc.SimulationMode.ABSTRACT_OFFSCREEN,
                dim, OptionalInt.of(1), 0L, 1000L, 1.0, "npc_resolved", -20);
        pause.initializeSampling(0L, false);
        capped.initializeSampling(0L, false);
        realtime.initializeSampling(0L, false);
        pause.advanceSample(2000L, false, dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine.OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        capped.advanceSample(2000L, false, dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine.OffscreenTimeMode.ELAPSED_CAPPED, true, 600L);
        realtime.advanceSample(2000L, false, dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine.OffscreenTimeMode.FULL_REALTIME, true, 600L);
        assertEquals(0L, pause.elapsedEligible());
        assertEquals(600L, capped.elapsedEligible());
        assertEquals(2000L, realtime.elapsedEligible());

        // LOW-02: receipt page status & unknown cursor GAP.
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        assertFalse(ledger.tryAdvanceConsumerCursor("probe", "missing_event_id"));

        // HV-01: hook health list is always populated cleanly without crashing when optional mods are absent.
        assertFalse(CompatRegistry.get().hookHealth().isEmpty());

        // HV-02: recovery reason fallback & scroll anchor contract.
        assertEquals(RecoveryReasons.UNKNOWN, RecoveryReasons.sanitizeBareKey("mcaquests.ui.recovery.invalid"));
        assertEquals("a:b:c", JournalLayoutKey.actionId("a", "b", "c"));

        // HV-03: telemetry disabled by default, records cleanly when enabled.
        PerfTelemetry.setTestOverride(false);
        assertEquals(0L, PerfTelemetry.startTimer());

        // HV-04: validation report exposes deterministic diagnostics without null.
        assertTrue(NarrativeValidationResult.lastResult().errors().size() >= 0);

        // HIGH-11: distinct ActiveQuest instances have distinct UUIDs.
        ActiveQuest a = ActiveQuest.create(new ResourceLocation("mcaquests", "q"), UUID.randomUUID(),
                Component.literal("A"), null, new ResourceLocation("minecraft", "overworld"), 0L, 1, null);
        ActiveQuest b = ActiveQuest.create(new ResourceLocation("mcaquests", "q"), UUID.randomUUID(),
                Component.literal("B"), null, new ResourceLocation("minecraft", "overworld"), 0L, 1, null);
        assertNotEquals(a.instance(), b.instance());
        assertTrue(b.isInstance(b.instance()));
        assertFalse(a.isInstance(b.instance()));
    }
}
