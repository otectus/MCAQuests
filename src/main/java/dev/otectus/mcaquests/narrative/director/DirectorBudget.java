package dev.otectus.mcaquests.narrative.director;

import dev.otectus.mcaquests.McaQuestsConfig;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime processing budget and rolling performance telemetry for {@link NarrativeDirector}.
 */
public final class DirectorBudget {

    private static final AtomicLong EVENTS_PROCESSED = new AtomicLong();
    private static final AtomicLong CIRCUMSTANCES_EVALUATED = new AtomicLong();
    private static final AtomicLong OPPORTUNITIES_GENERATED = new AtomicLong();
    private static final AtomicLong OPPORTUNITIES_RETIRED = new AtomicLong();
    private static final AtomicLong AUTONOMY_ACTIONS = new AtomicLong();
    private static final AtomicLong TOTAL_CYCLES = new AtomicLong();
    private static final AtomicLong TOTAL_CYCLE_NANOS = new AtomicLong();
    private static final AtomicLong LAST_CYCLE_NANOS = new AtomicLong();
    private static final AtomicLong MAX_CYCLE_NANOS = new AtomicLong();

    private DirectorBudget() {
    }

    public static int maxEventsPerTick() {
        return McaQuestsConfig.COMMON.maxEventsPerTick.get();
    }

    public static int maxCircumstancesPerCycle() {
        return McaQuestsConfig.COMMON.maxCircumstancesEvaluatedPerCycle.get();
    }

    public static int maxAutonomyActionsPerCycle() {
        return McaQuestsConfig.COMMON.maxAutonomyActionsPerCycle.get();
    }

    public static int cycleIntervalTicks() {
        return McaQuestsConfig.COMMON.narrativeCycleIntervalTicks.get();
    }

    public static int autonomyIntervalTicks() {
        return McaQuestsConfig.COMMON.npcAutonomyIntervalTicks.get();
    }

    public static void recordEventsProcessed(int count) {
        if (count > 0) EVENTS_PROCESSED.addAndGet(count);
    }

    public static void recordCycle(int circumstancesEval, int oppsCreated, int oppsRetired,
                                   int autonomySteps, long durationNanos) {
        if (circumstancesEval > 0) CIRCUMSTANCES_EVALUATED.addAndGet(circumstancesEval);
        if (oppsCreated > 0) OPPORTUNITIES_GENERATED.addAndGet(oppsCreated);
        if (oppsRetired > 0) OPPORTUNITIES_RETIRED.addAndGet(oppsRetired);
        if (autonomySteps > 0) AUTONOMY_ACTIONS.addAndGet(autonomySteps);
        TOTAL_CYCLES.incrementAndGet();
        TOTAL_CYCLE_NANOS.addAndGet(Math.max(0L, durationNanos));
        LAST_CYCLE_NANOS.set(Math.max(0L, durationNanos));
        MAX_CYCLE_NANOS.accumulateAndGet(Math.max(0L, durationNanos), Math::max);
    }

    public static Snapshot snapshot() {
        long cycles = TOTAL_CYCLES.get();
        double avgMicros = cycles == 0 ? 0.0 : (TOTAL_CYCLE_NANOS.get() / (double) cycles) / 1000.0;
        return new Snapshot(
                EVENTS_PROCESSED.get(),
                CIRCUMSTANCES_EVALUATED.get(),
                OPPORTUNITIES_GENERATED.get(),
                OPPORTUNITIES_RETIRED.get(),
                AUTONOMY_ACTIONS.get(),
                cycles,
                avgMicros,
                LAST_CYCLE_NANOS.get() / 1000.0,
                MAX_CYCLE_NANOS.get() / 1000.0);
    }

    public static void reset() {
        EVENTS_PROCESSED.set(0);
        CIRCUMSTANCES_EVALUATED.set(0);
        OPPORTUNITIES_GENERATED.set(0);
        OPPORTUNITIES_RETIRED.set(0);
        AUTONOMY_ACTIONS.set(0);
        TOTAL_CYCLES.set(0);
        TOTAL_CYCLE_NANOS.set(0);
        LAST_CYCLE_NANOS.set(0);
        MAX_CYCLE_NANOS.set(0);
    }

    public record Snapshot(
            long eventsProcessed,
            long circumstancesEvaluated,
            long opportunitiesGenerated,
            long opportunitiesRetired,
            long autonomyActions,
            long totalCycles,
            double avgCycleMicros,
            double lastCycleMicros,
            double maxCycleMicros) {
    }
}
