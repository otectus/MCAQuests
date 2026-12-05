package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** G34 / W16: a search's outcome is typed, and only a real miss is recorded as one (1.9.0). */
class SearchOutcomeTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("a full queue says 'deferred', and the next request may succeed")
    void fullQueueSignalsDeferral() {
        SearchQueue<String, Integer> queue = new SearchQueue<>(1, 20, 100, 10, true);
        queue.request("a", 0, () -> () -> SearchQueue.Step.pending());
        CompletableFuture<Optional<Integer>> refused = queue.request("b", 0, () -> () -> SearchQueue.Step.pending());
        assertTrue(SearchQueue.isDeferred(refused));

        SearchQueue<String, Integer> legacy = new SearchQueue<>(1, 20, 100, 10);
        legacy.request("a", 0, () -> () -> SearchQueue.Step.pending());
        assertFalse(SearchQueue.isDeferred(legacy.request("b", 0, () -> () -> SearchQueue.Step.pending())),
                "a queue that does not signal keeps the old empty answer");
    }

    @Test
    @DisplayName("deferred is not recorded as tried, so it is asked again on the next pass")
    void deferredIsNotAMiss() {
        ObjectiveProgress progress = new ObjectiveProgress();
        CompletableFuture<Optional<BlockPos>> refused = CompletableFuture.failedFuture(failure());
        // A refusal by a full queue carries SearchQueue.Deferred; use the queue to make a real one.
        SearchQueue<String, BlockPos> queue = new SearchQueue<>(1, 20, 100, 10, true);
        queue.request("busy", 0, () -> () -> SearchQueue.Step.pending());
        CompletableFuture<Optional<BlockPos>> deferred = queue.request("mine", 0, () -> () -> SearchQueue.Step.pending());

        assertEquals(Optional.empty(), LocateCache.resolveAsync(progress, "src", "minecraft:overworld", 100L, 200,
                () -> deferred));
        assertEquals(Optional.of(LocateCache.State.DEFERRED), LocateCache.state(progress, "src"));
        assertFalse(progress.extra().contains("srcTried"), "nothing was searched, so nothing is recorded");

        assertEquals(Optional.empty(), LocateCache.resolveAsync(progress, "src", "minecraft:overworld", 101L, 200,
                () -> refused));
        assertEquals(Optional.of(LocateCache.State.FAILED), LocateCache.state(progress, "src"),
                "a search that threw is a failure, not a statement that nothing is there");
    }

    @Test
    @DisplayName("running, missed and found are told apart")
    void runningMissFound() {
        ObjectiveProgress progress = new ObjectiveProgress();
        CompletableFuture<Optional<BlockPos>> running = new CompletableFuture<>();
        LocateCache.resolveAsync(progress, "k", "minecraft:overworld", 0L, 200, () -> running);
        assertEquals(Optional.of(LocateCache.State.SEARCHING), LocateCache.pending(progress));

        ObjectiveProgress missed = new ObjectiveProgress();
        LocateCache.resolveAsync(missed, "k", "minecraft:overworld", 0L, 200,
                () -> CompletableFuture.completedFuture(Optional.empty()));
        assertEquals(Optional.of(LocateCache.State.MISS), LocateCache.state(missed, "k"));
        assertTrue(missed.extra().contains("kTried"), "a real miss starts the retry interval");

        ObjectiveProgress found = new ObjectiveProgress();
        assertEquals(Optional.of(new BlockPos(1, 2, 3)), LocateCache.resolveAsync(found, "k", "minecraft:overworld",
                0L, 200, () -> CompletableFuture.completedFuture(Optional.of(new BlockPos(1, 2, 3)))));
        assertEquals(Optional.empty(), LocateCache.pending(found), "nothing is outstanding once found");
    }

    private static RuntimeException failure() {
        return new IllegalStateException("search failed");
    }
}
