package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.npc.NpcAutonomySavedData;
import dev.otectus.mcaquests.narrative.npc.NpcEndeavor;
import dev.otectus.mcaquests.narrative.npc.SimulationMode;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcAutonomyEngineTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("endeavors distinguish simulation mode, track duration, and survive NBT persistence")
    void endeavorPersistenceAndTiming() {
        NpcEndeavor e = new NpcEndeavor(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                ResourceLocation.fromNamespaceAndPath("mcaquests", "harvest_recovery"),
                "self_replenish",
                SimulationMode.ABSTRACT_OFFSCREEN,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                OptionalInt.of(2),
                1000L,
                6000L,
                0.75,
                "farmers_restocked",
                -25);

        assertFalse(e.isDueAt(6999L));
        assertTrue(e.isDueAt(7000L));

        NpcAutonomySavedData data = new NpcAutonomySavedData();
        data.put(e);
        assertTrue(data.hasActiveForCircumstance(e.circumstanceId()));
        assertTrue(data.hasActiveForNpc(e.npcUuid()));

        NpcAutonomySavedData reloaded = NpcAutonomySavedData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertEquals(1, reloaded.active().size());
        NpcEndeavor loaded = reloaded.active().get(0);
        assertEquals(SimulationMode.ABSTRACT_OFFSCREEN, loaded.simulationMode());
        assertEquals("farmers_restocked", loaded.outcomeTag());
        assertEquals(0.75, loaded.successChance());

        loaded.markCompleted(true, 7100L);
        reloaded.put(loaded);
        assertEquals(0, reloaded.active().size());
        assertFalse(reloaded.hasActiveForCircumstance(e.circumstanceId()));
    }
}
