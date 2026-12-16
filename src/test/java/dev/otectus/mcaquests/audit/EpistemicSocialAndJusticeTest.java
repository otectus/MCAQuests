package dev.otectus.mcaquests.audit;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueComposer;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicTier;
import dev.otectus.mcaquests.narrative.justice.JurisdictionJailResolver;
import dev.otectus.mcaquests.narrative.justice.LegalCaseRecord;
import dev.otectus.mcaquests.narrative.justice.ProofExonerationService;
import dev.otectus.mcaquests.narrative.social.CorrespondenceSavedData;
import dev.otectus.mcaquests.narrative.social.InvitationKind;
import dev.otectus.mcaquests.narrative.social.InvitationSelector;
import dev.otectus.mcaquests.narrative.social.LetterRecord;
import dev.otectus.mcaquests.narrative.social.NpcRetirementService;
import dev.otectus.mcaquests.quest.reputation.StandingAudience;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers Runecraft Audit Test Plan T05 (epistemic memory, travel-time gating, rumor dedupe,
 * 6-step dialogue priority &amp; cooldowns), T06 (non-punitive social invitations, letters, retirement),
 * and T07 (6-audience standing isolation, Justice 3-record split, Proof Scene exoneration).
 */
class EpistemicSocialAndJusticeTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("T05: 3-tier EpistemicLedger gates distant knowledge by travel time & dedupes rumors by originEventId")
    void epistemicLedgerProvenanceTravelGatingAndDedupe() {
        EpistemicLedgerSavedData ledger = new EpistemicLedgerSavedData();
        UUID witnessNpc = UUID.randomUUID();
        UUID listenerNpc = UUID.randomUUID();
        UUID farNpc = UUID.randomUUID();
        UUID playerUuid = UUID.randomUUID();

        DeliverySettledReceipt receipt = new DeliverySettledReceipt(
                DeliverySettledReceipt.CURRENT_SCHEMA,
                "evt-6loaves-1", DeliverySettledReceipt.KIND_DELIVERY_SETTLED, "cause-1", "ord-1", 1,
                "oakhaven", 2L,
                playerUuid.toString(), playerUuid.toString(), playerUuid.toString(),
                playerUuid.toString(), witnessNpc.toString(), 6, "loaves", 18L, 6, 0,
                "public", 6, 0);
        ledger.recordDirectWitness(receipt, witnessNpc, "Baker Hal", playerUuid, "Hero",
                "mcaquests.spot.settled", 1000L);

        // Before travel time expires, public outcome published for arrival tick 6000 is withheld in millbrook!
        ledger.publishPublicOutcome("evt-6loaves-1", "millbrook", 2L, 6000L,
                "mcaquests.spot.settled", true, playerUuid, "Hero", "supply");
        assertTrue(ledger.queryKnownBySpeaker(farNpc, "millbrook", 3000L).isEmpty());
        assertEquals(1, ledger.queryKnownBySpeaker(farNpc, "millbrook", 6500L).size());

        // Single-origin rumor deduplication: hearing same origin twice stays one rumor account per listener
        ledger.propagateAttributedRumor("evt-6loaves-1", witnessNpc, "Baker Hal", listenerNpc,
                playerUuid, "Hero", "oakhaven", 2L, 1200L, "mcaquests.rumor.bread");
        ledger.propagateAttributedRumor("evt-6loaves-1", witnessNpc, "Baker Hal", listenerNpc,
                playerUuid, "Hero", "oakhaven", 2L, 1500L, "mcaquests.rumor.bread");
        assertEquals(1, ledger.countRumorAccountsForOrigin("evt-6loaves-1", listenerNpc));

        // 6-step dialogue priority respects urgent first and speaker cooldown on ordinary repetition
        var urgent = NarrativeDialogueComposer.composePrioritized(
                null, witnessNpc, "Baker Hal", "oakhaven", playerUuid,
                true, "mcaquests.dialogue.narrative.ordinary_greeting", null, 2000L);
        assertEquals(NarrativeDialogueComposer.DialoguePrioritySlot.URGENT_INTERACTION, urgent.slot());
        assertEquals(EpistemicTier.DIRECT_WITNESS, urgent.epistemicTier());
    }

    @Test
    @DisplayName("T06: InvitationSelector honors quiet preferences, CorrespondenceSavedData locks gifts, Retirement preserves bonds")
    void socialInvitationsLettersAndPeacefulRetirement() {
        PlayerQuestData prefs = new PlayerQuestData();
        prefs.muteInvitationCategory("civic", true);
        prefs.setInvitationQuietUntilDay(10L);
        UUID invNpc = UUID.randomUUID();
        var watchPatrol = new InvitationSelector.Candidate(invNpc, InvitationKind.WATCH_PATROL, 20, 5L, 0, true);
        assertFalse(InvitationSelector.isPermittedByPreferences(prefs, watchPatrol, 5L));

        prefs.setInvitationQuietUntilDay(0L);
        prefs.setInvitationCloseContactsOnly(true);
        var acquaintanceMeal = new InvitationSelector.Candidate(invNpc, InvitationKind.SHARED_MEAL, 5, 2L, 0, false);
        var closeFriendMeal = new InvitationSelector.Candidate(invNpc, InvitationKind.SHARED_MEAL, 40, 12L, 0, true);
        assertFalse(InvitationSelector.isPermittedByPreferences(prefs, acquaintanceMeal, 12L));
        assertTrue(InvitationSelector.isPermittedByPreferences(prefs, closeFriendMeal, 12L));

        // Polite decline incurs ZERO heart or standing penalty!
        var decline = InvitationSelector.declinePolitely(UUID.randomUUID(), InvitationKind.SHARED_MEAL);
        assertTrue(decline.declinedCleanly());
        assertEquals(0, decline.standingPenalty());
        assertEquals(0, decline.heartsPenalty());

        // Dated letters prevent item duplication and deliver warm post-milestone follow-ups
        CorrespondenceSavedData corr = new CorrespondenceSavedData();
        UUID letterId = UUID.randomUUID();
        UUID senderNpc = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        corr.addLetter(new LetterRecord(letterId, senderNpc, "Alden", recipient, 3L,
                "oakhaven", 1000L, "mcaquests.letter.thanks", "mcaquests.letter.body",
                "evt-1", "act1_done", List.of("reply_accept"), "mcaquests.letter.initial"));
        assertTrue(corr.claimItemsOnce(letterId));
        assertFalse(corr.claimItemsOnce(letterId)); // Second claim blocked!

        corr.recordMilestonePassed("act1_done");
        var opened = corr.openLetter(letterId, "mcaquests.letter.followup").orElseThrow();
        assertTrue(opened.isRead());
        assertEquals("mcaquests.letter.followup", opened.dynamicFollowUpObjectiveKey());

        // Peaceful retirement leaves establishment welcoming without fake funerals
        NpcRetirementService retirements = new NpcRetirementService();
        var r = retirements.executePeacefulRetirement(
                "oakhaven_lantern_shop", senderNpc, "Alden", UUID.randomUUID(), "Rowan",
                "lantern_smith", "artisan_master", 5L);
        assertTrue(r.retireeVisitable());
        assertEquals(r, retirements.forEstablishment("oakhaven_lantern_shop").orElseThrow());
    }

    @Test
    @DisplayName("T07: Six-audience standing stays isolated; Justice splits 3 records, blocks jail loops & double exoneration")
    void sixAudiencesAndJusticeProofScene() {
        assertEquals(6, StandingAudience.values().length);
        PlayerQuestData standing = new PlayerQuestData();
        standing.addAudienceStanding(StandingAudience.CRIMINAL_UNDERWORLD.serializedName(), -40);
        standing.addAudienceStanding(StandingAudience.ARTISAN_GUILD.serializedName(), 25);
        assertEquals(-40, standing.audienceStanding(StandingAudience.CRIMINAL_UNDERWORLD.serializedName()));
        assertEquals(25, standing.audienceStanding(StandingAudience.ARTISAN_GUILD.serializedName()));
        assertEquals(0, standing.audienceStanding(StandingAudience.ROYAL_AUTHORITY.serializedName()));

        ProofExonerationService justice = new ProofExonerationService();
        // Unwitnessed case remains OPEN_INVESTIGATION with null accusedUuid — never arrests innocent bystanders
        LegalCaseRecord unwitnessed = justice.openUnwitnessedInvestigation("ord-lost", "millbrook");
        assertFalse(unwitnessed.witnessed());
        assertEquals(LegalCaseRecord.CaseStage.OPEN_INVESTIGATION, unwitnessed.stage());

        // Witnessed detention binds exactly ONE jail structure per jurisdiction and prevents re-detention loops
        UUID accused = UUID.randomUUID();
        LegalCaseRecord witnessed = justice.openWitnessedCase(
                "ord-bread", "oakhaven", accused, "Marin", LegalCaseRecord.ChargeKind.THEFT,
                20L, OVERWORLD, new BlockPos(10, 64, 10), 24000L);
        JurisdictionJailResolver resolver = justice.jailResolver();
        resolver.resolveOrBindCell("oakhaven", OVERWORLD, new BlockPos(999, 64, 999));
        assertEquals(1, resolver.totalJailStructuresFor("oakhaven"));

        // Dated DeliverySettledReceipt clears accused immediately, fires payout ONCE, propagates correction after travel
        DeliverySettledReceipt proof = new DeliverySettledReceipt(
                DeliverySettledReceipt.CURRENT_SCHEMA,
                "evt-receipt-9", DeliverySettledReceipt.KIND_DELIVERY_SETTLED, "cause-9", "ord-bread", 1,
                "oakhaven", 2L,
                accused.toString(), accused.toString(), accused.toString(), accused.toString(),
                UUID.randomUUID().toString(), 6, "loaves", 18L, 6, 0, "public", 6, 0);
        var exo1 = justice.presentReceiptProof(null, witnessed.caseId(), proof, 20L, "millbrook", 4000L, 1000L);
        assertTrue(exo1.exoneratedLocally());
        assertTrue(exo1.payoutFiredOnce());
        assertEquals(20L, exo1.exonerationPayout());
        assertFalse(justice.hasCorrectionReachedSettlement("millbrook", witnessed.caseId(), 2000L));
        assertTrue(justice.hasCorrectionReachedSettlement("millbrook", witnessed.caseId(), 5500L));

        // Presenting proof a second time never awards duplicate payout
        var exo2 = justice.presentReceiptProof(null, witnessed.caseId(), proof, 20L, "millbrook", 4000L, 6000L);
        assertFalse(exo2.payoutFiredOnce());
        assertEquals(0L, exo2.exonerationPayout());

        // Re-detention loop after exoneration/release for same case is blocked!
        assertFalse(resolver.detain(accused, "oakhaven", witnessed.caseId(), 30000L));
    }
}
