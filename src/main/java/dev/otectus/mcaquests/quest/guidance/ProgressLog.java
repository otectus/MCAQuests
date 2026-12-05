package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.GuideProfile;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What just counted, and what was refused, for each player (1.9.0).
 *
 * <p>Two jobs. It notices that an objective's count went up between one guidance pass and the next and
 * turns that into a short acknowledgement ("2 / 3 people"), without any objective's credit path having
 * to announce itself: the pass already reads every count once, so the comparison is free and covers
 * every objective type, an add-on's included. And it keeps a small ring of the last relevant things
 * that happened per player, credited or refused, which the journal's detail page shows as recent
 * progress.
 *
 * <p>Only progress that is earned is acknowledged. A count of what the player is carrying goes up and
 * down as they sort their inventory, and a held condition ticks every second; neither is an event.
 *
 * <p>Session state only. Nothing here is saved: an acknowledgement is a courtesy about the last few
 * seconds, and the first pass after a login records a baseline and announces nothing.
 */
public final class ProgressLog {

    /** How many entries are remembered per player. */
    public static final int RING_SIZE = 32;

    /** One remembered event. */
    public record Entry(String instanceKey, Component line, long gameTime, boolean credited) {
    }

    private static final Map<UUID, Map<String, int[]>> LAST = new ConcurrentHashMap<>();
    private static final Map<UUID, Map<String, Long>> ADVANCED = new ConcurrentHashMap<>();
    private static final Map<UUID, Deque<Entry>> RING = new ConcurrentHashMap<>();

    private ProgressLog() {
    }

    /**
     * Compares {@code plan}'s counts with the last pass and returns an acknowledgement for each earned
     * count that went up. The first sight of a quest is its baseline.
     */
    static List<Component> observe(ServerPlayer player, GuidancePlanner.Plan plan, long now) {
        if (plan.definition() == null) {
            return List.of();
        }
        String key = plan.task().instanceKey();
        Map<String, int[]> seen = LAST.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        int[] current = plan.currents();
        int[] previous = seen.put(key, current.clone());
        if (previous == null || previous.length != current.length) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(1);
        for (int i = 0; i < current.length; i++) {
            if (current[i] <= previous[i]) {
                continue;
            }
            var objective = plan.definition().objectives().get(i);
            GuideProfile profile = ObjectiveGuides.profile(objective);
            if (profile.kind() == ProgressKind.POSSESSION || profile.kind() == ProgressKind.MAINTAINED) {
                continue;
            }
            int required = Math.max(1, objective.required());
            Component line = current[i] >= required
                    ? Component.translatable("mcaquests.guide.ack.done", plan.task().title(), objective.describe())
                    : Component.translatable("mcaquests.guide.ack", plan.task().title(), current[i], required,
                    profile.unit().label());
            lines.add(line);
            remember(player.getUUID(), new Entry(key, line, now, true));
            ADVANCED.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>()).put(key, now);
        }
        return lines;
    }

    /**
     * Compares a village project's shared counts with the previous pass and records an acknowledgement
     * when a counted objective advances.
     */
    static List<Component> observe(ServerPlayer player, dev.otectus.mcaquests.project.ProjectGuides.Plan plan,
                                   long now) {
        String key = plan.task().instanceKey();
        List<dev.otectus.mcaquests.api.guide.ObjectiveGuide> objectives = plan.objectives();
        if (objectives.isEmpty()) {
            return List.of();
        }
        int[] current = new int[objectives.size()];
        for (int i = 0; i < objectives.size(); i++) {
            current[i] = objectives.get(i).current();
        }
        Map<String, int[]> seen = LAST.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        int[] previous = seen.put(key, current);
        if (previous == null || previous.length != current.length) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(1);
        for (int i = 0; i < current.length; i++) {
            if (current[i] <= previous[i]) {
                continue;
            }
            dev.otectus.mcaquests.api.guide.ObjectiveGuide guide = objectives.get(i);
            if (!guide.counted() || guide.kind() == ProgressKind.POSSESSION
                    || guide.kind() == ProgressKind.MAINTAINED) {
                continue;
            }
            int required = Math.max(1, guide.required());
            Component line = current[i] >= required
                    ? Component.translatable("mcaquests.guide.ack.done", plan.task().title(), guide.summary())
                    : Component.translatable("mcaquests.guide.ack", plan.task().title(), current[i], required,
                            guide.unit().label());
            lines.add(line);
            remember(player.getUUID(), new Entry(key, line, now, true));
            ADVANCED.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>()).put(key, now);
        }
        return lines;
    }

    /** Records that something the player did for this task was refused, and why. */
    public static void rejected(ServerPlayer player, String instanceKey, Component line) {
        Deque<Entry> ring = RING.get(player.getUUID());
        if (ring != null && !ring.isEmpty()) {
            Entry last = ring.peekFirst();
            // The same refusal twice in a row is one refusal: a player holding the mouse button down
            // on a counted position does not fill the page with it.
            if (last.instanceKey().equals(instanceKey) && !last.credited()
                    && last.line().getString().equals(line.getString())) {
                return;
            }
        }
        remember(player.getUUID(), new Entry(instanceKey, line, player.level().getGameTime(), false));
    }

    private static void remember(UUID player, Entry entry) {
        Deque<Entry> ring = RING.computeIfAbsent(player, ignored -> new ArrayDeque<>(RING_SIZE));
        synchronized (ring) {
            ring.addFirst(entry);
            while (ring.size() > RING_SIZE) {
                ring.removeLast();
            }
        }
    }

    /** The newest {@code max} remembered lines for one task. */
    public static List<Component> recent(UUID player, String instanceKey, int max) {
        Deque<Entry> ring = RING.get(player);
        if (ring == null) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(max);
        synchronized (ring) {
            for (Entry entry : ring) {
                if (lines.size() >= max) {
                    break;
                }
                if (entry.instanceKey().equals(instanceKey)) {
                    lines.add(entry.line());
                }
            }
        }
        return lines;
    }

    /** The newest {@code max} refusals remembered for one task. */
    public static List<Component> refusals(UUID player, String instanceKey, int max) {
        Deque<Entry> ring = RING.get(player);
        if (ring == null) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(max);
        synchronized (ring) {
            for (Entry entry : ring) {
                if (lines.size() >= max) {
                    break;
                }
                if (!entry.credited() && entry.instanceKey().equals(instanceKey)) {
                    lines.add(entry.line());
                }
            }
        }
        return lines;
    }

    /** Marks a task as just advanced without an acknowledgement: it was accepted a moment ago. */
    static void advanced(UUID player, String instanceKey, long now) {
        ADVANCED.computeIfAbsent(player, ignored -> new HashMap<>()).put(instanceKey, now);
    }

    /** The game time this task last advanced during this session, or {@link Long#MIN_VALUE}. */
    static long lastAdvance(UUID player, String instanceKey) {
        Map<String, Long> advanced = ADVANCED.get(player);
        Long when = advanced == null ? null : advanced.get(instanceKey);
        return when == null ? Long.MIN_VALUE : when;
    }

    /** Drops the counts of tasks the player no longer has, so the maps cannot grow for ever. */
    static void retain(UUID player, java.util.Set<String> liveKeys) {
        Map<String, int[]> seen = LAST.get(player);
        if (seen != null) {
            seen.keySet().retainAll(liveKeys);
        }
        Map<String, Long> advanced = ADVANCED.get(player);
        if (advanced != null) {
            advanced.keySet().retainAll(liveKeys);
        }
    }

    /** Forgets a player: on logout. */
    public static void forget(UUID player) {
        LAST.remove(player);
        ADVANCED.remove(player);
        RING.remove(player);
    }

    /** Forgets everybody: on server stop. */
    public static void clearSessionState() {
        LAST.clear();
        ADVANCED.clear();
        RING.clear();
    }
}
