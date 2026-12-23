package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.ConfigSpec.CorrectionAction;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import dev.otectus.mcaquests.support.TestPaths;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link McaQuestsConfigMigration} relocates all three historical broken-layout eras
 * (single-rewards, double-rewards + double-compat, and 2.0.x triple-compat) into canonical
 * {@code CONFIG.md} paths without losing overrides or triggering spec removals (MQ-016).
 */
class McaQuestsConfigMigrationTest {

    private static Path fixturesDir() {
        return TestPaths.of("src/test/resources/dev/otectus/mcaquests/config");
    }

    private static Path legacyFixture() {
        return fixturesDir().resolve("mcaquests-common.legacy-layout.toml");
    }

    private static Path singleRewardsFixture() {
        return fixturesDir().resolve("mcaquests-common.legacy-layout-single-rewards.toml");
    }

    @TempDir
    Path dir;

    @Test
    @DisplayName("Era 2 legacy layout is moved to the documented sections and backed up verbatim")
    void legacyFileIsMigrated() throws IOException {
        Path file = legacyFile();

        assertTrue(McaQuestsConfigMigration.migrateCommon(file));

        CommentedConfig migrated = parse(file);
        assertEquals(12, intAt(migrated, "quests.maxActiveQuestsPerPlayer"));
        assertEquals(2.0, doubleAt(migrated, "rewards.currencyRewardMultiplier"));
        assertEquals(3, intAt(migrated, "rewards.currency.easyCurrencyMin"));
        assertEquals(9, intAt(migrated, "rewards.reputation.mediumQuestReputation"));
        assertEquals("STRICT", migrated.get("matching.professionMatchingMode"));
        assertEquals(true, migrated.get("behavior.followGiverAfterAccept"));
        assertEquals(true, migrated.get("debug.debugLogging"));
        assertEquals(false, migrated.get("projects.enableVillageProjects"));
        assertEquals(false, migrated.get("progression.enableReputationTiers"));
        assertEquals(false, migrated.get("situations.enableSituations"));
        assertEquals(false, migrated.get("compat.ftbquests.enableFtbQuestsIntegration"));
        assertEquals(false, migrated.get("compat.townstead.enabled"));
        assertEquals(false, migrated.get("compat.townstead.content.needsAndSchedules"));
        assertFalse(migrated.contains("rewards.rewards"), "the stray table must be gone once emptied");

        Path backup = McaQuestsConfigMigration.backupPath(file);
        assertArrayEquals(Files.readAllBytes(legacyFixture()), Files.readAllBytes(backup),
                "the backup is the file exactly as it was");
    }

    @Test
    @DisplayName("NeoForge's correction of the migrated file removes nothing and replaces nothing")
    void migratedFileNeedsNoCorrection() throws IOException {
        Path file = legacyFile();
        McaQuestsConfigMigration.migrateCommon(file);

        assertEquals(List.of(), corrections(parse(file)), "NeoForge would have changed these settings on load");
    }

    @Test
    @DisplayName("Era 1 file from before [rewards.reputation] existed is migrated cleanly")
    void singleRewardsEraFileIsMigrated() throws IOException {
        Path file = dir.resolve("mcaquests-common.toml");
        Files.copy(singleRewardsFixture(), file);

        assertTrue(McaQuestsConfigMigration.migrateCommon(file));

        CommentedConfig migrated = parse(file);
        assertEquals(12, intAt(migrated, "quests.maxActiveQuestsPerPlayer"));
        assertEquals(2.0, doubleAt(migrated, "rewards.currencyRewardMultiplier"));
        assertEquals(3, intAt(migrated, "rewards.currency.easyCurrencyMin"));
        assertEquals("STRICT", migrated.get("matching.professionMatchingMode"));
        assertEquals(true, migrated.get("behavior.followGiverAfterAccept"));
        assertEquals(true, migrated.get("debug.debugLogging"));
        assertEquals(false, migrated.get("projects.enableVillageProjects"));
        assertEquals(false, migrated.get("progression.enableReputationTiers"));
        assertEquals(false, migrated.get("situations.enableSituations"));
        assertEquals(false, migrated.get("compat.ftbquests.enableFtbQuestsIntegration"));
        assertEquals(false, migrated.get("compat.townstead.enabled"));
        assertEquals(false, migrated.get("compat.townstead.content.needsAndSchedules"));
        for (String stray : List.of("rewards.matching", "rewards.behavior", "rewards.debug", "rewards.projects",
                "rewards.progression", "rewards.situations", "rewards.compat")) {
            assertFalse(migrated.contains(stray), stray + " must be gone once emptied");
        }
        assertEquals(List.of(), corrections(migrated), "NeoForge would have changed these settings on load");
    }

    @Test
    @DisplayName("Era 3 file with triple-nested [rewards.rewards.compat.compat.compat.townstead] migrates cleanly")
    void tripleCompatEraFileIsMigrated() throws IOException {
        Path file = dir.resolve("mcaquests-common.toml");
        Files.writeString(file, """
                [rewards.rewards.compat.ftbquests]
                enableFtbQuestsIntegration = false
                [rewards.rewards.compat.compat.crime]
                pauseWhileJailed = false
                [rewards.rewards.compat.compat.compat.townstead]
                enabled = false
                [rewards.rewards.compat.compat.compat.townstead.content]
                needsAndSchedules = false
                [narrative]
                enableEmergentNarrative = false
                """);

        assertTrue(McaQuestsConfigMigration.migrateCommon(file));

        CommentedConfig migrated = parse(file);
        assertEquals(false, migrated.get("compat.ftbquests.enableFtbQuestsIntegration"));
        assertEquals(false, migrated.get("compat.crime.pauseWhileJailed"));
        assertEquals(false, migrated.get("compat.townstead.enabled"));
        assertEquals(false, migrated.get("compat.townstead.content.needsAndSchedules"));
        assertEquals(false, migrated.get("narrative.enableEmergentNarrative"));
        assertFalse(migrated.contains("rewards.rewards"), "all Era 3 stray tables must be pruned");
        assertEquals(List.of(), corrections(migrated), "NeoForge would have changed Era 3 migrated settings on load");
    }

    @Test
    @DisplayName("a second run finds nothing to do and leaves the file alone")
    void migrationIsIdempotent() throws IOException {
        Path file = legacyFile();
        McaQuestsConfigMigration.migrateCommon(file);
        byte[] once = Files.readAllBytes(file);

        assertFalse(McaQuestsConfigMigration.migrateCommon(file));
        assertArrayEquals(once, Files.readAllBytes(file));
    }

    @Test
    @DisplayName("a file the fixed spec generated is not touched, and no backup is made")
    void documentedLayoutIsLeftAlone() throws IOException {
        Path file = dir.resolve("mcaquests-common.toml");
        try (CommentedFileConfig config = CommentedFileConfig.builder(file, TomlFormat.instance())
                .sync().preserveInsertionOrder().writingMode(WritingMode.REPLACE).build()) {
            config.load();
            McaQuestsConfig.COMMON_SPEC.correct(config);
            config.save();
        }
        byte[] fresh = Files.readAllBytes(file);

        assertFalse(McaQuestsConfigMigration.migrateCommon(file));
        assertArrayEquals(fresh, Files.readAllBytes(file));
        assertFalse(Files.exists(McaQuestsConfigMigration.backupPath(file)));
    }

    @Test
    @DisplayName("a missing file is not created")
    void missingFileIsIgnored() {
        Path file = dir.resolve("mcaquests-common.toml");

        assertFalse(McaQuestsConfigMigration.migrateCommon(file));
        assertFalse(Files.exists(file));
    }

    @Test
    @DisplayName("where the documented table already exists, the stray values win")
    void strayValuesWinOverAHandEditedTable() {
        CommentedConfig config = parse("""
                [matching]
                professionMatchingMode = "LOOSE"
                handEdited = 1
                [rewards.rewards.matching]
                professionMatchingMode = "STRICT"
                """);

        McaQuestsConfigMigration.relocate(config);

        assertEquals("STRICT", config.get("matching.professionMatchingMode"));
        assertEquals(1, intAt(config, "matching.handEdited"));
        assertFalse(config.contains("rewards.rewards"));
    }

    @Test
    @DisplayName("a stray plain value is left in place for NeoForge to drop")
    void strayPlainValuesAreNotMoved() {
        CommentedConfig config = parse("""
                [rewards.rewards]
                orphan = 1
                [rewards.rewards.debug]
                debugLogging = true
                """);

        McaQuestsConfigMigration.relocate(config);

        assertEquals(true, config.get("debug.debugLogging"));
        assertEquals(1, intAt(config, "rewards.rewards.orphan"));
    }

    private Path legacyFile() throws IOException {
        Path file = dir.resolve("mcaquests-common.toml");
        Files.copy(legacyFixture(), file);
        return file;
    }

    private static CommentedConfig parse(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file)) {
            return TomlFormat.instance().createParser().parse(reader);
        }
    }

    private static CommentedConfig parse(String toml) {
        return TomlFormat.instance().createParser().parse(toml);
    }

    private static List<String> corrections(CommentedConfig config) {
        List<String> lost = new ArrayList<>();
        McaQuestsConfig.COMMON_SPEC.correct(config, (action, path, incorrect, corrected) -> {
            if (action != CorrectionAction.ADD) {
                lost.add(action + " " + String.join(".", path) + " (" + incorrect + " -> " + corrected + ")");
            }
        });
        return lost;
    }

    private static int intAt(CommentedConfig config, String path) {
        return ((Number) config.get(path)).intValue();
    }

    private static double doubleAt(CommentedConfig config, String path) {
        return ((Number) config.get(path)).doubleValue();
    }
}
