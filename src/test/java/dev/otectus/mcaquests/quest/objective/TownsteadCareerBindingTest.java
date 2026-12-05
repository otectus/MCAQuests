package dev.otectus.mcaquests.quest.objective;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The career a profession objective is about is bound once and never moves (1.8.2), and a copy accepted before
 * 1.8.2 is migrated only from evidence.
 */
class TownsteadCareerBindingTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @BeforeEach
    void setUp() {
        FakeTownstead.install(EnumSet.copyOf(TownsteadCapability.LEGACY));
    }

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    private static TownsteadProfessionProgressObjective parse(String json) {
        return TownsteadProfessionProgressObjective.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .result().orElseThrow();
    }

    @Test
    @DisplayName("a declared career is the career, bound canonical, whatever the villager practises")
    void declared() {
        TownsteadProfessionProgressObjective objective = parse("{\"profession\": \"farmer\", \"target_tier\": 3}");
        ObjectiveProgress progress = new ObjectiveProgress();
        assertEquals("minecraft:farmer", objective.boundCareer(progress, null).orElseThrow());
        assertEquals("declared", progress.extra().getString(TownsteadProfessionProgressObjective.K_SOURCE));
        assertEquals(TownsteadProfessionProgressObjective.BINDING_VERSION,
                progress.extra().getInt(TownsteadProfessionProgressObjective.K_BINDING));
    }

    @Test
    @DisplayName("a pre-1.8.2 XP-delta copy keeps the career the old code froze")
    void migratedFromFrozen() {
        TownsteadProfessionProgressObjective objective = parse("{\"xp_delta\": 80}");
        ObjectiveProgress progress = new ObjectiveProgress();
        progress.extra().putString("townstead_profession", "minecraft:shepherd");
        assertEquals("minecraft:shepherd", objective.boundCareer(progress, null).orElseThrow());
        assertEquals("migrated_frozen", progress.extra().getString(TownsteadProfessionProgressObjective.K_SOURCE));
    }

    @Test
    @DisplayName("a pre-1.8.2 absolute copy with nothing recorded stays unresolved rather than guessed")
    void unresolvedWithoutEvidence() {
        TownsteadProfessionProgressObjective objective = parse("{\"target_tier\": 3}");
        ObjectiveProgress progress = new ObjectiveProgress();
        assertTrue(objective.boundCareer(progress, null).isEmpty());
        assertFalse(progress.extra().contains(TownsteadProfessionProgressObjective.K_CAREER),
                "nothing is written until a reading can bind it");
    }

    @Test
    @DisplayName("once bound, the career never changes, whatever is read later")
    void bindingIsFinal() {
        TownsteadProfessionProgressObjective objective = parse("{\"target_tier\": 3}");
        ObjectiveProgress progress = new ObjectiveProgress();
        progress.extra().putString(TownsteadProfessionProgressObjective.K_CAREER, "minecraft:farmer");
        progress.extra().putInt(TownsteadProfessionProgressObjective.K_BINDING,
                TownsteadProfessionProgressObjective.BINDING_VERSION);
        progress.extra().putString("townstead_profession", "minecraft:butcher");
        assertEquals("minecraft:farmer", objective.boundCareer(progress, null).orElseThrow());
    }
}
