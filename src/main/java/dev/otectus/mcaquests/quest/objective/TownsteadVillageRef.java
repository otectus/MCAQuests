package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * A village as a world and an MCA village id together (1.8.2). MCA allocates village ids per world, so the id
 * alone is not a village: every Townstead objective that is about a settlement keys it this way.
 */
public record TownsteadVillageRef(ResourceLocation dimension, int villageId) {

    /** The giver's village frozen when the quest was accepted; empty for a quest accepted before 1.5.1. */
    public static Optional<TownsteadVillageRef> accepted(ActiveQuest active) {
        return active.villageId().isPresent()
                ? Optional.of(new TownsteadVillageRef(active.dimension(), active.villageId().getAsInt()))
                : Optional.empty();
    }

    /** The village's world, or {@code null} when that world is not loaded. */
    @Nullable
    public ServerLevel level(@Nullable MinecraftServer server) {
        return server == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    /** True when {@code dimension}/{@code id} is this village. */
    public boolean is(@Nullable ResourceLocation dimension, int id) {
        return this.villageId == id && this.dimension.equals(dimension);
    }
}
