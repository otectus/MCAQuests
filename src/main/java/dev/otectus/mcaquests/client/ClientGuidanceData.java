package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.map.MapSyncDirtyFlag;
import dev.otectus.mcaquests.quest.guidance.ActiveGuidance;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.quest.guidance.GuidanceSnapshot;
import dev.otectus.mcaquests.quest.guidance.GuideDetail;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.resources.ResourceLocation;

/**
 * Client-side copy of what the server says each of this player's tasks needs next.
 *
 * <p>Read every frame by {@code QuestMarkerRenderer}, once a frame by {@code QuestHudOverlay}, on
 * every rebuild by {@code QuestLogScreen}, and on every client tick by {@code QuestWaypointSync} —
 * and written from the network thread's work queue, hence {@code volatile} plus
 * replace-don't-mutate, the same shape as {@link ClientHighlightData} and {@link ClientQuestData}.
 *
 * <p>One guide per task, spatial or not, and at most one of them primary. The server decides which
 * task and which objective each answer is about and whether the player wants a marker at all, so
 * there is nothing here to filter and no chance of the beam and the villager outline disagreeing:
 * {@link #primary()} is the only thing the marker ever reads. Every surface draws from this one
 * snapshot, so the tracker, the marker, the map and the journal cannot each have their own idea of
 * what a quest is about.
 */
public final class ClientGuidanceData {

    /** One snapshot and everything derived from it, replaced together so readers never see half of each. */
    private record State(GuidanceSnapshot snapshot, List<ActiveGuidance> spatial, Optional<ActiveGuidance> primary) {
        static State of(GuidanceSnapshot snapshot) {
            return new State(snapshot, List.copyOf(snapshot.all()), snapshot.primaryGuidance());
        }
    }

    private static volatile State state = State.of(GuidanceSnapshot.EMPTY);
    private static volatile Optional<GuideDetail> detail = Optional.empty();
    /**
     * Counts replacements of the snapshot, so a reader can tell one apart from the next.
     *
     * <p>Atomic rather than a {@code volatile long}: the writer is the network thread's work queue and
     * the readers are the render and client threads, and {@code revision++} on a volatile field is a
     * read and a write with a gap in the middle — two snapshots landing in one tick could leave the
     * number where it started and a cached anchor believing it was still current.
     */
    private static final AtomicLong REVISION = new AtomicLong();

    private ClientGuidanceData() {
    }

    public static void update(GuidanceSnapshot updated) {
        state = State.of(updated == null ? GuidanceSnapshot.EMPTY : updated);
        REVISION.incrementAndGet();
        MapSyncDirtyFlag.set();
    }

    /**
     * How many snapshots have arrived, as a cheap "has this changed" signal.
     *
     * <p>The marker resolves a fixed target's support surface by reading the world, which is far too
     * much work to do every frame and wrong to cache forever. Comparing this number is how it knows
     * the answer it cached is still about the same target.
     *
     * <p>The map layer is told rather than left to compare: every write here sets
     * {@link MapSyncDirtyFlag}, which is what replaced twenty diffs a second with one per packet.
     */
    public static long revision() {
        return REVISION.get();
    }

    /** How the player asked to be guided, as the server last confirmed it. */
    public static GuidanceMode mode() {
        return state.snapshot().mode();
    }

    /** Every task's next action, in quest-log order then project order. */
    public static List<TaskGuide> tasks() {
        return state.snapshot().tasks();
    }

    /** Player-wide notices: a reward waiting to be paid. */
    public static List<net.minecraft.network.chat.Component> notices() {
        return state.snapshot().notices();
    }

    /** How many tasks the server left out of the summary; they are still in the quest log. */
    public static int hidden() {
        return state.snapshot().hidden();
    }

    /** The task the marker, the outline and the tracker's card are about, or empty. */
    public static Optional<TaskGuide> primaryTask() {
        return state.snapshot().primaryTask();
    }

    /** The guide for the task with this instance key. */
    public static Optional<TaskGuide> task(String instanceKey) {
        return state.snapshot().task(instanceKey);
    }

    /** The guide for this quest from this giver. */
    public static Optional<TaskGuide> taskFor(ResourceLocation questId, UUID villagerUuid) {
        for (TaskGuide task : state.snapshot().tasks()) {
            if (task.kind() == TaskGuide.Kind.QUEST && task.id().equals(questId)
                    && task.villagerUuid().equals(villagerUuid)) {
                return Optional.of(task);
            }
        }
        return Optional.empty();
    }

    /** Every task that has a place, in order. */
    public static List<ActiveGuidance> all() {
        return state.spatial();
    }

    /** The place the world marker stands on and the villager outline belongs to, or empty. */
    public static Optional<ActiveGuidance> primary() {
        return state.primary();
    }

    /** Where this particular quest is sending the player, or empty when it has no place. */
    public static Optional<ActiveGuidance> forQuest(ResourceLocation questId, UUID villagerUuid) {
        for (ActiveGuidance guidance : state.spatial()) {
            if (guidance.kind() == TaskGuide.Kind.QUEST && guidance.isAbout(questId, villagerUuid)) {
                return Optional.of(guidance);
            }
        }
        return Optional.empty();
    }

    /** The detail page the server last sent, when it is about {@code instanceKey}. */
    public static Optional<GuideDetail> detail(String instanceKey) {
        return detail.filter(page -> page.task().instanceKey().equals(instanceKey));
    }

    public static void setDetail(GuideDetail page) {
        // Not a snapshot: the marker's cached anchor is about the snapshot and must not be thrown
        // away every second merely because a detail page is open.
        detail = Optional.ofNullable(page);
    }

    /** The detail page the server last sent, whatever it is about. */
    public static Optional<GuideDetail> detail() {
        return detail;
    }

    /** Drops it all — on disconnect, so a marker cannot survive into the next world. */
    public static void clear() {
        state = State.of(GuidanceSnapshot.EMPTY);
        detail = Optional.empty();
        REVISION.incrementAndGet();
        MapSyncDirtyFlag.set();
    }
}
