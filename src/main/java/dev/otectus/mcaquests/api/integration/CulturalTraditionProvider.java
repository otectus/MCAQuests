package dev.otectus.mcaquests.api.integration;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.OptionalInt;

/**
 * Extension contract for regional customs, festivals, ceremonies, and cultural obligations
 * (e.g. future MCA: Traditions).
 */
public interface CulturalTraditionProvider {

    record TraditionEventView(ResourceLocation traditionId, String kind, OptionalInt settlementId,
                              long startsAtTick, long endsAtTick) {
    }

    String providerId();

    List<TraditionEventView> upcomingOrActiveTraditions(MinecraftServer server, ResourceLocation dimension,
                                                        OptionalInt settlementId);
}
