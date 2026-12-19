package dev.otectus.mcaquests.quest.objective;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KillEntityObjectiveTest {
    @BeforeAll
    static void bootstrap() {
        TestBootstrap.ensureBootstrapped();
    }

    private static KillEntityObjective parse(String extra) {
        return (KillEntityObjective) ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"type\":\"mcaquests:kill_entity\",\"entity\":\"minecraft:wither\"" + extra + "}")).result().orElseThrow();
    }

    @Test
    void withoutTheFieldEveryTargetCounts() {
        KillEntityObjective plain = parse("");
        assertEquals(List.of(), plain.excludeEntityTags());
        assertTrue(plain.countsWith(Set.of("arena")));
        JsonObject encoded = ObjectiveTypes.CODEC.encodeStart(JsonOps.INSTANCE, plain).result().orElseThrow().getAsJsonObject();
        assertFalse(encoded.has("exclude_entity_tags"));
    }

    @Test
    void aTargetWithAnExcludedTagDoesNotCount() {
        KillEntityObjective hunt = parse(",\"exclude_entity_tags\":[\"arena\",\"training\"]");
        assertTrue(hunt.countsWith(Set.of()));
        assertTrue(hunt.countsWith(Set.of("named")));
        assertFalse(hunt.countsWith(Set.of("named", "training")));
        assertEquals(hunt, ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE,
                ObjectiveTypes.CODEC.encodeStart(JsonOps.INSTANCE, hunt).result().orElseThrow()).result().orElseThrow());
    }

    @Test
    void aBlankTagIsReported() {
        List<String> errors = new ArrayList<>();
        parse(",\"exclude_entity_tags\":[\" \"]").validate(ResourceLocation.fromNamespaceAndPath("test", "hunt"), 0, errors);
        assertEquals(1, errors.size());
    }
}
