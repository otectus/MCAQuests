package dev.otectus.mcaquests.client.gui.cinematic;

/**
 * Centralized ARGB color tokens and WCAG contrast helpers for the CINEMATIC RPG interface.
 *
 * <p>Kept pure (no OpenGL or Minecraft imports) so contrast, alpha scaling, and interpolation are
 * directly unit-tested without a client render context.
 */
public final class CinematicPalette {

    private CinematicPalette() {
    }

    // --- World backdrop & charcoal surfaces ----------------------------------------------------
    public static final int BACKDROP_BASE = 0x000B0908;
    public static final int PANEL_DARK = 0xFF242629;
    public static final int PANEL_INSET = 0xFF181A1C;
    public static final int PANEL_WELL = 0xFF181A1C;
    public static final int HUD_DARK = 0xE01D2023;
    public static final int RIBBON_ESPRESSO = 0xFF313438;

    // --- Bronze & gold ornamentation -----------------------------------------------------------
    public static final int BRONZE_DARK = 0xFF34373B;
    public static final int BRONZE_MID = 0xFF55595C;
    public static final int GOLD_MID = 0xFF9A896B;
    public static final int GOLD_LIGHT = 0xFFD0BFA0;
    public static final int GOLD_BRIGHT = 0xFFE3DFD4;
    public static final int SPEAKER_GOLD = 0xFFE3DFD4;
    public static final int DIVIDER_BRONZE = 0xCC55595C;
    public static final int DIVIDER_SUBTLE = 0x8055595C;

    // --- Parchment surfaces & high-contrast dark sepia inks ------------------------------------
    public static final int PARCHMENT_BASE = 0xFFD6CDBA;
    public static final int PARCHMENT_SPEECH = 0xFFD6CDBA;
    public static final int PARCHMENT_CARD = 0xFFD6CDBA;
    public static final int PARCHMENT_INK = 0xFF302D29;
    public static final int PARCHMENT_DIALOGUE = 0xFF3D2B1A;
    public static final int PARCHMENT_INK_MUTED = 0xFF68513A;
    public static final int PARCHMENT_READY = 0xFF355D35;
    public static final int PARCHMENT_REWARD = 0xFF355D35;
    public static final int PARCHMENT_INFO = 0xFF3F2D1C;
    public static final int PARCHMENT_WARNING = 0xFF3F2C08;
    public static final int PARCHMENT_URGENT = 0xFF802D34;

    // --- Dark-panel text & cyan/semantic accents -----------------------------------------------
    public static final int TEXT_PRIMARY = 0xFFE3DFD4;
    public static final int TEXT_FOCUSED = 0xFFF7F4E9;
    public static final int TEXT_RIBBON = 0xFFE3DFD4;
    public static final int TEXT_MUTED = 0xFFBDBAB1;
    public static final int TEXT_DISABLED = 0xFF929497;
    public static final int TEXT_KEYCAP = 0xFFBDBAB1;

    public static final int CYAN_ACCENT = 0xFFC7B58E;
    public static final int CYAN_TEXT = 0xFFD0BFA0;
    public static final int CYAN_BADGE_BG = 0xCC242629;
    public static final int HUD_DIRECTION = 0xFFBDBAB1;

    public static final int READY_LIGHT = 0xFFB2C3A9;
    public static final int WARNING_LIGHT = 0xFFD0B58A;
    public static final int URGENT_LIGHT = 0xFFDFA9A2;
    public static final int DANGER_CRIMSON = 0xFFD69D96;

    public static final int BADGE_GOLD_BG = 0xCC242629;
    public static final int BADGE_CRIMSON_BG = 0xCC571C1C;
    public static final int BADGE_READY_BG = 0xCC215125;

    /** Scales an ARGB color's existing alpha by {@code alpha} in [0, 1]. */
    public static int withAlpha(int argb, float alpha) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int scaled = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * baseAlpha);
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    /** Builds an ARGB color using {@code rgb} and explicit {@code alpha} in [0, 1]. */
    public static int rgbWithAlpha(int rgb, float alpha) {
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    /** Linearly interpolates between two ARGB colors across {@code t} in [0, 1]. */
    public static int lerpColor(int a, int b, float t) {
        float c = Math.max(0.0F, Math.min(1.0F, t));
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;
        return (Math.round(aa + (ba - aa) * c) << 24)
                | (Math.round(ar + (br - ar) * c) << 16)
                | (Math.round(ag + (bg - ag) * c) << 8)
                | Math.round(ab + (bb - ab) * c);
    }

    /** Relative WCAG luminance of the RGB channels in [0, 1]. */
    public static double relativeLuminance(int rgb) {
        double r = linearize(((rgb >>> 16) & 0xFF) / 255.0D);
        double g = linearize(((rgb >>> 8) & 0xFF) / 255.0D);
        double b = linearize((rgb & 0xFF) / 255.0D);
        return 0.2126D * r + 0.7152D * g + 0.0722D * b;
    }

    /** WCAG contrast ratio between two opaque RGB colors (>= 1.0). */
    public static double contrastRatio(int fgRgb, int bgRgb) {
        double l1 = relativeLuminance(fgRgb);
        double l2 = relativeLuminance(bgRgb);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05D) / (darker + 0.05D);
    }

    private static double linearize(double srgb) {
        return srgb <= 0.03928D ? srgb / 12.92D : Math.pow((srgb + 0.055D) / 1.055D, 2.4D);
    }
}
