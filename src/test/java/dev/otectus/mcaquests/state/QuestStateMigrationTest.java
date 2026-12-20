package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests versioned player-state inspection, read-only quarantine, and lossless/legacy stack migration (T1.1). */
class QuestStateMigrationTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static HolderLookup.Provider registries() {
        return TestRegistries.datapackLookup();
    }

    @Test
    @DisplayName("absent, v1, v2, and v3 roots decode cleanly and write schema v3")
    void supportedVersionsDecodeAndUpgradeToV3() {
        ResourceLocation questId = ResourceLocation.fromNamespaceAndPath("mcaquests", "wheat_request");
        UUID giver = UUID.randomUUID();
        PlayerQuestData seed = new PlayerQuestData();
        seed.add(ActiveQuest.create(questId, giver, Component.literal("Bram"),
                ResourceLocation.withDefaultNamespace("farmer"), ResourceLocation.withDefaultNamespace("overworld"),
                100L, 1, null));
        seed.addKnowledgeFlag("flag_alpha");

        for (Integer version : new Integer[]{null, 1, 2, 3}) {
            CompoundTag raw = seed.save(registries());
            if (version == null) {
                raw.remove("schema_version");
            } else {
                raw.putInt("schema_version", version);
            }
            PlayerQuestData loaded = new PlayerQuestData();
            assertTrue(loaded.loadChecked(registries(), raw, true));
            assertFalse(loaded.isReadOnlyPreserved());
            assertEquals(version == null ? 1 : version, loaded.loadedSchemaVersion());
            assertEquals(1, loaded.activeCount());
            assertTrue(loaded.hasKnowledgeFlag("flag_alpha"));
            assertEquals(PlayerQuestData.SCHEMA_VERSION, loaded.save(registries()).getInt("schema_version"));
        }
    }

    @Test
    @DisplayName("future schema root is quarantined read-only, preserved verbatim on save, and rejects mutations")
    void futureSchemaPreservedVerbatimReadOnly() {
        CompoundTag future = new CompoundTag();
        future.putInt("schema_version", 99);
        future.putString("future_feature_blob", "preserve_me");
        future.putLong("future_counter", 4242L);

        PlayerQuestData data = new PlayerQuestData();
        assertFalse(data.loadChecked(registries(), future, true));
        assertTrue(data.isReadOnlyPreserved());
        assertFalse(data.isEmpty(), "quarantined root must report non-empty so ForgeCapsMigration never overwrites it");
        assertEquals(99, data.loadedSchemaVersion());
        assertTrue(data.incompatibleRootReason().orElse("").contains("future_schema_version:99"));
        assertTrue(data.consumeReadOnlyWarning(), "operator warning fires once");
        assertFalse(data.consumeReadOnlyWarning(), "operator warning does not repeat");

        data.addKnowledgeFlag("should_not_mutate");
        data.add(ActiveQuest.create(ResourceLocation.fromNamespaceAndPath("mcaquests", "test"), UUID.randomUUID(),
                Component.literal("NPC"), null, ResourceLocation.withDefaultNamespace("overworld"), 0L, 1, null));
        assertFalse(data.hasKnowledgeFlag("should_not_mutate"));
        assertEquals(0, data.activeCount());

        assertEquals(future, data.save(registries()));
        assertEquals(future, data.serializeNBT(registries()));

        PlayerQuestData cloned = new PlayerQuestData();
        cloned.copyFrom(data);
        assertTrue(cloned.isReadOnlyPreserved());
        assertEquals(future, cloned.save(registries()));
    }

    @Test
    @DisplayName("invalid schema version or malformed root structure quarantines instead of wiping")
    void invalidAndMalformedRootsAreQuarantined() {
        CompoundTag zeroVersion = new CompoundTag();
        zeroVersion.putInt("schema_version", 0);
        zeroVersion.putString("marker", "keep_zero");
        PlayerQuestData d0 = new PlayerQuestData();
        assertFalse(d0.loadChecked(registries(), zeroVersion, true));
        assertTrue(d0.isReadOnlyPreserved());
        assertEquals(zeroVersion, d0.save(registries()));

        CompoundTag wrongType = new CompoundTag();
        wrongType.putInt("schema_version", 2);
        wrongType.putString("active", "not_a_list");
        PlayerQuestData dWrong = new PlayerQuestData();
        assertFalse(dWrong.loadChecked(registries(), wrongType, true));
        assertTrue(dWrong.isReadOnlyPreserved());
        assertEquals(wrongType, dWrong.save(registries()));
    }

    @Test
    @DisplayName("1.20.1 legacy enchanted stack converts via DataFixer with known DataVersion while unknown modded stacks stay in unresolved_stacks")
    void legacyForgeStacksConvertOrPreserveLosslessly() {
        CompoundTag legacySword = new CompoundTag();
        legacySword.putString("id", "minecraft:iron_sword");
        legacySword.putByte("Count", (byte) 1);
        CompoundTag swordTag = new CompoundTag();
        ListTag enchList = new ListTag();
        CompoundTag sharp = new CompoundTag();
        sharp.putString("id", "minecraft:sharpness");
        sharp.putShort("lvl", (short) 2);
        enchList.add(sharp);
        swordTag.put("Enchantments", enchList);
        legacySword.put("tag", swordTag);

        CompoundTag unknownModStack = new CompoundTag();
        unknownModStack.putString("id", "absentmod:relic_blade");
        unknownModStack.putByte("Count", (byte) 1);
        CompoundTag customTag = new CompoundTag();
        customTag.putInt("CustomModelData", 77);
        unknownModStack.put("tag", customTag);

        CompoundTag pendingTag = new CompoundTag();
        ListTag stacks = new ListTag();
        stacks.add(legacySword);
        stacks.add(unknownModStack);
        pendingTag.put("stacks", stacks);

        PendingItemRewards pending = new PendingItemRewards();
        pending.loadLegacyForge(registries(), pendingTag, 3465);

        assertTrue(pending.hasStacks(), "vanilla 1.20.1 enchanted sword must convert to 1.21.1");
        assertEquals(1, pending.stackCount());
        ItemStack converted = pending.drainStacks().get(0);
        assertEquals(Items.IRON_SWORD, converted.getItem());
        Holder<Enchantment> sharpness = registries().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS);
        assertEquals(2, EnchantmentHelper.getEnchantmentsForCrafting(converted).getLevel(sharpness));

        assertTrue(pending.hasUnresolvedStacks(), "unknown modded stack must be retained verbatim");
        assertEquals(1, pending.unresolvedStacks().size());
        assertEquals(unknownModStack, pending.unresolvedStacks().get(0).raw());
        assertTrue(pending.snapshot().isEmpty(), "unresolved_stacks must never be flattened into amounts");

        // Round-trip via PlayerQuestData.serializeNBT/deserializeNBT threads provider cleanly.
        PlayerQuestData playerData = new PlayerQuestData();
        playerData.pendingItems().copyFrom(pending);
        ItemStack enchantedAxe = new ItemStack(Items.IRON_AXE);
        enchantedAxe.enchant(sharpness, 1);
        playerData.pendingItems().addStack(enchantedAxe);

        CompoundTag serialized = playerData.serializeNBT(registries());
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.deserializeNBT(registries(), serialized);
        assertEquals(1, reloaded.pendingItems().unresolvedStacks().size());
        assertEquals(unknownModStack, reloaded.pendingItems().unresolvedStacks().get(0).raw());
        ItemStack reloadedAxe = reloaded.pendingItems().drainStacks().get(0);
        assertEquals(Items.IRON_AXE, reloadedAxe.getItem());
        assertEquals(1, EnchantmentHelper.getEnchantmentsForCrafting(reloadedAxe).getLevel(sharpness));

        // Legacy stack without a known source version must be retained rather than guessed.
        PendingItemRewards unversioned = new PendingItemRewards();
        unversioned.loadLegacyForge(registries(), pendingTag, -1);
        assertFalse(unversioned.hasStacks());
        assertEquals(2, unversioned.unresolvedStacks().size());
        assertTrue(unversioned.unresolvedStacks().stream().allMatch(u -> "unknown_source_version".equals(u.reason())));
    }
}
