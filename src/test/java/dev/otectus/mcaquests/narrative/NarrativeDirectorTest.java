package dev.otectus.mcaquests.narrative;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.director.DirectorBudget;
import dev.otectus.mcaquests.narrative.director.NarrativeWeights;
import dev.otectus.mcaquests.narrative.director.OpportunityTrace;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeDirectorTest {

    @Test
    @DisplayName("NarrativeWeights retains discovery floor even when misaligned or repeated")
    void preservesDiscoveryFloorAndAllFactors() {
        StoryArchetypeDefinition def = new StoryArchetypeDefinition(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "artisan_commission"),
                true, CircumstanceCategory.PROFESSION,
                List.of("crafting"), List.of("blacksmith"),
                List.of(), List.of(), List.of(),
                0, 100, List.of(), List.of(), "settlement", 10,
                List.of(), List.of(new StoryArchetypeDefinition.OpportunityBlueprint(
                        "craft", ResourceLocation.fromNamespaceAndPath("mcaquests", "smith_1"), "", "personal",
                        "direct_offer", false, "smith", 2, 24000L, List.of(), List.of())),
                Optional.empty(), List.of(), 24000L, 1);

        NarrativeWeights.Context misalignedRepeated = new NarrativeWeights.Context(
                10, 10, false, false, false, false, 0, 0, false, false,
                500.0, 20, 10, false);
        NarrativeWeights.WeightResult result = NarrativeWeights.evaluate(def, misalignedRepeated, 1.0);
        assertEquals(14, result.breakdown().size());
        assertTrue(result.totalWeight() >= NarrativeWeights.MINIMUM_DISCOVERY_FLOOR,
                "Misaligned or repeated lifestyle opportunities must retain a positive discovery floor");
    }

    @Test
    @DisplayName("StoryArchetypeDefinition codec round-trips JSON cleanly")
    void codecRoundTrip() {
        String json = """
                {
                  "id": "mcaquests:food_shortage_response",
                  "enabled": true,
                  "category": "food_supply",
                  "lifestyle_tags": ["agriculture", "trade", "protection"],
                  "trigger_circumstances": ["mcaquests:food_shortage"],
                  "min_severity": 20,
                  "max_severity": 100,
                  "base_weight": 15,
                  "opportunities": [
                    {
                      "approach": "farmer_harvest",
                      "quest": "mcaquests:farmer_wheat_bulk",
                      "ownership": "shared_cooperative",
                      "discovery_channel": "noticeboard",
                      "priority": 4
                    }
                  ],
                  "autonomous_resolution": {
                    "enabled": true,
                    "min_elapsed_ticks": 12000,
                    "duration_ticks": 6000,
                    "success_chance": 0.7,
                    "outcome": "npc_harvested"
                  },
                  "narrative_complexity_min": 1
                }
                """;
        JsonElement el = JsonParser.parseString(json);
        StoryArchetypeDefinition parsed = StoryArchetypeDefinition.CODEC.parse(JsonOps.INSTANCE, el)
                .getOrThrow();
        assertEquals(ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage_response"), parsed.id());
        assertEquals(1, parsed.opportunities().size());
        assertEquals("shared_cooperative", parsed.opportunities().get(0).ownership());
        assertTrue(parsed.autonomousResolution().isPresent());
    }

    @Test
    @DisplayName("OpportunityTrace and DirectorBudget enforce capacity and record telemetry")
    void traceAndBudgetTelemetry() {
        OpportunityTrace.clear();
        for (int i = 0; i < OpportunityTrace.CAPACITY + 25; i++) {
            OpportunityTrace.record(new OpportunityTrace.Entry(
                    i, ResourceLocation.fromNamespaceAndPath("mcaquests", "arch_" + i),
                    UUID.randomUUID(), OptionalInt.of(1), true, "ok", 1.0, List.of()));
        }
        assertEquals(OpportunityTrace.CAPACITY, OpportunityTrace.recent(999).size());
        OpportunityTrace.clear();

        DirectorBudget.reset();
        DirectorBudget.recordCycle(4, 2, 1, 1, 50_000L);
        DirectorBudget.Snapshot snap = DirectorBudget.snapshot();
        assertEquals(1L, snap.totalCycles());
        assertEquals(4L, snap.circumstancesEvaluated());
        assertEquals(2L, snap.opportunitiesGenerated());
        assertTrue(snap.avgCycleMicros() >= 49.0);
    }
}
