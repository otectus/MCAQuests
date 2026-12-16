package dev.otectus.mcaquests.api.integration;

import dev.otectus.mcaquests.api.economy.MarketQuantities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Optional;

/**
 * SPI reading the four conserved market quantities from an external settlement stock or realm economy
 * provider (MCA: Kingdoms Living Realms, Townstead, or MCA: Commerce) (Runecraft §05 / §16).
 *
 * <p>When no provider is bound, MCA: Quests disables dynamic pricing and operates fixed-budget standalone rewards.
 */
public interface EconomyMarketContract {

    String providerId();

    default boolean isDynamicPricingEnabled() {
        return true;
    }

    Optional<MarketQuantities> readQuantities(MinecraftServer server,
                                              SettlementIdentityRef settlement,
                                              ResourceLocation commodityId);

    default boolean commitStockDelta(MinecraftServer server,
                                     SettlementIdentityRef settlement,
                                     ResourceLocation commodityId,
                                     int stockDelta,
                                     String reason) {
        return false;
    }

    default boolean commitEscrowDelta(MinecraftServer server,
                                      SettlementIdentityRef settlement,
                                      long escrowDelta,
                                      String reason) {
        return false;
    }
}
