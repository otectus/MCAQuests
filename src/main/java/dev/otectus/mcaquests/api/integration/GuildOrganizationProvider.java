package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Extension contract for guilds and civic/professional organizations (live via MCA: Kingdoms
 * OrganizationApi when present, or a future standalone MCA: Guilds mod).
 */
public interface GuildOrganizationProvider {

    record GuildMembershipView(ResourceLocation guildId, String displayName, String rank, int reputation) {
    }

    String providerId();

    List<GuildMembershipView> memberships(ServerPlayer player);

    OptionalInt organizationReputation(MinecraftServer server, ServerPlayer player, ResourceLocation guildId);

    boolean grantOrganizationRecognition(ServerPlayer player, ResourceLocation guildId, int delta, String reason);

    default Optional<String> highestRank(ServerPlayer player, ResourceLocation guildId) {
        return Optional.empty();
    }
}
