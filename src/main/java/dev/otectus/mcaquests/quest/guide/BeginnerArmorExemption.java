package dev.otectus.mcaquests.quest.guide;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/**
 * Shared skill-gate exemption contract for starter/early-game grass and woven fiber armor
 * ("Woven Guard", Runecraft §15): ensures actual equip behavior, Runic Skills requirement inference,
 * and quest tooltips agree unanimously.
 */
public final class BeginnerArmorExemption {

    private BeginnerArmorExemption() {
    }

    public static boolean isBeginnerWovenArmor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) {
            return false;
        }
        String full = key.toString().toLowerCase(Locale.ROOT);
        String path = key.getPath().toLowerCase(Locale.ROOT);
        boolean wovenMaterial = path.contains("grass")
                || path.contains("plant_fiber")
                || path.contains("fiber_")
                || path.contains("woven")
                || path.contains("straw_")
                || full.contains("woven_guard");
        if (!wovenMaterial) {
            return false;
        }
        if (stack.getItem() instanceof ArmorItem) {
            return true;
        }
        return path.contains("helmet") || path.contains("chestplate") || path.contains("leggings")
                || path.contains("boots") || path.contains("tunic") || path.contains("hood")
                || path.contains("cap") || path.contains("guard");
    }

    /** True when {@code stack} must never be blocked by Runic Skills armor-level gates. */
    public static boolean isExemptFromSkillGate(ItemStack stack) {
        return isBeginnerWovenArmor(stack);
    }

    /** Tooltip/UI verdict agreeing with equip and Runic Skills inference. */
    public static int inferredRequiredSkillLevel(ItemStack stack, int defaultSkillRequirement) {
        return isExemptFromSkillGate(stack) ? 0 : Math.max(0, defaultSkillRequirement);
    }
}
