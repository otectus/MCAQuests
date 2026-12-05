package dev.otectus.mcaquests.compat;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadNeedBandObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadProfessionProgressObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadScheduleStreakObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadStateObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadWorkCompletedObjective;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * World settings as a separate layer from binding (1.8.2): a switched-off system stops exactly the features
 * that run on it, a need switch stops exactly that need, and Townstead's own quest ledger switch stops nothing.
 */
class TownsteadFeatureAvailabilityTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    @BeforeEach
    void setUp() {
        FakeTownstead.install(EnumSet.allOf(TownsteadCapability.class));
    }

    @AfterEach
    void tearDown() {
        TownsteadFeatureAvailability.setForTest(null);
        FakeTownstead.uninstall();
    }

    private static <T> T parse(com.mojang.serialization.MapCodec<T> codec, String json) {
        return codec.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    private static void off(Set<String> systems, Map<String, Boolean> needs) {
        TownsteadFeatureAvailability.setForTest(new TownsteadSettingsView(
                List.of("careers", "work", "shifts", "hangouts", "spirit", "calendar", "quests"), systems, needs));
    }

    @Test
    @DisplayName("unknown settings block nothing, as every release before 1.8.2 assumed")
    void unknownSettingsBlockNothing() {
        assertTrue(TownsteadFeatureAvailability.blocker(Set.of("careers"), Set.of("townstead:thirst")).isEmpty());
    }

    @Test
    @DisplayName("a switched-off system blocks the objectives that run on it, and only those")
    void systemOff() {
        off(Set.of("careers"), Map.of());
        TownsteadObjective profession = parse(TownsteadProfessionProgressObjective.CODEC,
                "{\"target_tier\": 2}");
        TownsteadObjective streak = parse(TownsteadScheduleStreakObjective.CODEC,
                "{\"activity\": \"work\", \"required_shifts\": 2}");
        Optional<TownsteadFeatureAvailability.Blocker> blocked = profession.featureBlocker();
        assertTrue(blocked.isPresent());
        assertEquals(TownsteadFeatureAvailability.Blocker.Kind.SYSTEM_OFF, blocked.get().kind());
        assertEquals("careers", blocked.get().id());
        assertTrue(streak.featureBlocker().isEmpty(), "shifts are still on");
    }

    @Test
    @DisplayName("a need switch stops a reading of that need and nothing else")
    void needOff() {
        off(Set.of(), Map.of("townstead:thirst", false));
        TownsteadObjective thirst = parse(TownsteadStateObjective.CODEC,
                "{\"source\": \"villager\", \"path\": \"needs.thirst\", \"operator\": \"gte\", \"value\": 10}");
        TownsteadObjective hunger = parse(TownsteadStateObjective.CODEC,
                "{\"source\": \"villager\", \"path\": \"needs.hunger\", \"operator\": \"gte\", \"value\": 10}");
        TownsteadObjective gated = parse(TownsteadStateObjective.CODEC,
                "{\"source\": \"villager\", \"path\": \"needs.gated\", \"operator\": \"eq\", \"value\": false}");
        assertEquals(TownsteadFeatureAvailability.Blocker.Kind.NEED_OFF, thirst.featureBlocker().orElseThrow().kind());
        assertTrue(hunger.featureBlocker().isEmpty());
        assertTrue(gated.featureBlocker().isEmpty(), "asking whether thirst is simulated depends on no switch");
        TownsteadObjective band = parse(TownsteadNeedBandObjective.CODEC,
                "{\"need\": \"thirst\", \"bands\": [\"hydrated\"]}");
        assertTrue(band.featureBlocker().isPresent());
    }

    @Test
    @DisplayName("Townstead's own quest-ledger switch is never an off switch for MCA: Quests")
    void questsSystemIsIgnored() {
        off(Set.of("quests"), Map.of());
        for (String json : List.of("{\"target_tier\": 2}")) {
            assertTrue(parse(TownsteadProfessionProgressObjective.CODEC, json).featureBlocker().isEmpty());
        }
        QuestObjective work = parse(TownsteadWorkCompletedObjective.CODEC, "{\"count\": 3}");
        assertFalse(((TownsteadObjective) work).requiredSystems().contains("quests"));
        assertTrue(((TownsteadObjective) work).featureBlocker().isEmpty());
    }

    @Test
    @DisplayName("work objectives need the work system plus any production system they name")
    void workSystems() {
        TownsteadObjective farming = parse(TownsteadWorkCompletedObjective.CODEC,
                "{\"count\": 3, \"systems\": [\"farming\"]}");
        assertEquals(Set.of("work", "farming"), farming.requiredSystems());
        off(Set.of("farming"), Map.of());
        assertEquals("farming", farming.featureBlocker().orElseThrow().id());
    }
}
