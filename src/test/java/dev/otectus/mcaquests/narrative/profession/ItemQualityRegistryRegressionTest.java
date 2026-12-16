package dev.otectus.mcaquests.narrative.profession;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemQualityRegistryRegressionTest {
    @Test
    void preservesBoundaryValues() {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putFloat("Workmanship", 0.86f);
        assertEquals(86, ItemQualityRegistry.jewelryScore(tag, "Workmanship"));
        tag.putInt("CutQuality", 1);
        assertEquals(1, ItemQualityRegistry.jewelryScore(tag, "CutQuality"));
        tag.putFloat("CutQuality", 1f);
        assertEquals(100, ItemQualityRegistry.jewelryScore(tag, "CutQuality"));
    }
}
