package dev.otectus.mcaquests.client;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Immutable invalidation key, measurement cache, scroll anchor, and action-ID focus helper for
 * {@link QuestLogScreen} (LOW-05, HV-02 / T4.2).
 *
 * <p>Deliberately free of Minecraft GL/Screen types so cache invalidation, unchanged-tick hits,
 * scroll anchoring, and focus preservation are directly unit-testable.
 */
public record JournalLayoutKey(
        long contentRevision,
        long affairsRevision,
        String languageCode,
        int guiScalePercent,
        int width,
        int height,
        boolean cinematic,
        String filterMode,
        String sortMode,
        String searchQuery,
        String selectedInstanceKey,
        String guidanceMode,
        String primaryTaskKey,
        String mapPinSupport,
        boolean showContext,
        int noticeHash,
        int choicesHash) {

    public JournalLayoutKey {
        languageCode = languageCode == null ? "" : languageCode;
        filterMode = filterMode == null ? "" : filterMode;
        sortMode = sortMode == null ? "" : sortMode;
        searchQuery = searchQuery == null ? "" : searchQuery;
        selectedInstanceKey = selectedInstanceKey == null ? "" : selectedInstanceKey;
        guidanceMode = guidanceMode == null ? "" : guidanceMode;
        primaryTaskKey = primaryTaskKey == null ? "" : primaryTaskKey;
        mapPinSupport = mapPinSupport == null ? "" : mapPinSupport;
    }

    /**
     * Single-slot layout cache keyed by {@link JournalLayoutKey}. On unchanged ticks
     * {@link #getOrCompute} returns the cached measurement without invoking the supplier, recording
     * exact hit/recompute counts for telemetry and regression tests.
     */
    public static final class Cache<T> {
        @Nullable
        private JournalLayoutKey lastKey;
        @Nullable
        private T cached;
        private long hits;
        private long recomputes;

        public T getOrCompute(JournalLayoutKey key, Supplier<T> supplier) {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(supplier, "supplier");
            if (key.equals(lastKey) && cached != null) {
                hits++;
                return cached;
            }
            T computed = supplier.get();
            lastKey = key;
            cached = computed;
            recomputes++;
            return computed;
        }

        public boolean matches(@Nullable JournalLayoutKey key) {
            return key != null && key.equals(lastKey);
        }

        public void invalidate() {
            lastKey = null;
            cached = null;
        }

        public long hits() {
            return hits;
        }

        public long recomputes() {
            return recomputes;
        }
    }

    /** One scrollable row band in content coordinates. */
    public record RowBand(String instanceKey, int contentY, int height) {
    }

    /**
     * Anchor capturing the first visible row before a rebuild so rebuilding when rows above change
     * height keeps the player's reading position steady (HV-02).
     */
    public record ScrollAnchor(String instanceKey, int offsetWithinRow, int fallbackScroll) {

        public static ScrollAnchor capture(List<RowBand> rows, int currentScroll) {
            int safeScroll = Math.max(0, currentScroll);
            for (RowBand row : rows) {
                if (row.contentY() + row.height() > safeScroll) {
                    int offset = Math.max(0, safeScroll - row.contentY());
                    return new ScrollAnchor(row.instanceKey(), offset, safeScroll);
                }
            }
            return new ScrollAnchor("", 0, safeScroll);
        }

        public int resolve(List<RowBand> newRows, int maxScroll) {
            int safeMax = Math.max(0, maxScroll);
            if (!instanceKey.isEmpty()) {
                for (RowBand row : newRows) {
                    if (instanceKey.equals(row.instanceKey())) {
                        int target = row.contentY() + Math.min(offsetWithinRow, Math.max(0, row.height() - 1));
                        return Math.max(0, Math.min(safeMax, target));
                    }
                }
            }
            return Math.max(0, Math.min(safeMax, fallbackScroll));
        }
    }

    /** Stable keyboard focus identity independent of widget object identity or localized label. */
    public static String actionId(String scope, String key, String action) {
        return (scope == null ? "" : scope) + ":" + (key == null ? "" : key) + ":" + (action == null ? "" : action);
    }
}
