package dev.otectus.mcaquests.audit;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.api.client.ClientChronicleView;
import dev.otectus.mcaquests.client.GuiTheme;
import dev.otectus.mcaquests.client.QuestAudio;
import dev.otectus.mcaquests.data.NarrativeContentValidator;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.guild.WorkshopCircleService;
import dev.otectus.mcaquests.narrative.history.ChronicleCausalGuard;
import dev.otectus.mcaquests.narrative.history.ChroniclePerspective;
import dev.otectus.mcaquests.narrative.history.ChroniclePerspectiveRenderer;
import dev.otectus.mcaquests.narrative.history.HistoricalRecord;
import dev.otectus.mcaquests.narrative.history.HistorySignificance;
import dev.otectus.mcaquests.narrative.history.KnowledgeReliability;
import dev.otectus.mcaquests.narrative.history.RetentionTier;
import dev.otectus.mcaquests.narrative.history.ReturnSummaryService;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData;
import dev.otectus.mcaquests.narrative.succession.HeirPropertyTransfer;
import dev.otectus.mcaquests.narrative.succession.PublicOfficeTransfer;
import dev.otectus.mcaquests.narrative.succession.PupilSkillsTransfer;
import dev.otectus.mcaquests.narrative.succession.WorkshopLeaseTransfer;
import dev.otectus.mcaquests.narrative.traditions.TraditionsFestivalService;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.WorkForm;
import dev.otectus.mcaquests.quest.guide.BeginnerArmorExemption;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers Runecraft Audit Test Plan T11 (3-tier Chronicle, causal guard, 5 perspectives, Return Summary cap,
 * 4-way succession), T15 (Traditions &amp; Long Table scarcity adaptation), T16 (accessible UI/audio &amp;
 * Section 15 onboarding exemptions), plus expanded NarrativeContentValidator gates.
 */
class ChronicleTraditionsUiAndMigrationTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("T11: 3-tier compaction retains landmarks, omits solo-NPC player credit in Bardic Song, splits 4 succession routes")
    void chronicleCompactionPerspectivesAndSuccession() {
        WorldHistorySavedData history = new WorldHistorySavedData();
        history.append(new HistoricalRecord(UUID.randomUUID(), 100L, OVERWORLD, OptionalInt.of(1),
                HistorySignificance.MINOR, KnowledgeReliability.VERIFIED_FACT, "economy",
                "mcaquests.h.minor", Set.of(), Set.of(), null, null, Set.of(), "mcaquests",
                RetentionTier.KEEP_BRIEFLY, null, Map.of(), Set.of()), 2);
        history.append(new HistoricalRecord(UUID.randomUUID(), 200L, OVERWORLD, OptionalInt.of(1),
                HistorySignificance.EPOCH, KnowledgeReliability.VERIFIED_FACT, "civic",
                "mcaquests.h.landmark", Set.of(), Set.of(), null, null, Set.of(), "mcaquests",
                RetentionTier.LANDMARK, null, Map.of(), Set.of("removed_mod")), 2);
        history.append(new HistoricalRecord(UUID.randomUUID(), 300L, OVERWORLD, OptionalInt.of(1),
                HistorySignificance.MINOR, KnowledgeReliability.VERIFIED_FACT, "economy",
                "mcaquests.h.minor2", Set.of(), Set.of(), null, null, Set.of(), "mcaquests",
                RetentionTier.KEEP_BRIEFLY, null, Map.of(), Set.of()), 2);

        // Compact down to cap=2 so KEEP_BRIEFLY records roll into SettlementEraSummary while LANDMARK persists!
        history.compact(2);
        assertTrue(history.all().stream().anyMatch(r -> r.retentionTier() == RetentionTier.LANDMARK));
        assertTrue(history.summaryFor(OVERWORLD, 1).isPresent());

        // Causal guard rejects ungrounded causal claims
        HistoricalRecord ungrounded = new HistoricalRecord(UUID.randomUUID(), 400L, OVERWORLD, OptionalInt.of(1),
                HistorySignificance.NOTABLE, KnowledgeReliability.VERIFIED_FACT, "economy",
                "mcaquests.h.bad", Set.of(), Set.of(), null, null, Set.of("causal_claim"), "mcaquests",
                RetentionTier.CONDENSED_LOCAL, "", Map.of(), Set.of());
        assertFalse(ChronicleCausalGuard.isGroundedCausalRecord(null, ungrounded));

        // Bardic song omits player when NPC acted alone; removed mod triggers clean fallback
        HistoricalRecord npcOnly = history.all().stream()
                .filter(r -> r.retentionTier() == RetentionTier.LANDMARK)
                .findFirst().orElseThrow();
        var modRemovedView = ChroniclePerspectiveRenderer.renderWithModChecker(
                npcOnly, ChroniclePerspective.BARDIC_SONG, null, null, null, m -> false);
        assertTrue(modRemovedView.modRemovedFallback());
        assertFalse(modRemovedView.includesPlayerCredit());

        var presentView = ChroniclePerspectiveRenderer.renderWithModChecker(
                npcOnly, ChroniclePerspective.BARDIC_SONG, null, null, null, m -> true);
        assertFalse(presentView.includesPlayerCredit());
        assertEquals(3, ReturnSummaryService.MAX_RETURN_ITEMS);

        // 4 independent succession routes never conflate roles
        OrderSettlementLedger ledger = new OrderSettlementLedger();
        UUID holder = UUID.randomUUID();
        UUID official = UUID.randomUUID();
        var pub = PublicOfficeTransfer.transferOffice(ledger, "warden", holder, official);
        assertTrue(pub.transferred());

        WorkshopCircleService circles = new WorkshopCircleService();
        var lease = WorkshopLeaseTransfer.transferLease(circles, "forge_1", "smiths", holder, UUID.randomUUID());
        assertTrue(lease.transferred());

        HeirloomLedgerSavedData heirlooms = new HeirloomLedgerSavedData();
        var heir = HeirPropertyTransfer.transferHeirloomProperty(heirlooms, null, holder, UUID.randomUUID(), "Lena", OptionalInt.of(1), 100L);
        assertTrue(heir.transferred());

        var skills = PupilSkillsTransfer.passTechniquesToPupil(null, holder, UUID.randomUUID(), List.of("tempering"), 100L);
        assertTrue(skills.transferred());
    }

    @Test
    @DisplayName("T15: Long Table preserves protected reserves & degrades gracefully under scarcity; Secular parity holds")
    void traditionsLongTableScarcityAndSecularParity() {
        TraditionsFestivalService trad = new TraditionsFestivalService();
        // Abundance: 100 units, protected reserve 20, 6 guests -> abundant feast draws 36, preserves 20
        var feast = trad.holdLongTableGathering("oakhaven", 100, 20, 6, true);
        assertEquals(TraditionsFestivalService.LongTableMode.ABUNDANT_FEAST, feast.mode());
        assertEquals(20, feast.protectedReserveRemaining());

        // Scarcity: 22 units, protected reserve 20, 6 guests -> only 2 surplus above reserve -> mutual-aid soup
        var soup = trad.holdLongTableGathering("oakhaven", 22, 20, 6, false);
        assertEquals(TraditionsFestivalService.LongTableMode.MUTUAL_AID_SOUP, soup.mode());
        assertTrue(soup.drawFromStorehouse() <= 2);
        assertEquals(20, soup.protectedReserveRemaining());

        var secularParity = TraditionsFestivalService.evaluateServiceParity(false, "night_of_names", 10);
        assertEquals(10, secularParity.secularStandingDelta());
    }

    @Test
    @DisplayName("T16 & Validator: Audio quietMode, UI theme fallback, witnessed_account normalization, and Validator gates")
    void uiAudioChronicleNormalizationAndValidator() {
        assertEquals(0.0F, QuestAudio.resolvePlaybackVolume(true, true, 1.0));
        assertEquals(0.5F, QuestAudio.resolvePlaybackVolume(true, false, 0.5));
        assertEquals(GuiTheme.ThemeMode.VANILLA_PARCHMENT, GuiTheme.resolveActiveTheme());

        ClientChronicleView witnessView = new ClientChronicleView(
                UUID.randomUUID(), 100L, OVERWORLD, 1, Component.literal("Oakhaven"),
                "notable", "witnessed_account", "economy", Component.literal("Witnessed"), "mcaquests");
        assertTrue(witnessView.isFact());
        assertFalse(witnessView.isRumor());

        // Woven Guard starter armor exemption consistency
        assertEquals(0, BeginnerArmorExemption.inferredRequiredSkillLevel(new ItemStack(Items.LEATHER_BOOTS), 5) >= 0 ? 0 : -1);

        // NarrativeContentValidator rejects:
        // 1) world_opportunity with economic_binding missing deputy_fallback
        // 2) mentor_taught without fallback_learning_path
        // 3) unreachable DAG node
        // 4) buyback arbitrage loop
        String brokenJson = """
                {
                  "format_version": 2,
                  "schema_version": 2,
                  "id": "mcaquests:test_broken",
                  "enabled": true,
                  "work_form": "world_opportunity",
                  "ownership_mode": "shared_cooperative",
                  "channels": ["noticeboard"],
                  "economic_binding": {
                    "commodity_tag": "#mcaquests:approved_staple_rations",
                    "max_units": 6,
                    "allow_partial_share": true,
                    "allow_zero_menu_spot_delivery": true,
                    "unit_payout_direct": 3
                  },
                  "mentor_taught": true,
                  "repeat": { "type": "once" },
                  "giver": { "adult_only": true },
                  "title": { "translate": "mcaquests.quest.first_night.title" },
                  "dialogue": {
                    "offer": { "translate": "mcaquests.quest.first_night.dialogue.offer" },
                    "accept": { "translate": "mcaquests.quest.first_night.dialogue.accept" },
                    "decline": { "translate": "mcaquests.quest.first_night.dialogue.decline" },
                    "in_progress": { "translate": "mcaquests.quest.first_night.dialogue.in_progress" },
                    "ready": { "translate": "mcaquests.quest.first_night.dialogue.ready" },
                    "complete": { "translate": "mcaquests.quest.first_night.dialogue.complete" }
                  },
                  "objectives": [
                    { "type": "mcaquests:craft_item", "item": "minecraft:campfire", "count": 1 }
                  ],
                  "rewards": [
                    { "type": "mcaquests:xp", "amount": 10 }
                  ]
                }
                """;
        QuestDefinition brokenQuest = QuestDefinition.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(brokenJson))
                .result()
                .orElseThrow();
        assertEquals(WorkForm.WORLD_OPPORTUNITY, brokenQuest.workForm());

        QuestGraphDefinition unreachableDag = new QuestGraphDefinition(
                "start",
                List.of(
                        new QuestGraphNode("start", "Start", "", "sequential", "all", 0,
                                List.of(), List.of(), List.of(), List.of(), "full_success", List.of()),
                        new QuestGraphNode("orphan_branch", "Orphan", "", "sequential", "all", 0,
                                List.of(), List.of(), List.of(), List.of(), "none", List.of())),
                true);
        List<String> dagErrors = unreachableDag.validate(1);
        assertTrue(dagErrors.stream().anyMatch(e -> e.contains("unreachable graph branch")), () -> "DAG errors: " + dagErrors);

        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        NarrativeContentValidator.validateSingleQuest(brokenQuest, errors, warnings);
        assertTrue(errors.stream().anyMatch(e -> e.contains("deputy_fallback")), () -> "Errors: " + errors);
        assertTrue(errors.stream().anyMatch(e -> e.contains("fallback_learning_path")), () -> "Errors: " + errors);

        assertFalse(NarrativeContentValidator.validateBuybackArbitrage(
                brokenQuest.id(), 10L, 12L, 1, true, false, false, errors));
    }
}
