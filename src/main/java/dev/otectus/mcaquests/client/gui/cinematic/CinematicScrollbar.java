package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.client.ScrollView;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Bronze-framed scrollbar with clickable up/down gold triangle arrow buttons and a draggable
 * parchment-gold thumb, matching the reference image.
 */
public final class CinematicScrollbar {

    private static final int ARROW_H = 10;
    private static final int ARROW_GAP = 1;

    private boolean dragging;
    private int dragAnchorOffset;

    public void render(GuiGraphics graphics, CinematicGeometry.Rect bounds, ScrollView view,
                       int mouseX, int mouseY, float alpha) {
        if (bounds == null || view.maxScroll() <= 0 || bounds.height() < ARROW_H * 2 + 12) {
            return;
        }
        int x = bounds.x();
        int y = bounds.y();
        int w = bounds.width();
        int h = bounds.height();

        boolean upHover = inRect(x, y, w, ARROW_H, mouseX, mouseY);
        boolean downHover = inRect(x, y + h - ARROW_H, w, ARROW_H, mouseX, mouseY);
        CinematicNineSlice.blitSprite(graphics,
                upHover ? CinematicTextures.SCROLL_UP_HOVER : CinematicTextures.SCROLL_UP_IDLE,
                x, y, w, ARROW_H, alpha);
        CinematicNineSlice.blitSprite(graphics,
                downHover ? CinematicTextures.SCROLL_DOWN_HOVER : CinematicTextures.SCROLL_DOWN_IDLE,
                x, y + h - ARROW_H, w, ARROW_H, alpha);

        int trackTop = y + ARROW_H + ARROW_GAP;
        int trackHeight = Math.max(8, h - (ARROW_H + ARROW_GAP) * 2);
        CinematicNineSlice.blitThreeSliceVertical(graphics, CinematicTextures.SCROLL_TRACK,
                CinematicTextures.SCROLL_TRACK_CAP, x, trackTop, trackHeight, alpha);

        Thumb thumb = computeThumb(x, trackTop, trackHeight, view);
        boolean thumbHover = dragging || inRect(x, thumb.y(), w, thumb.height(), mouseX, mouseY);
        CinematicNineSlice.blitThreeSliceVertical(graphics,
                thumbHover ? CinematicTextures.SCROLL_THUMB_HOVER : CinematicTextures.SCROLL_THUMB_IDLE,
                CinematicTextures.SCROLL_THUMB_CAP, x + 1, thumb.y(), thumb.height(), alpha);
    }

    public boolean mouseClicked(double mouseX, double mouseY, CinematicGeometry.Rect bounds, ScrollView view) {
        if (bounds == null || view.maxScroll() <= 0 || bounds.height() < ARROW_H * 2 + 12) {
            return false;
        }
        int x = bounds.x();
        int y = bounds.y();
        int w = bounds.width();
        int h = bounds.height();
        if (inRect(x, y, w, ARROW_H, mouseX, mouseY)) {
            view.scrollBy(-24);
            return true;
        }
        if (inRect(x, y + h - ARROW_H, w, ARROW_H, mouseX, mouseY)) {
            view.scrollBy(24);
            return true;
        }
        int trackTop = y + ARROW_H + ARROW_GAP;
        int trackHeight = Math.max(8, h - (ARROW_H + ARROW_GAP) * 2);
        if (!inRect(x, trackTop, w, trackHeight, mouseX, mouseY)) {
            return false;
        }
        Thumb thumb = computeThumb(x, trackTop, trackHeight, view);
        dragging = true;
        if (mouseY >= thumb.y() && mouseY < thumb.y() + thumb.height()) {
            dragAnchorOffset = (int) Math.round(mouseY - thumb.y());
        } else {
            dragAnchorOffset = thumb.height() / 2;
            applyDrag(mouseY, bounds, view);
        }
        return true;
    }

    public boolean mouseDragged(double mouseY, CinematicGeometry.Rect bounds, ScrollView view) {
        if (!dragging || bounds == null || view.maxScroll() <= 0) {
            return false;
        }
        applyDrag(mouseY, bounds, view);
        return true;
    }

    public boolean mouseReleased() {
        if (!dragging) {
            return false;
        }
        dragging = false;
        return true;
    }

    public boolean isDragging() {
        return dragging;
    }

    private void applyDrag(double mouseY, CinematicGeometry.Rect bounds, ScrollView view) {
        int trackTop = bounds.y() + ARROW_H + ARROW_GAP;
        int trackHeight = Math.max(8, bounds.height() - (ARROW_H + ARROW_GAP) * 2);
        Thumb thumb = computeThumb(bounds.x(), trackTop, trackHeight, view);
        int travel = Math.max(1, trackHeight - thumb.height());
        double clamped = Math.max(0.0D, Math.min(travel, mouseY - trackTop - dragAnchorOffset));
        int target = (int) Math.round((clamped / travel) * view.maxScroll());
        view.scrollBy(target - view.scroll());
    }

    private record Thumb(int y, int height) {
    }

    private static Thumb computeThumb(int x, int trackTop, int trackHeight, ScrollView view) {
        int content = Math.max(1, view.contentHeight());
        int visible = Math.max(1, view.viewportHeight());
        int thumbH = Math.max(10, Math.min(trackHeight, Math.round((float) visible * trackHeight / content)));
        int travel = Math.max(0, trackHeight - thumbH);
        int maxScroll = Math.max(1, view.maxScroll());
        int thumbY = trackTop + Math.round((float) view.scroll() * travel / maxScroll);
        return new Thumb(thumbY, thumbH);
    }

    private static boolean inRect(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
