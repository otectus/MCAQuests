package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Opt-in situation traces (2.0.5): what a detector read, what it decided, why an opening was or was
 * not allowed, and which players were sent a toast.
 *
 * <p>Off by default ({@code debug.situationTrace}, or {@code /mcaquests situation trace on}). When on,
 * a repeated observation with the same outcome is logged at most once per {@link #REPEAT_TICKS} per
 * village, so a quiet village costs one line a minute; a change of outcome, an opening and every toast
 * packet are always logged. Each line starts with {@code [MCA: Quests][trace]} so it can be grepped
 * out of a server log and laid beside the client's receipt lines.
 */
public final class SituationTrace {

    /** How long an unchanged observation stays quiet once logged. */
    static final long REPEAT_TICKS = 1200L;
    private static final int MAX_KEYS = 512;

    @Nullable
    private static volatile Boolean runtimeOverride;
    private static final Map<String, Entry> LAST = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
            return size() > MAX_KEYS;
        }
    };

    private record Entry(String outcome, long tick) {
    }

    private SituationTrace() {
    }

    public static boolean enabled() {
        Boolean override = runtimeOverride;
        if (override != null) {
            return override;
        }
        try {
            return McaQuestsConfig.COMMON.situationTrace.get();
        } catch (RuntimeException e) {
            return false; // config not loaded (unit tests)
        }
    }

    /** Runtime switch from the command; {@code null} returns control to the config. */
    public static void setRuntime(@Nullable Boolean enabled) {
        runtimeOverride = enabled;
        synchronized (LAST) {
            LAST.clear();
        }
    }

    /**
     * Logs a repeatable observation for {@code key} unless the same outcome was logged within
     * {@link #REPEAT_TICKS}. Returns whether it was logged.
     */
    public static boolean observe(String key, String outcome, long tick, String message, Object... args) {
        if (!enabled()) {
            return false;
        }
        if (!shouldLog(key, outcome, tick)) {
            return false;
        }
        McaQuests.LOGGER.info("[MCA: Quests][trace] " + message, args);
        return true;
    }

    /** Logs an event that is always worth a line (an opening, a packet, a repair). */
    public static void event(String message, Object... args) {
        if (enabled()) {
            McaQuests.LOGGER.info("[MCA: Quests][trace] " + message, args);
        }
    }

    /** The rate limiter, package-visible for tests. */
    static boolean shouldLog(String key, String outcome, long tick) {
        synchronized (LAST) {
            Entry previous = LAST.get(key);
            if (previous != null && previous.outcome().equals(outcome)
                    && tick >= previous.tick() && tick - previous.tick() < REPEAT_TICKS) {
                return false;
            }
            LAST.put(key, new Entry(outcome, tick));
            return true;
        }
    }
}
