package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Optional;
import java.util.UUID;

/**
 * Contract allowing authoritative NPC-simulation mods to execute bounded quest/endeavor agency
 * physically instead of MCA: Quests falling back to abstract off-screen progression.
 */
public interface NpcAutonomyDelegate {

    String delegateId();

    boolean ownsNpc(MinecraftServer server, UUID npcUuid);

    /**
     * Attempts to advance an NPC's quest endeavor or resolve an eligible circumstance.
     * Return a non-empty outcome tag when this delegate handled the action physically.
     */
    Optional<String> advanceEndeavor(MinecraftServer server, UUID npcUuid, UUID circumstanceId,
                                     ResourceLocation circumstanceType, String endeavorKind);
}
