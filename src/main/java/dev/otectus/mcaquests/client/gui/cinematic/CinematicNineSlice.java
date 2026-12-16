package dev.otectus.mcaquests.client.gui.cinematic;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure-geometry and alpha-safe nine-slice, three-slice, and sprite blitting utilities.
 *
 * <p>Every draw call restores {@code GuiGraphics.setColor(1, 1, 1, 1)} and disables blend inside a
 * {@code finally} block so live 3D villager portraits and adjacent item slots never inherit alpha.
 */
public final class CinematicNineSlice {

    /** One pixel-aligned blit region. */
    public record Patch(int x, int y, int width, int height,
                        int u, int v, int uWidth, int vHeight) {
    }

    private CinematicNineSlice() {
    }

    /**
     * Computes exact non-overlapping patches covering {@code (x, y, width, height)} from source
     * rectangle {@code (u0, v0, srcWidth, srcHeight)} with unscaled {@code corner} borders.
     */
    public static List<Patch> computePatches(
            int u0, int v0, int srcWidth, int srcHeight, int corner,
            int x, int y, int width, int height) {
        List<Patch> patches = new ArrayList<>(9);
        if (width <= 0 || height <= 0 || srcWidth <= 0 || srcHeight <= 0) {
            return patches;
        }
        int safeCorner = Math.max(0, Math.min(corner, Math.min(srcWidth, srcHeight) / 2));
        int c = Math.min(safeCorner, Math.min(width, height) / 2);
        int srcMidW = Math.max(1, srcWidth - safeCorner * 2);
        int srcMidH = Math.max(1, srcHeight - safeCorner * 2);
        if (c <= 0) {
            patches.add(new Patch(x, y, width, height, u0 + safeCorner, v0 + safeCorner, srcMidW, srcMidH));
            return patches;
        }
        int midW = width - c * 2;
        int midH = height - c * 2;
        int right = x + width - c;
        int bottom = y + height - c;
        int farU = u0 + srcWidth - c;
        int farV = v0 + srcHeight - c;

        // 4 corners
        patches.add(new Patch(x, y, c, c, u0, v0, c, c));
        patches.add(new Patch(right, y, c, c, farU, v0, c, c));
        patches.add(new Patch(x, bottom, c, c, u0, farV, c, c));
        patches.add(new Patch(right, bottom, c, c, farU, farV, c, c));

        // Top & bottom edges
        if (midW > 0) {
            patches.add(new Patch(x + c, y, midW, c, u0 + safeCorner, v0, srcMidW, c));
            patches.add(new Patch(x + c, bottom, midW, c, u0 + safeCorner, farV, srcMidW, c));
        }
        // Left & right edges
        if (midH > 0) {
            patches.add(new Patch(x, y + c, c, midH, u0, v0 + safeCorner, c, srcMidH));
            patches.add(new Patch(right, y + c, c, midH, farU, v0 + safeCorner, c, srcMidH));
        }
        // Center fill
        if (midW > 0 && midH > 0) {
            patches.add(new Patch(x + c, y + c, midW, midH, u0 + safeCorner, v0 + safeCorner, srcMidW, srcMidH));
        }
        return patches;
    }

    public static void blitNineSlice(
            GuiGraphics graphics,
            CinematicTextures.NineSlice slice,
            int x, int y, int width, int height,
            float alpha) {
        if (slice == null) {
            return;
        }
        blitNineSliceRegion(graphics, slice.texture(), 0, 0, slice.width(), slice.height(), slice.corner(),
                slice.width(), slice.height(), x, y, width, height, alpha);
    }

    public static void blitNineSliceRegion(
            GuiGraphics graphics,
            ResourceLocation texture,
            int u0, int v0, int srcWidth, int srcHeight, int corner,
            int textureWidth, int textureHeight,
            int x, int y, int width, int height,
            float alpha) {
        if (texture == null || width <= 0 || height <= 0 || alpha <= 0.005F) {
            return;
        }
        List<Patch> patches = computePatches(u0, v0, srcWidth, srcHeight, corner, x, y, width, height);
        if (patches.isEmpty()) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
            for (int i = 0; i < patches.size(); i++) {
                Patch p = patches.get(i);
                graphics.blit(texture, p.x(), p.y(), p.width(), p.height(),
                        (float) p.u(), (float) p.v(), p.uWidth(), p.vHeight(),
                        textureWidth, textureHeight);
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitThreeSliceHorizontal(
            GuiGraphics graphics,
            CinematicTextures.Sprite sprite,
            int capLeft, int capRight,
            int x, int y, int targetWidth,
            float alpha) {
        if (sprite == null || targetWidth <= 0 || alpha <= 0.005F) {
            return;
        }
        int totalCap = capLeft + capRight;
        int leftW = targetWidth >= totalCap ? capLeft : Math.max(0, (targetWidth * capLeft) / Math.max(1, totalCap));
        int rightW = targetWidth >= totalCap ? capRight : Math.max(0, targetWidth - leftW);
        int midW = Math.max(0, targetWidth - leftW - rightW);
        int srcMidW = Math.max(1, sprite.width() - capLeft - capRight);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
            if (leftW > 0) {
                graphics.blit(sprite.texture(), x, y, leftW, sprite.height(),
                        (float) sprite.u(), (float) sprite.v(), leftW, sprite.height(),
                        sprite.texWidth(), sprite.texHeight());
            }
            if (midW > 0) {
                graphics.blit(sprite.texture(), x + leftW, y, midW, sprite.height(),
                        (float) (sprite.u() + capLeft), (float) sprite.v(), srcMidW, sprite.height(),
                        sprite.texWidth(), sprite.texHeight());
            }
            if (rightW > 0) {
                graphics.blit(sprite.texture(), x + leftW + midW, y, rightW, sprite.height(),
                        (float) (sprite.u() + sprite.width() - rightW), (float) sprite.v(),
                        rightW, sprite.height(), sprite.texWidth(), sprite.texHeight());
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitThreeSliceVertical(
            GuiGraphics graphics,
            CinematicTextures.Sprite sprite,
            int capHeight,
            int x, int y, int targetHeight,
            float alpha) {
        if (sprite == null || targetHeight <= 0 || alpha <= 0.005F) {
            return;
        }
        int cap = Math.min(capHeight, targetHeight / 2);
        int midH = targetHeight - cap * 2;
        int srcMidH = Math.max(1, sprite.height() - capHeight * 2);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
            if (cap > 0) {
                graphics.blit(sprite.texture(), x, y, sprite.width(), cap,
                        (float) sprite.u(), (float) sprite.v(), sprite.width(), cap,
                        sprite.texWidth(), sprite.texHeight());
                graphics.blit(sprite.texture(), x, y + targetHeight - cap, sprite.width(), cap,
                        (float) sprite.u(), (float) (sprite.v() + sprite.height() - cap),
                        sprite.width(), cap, sprite.texWidth(), sprite.texHeight());
            }
            if (midH > 0) {
                graphics.blit(sprite.texture(), x, y + cap, sprite.width(), midH,
                        (float) sprite.u(), (float) (sprite.v() + capHeight), sprite.width(), srcMidH,
                        sprite.texWidth(), sprite.texHeight());
            }
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitSprite(
            GuiGraphics graphics,
            CinematicTextures.Sprite sprite,
            int x, int y, int drawWidth, int drawHeight,
            float alpha) {
        if (sprite == null || drawWidth <= 0 || drawHeight <= 0 || alpha <= 0.005F) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
            graphics.blit(sprite.texture(), x, y, drawWidth, drawHeight,
                    (float) sprite.u(), (float) sprite.v(), sprite.width(), sprite.height(),
                    sprite.texWidth(), sprite.texHeight());
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    public static void blitIcon(
            GuiGraphics graphics,
            CinematicTextures.Icon icon,
            int x, int y, int size,
            float alpha) {
        if (icon == null || size <= 0 || alpha <= 0.005F) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
            graphics.blit(CinematicTextures.TEX_ICONS, x, y, size, size,
                    (float) icon.u(), (float) icon.v(),
                    CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                    CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE);
        } finally {
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static float clamp01(float value) {
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
