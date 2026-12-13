package dev.otectus.mcaquests.api.integration;

import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Abstraction for RPG skill and class providers (e.g. Runic Skills, Runic Classes, Townstead).
 */
public interface ProfessionSkillProvider {

    String providerId();

    OptionalInt getSkillLevel(ServerPlayer player, String skillId);

    boolean grantSkillXpOrLevels(ServerPlayer player, String skillId, int delta);

    default Optional<String> getActiveClass(ServerPlayer player) {
        return Optional.empty();
    }
}
