package dev.otectus.mcaquests.api.narrative;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Immutable read-only public view of a {@code NarrativeEvent}.
 */
public record NarrativeEventView(
        UUID eventId,
        ResourceLocation typeId,
        int schemaVersion,
        String sourceModId,
        boolean authoritative,
        long gameTime,
        ResourceLocation dimension,
        OptionalInt settlementId,
        Optional<ResourceLocation> factionId,
        @Nullable BlockPos pos,
        List<UUID> actorNpcs,
        List<UUID> subjectPlayers,
        Map<String, String> payload,
        UUID correlationId,
        @Nullable UUID causeEventId) {
}
