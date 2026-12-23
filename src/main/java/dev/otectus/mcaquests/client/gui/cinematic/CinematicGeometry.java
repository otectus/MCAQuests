package dev.otectus.mcaquests.client.gui.cinematic;

import javax.annotation.Nullable;

/**
 * Pure scale-responsive geometry solver for CINEMATIC quest modals and Adventurer's Journal layouts.
 *
 * <p>Scales smoothly from 320x240 compact viewports up to 4K and ultrawide resolutions, reserving
 * room for the overhanging title plaque, optional tab strip, bottom keycap hint bar, and clean
 * two-pane split spreads on wide displays without ever overlapping elements.
 */
public final class CinematicGeometry {

    public record Rect(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public int centerX() {
            return x + width / 2;
        }

        public int centerY() {
            return y + height / 2;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }
    }

    public record ModalLayout(
            Rect window,
            Rect titlePlaque,
            Rect bodyArea,
            Rect scrollbar,
            Rect footerBar,
            Rect hintBar,
            int scrollbarWidth,
            int pad) {
    }

    public record JournalLayout(
            Rect window,
            Rect titlePlaque,
            Rect tabStrip,
            Rect toolbar,
            Rect listPane,
            Rect listViewport,
            Rect listScrollbar,
            Rect detailPane,
            Rect detailViewport,
            Rect detailScrollbar,
            Rect footerBar,
            Rect hintBar,
            boolean splitPane,
            int scrollbarWidth) {
    }

    public record FlowLayout(Rect[] items, int totalHeight, int rowCount) {
    }

    public record TabStripLayout(Rect[] tabs, boolean showTabIcons, @Nullable Rect rail, boolean railIconOnly) {
    }

    public record ToolbarLayout(
            @Nullable Rect searchBox,
            Rect[] chips,
            @Nullable Rect trailingButton,
            int totalHeight,
            int rowCount) {
    }

    public static final int FRAME_BORDER = 10;
    public static final int PLAQUE_HEIGHT = 22;
    public static final int PLAQUE_OVERHANG = 10;
    public static final int TAB_HEIGHT = 22;
    public static final int FOOTER_HEIGHT = 28;
    public static final int SCROLLBAR_WIDTH = 10;
    public static final int SCROLL_GAP = 4;

    private CinematicGeometry() {
    }

    /** Returns the usable body text/content width computed by {@link #computeModal}. */
    public static int estimateModalBodyWidth(int screenW, int screenH, double scaleFactor) {
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int maxW = Math.max(200, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(430.0D * safeScale, screenW * 0.72D));
        int winW = Math.min(maxW, Math.max(Math.min(240, maxW), targetW));
        int pad = winW < 280 ? 8 : 11;
        return Math.max(60, winW - pad * 2 - SCROLLBAR_WIDTH - SCROLL_GAP);
    }

    /** Returns the exact usable footer bar width computed by {@link #computeModal}. */
    public static int estimateModalFooterWidth(int screenW, int screenH, double scaleFactor) {
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int maxW = Math.max(200, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(430.0D * safeScale, screenW * 0.72D));
        int winW = Math.min(maxW, Math.max(Math.min(240, maxW), targetW));
        int pad = winW < 280 ? 8 : 11;
        return Math.max(40, winW - pad * 2);
    }

    /** Returns the exact usable inner width (tab strip / toolbar / footer) computed by {@link #computeJournal}. */
    public static int estimateJournalInnerWidth(int screenW, int screenH, double scaleFactor) {
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int maxW = Math.max(220, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(580.0D * safeScale, screenW * 0.86D));
        int winW = Math.min(maxW, Math.max(Math.min(308, maxW), targetW));
        int pad = winW < 340 ? 8 : 11;
        return Math.max(80, winW - pad * 2);
    }

    /**
     * Computes adaptive modal layout (used by villager quest interaction, projects, ask, notice board,
     * return summary, and map action modals). Shrinks vertically around {@code preferredBodyHeight}
     * when content is compact so short screens carry zero dead vertical space.
     */
    public static ModalLayout computeModal(
            int screenW,
            int screenH,
            double scaleFactor,
            boolean showHints,
            int titleTextWidth,
            int topReservedHeight,
            int preferredBodyHeight) {
        return computeModal(screenW, screenH, scaleFactor, showHints, titleTextWidth,
                topReservedHeight, preferredBodyHeight, FOOTER_HEIGHT);
    }

    /**
     * Computes adaptive modal layout with a custom reserved {@code footerHeight} (for multi-row button
     * footers when long localized labels cannot fit on one row without truncation).
     */
    public static ModalLayout computeModal(
            int screenW,
            int screenH,
            double scaleFactor,
            boolean showHints,
            int titleTextWidth,
            int topReservedHeight,
            int preferredBodyHeight,
            int footerHeight) {
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int topInset = PLAQUE_OVERHANG + margin;
        int hintsH = showHints && screenH >= 200 ? 16 : 0;
        int hintsGap = hintsH > 0 ? 4 : 0;
        int bottomReserve = margin + hintsH + hintsGap;

        int maxW = Math.max(200, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(430.0D * safeScale, screenW * 0.72D));
        int winW = Math.min(maxW, Math.max(Math.min(240, maxW), targetW));

        int desiredFooterH = Math.max(FOOTER_HEIGHT, footerHeight);
        int safeTopReserved = Math.max(0, topReservedHeight);
        int maxH = Math.max(140, screenH - topInset - bottomReserve);
        int chromeH = FRAME_BORDER * 2 + 6 + safeTopReserved + desiredFooterH + 6;
        int desiredH = chromeH + Math.max(48, preferredBodyHeight);
        int minH = Math.min(maxH, Math.max(150, (int) Math.round(screenH * 0.50D)));
        int cappedMaxH = Math.min(maxH, (int) Math.round(Math.max(240.0D, 360.0D * safeScale)));
        int winH = Math.max(minH, Math.min(cappedMaxH, desiredH));
        if (preferredBodyHeight <= 0) {
            winH = Math.min(maxH, Math.max(minH, (int) Math.round(280.0D * safeScale)));
        }

        int winX = (screenW - winW) / 2;
        int winY = topInset + Math.max(0, (maxH - winH) / 2);
        Rect window = new Rect(winX, winY, winW, winH);

        int plaqueW = Math.min(Math.max(120, winW - 28), Math.max(124, titleTextWidth + 56));
        Rect titlePlaque = new Rect(winX + (winW - plaqueW) / 2, Math.max(2, winY - PLAQUE_OVERHANG), plaqueW, PLAQUE_HEIGHT);

        int pad = winW < 280 ? 8 : 11;
        int innerLeft = winX + pad;
        int innerRight = winX + winW - pad;
        int bodyTop = winY + FRAME_BORDER + 6 + safeTopReserved;
        int maxAllowedFooterH = Math.max(FOOTER_HEIGHT, winY + winH - FRAME_BORDER - (bodyTop + 30));
        int effectiveFooterH = Math.max(FOOTER_HEIGHT, Math.min(desiredFooterH, maxAllowedFooterH));
        int footerY = winY + winH - FRAME_BORDER - effectiveFooterH + 2;
        Rect footerBar = new Rect(innerLeft, footerY, Math.max(40, innerRight - innerLeft),
                Math.max(24, effectiveFooterH - 4));

        int bodyBottom = Math.max(bodyTop + 24, footerY - 6);
        int bodyW = Math.max(60, innerRight - innerLeft - SCROLLBAR_WIDTH - SCROLL_GAP);
        Rect bodyArea = new Rect(innerLeft, bodyTop, bodyW, bodyBottom - bodyTop);
        Rect scrollbar = new Rect(innerRight - SCROLLBAR_WIDTH, bodyTop, SCROLLBAR_WIDTH, bodyArea.height());

        Rect hintBar = hintsH > 0
                ? new Rect(winX, winY + winH + hintsGap, winW, hintsH)
                : null;
        return new ModalLayout(window, titlePlaque, bodyArea, scrollbar, footerBar, hintBar, SCROLLBAR_WIDTH, pad);
    }

    /**
     * Computes adaptive layout for the Adventurer's Journal suite (`QuestLogScreen`, `JournalScreen`,
     * `OpportunitiesScreen`, `ChronicleScreen`). Automatically enters two-pane spread mode when
     * window width {@code >= 380px}, collapsing cleanly to a single column on narrow displays.
     */
    public static JournalLayout computeJournal(
            int screenW,
            int screenH,
            double scaleFactor,
            boolean showHints,
            boolean hasToolbar,
            boolean allowSplitPane,
            int titleTextWidth) {
        return computeJournal(screenW, screenH, scaleFactor, showHints,
                hasToolbar ? 20 : 0, allowSplitPane, titleTextWidth);
    }

    /**
     * Computes adaptive layout for the Adventurer's Journal suite with an exact {@code toolbarHeight}
     * (supporting multi-row wrapping toolbars on narrow displays or long locales without overlap).
     */
    public static JournalLayout computeJournal(
            int screenW,
            int screenH,
            double scaleFactor,
            boolean showHints,
            int toolbarHeight,
            boolean allowSplitPane,
            int titleTextWidth) {
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int topReserve = margin + PLAQUE_OVERHANG;
        int hintsH = showHints && screenH >= 200 ? 16 : 0;
        int hintsGap = hintsH > 0 ? 4 : 0;
        int bottomReserve = margin + hintsH + hintsGap;

        int maxW = Math.max(220, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(580.0D * safeScale, screenW * 0.86D));
        int winW = Math.min(maxW, Math.max(Math.min(308, maxW), targetW));

        int maxH = Math.max(160, screenH - topReserve - bottomReserve);
        int targetH = (int) Math.round(Math.min(360.0D * safeScale, screenH * 0.82D));
        int winH = Math.min(maxH, Math.max(Math.min(190, maxH), targetH));

        int winX = (screenW - winW) / 2;
        int winY = topReserve + Math.max(0, (maxH - winH) / 2);
        Rect window = new Rect(winX, winY, winW, winH);

        int plaqueW = Math.min(Math.max(120, winW - 36), Math.max(132, titleTextWidth + 56));
        Rect titlePlaque = new Rect(winX + (winW - plaqueW) / 2, Math.max(2, winY - PLAQUE_OVERHANG),
                plaqueW, PLAQUE_HEIGHT);

        int pad = winW < 340 ? 8 : 11;
        int innerLeft = winX + pad;
        int innerRight = winX + winW - pad;
        int innerW = Math.max(80, innerRight - innerLeft);

        int tabY = Math.max(winY + FRAME_BORDER + 4, titlePlaque.bottom() + 2);
        Rect tabStrip = new Rect(innerLeft, tabY, innerW, TAB_HEIGHT);
        int curY = tabStrip.bottom() + 4;

        int safeToolbarH = Math.max(0, toolbarHeight);
        Rect toolbar = safeToolbarH > 0 ? new Rect(innerLeft, curY, innerW, safeToolbarH) : null;
        if (safeToolbarH > 0) {
            curY += safeToolbarH + 4;
        }

        int footerY = winY + winH - FRAME_BORDER - FOOTER_HEIGHT + 2;
        Rect footerBar = new Rect(innerLeft, footerY, innerW, 24);
        int contentH = Math.max(40, footerY - 6 - curY);

        boolean splitPane = allowSplitPane && winW >= 380;
        if (splitPane) {
            int gap = 8;
            int listW = Math.max(140, Math.min(220, (int) Math.round(innerW * 0.39D)));
            int detailW = Math.max(140, innerW - listW - gap);
            Rect listPane = new Rect(innerLeft, curY, listW, contentH);
            Rect listViewport = new Rect(listPane.x() + 5, listPane.y() + 5,
                    Math.max(40, listW - 10 - SCROLLBAR_WIDTH - 2), Math.max(24, contentH - 10));
            Rect listScrollbar = new Rect(listPane.right() - 4 - SCROLLBAR_WIDTH, listViewport.y(),
                    SCROLLBAR_WIDTH, listViewport.height());

            Rect detailPane = new Rect(listPane.right() + gap, curY, detailW, contentH);
            Rect detailViewport = new Rect(detailPane.x() + 7, detailPane.y() + 7,
                    Math.max(40, detailW - 14 - SCROLLBAR_WIDTH - SCROLL_GAP), Math.max(24, contentH - 14));
            Rect detailScrollbar = new Rect(detailPane.right() - 6 - SCROLLBAR_WIDTH, detailViewport.y(),
                    SCROLLBAR_WIDTH, detailViewport.height());

            Rect hintBar = hintsH > 0 ? new Rect(winX, winY + winH + hintsGap, winW, hintsH) : null;
            return new JournalLayout(window, titlePlaque, tabStrip, toolbar, listPane, listViewport, listScrollbar,
                    detailPane, detailViewport, detailScrollbar, footerBar, hintBar, true, SCROLLBAR_WIDTH);
        }

        Rect singlePane = new Rect(innerLeft, curY, innerW, contentH);
        Rect singleViewport = new Rect(singlePane.x() + 6, singlePane.y() + 6,
                Math.max(40, innerW - 12 - SCROLLBAR_WIDTH - SCROLL_GAP), Math.max(24, contentH - 12));
        Rect singleScrollbar = new Rect(singlePane.right() - 5 - SCROLLBAR_WIDTH, singleViewport.y(),
                SCROLLBAR_WIDTH, singleViewport.height());
        Rect hintBar = hintsH > 0 ? new Rect(winX, winY + winH + hintsGap, winW, hintsH) : null;
        return new JournalLayout(window, titlePlaque, tabStrip, toolbar, singlePane, singleViewport, singleScrollbar,
                singlePane, singleViewport, singleScrollbar, footerBar, hintBar, false, SCROLLBAR_WIDTH);
    }

    /**
     * Lays out a sequence of fixed-width items left-to-right, wrapping cleanly onto subsequent rows
     * whenever an item would exceed {@code maxWidth}. Never drops items and never overflows {@code maxWidth}.
     */
    public static FlowLayout layoutFlowRows(
            int originX, int originY, int maxWidth, int rowHeight, int hGap, int vGap, int[] itemWidths) {
        if (itemWidths == null || itemWidths.length == 0) {
            return new FlowLayout(new Rect[0], 0, 0);
        }
        int safeMaxW = Math.max(1, maxWidth);
        Rect[] placed = new Rect[itemWidths.length];
        int x = originX;
        int y = originY;
        int rows = 1;
        for (int i = 0; i < itemWidths.length; i++) {
            int w = Math.max(1, Math.min(safeMaxW, itemWidths[i]));
            if (x > originX && x + w > originX + safeMaxW) {
                x = originX;
                y += rowHeight + vGap;
                rows++;
            }
            placed[i] = new Rect(x, y, w, rowHeight);
            x += w + hGap;
        }
        int totalH = rows * rowHeight + (rows - 1) * vGap;
        return new FlowLayout(placed, totalH, rows);
    }

    /**
     * Same wrapping layout as {@link #layoutFlowRows}, with each row horizontally centered within
     * {@code [originX, originX + maxWidth]}.
     */
    public static FlowLayout layoutCenteredFlowRows(
            int originX, int originY, int maxWidth, int rowHeight, int hGap, int vGap, int[] itemWidths) {
        FlowLayout raw = layoutFlowRows(originX, originY, maxWidth, rowHeight, hGap, vGap, itemWidths);
        Rect[] items = raw.items();
        if (items.length == 0) {
            return raw;
        }
        int safeMaxW = Math.max(1, maxWidth);
        Rect[] centered = new Rect[items.length];
        int rowStart = 0;
        while (rowStart < items.length) {
            int rowY = items[rowStart].y();
            int rowEnd = rowStart + 1;
            while (rowEnd < items.length && items[rowEnd].y() == rowY) {
                rowEnd++;
            }
            int span = items[rowEnd - 1].right() - items[rowStart].x();
            int shift = Math.max(0, (safeMaxW - span) / 2);
            for (int i = rowStart; i < rowEnd; i++) {
                Rect r = items[i];
                centered[i] = new Rect(r.x() + shift, r.y(), r.width(), r.height());
            }
            rowStart = rowEnd;
        }
        return new FlowLayout(centered, raw.totalHeight(), raw.rowCount());
    }

    /**
     * Lays out a book tab strip so every tab fits its full label cleanly without truncation. Uses
     * equal widths when uniform sizing fits the widest tab, switches to content-proportional widths
     * on compact screens, and degrades the optional companion rail to icon-only before ever
     * squeezing the primary tabs.
     */
    public static TabStripLayout layoutTabStrip(
            Rect strip,
            int[] tabNeededWithIcon,
            int[] tabNeededTextOnly,
            int gap,
            boolean hasRail,
            int railFullWidth,
            int railCompactWidth) {
        int n = tabNeededWithIcon.length;
        if (n == 0) {
            return new TabStripLayout(new Rect[0], true, null, false);
        }
        int totalGaps = (n - 1) * gap;
        int sumWithIcon = totalGaps;
        int maxWithIcon = 0;
        for (int need : tabNeededWithIcon) {
            int safe = Math.max(16, need);
            sumWithIcon += safe;
            maxWithIcon = Math.max(maxWithIcon, safe);
        }

        Rect railRect = null;
        boolean railIconOnly = false;
        int availTabsW = strip.width();
        if (hasRail) {
            int fullW = Math.max(20, railFullWidth);
            int compactW = Math.max(18, railCompactWidth);
            if (sumWithIcon + gap + fullW <= strip.width()) {
                railRect = new Rect(strip.right() - fullW, strip.y() + 1, fullW, Math.max(16, strip.height() - 2));
                availTabsW = strip.width() - fullW - gap;
            } else {
                railIconOnly = true;
                int actualRailW = Math.min(compactW, Math.max(18, strip.width() - 40));
                railRect = new Rect(strip.right() - actualRailW, strip.y() + 1, actualRailW,
                        Math.max(16, strip.height() - 2));
                availTabsW = Math.max(40, strip.width() - actualRailW - gap);
            }
        }

        int[] widths = new int[n];
        boolean showIcons;
        if (maxWithIcon * n + totalGaps <= availTabsW) {
            // Uniform balanced tabs fit every tab's icon + full text cleanly.
            showIcons = true;
            int inner = availTabsW - totalGaps;
            int base = inner / n;
            int rem = inner % n;
            for (int i = 0; i < n; i++) {
                widths[i] = base + (i < rem ? 1 : 0);
            }
        } else if (sumWithIcon <= availTabsW) {
            // Content-proportional tabs with icons: every tab gets at least its full needed width.
            showIcons = true;
            int extra = availTabsW - sumWithIcon;
            int eachExtra = extra / n;
            int rem = extra % n;
            for (int i = 0; i < n; i++) {
                widths[i] = Math.max(16, tabNeededWithIcon[i]) + eachExtra + (i < rem ? 1 : 0);
            }
        } else {
            // Extreme narrow fallback: drop icons so full labels still read without ellipsis.
            showIcons = false;
            int sumTextOnly = totalGaps;
            for (int need : tabNeededTextOnly) {
                sumTextOnly += Math.max(16, need);
            }
            if (sumTextOnly <= availTabsW) {
                int extra = availTabsW - sumTextOnly;
                int eachExtra = extra / n;
                int rem = extra % n;
                for (int i = 0; i < n; i++) {
                    widths[i] = Math.max(16, tabNeededTextOnly[i]) + eachExtra + (i < rem ? 1 : 0);
                }
            } else {
                int inner = Math.max(n * 16, availTabsW - totalGaps);
                int base = inner / n;
                int rem = inner % n;
                for (int i = 0; i < n; i++) {
                    widths[i] = Math.max(16, base + (i < rem ? 1 : 0));
                }
            }
        }

        Rect[] tabs = new Rect[n];
        int x = strip.x();
        for (int i = 0; i < n; i++) {
            tabs[i] = new Rect(x, strip.y(), widths[i], strip.height());
            x += widths[i] + gap;
        }
        return new TabStripLayout(tabs, showIcons, railRect, railIconOnly);
    }

    /**
     * Lays out a book toolbar containing an optional search box (sized between {@code minSearchWidth}
     * and {@code maxSearchWidth} to keep everything on one row whenever possible), wrapping filter
     * chips, and an optional right-aligned trailing action button (e.g. Sort or Perspective).
     */
    public static ToolbarLayout layoutToolbar(
            int originX,
            int originY,
            int maxWidth,
            int minSearchWidth,
            int maxSearchWidth,
            int[] chipWidths,
            int trailingWidth,
            int rowHeight,
            int hGap,
            int vGap) {
        int safeMaxW = Math.max(40, maxWidth);
        int chipCount = chipWidths == null ? 0 : chipWidths.length;
        boolean hasSearch = maxSearchWidth > 0 && minSearchWidth > 0;
        boolean hasTrailing = trailingWidth > 0;
        if (!hasSearch && chipCount == 0 && !hasTrailing) {
            return new ToolbarLayout(null, new Rect[0], null, 0, 0);
        }

        int searchGap = Math.max(hGap, 6);
        int trailingGap = Math.max(hGap, 4);
        int chipsTotalW = 0;
        for (int i = 0; i < chipCount; i++) {
            chipsTotalW += Math.max(1, Math.min(safeMaxW, chipWidths[i]));
            if (i + 1 < chipCount) {
                chipsTotalW += hGap;
            }
        }
        int trailingClamped = hasTrailing ? Math.max(1, Math.min(safeMaxW, trailingWidth)) : 0;
        int restSingleRowW = chipsTotalW
                + (hasTrailing ? ((chipCount > 0 ? trailingGap : 0) + trailingClamped) : 0);

        int x = originX;
        int y = originY;
        int rows = 1;
        Rect searchRect = null;
        if (hasSearch) {
            int safeMinSearch = Math.min(safeMaxW, minSearchWidth);
            int safeMaxSearch = Math.min(safeMaxW, Math.max(safeMinSearch, maxSearchWidth));
            int chosenSearchW;
            if (restSingleRowW == 0) {
                chosenSearchW = safeMaxSearch;
            } else if (safeMinSearch + searchGap + restSingleRowW <= safeMaxW) {
                chosenSearchW = Math.min(safeMaxSearch, safeMaxW - searchGap - restSingleRowW);
            } else {
                chosenSearchW = Math.min(safeMaxSearch, Math.max(safeMinSearch, safeMaxW / 3));
            }
            searchRect = new Rect(x, y, chosenSearchW, rowHeight);
            x += chosenSearchW + searchGap;
        }

        Rect[] chips = new Rect[chipCount];
        for (int i = 0; i < chipCount; i++) {
            int w = Math.max(1, Math.min(safeMaxW, chipWidths[i]));
            if (x > originX && x + w > originX + safeMaxW) {
                x = originX;
                y += rowHeight + vGap;
                rows++;
            }
            chips[i] = new Rect(x, y, w, rowHeight);
            x += w + hGap;
        }

        Rect trailingRect = null;
        if (hasTrailing) {
            int neededLeft = x > originX ? x + Math.max(0, trailingGap - hGap) : originX;
            if (x > originX && neededLeft + trailingClamped > originX + safeMaxW) {
                y += rowHeight + vGap;
                rows++;
                trailingRect = new Rect(originX, y, trailingClamped, rowHeight);
            } else {
                int tx = Math.max(neededLeft, originX + safeMaxW - trailingClamped);
                trailingRect = new Rect(tx, y, trailingClamped, rowHeight);
            }
        }

        int totalH = rows * rowHeight + (rows - 1) * vGap;
        return new ToolbarLayout(searchRect, chips, trailingRect, totalH, rows);
    }
}
