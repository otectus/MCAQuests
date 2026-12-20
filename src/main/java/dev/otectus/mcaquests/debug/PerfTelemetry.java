package dev.otectus.mcaquests.debug;

import dev.otectus.mcaquests.McaQuestsConfig;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAccumulator;

/**
 * Opt-in, zero-double-encode performance telemetry for server snapshot/tick budgets and client
 * journal layout caching (HV-03 / T4.2).
 *
 * <p>Disabled by default via {@code McaQuestsConfig.COMMON.enablePerfTelemetry}. When disabled,
 * callers skip timing work altogether so production servers pay no measurable overhead.
 */
public final class PerfTelemetry {

    private static volatile Boolean testOverride;

    private static final AtomicLong QUEST_LOG_BUILDS = new AtomicLong();
    private static final AtomicLong QUEST_LOG_SUPPRESSED = new AtomicLong();
    private static final AtomicLong QUEST_LOG_TOTAL_NS = new AtomicLong();
    private static final LongAccumulator QUEST_LOG_MAX_NS = new LongAccumulator(Math::max, 0L);

    private static final AtomicLong WORLD_AFFAIRS_BUILDS = new AtomicLong();
    private static final AtomicLong WORLD_AFFAIRS_COALESCED = new AtomicLong();
    private static final AtomicLong WORLD_AFFAIRS_TOTAL_NS = new AtomicLong();
    private static final LongAccumulator WORLD_AFFAIRS_MAX_NS = new LongAccumulator(Math::max, 0L);

    private static final AtomicLong GUIDANCE_FLUSHES = new AtomicLong();
    private static final AtomicLong GUIDANCE_TOTAL_NS = new AtomicLong();
    private static final LongAccumulator GUIDANCE_MAX_NS = new LongAccumulator(Math::max, 0L);

    private static final AtomicLong PROJECT_SYNCS = new AtomicLong();
    private static final AtomicLong PROJECT_TOTAL_NS = new AtomicLong();
    private static final LongAccumulator PROJECT_MAX_NS = new LongAccumulator(Math::max, 0L);

    private static final AtomicLong JOURNAL_LAYOUT_HITS = new AtomicLong();
    private static final AtomicLong JOURNAL_LAYOUT_RECOMPUTES = new AtomicLong();
    private static final AtomicLong JOURNAL_REBUILDS = new AtomicLong();

    private PerfTelemetry() {
    }

    public static boolean isEnabled() {
        Boolean override = testOverride;
        if (override != null) {
            return override;
        }
        try {
            return McaQuestsConfig.COMMON.enablePerfTelemetry.get();
        } catch (IllegalStateException | NullPointerException ignored) {
            return false;
        }
    }

    /** Test-only override to toggle telemetry without a loaded ModConfigSpec. Pass null to clear. */
    public static void setTestOverride(Boolean enabled) {
        testOverride = enabled;
    }

    public static long startTimer() {
        return isEnabled() ? System.nanoTime() : 0L;
    }

    public static void recordQuestLogBuild(long startedNs) {
        if (startedNs == 0L) {
            return;
        }
        long elapsed = Math.max(0L, System.nanoTime() - startedNs);
        QUEST_LOG_BUILDS.incrementAndGet();
        QUEST_LOG_TOTAL_NS.addAndGet(elapsed);
        QUEST_LOG_MAX_NS.accumulate(elapsed);
    }

    public static void recordQuestLogSuppressed() {
        if (isEnabled()) {
            QUEST_LOG_SUPPRESSED.incrementAndGet();
        }
    }

    public static void recordWorldAffairsBuild(long startedNs) {
        if (startedNs == 0L) {
            return;
        }
        long elapsed = Math.max(0L, System.nanoTime() - startedNs);
        WORLD_AFFAIRS_BUILDS.incrementAndGet();
        WORLD_AFFAIRS_TOTAL_NS.addAndGet(elapsed);
        WORLD_AFFAIRS_MAX_NS.accumulate(elapsed);
    }

    public static void recordWorldAffairsCoalesced() {
        if (isEnabled()) {
            WORLD_AFFAIRS_COALESCED.incrementAndGet();
        }
    }

    public static void recordGuidanceFlush(long startedNs) {
        if (startedNs == 0L) {
            return;
        }
        long elapsed = Math.max(0L, System.nanoTime() - startedNs);
        GUIDANCE_FLUSHES.incrementAndGet();
        GUIDANCE_TOTAL_NS.addAndGet(elapsed);
        GUIDANCE_MAX_NS.accumulate(elapsed);
    }

    public static void recordProjectSync(long startedNs) {
        if (startedNs == 0L) {
            return;
        }
        long elapsed = Math.max(0L, System.nanoTime() - startedNs);
        PROJECT_SYNCS.incrementAndGet();
        PROJECT_TOTAL_NS.addAndGet(elapsed);
        PROJECT_MAX_NS.accumulate(elapsed);
    }

    public static void recordJournalLayoutHit() {
        if (isEnabled()) {
            JOURNAL_LAYOUT_HITS.incrementAndGet();
        }
    }

    public static void recordJournalLayoutRecompute() {
        if (isEnabled()) {
            JOURNAL_LAYOUT_RECOMPUTES.incrementAndGet();
        }
    }

    public static void recordJournalRebuild() {
        if (isEnabled()) {
            JOURNAL_REBUILDS.incrementAndGet();
        }
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                isEnabled(),
                QUEST_LOG_BUILDS.get(), QUEST_LOG_SUPPRESSED.get(),
                QUEST_LOG_TOTAL_NS.get(), QUEST_LOG_MAX_NS.get(),
                WORLD_AFFAIRS_BUILDS.get(), WORLD_AFFAIRS_COALESCED.get(),
                WORLD_AFFAIRS_TOTAL_NS.get(), WORLD_AFFAIRS_MAX_NS.get(),
                GUIDANCE_FLUSHES.get(), GUIDANCE_TOTAL_NS.get(), GUIDANCE_MAX_NS.get(),
                PROJECT_SYNCS.get(), PROJECT_TOTAL_NS.get(), PROJECT_MAX_NS.get(),
                JOURNAL_LAYOUT_HITS.get(), JOURNAL_LAYOUT_RECOMPUTES.get(), JOURNAL_REBUILDS.get());
    }

    public static void reset() {
        QUEST_LOG_BUILDS.set(0L);
        QUEST_LOG_SUPPRESSED.set(0L);
        QUEST_LOG_TOTAL_NS.set(0L);
        QUEST_LOG_MAX_NS.reset();
        WORLD_AFFAIRS_BUILDS.set(0L);
        WORLD_AFFAIRS_COALESCED.set(0L);
        WORLD_AFFAIRS_TOTAL_NS.set(0L);
        WORLD_AFFAIRS_MAX_NS.reset();
        GUIDANCE_FLUSHES.set(0L);
        GUIDANCE_TOTAL_NS.set(0L);
        GUIDANCE_MAX_NS.reset();
        PROJECT_SYNCS.set(0L);
        PROJECT_TOTAL_NS.set(0L);
        PROJECT_MAX_NS.reset();
        JOURNAL_LAYOUT_HITS.set(0L);
        JOURNAL_LAYOUT_RECOMPUTES.set(0L);
        JOURNAL_REBUILDS.set(0L);
    }

    public static String formatReport(int pendingGuidance, int pendingAffairs) {
        Snapshot s = snapshot();
        return String.format(Locale.ROOT,
                "PerfTelemetry [enabled=%s, pendingGuidance=%d, pendingAffairs=%d]%n"
                        + "  quest_log: builds=%d suppressed=%d avg=%.3fms max=%.3fms%n"
                        + "  world_affairs: builds=%d coalesced=%d avg=%.3fms max=%.3fms%n"
                        + "  guidance_flush: runs=%d avg=%.3fms max=%.3fms%n"
                        + "  project_sync: runs=%d avg=%.3fms max=%.3fms%n"
                        + "  journal_ui: hits=%d recomputes=%d rebuilds=%d",
                s.enabled(), pendingGuidance, pendingAffairs,
                s.questLogBuilds(), s.questLogSuppressed(), avgMs(s.questLogTotalNs(), s.questLogBuilds()), ms(s.questLogMaxNs()),
                s.worldAffairsBuilds(), s.worldAffairsCoalesced(), avgMs(s.worldAffairsTotalNs(), s.worldAffairsBuilds()), ms(s.worldAffairsMaxNs()),
                s.guidanceFlushes(), avgMs(s.guidanceTotalNs(), s.guidanceFlushes()), ms(s.guidanceMaxNs()),
                s.projectSyncs(), avgMs(s.projectTotalNs(), s.projectSyncs()), ms(s.projectMaxNs()),
                s.journalLayoutHits(), s.journalLayoutRecomputes(), s.journalRebuilds());
    }

    private static double avgMs(long totalNs, long count) {
        return count <= 0L ? 0.0 : (totalNs / (double) count) / 1_000_000.0;
    }

    private static double ms(long ns) {
        return ns / 1_000_000.0;
    }

    public record Snapshot(
            boolean enabled,
            long questLogBuilds,
            long questLogSuppressed,
            long questLogTotalNs,
            long questLogMaxNs,
            long worldAffairsBuilds,
            long worldAffairsCoalesced,
            long worldAffairsTotalNs,
            long worldAffairsMaxNs,
            long guidanceFlushes,
            long guidanceTotalNs,
            long guidanceMaxNs,
            long projectSyncs,
            long projectTotalNs,
            long projectMaxNs,
            long journalLayoutHits,
            long journalLayoutRecomputes,
            long journalRebuilds) {
    }
}
