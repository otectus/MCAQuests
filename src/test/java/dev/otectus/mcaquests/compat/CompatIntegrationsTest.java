package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.WorldChronicleProvider;
import dev.otectus.mcaquests.api.narrative.HistoricalRecordView;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompatIntegrationsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("contract-only future providers report absent cleanly and upgrade honestly when SPI registers")
    void futureContractHonestStatus() {
        CompatRegistry registry = CompatRegistry.get();
        registry.clearForTest();
        CompatRegistry.bootstrap();

        assertEquals(CompatStatus.ABSENT, registry.provider("mca_activities").orElseThrow().status());
        assertEquals(CompatStatus.ABSENT, registry.provider("mca_commerce").orElseThrow().status());
        assertEquals(CompatStatus.ABSENT, registry.provider("runic_chronicles").orElseThrow().status());
        assertEquals(CompatStatus.ABSENT, registry.provider("runecraft_core").orElseThrow().status());

        List<HistoricalRecordView> captured = new ArrayList<>();
        IntegrationContracts.registerChronicleProvider(new WorldChronicleProvider() {
            @Override
            public String providerId() {
                return "test:chronicle";
            }

            @Override
            public void publishRecord(MinecraftServer server, HistoricalRecordView record) {
                captured.add(record);
            }
        });
        assertEquals(CompatStatus.PARTIAL, registry.provider("runic_chronicles").orElseThrow().status());
        assertTrue(registry.provider("runic_chronicles").orElseThrow().has("contract"));
        assertTrue(captured.isEmpty());
        registry.clearForTest();
        CompatRegistry.bootstrap();
    }
}
