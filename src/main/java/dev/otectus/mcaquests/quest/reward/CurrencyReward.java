package dev.otectus.mcaquests.quest.reward;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.quest.QuestDifficulty;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A <em>semantic</em> money reward: "pay the player some currency", leaving the server to decide what
 * currency means (spec 1.1.0). Vanilla emeralds by default; a server can switch every currency reward in
 * every pack to Create: Numismatics coins, Numismatic Overhaul coins, or custom global/per-difficulty
 * items with config lines alone, without any datapack being rewritten — see {@link CurrencyProvider}.
 *
 * <pre>
 * { "type": "mcaquests:currency" }                          // range from the quest's difficulty band
 * { "type": "mcaquests:currency", "difficulty": "hard" }    // range from an explicit band
 * { "type": "mcaquests:currency", "min": 4, "max": 9 }      // explicit range, ignores the bands
 * </pre>
 *
 * <p><b>Both the resolved item and the amount are frozen once</b>, when the quest is accepted (or when a
 * project phase distributes), and stored on the {@code ActiveQuest} (or {@code ProjectState}). Re-opening
 * the menu, reconnecting, reloading the world, changing config, or a retried turn-in packet all reuse that
 * stored snapshot — there is no path that rerolls or silently switches an accepted reward.
 */
public record CurrencyReward(Optional<Integer> min, Optional<Integer> max,
                             Optional<QuestDifficulty> difficulty) implements QuestReward {

    public static final MapCodec<CurrencyReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.INT, "min").forGetter(CurrencyReward::min),
            StrictCodecs.strictOptional(Codec.INT, "max").forGetter(CurrencyReward::max),
            StrictCodecs.strictOptional(QuestDifficulty.CODEC, "difficulty").forGetter(CurrencyReward::difficulty)
    ).apply(instance, CurrencyReward::new));

    /** Frozen accept/distribution result: resolved item id (empty when skipped under {@code DISABLE}) and rolled amount. */
    public record FrozenCurrency(int amount, Optional<String> itemId) {
        public boolean isSkipped() {
            return itemId.isEmpty();
        }
    }

    /** Server-authoritative payout item and amount resolved from a frozen snapshot. */
    public record ResolvedPayout(Item item, int amount) {
    }

    /** Pure id-based payout result (for registry-free unit tests). */
    public record ResolvedPayoutId(String itemId, int amount) {
    }

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.CURRENCY;
    }

    public QuestDifficulty effectiveDifficulty() {
        return difficulty.orElse(QuestDifficulty.DEFAULT);
    }

    public CurrencyReward withFallbackDifficulty(Optional<QuestDifficulty> questDifficulty) {
        return difficulty.isPresent() ? this : new CurrencyReward(min, max, questDifficulty);
    }

    /**
     * The offer-card summary: an honest range, a single number when the range has no spread, or
     * {@code Optional.empty()} when the resolved item is disabled via {@code currencyFallback = DISABLE}.
     */
    public Optional<Component> describeOffer() {
        Optional<Item> itemOpt = CurrencyProvider.currencyItem(effectiveDifficulty());
        if (itemOpt.isEmpty()) {
            return Optional.empty();
        }
        int low = effectiveMin();
        int high = effectiveMax();
        Component name = itemOpt.get().getDescription();
        return Optional.of(low == high
                ? Component.translatable("mcaquests.reward.currency", name, low)
                : Component.translatable("mcaquests.reward.currency_range", name, low, high));
    }

    @Override
    public Component describe() {
        return describeOffer().orElse(Component.empty());
    }

    @Override
    public List<ItemStack> previewIcons() {
        Optional<Item> itemOpt = CurrencyProvider.currencyItem(effectiveDifficulty());
        if (itemOpt.isEmpty()) {
            return List.of();
        }
        int low = effectiveMin();
        int high = effectiveMax();
        if (high <= 0) {
            return List.of();
        }
        int iconCount = low == high ? low : 1;
        return List.of(RewardStacks.previewIcon(new ItemStack(itemOpt.get(), iconCount)));
    }

    /** Legacy display helper assuming no frozen item snapshot (global {@code CUSTOM} fallback semantics). */
    public Component describeFrozen(int amount) {
        return describeFrozen(amount, Optional.empty()).orElse(Component.empty());
    }

    /**
     * The accepted-quest / distributed-phase summary: the exact frozen item and amount, or
     * {@code Optional.empty()} when skipped at freeze time or when the stored item is gone under
     * {@code currencyFallback = DISABLE}.
     */
    public Optional<Component> describeFrozen(int amount, Optional<String> frozenItem) {
        Optional<Item> itemOpt = CurrencyProvider.resolveFrozenItem(frozenItem);
        if (itemOpt.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Component.translatable("mcaquests.reward.currency", itemOpt.get().getDescription(), amount));
    }

    /** Preview icon matching the frozen currency reward, or empty when amount <= 0 or skipped/disabled. */
    public List<ItemStack> previewIconsFrozen(int amount, Optional<String> frozenItem) {
        if (amount <= 0) {
            return List.of();
        }
        Optional<Item> itemOpt = CurrencyProvider.resolveFrozenItem(frozenItem);
        if (itemOpt.isEmpty()) {
            return List.of();
        }
        return List.of(RewardStacks.previewIcon(new ItemStack(itemOpt.get(), amount)));
    }

    /**
     * Resolves and rolls this currency reward once at the freeze point (quest accept or project phase
     * distribution), capturing both the rolled amount and the resolved item id (or skipped outcome).
     */
    public FrozenCurrency freeze(RandomSource random) {
        Optional<String> resolved = CurrencyProvider.resolveCurrencyId(effectiveDifficulty());
        if (resolved.isEmpty()) {
            return new FrozenCurrency(0, Optional.empty());
        }
        return new FrozenCurrency(roll(random), resolved);
    }

    /** Pure id-based variant of {@link #freeze(RandomSource)} for registry-free tests. */
    public FrozenCurrency freeze(RandomSource random, Predicate<String> itemExists) {
        Optional<String> resolved = CurrencyProvider.resolveCurrencyId(effectiveDifficulty(), itemExists);
        if (resolved.isEmpty()) {
            return new FrozenCurrency(0, Optional.empty());
        }
        return new FrozenCurrency(roll(random), resolved);
    }

    /**
     * Rolls this reward's payout for one acceptance, already scaled by {@code currencyRewardMultiplier}
     * and clamped to at least 0. Call once, at accept time, and persist the result.
     */
    public int roll(RandomSource random) {
        // Roll on the RAW range and scale once. Rolling on the already-scaled range and scaling again
        // would apply the multiplier twice, paying 4x at a multiplier of 2.
        int low = rawMin();
        int high = Math.max(low, rawMax());
        long width = (long) high - low + 1;
        int rolled = low >= high ? low : width <= Integer.MAX_VALUE ? low + random.nextInt((int) width)
                : (int) (low + (random.nextLong() >>> 1) % width);
        return scale(rolled);
    }

    /** Resolves the live payout item and amount from a frozen snapshot, or empty if nothing should be granted. */
    public static Optional<ResolvedPayout> resolvePayout(int amount, Optional<String> frozenItem) {
        if (amount <= 0) {
            return Optional.empty();
        }
        return CurrencyProvider.resolveFrozenItem(frozenItem).map(item -> new ResolvedPayout(item, amount));
    }

    /** Pure id-based payout resolution for registry-free tests. */
    public static Optional<ResolvedPayoutId> resolvePayoutId(int amount, Optional<String> frozenItem,
                                                           Predicate<String> exists) {
        if (amount <= 0) {
            return Optional.empty();
        }
        return CurrencyProvider.resolveFrozenItemId(frozenItem, exists).map(id -> new ResolvedPayoutId(id, amount));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Granting without a frozen amount should not happen — every path that accepts a quest freezes one
     * first — so this rolls and resolves once only as a last-resort safety net (e.g. a reward added to a
     * quest a player had already accepted, or a branch node outcome reward) and says so in the log.
     */
    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        McaQuests.LOGGER.debug("[MCA: Quests] Currency reward granted with no frozen amount; rolling now.");
        FrozenCurrency rolled = freeze(player.getRandom());
        if (!rolled.isSkipped()) {
            grantFrozen(player, rolled.amount(), rolled.itemId());
        }
    }

    /** Pays {@code amount} using the frozen item snapshot (or legacy global fallback when empty). */
    public void grantFrozen(ServerPlayer player, int amount, Optional<String> frozenItem) {
        resolvePayout(amount, frozenItem)
                .ifPresent(payout -> ItemRewardDelivery.grant(player, payout.item(), payout.amount()));
    }

    /** Legacy frozen grant lacking an item snapshot: retains stored amount and uses global CUSTOM behavior. */
    public void grantAmount(ServerPlayer player, int amount) {
        grantFrozen(player, amount, Optional.empty());
    }

    /** Pays {@code amount} of the server-configured currency directly for spot/commission settlements. */
    public static void payoutConfiguredCurrency(ServerPlayer player, int amount) {
        if (player == null || amount <= 0) {
            return;
        }
        CurrencyProvider.currencyItem().ifPresent(item -> ItemRewardDelivery.grant(player, item, amount));
    }

    /** The band's (or the explicit) low end, after scaling — the number shown to the player. */
    public int effectiveMin() {
        return scale(rawMin());
    }

    /** The band's (or the explicit) high end, after scaling — the number shown to the player. */
    public int effectiveMax() {
        return scale(Math.max(rawMin(), rawMax()));
    }

    /** The unscaled low end: the explicit {@code min} if given, else the difficulty band's. */
    private int rawMin() {
        return min.orElseGet(() -> bandMin(effectiveDifficulty()));
    }

    /**
     * The unscaled high end. Clamped up to {@link #rawMin()} so a pack that writes {@code max < min}
     * (reported as a load error, but still loadable) degrades to a fixed payout instead of making
     * {@code roll} call {@code nextInt} with a non-positive bound.
     */
    private int rawMax() {
        return Math.max(rawMin(), max.orElseGet(() -> bandMax(effectiveDifficulty())));
    }

    private static int scale(int amount) {
        return RewardAmounts.positiveScaled(amount, McaQuestsConfig.COMMON.currencyRewardMultiplier.get());
    }

    private static int bandMin(QuestDifficulty band) {
        return switch (band) {
            case EASY -> McaQuestsConfig.COMMON.easyCurrencyMin.get();
            case MEDIUM -> McaQuestsConfig.COMMON.mediumCurrencyMin.get();
            case HARD -> McaQuestsConfig.COMMON.hardCurrencyMin.get();
        };
    }

    private static int bandMax(QuestDifficulty band) {
        return switch (band) {
            case EASY -> McaQuestsConfig.COMMON.easyCurrencyMax.get();
            case MEDIUM -> McaQuestsConfig.COMMON.mediumCurrencyMax.get();
            case HARD -> McaQuestsConfig.COMMON.hardCurrencyMax.get();
        };
    }

    /** Cross-field validation surfaced by the loader: a reversed or negative range is an authoring error. */
    public void validate(String prefix, List<String> errors) {
        if (min.isPresent() && min.get() < 0) {
            errors.add(prefix + " has a negative currency 'min' (" + min.get() + ").");
        }
        if (max.isPresent() && max.get() < 0) {
            errors.add(prefix + " has a negative currency 'max' (" + max.get() + ").");
        }
        if (min.isPresent() && max.isPresent() && min.get() > max.get()) {
            errors.add(prefix + " has currency 'min' (" + min.get() + ") greater than 'max' (" + max.get() + ").");
        }
    }
}
