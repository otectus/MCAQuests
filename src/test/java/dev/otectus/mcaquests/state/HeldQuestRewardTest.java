package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A reward that threw is held on the player, survives a save, and is bounded (1.7.0). */
class HeldQuestRewardTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static HeldQuestReward held(int index) {
        return new HeldQuestReward(ResourceLocation.fromNamespaceAndPath("test", "quest"), Optional.of(new UUID(1L, 2L)), index,
                "addon:broken", "0123456789abcdef", OptionalInt.of(7), 100L + index, "boom");
    }

    @Test
    @DisplayName("held rewards round-trip through the player's save")
    void roundTrip() {
        PlayerQuestData data = new PlayerQuestData();
        data.holdReward(held(2));
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());
        assertEquals(1, reloaded.heldRewards().size());
        assertEquals(held(2), reloaded.heldRewards().get(0));
    }

    @Test
    @DisplayName("the giver context a retry pays through survives the save (1.7.1)")
    void contextRoundTrip() {
        QuestReward.RewardContext context = new QuestReward.RewardContext(new UUID(3L, 4L),
                Component.literal("Anna"), ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), OptionalInt.of(0),
                ResourceLocation.fromNamespaceAndPath("test", "quest"), Optional.of(new UUID(1L, 2L)));
        HeldQuestReward withContext = new HeldQuestReward(ResourceLocation.fromNamespaceAndPath("test", "quest"),
                Optional.of(new UUID(1L, 2L)), 1, "mcaquests:hearts", "0123456789abcdef", OptionalInt.empty(),
                100L, "boom", Optional.of(context));
        PlayerQuestData data = new PlayerQuestData();
        data.holdReward(withContext);
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());
        QuestReward.RewardContext loaded = reloaded.heldRewards().get(0).context().orElseThrow();
        assertEquals(context.giverUuid(), loaded.giverUuid());
        assertEquals("Anna", loaded.giverName().getString());
        assertEquals(context.dimension(), loaded.dimension());
        assertEquals(OptionalInt.of(0), loaded.villageId(), "village 0 is a real MCA village, not 'none'");
        assertEquals(context.questId(), loaded.questId());
        assertEquals(context.instance(), loaded.instance());
    }

    @Test
    @DisplayName("a reward held before 1.7.1 loads with no context and retries as it did")
    void legacyEntryHasNoContext() {
        PlayerQuestData data = new PlayerQuestData();
        data.holdReward(held(0));
        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());
        assertTrue(reloaded.heldRewards().get(0).context().isEmpty());
    }

    @Test
    @DisplayName("a save with nothing held writes no held_rewards key")
    void absentWhenEmpty() {
        assertTrue(!new PlayerQuestData().save().contains("held_rewards"));
    }

    @Test
    @DisplayName("held reward capacity refuses overflow without evicting outstanding debt and dismissal frees capacity")
    void boundedAndDismissable() {
        PlayerQuestData data = new PlayerQuestData();
        for (int i = 0; i < HeldQuestReward.MAX_PER_PLAYER; i++) {
            assertTrue(data.tryHoldReward(held(i)));
        }
        assertEquals(HeldQuestReward.MAX_PER_PLAYER, data.heldRewards().size());
        assertTrue(!data.canHoldRewards(1), "full held list must report no remaining capacity");
        assertTrue(!data.tryHoldReward(held(999)), "overflow must be refused rather than evicting entry 0");
        assertEquals(0, data.heldRewards().get(0).rewardIndex(), "oldest held reward must never be silently evicted");
        assertEquals(0, data.removeHeldReward(0).orElseThrow().rewardIndex());
        assertTrue(data.canHoldRewards(1), "dismissing an entry frees capacity");
        assertTrue(data.tryHoldReward(held(999)));
        assertTrue(data.removeHeldReward(500).isEmpty());
    }

    @Test
    @DisplayName("frozen currency item snapshot and skipped marker round-trip through NBT")
    void frozenCurrencyItemRoundTrips() {
        QuestReward.RewardContext context = new QuestReward.RewardContext(new UUID(3L, 4L),
                Component.literal("Anna"), ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), OptionalInt.of(1),
                ResourceLocation.fromNamespaceAndPath("test", "quest"), Optional.of(new UUID(1L, 2L)));
        HeldQuestReward withItem = new HeldQuestReward(ResourceLocation.fromNamespaceAndPath("test", "quest"),
                Optional.of(new UUID(1L, 2L)), 0, "mcaquests:currency", "fp", OptionalInt.of(7), 100L, "boom",
                Optional.of(context), Optional.of("numismaticoverhaul:gold_coin"));
        HeldQuestReward skipped = new HeldQuestReward(ResourceLocation.fromNamespaceAndPath("test", "quest"),
                Optional.of(new UUID(1L, 2L)), 1, "mcaquests:currency", "fp", OptionalInt.of(0), 100L, "boom",
                Optional.of(context), Optional.of(""));

        PlayerQuestData data = new PlayerQuestData();
        data.holdReward(withItem);
        data.holdReward(skipped);
        data.holdReward(held(2));
        assertTrue(!held(2).save().contains("frozen_item"), "legacy entries omit frozen_item");

        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());
        assertEquals(Optional.of("numismaticoverhaul:gold_coin"), reloaded.heldRewards().get(0).frozenItem());
        assertEquals(Optional.of(""), reloaded.heldRewards().get(1).frozenItem());
        assertEquals(Optional.empty(), reloaded.heldRewards().get(2).frozenItem());
    }
}
