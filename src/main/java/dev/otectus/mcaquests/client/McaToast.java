package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.client.gui.GuiTextures;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.Panel;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicNineSlice;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicTextures;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * The toast notifications for quest/project/reputation/situation/narrative events.
 * Supports high-contrast dark-plate CINEMATIC styling and fixes the CLASSIC light-ink readability on
 * vanilla's dark advancement frame ({@code v = 0}).
 */
public abstract class McaToast implements Toast {

    private static final ResourceLocation TEXTURE = new ResourceLocation("textures/gui/toasts.png");

    private static final long DISPLAY_TIME = 5000L;
    private static final int ICON_X = 8;
    private static final int ICON_Y = 8;
    private static final int TEXT_X = 30;
    private static final int TEXT_WIDTH = 122;
    private static final long SWAP_AT = 1500L;
    private static final float FADE_MS = 300.0F;

    private final Component heading;
    private final int headingColour;
    private final Component body;
    private final GuiTextures.Sprite icon;

    protected McaToast(Component heading, int headingColour, Component body, GuiTextures.Sprite icon) {
        this.heading = heading;
        this.headingColour = headingColour;
        this.body = body;
        this.icon = icon;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toastComponent, long timeSinceLastVisible) {
        Font font = toastComponent.getMinecraft().font;
        boolean cinematic = GuiTheme.useCinematicToasts();
        int lightHead = brightHeading(headingColour, cinematic);
        int lightBody = cinematic ? CinematicPalette.TEXT_PRIMARY : Palette.Hud.TEXT;

        if (cinematic) {
            CinematicNineSlice.blitNineSlice(graphics, CinematicTextures.HUD_PLATE,
                    0, 0, this.width(), this.height(), 1.0F);
            int accent = brightHeading(headingColour, true);
            graphics.fill(2, 5, 4, this.height() - 5, accent | 0xFF000000);
            CinematicNineSlice.blitIcon(graphics, mapIcon(icon), ICON_X, ICON_Y, 16, 1.0F);
        } else {
            graphics.blit(TEXTURE, 0, 0, 0, 0, this.width(), this.height());
            Panel.icon(graphics, icon, ICON_X, ICON_Y);
        }

        List<FormattedCharSequence> lines = font.split(body, TEXT_WIDTH);
        if (lines.size() <= 1) {
            graphics.drawString(font, heading, TEXT_X, 7, lightHead | 0xFF000000, true);
            if (!lines.isEmpty()) {
                graphics.drawString(font, lines.get(0), TEXT_X, 18, lightBody | 0xFF000000, true);
            }
        } else {
            renderTwoPhase(graphics, font, lines, timeSinceLastVisible, lightHead, lightBody);
        }
        return timeSinceLastVisible >= displayTime(toastComponent) ? Visibility.HIDE : Visibility.SHOW;
    }

    private void renderTwoPhase(GuiGraphics graphics, Font font, List<FormattedCharSequence> lines,
                                long timeSinceLastVisible, int lightHead, int lightBody) {
        if (timeSinceLastVisible < SWAP_AT) {
            int alpha = Mth.floor(Mth.clamp((float) (SWAP_AT - timeSinceLastVisible) / FADE_MS, 0.0F, 1.0F)
                    * 255.0F) << 24;
            if ((alpha >>> 24) > 3) {
                graphics.drawString(font, heading, TEXT_X, 11, (lightHead & 0x00FFFFFF) | alpha, true);
            }
            return;
        }
        int alpha = Mth.floor(Mth.clamp((float) (timeSinceLastVisible - SWAP_AT) / FADE_MS, 0.0F, 1.0F)
                * 252.0F) << 24;
        if ((alpha >>> 24) > 3) {
            int y = this.height() / 2 - lines.size() * 9 / 2;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, TEXT_X, y, (lightBody & 0x00FFFFFF) | alpha, true);
                y += 9;
            }
        }
    }

    private static int brightHeading(int colour, boolean cinematic) {
        if (colour == Palette.READY) {
            return cinematic ? CinematicPalette.READY_LIGHT : Palette.Hud.READY;
        }
        if (colour == Palette.WARNING) {
            return cinematic ? CinematicPalette.WARNING_LIGHT : Palette.Hud.WARNING;
        }
        if (colour == Palette.TOAST_READY || colour == Palette.TOAST_SITUATION) {
            return cinematic ? CinematicPalette.SPEAKER_GOLD : 0xFFFFD86B;
        }
        return cinematic ? CinematicPalette.CYAN_TEXT : (colour | 0xFF000000);
    }

    private static CinematicTextures.Icon mapIcon(GuiTextures.Sprite sprite) {
        if (sprite == GuiTextures.ICON_PROJECT) {
            return CinematicTextures.Icon.PROJECT;
        }
        if (sprite == GuiTextures.ICON_REPUTATION) {
            return CinematicTextures.Icon.REPUTATION;
        }
        if (sprite == GuiTextures.ICON_SITUATION) {
            return CinematicTextures.Icon.WARNING;
        }
        if (sprite == GuiTextures.ICON_SCROLL) {
            return CinematicTextures.Icon.SCROLL_CREST;
        }
        return CinematicTextures.Icon.READY_STAR;
    }

    private static double displayTime(ToastComponent toastComponent) {
        return DISPLAY_TIME * toastComponent.getNotificationDisplayTimeMultiplier();
    }
}
