package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ProtectEntityObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.DeadGiversData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies unified protection/escort death reconciliation, pinned offline death watches,
 * and atomic receiver succession (MED-05, MED-06, MED-18 / T2.2).
 */
class TargetDeathReconcilerTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static QuestDefinition def(List<QuestObjective> objectives) {
        GiverSpec giver = new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE);
        return new QuestDefinition(new ResourceLocation("test", "protect_escort"), true, 1,
                Optional.empty(), Optional.empty(), RepeatRule.DEFAULT, giver, Map.of(),
                objectives, List.of(), TurnInSpec.DEFAULT, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE);
    }

    private static ActiveQuest activeQuest(UUID giverUuid, int objectiveCount) {
        return ActiveQuest.create(new ResourceLocation("test", "protect_escort"), giverUuid,
                Component.literal("Parent"), null, new ResourceLocation("minecraft", "overworld"),
                100L, java.util.OptionalLong.empty(), java.util.OptionalInt.empty(),
                objectiveCount, null, null);
    }

    @Test
    @DisplayName("inactive graph objectives and waiting journey stages are never failed by target death (MED-05)")
    void inactiveGraphAndWaitingJourneyIgnored() {
        UUID giver = UUID.randomUUID();
        UUID child = UUID.randomUUID();
        ProtectEntityObjective protect = new ProtectEntityObjective(VillagerTarget.SELF, 200, false, 16, true);
        QuestDefinition q = def(List.of(protect));
        ActiveQuest active = activeQuest(giver, 1);
        active.progress(0).setTargetUuid(child);

        // Excluded from active graph indices -> NONE
        TargetDeathReconciler.Evaluation inactiveGraph = TargetDeathReconciler.evaluate(
                active, q, Set.of(), i -> false, c -> OptionalLong.of(200L));
        assertEquals(TargetDeathReconciler.ActionKind.NONE, inactiveGraph.kind());

        // Waiting in a later journey stage -> NONE
        TargetDeathReconciler.Evaluation waitingJourney = TargetDeathReconciler.evaluate(
                active, q, Set.of(0), i -> true, c -> OptionalLong.of(200L));
        assertEquals(TargetDeathReconciler.ActionKind.NONE, waitingJourney.kind());

        // Active graph + active journey -> FAIL_PROTECT
        TargetDeathReconciler.Evaluation activeEval = TargetDeathReconciler.evaluate(
                active, q, Set.of(0), i -> false, c -> OptionalLong.of(200L));
        assertEquals(TargetDeathReconciler.ActionKind.FAIL_PROTECT, activeEval.kind());
    }

    @Test
    @DisplayName("staged escort fails only when engaged; unresolved transaction faults block death failure")
    void stagedEscortAndTransactionHoldGuards() {
        UUID giver = UUID.randomUUID();
        UUID escortee = UUID.randomUUID();
        LocationAnchor anchor = new LocationAnchor(LocationAnchor.Type.HOME_VILLAGE, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                LocationAnchor.Selection.NEAREST_TO_GIVER);
        EscortEntityObjective staged = new EscortEntityObjective(
                VillagerTarget.SELF, anchor, 6, false, true, 6, Optional.of(true), Optional.empty());
        QuestDefinition q = def(List.of(staged));
        ActiveQuest active = activeQuest(giver, 1);
        ObjectiveProgress p = active.progress(0);
        p.setTargetUuid(escortee);

        // Phase A (not engaged yet) -> NONE
        assertEquals(TargetDeathReconciler.ActionKind.NONE, TargetDeathReconciler.evaluate(
                active, q, Set.of(0), i -> false, c -> OptionalLong.of(250L)).kind());

        // Phase B (engaged) -> FAIL_ESCORT
        p.extra().putBoolean("engaged", true);
        assertEquals(TargetDeathReconciler.ActionKind.FAIL_ESCORT, TargetDeathReconciler.evaluate(
                active, q, Set.of(0), i -> false, c -> OptionalLong.of(250L)).kind());

        // Held for unresolved transaction -> NONE
        active.setTransactionFault("ambiguous hand-over");
        assertEquals(TargetDeathReconciler.ActionKind.NONE, TargetDeathReconciler.evaluate(
                active, q, Set.of(0), i -> false, c -> OptionalLong.of(250L)).kind());
    }

    @Test
    @DisplayName("DeadGiversData target_watches pins confirmed death evidence past 20-day retention and never guesses absence (MED-06)")
    void deadGiversWatchesPinOfflineDeaths() {
        DeadGiversData store = new DeadGiversData();
        UUID instance = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        UUID aliveUnloaded = UUID.randomUUID();

        store.watchTarget(instance, target, 100L);
        assertTrue(store.confirmedDeathTick(target, instance, 100L).isEmpty(), "live watched target is not dead");
        assertTrue(store.confirmedDeathTick(aliveUnloaded, instance, 100L).isEmpty(), "unloaded absence is never death");

        store.record(target, 500L);
        // Advance far beyond 20-day general retention by recording another unrelated death much later.
        store.record(UUID.randomUUID(), 500L + DeadGiversData.RETENTION_TICKS + 10_000L);

        DeadGiversData reloaded = DeadGiversData.load(store.save(new CompoundTag()));
        assertEquals(OptionalLong.of(500L), reloaded.confirmedDeathTick(target, instance, 100L),
                "pinned target_watch must preserve confirmed death evidence across restart and past retention");
        assertTrue(reloaded.isDead(target));

        reloaded.releaseWatch(instance);
        assertTrue(reloaded.confirmedDeathTick(target, instance, 100L).isEmpty(),
                "releasing watch after reconciliation clears pinned evidence");
    }

    @Test
    @DisplayName("atomic receiver succession copies deputy name, clears dead primary without deputy, and bumps revision once (MED-18)")
    void atomicReceiverSuccession() {
        UUID primary = UUID.randomUUID();
        UUID deputy = UUID.randomUUID();
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        OrderSettlementLedger.OrderRecord order = ledger.openOrUpdateOrder(
                "ord-1", "pantry:1", "food_shortage", "minecraft:overworld|1",
                new ResourceLocation("minecraft", "overworld"),
                "minecraft:bread",
                "bread",
                1, OrderSettlementLedger.ContractClass.RECURRING,
                OrderSettlementLedger.LossBearer.SETTLEMENT,
                2, 10, 1, 0, 2, 6, 2, 1, 1, true, true,
                primary, deputy, "institution", 1L, 4L).orElseThrow();

        order.setReceiversWithNames(primary, "Clara", deputy, "Bram");
        int revBefore = order.revision();

        // Primary dies -> deputy promoted with name, deputy cleared, revision incremented once.
        assertTrue(order.onReceiverDeceased(primary));
        assertEquals(deputy, order.primaryReceiverId());
        assertEquals("Bram", order.primaryReceiverName());
        assertNull(order.deputyReceiverId());
        assertEquals("", order.deputyReceiverName());
        assertEquals(revBefore + 1, order.revision());

        // Promoted primary dies with NO deputy -> cleared to null/"" so next local observation rebinds.
        assertTrue(order.onReceiverDeceased(deputy));
        assertNull(order.primaryReceiverId());
        assertEquals("", order.primaryReceiverName());
        assertNull(order.deputyReceiverId());
        assertEquals("", order.deputyReceiverName());
        assertEquals(revBefore + 2, order.revision());

        // Unrelated death -> no-op.
        assertFalse(order.onReceiverDeceased(UUID.randomUUID()));
    }
}
