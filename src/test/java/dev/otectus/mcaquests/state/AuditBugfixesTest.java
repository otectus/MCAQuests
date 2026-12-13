package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.api.event.QuestWithdrawnEvent;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditBugfixesTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("PendingItemRewards saturates safely at Long.MAX_VALUE instead of throwing ArithmeticException")
    void pendingItemsSaturates() {
        PendingItemRewards rewards = new PendingItemRewards();
        ResourceLocation emerald = ResourceLocation.fromNamespaceAndPath("minecraft", "emerald");
        rewards.add(emerald, Long.MAX_VALUE - 5L);
        rewards.add(emerald, 100L);
        assertEquals(Long.MAX_VALUE, rewards.snapshot().get(emerald));
    }

    @Test
    @DisplayName("QuestHistory.prune bounds expired cooldowns and per-giver maps while preserving ONCE locks and totals")
    void historyPrunePreservesOnceLocks() {
        QuestHistory history = new QuestHistory();
        ResourceLocation repeatable = ResourceLocation.fromNamespaceAndPath("mcaquests", "r1");
        ResourceLocation once = ResourceLocation.fromNamespaceAndPath("mcaquests", "o1");
        UUID g1 = UUID.randomUUID();
        UUID g2 = UUID.randomUUID();

        history.recordCompletion(once, g1);
        history.setCooldownUntil(once, g1, Long.MAX_VALUE);
        history.recordCompletion(repeatable, g1);
        history.setCooldownUntil(repeatable, g1, 100L);
        history.setCooldownUntil(repeatable, g2, 5000L);

        int removed = history.prune(500L, 10, 10);
        assertEquals(1, removed);
        assertFalse(history.onCooldown(repeatable, g1, 500L));
        assertTrue(history.onCooldown(once, g1, 999999L), "permanent ONCE cooldown must survive pruning");
        assertEquals(1, history.completionCount(once));
        assertEquals(1, history.completionCount(repeatable));
    }

    @Test
    @DisplayName("PendingHeartsData.pruneDeadAndExpired evicts dead givers and expired debts")
    void pendingHeartsPrune() {
        PendingHeartsData hearts = new PendingHeartsData();
        DeadGiversData dead = new DeadGiversData();
        UUID deadVillager = UUID.randomUUID();
        UUID oldVillager = UUID.randomUUID();
        UUID liveVillager = UUID.randomUUID();
        UUID player = UUID.randomUUID();

        dead.record(deadVillager, 100L);
        hearts.queue(deadVillager, player, 10, 50L);
        hearts.queue(oldVillager, player, 12, 10L);
        hearts.queue(liveVillager, player, 8, 950L);

        int pruned = hearts.pruneDeadAndExpired(dead, 1000L, 500L, 100);
        assertEquals(2, pruned);
        assertTrue(hearts.owedTo(deadVillager).isEmpty());
        assertTrue(hearts.owedTo(oldVillager).isEmpty());
        assertEquals(8, hearts.owedTo(liveVillager).get(player));
    }

    @Test
    @DisplayName("PlayerQuestData saves SCHEMA_VERSION=2 and computes objective/log digests cleanly")
    void playerQuestDataSchemaAndDigest() {
        PlayerQuestData data = new PlayerQuestData();
        CompoundTag saved = data.save();
        assertEquals(PlayerQuestData.SCHEMA_VERSION, saved.getInt("schema_version"));

        long d1 = data.computeLogDigest(1, 0, 1);
        long d2 = data.computeLogDigest(2, 0, 1);
        assertNotEquals(d1, d2);
        assertEquals(3, QuestWithdrawnEvent.Reason.values().length);
    }
}
