package dev.otectus.mcaquests.api.integration;

import dev.otectus.mcaquests.api.narrative.HistoricalRecordView;
import net.minecraft.server.MinecraftServer;

/**
 * Extension contract for external chronicle/history consumers (live via Townstead Chronicles when
 * installed, or a future dedicated Runic Chronicles mod).
 */
public interface WorldChronicleProvider {

    String providerId();

    void publishRecord(MinecraftServer server, HistoricalRecordView record);
}
