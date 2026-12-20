package dev.otectus.mcaquests.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies QuestHistory separates expiry deadlines from current world time and preserves live state (T1.2). */
class QuestHistoryExpiryTest {

    @Test
    @DisplayName("1,025 live cooldowns and an inserted permanent lock all survive without self-pruning")
    void liveCooldownsAndPermanentBlockSurviveBeyondSoftCap() {
        QuestHistory history = new QuestHistory();
        ResourceLocation q = new ResourceLocation("mcaquests", "daily_job");
        List<UUID> givers = new ArrayList<>();
        long now = 10L;

        for (int i = 0; i < 1025; i++) {
            UUID g = new UUID(0L, i + 1L);
            givers.add(g);
            history.recordCompletion(q, g);
            history.setCooldownUntil(q, g, 500L + i, now);
        }
        assertTrue(history.isOversized());
        assertEquals(1025, history.cooldownEntryCount());

        // Inserting a permanent ONCE block must never wipe live finite cooldowns.
        ResourceLocation onceQuest = new ResourceLocation("mcaquests", "once_forever");
        UUID permanentGiver = new UUID(1L, 9999L);
        history.recordCompletion(onceQuest, permanentGiver);
        history.setCooldownUntil(onceQuest, permanentGiver, Long.MAX_VALUE, now);

        assertEquals(1026, history.cooldownEntryCount());
        assertTrue(history.onCooldown(onceQuest, permanentGiver, 999_999L));
        for (int i = 0; i < 1025; i++) {
            UUID g = givers.get(i);
            assertTrue(history.onCooldown(q, g, now), "live cooldown #" + i + " must survive");
            assertEquals(1, history.completionCountByGiver(q, g), "per-giver counter #" + i + " must survive");
        }

        // Pure 3-arg setter must also never self-prune live entries.
        history.setCooldownUntil(q, new UUID(2L, 1L), Long.MAX_VALUE);
        assertEquals(1027, history.cooldownEntryCount());

        // Advancing time past the first 500 finite deadlines expires only those 500 entries.
        int expired = history.expireAt(999L);
        assertEquals(500, expired);
        assertEquals(527, history.cooldownEntryCount());
        assertFalse(history.onCooldown(q, givers.get(0), 999L));
        assertTrue(history.onCooldown(q, givers.get(500), 999L));
        assertTrue(history.onCooldown(onceQuest, permanentGiver, 999_999L));

        // Round-trip save/load preserves everything identically.
        CompoundTag saved = history.save();
        QuestHistory reloaded = new QuestHistory();
        reloaded.load(saved);
        assertEquals(527, reloaded.cooldownEntryCount());
        assertTrue(reloaded.onCooldown(q, givers.get(500), 999L));
        assertTrue(reloaded.onCooldown(onceQuest, permanentGiver, 999_999L));
        assertEquals(1, reloaded.completionCountByGiver(q, givers.get(0)));
    }

    @Test
    @DisplayName("prune never drops live cooldowns or authoritative per-giver eligibility counters")
    void pruneNeverDropsAuthoritativeHistory() {
        QuestHistory history = new QuestHistory();
        ResourceLocation q = new ResourceLocation("mcaquests", "arc_step");
        for (int i = 0; i < 20; i++) {
            UUID g = new UUID(3L, i + 1L);
            history.recordCompletion(q, g);
            history.recordOutcome(q, g, QuestHistory.Outcome.FAILED);
            history.setCooldownUntil(q, g, i < 5 ? 100L : 5000L, 50L);
        }
        int removed = history.prune(200L, 5, 5);
        assertEquals(5, removed, "only the 5 finite expired cooldowns may be removed");
        assertEquals(15, history.cooldownEntryCount());
        for (int i = 0; i < 20; i++) {
            UUID g = new UUID(3L, i + 1L);
            assertEquals(1, history.completionCountByGiver(q, g));
            assertEquals(1, history.outcomeCountByGiver(q, g, QuestHistory.Outcome.FAILED));
        }
    }
}
