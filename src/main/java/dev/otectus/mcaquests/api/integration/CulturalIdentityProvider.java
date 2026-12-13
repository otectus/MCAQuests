package dev.otectus.mcaquests.api.integration;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Abstraction for race, heritage, and cultural background providers (e.g. Runic Races, Townstead Roots,
 * or a future Runic Roots mod). Must never reduce all NPCs of a heritage to identical personalities.
 */
public interface CulturalIdentityProvider {

    String providerId();

    Optional<String> getPlayerCultureOrRace(ServerPlayer player);

    default Optional<String> getPlayerFamilyGroup(ServerPlayer player) {
        return Optional.empty();
    }

    default Optional<String> getNpcHeritage(Entity npc) {
        return Optional.empty();
    }
}
