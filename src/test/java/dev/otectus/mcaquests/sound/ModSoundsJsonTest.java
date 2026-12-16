package dev.otectus.mcaquests.sound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@code assets/mcaquests/sounds.json} declares valid vanilla sound resources and does
 * not reference the missing {@code minecraft:item/book/page_turn1} path.
 */
class ModSoundsJsonTest {

    @Test
    void noticeAmendedUsesValidVanillaPageFlipSoundsAndAllEventsArePresent() throws Exception {
        JsonObject root;
        try (InputStream in = ModSoundsJsonTest.class.getResourceAsStream("/assets/mcaquests/sounds.json")) {
            assertNotNull(in, "assets/mcaquests/sounds.json must exist on test classpath");
            root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }

        assertTrue(root.has("hand_in_settled"));
        assertTrue(root.has("notice_amended"));
        assertTrue(root.has("significant_gathering"));

        JsonArray sounds = root.getAsJsonObject("notice_amended").getAsJsonArray("sounds");
        List<String> names = new ArrayList<>();
        for (JsonElement element : sounds) {
            names.add(element.getAsJsonObject().get("name").getAsString());
        }
        assertFalse(names.contains("minecraft:item/book/page_turn1"),
                "notice_amended must not reference nonexistent vanilla sound item/book/page_turn1");
        assertEquals(List.of(
                "minecraft:item/book/open_flip1",
                "minecraft:item/book/open_flip2",
                "minecraft:item/book/open_flip3"), names);
    }
}
