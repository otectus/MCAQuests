package dev.otectus.mcaquests.narrative.profession;

import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ItemQualityAdapter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Extensible inspector for item quality, condition, maker provenance, and companion-mod
 * craftsmanship NBT data (Immersive series, Runic Skills, RPG Lore, external adapters, vanilla fallback).
 */
public final class ItemQualityRegistry {

    private ItemQualityRegistry() {
    }

    public static boolean isAnySpecializationModLoaded() {
        ModList mods = ModList.get();
        return mods != null && (mods.isLoaded("immersive_smithing")
                || mods.isLoaded("immersive_tanning")
                || mods.isLoaded("immersive_jewelry")
                || mods.isLoaded("immersive_brewing")
                || mods.isLoaded("immersive_wool")
                || mods.isLoaded("immersive_enchantment")
                || mods.isLoaded("runicskills")
                || mods.isLoaded("rpg_lore")
                || !IntegrationContracts.itemQualityAdapters().isEmpty());
    }

    public static QualitySnapshot inspect(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new QualitySnapshot(0, "none", 0.0, null, null, false, false, Set.of(), "empty");
        }
        // 1. Registered SPI adapters (future Lorecraft or custom third-party quality systems)
        for (ItemQualityAdapter adapter : IntegrationContracts.itemQualityAdapters()) {
            Optional<ItemQualityAdapter.QualityInspection> adapted = adapter.inspect(stack);
            if (adapted.isPresent()) {
                ItemQualityAdapter.QualityInspection qi = adapted.get();
                return new QualitySnapshot(
                        qi.score(),
                        qi.grade(),
                        qi.conditionRatio(),
                        qi.makerUuid(),
                        qi.makerName(),
                        qi.playerCrafted(),
                        true,
                        qi.provenanceTags(),
                        qi.providerId());
            }
        }

        double condition = computeCondition(stack);
        CompoundTag tag = stack.getTag();
        Set<String> props = new LinkedHashSet<>();
        if (stack.isEnchanted()) {
            props.add("enchanted");
        }
        if (stack.hasCustomHoverName()) {
            props.add("named");
        }

        if (tag != null) {
            // Immersive Smithing NBT
            if (tag.contains("immersive_smithing", Tag.TAG_COMPOUND)) {
                CompoundTag sm = tag.getCompound("immersive_smithing");
                int q = sm.contains("Quality", Tag.TAG_INT) ? sm.getInt("Quality")
                        : Math.max(sm.getInt("ForgeScore"), sm.getInt("AnvilScore"));
                boolean faulty = sm.getBoolean("Faulty");
                if (faulty) props.add("faulty");
                props.add("smithing");
                String grade = faulty ? "faulty" : gradeFromScore(q);
                return new QualitySnapshot(q, grade, condition, null, null, true, true, props, "immersive_smithing");
            }
            // Immersive Tanning NBT
            if (tag.contains("immersive_tanning", Tag.TAG_COMPOUND)) {
                CompoundTag tan = tag.getCompound("immersive_tanning");
                int work = tan.contains("Workmanship", Tag.TAG_INT) ? tan.getInt("Workmanship") : tan.getInt("Finish");
                UUID maker = tan.hasUUID("CrafterUUID") ? tan.getUUID("CrafterUUID") : null;
                String makerName = tan.getString("Crafter");
                props.add("tanning");
                return new QualitySnapshot(work, gradeFromScore(work), condition, maker,
                        makerName.isBlank() ? null : makerName,
                        maker != null || !makerName.isBlank(), true, props, "immersive_tanning");
            }
            // Immersive Jewelry NBT
            if (tag.contains("immersive_jewelry", Tag.TAG_COMPOUND)) {
                CompoundTag jw = tag.getCompound("immersive_jewelry");
                int score = Math.max(jw.getInt("Workmanship"),
                        Math.max(jw.getInt("CutQuality"), jw.getInt("SmithingQuality")));
                String makerName = jw.getString("Maker");
                props.add("jewelry");
                return new QualitySnapshot(score, gradeFromScore(score), condition, null,
                        makerName.isBlank() ? null : makerName,
                        !makerName.isBlank(), true, props, "immersive_jewelry");
            }
            // Immersive Brewing NBT
            if (tag.contains("immersive_brewing", Tag.TAG_COMPOUND)) {
                CompoundTag br = tag.getCompound("immersive_brewing");
                int q = br.getInt("Q");
                if (br.getBoolean("purified")) props.add("purified");
                UUID brewer = br.hasUUID("brewer") ? br.getUUID("brewer") : null;
                String brewerName = br.getString("brewerName");
                props.add("brewing");
                return new QualitySnapshot(q, gradeFromScore(q), condition, brewer,
                        brewerName.isBlank() ? null : brewerName,
                        brewer != null || !brewerName.isBlank(), true, props, "immersive_brewing");
            }
            // Immersive Wool NBT
            if (tag.contains("immersive_wool", Tag.TAG_COMPOUND)) {
                CompoundTag wool = tag.getCompound("immersive_wool");
                String grade = wool.getString("grade").toLowerCase(Locale.ROOT);
                int q = scoreFromGrade(grade);
                props.add("textile");
                return new QualitySnapshot(q, grade.isBlank() ? "standard" : grade, condition, null, null,
                        true, true, props, "immersive_wool");
            }
            // Runic Skills maker attribution NBT
            if (tag.getBoolean("runicskills.toolSmith") || tag.getBoolean("runicskills.weaponSmith")
                    || tag.contains("runicskills.bonusDurability")) {
                props.add("runic_smith");
                return new QualitySnapshot(75, "skilled", condition, null, null, true, true, props, "runicskills");
            }
            // RPG Lore codex tag
            if (tag.contains("lore_id", Tag.TAG_STRING)) {
                props.add("lore:" + tag.getString("lore_id"));
                if (tag.contains("lore_category", Tag.TAG_STRING)) {
                    props.add("lore_cat:" + tag.getString("lore_category"));
                }
                return new QualitySnapshot(80, "canonical", condition, null, null, false, true, props, "rpg_lore");
            }
        }

        // Vanilla fallback: enchantment & repair condition
        int vanillaScore = (int) Math.round(condition * 50.0) + (stack.isEnchanted() ? 30 : 0);
        return new QualitySnapshot(vanillaScore, gradeFromScore(vanillaScore), condition, null, null,
                false, false, props, "vanilla");
    }

    public static double computeCondition(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0,
                1.0 - ((double) stack.getDamageValue() / stack.getMaxDamage())));
    }

    public static String gradeFromScore(int score) {
        if (score >= 90) return "masterwork";
        if (score >= 70) return "fine";
        if (score >= 40) return "standard";
        return "rough";
    }

    private static int scoreFromGrade(String grade) {
        if (grade == null) return 50;
        return switch (grade.toLowerCase(Locale.ROOT)) {
            case "masterwork", "exquisite", "pristine", "perfect" -> 95;
            case "fine", "good", "high" -> 75;
            case "poor", "coarse", "rough", "faulty" -> 25;
            default -> 55;
        };
    }
}
