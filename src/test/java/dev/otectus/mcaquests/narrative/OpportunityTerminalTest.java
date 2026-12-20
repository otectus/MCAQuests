package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityManager;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests unified terminal dispatch, exact claim bindings, expiry intake closure, and cooperative semantics (T1.3). */
class OpportunityTerminalTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation ARCH = new ResourceLocation("mcaquests", "shortage_relief");
    private static final ResourceLocation QUEST = new ResourceLocation("mcaquests", "farmer_wheat_delivery");

    private static QuestOpportunity shared(long expiresAt, int maxParticipants) {
        return new QuestOpportunity(
                UUID.randomUUID(), ARCH, UUID.randomUUID(), QUEST,
                "supply", "food_group", OpportunityOwnership.SHARED_COOPERATIVE, DiscoveryChannel.NOTICEBOARD,
                false, OpportunityStatus.AVAILABLE, OVERWORLD, OptionalInt.of(1),
                null, UUID.randomUUID(), BlockPos.ZERO, 2, 60, 100L, 100L, expiresAt, maxParticipants);
    }

    @Test
    @DisplayName("solo completion resolves the world once as COMPLETED and duplicate callback does not resolve again")
    void soloCompletionResolvesOnceAndNeverFails() {
        QuestOpportunity opp = new QuestOpportunity(
                UUID.randomUUID(), ARCH, UUID.randomUUID(), QUEST,
                "solo", "", OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER,
                false, OpportunityStatus.AVAILABLE, OVERWORLD, OptionalInt.of(1),
                null, UUID.randomUUID(), BlockPos.ZERO, 2, 50, 100L, 100L, 5000L, 1);
        UUID player = UUID.randomUUID();
        UUID inst = UUID.randomUUID();
        assertTrue(opp.tryClaim(player, inst, 200L));

        var first = OpportunityManager.applyTerminalTransition(
                opp, player, inst, OpportunityManager.TerminalOutcome.SUCCESS, 300L, true);
        assertTrue(first.applied());
        assertTrue(first.worldResolved());
        assertEquals(OpportunityStatus.COMPLETED, opp.status());
        assertTrue(opp.claimedByPlayers().isEmpty());
        assertTrue(opp.activeQuestInstances().isEmpty());
        assertTrue(opp.claimBindings().isEmpty());

        var duplicate = OpportunityManager.applyTerminalTransition(
                opp, player, inst, OpportunityManager.TerminalOutcome.SUCCESS, 301L, true);
        assertFalse(duplicate.worldResolved(), "duplicate terminal callback must never advance the world twice");
        assertEquals(OpportunityStatus.COMPLETED, opp.status());
    }

    @Test
    @DisplayName("two cooperative participants resolve the world once while keeping the second participant's binding intact until they finish")
    void cooperativeParticipantsResolveWorldOnceAndReleaseOwnInstances() {
        QuestOpportunity opp = shared(5000L, 3);
        UUID p1 = UUID.randomUUID(), i1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID(), i2 = UUID.randomUUID();

        assertTrue(opp.tryClaim(p1, i1, 200L));
        assertTrue(opp.tryClaim(p2, i2, 205L));
        assertEquals(2, opp.claimBindings().size());

        // Claim bindings round-trip through NBT cleanly.
        QuestOpportunity reloaded = QuestOpportunity.load(opp.save());
        assertEquals(2, reloaded.claimBindings().size());

        var r1 = OpportunityManager.applyTerminalTransition(
                reloaded, p1, i1, OpportunityManager.TerminalOutcome.SUCCESS, 400L, true);
        assertTrue(r1.worldResolved());
        assertEquals(OpportunityStatus.COMPLETED, reloaded.status());
        assertFalse(reloaded.activeQuestInstances().contains(i1));
        assertTrue(reloaded.activeQuestInstances().contains(i2), "sibling instance must survive first completion");
        assertTrue(reloaded.claimedByPlayers().contains(p2));

        var r2 = OpportunityManager.applyTerminalTransition(
                reloaded, p2, i2, OpportunityManager.TerminalOutcome.SUCCESS, 450L, true);
        assertTrue(r2.applied());
        assertFalse(r2.worldResolved(), "second participant completion must not trigger a second world resolution");
        assertTrue(reloaded.claimedByPlayers().isEmpty());
        assertTrue(reloaded.activeQuestInstances().isEmpty());
    }

    @Test
    @DisplayName("abandon and profession withdrawal release exact (player, instance) pairs without touching siblings")
    void abandonAndWithdrawReleaseExactBindingsAndRespectExpiryAndParent() {
        QuestOpportunity opp = shared(1000L, 2);
        UUID p1 = UUID.randomUUID(), i1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID(), i2 = UUID.randomUUID();
        assertTrue(opp.tryClaim(p1, i1, 200L));
        assertTrue(opp.tryClaim(p2, i2, 210L));

        // P1 abandons -> P2 remains active and bound.
        var ab = OpportunityManager.applyTerminalTransition(
                opp, p1, i1, OpportunityManager.TerminalOutcome.ABANDON, 300L, true);
        assertTrue(ab.applied());
        assertFalse(opp.claimedByPlayers().contains(p1));
        assertFalse(opp.activeQuestInstances().contains(i1));
        assertTrue(opp.claimedByPlayers().contains(p2));
        assertTrue(opp.activeQuestInstances().contains(i2));

        // P2 withdraws after expiry -> opportunity expires instead of reopening to AVAILABLE.
        var wd = OpportunityManager.applyTerminalTransition(
                opp, p2, i2, OpportunityManager.TerminalOutcome.WITHDRAW, 1500L, true);
        assertTrue(wd.applied());
        assertTrue(opp.claimedByPlayers().isEmpty());
        assertTrue(opp.activeQuestInstances().isEmpty());
        assertEquals(OpportunityStatus.EXPIRED, opp.status(), "withdrawing after expiry must close as EXPIRED");

        // Unexpired withdrawal with live parent reopens to AVAILABLE; with dead parent retires.
        QuestOpportunity liveOpp = shared(5000L, 1);
        UUID p3 = UUID.randomUUID(), i3 = UUID.randomUUID();
        assertTrue(liveOpp.tryClaim(p3, i3, 200L));
        OpportunityManager.applyTerminalTransition(
                liveOpp, p3, i3, OpportunityManager.TerminalOutcome.WITHDRAW, 300L, true);
        assertEquals(OpportunityStatus.AVAILABLE, liveOpp.status());

        assertTrue(liveOpp.tryClaim(p3, i3, 310L));
        OpportunityManager.applyTerminalTransition(
                liveOpp, p3, i3, OpportunityManager.TerminalOutcome.WITHDRAW, 320L, false);
        assertEquals(OpportunityStatus.RETIRED, liveOpp.status());
    }

    @Test
    @DisplayName("expired shared opportunity rejects new claimants while keeping incumbent bindings intact")
    void expiredSharedOpportunityClosesIntake() {
        QuestOpportunity opp = shared(1000L, 3);
        UUID incumbent = UUID.randomUUID(), incInst = UUID.randomUUID();
        UUID newcomer = UUID.randomUUID(), newInst = UUID.randomUUID();

        assertTrue(opp.tryClaim(incumbent, incInst, 500L));
        assertFalse(opp.canAcceptMoreClaimants(newcomer, 1000L));
        assertFalse(opp.tryClaim(newcomer, newInst, 1000L), "expired shared row must refuse new claimants");
        assertTrue(opp.claimedByPlayers().contains(incumbent));
        assertTrue(opp.activeQuestInstances().contains(incInst));
    }

    @Test
    @DisplayName("failure only marks opportunity FAILED when the last active claimant fails")
    void failureOnlyTerminalWhenLastClaimantFails() {
        QuestOpportunity opp = shared(5000L, 2);
        UUID p1 = UUID.randomUUID(), i1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID(), i2 = UUID.randomUUID();
        assertTrue(opp.tryClaim(p1, i1, 200L));
        assertTrue(opp.tryClaim(p2, i2, 210L));

        OpportunityManager.applyTerminalTransition(
                opp, p1, i1, OpportunityManager.TerminalOutcome.FAILURE, 300L, true);
        assertTrue(opp.status().isLive(), "other claimant is still active");
        assertEquals(1, opp.claimedByPlayers().size());

        OpportunityManager.applyTerminalTransition(
                opp, p2, i2, OpportunityManager.TerminalOutcome.FAILURE, 350L, true);
        assertEquals(OpportunityStatus.FAILED, opp.status());
        assertTrue(opp.claimedByPlayers().isEmpty());
        assertTrue(opp.activeQuestInstances().isEmpty());
    }

    @Test
    @DisplayName("legacy saves without claim_bindings never guess pairing by set order and recover only from matching active copies")
    void legacyBindingsRecoverExplicitlyWithoutGuessing() {
        QuestOpportunity opp = shared(5000L, 2);
        UUID p1 = UUID.randomUUID(), i1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID(), i2 = UUID.randomUUID();
        opp.tryClaim(p1, i1, 200L);
        opp.tryClaim(p2, i2, 201L);

        // Strip claim_bindings to simulate a pre-2.0.3 save.
        CompoundTag legacyTag = opp.save();
        legacyTag.remove("claim_bindings");
        QuestOpportunity loaded = QuestOpportunity.load(legacyTag);
        assertTrue(loaded.claimBindings().isEmpty(), "must not fabricate pairings from set order");
        assertEquals(2, loaded.claimedByPlayers().size());
        assertEquals(2, loaded.activeQuestInstances().size());

        // Reconcile one verified active copy.
        assertTrue(loaded.reconcileLegacyBinding(p1, i1));
        assertEquals(1, loaded.claimBindings().size());
        assertTrue(loaded.releaseClaim(p1, i1, 300L));
        assertTrue(loaded.activeQuestInstances().contains(i2));
    }
}
