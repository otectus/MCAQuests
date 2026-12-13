package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.profession.ItemPropertyRequirement;
import dev.otectus.mcaquests.narrative.profession.ItemQualityRegistry;
import dev.otectus.mcaquests.narrative.profession.QualitySnapshot;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemQualityRegistryTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("inspects Immersive Smithing, Tanning, Brewing, Wool and RunicSkills custom_data without linking those mods")
    void inspectsCompanionCustomDataTags() {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        CompoundTag sm = new CompoundTag();
        sm.putInt("Quality", 92);
        sm.putBoolean("Faulty", false);
        CompoundTag swordRoot = new CompoundTag();
        swordRoot.put("immersive_smithing", sm);
        CustomData.set(DataComponents.CUSTOM_DATA, sword, swordRoot);

        QualitySnapshot smSnap = ItemQualityRegistry.inspect(sword);
        assertTrue(smSnap.specializedDataPresent());
        assertEquals("masterwork", smSnap.grade());
        assertEquals(92, smSnap.qualityScore());
        assertEquals("immersive_smithing", smSnap.providerId());

        UUID crafter = UUID.randomUUID();
        ItemStack leather = new ItemStack(Items.LEATHER);
        CompoundTag tan = new CompoundTag();
        tan.putInt("Workmanship", 78);
        tan.putUUID("CrafterUUID", crafter);
        tan.putString("Crafter", "Elise");
        CompoundTag leatherRoot = new CompoundTag();
        leatherRoot.put("immersive_tanning", tan);
        CustomData.set(DataComponents.CUSTOM_DATA, leather, leatherRoot);

        QualitySnapshot tanSnap = ItemQualityRegistry.inspect(leather);
        assertEquals("fine", tanSnap.grade());
        assertEquals(crafter, tanSnap.makerUuid());

        ItemPropertyRequirement req = new ItemPropertyRequirement(70, 0.5, true, false, List.of("tanning"));
        assertTrue(req.matches(leather, crafter, "Elise"));
        assertFalse(req.matches(leather, UUID.randomUUID(), "OtherPlayer"));
    }

    @Test
    @DisplayName("gracefully evaluates vanilla condition and fallback when specialization tags are absent")
    void gracefulVanillaFallback() {
        ItemStack vanillaPick = new ItemStack(Items.IRON_PICKAXE);
        vanillaPick.setDamageValue(vanillaPick.getMaxDamage() / 2);

        QualitySnapshot snap = ItemQualityRegistry.inspect(vanillaPick);
        assertFalse(snap.specializedDataPresent());
        assertEquals("vanilla", snap.providerId());
        assertTrue(snap.conditionRatio() < 0.6);

        ItemPropertyRequirement condReq = new ItemPropertyRequirement(80, 0.8, true, false, List.of());
        assertFalse(condReq.matches(vanillaPick, UUID.randomUUID(), "Tester"));
        vanillaPick.setDamageValue(0);
        ItemPropertyRequirement looseReq = new ItemPropertyRequirement(0, 0.9, false, false, List.of());
        assertTrue(looseReq.matches(vanillaPick, UUID.randomUUID(), "Tester"));
    }
}
