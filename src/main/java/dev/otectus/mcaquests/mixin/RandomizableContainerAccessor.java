package dev.otectus.mcaquests.mixin;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import javax.annotation.Nullable;

/**
 * Exposes {@code RandomizableContainerBlockEntity#lootTable} so {@code VillageFoodReader} can
 * detect unrolled loot chests in O(1) with zero {@code CompoundTag} allocation on 1.20.1 (MQ-009).
 */
@Mixin(RandomizableContainerBlockEntity.class)
public interface RandomizableContainerAccessor {

    @Nullable
    @Accessor("lootTable")
    ResourceLocation mcaquests$getLootTable();
}
