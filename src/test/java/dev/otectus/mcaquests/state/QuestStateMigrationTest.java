package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests versioned player-state inspection, read-only quarantine, and lossless unresolved stacks (T1.1). */
class QuestStateMigrationTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("absent, v1, v2, and v3 roots decode cleanly and write schema v3")
    void supportedVersionsDecodeAndUpgradeToV3() {
        ResourceLocation questId = new ResourceLocation("mcaquests", "wheat_request");
        UUID giver = UUID.randomUUID();
        PlayerQuestData seed = new PlayerQuestData();
        seed.add(ActiveQuest.create(questId, giver, Component.literal("Bram"),
                new ResourceLocation("minecraft", "farmer"), new ResourceLocation("minecraft", "overworld"),
                100L, 1, null));
        seed.addKnowledgeFlag("flag_alpha");

        for (Integer version : new Integer[]{null, 1, 2, 3}) {
            CompoundTag raw = seed.save();
            if (version == null) {
                raw.remove("schema_version");
            } else {
                raw.putInt("schema_version", version);
            }
            PlayerQuestData loaded = new PlayerQuestData();
            assertTrue(loaded.loadChecked(raw, true));
            assertFalse(loaded.isReadOnlyPreserved());
            assertEquals(version == null ? 1 : version, loaded.loadedSchemaVersion());
            assertEquals(1, loaded.activeCount());
            assertTrue(loaded.hasKnowledgeFlag("flag_alpha"));
            assertEquals(PlayerQuestData.SCHEMA_VERSION, loaded.save().getInt("schema_version"));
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
        assertFalse(data.loadChecked(future, true));
        assertTrue(data.isReadOnlyPreserved());
        assertEquals(99, data.loadedSchemaVersion());
        assertTrue(data.incompatibleRootReason().orElse("").contains("future_schema_version:99"));
        assertTrue(data.consumeReadOnlyWarning(), "operator warning fires once");
        assertFalse(data.consumeReadOnlyWarning(), "operator warning does not repeat");

        // Mutations must be disabled while quarantined read-only.
        data.addKnowledgeFlag("should_not_mutate");
        data.add(ActiveQuest.create(new ResourceLocation("mcaquests", "test"), UUID.randomUUID(),
                Component.literal("NPC"), null, new ResourceLocation("minecraft", "overworld"), 0L, 1, null));
        assertFalse(data.hasKnowledgeFlag("should_not_mutate"));
        assertEquals(0, data.activeCount());

        // Saving returns the exact preserved payload without rewriting schema_version.
        CompoundTag saved = data.save();
        assertEquals(future, saved);
        assertEquals(99, saved.getInt("schema_version"));
        assertEquals("preserve_me", saved.getString("future_feature_blob"));

        // Respawn/clone copyFrom preserves the quarantined root untouched.
        PlayerQuestData cloned = new PlayerQuestData();
        cloned.copyFrom(data);
        assertTrue(cloned.isReadOnlyPreserved());
        assertEquals(future, cloned.save());
    }

    @Test
    @DisplayName("invalid schema version or malformed root structure quarantines instead of wiping")
    void invalidAndMalformedRootsAreQuarantined() {
        CompoundTag zeroVersion = new CompoundTag();
        zeroVersion.putInt("schema_version", 0);
        zeroVersion.putString("marker", "keep_zero");
        PlayerQuestData d0 = new PlayerQuestData();
        assertFalse(d0.loadChecked(zeroVersion, true));
        assertTrue(d0.isReadOnlyPreserved());
        assertEquals(zeroVersion, d0.save());

        CompoundTag wrongType = new CompoundTag();
        wrongType.putInt("schema_version", 2);
        wrongType.putString("active", "not_a_list");
        PlayerQuestData dWrong = new PlayerQuestData();
        assertFalse(dWrong.loadChecked(wrongType, true));
        assertTrue(dWrong.isReadOnlyPreserved());
        assertEquals(wrongType, dWrong.save());
    }

    @Test
    @DisplayName("unknown modded pending stack is retained in unresolved_stacks, never flattened or dropped")
    void unknownPendingStackPreservedAndNeverFlattened() {
        CompoundTag unknownStack = new CompoundTag();
        unknownStack.putString("id", "absentmod:relic_blade");
        unknownStack.putByte("Count", (byte) 1);
        CompoundTag customTag = new CompoundTag();
        customTag.putInt("CustomModelData", 77);
        unknownStack.put("tag", customTag);

        CompoundTag pendingTag = new CompoundTag();
        ListTag stacks = new ListTag();
        stacks.add(unknownStack);
        stacks.add(new ItemStack(Items.EMERALD, 3).save(new CompoundTag()));
        pendingTag.put("stacks", stacks);

        PendingItemRewards pending = new PendingItemRewards();
        pending.load(pendingTag);
        assertFalse(pending.isEmpty());
        assertTrue(pending.hasStacks());
        assertTrue(pending.hasUnresolvedStacks());
        assertEquals(1, pending.unresolvedStacks().size());
        assertEquals(unknownStack, pending.unresolvedStacks().get(0).raw());
        assertTrue(pending.snapshot().isEmpty(), "unresolved_stacks must never enter the plain item-amount map");

        // Round-trip save/load preserves the unresolved stack verbatim.
        CompoundTag saved = pending.save();
        assertTrue(saved.contains(PendingItemRewards.UNRESOLVED_STACKS_KEY, Tag.TAG_LIST));
        PendingItemRewards reloaded = new PendingItemRewards();
        reloaded.load(saved);
        assertEquals(1, reloaded.unresolvedStacks().size());
        assertEquals(unknownStack, reloaded.unresolvedStacks().get(0).raw());
        assertTrue(reloaded.snapshot().isEmpty());

        // When a previously unresolved native entry becomes resolvable, it promotes once without duplicating.
        CompoundTag recoverableWrapper = new CompoundTag();
        CompoundTag resolvedRaw = new ItemStack(Items.IRON_INGOT, 4).save(new CompoundTag());
        ListTag unresolvedList = new ListTag();
        unresolvedList.add(new PendingItemRewards.UnresolvedStack(
                PendingItemRewards.SOURCE_FORGE_1_20_1, resolvedRaw, "unknown_item:temporary").save());
        recoverableWrapper.put(PendingItemRewards.UNRESOLVED_STACKS_KEY, unresolvedList);

        PendingItemRewards recovered = new PendingItemRewards();
        recovered.load(recoverableWrapper);
        assertFalse(recovered.hasUnresolvedStacks(), "promoted entry must leave unresolved_stacks");
        assertEquals(1, recovered.stackCount());
        ItemStack promoted = recovered.drainStacks().get(0);
        assertEquals(Items.IRON_INGOT, promoted.getItem());
        assertEquals(4, promoted.getCount());
    }
}
