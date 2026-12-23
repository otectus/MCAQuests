package dev.otectus.mcaquests.client.gui.cinematic;

import dev.otectus.mcaquests.client.gui.Panel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Reusable rendering primitives for the CINEMATIC medieval-fantasy RPG quest interface.
 */
public final class CinematicPrimitives {

    public record KeyHint(String keycap, Component action) {
    }

    static void focusMark(GuiGraphics graphics, int x, int y, int height, float alpha) {
        int mid = y + height / 2;
        graphics.fill(x + 2, mid - 4, x + 4, mid + 4,
                CinematicPalette.withAlpha(CinematicPalette.CYAN_ACCENT, alpha));
    }

    private CinematicPrimitives() {
    }

    /** Temporarily suppresses only the portrait render's duplicate world nameplate. */
    public static void withoutNameplate(LivingEntity entity, Runnable renderer) {
        boolean previous = entity.isCustomNameVisible();
        float yaw = entity.getYRot(), pitch = entity.getXRot();
        float head = entity.yHeadRot, previousHead = entity.yHeadRotO, body = entity.yBodyRot;
        try {
            entity.setCustomNameVisible(false);
            renderer.run();
        } finally {
            entity.setYRot(yaw);
            entity.setXRot(pitch);
            entity.yHeadRot = head;
            entity.yHeadRotO = previousHead;
            entity.yBodyRot = body;
            entity.setCustomNameVisible(previous);
        }
    }

    /** Subtle background dimming preserving surrounding world visibility. */
    public static void drawBackdrop(GuiGraphics graphics, int screenW, int screenH, int opacityPct, float alpha) {
        int clamped = Math.max(0, Math.min(100, opacityPct));
        if (clamped <= 0 || alpha <= 0.01F) {
            return;
        }
        float frac = (clamped / 100.0F) * alpha;
        int top = CinematicPalette.rgbWithAlpha(CinematicPalette.BACKDROP_BASE, frac * 0.85F);
        int bottom = CinematicPalette.rgbWithAlpha(CinematicPalette.BACKDROP_BASE, Math.min(0.95F, frac * 1.15F));
        graphics.fillGradient(0, 0, screenW, screenH, top, bottom);
    }

    /** Outer dark umber-charcoal window frame + centered overlapping bronze/gold title plaque. */
    public static void drawWindowFrame(
            GuiGraphics graphics,
            Font font,
            CinematicGeometry.Rect window,
            CinematicGeometry.Rect titlePlaque,
            Component title,
            CinematicTextures.Icon plaqueIcon,
            float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.WINDOW_FRAME,
                window.x(), window.y(), window.width(), window.height(), alpha);
        if (titlePlaque == null) {
            return;
        }
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.TITLE_PLAQUE,
                titlePlaque.x(), titlePlaque.y(), titlePlaque.width(), titlePlaque.height(), alpha);
        // Left & right cyan diamond studs flanking title plaque
        int studY = titlePlaque.centerY() - 4;
        CinematicNineSlice.blitSprite(graphics, CinematicTextures.CYAN_STUD,
                titlePlaque.x() + 5, studY, 9, 9, alpha);
        CinematicNineSlice.blitSprite(graphics, CinematicTextures.CYAN_STUD,
                titlePlaque.right() - 14, studY, 9, 9, alpha);

        int iconSize = plaqueIcon != null ? 14 : 0;
        int iconGap = plaqueIcon != null ? 4 : 0;
        int availW = Math.max(20, titlePlaque.width() - 36 - iconSize - iconGap);
        String clipped = font.plainSubstrByWidth(title.getString(), availW);
        int textW = font.width(clipped);
        int totalW = iconSize + iconGap + textW;
        int startX = titlePlaque.centerX() - totalW / 2;
        if (plaqueIcon != null) {
            CinematicNineSlice.blitIcon(graphics, plaqueIcon, startX, titlePlaque.centerY() - 7, 14, alpha);
        }
        int col = CinematicPalette.withAlpha(CinematicPalette.SPEAKER_GOLD, alpha);
        if ((col >>> 24) > 3) {
            graphics.drawString(font, clipped, startX + iconSize + iconGap, titlePlaque.centerY() - 4, col, true);
        }
    }

    public static void drawHeaderBox(GuiGraphics graphics, int x, int y, int w, int h, float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.HEADER_BOX, x, y, w, h, alpha);
    }

    public static void drawCrest(GuiGraphics graphics, String crestKind, int x, int y, float alpha) {
        CinematicNineSlice.blitSprite(graphics, CinematicTextures.crestForKind(crestKind), x, y, 52, 34, alpha);
    }

    public static void drawSpeechRibbon(GuiGraphics graphics, int x, int y, int w, int h, int caretX, float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.SPEECH_RIBBON, x, y, w, h, alpha);
        if (caretX >= x + 6 && caretX <= x + w - 18) {
            CinematicNineSlice.blitSprite(graphics, CinematicTextures.SPEECH_CARET,
                    caretX, y - 5, 12, 7, alpha);
        }
    }

    public static void drawParchmentSheet(GuiGraphics graphics, int x, int y, int w, int h, float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.PARCHMENT_SHEET, x, y, w, h, alpha);
    }

    public static void drawParchmentCard(GuiGraphics graphics, int x, int y, int w, int h,
                                         boolean selected, boolean ready, float alpha) {
        CinematicTextures.NineSlice slice = selected ? CinematicTextures.PARCHMENT_CARD_SELECTED
                : ready ? CinematicTextures.PARCHMENT_CARD_READY
                : CinematicTextures.PARCHMENT_CARD;
        CinematicNineSlice.blitNineSlice(graphics, slice, x, y, w, h, alpha);
    }

    /** Dark espresso pointed ribbon banner + horizontal bronze rule used above Objectives/Rewards/Decisions. */
    public static void drawSectionRibbon(GuiGraphics graphics, Font font, int x, int y, int totalWidth,
                                         CinematicTextures.Icon icon, Component label, float alpha) {
        int textW = font.width(label);
        int iconW = icon != null ? 14 : 0;
        int ribbonW = Math.min(Math.max(48, totalWidth), 12 + iconW + textW + 14);
        CinematicNineSlice.blitThreeSliceHorizontal(graphics, CinematicTextures.SECTION_RIBBON,
                CinematicTextures.SECTION_RIBBON_CAP_LEFT, CinematicTextures.SECTION_RIBBON_CAP_RIGHT,
                x, y, ribbonW, alpha);
        if (icon != null) {
            CinematicNineSlice.blitIcon(graphics, icon, x + 5, y + 1, 12, alpha);
        }
        int textCol = CinematicPalette.withAlpha(CinematicPalette.TEXT_RIBBON, alpha);
        if ((textCol >>> 24) > 3) {
            graphics.drawString(font, label, x + 6 + iconW, y + 3, textCol, false);
        }
        int lineStart = x + ribbonW + 2;
        if (lineStart < x + totalWidth - 4) {
            int lineCol = CinematicPalette.withAlpha(CinematicPalette.DIVIDER_BRONZE, alpha);
            graphics.fill(lineStart, y + 7, x + totalWidth, y + 8, lineCol);
        }
    }

    /** Thin bronze divider across the parchment sheet with a subtle right gold diamond finial. */
    public static void drawQuestDivider(GuiGraphics graphics, int x, int y, int width, float alpha) {
        if (width < 12) {
            return;
        }
        int lineCol = CinematicPalette.withAlpha(CinematicPalette.DIVIDER_BRONZE, alpha);
        graphics.fill(x, y + 3, x + width - 9, y + 4, lineCol);
        CinematicNineSlice.blitSprite(graphics, CinematicTextures.GOLD_FINIAL, x + width - 8, y, 7, 7, alpha);
    }

    /** Draws an item slot using the bronze-rimmed 18x18 parchment slot frame + item stack. */
    public static void drawItemSlot(GuiGraphics graphics, ItemStack stack, int x, int y, float alpha) {
        CinematicNineSlice.blitSprite(graphics, CinematicTextures.SLOT_FRAME, x, y, 18, 18, alpha);
        if (!stack.isEmpty() && alpha >= 0.4F) {
            graphics.renderItem(stack, x + 1, y + 1);
            if (stack.getCount() > 1) {
                graphics.renderItemDecorations(net.minecraft.client.Minecraft.getInstance().font, stack, x + 1, y + 1);
            }
        }
    }

    /** Draws a 16x16 ItemStack (scaled cleanly to target size) or falls back to a pixel icon. */
    public static void drawItemOrIcon(GuiGraphics graphics, ItemStack stack, CinematicTextures.Icon fallback,
                                      int x, int y, int size, float alpha) {
        if (!stack.isEmpty() && alpha >= 0.35F) {
            float scale = size / 16.0F;
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0.0F);
            graphics.pose().scale(scale, scale, 1.0F);
            graphics.renderItem(stack, 0, 0);
            graphics.pose().popPose();
            return;
        }
        CinematicNineSlice.blitIcon(graphics, fallback, x, y, size, alpha);
    }

    /** Bronze-framed progress bar on parchment or charcoal. */
    public static void drawProgressBar(GuiGraphics graphics, int x, int y, int width,
                                       int current, int required, CinematicTextures.Sprite fill, float alpha) {
        if (width < 8) {
            return;
        }
        CinematicNineSlice.blitThreeSliceHorizontal(graphics, CinematicTextures.BAR_TRACK,
                CinematicTextures.BAR_CAP, CinematicTextures.BAR_CAP, x, y, width, alpha);
        int filled = Panel.fillWidth(width, current, required);
        if (filled >= 6) {
            CinematicNineSlice.blitThreeSliceHorizontal(graphics, fill,
                    CinematicTextures.BAR_CAP, CinematicTextures.BAR_CAP, x, y, filled, alpha);
        } else if (filled > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + filled, y + 5,
                    CinematicPalette.withAlpha(CinematicPalette.READY_LIGHT, alpha));
        }
    }

    public static void drawContributionBar(GuiGraphics graphics, int x, int y, int width,
                                           int shared, int yours, int required, float alpha) {
        drawProgressBar(graphics, x, y, width, shared, required, CinematicTextures.BAR_EMERALD, alpha);
        int mine = Panel.fillWidth(width, Math.min(yours, shared), required);
        if (mine >= 6) {
            CinematicNineSlice.blitThreeSliceHorizontal(graphics, CinematicTextures.BAR_CYAN,
                    CinematicTextures.BAR_CAP, CinematicTextures.BAR_CAP, x, y, mine, alpha);
        }
    }

    /** Compact bordered pill badge for relationship, settlement, standing, crime, or status tags. */
    public static int drawBadgePill(GuiGraphics graphics, Font font, int x, int y, Component text,
                                    int bgArgb, int borderArgb, int textArgb, float alpha) {
        int textW = font.width(text);
        int w = textW + 8;
        int h = 12;
        int bg = CinematicPalette.withAlpha(bgArgb, alpha);
        int border = CinematicPalette.withAlpha(borderArgb, alpha);
        int fg = CinematicPalette.withAlpha(textArgb, alpha);
        graphics.fill(x, y, x + w, y + h, bg);
        graphics.renderOutline(x, y, w, h, border);
        if ((fg >>> 24) > 3) {
            graphics.drawString(font, text, x + 4, y + 2, fg, false);
        }
        return w;
    }

    /** Centered keycap hints bar at the bottom of CINEMATIC screens (`[Esc] Back`, `[Up/Dn] Scroll`, etc.). */
    public static void drawKeyHintBar(GuiGraphics graphics, Font font, CinematicGeometry.Rect hintBar,
                                      List<KeyHint> hints, float alpha) {
        if (hintBar == null || hints.isEmpty() || alpha <= 0.05F) {
            return;
        }
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.HEADER_BOX,
                hintBar.x(), hintBar.y() - 1, hintBar.width(), hintBar.height() + 2, alpha * 0.9F);
        int maxW = Math.max(0, hintBar.width() - 8);
        int fitCount = 0;
        int fittedW = 0;
        for (int i = 0; i < hints.size(); i++) {
            KeyHint h = hints.get(i);
            int keyW = Math.max(16, font.width(h.keycap()) + 8);
            int entryW = keyW + 4 + font.width(h.action());
            int nextW = fittedW + (fitCount > 0 ? 10 : 0) + entryW;
            if (fitCount > 0 && nextW > maxW) {
                break;
            }
            if (fitCount == 0 && entryW > maxW) {
                break;
            }
            fittedW = nextW;
            fitCount++;
        }
        if (fitCount == 0) {
            return;
        }
        int x = hintBar.centerX() - fittedW / 2;
        int y = hintBar.y() + 1;
        int labelCol = CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha);
        int keyCol = CinematicPalette.withAlpha(CinematicPalette.TEXT_KEYCAP, alpha);

        for (int i = 0; i < fitCount; i++) {
            KeyHint h = hints.get(i);
            int keyW = Math.max(16, font.width(h.keycap()) + 8);
            CinematicNineSlice.blitNineSliceRegion(graphics, CinematicTextures.KEYCAP.texture(),
                    CinematicTextures.KEYCAP.u(), CinematicTextures.KEYCAP.v(),
                    CinematicTextures.KEYCAP.width(), CinematicTextures.KEYCAP.height(),
                    CinematicTextures.KEYCAP_CORNER,
                    CinematicTextures.KEYCAP.texWidth(), CinematicTextures.KEYCAP.texHeight(),
                    x, y, keyW, 14, alpha);
            if ((keyCol >>> 24) > 3) {
                graphics.drawString(font, h.keycap(), x + (keyW - font.width(h.keycap())) / 2, y + 3, keyCol, false);
            }
            x += keyW + 4;
            if ((labelCol >>> 24) > 3) {
                graphics.drawString(font, h.action(), x, y + 3, labelCol, true);
            }
            x += font.width(h.action()) + 10;
        }
    }

    /**
     * Renders the gold-rimmed portrait well and live close-up bust of the villager inside it,
     * keeping the overhead 3D nametag clipped above the scissor box and adapting gently for scale.
     */
    public static void drawVillagerPortrait(
            GuiGraphics graphics,
            int x, int y, int size,
            @Nullable LivingEntity entity,
            int mouseX, int mouseY,
            float alpha) {
        CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.PORTRAIT_FRAME, x, y, size, size, alpha);
        if (entity == null || alpha < 0.35F) {
            CinematicNineSlice.blitIcon(graphics, CinematicTextures.Icon.PROFESSION,
                    x + (size - 16) / 2, y + (size - 16) / 2, 16, alpha);
            return;
        }
        int inset = 4;
        int innerH = size - inset * 2;
        if (innerH <= 4) {
            return;
        }
        float byHeight = innerH * 0.88F / Math.max(0.6F, entity.getBbHeight());
        float byWidth = (size - 10) * 0.72F / Math.max(0.4F, entity.getBbWidth());
        int scale = Math.max(9, Math.min(28, Math.round(Math.min(byHeight, byWidth))));
        int anchorX = x + size / 2;
        int anchorY = y + size - inset;
        float lookX = Math.max(-28.0F, Math.min(28.0F, (anchorX - mouseX) * 0.25F));
        float lookY = Math.max(-18.0F, Math.min(18.0F, (y + size * 0.42F - mouseY) * 0.20F));
        graphics.enableScissor(x + inset, y + inset, x + size - inset, y + size - inset);
        try {
            withoutNameplate(entity, () -> InventoryScreen.renderEntityInInventoryFollowsMouse(
                    graphics, anchorX, anchorY, scale, lookX, lookY, entity));
        } finally {
            graphics.disableScissor();
        }
    }
}
