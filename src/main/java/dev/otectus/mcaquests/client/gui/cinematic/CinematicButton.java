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
 */
public class CinematicButton extends Button {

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
    private boolean hasExplicitTooltip;
    @Nullable
    private Component lastAutoTooltipLabel;

    protected CinematicButton(
            int x, int y, int width, int height,
            Component message,
            Variant variant,
            @Nullable CinematicTextures.Icon icon,
            @Nullable Component armedLabel,
            OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.variant = variant;
        this.icon = icon;
        this.armedLabel = armedLabel;
        this.iconSize = height <= 16 ? 8 : (height < 20 ? 12 : 16);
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

        int pad = 6;
        int iconGap = icon != null ? 4 : 0;
        int iconW = icon != null ? iconSize : 0;
        int availW = Math.max(8, getWidth() - pad * 2 - iconW - iconGap);
        int textW = font.width(label);

        if (textW <= availW) {
            if (!hasExplicitTooltip && lastAutoTooltipLabel != null) {
                setTooltip(null);
                lastAutoTooltipLabel = null;
            }
            int contentW = iconW + iconGap + textW;
            int startX = getX() + (getWidth() - contentW) / 2;
            if (icon != null) {
                CinematicNineSlice.blitIcon(graphics, icon, startX, getY() + (getHeight() - iconSize) / 2,
                        iconSize, this.alpha * (this.active ? 1.0F : 0.55F));
            }
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, label, startX + iconW + iconGap, getY() + (getHeight() - 8) / 2,
                        fgAlpha, dropShadow);
            }
        } else {
            if (!hasExplicitTooltip && !label.equals(lastAutoTooltipLabel)) {
                setTooltip(Tooltip.create(label));
                lastAutoTooltipLabel = label;
            }
            int startX = getX() + pad;
            if (icon != null) {
                CinematicNineSlice.blitIcon(graphics, icon, startX, getY() + (getHeight() - iconSize) / 2,
                        iconSize, this.alpha * (this.active ? 1.0F : 0.55F));
            }
            String ellipsis = "...";
            int ew = font.width(ellipsis);
            String clipped = availW > ew + 4
                    ? font.plainSubstrByWidth(label.getString(), availW - ew) + ellipsis
                    : font.plainSubstrByWidth(label.getString(), availW);
            if ((fgAlpha >>> 24) > 3) {
                graphics.drawString(font, clipped, startX + iconW + iconGap, getY() + (getHeight() - 8) / 2,
                        fgAlpha, dropShadow);
            }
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
            CinematicButton btn = new CinematicButton(x, y, width, height, message, variant, icon, armedLabel, onPress);
            btn.active = active;
            btn.hasExplicitTooltip = tooltip != null;
            btn.setTooltip(tooltip);
            return btn;
        }
    }
}
