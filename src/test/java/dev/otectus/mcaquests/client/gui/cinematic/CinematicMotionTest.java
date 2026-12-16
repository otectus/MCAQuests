package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.McaQuestsConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicMotionTest {

    @Test
    @DisplayName("motion transitions ease monotonically in FULL/REDUCED and settle immediately in OFF")
    void motionModesBehaveDeterministically() {
        CinematicMotion motion = new CinematicMotion();
        motion.observe("log", "q1", 0.0F);
        assertEquals(1.0F, motion.openAlpha(0.0F, McaQuestsConfig.UiMotionMode.OFF));
        assertEquals(0, motion.openOffsetY(0.0F, McaQuestsConfig.UiMotionMode.OFF));
        assertEquals(0, motion.openOffsetY(0.0F, McaQuestsConfig.UiMotionMode.REDUCED));

        float a0 = motion.openAlpha(0.0F, McaQuestsConfig.UiMotionMode.FULL);
        motion.tick();
        motion.tick();
        float a2 = motion.openAlpha(0.0F, McaQuestsConfig.UiMotionMode.FULL);
        motion.tick();
        motion.tick();
        float a4 = motion.openAlpha(0.0F, McaQuestsConfig.UiMotionMode.FULL);
        assertTrue(a0 <= a2 && a2 <= a4);
        assertEquals(1.0F, a4);
        assertEquals(0, motion.openOffsetY(0.0F, McaQuestsConfig.UiMotionMode.FULL));
    }
}
