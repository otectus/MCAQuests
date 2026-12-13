package dev.otectus.mcaquests.api.narrative;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable read-only public snapshot of a dynamic quest opportunity.
 */
public record OpportunityView(
        UUID opportunityId,
        ResourceLocation archetypeId,
        UUID circumstanceId,
        ResourceLocation questDefinitionId,
        String approachId,
        String ownership,
        String discoveryChannel,
        boolean informalInvitation,
        String status,
        ResourceLocation dimension,
        OptionalInt settlementId,
        @Nullable UUID giverNpcUuid,
        @Nullable BlockPos anchorPos,
        int priority,
        int urgency,
        long createdTick,
        long expiresTick,
        Set<UUID> claimedByPlayers,
        Map<String, String> contextVariables,
        int revision) {
}
