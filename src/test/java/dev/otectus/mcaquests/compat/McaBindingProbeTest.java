package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.compat.mca.McaBinding;
import dev.otectus.mcaquests.compat.mca.McaGiftMixinPlugin;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Resolves {@link McaBinding#MANIFEST} and verifies MCA's mixin, GUI, and enum/registry contracts
 * against every probed MCA jar without linking a single MCA class into the test JVM (MQ-005 / MQ-013).
 */
class McaBindingProbeTest {

    private static final String JARS_PROPERTY = "mcaquests.probe.jars";

    @Test
    void manifestResolvesAgainstEveryProbedMcaJar() throws Exception {
        List<Path> jars = probeJars();
        Assumptions.assumeFalse(jars.isEmpty(),
                "No MCA jar to probe (" + JARS_PROPERTY + "); run via Gradle to exercise this.");

        for (Path jar : jars) {
            try (URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()},
                    McaBindingProbeTest.class.getClassLoader())) {
                McaBinding.Resolution resolution = McaBinding.resolveAgainst(loader);

                assertNotNull(resolution.root(),
                        "No candidate package root matched " + jar.getFileName() + ". If MCA has moved "
                                + "again, add the new root to McaBinding's CANDIDATE_ROOTS.");
                assertEquals(List.of(), resolution.unresolvedRequired(),
                        jar.getFileName() + " is missing member(s) the mod requires.");
                assertEquals(McaBinding.Status.BOUND, resolution.status(), jar.getFileName().toString());
                assertTrue(resolution.has(McaBinding.BUILDING_GET_SIZE)
                                || resolution.has(McaBinding.BUILDING_GET_FLOOR_FOOTPRINT_AREA)
                                || resolution.has(McaBinding.BUILDING_GET_FLOOR_CELLS),
                        jar.getFileName() + " has no readable Building size/footprint accessor");
                assertTrue(resolution.has(McaBinding.GET_GENETICS),
                        jar.getFileName() + " is missing VillagerLike#getGenetics");
                assertTrue(resolution.has(McaBinding.GENETICS_GENDER),
                        jar.getFileName() + " is missing Genetics#getGender");

                verifySemanticTypeContracts(jar, loader, resolution);
                verifyMixinAndScreenContracts(jar, resolution.root());

                String fileName = jar.getFileName().toString();
                if (fileName.contains("7.7.6") || fileName.contains("tvZXYHit")) {
                    assertEquals(List.of(), resolution.unresolvedOptional(),
                            fileName + " should resolve cleanly with zero absent optional members");
                }

                System.out.println("[probe] " + jar.getFileName() + " -> " + resolution.root()
                        + (resolution.unresolvedOptional().isEmpty() ? ""
                                : " (optional absent, fallbacks apply: " + resolution.unresolvedOptional() + ")"));
            }
        }
    }

    private static void verifySemanticTypeContracts(Path jarPath, ClassLoader loader,
                                                    McaBinding.Resolution resolution) throws Exception {
        Class<?> personalityClass = resolution.cls(McaBinding.PERSONALITY_CLASS);
        assertNotNull(personalityClass, jarPath.getFileName() + " missing Personality class");
        assertTrue(personalityClass.isEnum() || resolution.has(McaBinding.PERSONALITY_GET_ID),
                jarPath.getFileName() + " Personality is neither an Enum nor exposes getId()");

        Class<?> moveState = resolution.cls(McaBinding.MOVE_STATE_CLASS);
        assertNotNull(moveState, jarPath.getFileName() + " missing MoveState class");
        assertTrue(moveState.isEnum(), jarPath.getFileName() + " MoveState is no longer an Enum");

        String root = resolution.root();
        assertTrue(Class.forName(root + "entity.ai.relationship.AgeState", false, loader).isEnum(),
                jarPath.getFileName() + " AgeState is no longer an Enum");
        assertTrue(Class.forName(root + "entity.ai.relationship.Gender", false, loader).isEnum(),
                jarPath.getFileName() + " Gender is no longer an Enum");
        assertTrue(Class.forName(root + "entity.ai.relationship.RelationshipState", false, loader).isEnum(),
                jarPath.getFileName() + " RelationshipState is no longer an Enum");
    }

    private static void verifyMixinAndScreenContracts(Path jarPath, String dottedRoot) throws Exception {
        String internalRoot = dottedRoot.replace('.', '/');
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            ClassNode villagerHandler = readClass(jar, internalRoot + "entity/interaction/VillagerCommandHandler.class");
            assertNotNull(McaGiftMixinPlugin.findHandle(villagerHandler),
                    jarPath.getFileName() + " VillagerCommandHandler.handle signature changed");

            ClassNode entityHandler = readClass(jar, internalRoot + "entity/interaction/EntityCommandHandler.class");
            assertNotNull(McaGiftMixinPlugin.findInteractAt(entityHandler),
                    jarPath.getFileName() + " EntityCommandHandler.interactAt signature changed");

            ClassNode interactScreen = readClass(jar, internalRoot + "client/gui/InteractScreen.class");
            assertTrue(interactScreen.fields.stream().anyMatch(f -> "villager".equals(f.name)),
                    jarPath.getFileName() + " InteractScreen.villager field missing");

            JarEntry mainGui = jar.getJarEntry("assets/mca/api/gui/main.json");
            assertNotNull(mainGui, jarPath.getFileName() + " missing assets/mca/api/gui/main.json");
            try (InputStream in = jar.getInputStream(mainGui)) {
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(json.contains("gui.button.interact"),
                        jarPath.getFileName() + " assets/mca/api/gui/main.json missing gui.button.interact");
            }
        }
    }

    private static ClassNode readClass(JarFile jar, String entryName) throws Exception {
        JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing " + entryName + " in " + jar.getName());
        ClassNode node = new ClassNode();
        try (InputStream in = jar.getInputStream(entry)) {
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    @Test
    void resolutionWithoutMcaIsAbsentAndDoesNotThrow() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            McaBinding.Resolution resolution = McaBinding.resolveAgainst(empty);

            assertEquals(McaBinding.Status.ABSENT, resolution.status());
            assertEquals(null, resolution.root());
            assertTrue(resolution.unresolvedRequired().isEmpty(),
                    "An absent MCA is not a partial binding; nothing should be reported as a required miss.");
            assertNotNull(resolution.handle(McaBinding.GET_VILLAGER_BRAIN));
            assertEquals(null, resolution.cls(McaBinding.VILLAGER_CLASS));
        }
    }

    private static List<Path> probeJars() {
        List<Path> jars = new ArrayList<>();
        for (String entry : System.getProperty(JARS_PROPERTY, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path path = Paths.get(entry.trim());
                if (Files.isRegularFile(path)) {
                    jars.add(path);
                }
            }
        }
        return jars;
    }
}
