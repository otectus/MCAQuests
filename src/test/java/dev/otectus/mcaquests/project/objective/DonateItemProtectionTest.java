package dev.otectus.mcaquests.project.objective;

import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards {@link DonateItemObjective} item selection so worn armor, offhand items,
 * enchanted gear, named gear, and damaged items are never donated silently.
 */
class DonateItemProtectionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static Holder<Enchantment> protection() {
        return TestRegistries.datapackLookup().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.PROTECTION);
    }

    private static ServerPlayer inventoryOnlyPlayer() throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field access = unsafeType.getDeclaredField("theUnsafe");
        access.setAccessible(true);
        ServerPlayer player = (ServerPlayer) unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(access.get(null), ServerPlayer.class);
        player.setUUID(UUID.randomUUID());
        Field inventory = Player.class.getDeclaredField("inventory");
        inventory.setAccessible(true);
        inventory.set(player, new Inventory(player));
        return player;
    }

    @Test
    @DisplayName("protects worn, offhand, enchanted, custom-named, and damaged items while taking plain main-pack goods")
    void onlyPlainUndamagedMainInventoryItemsAreDonated() throws Exception {
        ServerPlayer player = inventoryOnlyPlayer();
        Inventory inv = player.getInventory();

        // Worn chestplate: never taken
        inv.armor.set(EquipmentSlot.CHEST.getIndex(), new ItemStack(Items.IRON_CHESTPLATE, 1));
        // Offhand: never taken
        inv.offhand.set(0, new ItemStack(Items.IRON_CHESTPLATE, 1));
        // Enchanted chestplate in main inventory: never taken
        ItemStack enchanted = new ItemStack(Items.IRON_CHESTPLATE, 1);
        enchanted.enchant(protection(), 1);
        inv.setItem(0, enchanted);
        // Custom-named chestplate in main inventory: never taken
        ItemStack named = new ItemStack(Items.IRON_CHESTPLATE, 1);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Heirloom Plate"));
        inv.setItem(1, named);
        // Damaged chestplate in main inventory: never taken
        ItemStack damaged = new ItemStack(Items.IRON_CHESTPLATE, 1);
        damaged.setDamageValue(10);
        inv.setItem(2, damaged);
        // Plain, undamaged chestplate in main inventory: eligible!
        inv.setItem(3, new ItemStack(Items.IRON_CHESTPLATE, 1));

        DonateItemObjective obj = new DonateItemObjective(
                new ItemTarget(Optional.of(Items.IRON_CHESTPLATE), Optional.empty()), 5, 0);
        SharedObjectiveProgress progress = new SharedObjectiveProgress();

        int taken = obj.contribute(player, progress, 0);
        assertEquals(1, taken);
        assertEquals(1, progress.count());
        assertEquals(1, progress.contributionOf(player.getUUID()));
        assertFalse(inv.armor.get(EquipmentSlot.CHEST.getIndex()).isEmpty(), "worn armor must remain untouched");
        assertFalse(inv.offhand.get(0).isEmpty(), "offhand must remain untouched");
        assertTrue(inv.getItem(0).isEnchanted(), "enchanted gear must remain untouched");
        assertEquals("Heirloom Plate", inv.getItem(1).getHoverName().getString());
        assertEquals(10, inv.getItem(2).getDamageValue(), "damaged gear must remain untouched");
        assertTrue(inv.getItem(3).isEmpty(), "plain main-pack chestplate should be consumed");
    }

    @Test
    @DisplayName("validate flags missing or conflicting item/tag targets")
    void validateFlagsInvalidTargets() {
        List<String> emptyErrors = new ArrayList<>();
        new DonateItemObjective(new ItemTarget(Optional.empty(), Optional.empty()), 1, 0)
                .validate(ResourceLocation.fromNamespaceAndPath("test", "proj"), "p1", 0, emptyErrors);
        assertFalse(emptyErrors.isEmpty());

        List<String> bothErrors = new ArrayList<>();
        new DonateItemObjective(new ItemTarget(Optional.of(Items.BREAD),
                Optional.of(net.minecraft.tags.ItemTags.PLANKS)), 1, 0)
                .validate(ResourceLocation.fromNamespaceAndPath("test", "proj"), "p1", 0, bothErrors);
        assertFalse(bothErrors.isEmpty());
    }
}
