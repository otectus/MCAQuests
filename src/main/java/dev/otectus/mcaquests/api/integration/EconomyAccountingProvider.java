package dev.otectus.mcaquests.api.integration;

import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Abstraction for authoritative currency and treasury accounting.
 */
public interface EconomyAccountingProvider {

    String providerId();

    long getBalance(ServerPlayer player, String currencyId);

    boolean debit(ServerPlayer player, String currencyId, long amount, String reason);

    boolean credit(ServerPlayer player, String currencyId, long amount, String reason);

    default Optional<String> currencyDisplayName(String currencyId) {
        return Optional.empty();
    }
}
