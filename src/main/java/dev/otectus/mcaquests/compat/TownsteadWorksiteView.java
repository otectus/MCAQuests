package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * One Townstead worksite (1.8.2): an anchor that production orders are configured on.
 *
 * @param id        Townstead's worksite id, stable while the worksite exists; a removed and recreated
 *                  site gets a new one
 * @param villageId the MCA village Townstead files the worksite under, keyed with {@link #dimension()}
 * @param driver    the villager currently running it, when any
 */
public record TownsteadWorksiteView(long id, ResourceLocation binding, ResourceLocation dimension, BlockPos anchor,
                                    String name, OptionalInt villageId, Optional<UUID> driver, int orderCount) {

    public TownsteadWorksiteView {
        name = name == null ? "" : name;
        villageId = villageId == null ? OptionalInt.empty() : villageId;
        driver = driver == null ? Optional.empty() : driver;
    }

    /** True when Townstead files this worksite under the village {@code dimension}/{@code village}. */
    public boolean belongsTo(ResourceLocation village, int id) {
        return villageId.isPresent() && villageId.getAsInt() == id && dimension.equals(village);
    }
}
