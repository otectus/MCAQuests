package dev.otectus.mcaquests.compat;

import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * One production order on a worksite (1.8.2).
 *
 * <p><b>{@link #index()} is a position, not an identity.</b> Orders are a priority list the player
 * reorders freely, and Townstead's API publishes no durable order id and no completion receipt. So an
 * objective about an order re-evaluates what the order <em>says</em> -- output, mode, scope, pause state,
 * worker restriction -- on every pass, and never remembers "order 2". Matching a configuration is also
 * not production: nothing here proves an order made anything.
 *
 * <p>{@code kind}, {@code mode}, {@code scope} and {@code operation} are lowercase names of Townstead's own
 * enums and may gain values in a later Townstead.
 */
public record TownsteadOrderView(long worksiteId, int index, ResourceLocation output,
                                 Optional<ResourceLocation> product, String kind, String mode, int target,
                                 String scope, boolean paused, Optional<ResourceLocation> profession, int minRank,
                                 Optional<UUID> villager, String operation) {

    public TownsteadOrderView {
        product = product == null ? Optional.empty() : product;
        profession = profession == null ? Optional.empty() : profession;
        villager = villager == null ? Optional.empty() : villager;
        kind = kind == null ? "" : kind;
        mode = mode == null ? "" : mode;
        scope = scope == null ? "" : scope;
        operation = operation == null ? "" : operation;
    }

    /** True when this order makes {@code item}, as its output or as its named product. */
    public boolean makes(ResourceLocation item) {
        return output.equals(item) || product.map(item::equals).orElse(false);
    }
}
