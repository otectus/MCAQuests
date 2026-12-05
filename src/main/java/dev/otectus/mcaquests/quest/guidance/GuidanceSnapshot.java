package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.network.NetComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The next action for every one of a player's tasks, how they asked to be guided, and which task the
 * world marker stands on.
 *
 * <p>Until 1.9.0 this was a list of <em>places</em>: a quest with nowhere to point was left out, and
 * the selector marked the first quest that could name a place, whether or not it was the quest the
 * player had chosen to follow. Both were the source of real confusion. A followed delivery with no
 * authored source handed the marker to some other quest; and "following nothing", which the follow
 * key called turning the beacon off, marked a quest anyway.
 *
 * <p>So the payload is a list of tasks, spatial or not, and three rules decide the marker:
 *
 * <ol>
 *   <li><b>{@link GuidanceMode#FOCUS} never substitutes.</b> The followed task is the primary one even
 *       when it has no place. The marker is then absent, and the task's own explanation is what the
 *       tracker shows.</li>
 *   <li><b>{@link GuidanceMode#AUTO} recommends</b> the task {@link AutoFocus} picked, which says why.</li>
 *   <li><b>{@link GuidanceMode#OFF} marks nothing</b>, and carries no place for any task: the client is
 *       not sent coordinates merely to hide them. The action lines still travel, because the journal
 *       still answers.</li>
 * </ol>
 *
 * @param tasks   one entry per active quest and followed project, in quest-log order then project
 *                order, capped at {@link #MAX_TASKS}
 * @param primary index into {@link #tasks} of the task the marker, the outline and the tracker's card
 *                are about, or {@code -1}
 * @param hidden  how many tasks were left out by the cap, so the tracker can say the list goes on
 */
public record GuidanceSnapshot(List<TaskGuide> tasks, int primary, GuidanceMode mode, int hidden,
                               List<net.minecraft.network.chat.Component> notices) {

    /** The most player-wide notices one snapshot carries. */
    public static final int MAX_NOTICES = 4;

    public GuidanceSnapshot(List<TaskGuide> tasks, int primary, GuidanceMode mode, int hidden) {
        this(tasks, primary, mode, hidden, List.of());
    }

    /** The most tasks one snapshot carries. The log itself is never capped; this is the summary only. */
    public static final int MAX_TASKS = 96;

    /** Recommendations, with nothing to recommend. A real message: it takes a marker away. */
    public static final GuidanceSnapshot EMPTY = new GuidanceSnapshot(List.of(), -1, GuidanceMode.AUTO, 0);

    public GuidanceSnapshot {
        tasks = List.copyOf(tasks);
        mode = mode == null ? GuidanceMode.AUTO : mode;
        primary = primary >= 0 && primary < tasks.size() && mode != GuidanceMode.OFF ? primary : -1;
        hidden = Math.max(0, hidden);
        notices = notices == null ? List.of()
                : notices.size() > MAX_NOTICES ? List.copyOf(notices.subList(0, MAX_NOTICES)) : List.copyOf(notices);
    }

    /**
     * The same snapshot with player-wide notices: things the player should know that belong to no
     * active task, such as a reward that is waiting to be paid.
     */
    public GuidanceSnapshot withNotices(List<net.minecraft.network.chat.Component> added) {
        if (added.isEmpty()) {
            return this;
        }
        return new GuidanceSnapshot(tasks, primary, mode, hidden, added);
    }

    /**
     * Builds a snapshot from one guide per task.
     *
     * <p>The whole selection rule, as a pure function over guides that have already been computed,
     * which is what makes it testable without a server.
     *
     * @param tasks      every task's guide, in order
     * @param mode       how the player asked to be guided
     * @param focusIndex under {@link GuidanceMode#FOCUS}, the followed task's index, or -1 when it is
     *                   no longer among the tasks
     * @param autoIndex  under {@link GuidanceMode#AUTO}, the recommended task's index, or -1
     */
    public static GuidanceSnapshot select(List<TaskGuide> tasks, GuidanceMode mode, int focusIndex,
                                          int autoIndex) {
        int wanted = switch (mode) {
            case FOCUS -> focusIndex;
            case AUTO -> autoIndex;
            case OFF -> -1;
        };
        List<TaskGuide> kept = new ArrayList<>(Math.min(tasks.size(), MAX_TASKS));
        int primary = -1;
        int hidden = 0;
        for (int i = 0; i < tasks.size(); i++) {
            boolean isPrimary = i == wanted;
            // The primary task is never the one the cap drops: it takes the last slot if it has to.
            if (kept.size() >= MAX_TASKS && !isPrimary) {
                hidden++;
                continue;
            }
            if (kept.size() >= MAX_TASKS) {
                kept.remove(kept.size() - 1);
                hidden++;
            }
            if (isPrimary) {
                primary = kept.size();
            }
            // Guidance off sends no place at all. Hiding a marker the client was still told about
            // would leave the coordinates one packet dump away from a player who asked not to be led.
            kept.add(mode == GuidanceMode.OFF ? tasks.get(i).withoutTarget() : tasks.get(i));
        }
        if (kept.isEmpty() && mode == GuidanceMode.AUTO) {
            return EMPTY;
        }
        return new GuidanceSnapshot(kept, primary, mode, hidden);
    }

    /** The task the marker and the tracker's card are about, or empty. */
    public Optional<TaskGuide> primaryTask() {
        return primary < 0 ? Optional.empty() : Optional.of(tasks.get(primary));
    }

    /** The primary task's place, when it has one. */
    public Optional<ActiveGuidance> primaryGuidance() {
        return primaryTask().flatMap(TaskGuide::spatial);
    }

    /** Every task that has a place, in order: what the tracker's direction lines and the map read. */
    public List<ActiveGuidance> all() {
        List<ActiveGuidance> spatial = new ArrayList<>(tasks.size());
        for (TaskGuide task : tasks) {
            task.spatial().ifPresent(spatial::add);
        }
        return spatial;
    }

    /** The guide for the task with this instance key, when the snapshot carries it. */
    public Optional<TaskGuide> task(String instanceKey) {
        for (TaskGuide task : tasks) {
            if (task.instanceKey().equals(instanceKey)) {
                return Optional.of(task);
            }
        }
        return Optional.empty();
    }

    public boolean isEmpty() {
        return tasks.isEmpty();
    }

    public static void encode(RegistryFriendlyByteBuf buf, GuidanceSnapshot snapshot) {
        int size = Math.min(snapshot.tasks.size(), MAX_TASKS);
        buf.writeVarInt(size);
        for (int i = 0; i < size; i++) {
            TaskGuide.encode(buf, snapshot.tasks.get(i));
        }
        buf.writeVarInt(snapshot.primary + 1); // +1 so "none" is 0 rather than a 5-byte negative
        buf.writeVarInt(snapshot.mode.ordinal());
        buf.writeVarInt(snapshot.hidden);
        buf.writeVarInt(snapshot.notices.size());
        snapshot.notices.forEach(line -> NetComponents.write(buf, line));
    }

    public static GuidanceSnapshot decode(RegistryFriendlyByteBuf buf) {
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_TASKS) {
            throw new io.netty.handler.codec.DecoderException("guidance task count out of bounds: " + size);
        }
        List<TaskGuide> tasks = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            tasks.add(TaskGuide.decode(buf));
        }
        int primary = buf.readVarInt() - 1;
        GuidanceMode mode = GuidanceMode.byOrdinal(buf.readVarInt());
        int hidden = buf.readVarInt();
        int noticeCount = buf.readVarInt();
        if (noticeCount < 0 || noticeCount > MAX_NOTICES) {
            throw new io.netty.handler.codec.DecoderException("guidance notice count out of bounds: " + noticeCount);
        }
        List<net.minecraft.network.chat.Component> notices = new ArrayList<>(noticeCount);
        for (int i = 0; i < noticeCount; i++) {
            notices.add(NetComponents.read(buf));
        }
        return new GuidanceSnapshot(tasks, primary, mode, hidden, notices);
    }
}
