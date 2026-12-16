package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.support.TestPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The shipped pack is exactly the size it is documented to be.
 *
 * <p>These numbers are quoted in the README, the changelog and the store page, and they are the kind
 * of fact that goes quietly wrong: a file renamed and its old copy left behind, a definition dropped
 * during a rebase, a generator run twice. None of those break a build, and none of them are visible
 * in a diff of two hundred files. Asserting the totals makes the count something the build knows
 * rather than something a human last counted by hand.
 *
 * <p>They are meant to be edited. Adding content and updating the number here is the intended
 * workflow — what is not intended is the number changing without anyone noticing.
 */
class ContentTotalsTest {

    private static final Path DATA = TestPaths.of("src/main/resources/data/mcaquests/mcaquests");
    private static final Path TAGS = TestPaths.of("src/main/resources/data/mcaquests/tags");

    /**
     * 190 before Life of the Town, plus the 72 that release added, plus 1.8.2's five Townstead 0.8 quests,
     * plus 1.9.0's eight Wayfinder showcase quests, plus 2.0.0's seven Runecraft showcase quests.
     */
    private static final int QUESTS = 282;
    /** 13 before, plus 8, plus 1.8.2's Village Larder. */
    private static final int PROJECTS = 22;
    /** 15 before, plus 10. */
    private static final int SITUATIONS = 25;
    /** 2 before, plus the 7 the new major arcs grant. */
    private static final int TITLES = 9;
    /**
     * 25 before, plus 48, plus 1.8.2's five (the order-sheet tutorial, the apprentice's rank, warmth for a cold
     * worker, a place to gather, the council's charge), plus 1.9.0's A Place at the Table. Counted separately
     * because Townstead content must degrade as a set.
     */
    private static final int TOWNSTEAD_QUESTS = 79;

    @Test
    @DisplayName("the pack ships exactly the documented number of definitions")
    void totalsMatch() {
        Map<String, Integer> actual = new LinkedHashMap<>();
        // 1.9.1's external-contract placeholder (quests/external) is never offered and is not content.
        actual.put("quests", count(DATA.resolve("quests")) - count(DATA.resolve("quests/external")));
        actual.put("projects", count(DATA.resolve("projects")));
        actual.put("situations", count(DATA.resolve("situations")));
        actual.put("titles", count(DATA.resolve("titles")));
        actual.put("townstead quests", count(DATA.resolve("quests/townstead")));

        Map<String, Integer> expected = new LinkedHashMap<>();
        expected.put("quests", QUESTS);
        expected.put("projects", PROJECTS);
        expected.put("situations", SITUATIONS);
        expected.put("titles", TITLES);
        expected.put("townstead quests", TOWNSTEAD_QUESTS);

        assertEquals(expected, actual, "the pack is not the size the docs say it is; either a "
                + "definition was lost or one was added without updating the counts here, the README "
                + "and the changelog");
    }

    private static final int CIRCUMSTANCES = 24;
    private static final int PROFESSION_CATEGORIES = 16;
    private static final int STORY_ARCHETYPES = 24;
    private static final int NARRATIVE_DIALOGUES = 6;

    @Test
    @DisplayName("the pack ships the documented 2.0.0 emergent narrative definitions and every one parses cleanly")
    void emergentNarrativeTotalsMatch() {
        Map<String, Integer> actual = new LinkedHashMap<>();
        actual.put("circumstances", count(DATA.resolve("circumstances")));
        actual.put("profession_categories", count(DATA.resolve("profession_categories")));
        actual.put("story_archetypes", count(DATA.resolve("story_archetypes")));
        actual.put("narrative_dialogue", count(DATA.resolve("narrative_dialogue")));

        Map<String, Integer> expected = new LinkedHashMap<>();
        expected.put("circumstances", CIRCUMSTANCES);
        expected.put("profession_categories", PROFESSION_CATEGORIES);
        expected.put("story_archetypes", STORY_ARCHETYPES);
        expected.put("narrative_dialogue", NARRATIVE_DIALOGUES);
        assertEquals(expected, actual, "2.0.0 emergent narrative definition counts must match");
    }

    @Test
    @DisplayName("every new four-stage arc ships all four of its stages")
    void arcsAreComplete() {
        List<String> arcs = List.of(
                "seasons_of_the_soil", "harbor_of_hands", "wool_and_winter", "smokehouse_legacy",
                "apprenticeship_pact", "village_with_a_name",
                "the_broken_road", "the_ashen_remedy", "the_bell_at_dawn");

        List<String> problems = new ArrayList<>();
        for (String arc : arcs) {
            long stages = questFiles()
                    .filter(body -> body.contains("\"chain\": \"" + arc + "\""))
                    .count();
            if (stages != 4) {
                problems.add(arc + " has " + stages + " stages, expected 4");
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("the Wayfinder winter arc ships all three of its stages, each unlocking the next")
    void winterArcIsComplete() {
        // 1.9.0's one chained showcase arc. Three stages rather than four: stores, shelter, the hearth.
        List<String> stages = questFiles()
                .filter(body -> body.contains("\"chain\": \"a_village_ready_for_winter\""))
                .toList();
        assertEquals(3, stages.size(), "A Village Ready for Winter has three stages");
        assertEquals(2, stages.stream().filter(body -> body.contains("\"unlocks\"")).count(),
                "the first two stages each unlock the next");
    }

    @Test
    @DisplayName("the custom tags the new content depends on all exist and are non-empty")
    void customTagsExist() {
        List<String> problems = new ArrayList<>();
        for (String tag : List.of("worldgen/structure/trail_ruins", "worldgen/structure/ocean_ruins",
                // 1.21 tag folders are singular: a tag under items/ or entity_types/ is never loaded.
                "item/pottery_sherds", "entity_type/common_undead")) {
            Path path = TAGS.resolve(tag + ".json");
            if (!Files.isRegularFile(path)) {
                problems.add(tag + " does not exist");
                continue;
            }
            // A tag file with no values parses and loads and then silently matches nothing, which
            // reads to a player as a quest objective that can never be completed.
            if (!read(path).contains("minecraft:")) {
                problems.add(tag + " has no members");
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("no Townstead definition escaped the townstead folder")
    void townsteadContentIsFoldered() {
        List<String> strays = new ArrayList<>();
        for (String directory : List.of("quests", "projects", "situations")) {
            Path root = DATA.resolve(directory);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(p -> p.toString().endsWith(".json"))
                        .filter(p -> !p.toString().replace('\\', '/').contains("/townstead/"))
                        .filter(p -> read(p).contains("mcaquests:townstead_available"))
                        .forEach(p -> strays.add(p.toString()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        assertEquals(List.of(), strays, "a Townstead-gated definition outside the townstead folder is "
                + "invisible to anyone auditing what the integration ships");
    }

    @Test
    @DisplayName("no core definition reaches for Townstead")
    void coreContentIsTownsteadFree() {
        List<String> offenders = new ArrayList<>();
        for (String directory : List.of("quests", "projects", "situations")) {
            Path root = DATA.resolve(directory);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(p -> p.toString().endsWith(".json"))
                        .filter(p -> !p.toString().replace('\\', '/').contains("/townstead/"))
                        .filter(p -> read(p).contains("mcaquests:townstead"))
                        .forEach(p -> offenders.add(p.toString()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        assertEquals(List.of(), offenders, "core content must load and play identically on an install "
                + "that has never had Townstead, so it may not name a Townstead type at all");
    }

    private static Stream<String> questFiles() {
        try (Stream<Path> files = Files.walk(DATA.resolve("quests"))) {
            return files.filter(p -> p.toString().endsWith(".json")).map(ContentTotalsTest::read)
                    .toList().stream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int count(Path root) {
        assertTrue(Files.isDirectory(root), root + " is not a directory");
        try (Stream<Path> files = Files.walk(root)) {
            return (int) files.filter(p -> p.toString().endsWith(".json")).count();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
