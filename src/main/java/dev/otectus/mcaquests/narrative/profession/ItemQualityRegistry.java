package dev.otectus.mcaquests.narrative.profession;

import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ItemProvenanceContract;
import dev.otectus.mcaquests.api.integration.ItemQualityAdapter;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Extensible inspector for 4D item quality, finish, traits, cuts/patterns, maker provenance,
 * inscriptions, heirloom identity, and companion-mod craftsmanship data components /
 * {@code minecraft:custom_data} tags (Immersive series, Runic Skills, RPG Lore, external SPI
 * adapters, vanilla fallback).
 */
public final class ItemQualityRegistry {

    public record CraftSpec(
            int minQuality,
            String minGrade,
            String requiredFinish,
            Set<String> requiredHideTraits,
            String requiredBindingTier,
            Set<String> allowedSubstituteReagents,
            boolean requireMakersMark,
            boolean requireInscription,
            boolean allowReproduction,
            boolean rejectFaulty) {

        public static final CraftSpec NONE = new CraftSpec(
                0, "", "", Set.of(), "", Set.of(), false, false, true, true);
    }

    private static final ResourceLocation IMMERSIVE_SMITHING_QUALITY =
            ResourceLocation.fromNamespaceAndPath("immersive_smithing", "quality");
    private static final ResourceLocation IMMERSIVE_SMITHING_MAKERS_MARK =
            ResourceLocation.fromNamespaceAndPath("immersive_smithing", "makers_mark");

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
                || mods.isLoaded("immersive_enchanting")
                || mods.isLoaded("immersive_apotheosis")
                || mods.isLoaded("immersive_spellcraft")
                || mods.isLoaded("runicskills")
                || mods.isLoaded("rpg_lore")
                || !IntegrationContracts.itemQualityAdapters().isEmpty()
                || !IntegrationContracts.provenanceContracts().isEmpty());
    }

    /**
     * Full 4-dimensional inspection consulting {@link IntegrationContracts#provenanceContracts()}
     * before falling back to suite data components &amp; {@code minecraft:custom_data} conventions
     * (Immersive Smithing/Tanning/Jewelry/Enchantment/Brewing/Wool, RPG Lore, Runic Skills, vanilla).
     */
    public static ItemProvenanceContract.ProvenanceSnapshot inspectProvenance(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return new ItemProvenanceContract.ProvenanceSnapshot(
                    0, "none", false, "", "", Set.of(), "", "",
                    null, null, List.of(), null, false, "empty");
        }
        for (ItemProvenanceContract contract : IntegrationContracts.provenanceContracts()) {
            Optional<ItemProvenanceContract.ProvenanceSnapshot> hit = contract.inspect(stack);
            if (hit.isPresent()) {
                return hit.get();
            }
        }
        CustomData customData = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = customData.isEmpty() ? null : customData.copyTag();
        @Nullable UUID rootArtifactUuid = readUuidAny(tag, "ArtifactUuid", "HeirloomUuid", "artifact_uuid");
        boolean rootReproduction = tag != null && (tag.getBoolean("Reproduction")
                || tag.getBoolean("isReproduction") || tag.getBoolean("mcaquests_reproduction"));

        QualitySnapshot smithingComp = inspectImmersiveSmithingComponents(stack, computeCondition(stack), new LinkedHashSet<>());
        if (smithingComp != null) {
            boolean faulty = "faulty".equalsIgnoreCase(smithingComp.grade())
                    || smithingComp.properties().contains("faulty");
            return new ItemProvenanceContract.ProvenanceSnapshot(
                    smithingComp.qualityScore(),
                    smithingComp.grade(),
                    faulty,
                    "",
                    "",
                    Set.of(),
                    "",
                    "",
                    smithingComp.makerUuid(),
                    smithingComp.makerName(),
                    readInscriptions(tag),
                    rootArtifactUuid,
                    rootReproduction,
                    "immersive_smithing");
        }

        if (tag != null) {
            // Immersive Smithing custom_data NBT
            if (tag.contains("immersive_smithing", Tag.TAG_COMPOUND)) {
                CompoundTag sm = tag.getCompound("immersive_smithing");
                int q = sm.contains("Quality", Tag.TAG_INT) ? sm.getInt("Quality")
                        : Math.max(sm.getInt("ForgeScore"), sm.getInt("AnvilScore"));
                boolean faulty = sm.getBoolean("Faulty") || sm.getBoolean("faulty");
                String rawGrade = sm.getString("Grade").toLowerCase(Locale.ROOT);
                String grade = faulty ? "faulty" : (rawGrade.isBlank() ? gradeFromScore(q) : rawGrade);
                UUID maker = readUuidAny(sm, "SmithUUID", "MakerUUID", "CrafterUUID", "maker_uuid");
                String makerName = firstNonBlank(sm, "SmithName", "MakerName", "Maker", "Mark", "MakersMark");
                List<String> lines = readInscriptions(sm);
                UUID artId = readUuidAny(sm, "ArtifactUuid", "HeirloomUuid");
                if (artId == null) artId = rootArtifactUuid;
                boolean repro = rootReproduction || sm.getBoolean("Reproduction") || sm.getBoolean("isReproduction");
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        q, grade, faulty, "", "", Set.of(), "", "",
                        maker, makerName, lines, artId, repro, "immersive_smithing");
            }
            // Immersive Tanning custom_data NBT
            if (tag.contains("immersive_tanning", Tag.TAG_COMPOUND)) {
                CompoundTag tan = tag.getCompound("immersive_tanning");
                int work = tan.contains("Workmanship", Tag.TAG_INT) ? tan.getInt("Workmanship") : tan.getInt("FinishScore");
                String finish = firstNonBlank(tan, "Finish", "finish", "LeatherFinish");
                Set<String> traits = readStringSet(tan, "HideTraits", "hide_traits", "Traits");
                boolean faulty = tan.getBoolean("Faulty");
                UUID maker = readUuidAny(tan, "CrafterUUID", "MakerUUID");
                String makerName = firstNonBlank(tan, "Crafter", "Maker");
                UUID artId = readUuidAny(tan, "ArtifactUuid", "HeirloomUuid");
                if (artId == null) artId = rootArtifactUuid;
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        work, faulty ? "faulty" : gradeFromScore(work), faulty, "",
                        finish == null ? "" : finish.toLowerCase(Locale.ROOT), traits, "", "",
                        maker, makerName, readInscriptions(tan), artId, rootReproduction, "immersive_tanning");
            }
            // Immersive Jewelry custom_data NBT (supports either "immersive_jewelry" or "JewelryNbt")
            CompoundTag jw = tag.contains("immersive_jewelry", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_jewelry")
                    : (tag.contains("JewelryNbt", Tag.TAG_COMPOUND) ? tag.getCompound("JewelryNbt") : null);
            if (jw != null) {
                int score = Math.max(jewelryScore(jw, "Workmanship"),
                        Math.max(jewelryScore(jw, "CutQuality"), jewelryScore(jw, "SmithingQuality")));
                boolean faulty = jw.getBoolean("Faulty") || jw.getBoolean("Cracked");
                String cut = firstNonBlank(jw, "CutStyle", "Cut", "Setting", "SettingType");
                UUID maker = readUuidAny(jw, "MakerUUID", "CrafterUUID");
                String makerName = firstNonBlank(jw, "Maker", "MakerName");
                UUID artId = readUuidAny(jw, "ArtifactUuid", "HeirloomUuid");
                if (artId == null) artId = rootArtifactUuid;
                boolean repro = rootReproduction || jw.getBoolean("Reproduction");
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        score, faulty ? "faulty" : gradeFromScore(score), faulty, "",
                        "", Set.of(), cut == null ? "" : cut.toLowerCase(Locale.ROOT), "",
                        maker, makerName, readInscriptions(jw), artId, repro, "immersive_jewelry");
            }
            // Immersive Enchantment custom_data NBT
            CompoundTag enc = tag.contains("immersive_enchantment", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_enchantment")
                    : (tag.contains("immersive_enchanting", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_enchanting") : null);
            if (enc != null) {
                int score = Math.max(enc.getInt("Quality"), enc.getInt("RitualScore"));
                String bindingTier = firstNonBlank(enc, "BindingTier", "Tier", "QualityTier");
                String normalizedTier = bindingTier == null ? "" : bindingTier.toLowerCase(Locale.ROOT);
                boolean broken = "failed".equals(normalizedTier) || "shattered".equals(normalizedTier) || enc.getBoolean("Faulty");
                UUID maker = readUuidAny(enc, "EnchanterUUID", "MakerUUID");
                String makerName = firstNonBlank(enc, "Enchanter", "Maker");
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        score, broken ? normalizedTier : gradeFromScore(score), broken, normalizedTier,
                        "", Set.of(), "", "", maker, makerName, List.of(),
                        rootArtifactUuid, rootReproduction, "immersive_enchantment");
            }
            // Immersive Brewing custom_data NBT
            if (tag.contains("immersive_brewing", Tag.TAG_COMPOUND)) {
                CompoundTag br = tag.getCompound("immersive_brewing");
                int q = br.getInt("Q");
                UUID brewer = readUuidAny(br, "brewer", "BrewerUUID");
                String brewerName = firstNonBlank(br, "brewerName", "Brewer");
                Set<String> subs = readStringSet(br, "SubstituteReagents", "substitutes", "ReagentSubstitutes");
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        q, gradeFromScore(q), br.getBoolean("Faulty"), "", "",
                        subs, "", "", brewer, brewerName, List.of(),
                        rootArtifactUuid, rootReproduction, "immersive_brewing");
            }
            // Immersive Wool custom_data NBT
            if (tag.contains("immersive_wool", Tag.TAG_COMPOUND)) {
                CompoundTag wool = tag.getCompound("immersive_wool");
                String grade = wool.getString("grade").toLowerCase(Locale.ROOT);
                int q = scoreFromGrade(grade);
                String pattern = firstNonBlank(wool, "pattern", "Pattern", "weave");
                String shade = firstNonBlank(wool, "shade", "DyeShade");
                UUID maker = readUuidAny(wool, "MakerUUID", "WeaverUUID");
                String makerName = firstNonBlank(wool, "weaver", "Maker");
                String combinedPattern = pattern != null ? pattern.toLowerCase(Locale.ROOT)
                        : (shade != null ? shade.toLowerCase(Locale.ROOT) : "");
                return new ItemProvenanceContract.ProvenanceSnapshot(
                        q, grade.isBlank() ? "standard" : grade, "faulty".equals(grade), "",
                        shade == null ? "" : shade.toLowerCase(Locale.ROOT), Set.of(), "", combinedPattern,
                        maker, makerName, readInscriptions(wool), rootArtifactUuid, rootReproduction, "immersive_wool");
            }
        }

        QualitySnapshot basic = inspect(stack);
        return new ItemProvenanceContract.ProvenanceSnapshot(
                basic.qualityScore(),
                basic.grade(),
                "faulty".equalsIgnoreCase(basic.grade()),
                "",
                "",
                Set.of(),
                "",
                "",
                basic.makerUuid(),
                basic.makerName(),
                readInscriptions(tag),
                rootArtifactUuid,
                rootReproduction,
                basic.providerId());
    }

    /**
     * Non-destructive mismatch diagnosis explaining why an item cannot satisfy a commission spec
     * without confiscating or destroying the item.
     */
    public static Optional<Component> diagnoseMismatch(ItemStack stack, CraftSpec spec) {
        if (stack == null || stack.isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.empty"));
        }
        ItemProvenanceContract.ProvenanceSnapshot snap = inspectProvenance(stack);
        if (spec.rejectFaulty() && snap.faulty()) {
            String tier = snap.enchantBindingTier();
            if ("failed".equals(tier) || "shattered".equals(tier)) {
                return Optional.of(Component.translatable("mcaquests.commission.refusal.failed_enchant", tier));
            }
            return Optional.of(Component.translatable("mcaquests.commission.refusal.faulty"));
        }
        if (!spec.allowReproduction() && snap.reproduction()) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.reproduction"));
        }
        if (spec.minQuality() > 0 && snap.qualityScore() < spec.minQuality()) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.quality",
                    snap.qualityScore(), spec.minQuality()));
        }
        if (spec.minGrade() != null && !spec.minGrade().isBlank()
                && gradeRank(snap.grade()) < gradeRank(spec.minGrade())) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.grade",
                    snap.grade(), spec.minGrade()));
        }
        if (spec.requiredFinish() != null && !spec.requiredFinish().isBlank()
                && !spec.requiredFinish().equalsIgnoreCase(snap.finish())) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.finish",
                    spec.requiredFinish()));
        }
        if (spec.requiredHideTraits() != null && !spec.requiredHideTraits().isEmpty()) {
            for (String trait : spec.requiredHideTraits()) {
                if (!snap.hideTraits().contains(trait.toLowerCase(Locale.ROOT))) {
                    return Optional.of(Component.translatable("mcaquests.commission.refusal.hide_trait", trait));
                }
            }
        }
        if (spec.requiredBindingTier() != null && !spec.requiredBindingTier().isBlank()
                && !spec.requiredBindingTier().equalsIgnoreCase(snap.enchantBindingTier())) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.binding_tier",
                    spec.requiredBindingTier()));
        }
        if (spec.allowedSubstituteReagents() != null && !spec.allowedSubstituteReagents().isEmpty()
                && "immersive_brewing".equals(snap.providerId())) {
            for (String used : snap.hideTraits()) {
                if (!spec.allowedSubstituteReagents().contains(used)) {
                    return Optional.of(Component.translatable("mcaquests.commission.refusal.reagent", used));
                }
            }
        }
        if (spec.requireMakersMark() && snap.makerUuid() == null
                && (snap.makerName() == null || snap.makerName().isBlank())) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.makers_mark"));
        }
        if (spec.requireInscription() && snap.inscriptionLines().isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.commission.refusal.inscription"));
        }
        return Optional.empty();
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
        Set<String> props = new LinkedHashSet<>();
        if (stack.isEnchanted()) {
            props.add("enchanted");
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            props.add("named");
        }

        // 2. Immersive Smithing 1.21.1 typed data components (reflective so no compile dependency exists)
        QualitySnapshot smithingComp = inspectImmersiveSmithingComponents(stack, condition, props);
        if (smithingComp != null) {
            return smithingComp;
        }

        // 3. Companion-mod custom_data NBT payloads (Runic Skills, RPG Lore, Immersive legacy/custom_data)
        CustomData customData = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = customData.isEmpty() ? null : customData.copyTag();
        if (tag != null) {
            // Immersive Smithing custom_data fallback
            if (tag.contains("immersive_smithing", Tag.TAG_COMPOUND)) {
                CompoundTag sm = tag.getCompound("immersive_smithing");
                int q = sm.contains("Quality", Tag.TAG_INT) ? sm.getInt("Quality")
                        : Math.max(sm.getInt("ForgeScore"), sm.getInt("AnvilScore"));
                boolean faulty = sm.getBoolean("Faulty") || sm.getBoolean("faulty");
                if (faulty) props.add("faulty");
                props.add("smithing");
                UUID maker = readUuidAny(sm, "SmithUUID", "MakerUUID", "CrafterUUID");
                String makerName = firstNonBlank(sm, "SmithName", "MakerName", "Maker", "Mark");
                if (maker != null || makerName != null) props.add("makers_mark");
                String grade = faulty ? "faulty" : gradeFromScore(q);
                return new QualitySnapshot(q, grade, condition, maker, makerName, true, true, props, "immersive_smithing");
            }
            // Immersive Tanning custom_data
            if (tag.contains("immersive_tanning", Tag.TAG_COMPOUND)) {
                CompoundTag tan = tag.getCompound("immersive_tanning");
                int work = tan.contains("Workmanship", Tag.TAG_INT) ? tan.getInt("Workmanship") : tan.getInt("FinishScore");
                UUID maker = readUuidAny(tan, "CrafterUUID", "MakerUUID");
                String makerName = firstNonBlank(tan, "Crafter", "Maker");
                props.add("tanning");
                String finish = firstNonBlank(tan, "Finish", "finish");
                if (finish != null) props.add("finish:" + finish.toLowerCase(Locale.ROOT));
                for (String t : readStringSet(tan, "HideTraits", "hide_traits", "Traits")) {
                    props.add("trait:" + t);
                }
                return new QualitySnapshot(work, gradeFromScore(work), condition, maker,
                        makerName, maker != null || makerName != null, true, props, "immersive_tanning");
            }
            // Immersive Jewelry custom_data
            CompoundTag jw = tag.contains("immersive_jewelry", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_jewelry")
                    : (tag.contains("JewelryNbt", Tag.TAG_COMPOUND) ? tag.getCompound("JewelryNbt") : null);
            if (jw != null) {
                int score = Math.max(jewelryScore(jw, "Workmanship"),
                        Math.max(jewelryScore(jw, "CutQuality"), jewelryScore(jw, "SmithingQuality")));
                boolean faulty = jw.getBoolean("Faulty");
                UUID maker = readUuidAny(jw, "MakerUUID", "CrafterUUID");
                String makerName = firstNonBlank(jw, "MakerName", "Maker");
                props.add("jewelry");
                if (faulty) props.add("faulty");
                return new QualitySnapshot(score, faulty ? "faulty" : gradeFromScore(score), condition, maker,
                        makerName, maker != null || makerName != null, true, props, "immersive_jewelry");
            }
            // Immersive Brewing custom_data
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
            // Immersive Wool custom_data
            if (tag.contains("immersive_wool", Tag.TAG_COMPOUND)) {
                CompoundTag wool = tag.getCompound("immersive_wool");
                String grade = wool.getString("grade").toLowerCase(Locale.ROOT);
                int q = scoreFromGrade(grade);
                props.add("textile");
                String shade = firstNonBlank(wool, "shade", "DyeShade");
                if (shade != null) props.add("shade:" + shade.toLowerCase(Locale.ROOT));
                return new QualitySnapshot(q, grade.isBlank() ? "standard" : grade, condition, null, null,
                        true, true, props, "immersive_wool");
            }
            // Immersive Enchantment custom_data
            CompoundTag enc = tag.contains("immersive_enchantment", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_enchantment")
                    : (tag.contains("immersive_enchanting", Tag.TAG_COMPOUND)
                    ? tag.getCompound("immersive_enchanting") : null);
            if (enc != null) {
                int score = Math.max(enc.getInt("Quality"), enc.getInt("RitualScore"));
                String tier = firstNonBlank(enc, "BindingTier", "Tier");
                props.add("enchanting");
                if (tier != null) props.add("tier:" + tier.toLowerCase(Locale.ROOT));
                boolean broken = tier != null && ("failed".equalsIgnoreCase(tier) || "shattered".equalsIgnoreCase(tier));
                return new QualitySnapshot(score, broken ? tier.toLowerCase(Locale.ROOT) : gradeFromScore(score),
                        condition, readUuidAny(enc, "EnchanterUUID", "MakerUUID"),
                        firstNonBlank(enc, "Enchanter", "Maker"), true, true, props, "immersive_enchantment");
            }
            // Runic Skills maker attribution NBT in minecraft:custom_data
            if (tag.getBoolean("runicskills.toolSmith") || tag.getBoolean("runicskills.weaponSmith")
                    || tag.contains("runicskills.bonusDurability")) {
                props.add("runic_smith");
                return new QualitySnapshot(75, "skilled", condition, null, null, true, true, props, "runicskills");
            }
            // RPG Lore codex tag in minecraft:custom_data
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

    @Nullable
    private static QualitySnapshot inspectImmersiveSmithingComponents(ItemStack stack,
                                                                      double condition,
                                                                      Set<String> props) {
        DataComponentType<?> qualityType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(IMMERSIVE_SMITHING_QUALITY);
        Object qualityValue = qualityType == null ? null : stack.get(qualityType);
        DataComponentType<?> markType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(IMMERSIVE_SMITHING_MAKERS_MARK);
        Object markValue = markType == null ? null : stack.get(markType);
        if (qualityValue == null && markValue == null) {
            return null;
        }

        int score = 0;
        boolean faulty = false;
        if (qualityValue != null) {
            int overall = callInt(qualityValue, "overallScore", -1);
            int forge = callInt(qualityValue, "forgeScore", 0);
            int anvil = callInt(qualityValue, "anvilScore", 0);
            score = overall >= 0 ? overall : Math.max(forge, anvil);
            faulty = callBool(qualityValue, "faulty");
            if (faulty) props.add("faulty");
        }

        UUID makerUuid = null;
        String makerName = null;
        boolean signed = false;
        if (markValue != null) {
            signed = callBool(markValue, "signed");
            Object idVal = callObj(markValue, "smithId");
            if (idVal instanceof UUID u) makerUuid = u;
            Object nameVal = callObj(markValue, "smithName");
            if (nameVal instanceof String s && !s.isBlank()) makerName = s;
            if (signed || makerUuid != null || makerName != null) {
                props.add("makers_mark");
            }
        }
        props.add("smithing");
        String grade = faulty ? "faulty" : (qualityValue != null ? gradeFromScore(score) : "signed");
        if (qualityValue == null) {
            score = signed ? 65 : 50;
        }
        return new QualitySnapshot(score, grade, condition, makerUuid, makerName,
                signed || makerUuid != null || makerName != null || qualityValue != null,
                true, props, "immersive_smithing");
    }

    private static int callInt(Object target, String method, int fallback) {
        Object out = callObj(target, method);
        return out instanceof Number n ? n.intValue() : fallback;
    }

    private static boolean callBool(Object target, String method) {
        Object out = callObj(target, method);
        return out instanceof Boolean b && b;
    }

    @Nullable
    private static Object callObj(Object target, String method) {
        try {
            Method m = target.getClass().getMethod(method);
            return m.invoke(target);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    // Jewelry writes normalized floats. Preserve legacy whole-number datapack scores.
    static int jewelryScore(CompoundTag tag, String key) {
        double value = tag.getDouble(key);
        if ((tag.contains(key, Tag.TAG_FLOAT) || tag.contains(key, Tag.TAG_DOUBLE)) && value <= 1.0) {
            value *= 100.0;
        }
        return (int) Math.round(Math.max(0.0, Math.min(100.0, value)));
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
        if (score >= 35) return "standard";
        return "crude";
    }

    public static int gradeRank(@Nullable String grade) {
        if (grade == null || grade.isBlank()) return 0;
        return switch (grade.toLowerCase(Locale.ROOT)) {
            case "masterwork", "exquisite", "pristine", "perfect" -> 4;
            case "fine", "good", "high", "skilled", "canonical" -> 3;
            case "standard", "stable" -> 2;
            case "crude", "rough", "coarse", "poor", "flawed" -> 1;
            default -> 0;
        };
    }

    private static int scoreFromGrade(String grade) {
        if (grade == null) return 50;
        return switch (grade.toLowerCase(Locale.ROOT)) {
            case "masterwork", "exquisite", "pristine", "perfect" -> 95;
            case "fine", "good", "high" -> 75;
            case "poor", "coarse", "rough", "crude", "faulty" -> 25;
            default -> 55;
        };
    }

    @Nullable
    private static UUID readUuidAny(@Nullable CompoundTag tag, String... keys) {
        if (tag == null) return null;
        for (String key : keys) {
            if (tag.hasUUID(key)) {
                return tag.getUUID(key);
            }
            if (tag.contains(key, Tag.TAG_STRING)) {
                try {
                    return UUID.fromString(tag.getString(key));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return null;
    }

    @Nullable
    private static String firstNonBlank(@Nullable CompoundTag tag, String... keys) {
        if (tag == null) return null;
        for (String key : keys) {
            if (tag.contains(key, Tag.TAG_STRING)) {
                String v = tag.getString(key);
                if (!v.isBlank()) {
                    return v;
                }
            }
        }
        return null;
    }

    private static Set<String> readStringSet(@Nullable CompoundTag tag, String... keys) {
        Set<String> out = new LinkedHashSet<>();
        if (tag == null) return out;
        for (String key : keys) {
            if (tag.contains(key, Tag.TAG_LIST)) {
                ListTag list = tag.getList(key, Tag.TAG_STRING);
                for (int i = 0; i < list.size(); i++) {
                    String s = list.getString(i).trim().toLowerCase(Locale.ROOT);
                    if (!s.isBlank()) out.add(s);
                }
            } else if (tag.contains(key, Tag.TAG_STRING)) {
                for (String s : tag.getString(key).split(",")) {
                    String clean = s.trim().toLowerCase(Locale.ROOT);
                    if (!clean.isBlank()) out.add(clean);
                }
            }
        }
        return out;
    }

    private static List<String> readInscriptions(@Nullable CompoundTag tag) {
        if (tag == null) return List.of();
        List<String> lines = new ArrayList<>(3);
        if (tag.contains("Inscriptions", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Inscriptions", Tag.TAG_STRING);
            for (int i = 0; i < Math.min(3, list.size()); i++) {
                String line = list.getString(i);
                if (!line.isBlank()) lines.add(line);
            }
        }
        for (int i = 1; i <= 3 && lines.size() < 3; i++) {
            String key = "Inscription" + i;
            if (tag.contains(key, Tag.TAG_STRING)) {
                String line = tag.getString(key);
                if (!line.isBlank()) lines.add(line);
            }
        }
        return List.copyOf(lines);
    }
}
