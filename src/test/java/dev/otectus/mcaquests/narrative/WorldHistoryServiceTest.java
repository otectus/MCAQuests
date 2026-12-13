package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.history.HistoricalRecord;
import dev.otectus.mcaquests.narrative.history.HistorySignificance;
import dev.otectus.mcaquests.narrative.history.KnowledgeReliability;
import dev.otectus.mcaquests.narrative.history.SettlementEraSummary;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldHistoryServiceTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    @Test
    @DisplayName("bounded storage compacts oldest records into settlement era summaries and preserves epochs")
    void compactionAndPersistence() {
        WorldHistorySavedData data = new WorldHistorySavedData();
        UUID player = UUID.randomUUID();
        data.append(new HistoricalRecord(
                UUID.randomUUID(), 100L, OVERWORLD, OptionalInt.of(1),
                HistorySignificance.EPOCH, KnowledgeReliability.VERIFIED_FACT,
                "conflict", "history.epoch", Set.of(player), Set.of(), null, null,
                Set.of("epoch_war"), "mcaquests"), 40);

        for (int i = 0; i < 45; i++) {
            data.append(new HistoricalRecord(
                    UUID.randomUUID(), 200L + i, OVERWORLD, OptionalInt.of(1),
                    HistorySignificance.MINOR, KnowledgeReliability.VERIFIED_FACT,
                    "food_supply", "history.minor." + i, Set.of(player), Set.of(),
                    UUID.randomUUID(), null, Set.of("harvest"), "mcaquests"), 40);
        }

        assertTrue(data.size() <= 40);
        assertTrue(data.hasMatchingRecord("conflict", "epoch_war", player, 1));
        SettlementEraSummary summary = data.summaryFor(OVERWORLD, 1).orElseThrow();
        assertTrue(summary.totalNotableDeeds() >= 5);
        assertTrue(summary.countForCategory("food_supply") >= 5);

        WorldHistorySavedData reloaded = WorldHistorySavedData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertEquals(data.size(), reloaded.size());
        assertTrue(reloaded.hasMatchingRecord("conflict", "epoch_war", player, 1));
        assertEquals(summary.totalNotableDeeds(), reloaded.summaryFor(OVERWORLD, 1).orElseThrow().totalNotableDeeds());
    }
}
