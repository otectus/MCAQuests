package dev.otectus.mcaquests.client.gui.cinematic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicNineSliceTest {

    @Test
    @DisplayName("patches cover target rectangle completely without overlap or gaps")
    void patchesCoverExactAreaWithoutOverlap() {
        int[][] cases = {
                {48, 48, 12, 10, 20, 320, 220},
                {48, 48, 12, 0, 0, 24, 24},
                {48, 48, 12, 5, 5, 16, 18},
                {36, 36, 8, 12, 14, 9, 7}
        };
        for (int[] c : cases) {
            int srcW = c[0], srcH = c[1], corner = c[2], x0 = c[3], y0 = c[4], w = c[5], h = c[6];
            List<CinematicNineSlice.Patch> patches = CinematicNineSlice.computePatches(
                    0, 0, srcW, srcH, corner, x0, y0, w, h);
            assertFalse(patches.isEmpty());
            long totalArea = 0L;
            for (int i = 0; i < patches.size(); i++) {
                CinematicNineSlice.Patch a = patches.get(i);
                assertTrue(a.width() > 0 && a.height() > 0);
                assertTrue(a.x() >= x0 && a.x() + a.width() <= x0 + w);
                assertTrue(a.y() >= y0 && a.y() + a.height() <= y0 + h);
                totalArea += (long) a.width() * a.height();
                for (int j = i + 1; j < patches.size(); j++) {
                    CinematicNineSlice.Patch b = patches.get(j);
                    boolean overlapX = a.x() < b.x() + b.width() && b.x() < a.x() + a.width();
                    boolean overlapY = a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
                    assertFalse(overlapX && overlapY, "overlapping nine-slice patches");
                }
            }
            assertEquals((long) w * h, totalArea);
        }
    }
}
