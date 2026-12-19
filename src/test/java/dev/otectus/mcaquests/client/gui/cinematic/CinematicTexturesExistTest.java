package dev.otectus.mcaquests.client.gui.cinematic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.otectus.mcaquests.support.TestPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures all CINEMATIC PNG assets exist, decode, match {@code tools/cinematic_layout.json},
 * and stay valid for nine-slice / three-slice stretching without smearing.
 */
class CinematicTexturesExistTest {

    private static final Path ASSETS = TestPaths.of("src/main/resources/assets/mcaquests/textures/gui/cinematic");
    private static final Path LAYOUT = TestPaths.of("tools/cinematic_layout.json");

    @Test
    @DisplayName("every CINEMATIC nine-slice and sprite matches cinematic_layout.json and decodes cleanly")
    void allTexturesAndSlicesMatchManifest() throws IOException {
        assertTrue(Files.isRegularFile(LAYOUT), "missing " + LAYOUT.toAbsolutePath());
        JsonObject manifest = JsonParser.parseString(Files.readString(LAYOUT, StandardCharsets.UTF_8))
                .getAsJsonObject();

        JsonObject iconMeta = manifest.getAsJsonObject("icon_atlas");
        Path iconPath = ASSETS.resolve(iconMeta.get("file").getAsString());
        assertTrue(Files.isRegularFile(iconPath), "missing " + iconPath);
        BufferedImage iconImg = ImageIO.read(iconPath.toFile());
        assertNotNull(iconImg);
        assertEquals(iconMeta.get("w").getAsInt(), iconImg.getWidth());
        assertEquals(iconMeta.get("h").getAsInt(), iconImg.getHeight());
        assertEquals(CinematicTextures.ICON_ATLAS_SIZE, iconImg.getWidth());

        JsonObject icons = manifest.getAsJsonObject("icons");
        assertEquals(64, icons.size(), "48 original cells plus 16 stable semantic cells");
        assertEquals(64, CinematicTextures.Icon.values().length);
        for (CinematicTextures.Icon icon : CinematicTextures.Icon.values()) {
            assertTrue(icon.u() >= 0 && icon.u() + CinematicTextures.ICON_SIZE <= iconImg.getWidth());
            assertTrue(icon.v() >= 0 && icon.v() + CinematicTextures.ICON_SIZE <= iconImg.getHeight());
            JsonObject entry = icons.getAsJsonObject(icon.name().toLowerCase(java.util.Locale.ROOT));
            assertNotNull(entry, "manifest entry for " + icon);
            assertEquals(icon.u(), entry.get("u").getAsInt(), icon + " u");
            assertEquals(icon.v(), entry.get("v").getAsInt(), icon + " v");
            assertTransparentCellBorder(iconImg, icon.u(), icon.v(), CinematicTextures.ICON_SIZE, icon.name());
        }

        JsonObject nineSlices = manifest.getAsJsonObject("nine_slices");
        for (Map.Entry<String, JsonElement> entry : nineSlices.entrySet()) {
            JsonObject obj = entry.getValue().getAsJsonObject();
            String file = obj.get("file").getAsString();
            int w = obj.get("w").getAsInt();
            int h = obj.get("h").getAsInt();
            int corner = obj.get("corner").getAsInt();
            Path p = ASSETS.resolve(file);
            assertTrue(Files.isRegularFile(p), "missing " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img, file);
            assertEquals(w, img.getWidth(), file + " width");
            assertEquals(h, img.getHeight(), file + " height");
            assertTrue(corner * 2 < Math.min(w, h), file + " corner must leave uniform center band");
        }

        JsonObject sprites = manifest.getAsJsonObject("sprites");
        for (Map.Entry<String, JsonElement> entry : sprites.entrySet()) {
            JsonObject obj = entry.getValue().getAsJsonObject();
            String file = obj.get("file").getAsString();
            Path p = ASSETS.resolve(file);
            assertTrue(Files.isRegularFile(p), "missing " + p);
            BufferedImage img = ImageIO.read(p.toFile());
            assertNotNull(img, file);
            assertEquals(obj.get("texW").getAsInt(), img.getWidth(), entry.getKey() + " texW");
            assertEquals(obj.get("texH").getAsInt(), img.getHeight(), entry.getKey() + " texH");
            assertTrue(obj.get("u").getAsInt() + obj.get("w").getAsInt() <= img.getWidth());
            assertTrue(obj.get("v").getAsInt() + obj.get("h").getAsInt() <= img.getHeight());
        }
    }

    private static void assertTransparentCellBorder(BufferedImage image, int u, int v, int size, String name) {
        for (int i = 0; i < size; i++) {
            assertEquals(0, (image.getRGB(u + i, v) >>> 24) & 0xFF, name + " top padding");
            assertEquals(0, (image.getRGB(u + i, v + size - 1) >>> 24) & 0xFF, name + " bottom padding");
            assertEquals(0, (image.getRGB(u, v + i) >>> 24) & 0xFF, name + " left padding");
            assertEquals(0, (image.getRGB(u + size - 1, v + i) >>> 24) & 0xFF, name + " right padding");
        }
    }

    @Test
    @DisplayName("every CINEMATIC texture contains zero blue-dominant pixels")
    void cinematicTexturesContainNoBluePixels() throws IOException {
        try (var stream = Files.list(ASSETS)) {
            for (Path p : stream.filter(path -> path.getFileName().toString().endsWith(".png")).toList()) {
                BufferedImage img = ImageIO.read(p.toFile());
                assertNotNull(img, p.getFileName().toString());
                int blueCount = 0;
                for (int y = 0; y < img.getHeight(); y++) {
                    for (int x = 0; x < img.getWidth(); x++) {
                        int argb = img.getRGB(x, y);
                        int a = (argb >>> 24) & 0xFF;
                        int r = (argb >>> 16) & 0xFF;
                        int g = (argb >>> 8) & 0xFF;
                        int b = argb & 0xFF;
                        if (a > 16 && b > r + 10 && b > g + 6) {
                            blueCount++;
                        }
                    }
                }
                assertEquals(0, blueCount, p.getFileName() + " contains unexpected blue pixels");
            }
        }
    }
}
