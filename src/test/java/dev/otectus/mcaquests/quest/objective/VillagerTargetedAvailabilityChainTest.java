package dev.otectus.mcaquests.quest.objective;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link VillagerTargeted} carries the relative offer gate and the lost-target pause as default methods.
 * An objective that declares its own {@code unofferableReason} or {@code unavailableReason} replaces them,
 * so it must chain to {@code VillagerTargeted.super} — 1.8.1 added tag checks to four such objectives and
 * this guards that none of them silently dropped the villager rules.
 */
class VillagerTargetedAvailabilityChainTest {

    @Test
    @DisplayName("every villager-targeted objective that overrides availability keeps the villager rules")
    void overridesChainToTheDefaults() throws IOException {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(dev.otectus.mcaquests.support.TestPaths.of("src/main/java/dev/otectus/mcaquests/quest/objective"))) {
            for (Path file : files.filter(p -> p.toString().endsWith("Objective.java")).toList()) {
                String source = Files.readString(file);
                if (!source.matches("(?s).*public record \\w+\\([^{]*implements[^{]*VillagerTargeted.*")) {
                    continue;
                }
                for (String method : new String[]{"unofferableReason", "unavailableReason"}) {
                    boolean declares = source.matches("(?s).*Optional<[\\w.]*Component> " + method + "\\(.*");
                    if (declares && !source.contains("VillagerTargeted.super." + method)) {
                        problems.add(file.getFileName() + " overrides " + method + " without VillagerTargeted.super");
                    }
                }
            }
        }
        assertEquals(List.of(), problems);
    }
}
