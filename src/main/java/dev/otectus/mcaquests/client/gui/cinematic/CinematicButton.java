package dev.otectus.mcaquests.client.gui.cinematic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/**
 * Reusable CINEMATIC button supporting primary cyan CTA, secondary bronze, armed crimson danger,
 * and compact parchment/dark chip styling with optional pixel-art icon and keyboard focus clarity.
 *
 * <p>Exposes {@link #requiredWidth} as the single source of truth so callers allocate the exact width
 * needed for icon + padding + full label text without truncation or trailing ellipses.
 */
public class CinematicButton extends Button {

    public static final int HORIZONTAL_PAD = 6;
    public static final int ICON_GAP = 4;

    public enum Variant {
        PRIMARY_CYAN,
        SECONDARY_BRONZE,
        DANGER_ARMED,
        COMPACT_CHIP
    }

    private Variant variant;
    @Nullable
    private CinematicTextures.Icon icon;
    @Nullable
    private final Component armedLabel;
    private boolean armed;
    private int armedTicksRemaining;
    private final int iconSize;
    private final boolean iconOnly;
    private boolean hasExplicitTooltip;
    @Nullable
    private Component lastAutoTooltipLabel;

    protected CinematicButton(
            int x, int y, int width, int height,
            Component message,
            Variant variant,
            @Nullable CinematicTextures.Icon icon,
            @Nullable Component armedLabel,
            boolean iconOnly,
            OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.variant = variant;
        this.icon = icon;
        this.armedLabel = armedLabel;
        this.iconSize = iconSizeForHeight(height);
        this.iconOnly = iconOnly;
    }

    public static int iconSizeForHeight(int height) {
        return height <= 16 ? 8 : (height < 20 ? 12 : 16);
    }

    /** Horizontal chrome (left/right padding + optional icon and gap) consumed inside the button. */
    public static int chromeWidth(int height, boolean hasIcon) {
        return HORIZONTAL_PAD * 2 + (hasIcon ? iconSizeForHeight(height) + ICON_GAP : 0);
    }

    /** Minimum button width that renders {@code textWidth} statically with zero clipping. */
    public static int requiredWidth(int textWidth, int height, boolean hasIcon) {
        if (textWidth <= 0) {
            return hasIcon ? Math.max(14, iconSizeForHeight(height) + 6) : HORIZONTAL_PAD * 2;
        }
        return chromeWidth(height, hasIcon) + textWidth;
    }

    /** Minimum button width that renders {@code label} statically with zero clipping. */
    public static int requiredWidth(@Nullable Font font, @Nullable Component label, int height, boolean hasIcon) {
        int textW = (font == null || label == null) ? 0 : font.width(label);
        return requiredWidth(textW, height, hasIcon);
    }

    public static Builder create(Component message, OnPress onPress) {
        return new Builder(message, onPress);
    }

    public void setVariant(Variant variant) {
        this.variant = variant;
    }

    public void setIcon(@Nullable CinematicTextures.Icon icon) {
        this.icon = icon;
    }

    public boolean isArmed() {
        return armed;
    }

    public void disarm() {
        armed = false;
        armedTicksRemaining = 0;
    }

    /** Ticks two-step arming timeout so accidental clicks automatically reset after 4 seconds. */
    public void tickArmTimeout() {
        if (armed && --armedTicksRemaining <= 0) {
            disarm();
        }
    }

    @Override
    public void onPress() {
        if (armedLabel != null && !armed) {
            armed = true;
            armedTicksRemaining = 80;
            return;
        }
        disarm();
        super.onPress();
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            disarm();
        }
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        boolean highlighted = isHoveredOrFocused();
        Variant effectiveVariant = armed ? Variant.DANGER_ARMED : variant;
        CinematicTextures.NineSlice slice = resolveSlice(effectiveVariant, this.active, highlighted);
        CinematicNineSlice.blitNineSlice(graphics, slice, getX(), getY(), getWidth(), getHeight(), this.alpha);

        if (highlighted && this.active) {
            CinematicPrimitives.focusMark(graphics, getX(), getY(), getHeight(), this.alpha);
        }

        Font font = Minecraft.getInstance().font;
        Component label = armed && armedLabel != null ? armedLabel : getMessage();
        int fg = !this.active ? CinematicPalette.TEXT_DISABLED
                : (effectiveVariant == Variant.PRIMARY_CYAN || highlighted)
                ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY;
        int fgAlpha = CinematicPalette.withAlpha(fg, this.alpha);
        boolean dropShadow = this.active;
        float iconAlpha = this.alpha * (this.active ? 1.0F : 0.55F);

        if ((iconOnly || label.getString().isEmpty()) && icon != null) {
            CinematicNineSlice.blitIcon(graphics, icon,
                    getX() + (getWidth() - iconSize) / 2,
                    getY() + (getHeight() - iconSize) / 2,
                    iconSize, iconAlpha);
            return;
        }

        int textW = font.width(label);
        int iconW = icon != null ? iconSize : 0;
        int iconGap = (icon != null && textW > 0) ? ICON_GAP : 0;
        int availWithIcon = Math.max(0, getWidth() - HORIZONTAL_PAD * 2 - iconW - iconGap);
        int availNoIcon = Math.max(0, getWidth() - HORIZONTAL_PAD * 2);

        if (textW <= availWithIcon) {
            clearAutoTooltip();
            int contentW = iconW + iconGap + textW;
            int startX = getX() + (getWidth() - contentW) / 2;
            if (icon != null) {
                CinematicNineSlice.blitIcon(graphics, icon, startX, getY() + (getHeight() - iconSize) / 2,
                        iconSize, iconAlpha);
            }
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, label, startX + iconW + iconGap, getY() + (getHeight() - 8) / 2,
                        fgAlpha, dropShadow);
            }
        } else if (icon != null && textW <= availNoIcon) {
            clearAutoTooltip();
            int startX = getX() + (getWidth() - textW) / 2;
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, label, startX, getY() + (getHeight() - 8) / 2, fgAlpha, dropShadow);
            }
        } else {
            // Extreme fallback for unbounded dynamic datapack titles on tiny viewports: scroll smoothly
            // inside padded bounds instead of appending "..." truncation.
            if (!hasExplicitTooltip && !label.equals(lastAutoTooltipLabel)) {
                setTooltip(Tooltip.create(label));
                lastAutoTooltipLabel = label;
            }
            boolean drawIcon = icon != null && availWithIcon >= 24;
            int minX = getX() + HORIZONTAL_PAD;
            if (drawIcon) {
                CinematicNineSlice.blitIcon(graphics, icon, minX, getY() + (getHeight() - iconSize) / 2,
                        iconSize, iconAlpha);
                minX += iconW + ICON_GAP;
            }
            int maxX = getX() + getWidth() - HORIZONTAL_PAD;
            if ((fgAlpha >>> 24) > 3 && maxX > minX) {
                renderScrollingString(graphics, font, label, minX, getY(), maxX, getY() + getHeight(), fgAlpha);
            }
        }
    }

    private void clearAutoTooltip() {
        if (!hasExplicitTooltip && lastAutoTooltipLabel != null) {
            setTooltip(null);
            lastAutoTooltipLabel = null;
        }
    }

    private static CinematicTextures.NineSlice resolveSlice(Variant variant, boolean active, boolean highlighted) {
        if (!active) {
            return CinematicTextures.BUTTON_DISABLED;
        }
        return switch (variant) {
            case PRIMARY_CYAN -> highlighted ? CinematicTextures.BUTTON_PRIMARY_HOVER : CinematicTextures.BUTTON_PRIMARY;
            case DANGER_ARMED -> CinematicTextures.BUTTON_DANGER;
            case SECONDARY_BRONZE, COMPACT_CHIP ->
                    highlighted ? CinematicTextures.BUTTON_SECONDARY_HOVER : CinematicTextures.BUTTON_SECONDARY;
        };
    }

    public static final class Builder {
        private final Component message;
        private final OnPress onPress;
        private int x;
        private int y;
        private int width = 96;
        private int height = 22;
        private Variant variant = Variant.SECONDARY_BRONZE;
        @Nullable
        private CinematicTextures.Icon icon;
        @Nullable
        private Component armedLabel;
        private boolean iconOnly;
        private boolean active = true;
        @Nullable
        private Tooltip tooltip;

        private Builder(Component message, OnPress onPress) {
            this.message = message;
            this.onPress = onPress;
        }

        public Builder bounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            return this;
        }

        public Builder variant(Variant variant) {
            this.variant = variant;
            return this;
        }

        public Builder icon(@Nullable CinematicTextures.Icon icon) {
            this.icon = icon;
            return this;
        }

        public Builder iconOnly(boolean iconOnly) {
            this.iconOnly = iconOnly;
            return this;
        }

        public Builder requireConfirm(Component armedLabel) {
            this.armedLabel = armedLabel;
            return this;
        }

        public Builder active(boolean active) {
            this.active = active;
            return this;
        }

        public Builder tooltip(@Nullable Component tooltip) {
            this.tooltip = tooltip == null ? null : Tooltip.create(tooltip);
            return this;
        }

        public CinematicButton build() {
            CinematicButton btn = new CinematicButton(
                    x, y, width, height, message, variant, icon, armedLabel, iconOnly, onPress);
            btn.active = active;
            btn.hasExplicitTooltip = tooltip != null;
            btn.setTooltip(tooltip);
            return btn;
        }
    }
}
