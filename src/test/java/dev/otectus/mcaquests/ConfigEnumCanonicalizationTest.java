package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link McaQuestsConfig#canonicalizeEnumValues} normalises loader-inserted {@code Enum}
 * instances and case-variant strings to exact constant names across both specs.
 */
class ConfigEnumCanonicalizationTest {

    private static final String GUI_STYLE = "client.gui.guiStyle";
    private static final String GUI_MOTION = "client.gui.guiMotionMode";
    private static final String TRACKER_STYLE = "client.questTrackerStyle";

    @Test
    void freshCommonAndClientConfigsNormaliseAllEnumsToNames() {
        CommentedConfig common = CommentedConfig.inMemory();
        McaQuestsConfig.COMMON_SPEC.correct(common);
        assertTrue(McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.COMMON_SPEC.getSpec(), common) > 0);
        assertTrue(findEnumInstances(common, "").isEmpty());
        assertTrue(McaQuestsConfig.COMMON_SPEC.isCorrect(common));
        assertEquals(0, McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.COMMON_SPEC.getSpec(), common));

        CommentedConfig client = CommentedConfig.inMemory();
        McaQuestsConfig.CLIENT_SPEC.correct(client);
        assertInstanceOf(McaQuestsConfig.GuiStyle.class, client.get(GUI_STYLE));
        assertTrue(McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.CLIENT_SPEC.getSpec(), client) > 0);
        assertEquals("CINEMATIC", client.get(GUI_STYLE));
        assertEquals("FULL", client.get(GUI_MOTION));
        assertEquals("PANEL", client.get(TRACKER_STYLE));
        assertTrue(findEnumInstances(client, "").isEmpty());
        assertTrue(McaQuestsConfig.CLIENT_SPEC.isCorrect(client));
        assertEquals(0, McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.CLIENT_SPEC.getSpec(), client));
    }

    @Test
    void enumInstanceAndCaseVariantRewriteWhileOtherKeysAndInvalidNamesStayClean() {
        CommentedConfig client = CommentedConfig.inMemory();
        McaQuestsConfig.CLIENT_SPEC.correct(client);
        McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.CLIENT_SPEC.getSpec(), client);

        client.set(GUI_STYLE, "classic");
        client.set(GUI_MOTION, McaQuestsConfig.UiMotionMode.REDUCED);
        client.set("client.gui.guiBackdropOpacity", 50);

        assertEquals(2, McaQuestsConfig.canonicalizeEnumValues(McaQuestsConfig.CLIENT_SPEC.getSpec(), client));
        assertEquals("CLASSIC", client.get(GUI_STYLE));
        assertEquals("REDUCED", client.get(GUI_MOTION));
        assertEquals(50, (int) client.get("client.gui.guiBackdropOpacity"));
    }

    private static List<String> findEnumInstances(Config config, String prefix) {
        List<String> found = new ArrayList<>();
        for (Config.Entry entry : config.entrySet()) {
            String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            Object value = entry.getValue();
            if (value instanceof Config child) {
                found.addAll(findEnumInstances(child, path));
            } else if (value instanceof Enum<?>) {
                found.add(path);
            }
        }
        return found;
    }
}
