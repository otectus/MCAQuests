package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.director.NarrativeWeights;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.narrative.npc.NpcEndeavor;
import dev.otectus.mcaquests.narrative.npc.SimulationMode;
import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end deterministic simulation tests validating Section 26 emergent storytelling,
 * standalone MCA Reborn behavior, multiplayer concurrency & anti-exploitation, save migration,
 * and corrupt NBT crash recovery.
 */
class EmergentWorldSimulationTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void cleanup() {
        NarrativeEventBus.resetForTest();
    }

    @Test
    @DisplayName("Section 26 multi-player + autonomous NPC emergent shortage -> theft -> recovery -> history arc")
    void section26EmergentStoryArc() {
        NarrativeEventBus.resetForTest();
        NarrativeSimulationHarness sim = new NarrativeSimulationHarness(20261213L);
        sim.attachEventListener();
        try {
            // Settlement 1 inhabitants with distinct roles (no optional mods required)
            UUID farmerNpc = sim.spawnVirtualVillager(1, "Rowan", "minecraft:farmer", "kind");
            UUID merchantNpc = sim.spawnVirtualVillager(1, "Bram", "mca:trader", "ambitious");
            UUID smithNpc = sim.spawnVirtualVillager(1, "Talia", "minecraft:armorer", "diligent");
            assertNotNull(merchantNpc);

            UUID merchantPlayer = sim.addPlayer();
            UUID guardPlayer = sim.addPlayer();
            UUID investigatorPlayer = sim.addPlayer();
            UUID artisanPlayer = sim.addPlayer();

            // 1. Village experiences a food/grain shortage -> director opens cooperative/personal opportunities
            Circumstance shortage = sim.openCircumstance(
                    ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage"), 1,
                    CircumstanceProvenance.OBSERVED_WORLD, 65, 70, "harvest:1").orElseThrow();
            shortage.addAffectedNpc(farmerNpc);
            sim.circumstances.markUpdated(shortage);
            sim.stepTicks(200L);

            List<QuestOpportunity> shortageOpps = sim.opportunities.liveForCircumstance(shortage.id());
            assertTrue(shortageOpps.size() >= 2, "Expected multi-role opportunities for settlement shortage");
            QuestOpportunity merchantOpp = shortageOpps.get(0);
            assertTrue(sim.tryClaimOpportunity(merchantOpp.opportunityId(), merchantPlayer));

            // 2. A shipment theft crime event triggers an investigation + security circumstance
            NarrativeEventBus.publish(null, NarrativeEvent.builder(NarrativeEventTypes.CARAVAN_ATTACKED.id())
                    .sourceModId("mcaquests")
                    .authoritative(true)
                    .gameTime(sim.gameTime())
                    .dimension(NarrativeSimulationHarness.OVERWORLD)
                    .settlementId(OptionalInt.of(1))
                    .dedupeKey("stolen_grain_shipment:1")
                    .build());
            sim.stepTicks(200L);

            List<Circumstance> liveAfterTheft = sim.circumstances.liveForSettlement(NarrativeSimulationHarness.OVERWORLD, 1);
            assertTrue(liveAfterTheft.size() >= 2, "Crime event should generate secondary criminal/trade circumstance");
            Circumstance theft = liveAfterTheft.stream()
                    .filter(c -> !c.id().equals(shortage.id()))
                    .findFirst().orElseThrow();
            List<QuestOpportunity> crimeOpps = sim.opportunities.liveForCircumstance(theft.id());
            assertTrue(crimeOpps.size() >= 2, "Crime circumstance should offer investigation and guard roles");

            // Guard and investigator each take different leads without combat-only bottlenecks
            QuestOpportunity guardOpp = crimeOpps.get(0);
            QuestOpportunity investigatorOpp = crimeOpps.get(1);
            assertTrue(sim.tryClaimOpportunity(guardOpp.opportunityId(), guardPlayer));
            assertTrue(sim.tryClaimOpportunity(investigatorOpp.opportunityId(), investigatorPlayer));

            // 3. An artisan commission arises independently and Artisan Player participates non-combat
            Circumstance workshop = sim.openCircumstance(
                    ResourceLocation.fromNamespaceAndPath("mcaquests", "professional_ambition"), 1,
                    CircumstanceProvenance.GENERATED_NARRATIVE, 45, 40, "forge:1").orElseThrow();
            sim.stepTicks(200L);
            List<QuestOpportunity> workshopOpps = sim.opportunities.liveForCircumstance(workshop.id());
            assertFalse(workshopOpps.isEmpty());
            assertTrue(sim.tryClaimOpportunity(workshopOpps.get(0).opportunityId(), artisanPlayer));
            sim.resolveOpportunityContribution(workshopOpps.get(0).opportunityId(), artisanPlayer, smithNpc,
                    100, -45, "workshop_supplied");

            // 4. Merchant & Investigator contribute while NPC independently resolves one aspect of the crime
            sim.resolveOpportunityContribution(merchantOpp.opportunityId(), merchantPlayer, farmerNpc,
                    60, -30, "grain_delivered");
            NpcEndeavor npcRecovery = new NpcEndeavor(
                    UUID.randomUUID(), farmerNpc, theft.id(),
                    ResourceLocation.fromNamespaceAndPath("mcaquests", "crime_and_investigation"), "npc_watch_apprehended",
                    SimulationMode.ABSTRACT_OFFSCREEN, NarrativeSimulationHarness.OVERWORLD, OptionalInt.of(1),
                    sim.gameTime(), 2000L, 1.0, "npc_recovered_cart", -60);
            sim.autonomy.put(npcRecovery);
            sim.advanceDays(2, 200L);

            // Theft resolved cleanly & surviving historical records preserved
            assertFalse(sim.circumstances.get(theft.id()).orElseThrow().isLive(),
                    "Autonomy + player contributions should resolve crisis");
            assertFalse(sim.historyViews(16).isEmpty(),
                    "World history must preserve major emergent resolutions");

            // 5. Farmer remembers Artisan/Merchant assistance & future commission weight benefits
            var smithProfile = sim.profiles.get(smithNpc).orElseThrow();
            assertFalse(smithProfile.memories().isEmpty());
            assertTrue(smithProfile.trustFor(artisanPlayer) > 0,
                    "Assisted artisan NPC must retain positive trust memory");

            var futureSmithArch = sim.archetypes.get(ResourceLocation.fromNamespaceAndPath("mcaquests", "smith_commission"));
            var baseline = NarrativeWeights.evaluate(futureSmithArch,
                    NarrativeWeights.Context.baseline(40, 40, false));
            var boosted = NarrativeWeights.evaluate(futureSmithArch, new NarrativeWeights.Context(
                    40, 40, true, true, true, true,
                    50, 20, true, true, 16.0, 0, 1, false));
            assertTrue(boosted.totalWeight() > baseline.totalWeight(),
                    "History, trust & aligned profession should raise future commission weighting");
        } finally {
            sim.detachEventListener();
        }
    }

    @Test
    @DisplayName("standalone mode generates noncombat lifestyle diversity without optional mods")
    void standaloneLifestyleDiversity() {
        NarrativeSimulationHarness sim = new NarrativeSimulationHarness(998877L);
        assertEquals(24, sim.circumstanceTypes.size());
        assertEquals(16, sim.professionCategories.size());
        assertEquals(24, sim.archetypes.size());

        long nonCombatArch = sim.archetypes.values().stream()
                .filter(a -> !a.lifestyleTags().contains("combat"))
                .count();
        assertTrue(nonCombatArch >= 18, "Majority of emergent story archetypes should support noncombat lifestyles");

        // Open distinct noncombat circumstances and confirm noncombat opportunities emerge with 0 optional mods
        sim.openCircumstance(ResourceLocation.fromNamespaceAndPath("mcaquests", "academic_discovery"), 2,
                CircumstanceProvenance.GENERATED_NARRATIVE, 45, 30, "");
        sim.openCircumstance(ResourceLocation.fromNamespaceAndPath("mcaquests", "community_celebration"), 2,
                CircumstanceProvenance.GENERATED_NARRATIVE, 40, 45, "");
        sim.stepTicks(200L);

        List<QuestOpportunity> live = sim.opportunities.liveForSettlement(NarrativeSimulationHarness.OVERWORLD, 2);
        assertTrue(live.size() >= 2);
        assertTrue(live.stream().anyMatch(QuestOpportunity::informalInvitation)
                        || live.stream().anyMatch(o -> o.discoveryChannel() == DiscoveryChannel.CORRESPONDENCE),
                "Expected varied noncombat discovery channels / invitations in standalone mode");
        // Optional integrations report unavailable cleanly when not installed (NeoForge omits Forge-only mcakingdoms)
        CompatRegistry.get().clearForTest();
        try {
            CompatRegistry.bootstrap();
            assertFalse(CompatRegistry.get().providers().isEmpty(), "CompatRegistry must register providers cleanly");
            for (String optId : List.of(
                    "mcamobcompat", "runicskills", "runicclasses", "runic_races",
                    "runic_gods", "rpg_lore", "immersive_crafting", "mca_activities", "mca_commerce",
                    "mca_guilds", "mca_traditions", "runecraft_core")) {
                var provider = CompatRegistry.get().provider(optId).orElseThrow();
                assertEquals(dev.otectus.mcaquests.compat.CompatStatus.ABSENT, provider.status(),
                        "Optional provider " + optId + " must report ABSENT when absent");
            }
            var chroniclesProvider = CompatRegistry.get().provider("runic_chronicles").orElseThrow();
            var expectedChronicleStatus = dev.otectus.mcaquests.api.integration.IntegrationContracts
                    .chronicleProviders().isEmpty()
                    ? dev.otectus.mcaquests.compat.CompatStatus.ABSENT
                    : dev.otectus.mcaquests.compat.CompatStatus.PARTIAL;
            assertEquals(expectedChronicleStatus, chroniclesProvider.status());
        } finally {
            CompatRegistry.get().clearForTest();
        }
        assertEquals(List.of("narrative", "enableEmergentNarrative"),
                dev.otectus.mcaquests.McaQuestsConfig.COMMON.enableEmergentNarrative.getPath());
    }

    @Test
    @DisplayName("multiplayer competitive claims, cooperative caps, and idempotency guards prevent exploits")
    void multiplayerConcurrencyAndAntiDuplication() {
        NarrativeSimulationHarness sim = new NarrativeSimulationHarness(445566L);
        Circumstance dispute = sim.openCircumstance(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "merchant_dispute"), 3,
                CircumstanceProvenance.OBSERVED_WORLD, 55, 60, "dispute:3").orElseThrow();
        sim.stepTicks(200L);

        UUID p1 = sim.addPlayer();
        UUID p2 = sim.addPlayer();

        QuestOpportunity competitive = new QuestOpportunity(
                UUID.randomUUID(), ResourceLocation.fromNamespaceAndPath("mcaquests", "merchant_dispute_mediation"),
                dispute.id(), ResourceLocation.fromNamespaceAndPath("mcaquests", "relations_mend_the_quarrel"),
                "broker_a", "exclusive_bid", OpportunityOwnership.COMPETITIVE, DiscoveryChannel.CORRESPONDENCE,
                false, OpportunityStatus.AVAILABLE, NarrativeSimulationHarness.OVERWORLD, OptionalInt.of(3),
                null, null, null, 3, 60, sim.gameTime(), sim.gameTime(), sim.gameTime() + 10000L, 1);
        QuestOpportunity rivalOpp = new QuestOpportunity(
                UUID.randomUUID(), ResourceLocation.fromNamespaceAndPath("mcaquests", "merchant_dispute_mediation"),
                dispute.id(), ResourceLocation.fromNamespaceAndPath("mcaquests", "librarian_paper_trail"),
                "broker_b", "exclusive_bid", OpportunityOwnership.COMPETITIVE, DiscoveryChannel.CORRESPONDENCE,
                false, OpportunityStatus.AVAILABLE, NarrativeSimulationHarness.OVERWORLD, OptionalInt.of(3),
                null, null, null, 3, 60, sim.gameTime(), sim.gameTime(), sim.gameTime() + 10000L, 1);
        sim.opportunities.put(competitive);
        sim.opportunities.put(rivalOpp);

        assertTrue(sim.tryClaimOpportunity(competitive.opportunityId(), p1));
        assertFalse(sim.tryClaimOpportunity(competitive.opportunityId(), p2), "Second player must not claim won competitive opp");
        assertEquals(OpportunityStatus.RETIRED, sim.opportunities.get(rivalOpp.opportunityId()).orElseThrow().status(),
                "Competing sibling should retire cleanly once exclusive claim succeeds");

        // Duplicate reward guard token across reloads
        PlayerQuestData pd = sim.players.get(p1);
        assertTrue(pd.markRewardTokenPaid("opp:" + competitive.opportunityId() + ":payout"));
        assertFalse(pd.markRewardTokenPaid("opp:" + competitive.opportunityId() + ":payout"));
    }

    @Test
    @DisplayName("full NBT snapshot round-trip, legacy save migration, and corrupt entry recovery preserve valid data")
    void persistenceMigrationAndCrashRecovery() {
        NarrativeSimulationHarness sim = new NarrativeSimulationHarness(112233L);
        Circumstance c = sim.openCircumstance(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "damaged_infrastructure"), 4,
                CircumstanceProvenance.OBSERVED_WORLD, 50, 50, "bridge:4").orElseThrow();
        UUID player = sim.addPlayer();
        sim.stepTicks(200L);
        var opp = sim.opportunities.liveForCircumstance(c.id()).get(0);
        sim.tryClaimOpportunity(opp.opportunityId(), player);

        var snap = sim.saveSnapshot();
        // Inject corrupt entry into circumstances NBT alongside valid entry
        ListTag list = snap.circumstancesTag().getList("entries", net.minecraft.nbt.Tag.TAG_COMPOUND);
        CompoundTag corrupt = new CompoundTag();
        corrupt.putString("type", "NOT A VALID RL :::");
        list.add(corrupt);

        CircumstanceSavedData recovered = CircumstanceSavedData.load(snap.circumstancesTag());
        assertEquals(1, recovered.liveCount(), "Valid circumstance must survive corrupt sibling");
        assertFalse(recovered.save(new CompoundTag(), RegistryAccess.EMPTY)
                .getList("entries", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty());

        // Reload cleanly into fresh harness and confirm continuous simulation without loss
        NarrativeSimulationHarness restored = new NarrativeSimulationHarness(112233L);
        restored.loadSnapshot(snap);
        assertEquals(1, restored.circumstances.liveCount());
        assertEquals(opp.opportunityId(), restored.opportunities.get(opp.opportunityId()).orElseThrow().opportunityId());
        assertTrue(restored.opportunities.get(opp.opportunityId()).orElseThrow().claimedByPlayers().contains(player));

        // Legacy v1 PlayerQuestData load (missing all 2.0 maps) defaults cleanly and upgrades on save
        PlayerQuestData legacy = new PlayerQuestData();
        legacy.load(new CompoundTag());
        assertEquals(0, legacy.professionRecognitionScore("blacksmith"));
        assertFalse(legacy.hasApprenticeship("blacksmith"));
        legacy.addKnowledgeFlag("legacy_upgraded");
        PlayerQuestData reSaved = new PlayerQuestData();
        reSaved.load(legacy.save());
        assertTrue(reSaved.hasKnowledgeFlag("legacy_upgraded"));
    }
}
