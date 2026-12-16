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
 * MCA: Kingdoms stays reflection-only. Its API lives in {@code dev.otectus.mcakingdoms} since its 0.1.1
 * rename and in {@code com.ultimakingdoms} before it; no production class may link either package.
 */
class NoKingdomsStaticLinkTest {
    @Test
    void productionClassesContainNoKingdomsTypeReferences() throws Exception {
        Path root = TestPaths.of("build", "classes", "java", "main");
        List<byte[]> needles = List.of(
                "dev/otectus/mcakingdoms/".getBytes(StandardCharsets.UTF_8),
                "com/ultimakingdoms/".getBytes(StandardCharsets.UTF_8));
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                byte[] bytes = Files.readAllBytes(file);
                if (needles.stream().anyMatch(needle -> contains(bytes, needle))) {
                    offenders.add(root.relativize(file).toString());
                }
            }
        }
        assertTrue(offenders.isEmpty(), "MCA: Kingdoms must remain reflection-only: " + offenders);
    }

    private static boolean contains(byte[] bytes, byte[] needle) {
        outer:
        for (int i = 0; i <= bytes.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (bytes[i + j] != needle[j]) continue outer;
            return true;
        }
        return false;
    }
}
