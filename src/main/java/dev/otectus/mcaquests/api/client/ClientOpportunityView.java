package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Immutable client-side read-only view of an emergent {@code QuestOpportunity} synced to the
 * local player (2.0.0).
 */
public record ClientOpportunityView(
        UUID opportunityId,
        UUID circumstanceId,
        ResourceLocation questId,
        Component title,
        Component contextLine,
        String ownership,
        String discoveryChannel,
        boolean informalInvitation,
        String status,
        ResourceLocation dimension,
        int settlementId,
        Component settlementName,
        int urgency,
        long expiresTick,
        boolean claimedByMe,
        int claimCount,
        int maxParticipants) {
}
