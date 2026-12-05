package dev.otectus.mcaquests.quest.objective;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import dev.otectus.mcaquests.compat.TownsteadOrderView;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.8.2 objectives over Townstead 0.8's public API: what they refuse to parse, and what counts.
 */
class TownsteadEventObjectivesTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation NETHER = ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether");

    @BeforeEach
    void setUp() {
        FakeTownstead.install(EnumSet.copyOf(TownsteadCapability.LEGACY));
    }

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    private static <T> DataResult<T> parse(MapCodec<T> codec, String json) {
        return codec.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static <T> T ok(MapCodec<T> codec, String json) {
        DataResult<T> result = parse(codec, json);
        assertTrue(result.result().isPresent(), () -> "expected valid, got " + result.error().map(Object::toString).orElse("?"));
        return result.result().orElseThrow();
    }

    private static void refused(MapCodec<?> codec, String json, String fragment) {
        DataResult<?> result = parse(codec, json);
        assertTrue(result.error().isPresent(), "expected a parse error for " + json);
        assertTrue(result.error().get().message().contains(fragment), result.error().get().message());
    }

    /** An accepted copy whose giver lived in village 3 of {@code dimension}. */
    private static ActiveQuest accepted(ResourceLocation dimension, OptionalInt village) {
        return ActiveQuest.create(ResourceLocation.fromNamespaceAndPath("mcaquests", "test"), UUID.randomUUID(), Component.literal("giver"),
                null, dimension, 0L, OptionalLong.empty(), village, 2, null, null);
    }

    private static TownsteadEventFact.Work work(UUID worker, ResourceLocation dimension, int village, String career) {
        return new TownsteadEventFact.Work(worker, null, dimension, OptionalInt.of(village), career, "townstead:harvested",
                Optional.of(ResourceLocation.fromNamespaceAndPath("minecraft", "wheat")));
    }

    @Nested
    @DisplayName("townstead_work_completed")
    class Work {

        @Test
        @DisplayName("refuses any unit but work events, and refuses counting work from before acceptance")
        void refusals() {
            refused(TownsteadWorkCompletedObjective.CODEC, "{\"count\": 32, \"unit\": \"items\"}", "work_events");
            refused(TownsteadWorkCompletedObjective.CODEC, "{\"count\": 3, \"after_acceptance\": false}", "before");
            refused(TownsteadWorkCompletedObjective.CODEC, "{\"count\": 3, \"target\": \"recipient\"}", "recipient");
        }

        @Test
        @DisplayName("a bound worker's matching work counts once per event; anybody else's does not")
        void boundWorker() {
            TownsteadWorkCompletedObjective objective = ok(TownsteadWorkCompletedObjective.CODEC,
                    "{\"target\": \"bound\", \"profession\": \"farmer\", \"count\": 2}");
            ObjectiveProgress progress = new ObjectiveProgress();
            UUID worker = UUID.randomUUID();
            progress.setTargetUuid(worker);
            ActiveQuest active = accepted(OVERWORLD, OptionalInt.of(3));
            assertFalse(objective.onTownsteadEvent(null, active, progress, work(UUID.randomUUID(), OVERWORLD, 3, "minecraft:farmer")));
            assertFalse(objective.onTownsteadEvent(null, active, progress, work(worker, OVERWORLD, 3, "minecraft:butcher")),
                    "another career's work is not this career's");
            assertTrue(objective.onTownsteadEvent(null, active, progress, work(worker, OVERWORLD, 3, "minecraft:farmer")));
            assertTrue(objective.onTownsteadEvent(null, active, progress, work(worker, OVERWORLD, 3, "minecraft:farmer")),
                    "two legitimate units in one tick are two units");
            assertFalse(objective.onTownsteadEvent(null, active, progress, work(worker, OVERWORLD, 3, "minecraft:farmer")),
                    "a finished count stops");
            assertEquals(2, progress.count());
        }

        @Test
        @DisplayName("village work counts by residency in the accepted village, a world and an id together")
        void villageAny() {
            TownsteadWorkCompletedObjective objective = ok(TownsteadWorkCompletedObjective.CODEC,
                    "{\"target\": \"village_any\", \"count\": 5}");
            ObjectiveProgress progress = new ObjectiveProgress();
            ActiveQuest active = accepted(OVERWORLD, OptionalInt.of(3));
            assertTrue(objective.onTownsteadEvent(null, active, progress, work(UUID.randomUUID(), OVERWORLD, 3, "x:y")));
            assertFalse(objective.onTownsteadEvent(null, active, progress, work(UUID.randomUUID(), OVERWORLD, 4, "x:y")),
                    "another village's worker");
            assertFalse(objective.onTownsteadEvent(null, active, progress, work(UUID.randomUUID(), NETHER, 3, "x:y")),
                    "village 3 of another world is another village");
            assertFalse(objective.onTownsteadEvent(null, accepted(OVERWORLD, OptionalInt.empty()), new ObjectiveProgress(),
                    work(UUID.randomUUID(), OVERWORLD, 3, "x:y")), "a copy with no recorded village credits nothing");
            assertEquals(1, progress.count());
        }
    }

    @Nested
    @DisplayName("townstead_hangout_visit")
    class Hangouts {

        private TownsteadEventFact.Hangout ended(UUID visit, UUID visitor, int village, boolean success, String venue) {
            TownsteadHangoutVisitView view = new TownsteadHangoutVisitView(visit, visitor, OVERWORLD,
                    ResourceLocation.fromNamespaceAndPath("townstead", venue), 7, BlockPos.ZERO, success ? "complete" : "interrupted",
                    0L, 10L, success ? "" : "rain");
            return new TownsteadEventFact.Hangout(visitor, null, OVERWORLD, OptionalInt.of(village), view, success);
        }

        @Test
        @DisplayName("only a successful visit counts, each visit once, at the named venue")
        void successOnlyOnce() {
            TownsteadHangoutVisitObjective objective = ok(TownsteadHangoutVisitObjective.CODEC,
                    "{\"target\": \"village_any\", \"venue\": \"townstead:tavern\", \"count\": 3}");
            ObjectiveProgress progress = new ObjectiveProgress();
            ActiveQuest active = accepted(OVERWORLD, OptionalInt.of(3));
            UUID visit = UUID.randomUUID();
            assertFalse(objective.onTownsteadEvent(null, active, progress, ended(UUID.randomUUID(), UUID.randomUUID(), 3, false, "tavern")),
                    "an aborted visit is not a visit");
            assertTrue(objective.onTownsteadEvent(null, active, progress, ended(visit, UUID.randomUUID(), 3, true, "tavern")));
            assertFalse(objective.onTownsteadEvent(null, active, progress, ended(visit, UUID.randomUUID(), 3, true, "tavern")),
                    "the same visit reported twice counts once");
            assertFalse(objective.onTownsteadEvent(null, active, progress, ended(UUID.randomUUID(), UUID.randomUUID(), 3, true, "plaza")),
                    "another venue");
            assertFalse(objective.onTownsteadEvent(null, active, progress, ended(UUID.randomUUID(), UUID.randomUUID(), 9, true, "tavern")),
                    "another village's resident");
            assertEquals(1, progress.count());
        }
    }

    @Nested
    @DisplayName("townstead_villager_conversation")
    class Conversations {

        @Test
        @DisplayName("a bound villager must take part; village_any needs one side to live in the village")
        void participation() {
            UUID bound = UUID.randomUUID();
            TownsteadVillagerConversationObjective mine = ok(TownsteadVillagerConversationObjective.CODEC,
                    "{\"target\": \"bound\", \"count\": 2}");
            ObjectiveProgress progress = new ObjectiveProgress();
            progress.setTargetUuid(bound);
            ActiveQuest active = accepted(OVERWORLD, OptionalInt.of(3));
            ResourceLocation topic = ResourceLocation.fromNamespaceAndPath("townstead", "weather");
            assertTrue(mine.onTownsteadEvent(null, active, progress, new TownsteadEventFact.Conversation(UUID.randomUUID(),
                    bound, OVERWORLD, OptionalInt.of(3), OptionalInt.of(3), topic, "warm")));
            assertFalse(mine.onTownsteadEvent(null, active, progress, new TownsteadEventFact.Conversation(UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, OptionalInt.of(3), OptionalInt.of(3), topic, "warm")));

            TownsteadVillagerConversationObjective village = ok(TownsteadVillagerConversationObjective.CODEC,
                    "{\"count\": 2}");
            ObjectiveProgress shared = new ObjectiveProgress();
            assertTrue(village.onTownsteadEvent(null, active, shared, new TownsteadEventFact.Conversation(UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, OptionalInt.of(9), OptionalInt.of(3), topic, "")));
            assertFalse(village.onTownsteadEvent(null, active, shared, new TownsteadEventFact.Conversation(UUID.randomUUID(),
                    UUID.randomUUID(), OVERWORLD, OptionalInt.of(9), OptionalInt.empty(), topic, "")));
        }
    }

    @Nested
    @DisplayName("parse-time validation")
    class Validation {

        @Test
        @DisplayName("need bands are checked against what Townstead 0.8.0 publishes, short names included")
        void needBands() {
            TownsteadNeedBandObjective temperature = ok(TownsteadNeedBandObjective.CODEC,
                    "{\"need\": \"temperature\", \"bands\": [\"Comfortable\"]}");
            assertEquals("townstead:temperature", temperature.need());
            refused(TownsteadNeedBandObjective.CODEC, "{\"need\": \"temperature\", \"bands\": [\"toasty\"]}", "toasty");
            refused(TownsteadNeedBandObjective.CODEC, "{\"need\": \"mood\", \"bands\": [\"happy\"]}", "mood");
            refused(TownsteadNeedBandObjective.CODEC, "{\"need\": \"hunger\", \"bands\": []}", "at least one band");
            refused(TownsteadNeedBandObjective.CODEC,
                    "{\"need\": \"hunger\", \"bands\": [\"hungry\"], \"target\": \"village_any\"}", "one villager");
            assertEquals("townstead:energy", ok(TownsteadNeedBandObjective.CODEC,
                    "{\"need\": \"fatigue\", \"bands\": [\"rested\"]}").need(), "fatigue's bands are energy's");
        }

        @Test
        @DisplayName("a stock objective counts exactly one item or tag in the accepted village")
        void stock() {
            refused(TownsteadStockObjective.CODEC, "{\"minimum_count\": 4}", "exactly one");
            refused(TownsteadStockObjective.CODEC,
                    "{\"item\": \"minecraft:bread\", \"tag\": \"minecraft:logs\", \"minimum_count\": 4}", "exactly one");
            refused(TownsteadStockObjective.CODEC,
                    "{\"item\": \"minecraft:bread\", \"minimum_count\": 4, \"scope\": \"world\"}", "scope");
            ok(TownsteadStockObjective.CODEC, "{\"item\": \"minecraft:bread\", \"minimum_count\": 32, \"hold_ticks\": 1200}");
        }

        @Test
        @DisplayName("an order matches on what it says -- item, pause, mode, target, career -- never on its position")
        void orderPredicate() {
            TownsteadOrderConfiguredObjective any = ok(TownsteadOrderConfiguredObjective.CODEC, "{}");
            TownsteadOrderConfiguredObjective bread = ok(TownsteadOrderConfiguredObjective.CODEC,
                    "{\"item\": \"minecraft:bread\", \"mode\": \"maintain\", \"minimum_target\": 16, \"profession\": \"farmer\"}");
            ResourceLocation breadId = ResourceLocation.fromNamespaceAndPath("minecraft", "bread");
            TownsteadOrderView good = new TownsteadOrderView(1L, 5, breadId, Optional.empty(), "craft", "maintain", 32,
                    "village", false, Optional.of(ResourceLocation.fromNamespaceAndPath("minecraft", "farmer")), 1, Optional.empty(), "");
            assertTrue(any.matches(good));
            assertTrue(bread.matches(good));
            assertFalse(bread.matches(new TownsteadOrderView(1L, 0, breadId, Optional.empty(), "craft", "maintain", 32,
                    "village", true, Optional.empty(), 1, Optional.empty(), "")), "a paused order is not set up");
            assertFalse(bread.matches(new TownsteadOrderView(1L, 0, breadId, Optional.empty(), "craft", "once", 32,
                    "village", false, Optional.empty(), 1, Optional.empty(), "")), "another mode");
            assertFalse(bread.matches(new TownsteadOrderView(1L, 0, breadId, Optional.empty(), "craft", "maintain", 8,
                    "village", false, Optional.empty(), 1, Optional.empty(), "")), "under the target");
            assertFalse(bread.matches(new TownsteadOrderView(1L, 0, ResourceLocation.fromNamespaceAndPath("minecraft", "cake"),
                    Optional.empty(), "craft", "maintain", 32, "village", false, Optional.empty(), 1, Optional.empty(), "")));
            assertTrue(bread.matches(new TownsteadOrderView(1L, 9, ResourceLocation.fromNamespaceAndPath("x", "oven_batch"),
                    Optional.of(breadId), "craft", "maintain", 32, "village", false, Optional.empty(), 1,
                    Optional.empty(), "")), "a named product counts as what the order makes");
        }
    }
}
