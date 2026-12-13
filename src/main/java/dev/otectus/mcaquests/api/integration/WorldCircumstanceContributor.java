package dev.otectus.mcaquests.api.integration;

import dev.otectus.mcaquests.api.narrative.CircumstanceView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Contract for external mods that supply authoritative settlement/world circumstances or validate
 * whether a generated circumstance contradicts external simulation state.
 */
public interface WorldCircumstanceContributor {

    String contributorId();

    /**
     * Checks whether opening a generated circumstance would contradict this contributor's authoritative
     * state. Return non-empty reason to suppress the generated circumstance.
     */
    default Optional<String> contradictionReason(MinecraftServer server, ResourceLocation circumstanceType,
                                                 ResourceLocation dimension, OptionalInt settlementId) {
        return Optional.empty();
    }

    /** Optional hook to report current circumstance snapshots owned by this contributor. */
    default java.util.List<CircumstanceView> activeCircumstances(MinecraftServer server) {
        return java.util.List.of();
    }
}
