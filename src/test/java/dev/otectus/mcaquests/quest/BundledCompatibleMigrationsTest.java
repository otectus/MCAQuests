package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Torch the Dark accepts wall torches (1.8.1): the content names a narrow tag, and a copy a player was
 * already holding continues under it with every counted torch, instead of pausing as "definition changed".
 */
class BundledCompatibleMigrationsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final String BUNDLED = "mod/mcaquests";
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");

    @AfterEach
    void clearCatalogue() {
        QuestRegistry.replaceAllForTest(Map.of(), Map.of());
    }

    private static void install(String source, QuestDefinition def) {
        Map<ResourceLocation, QuestDefinition> loaded = new LinkedHashMap<>();
        loaded.put(def.id(), def);
        QuestRegistry.replaceAllForTest(loaded, Map.of(def.id(), source));
    }

    private static ActiveQuest heldWith(QuestDefinition def, List<String> fingerprints) {
        ActiveQuest active = ActiveQuest.create(def.id(), UUID.randomUUID(), Component.literal("Garrick"),
                ResourceLocation.fromNamespaceAndPath("mca", "guard"), OVERWORLD, 0L, fingerprints.size(), null);
        active.setObjectiveFingerprints(fingerprints);
        return active;
    }

    private static BundledCompatibleMigrations.Entry torch() {
        return BundledCompatibleMigrations.entries(ResourceLocation.fromNamespaceAndPath("mcaquests", "guard_torch_the_dark")).get(0);
    }

    @Test
    @DisplayName("the shipped quest names the ordinary-torch tag, and the tag is exactly the two torch blocks")
    void contentUsesTheNarrowTag() throws Exception {
        QuestDefinition def = BundledQuests.load("guard/torch_the_dark.json");
        BuildNearLocationObjective torches = (BuildNearLocationObjective) def.objectives().get(0);
        assertEquals("mcaquests:ordinary_torches", torches.block().tag().orElseThrow().location().toString());
        assertTrue(torches.block().block().isEmpty());
        String tag = Files.readString(dev.otectus.mcaquests.support.TestPaths.of("src/main/resources/data/mcaquests/tags/block/ordinary_torches.json"));
        assertTrue(tag.contains("\"minecraft:torch\"") && tag.contains("\"minecraft:wall_torch\""));
        assertFalse(tag.contains("soul") || tag.contains("redstone"), "soul and redstone torches are not ordinary");
        assertEquals(BundledObjectiveMigrations.fingerprint(torch().after()),
                java.util.Optional.of(QuestDrift.fingerprints(def).get(0)),
                "the reviewed 1.8.1 objective is the one the file ships");
    }

    @Test
    @DisplayName("a held copy accepted with the old selector keeps its count and positions and is not paused")
    void heldCopyContinues() {
        QuestDefinition def = BundledQuests.load("guard/torch_the_dark.json");
        install(BUNDLED, def);
        String before = BundledObjectiveMigrations.fingerprint(torch().before()).orElseThrow();
        assertNotEquals(before, QuestDrift.fingerprints(def).get(0), "the old and new objectives differ");
        ActiveQuest held = heldWith(def, List.of(before));
        ObjectiveProgress progress = held.progress(0);
        progress.setCount(5);
        progress.addVisited(OVERWORLD, new BlockPos(1, 70, 1));

        QuestDefinition resolved = held.resolve(def);

        assertTrue(held.hasContentMigration(BundledCompatibleMigrations.ORDINARY_TORCHES_1_8_1));
        assertFalse(QuestDrift.drifted(held, resolved));
        assertEquals(5, held.progress(0).count(), "every counted torch is kept");
        assertTrue(held.progress(0).hasVisited(OVERWORLD, new BlockPos(1, 70, 1)));
        ActiveQuest restarted = ActiveQuest.load(held.save());
        restarted.resolve(def);
        assertEquals(5, restarted.progress(0).count(), "a restart applies nothing twice");
        assertEquals(held.objectiveFingerprints(), restarted.objectiveFingerprints());
    }

    @Test
    @DisplayName("a datapack's own torch quest under the same id keeps the drift pause")
    void overrideIsLeftAlone() {
        QuestDefinition def = BundledQuests.load("guard/torch_the_dark.json");
        install("file/my_pack.zip", def);
        ActiveQuest held = heldWith(def, List.of(BundledObjectiveMigrations.fingerprint(torch().before()).orElseThrow()));
        held.resolve(def);
        assertFalse(held.hasContentMigration(BundledCompatibleMigrations.ORDINARY_TORCHES_1_8_1));
        assertTrue(QuestDrift.drifted(held, def));
    }

    @Test
    @DisplayName("a copy whose objective is neither the old nor the new one keeps the drift pause")
    void unknownShapeIsLeftAlone() {
        QuestDefinition def = BundledQuests.load("guard/torch_the_dark.json");
        install(BUNDLED, def);
        ActiveQuest held = heldWith(def, List.of("0123456789abcdef"));
        assertEquals(BundledCompatibleMigrations.Result.UNRECOGNIZED, BundledCompatibleMigrations.reconcile(held, def));
        assertTrue(QuestDrift.drifted(held, def));
    }

    @Test
    @DisplayName("a copy accepted under 1.8.1 needs nothing")
    void currentCopyIsCurrent() {
        QuestDefinition def = BundledQuests.load("guard/torch_the_dark.json");
        install(BUNDLED, def);
        ActiveQuest held = heldWith(def, QuestDrift.fingerprints(def));
        assertEquals(BundledCompatibleMigrations.Result.CURRENT, BundledCompatibleMigrations.reconcile(held, def));
    }
}
