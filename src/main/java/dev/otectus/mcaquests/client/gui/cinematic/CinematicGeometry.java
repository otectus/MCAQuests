package dev.otectus.mcaquests.client.gui.cinematic;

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

        int maxH = Math.max(140, screenH - topInset - bottomReserve);
        int chromeH = FRAME_BORDER * 2 + 6 + Math.max(0, topReservedHeight) + FOOTER_HEIGHT + 6;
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
        int bodyTop = winY + FRAME_BORDER + 6 + Math.max(0, topReservedHeight);
        int footerY = winY + winH - FRAME_BORDER - FOOTER_HEIGHT + 2;
        Rect footerBar = new Rect(innerLeft, footerY, Math.max(40, innerRight - innerLeft), 24);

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
        double safeScale = Double.isFinite(scaleFactor)
                ? Math.max(0.8D, Math.min(1.35D, scaleFactor)) : 1.0D;
        int margin = screenW < 360 || screenH < 240 ? 6 : 12;
        int topReserve = margin + PLAQUE_OVERHANG;
        int hintsH = showHints && screenH >= 200 ? 16 : 0;
        int hintsGap = hintsH > 0 ? 4 : 0;
        int bottomReserve = margin + hintsH + hintsGap;

        int maxW = Math.max(220, screenW - margin * 2);
        int targetW = (int) Math.round(Math.min(580.0D * safeScale, screenW * 0.86D));
        int winW = Math.min(maxW, Math.max(Math.min(260, maxW), targetW));

        int maxH = Math.max(160, screenH - topReserve - bottomReserve);
        int targetH = (int) Math.round(Math.min(360.0D * safeScale, screenH * 0.82D));
        int winH = Math.min(maxH, Math.max(Math.min(190, maxH), targetH));

        int winX = (screenW - winW) / 2;
        int winY = topReserve + Math.max(0, (maxH - winH) / 2);
        Rect window = new Rect(winX, winY, winW, winH);

        int plaqueW = Math.min(Math.max(120, winW - 36), Math.max(132, titleTextWidth + 56));
        Rect titlePlaque = new Rect(winX + (winW - plaqueW) / 2, Math.max(2, winY - PLAQUE_OVERHANG),
                plaqueW, PLAQUE_HEIGHT);

        int pad = winW < 300 ? 8 : 11;
        int innerLeft = winX + pad;
        int innerRight = winX + winW - pad;
        int innerW = Math.max(80, innerRight - innerLeft);

        int tabY = Math.max(winY + FRAME_BORDER + 4, titlePlaque.bottom() + 2);
        Rect tabStrip = new Rect(innerLeft, tabY, innerW, TAB_HEIGHT);
        int curY = tabStrip.bottom() + 4;

        Rect toolbar = hasToolbar ? new Rect(innerLeft, curY, innerW, 20) : null;
        if (hasToolbar) {
            curY += 24;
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
}
