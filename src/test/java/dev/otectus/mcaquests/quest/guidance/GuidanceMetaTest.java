package dev.otectus.mcaquests.quest.guidance;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** G49 / G50: the guidance block parses strictly, fails safely, and never moves a drift fingerprint. */
class GuidanceMetaTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static GuidanceMeta parse(String json) {
        return GuidanceMeta.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result().orElseThrow();
    }

    private static boolean fails(String json) {
        return GuidanceMeta.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).error().isPresent();
    }

    @Test
    @DisplayName("the Nether Relay's block binds its keys, sources and order")
    void netherRelay() {
        QuestDefinition relay = BundledQuests.load("adventurer/nether_relay.json");
        GuidanceMeta meta = relay.guidanceMeta();
        assertEquals(1, meta.indexOfKey("defeat_blazes"));
        assertEquals(List.of("enter_nether", "defeat_blazes", "deliver_rods"), meta.navigationOrder());
        GuidanceMeta.Source fortress = meta.forObjective(1).orElseThrow().sources().get(0);
        assertEquals(Optional.of(net.minecraft.resources.ResourceLocation.withDefaultNamespace("the_nether")),
                fortress.source().dimension(), "the fortress is named with its dimension");
        assertEquals(List.of(0, 1, 2), GuidancePlanner.order(relay));
    }

    @Test
    @DisplayName("adding a guidance block never pauses an accepted copy")
    void guidanceDoesNotMoveFingerprints() {
        QuestDefinition relay = BundledQuests.load("adventurer/nether_relay.json");
        QuestDefinition without = relay.withGuidance(Optional.empty());
        assertEquals(QuestDrift.fingerprints(without), QuestDrift.fingerprints(relay));
    }

    @Test
    @DisplayName("an unknown schema version, source provider or role is refused by the codec")
    void strictCodec() {
        assertTrue(fails("{\"schema_version\": 2}"));
        assertTrue(fails("{\"objectives\":[{\"objective\":0,\"key\":\"a\",\"sources\":[{\"key\":\"s\","
                + "\"provider\":\"other:thing\",\"source\":{\"biome\":\"minecraft:plains\"}}]}]}"));
        assertTrue(fails("{\"objectives\":[{\"objective\":0,\"key\":\"a\",\"sources\":[{\"key\":\"s\","
                + "\"role\":\"required_destination\",\"source\":{\"biome\":\"minecraft:plains\"}}]}]}"));
        assertTrue(fails("{\"objectives\":[{\"objective\":0,\"key\":\"a\",\"reveal\":\"everything\"}]}"));
    }

    @Test
    @DisplayName("a block that does not parse is dropped, and the quest still loads")
    void lenientField() {
        JsonObject json = BundledQuests.json(BundledQuests.QUESTS.resolve("adventurer/nether_relay.json"));
        json.add("guidance", JsonParser.parseString("{\"schema_version\": 99}"));
        QuestDefinition parsed = BundledQuests.parse(BundledQuests.QUESTS.resolve("x.json"), json);
        assertTrue(parsed.guidance().isEmpty());
        assertEquals(3, parsed.objectives().size());
    }

    @Test
    @DisplayName("validation finds wrong indices, duplicate keys, a bad order and a hintless withheld place")
    void validation() {
        GuidanceMeta bad = parse("{\"objectives\":["
                + "{\"objective\":5,\"key\":\"a\",\"hints\":[{\"text\":\"x\"}]},"
                + "{\"objective\":0,\"key\":\"a\",\"hints\":[{\"text\":\"x\"}]},"
                + "{\"objective\":1,\"key\":\"Bad Key\",\"hints\":[{\"text\":\"x\"}]},"
                + "{\"objective\":2,\"key\":\"c\",\"reveal\":\"withheld\"}],"
                + "\"navigation_order\":[\"a\",\"nope\",\"a\"]}");
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        bad.validate("Quest 'x':", 3, errors, warnings);
        String all = String.join("\n", errors);
        assertTrue(all.contains("does not exist"), all);
        assertTrue(all.contains("used more than once"), all);
        assertTrue(all.contains("must be 1-"), all);
        assertTrue(all.contains("withholds its place and gives no hint"), all);
        assertTrue(all.contains("'nope'"), all);
        assertTrue(all.contains("more than once"), all);

        GuidanceMeta keyOnly = parse("{\"objectives\":[{\"objective\":0,\"key\":\"a\"}]}");
        errors.clear();
        warnings.clear();
        keyOnly.validate("Quest 'x':", 1, errors, warnings);
        assertTrue(errors.isEmpty());
        assertEquals(1, warnings.size(), "a key with nothing else is a quality warning, not an error");
    }

    @Test
    @DisplayName("navigation order changes the recommendation, never the credit rules")
    void navigationOrder() {
        GuidanceMeta meta = parse("{\"objectives\":[{\"objective\":0,\"key\":\"first\"},{\"objective\":2,"
                + "\"key\":\"third\"}],\"navigation_order\":[\"third\",\"first\"]}");
        QuestDefinition relay = BundledQuests.load("adventurer/nether_relay.json").withGuidance(Optional.of(meta));
        assertEquals(List.of(2, 0, 1), GuidancePlanner.order(relay));
        assertEquals(2, GuidancePlanner.indexOfKey(relay, "third"));
        assertEquals(1, GuidancePlanner.indexOfKey(relay, "kill_entity#1"),
                "an objective without an authored key keeps its type-and-index key");
        assertFalse(GuidancePlanner.indexOfKey(relay, "missing") >= 0);
    }

    @Test
    @DisplayName("a region reveal rounds the place and keeps no entity to follow")
    void regionRevealIsCoarse() {
        GuidanceTarget exact = new GuidanceTarget(GuidanceKind.VILLAGER, java.util.OptionalInt.of(42),
                new net.minecraft.core.BlockPos(1234, 70, -567), net.minecraft.world.level.Level.OVERWORLD,
                net.minecraft.network.chat.Component.literal("Edda"), 3, false, false, 1.9F);
        GuidanceTarget coarse = ObjectiveGuides.coarse(exact);
        assertTrue(coarse.entityId().isEmpty());
        assertTrue(coarse.approximate());
        assertEquals(0, Math.floorMod(coarse.pos().getX() - ObjectiveGuides.REGION_GRID / 2, ObjectiveGuides.REGION_GRID));
        assertFalse(coarse.pos().getX() == 1234 && coarse.pos().getZ() == -567);
        assertEquals(GuidanceKind.LOCATION, coarse.kind(), "a region is not drawn as a person");
    }

    @Test
    @DisplayName("a reveal level is capped by the server's, never raised by it")
    void revealCap() {
        assertEquals(GuidanceMeta.Reveal.REGION, GuidanceMeta.Reveal.STANDARD.cappedBy(GuidanceMeta.Reveal.REGION));
        assertEquals(GuidanceMeta.Reveal.WITHHELD, GuidanceMeta.Reveal.WITHHELD.cappedBy(GuidanceMeta.Reveal.STANDARD));
    }
}
