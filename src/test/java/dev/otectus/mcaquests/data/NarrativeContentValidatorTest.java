package dev.otectus.mcaquests.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.graph.BranchTransition;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategory;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import dev.otectus.mcaquests.support.TestPaths;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeContentValidatorTest {

    private static final Path DATA = TestPaths.of("src", "main", "resources", "data", "mcaquests", "mcaquests");

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    @Test
    @DisplayName("all bundled 2.0.0 circumstances, professions, archetypes and dialogues parse and validate with zero errors")
    void bundledEmergentContentValidates() throws Exception {
        Map<ResourceLocation, QuestDefinition> quests = loadDir("quests", QuestDefinition.CODEC, QuestDefinition::id);
        Map<ResourceLocation, CircumstanceTypeDefinition> circs = loadDir("circumstances", CircumstanceTypeDefinition.CODEC, CircumstanceTypeDefinition::id);
        Map<ResourceLocation, ProfessionCategory> profs = loadDir("profession_categories", ProfessionCategory.CODEC, ProfessionCategory::id);
        Map<ResourceLocation, StoryArchetypeDefinition> archs = loadDir("story_archetypes", StoryArchetypeDefinition.CODEC, StoryArchetypeDefinition::id);
        Map<ResourceLocation, DialogueTemplateDefinition> dlgs = loadDir("narrative_dialogue", DialogueTemplateDefinition.CODEC, DialogueTemplateDefinition::id);

        assertEquals(24, circs.size());
        assertEquals(16, profs.size());
        assertEquals(24, archs.size());
        assertEquals(6, dlgs.size());

        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        NarrativeContentValidator.validateCircumstanceTypes(circs, errors, warnings);
        NarrativeContentValidator.validateArchetypes(archs, circs, quests, errors, warnings);
        NarrativeContentValidator.validateDialogues(dlgs, errors, warnings);
        NarrativeContentValidator.validateQuests(quests, errors, warnings);

        assertEquals(List.of(), errors, "Bundled 2.0.0 content produced validator errors: " + errors);
        assertEquals(List.of(), warnings, "Bundled 2.0.0 content produced validator warnings: " + warnings);
    }

    @Test
    @DisplayName("graph cycle detection and missing target node validation reject invalid graphs")
    void cycleAndMissingNodeDetected() {
        var n1 = new QuestGraphNode("a", "k.a", "", "sequential", "all", 0, List.of(),
                List.of(),
                List.of(new BranchTransition("b", "all_required_complete", 0, 0L, Optional.empty(), "", List.of())),
                List.of(), "none", List.of());
        var n2 = new QuestGraphNode("b", "k.b", "", "sequential", "all", 0, List.of(),
                List.of(new NarrativeChoice("loop", "k.loop", "", Optional.empty(), Optional.empty(), "a", "none", List.of())),
                List.of(), List.of(), "none", List.of());
        var cyclic = new QuestGraphDefinition("a", List.of(n1, n2), false);

        List<String> cyclicErrors = cyclic.validate(1);
        assertFalse(cyclicErrors.isEmpty(), "Expected cycle validation error");
        assertTrue(cyclicErrors.stream().anyMatch(s -> s.contains("cycle")));

        var missing = new QuestGraphNode("only", "k.only", "", "sequential", "all", 0, List.of(),
                List.of(),
                List.of(new BranchTransition("nonexistent", "condition_met", 0, 0L, Optional.empty(), "", List.of())),
                List.of(), "success", List.of());
        var broken = new QuestGraphDefinition("only", List.of(missing), false);
        assertTrue(broken.validate(1).stream().anyMatch(s -> s.contains("nonexistent")));
    }

    private static <T> Map<ResourceLocation, T> loadDir(String folder, Codec<T> codec,
                                                        java.util.function.Function<T, ResourceLocation> idFn) throws Exception {
        Map<ResourceLocation, T> map = new LinkedHashMap<>();
        Path dir = DATA.resolve(folder);
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> files = walk.filter(p -> p.toString().endsWith(".json")).sorted().toList();
            for (Path f : files) {
                JsonElement el = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
                DataResult<T> res = codec.parse(JsonOps.INSTANCE, el);
                assertTrue(res.result().isPresent(), "Failed decoding " + f + ": " + res.error().map(DataResult.Error::message).orElse(""));
                T val = res.result().get();
                map.put(idFn.apply(val), val);
            }
        }
        return map;
    }
}
