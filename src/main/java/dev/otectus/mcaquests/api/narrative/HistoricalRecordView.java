package dev.otectus.mcaquests.api.narrative;

import net.minecraft.resources.ResourceLocation;

import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable read-only snapshot of a persistent historical narrative entry.
 */
public record HistoricalRecordView(
        UUID recordId,
        long gameTime,
        ResourceLocation dimension,
        OptionalInt settlementId,
        String significance,
        String reliability,
        String category,
        String summaryKey,
        Set<UUID> playerIds,
        Set<UUID> npcIds,
        Set<String> tags,
        String sourceModId) {
}
