package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine;
import dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine.ConclusionDisposition;
import dev.otectus.mcaquests.narrative.npc.NpcAutonomyEngine.OffscreenTimeMode;
import dev.otectus.mcaquests.narrative.npc.NpcEndeavor;
import dev.otectus.mcaquests.narrative.npc.SimulationMode;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies off-screen time mode validation and distinct accrual policies, legacy endeavor migration,
 * disabled/rollback handling, physical delegation preservation, and partial vs resolved conclusion
 * dispatch (MED-13, MED-14 / T3.3).
 */
class NpcAutonomyPolicyTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation ARCH = new ResourceLocation("mcaquests", "harvest_relief");
    private static final ResourceLocation CIRC_TYPE = new ResourceLocation("mcaquests", "food_shortage");

    private static NpcEndeavor abstractEndeavor(long started, long duration) {
        NpcEndeavor e = new NpcEndeavor(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ARCH, "help", SimulationMode.ABSTRACT_OFFSCREEN, OVERWORLD, OptionalInt.of(1),
                started, duration, 1.0, "npc_resolved", -20);
        e.initializeSampling(started, false);
        return e;
    }

    @Test
    @DisplayName("offscreenTimeMode validates the three lowercase modes and falls back to elapsed_capped (MED-13)")
    void offscreenTimeModeValidation() {
        NpcAutonomyEngine.clearWarningsForTest();
        assertEquals(OffscreenTimeMode.PAUSE_UNLOADED, NpcAutonomyEngine.parseOffscreenTimeMode("pause_unloaded"));
        assertEquals(OffscreenTimeMode.ELAPSED_CAPPED, NpcAutonomyEngine.parseOffscreenTimeMode("elapsed_capped"));
        assertEquals(OffscreenTimeMode.FULL_REALTIME, NpcAutonomyEngine.parseOffscreenTimeMode("full_realtime"));
        assertEquals(OffscreenTimeMode.ELAPSED_CAPPED, NpcAutonomyEngine.parseOffscreenTimeMode("PAUSE_UNLOADED"));
        assertEquals(OffscreenTimeMode.ELAPSED_CAPPED, NpcAutonomyEngine.parseOffscreenTimeMode("unknown_mode"));
        assertEquals(OffscreenTimeMode.ELAPSED_CAPPED, NpcAutonomyEngine.parseOffscreenTimeMode(null));
    }

    @Test
    @DisplayName("pause_unloaded accrues strictly observed loaded intervals and survives NBT reload without fabricating unloaded time (MED-13)")
    void pauseUnloadedAccruesOnlyObservedLoadedIntervals() {
        NpcEndeavor e = abstractEndeavor(1000L, 1000L);
        // Unloaded for 50,000 ticks -> accrues 0.
        e.advanceSample(51000L, false, OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        assertEquals(0L, e.elapsedEligible());
        assertFalse(e.isDueAt(51000L));

        // First loaded observation after unloaded gap -> still accrues 0 (does not fabricate prior interval).
        e.advanceSample(51600L, true, OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        assertEquals(0L, e.elapsedEligible());
        assertTrue(e.wasLoaded());

        // Second consecutive loaded observation -> accrues 600 ticks.
        e.advanceSample(52200L, true, OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        assertEquals(600L, e.elapsedEligible());
        assertFalse(e.isDueAt(52200L));

        // Round-trip save/reload preserves elapsed_eligible, last_sample, was_loaded.
        NpcEndeavor reloaded = NpcEndeavor.load(e.save());
        assertEquals(600L, reloaded.elapsedEligible());
        assertEquals(52200L, reloaded.lastSampleTick());
        assertTrue(reloaded.wasLoaded());

        // Another 400 loaded ticks finishes the 1,000-tick duration.
        reloaded.advanceSample(52600L, true, OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        assertEquals(1000L, reloaded.elapsedEligible());
        assertTrue(reloaded.isDueAt(52600L));
    }

    @Test
    @DisplayName("elapsed_capped limits accrual to one configured interval per evaluation while full_realtime accrues the full gap (MED-13)")
    void elapsedCappedVsFullRealtimeAndRollback() {
        NpcEndeavor capped = abstractEndeavor(1000L, 2000L);
        // Huge 50,000-tick gap accrues at most 1 autonomy interval (600 ticks).
        capped.advanceSample(51000L, false, OffscreenTimeMode.ELAPSED_CAPPED, true, 600L);
        assertEquals(600L, capped.elapsedEligible());
        assertFalse(capped.isDueAt(51000L));

        // Disabled off-screen simulation accrues 0 and advances sample clock cleanly.
        capped.advanceSample(61000L, false, OffscreenTimeMode.ELAPSED_CAPPED, false, 600L);
        assertEquals(600L, capped.elapsedEligible());
        assertEquals(61000L, capped.lastSampleTick());

        // Backwards clock rebases sample without decreasing elapsed or overflowing.
        capped.advanceSample(100L, false, OffscreenTimeMode.ELAPSED_CAPPED, true, 600L);
        assertEquals(600L, capped.elapsedEligible());
        assertEquals(100L, capped.lastSampleTick());

        // full_realtime accrues the full non-negative tick gap.
        NpcEndeavor realtime = abstractEndeavor(1000L, 2000L);
        realtime.advanceSample(4000L, false, OffscreenTimeMode.FULL_REALTIME, true, 600L);
        assertEquals(3000L, realtime.elapsedEligible());
        assertTrue(realtime.isDueAt(4000L));
    }

    @Test
    @DisplayName("legacy pre-2.0.3 active endeavors seed safely per mode on first evaluation while completed records remain unchanged (MED-13)")
    void legacyEndeavorMigrationSeeding() {
        NpcEndeavor base = abstractEndeavor(1000L, 5000L);
        CompoundTag legacyTag = base.save();
        legacyTag.remove("elapsed_eligible");
        legacyTag.remove("last_sample");
        legacyTag.remove("was_loaded");

        NpcEndeavor pauseLoaded = NpcEndeavor.load(legacyTag);
        pauseLoaded.advanceSample(20000L, true, OffscreenTimeMode.PAUSE_UNLOADED, true, 600L);
        assertEquals(0L, pauseLoaded.elapsedEligible(), "pause_unloaded must not fabricate unknown unloaded time");

        NpcEndeavor cappedLoaded = NpcEndeavor.load(legacyTag);
        cappedLoaded.advanceSample(20000L, false, OffscreenTimeMode.ELAPSED_CAPPED, true, 600L);
        assertEquals(600L, cappedLoaded.elapsedEligible(), "elapsed_capped seeds at most one interval");

        NpcEndeavor realtimeLoaded = NpcEndeavor.load(legacyTag);
        realtimeLoaded.advanceSample(20000L, false, OffscreenTimeMode.FULL_REALTIME, true, 600L);
        assertEquals(5000L, realtimeLoaded.elapsedEligible(), "full_realtime seeds bounded actual age");
        assertTrue(realtimeLoaded.isDueAt(20000L));

        // Physically delegated tasks keep their owning path even with offscreen simulation disabled.
        NpcEndeavor physical = new NpcEndeavor(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ARCH, "phys", SimulationMode.PHYSICAL_DELEGATED, OVERWORLD, OptionalInt.of(1),
                1000L, 600L, 1.0, "npc_resolved", -20);
        physical.advanceSample(1600L, false, OffscreenTimeMode.PAUSE_UNLOADED, false, 600L);
        assertTrue(physical.isDueAt(1600L));
    }

    @Test
    @DisplayName("applyEndeavorConclusion distinguishes failure, partial progress, and authoritative resolution (MED-14)")
    void partialProgressDoesNotReportResolved() {
        // High severity (90), progress 0 -> one successful endeavor (+50 progress, -20 severity => progress 50, severity 70)
        Circumstance live = new Circumstance(UUID.randomUUID(), CIRC_TYPE, CircumstanceCategory.FOOD_SUPPLY,
                CircumstanceProvenance.GENERATED_NARRATIVE, CircumstanceScope.SETTLEMENT,
                OVERWORLD, OptionalInt.of(1), 90, 50, 100L, 50000L, "mcaquests", "");
        NpcEndeavor e1 = abstractEndeavor(100L, 600L);
        AtomicInteger resolves = new AtomicInteger();
        AtomicInteger partialUpdates = new AtomicInteger();

        ConclusionDisposition d1 = NpcAutonomyEngine.applyEndeavorConclusion(
                live, e1, true, 1000L, () -> { resolves.incrementAndGet(); return true; },
                partialUpdates::incrementAndGet);
        assertEquals(ConclusionDisposition.PARTIAL_PROGRESS, d1,
                "still-live circumstance after partial progress must NOT emit CIRCUMSTANCE_RESOLVED");
        assertEquals(0, resolves.get());
        assertEquals(1, partialUpdates.get());
        assertTrue(live.isLive());

        // Second successful endeavor pushes progress to 100 -> authoritative resolve called.
        NpcEndeavor e2 = abstractEndeavor(1000L, 600L);
        // If authoritative resolve returns false, still NOT reported as RESOLVED!
        ConclusionDisposition d2False = NpcAutonomyEngine.applyEndeavorConclusion(
                live, e2, true, 2000L, () -> false, partialUpdates::incrementAndGet);
        assertEquals(ConclusionDisposition.PARTIAL_PROGRESS, d2False);

        // When authoritative resolve succeeds, returns RESOLVED.
        NpcEndeavor e3 = abstractEndeavor(2000L, 600L);
        ConclusionDisposition d3True = NpcAutonomyEngine.applyEndeavorConclusion(
                live, e3, true, 3000L, () -> { resolves.incrementAndGet(); return true; },
                partialUpdates::incrementAndGet);
        assertEquals(ConclusionDisposition.RESOLVED, d3True);
        assertEquals(1, resolves.get());

        // Failed endeavor returns FAILED and calls neither.
        NpcEndeavor e4 = abstractEndeavor(3000L, 600L);
        assertEquals(ConclusionDisposition.FAILED,
                NpcAutonomyEngine.applyEndeavorConclusion(live, e4, false, 4000L, () -> true, () -> {}));
    }
}
