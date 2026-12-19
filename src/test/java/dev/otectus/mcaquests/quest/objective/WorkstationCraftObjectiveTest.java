package dev.otectus.mcaquests.quest.objective;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.compat.immersive.ImmersiveCraftingCompat;
import dev.otectus.mcaquests.support.TestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkstationCraftObjectiveTest {
    @BeforeAll
    static void bootstrap() {
        TestBootstrap.ensureBootstrapped();
    }

    private static DataResult<QuestObjective> parse(String craft) {
        return ObjectiveTypes.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"type\":\"mcaquests:workstation_craft\",\"craft\":\"" + craft + "\",\"count\":3}"));
    }

    @Test
    void everyReportedCraftParsesAndAnUnknownOneDoesNot() {
        for (String craft : ImmersiveCraftingCompat.CRAFTS.keySet()) {
            assertEquals(new WorkstationCraftObjective(craft, 3, Optional.empty()), parse(craft).result().orElseThrow());
        }
        assertEquals(11, ImmersiveCraftingCompat.CRAFTS.size());
        assertTrue(parse("basket_weaving").result().isEmpty());
    }

    @Test
    void progressCountsToTheGoalAndPausesWithoutTheStation() {
        WorkstationCraftObjective two = new WorkstationCraftObjective("smithing", 2, Optional.empty());
        ObjectiveProgress progress = new ObjectiveProgress();
        progress.add(1);
        assertFalse(two.isSatisfied(null, progress));
        progress.add(2);
        assertTrue(two.isSatisfied(null, progress));
        assertEquals(2, two.current(null, progress));
        assertTrue(two.unofferableReason(null).isPresent());
    }
}
