package dev.otectus.mcaquests.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueRegistry;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.narrative.graph.BranchTransition;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategoryRegistry;
import dev.otectus.mcaquests.network.QuestWireLimits;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies atomic 5-loader narrative batch publication, lenient graph/archetype quarantine,
 * strict-mode full rollback, 128 UTF-16 identifier bounds, zero-objective bounds, iterative deep-graph
 * DFS, and deterministic pack-grouped validation reporting (MED-09, MED-10, HV-04 / T3.1).
 */
class NarrativePublicationTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    @AfterEach
    void resetRegistries() {
        McaQuestsConfig.COMMON.strictJsonValidation.set(false);
        QuestRegistry.replaceAll(Map.of(), List.of(), List.of());
        CircumstanceTypeRegistry.replaceAll(Map.of());
        ProfessionCategoryRegistry.setCategories(Map.of());
        StoryArchetypeRegistry.replaceAll(Map.of());
        NarrativeDialogueRegistry.setTemplates(Map.of());
        NarrativeValidationResult.recordLastResult(NarrativeValidationResult.EMPTY);
    }

    private static JsonElement validQuestJson(String id) {
        return JsonParser.parseString("{"
                + "\"id\":\"" + id + "\","
                + "\"giver\":{},"
                + "\"dialogue\":{},"
                + "\"objectives\":[{\"type\":\"mcaquests:craft_item\",\"item\":\"minecraft:bread\",\"count\":1}]"
                + "}");
    }

    private static JsonElement brokenGraphQuestJson(String id) {
        return JsonParser.parseString("{"
                + "\"id\":\"" + id + "\","
                + "\"giver\":{},"
                + "\"dialogue\":{},"
                + "\"objectives\":[],"
                + "\"narrative\":{\"graph\":{"
                + "\"entry\":\"start\","
                + "\"nodes\":[{\"id\":\"start\",\"objective_indices\":[0],\"transitions\":[{\"target\":\"missing_end\"}]}]"
                + "}}}");
    }

    private static JsonElement archetypeJson(String id, String questId) {
        return JsonParser.parseString("{"
                + "\"id\":\"" + id + "\","
                + "\"opportunities\":[{\"approach\":\"help\",\"quest\":\"" + questId + "\"}]"
                + "}");
    }

    @Test
    @DisplayName("lenient reload quarantines broken narrative quests and drops dependent archetypes without consulting old live quests (MED-09)")
    void lenientReloadQuarantinesBrokenGraphAndDependentArchetype() {
        ResourceLocation oldLiveId = new ResourceLocation("test", "old_live");
        ResourceLocation goodId = new ResourceLocation("test", "good_quest");
        ResourceLocation brokenId = new ResourceLocation("test", "broken_graph");
        ResourceLocation goodArch = new ResourceLocation("test", "good_arch");
        ResourceLocation badArch = new ResourceLocation("test", "bad_arch");
        ResourceLocation staleArch = new ResourceLocation("test", "stale_arch");

        // Pre-seed old live registry to prove batch NEVER validates staged archetypes against old live quests.
        new QuestDataLoader().apply(Map.of(oldLiveId, validQuestJson("test:old_live")), null, null);
        assertTrue(QuestRegistry.contains(oldLiveId));

        NarrativeReloadBatch batch = new NarrativeReloadBatch();
        Map<ResourceLocation, JsonElement> quests = new LinkedHashMap<>();
        quests.put(goodId, validQuestJson("test:good_quest"));
        quests.put(brokenId, brokenGraphQuestJson("test:broken_graph"));

        Map<ResourceLocation, JsonElement> archs = new LinkedHashMap<>();
        archs.put(goodArch, archetypeJson("test:good_arch", "test:good_quest"));
        archs.put(badArch, archetypeJson("test:bad_arch", "test:broken_graph"));
        archs.put(staleArch, archetypeJson("test:stale_arch", "test:old_live"));

        new QuestDataLoader(batch).apply(quests, null, null);
        new CircumstanceTypeLoader(batch).apply(Map.of(), null, null);
        new ProfessionCategoryLoader(batch).apply(Map.of(), null, null);
        new StoryArchetypeLoader(batch).apply(archs, null, null);
        new NarrativeDialogueLoader(batch).apply(Map.of(), null, null);

        assertTrue(QuestRegistry.contains(goodId), "valid quest publishes");
        assertFalse(QuestRegistry.contains(brokenId), "broken narrative quest must not publish in lenient mode");
        assertTrue(QuestRegistry.isQuarantined(brokenId), "broken narrative quest is quarantined");
        assertFalse(QuestRegistry.contains(oldLiveId), "old live quest replaced");

        assertTrue(StoryArchetypeRegistry.get(goodArch).isPresent(), "valid archetype survives");
        assertTrue(StoryArchetypeRegistry.get(badArch).isEmpty(),
                "archetype referencing quarantined quest must be excluded");
        assertTrue(StoryArchetypeRegistry.get(staleArch).isEmpty(),
                "archetype referencing removed old-live quest must not validate against stale QuestRegistry");

        NarrativeValidationResult report = NarrativeValidationResult.lastResult();
        assertTrue(report.hasErrors());
        assertEquals(1, report.loadedQuests());
        assertEquals(1, report.loadedArchetypes());
        assertFalse(report.formatSummaryLines(0).isEmpty());
    }

    @Test
    @DisplayName("strict batch reload leaves all 5 previous registries untouched on error, and immediate fixed reload succeeds (MED-09)")
    void strictReloadRollsBackAllFiveRegistriesAndRecoversOnNextReload() {
        ResourceLocation goodId = new ResourceLocation("test", "stable_quest");
        ResourceLocation goodArch = new ResourceLocation("test", "stable_arch");
        NarrativeReloadBatch initial = new NarrativeReloadBatch();
        new QuestDataLoader(initial).apply(Map.of(goodId, validQuestJson("test:stable_quest")), null, null);
        new CircumstanceTypeLoader(initial).apply(Map.of(), null, null);
        new ProfessionCategoryLoader(initial).apply(Map.of(), null, null);
        new StoryArchetypeLoader(initial).apply(Map.of(goodArch, archetypeJson("test:stable_arch", "test:stable_quest")), null, null);
        new NarrativeDialogueLoader(initial).apply(Map.of(), null, null);

        int genBefore = QuestRegistry.generation();
        int archGenBefore = StoryArchetypeRegistry.generation();

        McaQuestsConfig.COMMON.strictJsonValidation.set(true);
        NarrativeReloadBatch failing = new NarrativeReloadBatch();
        new QuestDataLoader(failing).apply(Map.of(goodId, brokenGraphQuestJson("test:stable_quest")), null, null);
        new CircumstanceTypeLoader(failing).apply(Map.of(), null, null);
        new ProfessionCategoryLoader(failing).apply(Map.of(), null, null);
        new StoryArchetypeLoader(failing).apply(Map.of(goodArch, archetypeJson("test:stable_arch", "test:stable_quest")), null, null);
        assertThrows(QuestValidationException.class,
                () -> new NarrativeDialogueLoader(failing).apply(Map.of(), null, null));

        assertEquals(genBefore, QuestRegistry.generation(), "strict failure must not bump quest generation");
        assertEquals(archGenBefore, StoryArchetypeRegistry.generation(), "strict failure must not swap archetypes");
        assertTrue(QuestRegistry.contains(goodId));
        assertTrue(StoryArchetypeRegistry.get(goodArch).isPresent());

        // Immediate successful reload after failure works cleanly.
        ResourceLocation fixedId = new ResourceLocation("test", "fixed_quest");
        NarrativeReloadBatch fixed = new NarrativeReloadBatch();
        new QuestDataLoader(fixed).apply(Map.of(fixedId, validQuestJson("test:fixed_quest")), null, null);
        new CircumstanceTypeLoader(fixed).apply(Map.of(), null, null);
        new ProfessionCategoryLoader(fixed).apply(Map.of(), null, null);
        new StoryArchetypeLoader(fixed).apply(Map.of(goodArch, archetypeJson("test:stable_arch", "test:fixed_quest")), null, null);
        new NarrativeDialogueLoader(fixed).apply(Map.of(), null, null);

        assertTrue(QuestRegistry.contains(fixedId));
        assertFalse(QuestRegistry.contains(goodId));
        assertFalse(NarrativeValidationResult.lastResult().hasErrors());
    }

    @Test
    @DisplayName("graph IDs obey 128 UTF-16 code unit limit including multi-byte BMP and emoji surrogate pairs (MED-10)")
    void boundedUnicodeIdentifiersAndWireSafety() {
        String maxBmp = "\u4e2d".repeat(128); // 128 UTF-16 code units, 384 UTF-8 bytes
        String overBmp = "\u4e2d".repeat(129);
        String maxEmoji = "\uD83D\uDD25".repeat(64); // 64 emoji = 128 UTF-16 code units, 256 UTF-8 bytes
        String overEmoji = "\uD83D\uDD25".repeat(65); // 130 UTF-16 code units

        assertEquals(128, maxBmp.length());
        assertEquals(128, maxEmoji.length());
        assertTrue(QuestWireLimits.isValidRequiredId(maxBmp, QuestWireLimits.MAX_NODE_ID_CHARS));
        assertTrue(QuestWireLimits.isValidRequiredId(maxEmoji, QuestWireLimits.MAX_CHOICE_ID_CHARS));
        assertFalse(QuestWireLimits.isValidRequiredId(overBmp, QuestWireLimits.MAX_NODE_ID_CHARS));
        assertFalse(QuestWireLimits.isValidRequiredId(overEmoji, QuestWireLimits.MAX_CHOICE_ID_CHARS));

        // Verify wire round-trip at the exact 128 UTF-16 boundary without throwing.
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeUtf(maxBmp, QuestWireLimits.MAX_NODE_ID_CHARS);
        buf.writeUtf(maxEmoji, QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertEquals(maxBmp, buf.readUtf(QuestWireLimits.MAX_NODE_ID_CHARS));
        assertEquals(maxEmoji, buf.readUtf(QuestWireLimits.MAX_CHOICE_ID_CHARS));
        buf.release();

        // Codec rejects 129-char node/choice IDs.
        JsonElement tooLongNode = JsonParser.parseString("{\"id\":\"" + overBmp + "\"}");
        assertTrue(QuestGraphNode.CODEC.parse(JsonOps.INSTANCE, tooLongNode).error().isPresent());

        JsonElement okNode = JsonParser.parseString("{\"id\":\"" + maxBmp + "\"}");
        assertTrue(QuestGraphNode.CODEC.parse(JsonOps.INSTANCE, okNode).result().isPresent());

        // Validation catches oversize IDs, zero-objective out-of-range indices, and invalid enum names.
        QuestGraphNode badNode = new QuestGraphNode(
                overBmp, "t", "", "bogus_exec", "bogus_obj", -1, List.of(0),
                List.of(new NarrativeChoice(overEmoji, "l", "", Optional.empty(), Optional.empty(), "", "bogus_out", List.of())),
                List.of(new BranchTransition(overBmp, "bogus_trig", 0, -5L, Optional.empty(), "", List.of())),
                List.of(), "bogus_term", List.of());
        QuestGraphDefinition badGraph = new QuestGraphDefinition(overBmp, List.of(badNode), false);
        List<String> errs = badGraph.validate(0);
        assertTrue(errs.stream().anyMatch(e -> e.contains("128 UTF-16")));
        assertTrue(errs.stream().anyMatch(e -> e.contains("out-of-range objective index 0")));
        assertTrue(errs.stream().anyMatch(e -> e.contains("unsupported execution_mode")));
        assertTrue(errs.stream().anyMatch(e -> e.contains("unsupported objective_mode")));
        assertTrue(errs.stream().anyMatch(e -> e.contains("unsupported terminal_outcome")));
        assertTrue(errs.stream().anyMatch(e -> e.contains("unsupported trigger")));
    }

    @Test
    @DisplayName("iterative DFS validates a 2500-node deep graph without StackOverflowError and detects deep cycles")
    void iterativeDfsHandlesDeepGraphsSafely() {
        int depth = 2500;
        List<QuestGraphNode> chain = new ArrayList<>(depth);
        for (int i = 0; i < depth; i++) {
            String id = "n" + i;
            List<BranchTransition> transitions = i + 1 < depth
                    ? List.of(new BranchTransition("n" + (i + 1), "all_required_complete", 0, 0L,
                            Optional.empty(), "", List.of()))
                    : List.of();
            String terminal = (i + 1 == depth) ? "success" : "none";
            chain.add(new QuestGraphNode(id, "", "", "sequential", "all", 0, List.of(),
                    List.of(), transitions, List.of(), terminal, List.of()));
        }
        QuestGraphDefinition deepValid = new QuestGraphDefinition("n0", chain, false);
        assertEquals(List.of(), deepValid.validate(0));

        // Add a back-edge from the deepest node to n0 -> cycle detected cleanly without stack overflow.
        List<QuestGraphNode> cyclicNodes = new ArrayList<>(chain);
        cyclicNodes.set(depth - 1, new QuestGraphNode("n" + (depth - 1), "", "", "sequential", "all", 0, List.of(),
                List.of(),
                List.of(new BranchTransition("n0", "condition_met", 0, 0L, Optional.empty(), "", List.of())),
                List.of(), "none", List.of()));
        QuestGraphDefinition deepCyclic = new QuestGraphDefinition("n0", cyclicNodes, false);
        List<String> cyclicErrors = deepCyclic.validate(0);
        assertTrue(cyclicErrors.stream().anyMatch(e -> e.contains("cycle detected")));
    }
}
