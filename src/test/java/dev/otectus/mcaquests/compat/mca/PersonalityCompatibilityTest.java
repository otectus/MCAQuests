package dev.otectus.mcaquests.compat.mca;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.condition.McaConditionCodecs;
import dev.otectus.mcaquests.quest.condition.leaf.PersonalityCondition;
import dev.otectus.mcaquests.support.TestPaths;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies MCA 7.7.6 / 7.8.5 non-enum {@code Personality} extraction, canonical alias
 * normalization, codec acceptance/rejection, and bundled dialogue pool coverage (MQ-001, MQ-002).
 */
class PersonalityCompatibilityTest {

    private enum LegacyPersonality {
        FRIENDLY, GRUMPY, ATHLETIC
    }

    /** Mirrors MCA 7.7.5+ / 7.8.5 non-enum Personality class exposing {@code ResourceLocation getId()}. */
    static final class ModernPersonality {
        private final ResourceLocation id;

        ModernPersonality(ResourceLocation id) {
            this.id = id;
        }

        public ResourceLocation getId() {
            return id;
        }

        @Override
        public String toString() {
            return id.toString();
        }
    }

    /** Exact 14 rollable built-in personalities in upstream MCA 7.8.5 (1.21.1). */
    private static final Set<String> MCA_7_8_5_BUILTINS = Set.of(
            "friendly", "flirty", "playful", "gloomy", "sensitive", "greedy", "odd",
            "crabby", "extroverted", "introverted", "relaxed", "anxious", "peaceful", "upbeat");

    /** Extra 2 rollable built-in personalities retained in upstream MCA 7.7.6 (1.20.1). */
    private static final Set<String> MCA_7_7_6_ONLY = Set.of("confident", "peppy");

    @Test
    @DisplayName("extractPersonalityName supports legacy enums, modern non-enum getId(), custom namespaces, and toString()")
    void extractsLegacyAndModernPersonalities() {
        assertEquals("friendly", McaHandles.extractPersonalityName(LegacyPersonality.FRIENDLY));
        assertEquals("grumpy", McaHandles.extractPersonalityName(LegacyPersonality.GRUMPY));
        assertEquals("crabby", McaHandles.extractPersonalityName(
                new ModernPersonality(ResourceLocation.fromNamespaceAndPath("mca", "crabby"))));
        assertEquals("othermod:stoic", McaHandles.extractPersonalityName(
                new ModernPersonality(ResourceLocation.fromNamespaceAndPath("othermod", "stoic"))));
        assertEquals("upbeat", McaHandles.extractPersonalityName("mca:UPBEAT"));
        assertEquals(null, McaHandles.extractPersonalityName(null));
    }

    @Test
    @DisplayName("PersonalityCondition codec accepts all MCA 7.7.6 & 7.8.5 IDs, aliases, and custom namespaced IDs while rejecting invalid bare names")
    void personalityCodecAndAliasMatching() {
        List<String> valid = List.of(
                "crabby", "introverted", "relaxed", "upbeat", "anxious", "extroverted",
                "playful", "peaceful", "mca:crabby", "grumpy", "shy", "lazy", "witty",
                "othermod:stoic");
        JsonObject obj = new JsonObject();
        var arr = new com.google.gson.JsonArray();
        valid.forEach(arr::add);
        obj.add("personalities", arr);

        var decoded = PersonalityCondition.CODEC.codec().parse(JsonOps.INSTANCE, obj);
        assertTrue(decoded.result().isPresent(), "valid personalities must decode: " + decoded.error());

        PersonalityCondition legacyAliases = new PersonalityCondition(List.of("grumpy", "shy", "lazy", "witty"));
        assertTrue(legacyAliases.matchesPersonality("crabby"));
        assertTrue(legacyAliases.matchesPersonality("mca:crabby"));
        assertTrue(legacyAliases.matchesPersonality("introverted"));
        assertTrue(legacyAliases.matchesPersonality("relaxed"));
        assertTrue(legacyAliases.matchesPersonality("upbeat"));
        assertFalse(legacyAliases.matchesPersonality("athletic"));

        PersonalityCondition modernIds = new PersonalityCondition(List.of("crabby", "introverted", "relaxed", "upbeat"));
        assertTrue(modernIds.matchesPersonality("grumpy"));
        assertTrue(modernIds.matchesPersonality("shy"));
        assertTrue(modernIds.matchesPersonality("lazy"));
        assertTrue(modernIds.matchesPersonality("witty"));

        assertEquals("crabby", McaConditionCodecs.normalizePersonality("mca:grumpy"));
        assertEquals("othermod:stoic", McaConditionCodecs.normalizePersonality("othermod:stoic"));

        JsonObject invalid = JsonParser.parseString("{\"personalities\":[\"chaotic\"]}").getAsJsonObject();
        assertTrue(PersonalityCondition.CODEC.codec().parse(JsonOps.INSTANCE, invalid).result().isEmpty(),
                "unknown bare personality must still be rejected");
    }

    @Test
    @DisplayName("every bundled dialogue file covers all 14 MCA 7.8.5 and 16 MCA 7.7.6 built-in personalities")
    void bundledDialogueCoversCurrentMcaPersonalities() throws Exception {
        Path dialogueDir = TestPaths.of("src/main/resources/data/mcaquests/mcaquests/dialogue");
        Set<String> allModern = new HashSet<>(MCA_7_8_5_BUILTINS);
        allModern.addAll(MCA_7_7_6_ONLY);

        for (String fileName : List.of("greeting.json", "cooldown.json", "no_quests.json", "locked.json")) {
            JsonObject root = JsonParser.parseString(Files.readString(dialogueDir.resolve(fileName))).getAsJsonObject();
            Set<String> covered = new HashSet<>();
            for (JsonElement entry : root.getAsJsonArray("lines")) {
                JsonObject obj = entry.getAsJsonObject();
                if (!obj.has("when") || !obj.get("when").isJsonObject()) {
                    continue;
                }
                JsonObject when = obj.getAsJsonObject("when");
                if (!when.has("personalities")) {
                    continue;
                }
                for (JsonElement p : when.getAsJsonArray("personalities")) {
                    covered.add(McaConditionCodecs.normalizePersonality(p.getAsString()));
                }
            }
            for (String expected : allModern) {
                assertTrue(covered.contains(McaConditionCodecs.normalizePersonality(expected)),
                        fileName + " missing voice pool coverage for MCA personality '" + expected + "'");
            }
        }
    }
}
