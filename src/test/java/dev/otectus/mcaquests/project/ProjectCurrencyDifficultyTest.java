package dev.otectus.mcaquests.project;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyFallback;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyProviderMode;
import dev.otectus.mcaquests.project.ProjectRewardDistributor.DeliveryOutcome;
import dev.otectus.mcaquests.project.state.PendingReward;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.quest.QuestDifficulty;
import dev.otectus.mcaquests.quest.reward.CurrencyProvider;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import dev.otectus.mcaquests.quest.reward.ItemReward;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectCurrencyDifficultyTest {

    private static final ResourceLocation PROJECT_ID = ResourceLocation.fromNamespaceAndPath("mcaquests", "test_project");
    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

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

    private static ProjectState newState() {
        return new ProjectState(PROJECT_ID, ProjectScope.VILLAGE, "v:1", OVERWORLD, BlockPos.ZERO, OptionalInt.of(1), 0L, 1);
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

    private static void assertCurrencyLine(Component line, int count, Item item) {
        assertTrue(componentContains(line, String.valueOf(count)),
                () -> "Expected count " + count + " in " + line);
        assertTrue(componentContains(line, item.getDescription().getString()),
                () -> "Expected item " + item.getDescription().getString() + " in " + line);
    }

    private static void assertCurrencyRangeLine(Component line, int min, int max, Item item) {
        assertTrue(componentContains(line, String.valueOf(min)),
                () -> "Expected min " + min + " in " + line);
        assertTrue(componentContains(line, String.valueOf(max)),
                () -> "Expected max " + max + " in " + line);
        assertTrue(componentContains(line, item.getDescription().getString()),
                () -> "Expected item " + item.getDescription().getString() + " in " + line);
    }

    @Test
    @DisplayName("project phase reward lines resolve difficulty per reward and preserve valid tiers under DISABLE")
    void phaseRewardLinesResolvePerRewardDifficultyAndDisable() {
        configureTieredItems();
        ProjectPhase phase = new ProjectPhase(
                Optional.empty(),
                Map.of(),
                List.of(),
                List.of(
                        new SharedReward(new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(QuestDifficulty.HARD)), SharedRewardTarget.CONTRIBUTORS),
                        new SharedReward(new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty()), SharedRewardTarget.CONTRIBUTORS),
                        new SharedReward(new CurrencyReward(Optional.of(7), Optional.of(7), Optional.of(QuestDifficulty.EASY)), SharedRewardTarget.CONTRIBUTORS),
                        new SharedReward(new ItemReward(Items.EMERALD_BLOCK, 1), SharedRewardTarget.CONTRIBUTORS)
                ),
                Optional.empty()
        );

        List<Component> lines = ProjectManager.rewardLines(phase, null, 0);
        assertEquals(4, lines.size());
        assertCurrencyRangeLine(lines.get(0), 4, 8, Items.GOLD_INGOT);
        assertCurrencyRangeLine(lines.get(1), 2, 4, Items.IRON_INGOT);
        assertCurrencyLine(lines.get(2), 7, Items.COPPER_INGOT);
        assertTrue(componentContains(lines.get(3), Items.EMERALD_BLOCK.getDescription().getString()));

        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        McaQuestsConfig.COMMON.hardCurrencyItem.set("nosuchmod:missing_coin");
        CurrencyProvider.resetCache();

        List<Component> filteredLines = ProjectManager.rewardLines(phase, null, 0);
        assertEquals(3, filteredLines.size());
        assertCurrencyRangeLine(filteredLines.get(0), 2, 4, Items.IRON_INGOT);
        assertCurrencyLine(filteredLines.get(1), 7, Items.COPPER_INGOT);
        assertTrue(componentContains(filteredLines.get(2), Items.EMERALD_BLOCK.getDescription().getString()));
    }

    @Test
    @DisplayName("frozen phase reward matches between online distribution and delayed offline contributor claims")
    void frozenPhaseRewardMatchesAcrossOnlineOfflineResetAndSingleDelivery() {
        configureTieredItems();
        CurrencyReward hardReward = new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(QuestDifficulty.HARD));
        ProjectPhase phase = new ProjectPhase(
                Optional.empty(),
                Map.of(),
                List.of(),
                List.of(new SharedReward(hardReward, SharedRewardTarget.CONTRIBUTORS)),
                Optional.empty()
        );

        ProjectState liveState = newState();
        UUID offlineContributor = UUID.randomUUID();
        liveState.addParticipant(offlineContributor);
        CurrencyReward.FrozenCurrency frozen = hardReward.freeze(RandomSource.create(11L));
        liveState.freezeCurrencyReward(0, 0, frozen.amount(), frozen.itemId());
        assertTrue(liveState.tryMarkPhaseDistributed(0));
        assertFalse(liveState.tryMarkPhaseDistributed(0), "distributed phase cannot re-distribute");

        CurrencyReward.ResolvedPayout onlinePayout = CurrencyReward.resolvePayout(
                liveState.frozenReward(0, 0).orElseThrow(), liveState.frozenRewardItem(0, 0)).orElseThrow();
        assertEquals(Items.GOLD_INGOT, onlinePayout.item());
        assertTrue(onlinePayout.amount() >= 4 && onlinePayout.amount() <= 8);

        PendingReward queuedOffline = PendingReward.load(PendingReward.ofPhase(liveState, 0, 0).save()).orElseThrow();

        // Change config, reset live instance, and reload saved pending snapshot
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
        McaQuestsConfig.COMMON.hardCurrencyMin.set(10);
        McaQuestsConfig.COMMON.hardCurrencyMax.set(12);
        McaQuestsConfig.COMMON.currencyRewardMultiplier.set(2.0);
        CurrencyProvider.resetCache();

        ProjectState resetInstance = newState();
        resetInstance.freezeCurrencyReward(0, 0, 24, Optional.of("minecraft:diamond"));

        ProjectState delayedSnapshot = ProjectState.load(queuedOffline.instanceSnapshot());
        CurrencyReward.ResolvedPayout delayedPayout = CurrencyReward.resolvePayout(
                delayedSnapshot.frozenReward(0, 0).orElseThrow(), delayedSnapshot.frozenRewardItem(0, 0)).orElseThrow();
        assertEquals(onlinePayout, delayedPayout);
        List<Component> frozenLines = ProjectManager.rewardLines(phase, delayedSnapshot, 0);
        assertEquals(1, frozenLines.size());
        assertCurrencyLine(frozenLines.get(0), onlinePayout.amount(), Items.GOLD_INGOT);

        // First drainPass defers (offline/failed), second delivers exactly once
        List<CurrencyReward.ResolvedPayout> delivered = new ArrayList<>();
        List<PendingReward> afterDefer = ProjectManager.drainPass(offlineContributor, List.of(queuedOffline), true, pending -> DeliveryOutcome.DEFERRED);
        assertEquals(1, afterDefer.size());
        List<PendingReward> afterDeliver = ProjectManager.drainPass(offlineContributor, afterDefer, true, pending -> {
            ProjectState snap = ProjectState.load(pending.instanceSnapshot());
            CurrencyReward.resolvePayout(snap.frozenReward(pending.phase(), pending.rewardIndex()).orElseThrow(),
                    snap.frozenRewardItem(pending.phase(), pending.rewardIndex())).ifPresent(delivered::add);
            return DeliveryOutcome.DELIVERED;
        });
        assertTrue(afterDeliver.isEmpty());
        assertEquals(List.of(onlinePayout), delivered);
    }

    @Test
    @DisplayName("skipped DISABLE phase reward stays skipped on delayed claim and removed stored item applies fallback")
    void skippedPhaseRewardAndRemovedStoredItemBehavior() {
        configureTieredItems();
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        McaQuestsConfig.COMMON.hardCurrencyItem.set("nosuchmod:missing_coin");
        CurrencyProvider.resetCache();

        CurrencyReward hardReward = new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(QuestDifficulty.HARD));
        ProjectPhase phase = new ProjectPhase(
                Optional.empty(),
                Map.of(),
                List.of(),
                List.of(
                        new SharedReward(hardReward, SharedRewardTarget.CONTRIBUTORS),
                        new SharedReward(new ItemReward(Items.APPLE, 4), SharedRewardTarget.CONTRIBUTORS)
                ),
                Optional.empty()
        );

        ProjectState skippedState = newState();
        CurrencyReward.FrozenCurrency skipped = hardReward.freeze(RandomSource.create(5L));
        assertTrue(skipped.isSkipped());
        skippedState.freezeCurrencyReward(0, 0, skipped.amount(), skipped.itemId());
        PendingReward pendingSkipped = PendingReward.load(PendingReward.ofPhase(skippedState, 0, 0).save()).orElseThrow();

        // Recover config before delayed claim
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
        CurrencyProvider.resetCache();

        ProjectState delayedSnapshot = ProjectState.load(pendingSkipped.instanceSnapshot());
        assertEquals(Optional.of(""), delayedSnapshot.frozenRewardItem(0, 0));
        assertTrue(CurrencyReward.resolvePayout(
                delayedSnapshot.frozenReward(0, 0).orElseThrow(), delayedSnapshot.frozenRewardItem(0, 0)).isEmpty());

        List<Component> frozenLines = ProjectManager.rewardLines(phase, delayedSnapshot, 0);
        assertEquals(1, frozenLines.size());
        assertTrue(componentContains(frozenLines.get(0), Items.APPLE.getDescription().getString()));

        List<Component> freshOfferLines = ProjectManager.rewardLines(phase, null, 0);
        assertEquals(2, freshOfferLines.size());
        assertCurrencyRangeLine(freshOfferLines.get(0), 4, 8, Items.DIAMOND);

        // Now test a stored item that later disappears from registry
        ProjectState removedItemState = newState();
        removedItemState.freezeCurrencyReward(0, 0, 6, Optional.of("removedmod:old_coin"));
        PendingReward pendingRemoved = PendingReward.load(PendingReward.ofPhase(removedItemState, 0, 0).save()).orElseThrow();
        ProjectState removedSnapshot = ProjectState.load(pendingRemoved.instanceSnapshot());

        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
        CurrencyProvider.resetCache();
        CurrencyReward.ResolvedPayout emeraldFallback = CurrencyReward.resolvePayout(
                removedSnapshot.frozenReward(0, 0).orElseThrow(), removedSnapshot.frozenRewardItem(0, 0)).orElseThrow();
        assertEquals(Items.EMERALD, emeraldFallback.item());
        assertEquals(6, emeraldFallback.amount());
        assertCurrencyLine(ProjectManager.rewardLines(phase, removedSnapshot, 0).get(0), 6, Items.EMERALD);

        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
        CurrencyProvider.resetCache();
        assertTrue(CurrencyReward.resolvePayout(
                removedSnapshot.frozenReward(0, 0).orElseThrow(), removedSnapshot.frozenRewardItem(0, 0)).isEmpty());
        assertEquals(1, ProjectManager.rewardLines(phase, removedSnapshot, 0).size());
    }

    @Test
    @DisplayName("legacy PendingReward snapshot without frozen_reward_items uses global customCurrencyItem")
    void legacyPendingSnapshotUsesGlobalCustomBehavior() {
        McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
        McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:diamond");
        McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:gold_ingot");
        McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
        CurrencyProvider.resetCache();

        ProjectPhase phase = new ProjectPhase(
                Optional.empty(),
                Map.of(),
                List.of(),
                List.of(new SharedReward(
                        new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(QuestDifficulty.HARD)),
                        SharedRewardTarget.CONTRIBUTORS)),
                Optional.empty()
        );

        ProjectState legacy = newState();
        legacy.freezeReward(0, 0, 5);
        PendingReward pending = PendingReward.load(PendingReward.ofPhase(legacy, 0, 0).save()).orElseThrow();
        ProjectState savedSnapshot = ProjectState.load(pending.instanceSnapshot());
        assertEquals(Optional.empty(), savedSnapshot.frozenRewardItem(0, 0));
        assertFalse(savedSnapshot.save().contains("frozen_reward_items"));

        CurrencyReward.ResolvedPayout payout = CurrencyReward.resolvePayout(
                savedSnapshot.frozenReward(0, 0).orElseThrow(), savedSnapshot.frozenRewardItem(0, 0)).orElseThrow();
        assertEquals(Items.DIAMOND, payout.item());
        assertEquals(5, payout.amount());
        assertCurrencyLine(ProjectManager.rewardLines(phase, savedSnapshot, 0).get(0), 5, Items.DIAMOND);
    }
}
