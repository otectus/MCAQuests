package dev.otectus.mcaquests.api.narrative;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Immutable read-only snapshot of an NPC's derived narrative motivations and memories.
 */
public record NpcProfileView(
        UUID npcUuid,
        String displayName,
        Optional<ResourceLocation> profession,
        OptionalInt settlementId,
        List<String> motivationSummaries,
        List<String> recentMemoryKeys,
        Map<UUID, Integer> playerTrustScores,
        Optional<String> activeEndeavorSummary) {
}
