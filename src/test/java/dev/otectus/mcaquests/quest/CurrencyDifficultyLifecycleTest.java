package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyFallback;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyProviderMode;
import dev.otectus.mcaquests.network.QuestCard;
import dev.otectus.mcaquests.quest.reward.CurrencyProvider;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import dev.otectus.mcaquests.quest.reward.ItemReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrencyDifficultyLifecycleTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation GUARD = ResourceLocation.fromNamespaceAndPath("mca", "guard");

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @BeforeAll
    static void loadConfig() {
        TestConfig.ensureCommonLoaded();
    }

    @AfterEach
    void resetConfig() {
        TestConfig.resetCommonDefaults();
        CurrencyProvider.resetCache();
    }

    private static void configureTieredItems() {
        McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
        McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:emerald");
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
        McaQuestsConfig.COMMON.currencyRewardMultiplier.set(1.0);
        McaQuestsConfig.COMMON.easyCurrencyItem.set("minecraft:copper_ingot");
        McaQuestsConfig.COMMON.easyCurrencyMin.set(1);
        McaQuestsConfig.COMMON.easyCurrencyMax.set(2);
        McaQuestsConfig.COMMON.mediumCurrencyItem.set("minecraft:iron_ingot");
        McaQuestsConfig.COMMON.mediumCurrencyMin.set(2);
        McaQuestsConfig.COMMON.mediumCurrencyMax.set(4);
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:gold_ingot");
        McaQuestsConfig.COMMON.hardCurrencyMin.set(4);
        McaQuestsConfig.COMMON.hardCurrencyMax.set(8);
        CurrencyProvider.resetCache();
    }

    private static QuestDefinition quest(String path, Optional<QuestDifficulty> difficulty, List<QuestReward> rewards) {
        return new QuestDefinition(
                ResourceLocation.fromNamespaceAndPath("mcaquests", path),
                true,
                1,
                Optional.empty(),
                Optional.empty(),
                RepeatRule.DEFAULT,
                GiverSpec.ANY,
                Map.of(),
                List.of(),
                rewards,
                TurnInSpec.DEFAULT,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                new OfferShaping(Optional.empty(), List.of(), difficulty),
                QuestReputationBlock.NONE
        );
    }

    private static boolean componentContains(Component component, String needle) {
        if (component.getString().contains(needle)) {
            return true;
        }
        if (component.getContents() instanceof TranslatableContents tc) {
            if (tc.getKey().contains(needle)) {
                return true;
            }
            for (Object arg : tc.getArgs()) {
                if (arg instanceof Component child) {
                    if (componentContains(child, needle)) {
                        return true;
                    }
                } else if (String.valueOf(arg).contains(needle)) {
                    return true;
                }
            }
        }
        for (Component sibling : component.getSiblings()) {
            if (componentContains(sibling, needle)) {
                return true;
            }
        }
        return false;
    }

    private static void assertCurrencyLine(Component line, int expectedCount, Item expectedItem) {
        assertTrue(componentContains(line, String.valueOf(expectedCount)),
                () -> "Expected count " + expectedCount + " in " + line);
        assertTrue(componentContains(line, expectedItem.getDescription().getString()),
                () -> "Expected item " + expectedItem.getDescription().getString() + " in " + line);
    }

    private static void assertCurrencyRangeLine(Component line, int min, int max, Item expectedItem) {
        assertTrue(componentContains(line, String.valueOf(min)),
                () -> "Expected min " + min + " in " + line);
        assertTrue(componentContains(line, String.valueOf(max)),
                () -> "Expected max " + max + " in " + line);
        assertTrue(componentContains(line, expectedItem.getDescription().getString()),
                () -> "Expected item " + expectedItem.getDescription().getString() + " in " + line);
    }

    private static QuestCard roundTripCard(QuestDefinition def, ActiveQuest active) {
        List<Component> lines = QuestManager.rewardLines(def, active);
        List<ItemStack> icons = QuestManager.rewardIcons(def, active);
        QuestCard card = new QuestCard(
                def.id(),
                Component.literal("Test Quest"),
                Component.empty(),
                Component.empty(),
                List.of(),
                lines,
                icons,
                def.difficulty().map(QuestDifficulty::lower).orElse("")
        );
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        QuestCard.encode(buf, card);
        return QuestCard.decode(buf);
    }

    private static QuestLogEntry roundTripLogEntry(QuestDefinition def, ActiveQuest active) {
        List<Component> lines = QuestManager.rewardLines(def, active);
        QuestLogEntry entry = new QuestLogEntry(
                def.id(),
                active.villagerUuid(),
                Component.literal("Test Quest"),
                active.villagerName(),
                Component.empty(),
                List.of(),
                true,
                false,
                false,
                OptionalLong.empty(),
                List.of(),
                List.of(),
                false,
                QuestManager.logInstanceKey(active),
                Component.empty(),
                lines,
                Optional.empty()
        );
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        QuestLogEntry.encode(buf, entry);
        return QuestLogEntry.decode(buf);
    }

    @Test
    @DisplayName("offer previews show resolved item icon, name, and range per tier and DISABLE preserves non-currency rewards")
    void offerPreviewsReflectTieredItemsAndDisableSkipsCurrencyOnly() {
        configureTieredItems();

        QuestDefinition easyDef = quest("easy_offer", Optional.of(QuestDifficulty.EASY), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty()),
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(QuestDifficulty.HARD)),
                new CurrencyReward(Optional.of(7), Optional.of(7), Optional.empty())
        ));
        QuestDefinition unclassifiedDef = quest("unclassified_offer", Optional.empty(), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty())
        ));

        List<Component> easyLines = QuestManager.rewardLines(easyDef, null);
        List<ItemStack> easyIcons = QuestManager.rewardIcons(easyDef, null);
        assertEquals(3, easyLines.size());
        assertEquals(3, easyIcons.size());
        assertCurrencyRangeLine(easyLines.get(0), 1, 2, Items.COPPER_INGOT);
        assertTrue(easyIcons.get(0).is(Items.COPPER_INGOT));
        assertCurrencyRangeLine(easyLines.get(1), 4, 8, Items.GOLD_INGOT);
        assertTrue(easyIcons.get(1).is(Items.GOLD_INGOT));
        assertCurrencyLine(easyLines.get(2), 7, Items.COPPER_INGOT);
        assertTrue(easyIcons.get(2).is(Items.COPPER_INGOT));
        assertEquals(7, easyIcons.get(2).getCount());

        QuestCard offerCard = roundTripCard(easyDef, null);
        assertEquals(3, offerCard.rewards().size());
        assertEquals(3, offerCard.rewardIcons().size());
        assertTrue(offerCard.rewardIcons().get(0).is(Items.COPPER_INGOT));
        assertTrue(offerCard.rewardIcons().get(1).is(Items.GOLD_INGOT));
        assertTrue(offerCard.rewardIcons().get(2).is(Items.COPPER_INGOT));

        List<Component> unclassifiedLines = QuestManager.rewardLines(unclassifiedDef, null);
        List<ItemStack> unclassifiedIcons = QuestManager.rewardIcons(unclassifiedDef, null);
        assertEquals(1, unclassifiedLines.size());
        assertCurrencyRangeLine(unclassifiedLines.get(0), 2, 4, Items.IRON_INGOT);
        assertTrue(unclassifiedIcons.get(0).is(Items.IRON_INGOT));

        // DISABLE with invalid hard tier drops only that currency reward while keeping sibling ItemReward
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        McaQuestsConfig.COMMON.hardCurrencyItem.set("nosuchmod:missing_coin");
        CurrencyProvider.resetCache();

        QuestDefinition mixedDef = quest("disable_offer", Optional.of(QuestDifficulty.HARD), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty()),
                new ItemReward(Items.APPLE, 2)
        ));
        List<Component> mixedLines = QuestManager.rewardLines(mixedDef, null);
        List<ItemStack> mixedIcons = QuestManager.rewardIcons(mixedDef, null);
        assertEquals(1, mixedLines.size());
        assertTrue(componentContains(mixedLines.get(0), Items.APPLE.getDescription().getString()));
        assertEquals(1, mixedIcons.size());
        assertTrue(mixedIcons.get(0).is(Items.APPLE));
    }

    @Test
    @DisplayName("frozen quest survives config changes, reload, and save/load while new offers reflect updated config")
    void acceptedQuestStaysFixedWhileNewOffersReflectUpdatedConfig() {
        configureTieredItems();
        QuestDefinition hardDef = quest("hard_quest", Optional.of(QuestDifficulty.HARD), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty())
        ));
        UUID villagerId = UUID.randomUUID();
        ActiveQuest active = ActiveQuest.create(hardDef.id(), villagerId, Component.literal("Elsa"), GUARD, OVERWORLD, 0L, 1, null);
        QuestManager.freezeRandomizedRewards(RandomSource.create(42L), hardDef, active);

        int rolledAmount = active.frozenReward(0).orElseThrow();
        assertTrue(rolledAmount >= 4 && rolledAmount <= 8);
        assertEquals(Optional.of("minecraft:gold_ingot"), active.frozenRewardItem(0));

        // Mutate hardCurrencyItem, bounds, and multiplier, reload config, and reload ActiveQuest from NBT
        int genBefore = CurrencyProvider.generation();
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
        McaQuestsConfig.COMMON.hardCurrencyMin.set(10);
        McaQuestsConfig.COMMON.hardCurrencyMax.set(12);
        McaQuestsConfig.COMMON.currencyRewardMultiplier.set(2.0);
        CurrencyProvider.resetCache();
        assertTrue(CurrencyProvider.generation() > genBefore);

        ActiveQuest reloaded = ActiveQuest.load(active.save());
        assertEquals(Optional.of("minecraft:gold_ingot"), reloaded.frozenRewardItem(0));
        assertEquals(rolledAmount, reloaded.frozenReward(0).orElseThrow());

        // Calling freezeRandomizedRewards again must never reroll or overwrite frozen currency
        QuestManager.freezeRandomizedRewards(RandomSource.create(99L), hardDef, reloaded);
        assertEquals(rolledAmount, reloaded.frozenReward(0).orElseThrow());
        assertEquals(Optional.of("minecraft:gold_ingot"), reloaded.frozenRewardItem(0));

        // UI cards, quest log entries, and server payout resolver all stay pinned to Gold Ingot x rolledAmount
        QuestCard acceptedCard = roundTripCard(hardDef, reloaded);
        assertEquals(1, acceptedCard.rewards().size());
        assertCurrencyLine(acceptedCard.rewards().get(0), rolledAmount, Items.GOLD_INGOT);
        assertTrue(acceptedCard.rewardIcons().get(0).is(Items.GOLD_INGOT));
        assertEquals(Math.min(rolledAmount, 64), acceptedCard.rewardIcons().get(0).getCount());

        QuestLogEntry logEntry = roundTripLogEntry(hardDef, reloaded);
        assertEquals(1, logEntry.rewards().size());
        assertCurrencyLine(logEntry.rewards().get(0), rolledAmount, Items.GOLD_INGOT);

        CurrencyReward.ResolvedPayout payout = CurrencyReward.resolvePayout(
                reloaded.frozenReward(0).orElseThrow(), reloaded.frozenRewardItem(0)).orElseThrow();
        assertEquals(Items.GOLD_INGOT, payout.item());
        assertEquals(rolledAmount, payout.amount());

        // New offers see the updated hardCurrencyItem (Diamond) and scaled range (20..24)
        QuestCard refreshedOffer = roundTripCard(hardDef, null);
        assertCurrencyRangeLine(refreshedOffer.rewards().get(0), 20, 24, Items.DIAMOND);
        assertTrue(refreshedOffer.rewardIcons().get(0).is(Items.DIAMOND));

        // Duplicate turn-in guard blocks re-selecting a claimed quest across save/load
        reloaded.setRewardClaimed(true);
        ActiveQuest claimedSave = ActiveQuest.load(reloaded.save());
        assertTrue(QuestManager.selectTurnInCopy(List.of(claimedSave), hardDef.id(), villagerId, q -> true).isEmpty());
    }

    @Test
    @DisplayName("frozen DISABLE skip remains skipped after config is fixed while new offers use fixed item")
    void skippedRewardStaysSkippedAfterConfigRecovery() {
        configureTieredItems();
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        McaQuestsConfig.COMMON.hardCurrencyItem.set("nosuchmod:missing_coin");
        CurrencyProvider.resetCache();

        QuestDefinition def = quest("skip_then_fix", Optional.of(QuestDifficulty.HARD), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty()),
                new ItemReward(Items.APPLE, 2)
        ));
        ActiveQuest active = ActiveQuest.create(def.id(), UUID.randomUUID(), Component.literal("Tom"), GUARD, OVERWORLD, 0L, 1, null);
        QuestManager.freezeRandomizedRewards(RandomSource.create(7L), def, active);
        assertEquals(Optional.of(""), active.frozenRewardItem(0));
        assertEquals(0, active.frozenReward(0).orElseThrow());

        // Fix the config and reload
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
        CurrencyProvider.resetCache();
        ActiveQuest reloaded = ActiveQuest.load(active.save());

        QuestCard acceptedCard = roundTripCard(def, reloaded);
        assertEquals(1, acceptedCard.rewards().size());
        assertTrue(componentContains(acceptedCard.rewards().get(0), Items.APPLE.getDescription().getString()));
        assertEquals(1, acceptedCard.rewardIcons().size());
        assertTrue(acceptedCard.rewardIcons().get(0).is(Items.APPLE));
        assertTrue(CurrencyReward.resolvePayout(
                reloaded.frozenReward(0).orElseThrow(), reloaded.frozenRewardItem(0)).isEmpty());

        QuestCard newOffer = roundTripCard(def, null);
        assertEquals(2, newOffer.rewards().size());
        assertTrue(newOffer.rewardIcons().get(0).is(Items.DIAMOND));
        assertTrue(newOffer.rewardIcons().get(1).is(Items.APPLE));
    }

    @Test
    @DisplayName("disappeared stored frozen item applies currencyFallback consistently across UI, wire packets, and payout")
    void disappearedStoredItemAppliesFallbackConsistently() {
        configureTieredItems();
        QuestDefinition def = quest("removed_coin_quest", Optional.of(QuestDifficulty.HARD), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty()),
                new ItemReward(Items.APPLE, 3)
        ));

        ActiveQuest active = ActiveQuest.create(def.id(), UUID.randomUUID(), Component.literal("Max"), GUARD, OVERWORLD, 0L, 1, null);
        active.freezeCurrencyReward(0, 6, Optional.of("removedmod:old_coin"));
        ActiveQuest reloaded = ActiveQuest.load(active.save());

        // Under EMERALDS: UI, card, log entry, and payout all agree on Emerald x6
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
        CurrencyProvider.resetCache();

        QuestCard emeraldCard = roundTripCard(def, reloaded);
        assertEquals(2, emeraldCard.rewards().size());
        assertCurrencyLine(emeraldCard.rewards().get(0), 6, Items.EMERALD);
        assertTrue(emeraldCard.rewardIcons().get(0).is(Items.EMERALD));
        assertEquals(6, emeraldCard.rewardIcons().get(0).getCount());

        QuestLogEntry emeraldLog = roundTripLogEntry(def, reloaded);
        assertCurrencyLine(emeraldLog.rewards().get(0), 6, Items.EMERALD);

        CurrencyReward.ResolvedPayout emeraldPayout = CurrencyReward.resolvePayout(
                reloaded.frozenReward(0).orElseThrow(), reloaded.frozenRewardItem(0)).orElseThrow();
        assertEquals(Items.EMERALD, emeraldPayout.item());
        assertEquals(6, emeraldPayout.amount());

        // Under DISABLE: currency disappears from UI, card, log entry, and payout while Apple x3 remains
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        CurrencyProvider.resetCache();

        QuestCard disabledCard = roundTripCard(def, reloaded);
        assertEquals(1, disabledCard.rewards().size());
        assertTrue(componentContains(disabledCard.rewards().get(0), Items.APPLE.getDescription().getString()));
        assertEquals(1, disabledCard.rewardIcons().size());
        assertTrue(disabledCard.rewardIcons().get(0).is(Items.APPLE));

        QuestLogEntry disabledLog = roundTripLogEntry(def, reloaded);
        assertEquals(1, disabledLog.rewards().size());
        assertTrue(componentContains(disabledLog.rewards().get(0), Items.APPLE.getDescription().getString()));

        assertTrue(CurrencyReward.resolvePayout(
                reloaded.frozenReward(0).orElseThrow(), reloaded.frozenRewardItem(0)).isEmpty());
    }

    @Test
    @DisplayName("legacy 2.0.0 save lacking frozen_reward_items retains amount and uses previous global CUSTOM behavior")
    void legacySaveWithoutItemSnapshotUsesGlobalCustomBehavior() {
        McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
        McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:diamond");
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:gold_ingot");
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
        CurrencyProvider.resetCache();

        QuestDefinition hardDef = quest("legacy_hard", Optional.of(QuestDifficulty.HARD), List.of(
                new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty())
        ));

        ActiveQuest legacy = ActiveQuest.create(hardDef.id(), UUID.randomUUID(), Component.literal("Nora"), GUARD, OVERWORLD, 0L, 1, null);
        legacy.freezeReward(0, 5);
        CompoundTag raw = legacy.save();
        assertFalse(raw.contains("frozen_reward_items"));

        ActiveQuest loaded = ActiveQuest.load(raw);
        assertEquals(5, loaded.frozenReward(0).orElseThrow());
        assertEquals(Optional.empty(), loaded.frozenRewardItem(0));
        assertFalse(loaded.save().contains("frozen_reward_items"));

        QuestCard card = roundTripCard(hardDef, loaded);
        assertCurrencyLine(card.rewards().get(0), 5, Items.DIAMOND);
        assertTrue(card.rewardIcons().get(0).is(Items.DIAMOND));

        CurrencyReward.ResolvedPayout payout = CurrencyReward.resolvePayout(
                loaded.frozenReward(0).orElseThrow(), loaded.frozenRewardItem(0)).orElseThrow();
        assertEquals(Items.DIAMOND, payout.item());
        assertEquals(5, payout.amount());
    }
}
