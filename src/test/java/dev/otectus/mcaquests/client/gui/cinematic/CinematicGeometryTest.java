package dev.otectus.mcaquests.client.gui.cinematic;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicGeometryTest {

    private static final int[][] RESOLUTIONS = {
            {320, 240},
            {427, 240},
            {480, 270},
            {640, 360},
            {854, 480},
            {1280, 720},
            {1920, 1080},
            {2560, 1080},
            {3440, 1440}
    };
    private static final double[] SCALES = {0.8D, 1.0D, 1.35D};
    private static final List<String> LOCALES = List.of("en_us.json", "es_es.json", "pt_br.json", "zh_cn.json");

    @Test
    @DisplayName("modal layouts fit inside viewport with non-overlapping bands across resolutions")
    void modalLayoutsNeverOverlapOrClip() {
        for (int[] res : RESOLUTIONS) {
            for (double scale : SCALES) {
                CinematicGeometry.ModalLayout l = CinematicGeometry.computeModal(
                        res[0], res[1], scale, true, 100, 68, 120);
                assertInsideScreen(l.window(), res[0], res[1]);
                assertInsideScreen(l.titlePlaque(), res[0], res[1]);
                assertEquals(CinematicGeometry.estimateModalFooterWidth(res[0], res[1], scale),
                        l.footerBar().width(), "footer width estimator must match computeModal");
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
                assertEquals(CinematicGeometry.estimateJournalInnerWidth(res[0], res[1], scale),
                        l.tabStrip().width(), "journal inner width estimator must match computeJournal");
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

    @Test
    @DisplayName("button and tab sizing formulas match internal padding without truncation drift")
    void buttonAndTabRequiredWidthMatchesChrome() {
        int[] heights = {14, 16, 18, 20, 22};
        for (int h : heights) {
            for (boolean icon : new boolean[]{false, true}) {
                int textW = 54;
                int req = CinematicButton.requiredWidth(textW, h, icon);
                int avail = req - CinematicButton.chromeWidth(h, icon);
                assertEquals(textW, avail, "button width must leave exact text width for h=" + h + ", icon=" + icon);
            }
        }
        int tabReq = CinematicTabButton.requiredWidth(53, 12, true);
        assertEquals(53 + 12, tabReq - (CinematicTabButton.HORIZONTAL_PAD * 2
                + CinematicTabButton.ICON_SIZE + CinematicTabButton.ICON_GAP));
    }

    @Test
    @DisplayName("all four renamed tabs fit statically with icons across every locale and resolution")
    void renamedTabsFitAcrossLocalesAndResolutions() throws IOException {
        Map<String, String> en = loadLocale("en_us.json");
        assertEquals("Log", en.get("mcaquests.gui.tab.log"));
        assertEquals("World", en.get("mcaquests.gui.tab.world"));
        assertEquals("Journal", en.get("mcaquests.gui.tab.journal"));
        assertEquals("Chronicles", en.get("mcaquests.gui.tab.chronicles"));

        String[] tabKeys = {
                "mcaquests.gui.tab.log",
                "mcaquests.gui.tab.world",
                "mcaquests.gui.tab.journal",
                "mcaquests.gui.tab.chronicles"
        };
        int badgeW = approxMinecraftWidth(" 12");

        for (String localeFile : LOCALES) {
            Map<String, String> lang = loadLocale(localeFile);
            assertNoButtonEllipsis(localeFile, lang);

            int[] needWithIcon = new int[tabKeys.length];
            int[] needTextOnly = new int[tabKeys.length];
            for (int i = 0; i < tabKeys.length; i++) {
                String label = lang.get(tabKeys[i]);
                assertNotNull(label, "Missing " + tabKeys[i] + " in " + localeFile);
                int labelW = approxMinecraftWidth(label);
                int bW = i == 0 ? badgeW : 0;
                needWithIcon[i] = CinematicTabButton.requiredWidth(labelW, bW, true);
                needTextOnly[i] = CinematicTabButton.requiredWidth(labelW, bW, false);
            }
            int railFullW = CinematicButton.requiredWidth(
                    approxMinecraftWidth(lang.get("mcaquests.ui.rail.social_journal")), 20, true);

            for (int[] res : RESOLUTIONS) {
                CinematicGeometry.JournalLayout layout = CinematicGeometry.computeJournal(
                        res[0], res[1], 1.0D, true, 18, false, 96);
                CinematicGeometry.Rect strip = layout.tabStrip();

                for (boolean hasRail : new boolean[]{false, true}) {
                    int tabGap = strip.width() < 320 ? 2 : 4;
                    CinematicGeometry.TabStripLayout placed = CinematicGeometry.layoutTabStrip(
                            strip, needWithIcon, needTextOnly, tabGap, hasRail, railFullW, 22);
                    assertTrue(placed.showTabIcons(),
                            "Tabs lost icons in " + localeFile + " at " + res[0] + "x" + res[1] + " rail=" + hasRail);
                    int prevRight = strip.x();
                    for (int i = 0; i < tabKeys.length; i++) {
                        CinematicGeometry.Rect tr = placed.tabs()[i];
                        assertTrue(tr.x() >= prevRight, "tab overlap at index " + i);
                        assertTrue(tr.width() >= needWithIcon[i],
                                "Tab '" + lang.get(tabKeys[i]) + "' truncated in " + localeFile
                                        + " at " + res[0] + "x" + res[1] + " rail=" + hasRail
                                        + " (got " + tr.width() + ", need " + needWithIcon[i] + ")");
                        prevRight = tr.right();
                    }
                    if (placed.rail() != null) {
                        assertTrue(placed.rail().x() >= prevRight + tabGap, "rail overlaps last tab");
                        assertTrue(placed.rail().right() <= strip.right(), "rail overflows tab strip");
                        if (!placed.railIconOnly()) {
                            assertTrue(placed.rail().width() >= railFullW, "rail label truncated");
                        }
                    } else {
                        assertTrue(prevRight <= strip.right(), "tabs overflow strip right edge");
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("all book toolbars fit every chip and sort/perspective button with zero truncation or overlap")
    void bookToolbarsNeverTruncateOrOverlap() throws IOException {
        String[] logFilters = {
                "mcaquests.gui.journal.filter.all",
                "mcaquests.gui.journal.filter.ready",
                "mcaquests.gui.journal.filter.active",
                "mcaquests.gui.journal.filter.timed"
        };
        String[] logSorts = {
                "mcaquests.gui.journal.sort.urgency",
                "mcaquests.gui.journal.sort.name",
                "mcaquests.gui.journal.sort.giver"
        };
        String[] journalFilters = {
                "mcaquests.gui.journal.outcome_filter.all",
                "mcaquests.gui.journal.outcome_filter.completed",
                "mcaquests.gui.journal.outcome_filter.failed",
                "mcaquests.gui.journal.outcome_filter.abandoned",
                "mcaquests.gui.journal.outcome_filter.declined"
        };
        String[] oppFilters = {
                "mcaquests.screen.opportunities.filter.all",
                "mcaquests.screen.opportunities.filter.commissions",
                "mcaquests.screen.opportunities.filter.settlement",
                "mcaquests.screen.opportunities.filter.personal",
                "mcaquests.screen.opportunities.filter.invitations"
        };
        String[] chronFilters = {
                "mcaquests.screen.chronicle.filter.all",
                "mcaquests.screen.chronicle.filter.facts",
                "mcaquests.screen.chronicle.filter.rumors"
        };
        String[] chronPerspectives = {
                "mcaquests.screen.chronicle.perspective.town_chronicle",
                "mcaquests.screen.chronicle.perspective.personal_diary",
                "mcaquests.screen.chronicle.perspective.ledger_note",
                "mcaquests.screen.chronicle.perspective.bardic_song",
                "mcaquests.screen.chronicle.perspective.landmark_plaque"
        };

        for (String localeFile : LOCALES) {
            Map<String, String> lang = loadLocale(localeFile);
            int searchMin = Math.max(84, approxMinecraftWidth(lang.get("mcaquests.gui.journal.search_placeholder")) + 24);
            int maxSortW = maxButtonWidth(lang, logSorts, 18, false);
            int maxPerspW = maxButtonWidth(lang, chronPerspectives, 18, false);

            for (int[] res : RESOLUTIONS) {
                int innerW = CinematicGeometry.estimateJournalInnerWidth(res[0], res[1], 1.0D);
                int searchMax = Math.max(searchMin, Math.min(156, innerW / 3));

                verifyToolbarInJournal(res, innerW, searchMin, searchMax,
                        buttonWidths(lang, logFilters, 18, false), maxSortW, true, localeFile + "/log");
                verifyToolbarInJournal(res, innerW, searchMin, searchMax,
                        buttonWidths(lang, journalFilters, 18, false), 0, false, localeFile + "/journal");
                verifyToolbarInJournal(res, innerW, 0, 0,
                        buttonWidths(lang, oppFilters, 18, false), 0, false, localeFile + "/world");
                verifyToolbarInJournal(res, innerW, 0, 0,
                        buttonWidths(lang, chronFilters, 18, false), maxPerspW, false, localeFile + "/chronicles");
            }
        }

        // Verify the exact screenshot viewport (480x270, EN) fits Journal search + all 5 outcome chips on 1 row!
        Map<String, String> en = loadLocale("en_us.json");
        int inner480 = CinematicGeometry.estimateJournalInnerWidth(480, 270, 1.0D);
        int searchMin480 = Math.max(84, approxMinecraftWidth(en.get("mcaquests.gui.journal.search_placeholder")) + 24);
        CinematicGeometry.ToolbarLayout tb480 = CinematicGeometry.layoutToolbar(
                0, 0, inner480, searchMin480, Math.max(searchMin480, Math.min(156, inner480 / 3)),
                buttonWidths(en, journalFilters, 18, false), 0, 18, 3, 4);
        assertEquals(1, tb480.rowCount(), "Journal toolbar in EN at 480x270 should fit cleanly on one row");
    }

    @Test
    @DisplayName("multi-row modal footers preserve full button widths without overlapping the body")
    void multiRowModalFootersNeverTruncateOrOverlapBody() throws IOException {
        String[] questFooterKeys = {
                "mcaquests.button.deliver_complete",
                "mcaquests.button.ask",
                "mcaquests.button.abandon",
                "mcaquests.button.project.view",
                "mcaquests.gui.cinematic.back_to_talk"
        };
        String[] boardFooterKeys = {
                "mcaquests.board.reserve_button",
                "mcaquests.board.deliver_button",
                "mcaquests.screen.notice_board.hide_ledgers",
                "mcaquests.button.back"
        };

        for (String localeFile : LOCALES) {
            Map<String, String> lang = loadLocale(localeFile);
            int[] questWidths = buttonWidths(lang, questFooterKeys, 22, true);
            int[] boardWidths = buttonWidths(lang, boardFooterKeys, 20, false);

            for (int[] res : RESOLUTIONS) {
                int footerW = CinematicGeometry.estimateModalFooterWidth(res[0], res[1], 1.0D);
                verifyModalFooter(res, footerW, questWidths, 22, 6, 4, localeFile + "/quest_menu");
                verifyModalFooter(res, footerW, boardWidths, 20, 4, 4, localeFile + "/notice_board");
            }
        }
    }

    private static void verifyModalFooter(
            int[] res, int footerW, int[] widths, int rowH, int hGap, int vGap, String context) {
        CinematicGeometry.FlowLayout preview = CinematicGeometry.layoutCenteredFlowRows(
                0, 0, footerW, rowH, hGap, vGap, widths);
        int footerH = Math.max(CinematicGeometry.FOOTER_HEIGHT, preview.totalHeight() + 6);
        CinematicGeometry.ModalLayout modal = CinematicGeometry.computeModal(
                res[0], res[1], 1.0D, true, 96, 68, 120, footerH);
        assertTrue(modal.bodyArea().bottom() <= modal.footerBar().y(),
                "body overlaps footer in " + context + " at " + res[0] + "x" + res[1]);
        CinematicGeometry.FlowLayout placed = CinematicGeometry.layoutCenteredFlowRows(
                modal.footerBar().x(), modal.footerBar().y(), modal.footerBar().width(), rowH, hGap, vGap, widths);
        for (int i = 0; i < widths.length; i++) {
            CinematicGeometry.Rect r = placed.items()[i];
            assertTrue(r.x() >= modal.footerBar().x() && r.right() <= modal.footerBar().right(),
                    "footer button escapes horizontal bounds in " + context + " at " + res[0] + "x" + res[1]);
            assertEquals(Math.min(modal.footerBar().width(), widths[i]), r.width(),
                    "footer button shrunk below required width in " + context);
        }
    }

    private static void verifyToolbarInJournal(
            int[] res, int innerW, int searchMin, int searchMax, int[] chipWidths, int trailingW,
            boolean split, String context) {
        CinematicGeometry.ToolbarLayout preview = CinematicGeometry.layoutToolbar(
                0, 0, innerW, searchMin, searchMax, chipWidths, trailingW, 18, 3, 4);
        CinematicGeometry.JournalLayout layout = CinematicGeometry.computeJournal(
                res[0], res[1], 1.0D, true, preview.totalHeight(), split, 110);
        CinematicGeometry.Rect bar = layout.toolbar();
        assertNotNull(bar, "toolbar rect missing for " + context);
        assertTrue(layout.listPane().y() >= bar.bottom(), "pane overlaps toolbar in " + context);
        assertTrue(layout.detailPane().y() >= bar.bottom(), "detail overlaps toolbar in " + context);

        CinematicGeometry.ToolbarLayout placed = CinematicGeometry.layoutToolbar(
                bar.x(), bar.y(), bar.width(), searchMin, searchMax, chipWidths, trailingW, 18, 3, 4);
        assertEquals(bar.height(), placed.totalHeight(), "reserved toolbar height drift in " + context);
        if (placed.searchBox() != null) {
            assertInsideRect(placed.searchBox(), bar, context + "/search");
        }
        for (int i = 0; i < chipWidths.length; i++) {
            CinematicGeometry.Rect r = placed.chips()[i];
            assertInsideRect(r, bar, context + "/chip#" + i);
            assertEquals(Math.min(bar.width(), chipWidths[i]), r.width(),
                    "chip#" + i + " truncated in " + context + " at " + res[0] + "x" + res[1]);
        }
        if (placed.trailingButton() != null) {
            assertInsideRect(placed.trailingButton(), bar, context + "/trailing");
            assertEquals(Math.min(bar.width(), trailingW), placed.trailingButton().width(),
                    "trailing button truncated in " + context);
        }
    }

    private static int[] buttonWidths(Map<String, String> lang, String[] keys, int height, boolean hasIcon) {
        int[] out = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            String text = lang.get(keys[i]);
            assertNotNull(text, "Missing lang key " + keys[i]);
            out[i] = Math.max(34, CinematicButton.requiredWidth(approxMinecraftWidth(text), height, hasIcon));
        }
        return out;
    }

    private static int maxButtonWidth(Map<String, String> lang, String[] keys, int height, boolean hasIcon) {
        int max = 0;
        for (int w : buttonWidths(lang, keys, height, hasIcon)) {
            max = Math.max(max, w);
        }
        return max;
    }

    private static void assertNoButtonEllipsis(String localeFile, Map<String, String> lang) {
        for (Map.Entry<String, String> e : lang.entrySet()) {
            String k = e.getKey();
            if (k.startsWith("mcaquests.button.")
                    || k.startsWith("mcaquests.detail.button.")
                    || k.startsWith("mcaquests.gui.tab.")
                    || k.startsWith("mcaquests.gui.journal.filter.")
                    || k.startsWith("mcaquests.gui.journal.outcome_filter.")
                    || k.startsWith("mcaquests.gui.journal.sort.")
                    || k.startsWith("mcaquests.screen.opportunities.filter.")
                    || k.startsWith("mcaquests.screen.chronicle.filter.")
                    || k.startsWith("mcaquests.screen.chronicle.perspective.")
                    || k.startsWith("mcaquests.guide.mode.button.")) {
                String v = e.getValue();
                assertFalse(v.endsWith("...") || v.endsWith("\u2026"),
                        "Button/tab label ends with ellipsis in " + localeFile + ": " + k + " = " + v);
            }
        }
    }

    private static Map<String, String> loadLocale(String fileName) throws IOException {
        String resource = "/assets/mcaquests/lang/" + fileName;
        try (InputStream in = CinematicGeometryTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "Missing lang resource on classpath: " + resource);
            Type mapType = new TypeToken<Map<String, String>>() {
            }.getType();
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), mapType);
        }
    }

    /** Approximates Minecraft default bitmap font advance widths closely (slightly conservative). */
    private static int approxMinecraftWidth(String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 'i' || c == '!' || c == '.' || c == ',' || c == ':' || c == ';') {
                w += 2;
            } else if (c == 'l' || c == '\'' || c == 'í' || c == 'ì') {
                w += 3;
            } else if (c == ' ' || c == 'I' || c == 't' || c == '[' || c == ']') {
                w += 4;
            } else if (c == 'f' || c == 'k' || c == '(' || c == ')') {
                w += 5;
            } else if (c >= 0x2E80) {
                w += 9; // CJK full-width glyph in Minecraft's unifont
            } else {
                w += 6;
            }
        }
        return w;
    }

    private static void assertInsideRect(CinematicGeometry.Rect inner, CinematicGeometry.Rect outer, String label) {
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y()
                        && inner.right() <= outer.right() && inner.bottom() <= outer.bottom(),
                label + " " + inner + " escapes " + outer);
    }

    private static void assertInsideScreen(CinematicGeometry.Rect r, int sw, int sh) {
        assertTrue(r.x() >= 0 && r.y() >= 0, "negative origin: " + r);
        assertTrue(r.right() <= sw && r.bottom() <= sh, "exceeds screen " + sw + "x" + sh + ": " + r);
    }
}
