package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies {@link McaQuestsConfig} emits balanced top-level TOML sections with zero doubled
 * path segments and exact parity with {@code CONFIG.md} (MQ-016).
 */
class ConfigSectionLayoutTest {

    private static final Path CONFIG_MD = Path.of("CONFIG.md");
    private static final Pattern SECTION_TOKEN = Pattern.compile("`\\[([a-z_.]+)]`");

    @Test
    @DisplayName("no generated table path repeats a segment")
    void noTablePathDoublesASegment() {
        List<String> doubled = new ArrayList<>();
        for (ForgeConfigSpec spec : List.of(McaQuestsConfig.COMMON_SPEC, McaQuestsConfig.CLIENT_SPEC)) {
            for (String path : tables(spec).keySet()) {
                String[] segments = path.split("\\.");
                for (int i = 1; i < segments.length; i++) {
                    if (segments[i].equals(segments[i - 1])) {
                        doubled.add(path);
                        break;
                    }
                }
            }
        }
        assertEquals(List.of(), doubled, "a dotted push() is paired with a single pop() somewhere");
    }

    @Test
    @DisplayName("the common file's sections are exactly the ones CONFIG.md documents")
    void commonSectionsMatchConfigMd() {
        assertEquals(documentedSections("## Common"), sections(McaQuestsConfig.COMMON_SPEC));
    }

    @Test
    @DisplayName("the client file's sections are exactly the ones CONFIG.md documents")
    void clientSectionsMatchConfigMd() {
        assertEquals(documentedSections("## Client"), sections(McaQuestsConfig.CLIENT_SPEC));
    }

    private static SortedSet<String> sections(ForgeConfigSpec spec) {
        SortedSet<String> sections = new TreeSet<>();
        tables(spec).forEach((path, holdsValues) -> {
            if (holdsValues) {
                sections.add(path);
            }
        });
        return sections;
    }

    private static Map<String, Boolean> tables(ForgeConfigSpec spec) {
        Map<String, Boolean> tables = new LinkedHashMap<>();
        collect(spec.getSpec(), "", tables);
        return tables;
    }

    private static void collect(UnmodifiableConfig node, String prefix, Map<String, Boolean> tables) {
        for (Map.Entry<String, Object> entry : node.valueMap().entrySet()) {
            String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            if (entry.getValue() instanceof UnmodifiableConfig child) {
                tables.putIfAbsent(path, false);
                collect(child, path, tables);
            } else if (!prefix.isEmpty()) {
                tables.put(prefix, true);
            }
        }
    }

    private static SortedSet<String> documentedSections(String h2) {
        SortedSet<String> sections = new TreeSet<>();
        boolean inside = false;
        for (String line : readConfigMd()) {
            if (line.startsWith("## ")) {
                inside = line.startsWith(h2);
                continue;
            }
            if (inside && line.startsWith("### ")) {
                Matcher token = SECTION_TOKEN.matcher(line);
                while (token.find()) {
                    sections.add(token.group(1));
                }
            }
        }
        return sections;
    }

    private static List<String> readConfigMd() {
        try {
            return Files.readAllLines(CONFIG_MD);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
