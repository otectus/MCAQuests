package dev.otectus.mcaquests.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TrackerLaneTest {
    @Test
    void wideScreensKeepTheFullWidth() {
        assertEquals(200, QuestHudOverlay.laneWidth(640, 1.0F, 4));
        assertEquals(200, QuestHudOverlay.laneWidth(960, 1.0F, 4));
    }

    @Test
    void smallScreensStayClearOfTheBossBars() {
        for (int width : new int[] {427, 480}) {
            assertTrue(4 + QuestHudOverlay.laneWidth(width, 1.0F, 4) < width / 2 - 91);
        }
        assertEquals(100, QuestHudOverlay.laneWidth(320, 1.0F, 4));
    }
}
