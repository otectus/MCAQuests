package dev.otectus.mcaquests.narrative;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceStatus;
import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityManager;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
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

/**
 * Verifies independent 1,200-tick archive maintenance scheduling, live-index capacity vs historical
 * association lists, density scaling (0.1 and 5.0), persisted archetype cooldowns, and negative
 * cooldown rejection (MED-11, MED-12 / T3.2).
 */
class DirectorMaintenanceTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation CIRC_TYPE = new ResourceLocation("mcaquests", "food_shortage");
    private static final ResourceLocation ARCH = new ResourceLocation("mcaquests", "harvest_relief");
    private static final ResourceLocation QUEST = new ResourceLocation("mcaquests", "farmer_wheat");

    @Test
    @DisplayName("independent maintenance fires at offset 1 with intervals 200 and 1201 and resets on clock rollback (MED-11)")
    void independentMaintenanceDeadlinesAtOffsetOne() {
        long last = Long.MIN_VALUE;
        int runsAt200 = 0;
        // Simulate server ticks starting at offset 1 across 3,601 ticks (step 1 tick, as NarrativeDirector.tick runs)
        for (long t = 1; t <= 3601; t++) {
            if (NarrativeDirector.maintenanceDue(last, t)) {
                last = t;
                runsAt200++;
            }
        }
        // Tick 1 (first sample), 1201, 2401, 3601 -> 4 runs even though none are divisible by 1200!
        assertEquals(4, runsAt200, "maintenance must fire every 1200 elapsed ticks independent of tick % 1200");
        assertEquals(3601L, last);

        // Even with sparse sampling at interval 1201 starting from offset 1, every step triggers once without loops.
        long sparseLast = 1L;
        assertFalse(NarrativeDirector.maintenanceDue(sparseLast, 1200L));
        assertTrue(NarrativeDirector.maintenanceDue(sparseLast, 1201L));
        sparseLast = 1201L;
        assertTrue(NarrativeDirector.maintenanceDue(sparseLast, 2402L));

        // Clock rollback (now < last) triggers reset cleanly.
        assertTrue(NarrativeDirector.maintenanceDue(5000L, 100L), "clock rollback must re-arm maintenance");
    }

    @Test
    @DisplayName("density scaling applies rounded minimum-one cap consistently across 0.1 and 5.0 (MED-12)")
    void densityCapRoundingAndMinOne() {
        assertEquals(1, OpportunityManager.effectiveMaxActiveOpportunities(1, 0.1));
        assertEquals(1, OpportunityManager.effectiveMaxActiveOpportunities(8, 0.1));
        assertEquals(4, OpportunityManager.effectiveMaxActiveOpportunities(8, 0.5));
        assertEquals(8, OpportunityManager.effectiveMaxActiveOpportunities(8, 1.0));
        assertEquals(40, OpportunityManager.effectiveMaxActiveOpportunities(8, 5.0));
    }

    @Test
    @DisplayName("archived opportunity history on a Circumstance does not block live capacity (MED-12)")
    void historyDoesNotCountAsLiveCapacity() {
        UUID circId = UUID.randomUUID();
        Circumstance circ = new Circumstance(circId, CIRC_TYPE, CircumstanceCategory.ECONOMY,
                CircumstanceProvenance.GENERATED_NARRATIVE, CircumstanceScope.SETTLEMENT,
                OVERWORLD, OptionalInt.of(7), 50, 50, 100L, 25000L, "mcaquests", "");
        OpportunitySavedData oppData = new OpportunitySavedData();

        // Add 10 retired historical opportunities linked to the circumstance.
        for (int i = 0; i < 10; i++) {
            QuestOpportunity retired = new QuestOpportunity(
                    UUID.randomUUID(), ARCH, circId, QUEST, "a" + i, "",
                    OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER, false,
                    OpportunityStatus.RETIRED, OVERWORLD, OptionalInt.of(7), null, null, BlockPos.ZERO,
                    1, 50, 100L, 200L, 25000L, 1);
            oppData.put(retired);
            circ.addOpportunityId(retired.opportunityId());
        }
        assertEquals(10, circ.associatedOpportunityIds().size(), "historical links preserved");
        assertEquals(0, OpportunityManager.liveCountForScope(oppData, circ),
                "retired history must never count against live capacity");

        // Add 1 live opportunity -> live count becomes 1.
        QuestOpportunity live = new QuestOpportunity(
                UUID.randomUUID(), ARCH, circId, QUEST, "live_a", "",
                OpportunityOwnership.PERSONAL, DiscoveryChannel.DIRECT_OFFER, false,
                OpportunityStatus.AVAILABLE, OVERWORLD, OptionalInt.of(7), null, null, BlockPos.ZERO,
                1, 50, 300L, 300L, 25000L, 1);
        oppData.put(live);
        circ.addOpportunityId(live.opportunityId());
        assertEquals(1, OpportunityManager.liveCountForScope(oppData, circ));
    }

    @Test
    @DisplayName("archetype cooldowns persist across save/reopen, saturate safely, allow zero cooldown, and purge when expired or parent removed (MED-12)")
    void archetypeCooldownPersistenceSaturationAndPrune() {
        UUID circA = UUID.randomUUID();
        UUID circB = UUID.randomUUID();
        OpportunitySavedData data = new OpportunitySavedData();

        data.recordArchetypeCooldown(circA, ARCH, 1000L, 5000L);
        assertTrue(data.isArchetypeOnCooldown(circA, ARCH, 5999L));
        assertFalse(data.isArchetypeOnCooldown(circA, ARCH, 6000L));

        // Saturation near Long.MAX_VALUE never overflows negative.
        data.recordArchetypeCooldown(circB, ARCH, Long.MAX_VALUE - 10L, 1000L);
        assertTrue(data.isArchetypeOnCooldown(circB, ARCH, Long.MAX_VALUE - 1L));

        // Zero cooldown removes entry and permits immediate reconsideration.
        ResourceLocation fastArch = new ResourceLocation("mcaquests", "zero_cd");
        data.recordArchetypeCooldown(circA, fastArch, 1000L, 0L);
        assertFalse(data.isArchetypeOnCooldown(circA, fastArch, 1000L));

        // Round-trip save/reopen preserves archetype_cooldowns.
        CompoundTag saved = data.save(new CompoundTag());
        assertTrue(saved.contains("archetype_cooldowns"));
        OpportunitySavedData reloaded = OpportunitySavedData.load(saved);
        assertTrue(reloaded.isArchetypeOnCooldown(circA, ARCH, 5999L));
        assertTrue(reloaded.isArchetypeOnCooldown(circB, ARCH, Long.MAX_VALUE - 1L));

        // Pruning drops expired entries AND entries whose parent circumstance was removed.
        CircumstanceSavedData circData = new CircumstanceSavedData();
        // Neither circA nor circB exists in empty circData -> both purged on maintenance.
        int purged = reloaded.pruneArchetypeCooldowns(6000L, circData);
        assertEquals(2, purged);
        assertEquals(0, reloaded.archetypeCooldownCount());
    }

    @Test
    @DisplayName("negative cooldown_ticks in StoryArchetypeDefinition JSON is rejected at parse time (MED-12)")
    void negativeArchetypeCooldownRejected() {
        var json = JsonParser.parseString("{"
                + "\"id\":\"test:neg_cd\","
                + "\"cooldown_ticks\":-10,"
                + "\"opportunities\":[{\"approach\":\"a\",\"quest\":\"test:q\"}]"
                + "}");
        assertTrue(StoryArchetypeDefinition.CODEC.parse(JsonOps.INSTANCE, json).error().isPresent(),
                "negative cooldown_ticks must fail codec parsing");
    }
}
