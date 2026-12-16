package dev.otectus.mcaquests.client.gui.cinematic;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaquests.support.TestPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicPaletteContrastTest {

    @Test
    @DisplayName("parchment inks achieve WCAG AA (>= 4.5:1) contrast on parchment background")
    void parchmentInksMeetContrastRatio() {
        int[] inks = {
                CinematicPalette.PARCHMENT_INK,
                CinematicPalette.PARCHMENT_DIALOGUE,
                CinematicPalette.PARCHMENT_INK_MUTED,
                CinematicPalette.PARCHMENT_READY,
                CinematicPalette.PARCHMENT_REWARD,
                CinematicPalette.PARCHMENT_INFO,
                CinematicPalette.PARCHMENT_WARNING,
                CinematicPalette.PARCHMENT_URGENT
        };
        for (int ink : inks) {
            double ratio = CinematicPalette.contrastRatio(ink, CinematicPalette.PARCHMENT_BASE);
            assertTrue(ratio >= 4.5D,
                    String.format("Ink 0x%08X on parchment only reaches %.2f:1", ink, ratio));
        }
    }

    @Test
    @DisplayName("dark-panel inks achieve WCAG AA (>= 4.5:1) contrast on charcoal panels")
    void darkPanelInksMeetContrastRatio() {
        int[] inks = {
                CinematicPalette.TEXT_PRIMARY,
                CinematicPalette.TEXT_FOCUSED,
                CinematicPalette.TEXT_MUTED,
                CinematicPalette.TEXT_DISABLED,
                CinematicPalette.SPEAKER_GOLD,
                CinematicPalette.GOLD_BRIGHT,
                CinematicPalette.CYAN_TEXT,
                CinematicPalette.HUD_DIRECTION,
                CinematicPalette.READY_LIGHT,
                CinematicPalette.WARNING_LIGHT,
                CinematicPalette.URGENT_LIGHT
        };
        for (int ink : inks) {
            double ratio = CinematicPalette.contrastRatio(ink, CinematicPalette.PANEL_DARK);
            assertTrue(ratio >= 4.5D,
                    String.format("Dark-panel ink 0x%08X only reaches %.2f:1", ink, ratio));
        }
    }

    @Test
    @DisplayName("parchment inks stay dark or match Stoneborn text-shader allowlist")
    void parchmentInksAreSafeUnderStonebornTextShader() {
        Set<Integer> stonebornAllowlist = Set.of(0x802D34, 0x68513A, 0x92703B, 0x355D35, 0x285865, 0x8C3B2E);
        int[] inks = {
                CinematicPalette.PARCHMENT_INK,
                CinematicPalette.PARCHMENT_DIALOGUE,
                CinematicPalette.PARCHMENT_INK_MUTED,
                CinematicPalette.PARCHMENT_READY,
                CinematicPalette.PARCHMENT_REWARD,
                CinematicPalette.PARCHMENT_INFO,
                CinematicPalette.PARCHMENT_WARNING,
                CinematicPalette.PARCHMENT_URGENT
        };
        for (int ink : inks) {
            int rgb = ink & 0x00FFFFFF;
            int r = (rgb >>> 16) & 0xFF;
            int g = (rgb >>> 8) & 0xFF;
            int b = rgb & 0xFF;
            int peak = Math.max(r, Math.max(g, b));
            assertTrue(peak <= 63 || stonebornAllowlist.contains(rgb),
                    String.format("Ink 0x%06X (peak=%d) would be brightened by Stoneborn GUI shader", rgb, peak));
        }
    }

    @Test
    @DisplayName("all shipped locales define plain Quests title and cinematic.decline button label")
    void cinematicLangTitleAndDeclineKeysExistInAllLocales() throws IOException {
        Path langDir = TestPaths.of("src/main/resources/assets/mcaquests/lang");
        String[] locales = {"en_us.json", "es_es.json", "pt_br.json", "zh_cn.json"};
        for (String locale : locales) {
            JsonObject json = JsonParser.parseString(
                    Files.readString(langDir.resolve(locale), StandardCharsets.UTF_8)).getAsJsonObject();
            assertTrue(json.has("mcaquests.gui.cinematic.title"), "missing title in " + locale);
            String title = json.get("mcaquests.gui.cinematic.title").getAsString();
            assertFalse(title.isBlank(), "blank title in " + locale);
            assertFalse(title.contains("MCA:"), "title still contains MCA: in " + locale + ": " + title);
            if ("en_us.json".equals(locale)) {
                assertEquals("Quests", title);
            }
            assertTrue(json.has("mcaquests.gui.cinematic.decline"), "missing decline in " + locale);
            assertFalse(json.get("mcaquests.gui.cinematic.decline").getAsString().isBlank(),
                    "blank decline in " + locale);
        }
    }

    @Test
    @DisplayName("cinematic icon atlas dimensions match CinematicTextures constants")
    void cinematicIconAtlasDimensionsMatchConstants() throws IOException {
        Path iconPath = TestPaths.of("src/main/resources/assets/mcaquests/textures/gui/cinematic/icons.png");
        BufferedImage img = ImageIO.read(iconPath.toFile());
        assertEquals(CinematicTextures.ICON_ATLAS_SIZE, img.getWidth());
        assertEquals(CinematicTextures.ICON_ATLAS_SIZE, img.getHeight());
        assertEquals(32, CinematicTextures.ICON_SIZE);
    }

    @Test
    @DisplayName("withAlpha scales existing alpha channel cleanly")
    void alphaScaling() {
        assertEquals(0x80221914, CinematicPalette.withAlpha(0xFF221914, 0.5F));
        assertEquals(0x00221914, CinematicPalette.withAlpha(0xFF221914, 0.0F));
    }
}
