package dev.otectus.mcaquests.client.gui.cinematic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/**
 * Medieval bookmark tab for the Adventurer's Journal suite. Displays a pixel icon, localized
 * label, optional count badge, and cyan bottom accent when selected. Never truncates labels with
 * ellipses: callers allocate at least {@link #requiredWidth} via {@link CinematicGeometry#layoutTabStrip}.
 */
public class CinematicTabButton extends Button {

    public static final int HORIZONTAL_PAD = 4;
    public static final int ICON_SIZE = 12;
    public static final int ICON_GAP = 3;

    private final CinematicTextures.Icon icon;
    private final boolean selected;
    private final int badgeCount;
    private final boolean showIcon;

    public CinematicTabButton(
            int x, int y, int width, int height,
            Component label,
            CinematicTextures.Icon icon,
            boolean selected,
            int badgeCount,
            OnPress onPress) {
        this(x, y, width, height, label, icon, selected, badgeCount, true, onPress);
    }

    public CinematicTabButton(
            int x, int y, int width, int height,
            Component label,
            CinematicTextures.Icon icon,
            boolean selected,
            int badgeCount,
            boolean showIcon,
            OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        this.icon = icon;
        this.selected = selected;
        this.badgeCount = badgeCount;
        this.showIcon = showIcon;
    }

    /** Minimum width that renders the tab statically with full text (and optional icon + badge). */
    public static int requiredWidth(int labelTextWidth, int badgeTextWidth, boolean includeIcon) {
        int iconPart = includeIcon ? ICON_SIZE + ICON_GAP : 0;
        return HORIZONTAL_PAD * 2 + iconPart + Math.max(0, labelTextWidth) + Math.max(0, badgeTextWidth);
    }

    public static int requiredWidth(@Nullable Font font, @Nullable Component label, int badgeCount, boolean includeIcon) {
        int labelW = (font == null || label == null) ? 0 : font.width(label);
        int badgeW = (font == null || badgeCount <= 0) ? 0 : font.width(" " + badgeCount);
        return requiredWidth(labelW, badgeW, includeIcon);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        CinematicTextures.NineSlice slice = selected ? CinematicTextures.TAB_ACTIVE
                : isHoveredOrFocused() ? CinematicTextures.TAB_HOVER
                : CinematicTextures.TAB_INACTIVE;
        CinematicNineSlice.blitNineSlice(graphics, slice, getX(), getY(), getWidth(), getHeight(), this.alpha);

        if (selected) {
            int mid = getX() + getWidth() / 2;
            graphics.fill(mid - 3, getY() + getHeight() - 3, mid + 3, getY() + getHeight() - 1,
                    CinematicPalette.withAlpha(CinematicPalette.CYAN_ACCENT, this.alpha));
        }
        if (active && isHoveredOrFocused()) {
            CinematicPrimitives.focusMark(graphics, getX(), getY(), getHeight(), this.alpha);
        }

        Font font = Minecraft.getInstance().font;
        String countText = badgeCount > 0 ? " " + badgeCount : "";
        Component label = getMessage();
        int textW = font.width(label);
        int countW = badgeCount > 0 ? font.width(countText) : 0;

        int fg = !active ? CinematicPalette.TEXT_DISABLED : selected ? CinematicPalette.SPEAKER_GOLD
                : isHoveredOrFocused() ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_MUTED;
        int fgAlpha = CinematicPalette.withAlpha(fg, this.alpha);
        int countCol = CinematicPalette.withAlpha(
                selected ? CinematicPalette.SPEAKER_GOLD : CinematicPalette.GOLD_BRIGHT, this.alpha);
        int textY = getY() + (getHeight() - 8) / 2;

        int withIconNeed = requiredWidth(textW, countW, true);
        int textOnlyNeed = requiredWidth(textW, countW, false);

        if (showIcon && withIconNeed <= getWidth()) {
            int totalW = ICON_SIZE + ICON_GAP + textW + countW;
            int startX = getX() + (getWidth() - totalW) / 2;
            CinematicNineSlice.blitIcon(graphics, icon, startX, getY() + (getHeight() - ICON_SIZE) / 2,
                    ICON_SIZE, this.alpha);
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, label, startX + ICON_SIZE + ICON_GAP, textY, fgAlpha, true);
                if (badgeCount > 0) {
                    graphics.drawString(font, countText, startX + ICON_SIZE + ICON_GAP + textW,
                            textY, countCol, false);
                }
            }
        } else if (textOnlyNeed <= getWidth()) {
            int totalW = textW + countW;
            int startX = getX() + (getWidth() - totalW) / 2;
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, label, startX, textY, fgAlpha, true);
                if (badgeCount > 0) {
                    graphics.drawString(font, countText, startX + textW, textY, countCol, false);
                }
            }
        } else {
            // Extreme fallback below minimum supported viewport width: scroll cleanly without "...".
            int minX = getX() + HORIZONTAL_PAD;
            int maxX = getX() + getWidth() - HORIZONTAL_PAD - countW;
            if ((fgAlpha >>> 24) > 3 && maxX > minX) {
                renderScrollingString(graphics, font, label, minX, getY(), maxX, getY() + getHeight(), fgAlpha);
                if (badgeCount > 0) {
                    graphics.drawString(font, countText, maxX, textY, countCol, false);
                }
            }
        }
    }
}
