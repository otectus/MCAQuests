package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/**
 * Extension contract allowing modpacks (such as a future Runecraft Core pack-rules API) to supply
 * balancing overrides, progression gating, and narrative weight multipliers without making MCA: Quests
 * depend on any specific pack.
 */
public interface PackRulesProvider {

    String providerId();

    default double archetypeWeightMultiplier(@Nullable ServerPlayer player, ResourceLocation archetypeId) {
        return 1.0;
    }

    default boolean allowArchetype(@Nullable ServerPlayer player, ResourceLocation archetypeId) {
        return true;
    }

    default double rewardScaleMultiplier(@Nullable ServerPlayer player, ResourceLocation questId) {
        return 1.0;
    }
}
