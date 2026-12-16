package dev.otectus.mcaquests.client;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.client.gui.Palette;
import dev.otectus.mcaquests.client.gui.cinematic.CinematicPalette;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

/**
 * Centralized client theme & accessibility resolver for CINEMATIC vs CLASSIC presentation,
 * backdrop opacity, motion mode, HUD/toast styling, and ecosystem theme awareness.
 */
public final class GuiTheme {

    public enum ThemeMode {
        VANILLA_PARCHMENT("vanilla_parchment"),
        STONEBORN("stoneborn"),
        RUNECRAFT_TEXTURES("runecraft_textures");

        private final String id;

        ThemeMode(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private GuiTheme() {
    }

    public static ThemeMode resolveActiveTheme() {
        ModList mods = ModList.get();
        if (mods != null) {
            if (mods.isLoaded("stoneborn")) {
                return ThemeMode.STONEBORN;
            }
            if (mods.isLoaded("runecraft_textures")) {
                return ThemeMode.RUNECRAFT_TEXTURES;
            }
        }
        return ThemeMode.VANILLA_PARCHMENT;
    }

    public static boolean isCinematic() {
        try {
            return McaQuestsConfig.CLIENT.guiStyle.get() == McaQuestsConfig.GuiStyle.CINEMATIC;
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static int backdropOpacity() {
        try {
            return McaQuestsConfig.CLIENT.guiBackdropOpacity.get();
        } catch (IllegalStateException ignored) {
            return 35;
        }
    }

    public static McaQuestsConfig.UiMotionMode effectiveMotionMode() {
        try {
            McaQuestsConfig.UiMotionMode mode = McaQuestsConfig.CLIENT.guiMotionMode.get();
            if (mode == McaQuestsConfig.UiMotionMode.FULL && isReducedMotion()) {
                return McaQuestsConfig.UiMotionMode.REDUCED;
            }
            return mode;
        } catch (IllegalStateException ignored) {
            return isReducedMotion() ? McaQuestsConfig.UiMotionMode.REDUCED : McaQuestsConfig.UiMotionMode.FULL;
        }
    }

    public static boolean showKeyHints() {
        try {
            return McaQuestsConfig.CLIENT.guiShowKeyHints.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static double scaleFactor() {
        try {
            return McaQuestsConfig.CLIENT.guiScaleFactor.get();
        } catch (IllegalStateException ignored) {
            return 1.0D;
        }
    }

    public static boolean useCinematicToasts() {
        try {
            return isCinematic() && McaQuestsConfig.CLIENT.guiCinematicToasts.get();
        } catch (IllegalStateException ignored) {
            return isCinematic();
        }
    }

    public static boolean useCinematicHud() {
        try {
            return isCinematic() && McaQuestsConfig.CLIENT.guiCinematicHud.get();
        } catch (IllegalStateException ignored) {
            return isCinematic();
        }
    }

    public static boolean returnToConversation() {
        try {
            return McaQuestsConfig.CLIENT.guiReturnToConversation.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static boolean isHighContrastCommitmentBadges() {
        try {
            return McaQuestsConfig.CLIENT.highContrastCommitmentBadges.get();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static boolean isReducedMotion() {
        try {
            return McaQuestsConfig.CLIENT.questMarkerReducedMotion.get();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static int commitmentBadgeColor(boolean guaranteedOrReserved) {
        if (isCinematic()) {
            return guaranteedOrReserved ? CinematicPalette.PARCHMENT_READY : CinematicPalette.PARCHMENT_WARNING;
        }
        if (isHighContrastCommitmentBadges()) {
            return guaranteedOrReserved ? 0x0B5E20 : 0x8C3D00;
        }
        return guaranteedOrReserved ? Palette.READY : Palette.WARNING;
    }

    public static Component commitmentBadgeLabel(boolean guaranteedOrReserved) {
        return Component.translatable(guaranteedOrReserved
                ? "mcaquests.offer.badge.guaranteed"
                : "mcaquests.offer.badge.open");
    }
}
