package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.npc.MotivationCategory;
import dev.otectus.mcaquests.narrative.npc.NpcMemoryEntry;
import dev.otectus.mcaquests.narrative.npc.NpcMotivationEngine;
import dev.otectus.mcaquests.narrative.npc.NpcNarrativeProfile;
import dev.otectus.mcaquests.narrative.npc.NpcProfileSavedData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcMotivationEngineTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("derives distinct motivations for youths, artisans, clergy, and anxious villagers")
    void derivesDistinctMotivations() {
        NpcNarrativeProfile youth = new NpcNarrativeProfile(UUID.randomUUID());
        NpcMotivationEngine.deriveFromTraitsPure(youth, "minecraft:none", "kind", "teen", 5, false, 100L);
        assertTrue(youth.motivations().stream().anyMatch(m ->
                m.category() == MotivationCategory.PROFESSIONAL_AMBITION
                        && "seek_apprenticeship".equals(m.goalKey())));

        NpcNarrativeProfile smith = new NpcNarrativeProfile(UUID.randomUUID());
        NpcMotivationEngine.deriveFromTraitsPure(smith, "minecraft:weaponsmith", "ambitious", "adult", 0, true, 100L);
        assertTrue(smith.motivations().stream().anyMatch(m ->
                "craft_masterwork_and_train".equals(m.goalKey())));

        NpcNarrativeProfile priest = new NpcNarrativeProfile(UUID.randomUUID());
        NpcMotivationEngine.deriveFromTraitsPure(priest, "minecraft:cleric", "gloomy", "adult", -8, true, 100L);
        assertTrue(priest.motivations().stream().anyMatch(m ->
                m.category() == MotivationCategory.RELIGIOUS_INTEREST));
        assertTrue(priest.motivations().stream().anyMatch(m ->
                m.category() == MotivationCategory.SAFETY_FEAR));
    }

    @Test
    @DisplayName("npc memories update bounded trust scores and survive NBT round-trips")
    void memoriesAndTrustRoundTrip() {
        UUID npc = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        NpcProfileSavedData data = new NpcProfileSavedData();
        NpcNarrativeProfile p = data.getOrCreate(npc);
        NpcMotivationEngine.deriveFromTraitsPure(p, "minecraft:farmer", "friendly", "adult", 5, true, 500L);
        p.recordMemory(new NpcMemoryEntry(600L, player, "helped", 20, "mcaquests.memory.helped"));
        p.recordMemory(new NpcMemoryEntry(700L, player, "abandoned", -5, "mcaquests.memory.abandoned"));

        NpcProfileSavedData reloaded = NpcProfileSavedData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY));
        NpcNarrativeProfile lp = reloaded.get(npc).orElseThrow();
        assertEquals(15, lp.trustFor(player));
        assertEquals(2, lp.memories().size());
        assertTrue(lp.motivations().size() >= 1);
    }
}
