package dev.otectus.mcaquests.client.gui.cinematic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicGeometryTest {

    private static final int[][] RESOLUTIONS = {
            {320, 240},
            {427, 240},
            {640, 360},
            {854, 480},
            {1280, 720},
            {1920, 1080},
            {2560, 1080},
            {3440, 1440}
    };
    private static final double[] SCALES = {0.8D, 1.0D, 1.35D};

    @Test
    @DisplayName("modal layouts fit inside viewport with non-overlapping bands across resolutions")
    void modalLayoutsNeverOverlapOrClip() {
        for (int[] res : RESOLUTIONS) {
            for (double scale : SCALES) {
                CinematicGeometry.ModalLayout l = CinematicGeometry.computeModal(
                        res[0], res[1], scale, true, 100, 68, 120);
                assertInsideScreen(l.window(), res[0], res[1]);
                assertInsideScreen(l.titlePlaque(), res[0], res[1]);
                assertTrue(l.bodyArea().width() >= 60 && l.bodyArea().height() >= 24);
                assertTrue(l.bodyArea().bottom() <= l.footerBar().y(), "body overlaps footer");
                assertTrue(l.scrollbar().x() >= l.bodyArea().right(), "scrollbar overlaps body");
                if (l.hintBar() != null) {
                    assertInsideScreen(l.hintBar(), res[0], res[1]);
                    assertTrue(l.hintBar().y() >= l.window().bottom(), "hint bar overlaps window");
                }
            }
        }
    }

    @Test
    @DisplayName("journal layouts switch between split-pane and single-column cleanly without overlap")
    void journalLayoutsSwitchCleanly() {
        for (int[] res : RESOLUTIONS) {
            for (double scale : SCALES) {
                CinematicGeometry.JournalLayout l = CinematicGeometry.computeJournal(
                        res[0], res[1], scale, true, true, true, 120);
                assertInsideScreen(l.window(), res[0], res[1]);
                assertInsideScreen(l.titlePlaque(), res[0], res[1]);
                assertTrue(l.tabStrip().y() >= l.titlePlaque().bottom(), "tabs overlap title plaque");
                assertTrue(l.toolbar().y() >= l.tabStrip().bottom(), "toolbar overlaps tabs");
                assertTrue(l.listPane().y() >= l.toolbar().bottom(), "list overlaps toolbar");
                assertTrue(l.listPane().bottom() <= l.footerBar().y(), "list overlaps footer");
                if (l.splitPane()) {
                    assertTrue(l.detailPane().x() >= l.listPane().right(), "split panes overlap");
                    assertTrue(l.listScrollbar().x() >= l.listViewport().right());
                    assertTrue(l.detailScrollbar().x() >= l.detailViewport().right());
                }
            }
        }
        CinematicGeometry.JournalLayout compact = CinematicGeometry.computeJournal(
                320, 240, 1.0D, true, true, true, 90);
        assertFalse(compact.splitPane(), "320px viewport must fall back to single-column layout");
    }

    private static void assertInsideScreen(CinematicGeometry.Rect r, int sw, int sh) {
        assertTrue(r.x() >= 0 && r.y() >= 0, "negative origin: " + r);
        assertTrue(r.right() <= sw && r.bottom() <= sh, "exceeds screen " + sw + "x" + sh + ": " + r);
    }
}
