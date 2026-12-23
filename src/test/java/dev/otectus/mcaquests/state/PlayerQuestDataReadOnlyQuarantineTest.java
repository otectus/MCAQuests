package dev.otectus.mcaquests.state;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that every public mutator on a read-only quarantined {@link PlayerQuestData}
 * (loaded from an unsupported future schema) refuses mutation and leaves both in-memory
 * state and preserved NBT untouched (MQ-012).
 */
class PlayerQuestDataReadOnlyQuarantineTest {

    @Test
    @DisplayName("all newly guarded and existing public mutators are no-ops when isReadOnlyPreserved() is true")
    void quarantinedDataRejectsAllPublicMutators() {
        CompoundTag futureRoot = new CompoundTag();
        futureRoot.putInt("schema_version", PlayerQuestData.SCHEMA_VERSION + 5);
        futureRoot.putString("future_marker", "preserve_me");

        PlayerQuestData data = new PlayerQuestData();
        assertFalse(data.loadChecked(RegistryAccess.EMPTY, futureRoot, true));
        assertTrue(data.isReadOnlyPreserved());

        ActiveQuest sampleQuest = new ActiveQuest(
                ResourceLocation.fromNamespaceAndPath("mcaquests", "sample"),
                UUID.randomUUID(),
                Component.literal("Villager"),
                null,
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                100L,
                List.of(),
                null,
                null);

        // Exercise all 7 mutators fixed by MQ-012.
        assertFalse(data.muteInvitationCategory("festival", true));
        assertTrue(data.mutedInvitationCategories().isEmpty());

        data.setInvitationQuietUntilDay(99L);
        assertEquals(-1L, data.invitationQuietUntilDay());

        data.setInvitationCloseContactsOnly(true);
        assertFalse(data.invitationCloseContactsOnly());

        data.setCachedHeritage("nordic");
        assertEquals("", data.cachedHeritage());

        data.setLastSeenBusinessDay(42L);
        assertEquals(-1L, data.lastSeenBusinessDay());

        assertEquals(0, data.adoptCompletionConsumer(
                ResourceLocation.fromNamespaceAndPath("ultima_kingdoms", "commissions"),
                ResourceLocation.fromNamespaceAndPath("mcakingdoms", "commissions"),
                1000L));

        data.setTracked(sampleQuest);
        assertEquals(GuidanceSelection.AUTO, data.selection());

        // Exercise previously guarded mutators as sanity check.
        assertFalse(data.addKnowledgeFlag("flag:test"));
        assertTrue(data.knowledgeFlags().isEmpty());
        data.add(sampleQuest);
        assertTrue(data.active().isEmpty());

        // Serialized payload remains byte-for-byte identical to the quarantined future root.
        assertEquals(futureRoot, data.save(RegistryAccess.EMPTY));
    }
}
