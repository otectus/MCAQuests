package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Extension contract for business, supplier, and market-route integrations (e.g. future MCA: Commerce).
 */
public interface CommerceContractProvider {

    record MarketConditionView(ResourceLocation settlementOrRegion, ResourceLocation commodityId,
                               double priceMultiplier, boolean shortage) {
    }

    String providerId();

    List<MarketConditionView> marketConditions(MinecraftServer server);

    boolean registerTradeAgreement(ServerPlayer player, UUID partnerNpcUuid, String agreementId);

    default Optional<String> businessRoleOf(ServerPlayer player) {
        return Optional.empty();
    }
}
