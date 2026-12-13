package dev.otectus.mcaquests.api.narrative;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable read-only public snapshot of a persistent world circumstance.
 */
public record CircumstanceView(
        UUID id,
        ResourceLocation typeId,
        String category,
        String provenance,
        String scope,
        String status,
        ResourceLocation dimension,
        OptionalInt settlementId,
        Optional<ResourceLocation> factionId,
        @Nullable BlockPos anchorPos,
        Set<UUID> affectedNpcs,
        Map<ResourceLocation, Integer> involvedResources,
        int severity,
        int urgency,
        int stage,
        int progress,
        long createdTick,
        long updatedTick,
        long expiresTick,
        Set<UUID> associatedOpportunityIds,
        Set<String> potentialConsequences,
        String sourceModId,
        String resolvedOutcome) {
}
