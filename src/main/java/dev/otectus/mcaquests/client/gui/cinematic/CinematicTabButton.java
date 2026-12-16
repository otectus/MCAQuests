package dev.otectus.mcaquests.client.gui.cinematic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Medieval bookmark tab for the Adventurer's Journal suite. Displays a pixel icon, localized
 * label (auto-collapsing to icon-only when compact), optional count badge, and cyan top underline
 * when selected.
 */
public class CinematicTabButton extends Button {

    private final CinematicTextures.Icon icon;
    private final boolean selected;
    private final int badgeCount;

    public CinematicTabButton(
            int x, int y, int width, int height,
            Component label,
            CinematicTextures.Icon icon,
            boolean selected,
            int badgeCount,
            OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        this.icon = icon;
        this.selected = selected;
        this.badgeCount = badgeCount;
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
        int iconSize = 16;
        String countText = badgeCount > 0 ? " " + badgeCount : "";
        boolean showLabel = getWidth() >= 54;

        int fg = !active ? CinematicPalette.TEXT_DISABLED : selected ? CinematicPalette.SPEAKER_GOLD
                : isHoveredOrFocused() ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_MUTED;
        int fgAlpha = CinematicPalette.withAlpha(fg, this.alpha);

        if (!showLabel) {
            CinematicNineSlice.blitIcon(graphics, icon, getX() + (getWidth() - iconSize) / 2,
                    getY() + (getHeight() - iconSize) / 2, iconSize, this.alpha);
            return;
        }

        int availText = Math.max(8, getWidth() - 10 - iconSize - 3 - (badgeCount > 0 ? font.width(countText) : 0));
        String raw = getMessage().getString();
        String label;
        if (font.width(raw) > availText) {
            String ellipsis = "...";
            int ew = font.width(ellipsis);
            label = availText > ew + 4
                    ? font.plainSubstrByWidth(raw, availText - ew) + ellipsis
                    : font.plainSubstrByWidth(raw, availText);
        } else {
            label = raw;
        }
        int textW = font.width(label);
        int countW = badgeCount > 0 ? font.width(countText) : 0;
        int totalW = iconSize + 3 + textW + countW;
        int startX = getX() + Math.max(4, (getWidth() - totalW) / 2);

        CinematicNineSlice.blitIcon(graphics, icon, startX, getY() + (getHeight() - iconSize) / 2,
                iconSize, this.alpha);
        if ((fgAlpha >>> 24) > 3) {
            graphics.drawString(font, label, startX + iconSize + 3, getY() + (getHeight() - 8) / 2, fgAlpha, true);
            if (badgeCount > 0) {
                int countCol = CinematicPalette.withAlpha(
                        selected ? CinematicPalette.SPEAKER_GOLD : CinematicPalette.GOLD_BRIGHT, this.alpha);
                graphics.drawString(font, countText, startX + iconSize + 3 + textW,
                        getY() + (getHeight() - 8) / 2, countCol, false);
            }
        }
    }
}
