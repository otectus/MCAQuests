package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.debug.PerfTelemetry;
import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices;
import dev.otectus.mcaquests.quest.RecoveryReasons;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for T4.2 (`MED-02`, `MED-07`, `LOW-05`, `HV-02`, `HV-03`):
 * O(1) journal layout invalidation, scroll anchoring, structural choice equality,
 * safe recovery-reason fallback, coalesced dirty sync, and opt-in telemetry.
 */
class JournalLayoutKeyTest {

    @AfterEach
    void tearDown() {
        PerfTelemetry.setTestOverride(null);
        PerfTelemetry.reset();
        ClientWorldAffairsData.clear();
        WorldAffairsSync.clearSessionState();
    }

    private static JournalLayoutKey baseKey() {
        return new JournalLayoutKey(
                10L, 4L, "en_us", 200, 854, 480, true,
                "ALL", "URGENCY", "", "inst-1",
                "AUTO", "inst-1", "NONE", true, 123, 456);
    }

    @Test
    @DisplayName("unchanged ticks hit the layout cache with zero card recomputations (LOW-05)")
    void unchangedTicksDoNotRecompute() {
        JournalLayoutKey.Cache<Integer> cache = new JournalLayoutKey.Cache<>();
        AtomicInteger builds = new AtomicInteger();
        JournalLayoutKey key = baseKey();

        assertEquals(1, cache.getOrCompute(key, builds::incrementAndGet));
        for (int tick = 0; tick < 200; tick++) {
            assertEquals(1, cache.getOrCompute(baseKey(), builds::incrementAndGet));
        }
        assertEquals(1, builds.get(), "200 unchanged ticks must trigger 0 extra recomputes");
        assertEquals(1L, cache.recomputes());
        assertEquals(200L, cache.hits());
    }

    @Test
    @DisplayName("mutating any key dimension invalidates the layout cache cleanly")
    void everyDimensionInvalidatesCache() {
        JournalLayoutKey b = baseKey();
        List<JournalLayoutKey> mutated = List.of(
                new JournalLayoutKey(11L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 5L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "es_es", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 300, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 1280, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 720, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, false, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "READY", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "NAME", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "wheat", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-2", "AUTO", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "FOCUS", "inst-1", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-2", "NONE", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "ATLAS", true, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", false, 123, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 999, 456),
                new JournalLayoutKey(10L, 4L, "en_us", 200, 854, 480, true, "ALL", "URGENCY", "", "inst-1", "AUTO", "inst-1", "NONE", true, 123, 789)
        );
        JournalLayoutKey.Cache<Integer> cache = new JournalLayoutKey.Cache<>();
        cache.getOrCompute(b, () -> 0);
        for (int i = 0; i < mutated.size(); i++) {
            assertNotEquals(b, mutated.get(i), "mutation #" + i + " must differ from base key");
            assertFalse(cache.matches(mutated.get(i)));
            int expected = i + 1;
            cache.getOrCompute(mutated.get(i), () -> expected);
        }
        assertEquals(1 + mutated.size(), cache.recomputes());
    }

    @Test
    @DisplayName("ScrollAnchor keeps the first visible instance anchored across height changes (HV-02)")
    void scrollAnchorTracksFirstVisibleInstance() {
        List<JournalLayoutKey.RowBand> before = List.of(
                new JournalLayoutKey.RowBand("q1", 0, 40),
                new JournalLayoutKey.RowBand("q2", 44, 50),
                new JournalLayoutKey.RowBand("q3", 98, 40));
        // Scrolled 10px into q2 (y = 54).
        JournalLayoutKey.ScrollAnchor anchor = JournalLayoutKey.ScrollAnchor.capture(before, 54);
        assertEquals("q2", anchor.instanceKey());
        assertEquals(10, anchor.offsetWithinRow());

        // q1 grows by 30px above q2; resolving keeps viewport 10px into q2 (74 + 10 = 84).
        List<JournalLayoutKey.RowBand> afterGrowth = List.of(
                new JournalLayoutKey.RowBand("q1", 0, 70),
                new JournalLayoutKey.RowBand("q2", 74, 50),
                new JournalLayoutKey.RowBand("q3", 128, 40));
        assertEquals(84, anchor.resolve(afterGrowth, 200));

        // If q2 disappears, resolve falls back cleanly and clamps to maxScroll.
        List<JournalLayoutKey.RowBand> q2Gone = List.of(
                new JournalLayoutKey.RowBand("q1", 0, 40));
        assertEquals(20, anchor.resolve(q2Gone, 20));
    }

    @Test
    @DisplayName("ClientWorldAffairsData compares pending choices structurally and ignores identical snapshots (MED-07)")
    void pendingChoicesStructuralEquality() {
        ResourceLocation qid = new ResourceLocation("mcaquests", "arc/branch");
        PendingQuestChoices p1 = new PendingQuestChoices("inst-a", qid, "node_1", List.of(
                new ChoiceEntry("opt_a", Component.literal("Help"), Component.literal("Tip"), true, Component.empty())));
        PendingQuestChoices p1Copy = new PendingQuestChoices("inst-a", qid, "node_1", List.of(
                new ChoiceEntry("opt_a", Component.literal("Help"), Component.literal("Tip"), true, Component.empty())));
        PendingQuestChoices pNodeChanged = new PendingQuestChoices("inst-a", qid, "node_2", List.of(
                new ChoiceEntry("opt_a", Component.literal("Help"), Component.literal("Tip"), true, Component.empty())));
        PendingQuestChoices pAvailChanged = new PendingQuestChoices("inst-a", qid, "node_1", List.of(
                new ChoiceEntry("opt_a", Component.literal("Help"), Component.literal("Tip"), false,
                        Component.literal("Locked"))));

        assertTrue(ClientWorldAffairsData.samePendingChoices(p1, p1Copy));
        assertFalse(ClientWorldAffairsData.samePendingChoices(p1, pNodeChanged),
                "node change with identical choice ID must invalidate open screens");
        assertFalse(ClientWorldAffairsData.samePendingChoices(p1, pAvailChanged),
                "availability/reason change must invalidate open screens");

        ClientWorldAffairsData.update(new S2CSyncWorldAffairsPacket(List.of(), List.of(), List.of(p1), List.of()));
        long rev1 = ClientWorldAffairsData.affairsRevision();
        int hash1 = ClientWorldAffairsData.choicesHashFor(List.of("inst-a"));

        // Identical snapshot must not bump affairsRevision.
        ClientWorldAffairsData.update(new S2CSyncWorldAffairsPacket(List.of(), List.of(), List.of(p1Copy), List.of()));
        assertEquals(rev1, ClientWorldAffairsData.affairsRevision());
        assertEquals(hash1, ClientWorldAffairsData.choicesHashFor(List.of("inst-a")));

        // Node transition bumps revision and changes choice hash.
        ClientWorldAffairsData.update(new S2CSyncWorldAffairsPacket(List.of(), List.of(), List.of(pNodeChanged), List.of()));
        assertEquals(rev1 + 1, ClientWorldAffairsData.affairsRevision());
        assertNotEquals(hash1, ClientWorldAffairsData.choicesHashFor(List.of("inst-a")));

        // Empty replacement clears pending choices cleanly.
        ClientWorldAffairsData.update(new S2CSyncWorldAffairsPacket(List.of(), List.of(), List.of(), List.of()));
        assertTrue(ClientWorldAffairsData.pendingChoicesFor("inst-a").isEmpty());
        assertEquals(rev1 + 2, ClientWorldAffairsData.affairsRevision());
    }

    @Test
    @DisplayName("RecoveryReasons restricts bare wire keys to the approved set with safe fallback (HV-02)")
    void recoveryReasonSanitization() {
        assertEquals(RecoveryReasons.CHANGED, RecoveryReasons.sanitizeBareKey(RecoveryReasons.CHANGED));
        assertEquals(RecoveryReasons.ISSUER_UNAVAILABLE, RecoveryReasons.sanitizeBareKey(RecoveryReasons.ISSUER_UNAVAILABLE));
        assertEquals(RecoveryReasons.INTAKE_CLOSED, RecoveryReasons.sanitizeBareKey(RecoveryReasons.INTAKE_CLOSED));
        assertEquals(RecoveryReasons.PAUSED_CONTENT, RecoveryReasons.sanitizeBareKey(RecoveryReasons.PAUSED_CONTENT));
        assertEquals(RecoveryReasons.STORED, RecoveryReasons.sanitizeBareKey(RecoveryReasons.STORED));
        assertEquals(RecoveryReasons.REVIEW, RecoveryReasons.sanitizeBareKey(RecoveryReasons.REVIEW));
        // Parameterized command keys or unknown suffixes must never leak bare onto the wire.
        assertEquals(RecoveryReasons.UNKNOWN, RecoveryReasons.sanitizeBareKey(RecoveryReasons.RETRY_PAID));
        assertEquals(RecoveryReasons.UNKNOWN, RecoveryReasons.sanitizeBareKey("mcaquests.ui.recovery.nonexistent"));
        assertEquals(RecoveryReasons.UNKNOWN, RecoveryReasons.sanitizeBareKey(""));
        assertEquals(RecoveryReasons.UNKNOWN, RecoveryReasons.sanitizeBareKey(null));
    }

    @Test
    @DisplayName("PerfTelemetry stays dormant when disabled and records coalesced sync + layout stats when enabled (HV-03)")
    void telemetryAndWorldAffairsCoalescing() {
        PerfTelemetry.reset();
        PerfTelemetry.setTestOverride(false);
        assertEquals(0L, PerfTelemetry.startTimer());
        PerfTelemetry.recordQuestLogSuppressed();
        PerfTelemetry.recordJournalLayoutHit();
        assertEquals(0L, PerfTelemetry.snapshot().questLogSuppressed());
        assertEquals(0L, PerfTelemetry.snapshot().journalLayoutHits());

        PerfTelemetry.setTestOverride(true);
        long t0 = PerfTelemetry.startTimer();
        assertTrue(t0 != 0L);
        PerfTelemetry.recordQuestLogBuild(t0);
        PerfTelemetry.recordQuestLogSuppressed();
        PerfTelemetry.recordJournalLayoutHit();
        PerfTelemetry.recordJournalLayoutRecompute();
        PerfTelemetry.recordJournalRebuild();

        UUID player = UUID.randomUUID();
        WorldAffairsSync.markDirty(player);
        WorldAffairsSync.markDirty(player);
        WorldAffairsSync.markDirty(player);
        assertEquals(1, WorldAffairsSync.pendingDirtyCount(), "repeated marks in one tick coalesce to 1");
        assertEquals(2L, PerfTelemetry.snapshot().worldAffairsCoalesced());

        String report = PerfTelemetry.formatReport(0, WorldAffairsSync.pendingDirtyCount());
        assertTrue(report.contains("enabled=true"));
        assertTrue(report.contains("coalesced=2"));
        assertTrue(report.contains("hits=1 recomputes=1 rebuilds=1"));

        WorldAffairsSync.clearPlayer(player);
        assertEquals(0, WorldAffairsSync.pendingDirtyCount());
    }
}
