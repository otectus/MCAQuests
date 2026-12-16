package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Immutable client-side read-only view of a synced world chronicle record (2.0.0).
 */
public record ClientChronicleView(
        UUID recordId,
        long gameTime,
        ResourceLocation dimension,
        int settlementId,
        Component settlementName,
        String significance,
        String reliability,
        String category,
        Component summary,
        String sourceModId) {

    public boolean isFact() {
        return "confirmed_fact".equals(reliability) || "witnessed_account".equals(reliability);
    }

    public boolean isRumor() {
        return "rumor".equals(reliability) || "hearsay".equals(reliability);
    }
}
