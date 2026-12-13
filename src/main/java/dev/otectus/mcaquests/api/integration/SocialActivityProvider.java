package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/**
 * Extension contract for social activities and informal invitations (e.g. future MCA: Activities).
 */
public interface SocialActivityProvider {

    record ActivityInvitation(
            UUID invitationId,
            String activityKind,
            ResourceLocation titleKey,
            UUID hostNpcUuid,
            long scheduledTick,
            boolean informal) {
    }

    String providerId();

    List<ActivityInvitation> activeInvitationsFor(ServerPlayer player);

    boolean scheduleInvitation(ServerPlayer player, UUID hostNpcUuid, String activityKind, long delayTicks);
}
