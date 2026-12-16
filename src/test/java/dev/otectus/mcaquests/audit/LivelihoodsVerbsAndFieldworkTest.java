package dev.otectus.mcaquests.audit;

import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.compat.runic.RunicRacesCompat;
import dev.otectus.mcaquests.narrative.civic.BlockPermissionGuard;
import dev.otectus.mcaquests.narrative.civic.CouncilProposalSavedData;
import dev.otectus.mcaquests.narrative.civic.GovernanceAuthorityResolver;
import dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger;
import dev.otectus.mcaquests.narrative.fieldwork.FieldworkDiscoverySavedData;
import dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective;
import dev.otectus.mcaquests.narrative.fieldwork.PublicationChoice;
import dev.otectus.mcaquests.narrative.guild.WorkshopCircleService;
import dev.otectus.mcaquests.narrative.commerce.ShopCounterService;
import dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData;
import dev.otectus.mcaquests.narrative.profession.ItemQualityRegistry;
import dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import dev.otectus.mcaquests.quest.objective.CraftCommissionObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers Runecraft Audit Test Plan T08 (4D craftsmanship &amp; non-destructive refusal),
 * T09 (Heirloom 5 stages, anti-copy spoofing, retire-on-recycle, Guild circles, ShopCounter bounds),
 * T10 (7 disciplines / 13 verbs &amp; Fieldwork multi-route + 4-way publication), T12 (Goblin heritage
 * &amp; persistent MobCompat identity), and T13 (Capitals governance precedence, claims, competing council
 * proposals &amp; D02 standalone native warfare isolation).
 */
class LivelihoodsVerbsAndFieldworkTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("T08: 4D provenance inspects Immersive suites & non-destructively explains Faulty/Failed rejections")
    void fourDimensionalInspectionAndRefusal() {
        ItemStack blade = new ItemStack(Items.IRON_SWORD);
        CompoundTag sm = new CompoundTag();
        sm.putInt("Quality", 94);
        sm.putBoolean("Faulty", true);
        sm.putString("MakerName", "Rowan");
        CustomData.update(DataComponents.CUSTOM_DATA, blade, root -> root.put("immersive_smithing", sm.copy()));

        var spec = new ItemQualityRegistry.CraftSpec(
                80, "fine", "", Set.of(), "", Set.of(), true, false, false, true);
        var mismatch = ItemQualityRegistry.diagnoseMismatch(blade, spec);
        assertTrue(mismatch.isPresent());
        assertEquals(1, blade.getCount()); // Strictly non-destructive!

        // Clearing Faulty yields clean Fine/Masterwork match
        sm.putBoolean("Faulty", false);
        CustomData.update(DataComponents.CUSTOM_DATA, blade, root -> root.put("immersive_smithing", sm.copy()));
        assertTrue(ItemQualityRegistry.diagnoseMismatch(blade, spec).isEmpty());

        // Tanning Finish + HideTraits + Enchantment Failed/Shattered rejection
        ItemStack leather = new ItemStack(Items.LEATHER);
        CompoundTag tan = new CompoundTag();
        tan.putInt("Workmanship", 82);
        tan.putString("Finish", "hardened");
        tan.putString("HideTraits", "heatproof,ironhide");
        CustomData.update(DataComponents.CUSTOM_DATA, leather, root -> root.put("immersive_tanning", tan.copy()));
        var tanSpec = new ItemQualityRegistry.CraftSpec(
                70, "fine", "hardened", Set.of("heatproof"), "", Set.of(), false, false, true, true);
        assertTrue(ItemQualityRegistry.diagnoseMismatch(leather, tanSpec).isEmpty());

        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        CompoundTag enc = new CompoundTag();
        enc.putString("BindingTier", "shattered");
        CustomData.update(DataComponents.CUSTOM_DATA, book, root -> root.put("immersive_enchantment", enc.copy()));
        assertTrue(ItemQualityRegistry.diagnoseMismatch(book, ItemQualityRegistry.CraftSpec.NONE).isPresent());

        // Upfront CommissionQuote supports deadline extension without losing quoted cost
        var quote = new CraftCommissionObjective.CommissionQuote(10L, 4L, 2L, 6L, 5L, 3, true);
        assertEquals(22L, quote.totalQuotedPrice());
        assertEquals(5, quote.extendDeadline(2).deadlineDays());
        var target = new dev.otectus.mcaquests.quest.target.ItemTarget(
                java.util.Optional.of(Items.BOOK), java.util.Optional.empty());
        var objective = new CraftCommissionObjective(target, 1, CraftCommissionObjective.CraftSpecData.NONE,
                quote, new CraftCommissionObjective.PartyRoles("Alden", "", ""), false, true, java.util.Optional.empty());
        var terms = objective.describe().getSiblings();
        assertEquals(4, terms.size());
        var pricing = (net.minecraft.network.chat.contents.TranslatableContents) terms.get(1).getContents();
        assertEquals("mcaquests.commission.quote.flexible", pricing.getKey());
        assertEquals(java.util.List.of(22L, 5L, 3), java.util.List.of(pricing.getArgs()));
    }

    @Test
    @DisplayName("T09: HeirloomLedger preserves original maker across repair, detects copies, retires on recycle; Guild & Shop bounds hold")
    void heirloomsWorkshopCirclesAndShopCounters() {
        HeirloomLedgerSavedData heirlooms = new HeirloomLedgerSavedData();
        ItemStack axe = new ItemStack(Items.IRON_AXE);
        UUID originalMaker = UUID.randomUUID();
        var record = heirlooms.registerCommission(axe, originalMaker, "Alden", OptionalInt.of(1), 100L,
                List.of("For the North Gate"));
        assertTrue(heirlooms.verifyGenuineArtifact(axe, false));

        // Repair preserves originalMakerUuid!
        UUID smithB = UUID.randomUUID();
        assertTrue(heirlooms.recordRepair(record.artifactUuid(), smithB, "Bram", OptionalInt.of(1), 5000L));
        var updated = heirlooms.get(record.artifactUuid()).orElseThrow();
        assertEquals(originalMaker, updated.originalMakerUuid());
        assertEquals(2, updated.stages().size());

        // Stacked copy fails anti-copy verification and marks reproduction cleanly
        ItemStack copy = axe.copy();
        copy.setCount(2);
        assertFalse(heirlooms.verifyGenuineArtifact(copy, true));
        assertTrue(copy.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("Reproduction"));

        // Recycle retirement preserves history while retiring physical token
        assertTrue(heirlooms.retireOnRecycle(record.artifactUuid(), "alembic_recycled", 9000L));
        assertTrue(heirlooms.get(record.artifactUuid()).orElseThrow().isRetired());
        assertFalse(heirlooms.verifyGenuineArtifact(axe, false));

        // WorkshopCircleService: free practice + 5-tier rank growth by portfolio breadth
        WorkshopCircleService circles = new WorkshopCircleService();
        assertTrue(WorkshopCircleService.canPracticeCraft(WorkshopCircleService.CircleRank.GUEST, "smithing"));
        assertEquals(0L, circles.borrowSharedBench(UUID.randomUUID(), "smiths", true, 10L).feePaid());
        UUID artisan = UUID.randomUUID();
        circles.recordPortfolioCommission(artisan, "smiths", false, "hinges", 4);
        circles.recordPortfolioCommission(artisan, "smiths", false, "locks", 4);
        var rankMember = circles.recordPortfolioCommission(artisan, "smiths", false, "shears", 4);
        assertEquals(WorkshopCircleService.CircleRank.MEMBER, rankMember);

        // ShopCounterService: bound chest only, strict wageCap & zero uncapped negative debt
        ShopCounterService shops = new ShopCounterService();
        BlockPos counterChest = new BlockPos(12, 64, -8);
        BlockPos unrelatedChest = new BlockPos(99, 64, 99);
        shops.openCounter("lantern_counter", artisan, OVERWORLD, counterChest, 10L, 5L, 8);
        assertEquals(0, shops.withdrawStockFromContainer("lantern_counter", OVERWORLD, unrelatedChest, 3));
        var shift = shops.settleShift("lantern_counter", 1L, 3, 4L, 25L, 2L, OVERWORLD, counterChest).orElseThrow();
        assertEquals(3, shift.unitsSold());
        assertEquals(10L, shift.wagePaid()); // Capped by wageCapPerShift=10 instead of 25!
        assertTrue(shift.wageCappedOrDeferred());
        assertTrue(shops.counter("lantern_counter").orElseThrow().cashReserve() >= 0L);
    }

    @Test
    @DisplayName("T10: 7 disciplines / 13 verbs pivot cleanly without boss locks; unique fieldwork publication gates routes")
    void disciplinesVerbsAndFieldworkPublication() {
        assertEquals(7, DisciplineVerbRegistry.Discipline.values().length);
        assertEquals(13, DisciplineVerbRegistry.InteractionVerb.values().length);

        PlayerQuestData playerData = new PlayerQuestData();
        assertFalse(DisciplineVerbRegistry.requiresBossOrGuildGate(DisciplineVerbRegistry.InteractionVerb.PARLEY));
        assertTrue(DisciplineVerbRegistry.unlockVerb(playerData, DisciplineVerbRegistry.InteractionVerb.DECIPHER));
        DisciplineVerbRegistry.pivotCareerPreservingVerbs(playerData, DisciplineVerbRegistry.Discipline.MEDICINE);
        assertTrue(playerData.hasUnlockedVerb("decipher"));

        // Non-punitive Medicine visit & referral
        var med = DisciplineVerbRegistry.recordMedicineCareVisit(null, null, null, "apothecary:clinic", 100L);
        assertTrue(med.zeroPunishmentApplied());
        assertTrue(med.referralIssued());

        // World-unique discovery lock & PublicationChoice gating route travel speed
        FieldworkDiscoverySavedData fw = new FieldworkDiscoverySavedData();
        UUID finder1 = UUID.randomUUID();
        UUID finder2 = UUID.randomUUID();
        assertFalse(PublicationChoice.PATRON_RESTRICTED.updatesPublicRoute());
        assertFalse(PublicationChoice.HELD_PRIVATE.updatesPublicRoute());
        assertTrue(PublicationChoice.PUBLIC.updatesPublicRoute());
        assertTrue(PublicationChoice.CARRIER_LICENSE.updatesPublicRoute());

        var d1 = fw.claimUniqueDiscovery(null, "missing_half_of_the_sky", finder1,
                FieldworkStudyObjective.StudyMethod.PHYSICAL_RUBBING.serializedName(),
                PublicationChoice.PATRON_RESTRICTED, "town_a", "town_b", 12000L, 500L);
        assertTrue(d1.isPresent());
        // Second player attempting same unique discovery is cleanly locked out
        assertTrue(fw.claimUniqueDiscovery(null, "missing_half_of_the_sky", finder2,
                FieldworkStudyObjective.StudyMethod.TRAINED_READING.serializedName(),
                PublicationChoice.PUBLIC, "town_a", "town_b", 12000L, 900L).isEmpty());

        ObjectiveProgress prog = new ObjectiveProgress();
        FieldworkStudyObjective obj = new FieldworkStudyObjective(
                "bridge_arch", java.util.Optional.empty(), PublicationChoice.PUBLIC,
                "town_a", "town_b", 14000L, false);
        assertEquals(1, obj.required());
        assertEquals(0, obj.current(null, prog));
    }

    @Test
    @DisplayName("T12 & T13: Goblin heritage, Capitals governance precedence, claims guard, competing councils, & D02 warfare")
    void goblinHeritageAndCivicBoundaries() {
        assertEquals("goblin", RunicRacesCompat.normalizeHeritage("runic_races:Goblin"));
        PlayerQuestData pdata = new PlayerQuestData();
        pdata.setCachedHeritage("goblin");
        CompoundTag saved = pdata.save();
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(saved, true);
        assertEquals("goblin", reloaded.cachedHeritage());

        // Capitals takes precedence when Kingdoms defers governance
        var res = GovernanceAuthorityResolver.resolve(
                true, true, "capital:ironhold",
                true, true, "kingdom:iron", "oakhaven");
        assertEquals(GovernanceAuthorityResolver.AuthoritySource.CAPITALS, res.authority());
        assertTrue(res.deferredByPeer());

        // D02 Standalone Native Warfare never fabricates war without external battle & caps combined ration transfers
        assertFalse(GovernanceAuthorityResolver.canActivateWarfareConsequences(false, true));
        assertFalse(GovernanceAuthorityResolver.canActivateWarfareConsequences(true, false));
        assertEquals(12, GovernanceAuthorityResolver.computeAuthorizedCombinedRationTransfer(6, 6, 20, 4));
        assertEquals(6, GovernanceAuthorityResolver.computeAuthorizedCombinedRationTransfer(6, 6, 10, 4));

        // BlockPermissionGuard recognizes player-built equivalents
        assertTrue(BlockPermissionGuard.recognizesPlayerBuiltEquivalent("bridge_crossing", Set.of("player_bridge")));

        // Competing council proposals close rivals on adoption cleanly
        CouncilProposalSavedData councils = new CouncilProposalSavedData();
        councils.submitCompetingProposal("prop_bridge", "crossing_docket", "oakhaven",
                "proposal.bridge", "oakhaven", "millbrook", 12000L, 100L);
        councils.submitCompetingProposal("prop_ford", "crossing_docket", "oakhaven",
                "proposal.ford", "oakhaven", "millbrook", 16000L, 120L);
        var winner = councils.adoptWinningProposal("crossing_docket", "prop_bridge", 200L).orElseThrow();
        assertEquals(CouncilProposalSavedData.ProposalStatus.ADOPTED, winner.status());
        assertEquals(CouncilProposalSavedData.ProposalStatus.SUPERSEDED_BY_RIVAL,
                councils.proposal("prop_ford").orElseThrow().status());
    }
}
