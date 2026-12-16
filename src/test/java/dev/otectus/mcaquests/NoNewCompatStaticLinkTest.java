package dev.otectus.mcaquests;

import dev.otectus.mcaquests.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures all 2.0.0 optional companion integrations (MobCompat, Runic*, RPGLore, Immersive*)
 * remain strictly reflection- and tag/component-isolated with zero static bytecode linkage.
 */
class NoNewCompatStaticLinkTest {

    @Test
    void productionClassesContainNoNewCompanionStaticLinks() throws Exception {
        Path root = TestPaths.of("build", "classes", "java", "main");
        List<byte[]> needles = List.of(
                "dev/otectus/mcamobcompat/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/runicskills/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/runicclasses/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/runic_races/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/runic_gods/".getBytes(StandardCharsets.UTF_8),
                "com/rpglore/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_smithing/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_tanning/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_jewelry/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_enchantment/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_brewing/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersive_wool/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersivesmithing/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersivetanning/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersivejewelry/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersiveenchantment/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersivebrewing/".getBytes(StandardCharsets.UTF_8),
                "com/otectus/immersivewool/".getBytes(StandardCharsets.UTF_8),
                "dev/otectus/mcaconversations/".getBytes(StandardCharsets.UTF_8),
                "com/hollingsworth/arsnouveau/".getBytes(StandardCharsets.UTF_8),
                "io/redspace/ironsspellbooks/".getBytes(StandardCharsets.UTF_8),
                "dev/otectus/arsnspells/".getBytes(StandardCharsets.UTF_8));
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                byte[] bytes = Files.readAllBytes(file);
                if (needles.stream().anyMatch(needle -> contains(bytes, needle))) {
                    offenders.add(root.relativize(file).toString());
                }
            }
        }
        assertTrue(offenders.isEmpty(), "New companion bridges must stay reflection-only: " + offenders);
    }

    private static boolean contains(byte[] bytes, byte[] needle) {
        outer:
        for (int i = 0; i <= bytes.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (bytes[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
