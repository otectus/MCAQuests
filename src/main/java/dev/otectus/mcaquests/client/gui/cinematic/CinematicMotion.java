package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.McaQuestsConfig;

/**
 * Pure client-clocked transition state for CINEMATIC quest interfaces.
 *
 * <p>Keeps transitions brisk and non-blocking so keyboard or pointer actions always respond
 * immediately without waiting on decorative animation.
 */
public final class CinematicMotion {

    private static final float ENTER_TICKS_FULL = 3.5F;
    private static final float ENTER_TICKS_REDUCED = 2.0F;
    private static final int ENTER_OFFSET_PX = 4;
    private static final float SECTION_TICKS_FULL = 2.5F;
    private static final float SECTION_TICKS_REDUCED = 1.5F;

    private long tick;
    private boolean opened;
    private float openedAt;
    private String activeSection = "";
    private float sectionChangedAt;
    private String activeSelection = "";
    private float selectionChangedAt;

    public void tick() {
        tick++;
    }

    public float now(float partialTick) {
        return tick + Math.max(0.0F, Math.min(1.0F, partialTick));
    }

    public void observe(String sectionKey, String selectionKey, float partialTick) {
        float t = now(partialTick);
        if (!opened) {
            opened = true;
            openedAt = t;
            sectionChangedAt = t;
            selectionChangedAt = t;
        }
        String sec = sectionKey == null ? "" : sectionKey;
        if (!sec.equals(activeSection)) {
            activeSection = sec;
            sectionChangedAt = t;
        }
        String sel = selectionKey == null ? "" : selectionKey;
        if (!sel.equals(activeSelection)) {
            activeSelection = sel;
            selectionChangedAt = t;
        }
    }

    public float openAlpha(float partialTick, McaQuestsConfig.UiMotionMode mode) {
        if (mode == McaQuestsConfig.UiMotionMode.OFF) {
            return 1.0F;
        }
        float dur = mode == McaQuestsConfig.UiMotionMode.REDUCED ? ENTER_TICKS_REDUCED : ENTER_TICKS_FULL;
        return easeOutCubic((now(partialTick) - openedAt) / dur);
    }

    public int openOffsetY(float partialTick, McaQuestsConfig.UiMotionMode mode) {
        if (mode != McaQuestsConfig.UiMotionMode.FULL) {
            return 0;
        }
        float p = openAlpha(partialTick, mode);
        return Math.round((1.0F - p) * ENTER_OFFSET_PX);
    }

    public float sectionAlpha(float partialTick, McaQuestsConfig.UiMotionMode mode) {
        if (mode == McaQuestsConfig.UiMotionMode.OFF) {
            return 1.0F;
        }
        float dur = mode == McaQuestsConfig.UiMotionMode.REDUCED ? SECTION_TICKS_REDUCED : SECTION_TICKS_FULL;
        return easeOutCubic((now(partialTick) - sectionChangedAt) / dur);
    }

    public float selectionAlpha(float partialTick, McaQuestsConfig.UiMotionMode mode) {
        if (mode == McaQuestsConfig.UiMotionMode.OFF) {
            return 1.0F;
        }
        float dur = mode == McaQuestsConfig.UiMotionMode.REDUCED ? SECTION_TICKS_REDUCED : SECTION_TICKS_FULL;
        return easeOutCubic((now(partialTick) - selectionChangedAt) / dur);
    }

    public void reset() {
        tick = 0L;
        opened = false;
        openedAt = 0.0F;
        activeSection = "";
        sectionChangedAt = 0.0F;
        activeSelection = "";
        selectionChangedAt = 0.0F;
    }

    public static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    public static float easeOutCubic(float t) {
        float c = clamp01(t);
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv;
    }
}
