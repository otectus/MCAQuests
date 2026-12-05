package dev.otectus.mcaquests.quest.townstead;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which outcomes reach Townstead's Chronicles, chosen by data (1.8.2). */
class TownsteadChroniclePolicyTest {

    @AfterEach
    void tearDown() {
        TownsteadChroniclePolicy.replaceAll(Map.of());
    }

    private static TownsteadChroniclePolicy parse(String json) {
        return TownsteadChroniclePolicy.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    @Test
    @DisplayName("a trigger key in Townstead's, Minecraft's or the cooldown namespace is refused, as Townstead refuses it")
    void foreignNamespacesRefused() {
        for (String key : new String[]{"townstead:quest", "minecraft:quest", "cd:quest", "bare"}) {
            assertTrue(TownsteadChroniclePolicy.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                    "{\"outcome\": \"quest_completed\", \"trigger\": \"" + key + "\"}")).error().isPresent(), key);
        }
    }

    @Test
    @DisplayName("ids, categories and exclusions select outcomes; the first policy by file id wins")
    void selection() {
        Map<ResourceLocation, TownsteadChroniclePolicy> policies = new LinkedHashMap<>();
        policies.put(ResourceLocation.fromNamespaceAndPath("pack", "b_townstead"), parse(
                "{\"outcome\": \"quest_completed\", \"trigger\": \"pack:townstead\", \"categories\": [\"townstead\"],"
                        + " \"exclude\": [\"mcaquests:dull\"]}"));
        policies.put(ResourceLocation.fromNamespaceAndPath("pack", "a_named"), parse(
                "{\"outcome\": \"quest_completed\", \"trigger\": \"pack:named\", \"ids\": [\"mcaquests:special\"]}"));
        TownsteadChroniclePolicy.replaceAll(policies);
        ResourceLocation special = ResourceLocation.fromNamespaceAndPath("mcaquests", "special");
        assertEquals("pack:named", TownsteadChroniclePolicy.select(TownsteadChroniclePolicy.Outcome.QUEST_COMPLETED,
                special, Optional.of("townstead")).orElseThrow().trigger(), "a_named sorts first");
        assertEquals("pack:townstead", TownsteadChroniclePolicy.select(TownsteadChroniclePolicy.Outcome.QUEST_COMPLETED,
                ResourceLocation.fromNamespaceAndPath("mcaquests", "other"), Optional.of("townstead")).orElseThrow().trigger());
        assertTrue(TownsteadChroniclePolicy.select(TownsteadChroniclePolicy.Outcome.QUEST_COMPLETED,
                ResourceLocation.fromNamespaceAndPath("mcaquests", "dull"), Optional.of("townstead")).isEmpty(), "excluded");
        assertTrue(TownsteadChroniclePolicy.select(TownsteadChroniclePolicy.Outcome.PROJECT_COMPLETED,
                special, Optional.empty()).isEmpty(), "another kind of outcome");
    }
}
