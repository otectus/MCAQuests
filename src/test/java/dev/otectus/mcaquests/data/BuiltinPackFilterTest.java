package dev.otectus.mcaquests.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code enableDefaultQuestPack} against real packs carrying the pack ids a production Forge 1.20.1 server
 * really reports (1.8.0).
 *
 * <p>Until 1.8.0 the filter looked for a {@code mod:mcaquests} pack id. Forge names a mod's resources after
 * the jar file instead ({@code ResourcePackLoader.createPackForMod}), so nothing was ever recognised as
 * built-in and the switch dropped nothing. The packs here are built the way production builds them: Forge's
 * {@code PathPackResources} named after the jar for the mod, the same class with an {@code mcaquests/<id>}
 * id for an embedded compat pack ({@code CompatPackFinder}), and a vanilla one named after the file for a
 * world datapack, stacked bottom to top in the order the pack repository puts them.
 */
class BuiltinPackFilterTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static final String DIRECTORY = "mcaquests/quests";
    /** The id a production server gave this mod's resources (runtime row `TURNIN-SOURCE`). */
    private static final String OWN_JAR = "mcaquests-1.8.0.jar";

    private static final ResourceLocation ALPHA = new ResourceLocation("mcaquests", "alpha");
    private static final ResourceLocation BETA = new ResourceLocation("mcaquests", "beta");
    private static final ResourceLocation GAMMA = new ResourceLocation("mcaquests", "compat/capitals/gamma");
    private static final ResourceLocation EXTERNAL_CONTRACT = new ResourceLocation("mcaquests", "external/contract");
    private static final ResourceLocation DELTA = new ResourceLocation("mcaquests", "delta");
    private static final ResourceLocation RT_ONE = new ResourceLocation("mcaqrt", "rt_one");
    private static final ResourceLocation RT_TWO = new ResourceLocation("mcaqrt", "rt_two");
    private static final ResourceLocation GHOST = new ResourceLocation("mcaquests", "ghost");

    @TempDir
    Path root;

    @Test
    @DisplayName("with the switch off, this mod's jar and compat packs are skipped and everything else is kept")
    void bundledContentIsSkipped() throws IOException {
        try (MultiPackResourceManager manager = stack()) {
            assertEquals(BuiltinPack.Origin.BUNDLED, origin(manager, ALPHA, OWN_JAR), "only in the jar");
            assertEquals(BuiltinPack.Origin.OVERRIDE, origin(manager, BETA, OWN_JAR),
                    "in the jar, and a datapack's own version won the merge");
            assertEquals(BuiltinPack.Origin.BUNDLED, origin(manager, GAMMA, OWN_JAR), "an embedded compat pack");
            assertEquals(BuiltinPack.Origin.OTHER, origin(manager, DELTA, OWN_JAR), "a datapack's own file");
            assertEquals(BuiltinPack.Origin.OTHER, origin(manager, RT_ONE, OWN_JAR), "another mod's jar");
            assertEquals(BuiltinPack.Origin.OTHER, origin(manager, RT_TWO, OWN_JAR),
                    "a mod whose id merely contains mcaquests (the old test matched it)");
            assertEquals(BuiltinPack.Origin.OTHER, origin(manager, GHOST, OWN_JAR), "no file anywhere: cannot tell");

            Map<ResourceLocation, String> kept = BuiltinPack.dropBundled(files(), manager, DIRECTORY, OWN_JAR);
            assertEquals(List.of(BETA, DELTA, RT_ONE, RT_TWO, GHOST), List.copyOf(kept.keySet()));
        }
    }

    @Test
    @DisplayName("a jar name the mod list cannot give is not guessed: the jar's files are kept")
    void unknownJarNameKeepsTheJar() throws IOException {
        try (MultiPackResourceManager manager = stack()) {
            assertEquals(BuiltinPack.Origin.OTHER, origin(manager, ALPHA, null));
            assertEquals(BuiltinPack.Origin.BUNDLED, origin(manager, GAMMA, null),
                    "a compat pack is named after this mod and needs no lookup");
        }
    }

    @Test
    @DisplayName("with the switch on, nothing is dropped and the map is handed back as it was")
    void switchOnIsANoOp() {
        Map<ResourceLocation, String> files = files();
        assertSame(files, BuiltinPack.filter(files, null, DIRECTORY));
    }

    @Test
    @DisplayName("without a resource manager nothing can be attributed, so nothing is dropped")
    void noManagerKeepsEverything() {
        assertEquals(files(), BuiltinPack.dropBundled(files(), null, DIRECTORY, OWN_JAR));
    }

    /**
     * The quest loader itself, switch off, over the real pack stack: what the switch skipped is recorded by file
     * id and by the id the file declares, so a copy a player holds can say why it is paused, and the rest loads.
     * A unit test has no mod list to name the jar, so the jar's own files are kept here (see above); the compat
     * pack is what this exercises.
     */
    @Test
    @DisplayName("the quest loader records what the switch skipped and loads everything else")
    void loaderRecordsWhatTheSwitchSkipped() throws IOException {
        McaQuestsConfig.COMMON.enableDefaultQuestPack.set(false);
        try (MultiPackResourceManager manager = stack()) {
            Map<ResourceLocation, JsonElement> files = new LinkedHashMap<>();
            files.put(GAMMA, quest("mcaquests:capitals_gamma"));
            files.put(EXTERNAL_CONTRACT, quest("mcaquests:external/contract"));
            files.put(BETA, quest("mcaquests:beta"));
            files.put(DELTA, quest("mcaquests:delta"));
            new QuestDataLoader().apply(files, manager, null);

            assertTrue(QuestRegistry.isSwitchedOff(GAMMA), "skipped, by file id");
            assertTrue(QuestRegistry.isSwitchedOff(new ResourceLocation("mcaquests", "capitals_gamma")), "and by declared id");
            assertFalse(QuestRegistry.contains(new ResourceLocation("mcaquests", "capitals_gamma")));
            assertTrue(QuestRegistry.contains(EXTERNAL_CONTRACT),
                    "external contract placeholder must survive enableDefaultQuestPack=false");
            assertFalse(QuestRegistry.isSwitchedOff(EXTERNAL_CONTRACT));
            assertTrue(QuestRegistry.contains(BETA), "the datapack's override is kept and loaded");
            assertFalse(QuestRegistry.isSwitchedOff(BETA));
            assertTrue(QuestRegistry.contains(DELTA), "the datapack's own quest is kept and loaded");
            assertFalse(QuestRegistry.isSwitchedOff(DELTA));
        } finally {
            McaQuestsConfig.COMMON.enableDefaultQuestPack.set(true);
            QuestRegistry.replaceAllForTest(Map.of(), Map.of());
        }
    }

    private static JsonElement quest(String id) {
        return JsonParser.parseString("{\"id\":\"" + id + "\",\"giver\":{},\"dialogue\":{}}");
    }

    private static BuiltinPack.Origin origin(MultiPackResourceManager manager, ResourceLocation id, String jar) {
        return BuiltinPack.origin(manager, DIRECTORY, id, jar);
    }

    private static Map<ResourceLocation, String> files() {
        Map<ResourceLocation, String> files = new LinkedHashMap<>();
        for (ResourceLocation id : List.of(ALPHA, BETA, GAMMA, DELTA, RT_ONE, RT_TWO, GHOST)) {
            files.put(id, id.toString());
        }
        return files;
    }

    /** Bottom to top, as the pack repository orders them: compat packs, mods, then world datapacks. */
    private MultiPackResourceManager stack() throws IOException {
        PackResources compat = new net.minecraftforge.resource.PathPackResources("mcaquests/capitals_court", true,
                pack("compat", "mcaquests/mcaquests/quests/compat/capitals/gamma.json"));
        PackResources jar = new net.minecraftforge.resource.PathPackResources(OWN_JAR, true,
                pack("jar", "mcaquests/mcaquests/quests/alpha.json",
                        "mcaquests/mcaquests/quests/beta.json",
                        "mcaquests/mcaquests/quests/external/contract.json"));
        PackResources otherMod = new net.minecraftforge.resource.PathPackResources(
                "mcaquests-reliability-runtime-test-1.jar", true, pack("other", "mcaqrt/mcaquests/quests/rt_one.json"));
        PackResources oldStyle = new net.minecraft.server.packs.PathPackResources("mod:mcaquests_rt",
                pack("old", "mcaqrt/mcaquests/quests/rt_two.json"), true);
        PackResources datapack = new net.minecraft.server.packs.PathPackResources("file/my_village_quests.zip",
                pack("datapack", "mcaquests/mcaquests/quests/beta.json", "mcaquests/mcaquests/quests/delta.json"), false);
        return new MultiPackResourceManager(PackType.SERVER_DATA, List.of(compat, jar, otherMod, oldStyle, datapack));
    }

    private Path pack(String name, String... files) throws IOException {
        Path dir = root.resolve(name);
        Files.createDirectories(dir.resolve("data"));
        for (String file : files) {
            Path target = dir.resolve("data").resolve(file);
            Files.createDirectories(target.getParent());
            Files.writeString(target, "{}", StandardCharsets.UTF_8);
        }
        return dir;
    }

    @Test
    @DisplayName("bundled external/contract.json pins turn_in mode original_giver and survives dropBundled")
    void externalContractSentinelPreserved() throws Exception {
        String raw = Files.readString(Path.of("src/main/resources/data/mcaquests/mcaquests/quests/external/contract.json"),
                StandardCharsets.UTF_8);
        var def = dev.otectus.mcaquests.quest.QuestDefinition.CODEC
                .parse(com.mojang.serialization.JsonOps.INSTANCE, JsonParser.parseString(raw))
                .getOrThrow(false, msg -> { throw new AssertionError(msg); });
        assertEquals(dev.otectus.mcaquests.quest.TurnInMode.ORIGINAL_GIVER, def.turnIn().mode());

        try (MultiPackResourceManager manager = stack()) {
            Map<ResourceLocation, String> input = new LinkedHashMap<>();
            input.put(ALPHA, "bundled");
            input.put(EXTERNAL_CONTRACT, "sentinel");
            Map<ResourceLocation, String> kept = BuiltinPack.dropBundled(input, manager, DIRECTORY, OWN_JAR);
            assertFalse(kept.containsKey(ALPHA));
            assertTrue(kept.containsKey(EXTERNAL_CONTRACT));
        }
    }
}
