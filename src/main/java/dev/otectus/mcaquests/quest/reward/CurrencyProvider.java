package dev.otectus.mcaquests.quest.reward;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyFallback;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyProviderMode;
import dev.otectus.mcaquests.quest.QuestDifficulty;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Resolves the item that {@link CurrencyReward} pays out in, per the server's {@code currencyProvider}
 * and optional per-difficulty {@code CUSTOM} overrides.
 *
 * <p>The Create: Numismatics, Numismatic Overhaul, and {@code CUSTOM} providers are deliberately
 * <b>id-based</b>: the item is looked up in the item registry by {@link ResourceLocation}, so MCA: Quests
 * contains no reference to any currency mod's classes, needs no compile-time dependency on it, and
 * cannot trigger a classload when the mod is absent.
 *
 * <p>Resolution failures are reported <b>once per distinct (mode, configKey, id, fallback)</b> rather than
 * once per turn-in, and cleared on config/datapack reload and server lifecycle resets.
 */
public final class CurrencyProvider {

    /** Ids already reported as unresolvable in the active session/reload window. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    /** Incremented whenever cached lookup state/warnings are cleared on reload. */
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private static final String AIR_ID = "minecraft:air";

    /** Vanilla's emerald id, used both as the VANILLA provider and as the universal fallback. */
    public static final String EMERALD_ID = "minecraft:emerald";

    private CurrencyProvider() {
    }

    /** Selected provider setting before registry lookup, retaining which config key supplied it. */
    public record ConfiguredCurrency(CurrencyProviderMode mode, String configKey, String rawId) {
        public String trimmedId() {
            return rawId == null ? "" : rawId.trim();
        }
    }

    /**
     * The item to pay out globally (or for a legacy snapshot lacking an item ID), or {@code empty} when the
     * configured provider is unavailable and {@code currencyFallback} is {@code DISABLE}.
     */
    public static Optional<Item> currencyItem() {
        return currencyItem(null);
    }

    /**
     * The item to pay out for {@code difficulty} (or global {@code customCurrencyItem} when
     * {@code difficulty == null}), or {@code empty} when unresolvable under {@code DISABLE}.
     */
    public static Optional<Item> currencyItem(@Nullable QuestDifficulty difficulty) {
        return resolveCurrencyId(difficulty, CurrencyProvider::existsInRegistry)
                .flatMap(CurrencyProvider::lookupRegisteredItem);
    }

    /** Global / legacy currency id resolution without difficulty overrides. */
    public static Optional<String> resolveCurrencyId(Predicate<String> exists) {
        return resolveCurrencyId(null, exists);
    }

    /** Live-registry currency id resolution for {@code difficulty}. */
    public static Optional<String> resolveCurrencyId(@Nullable QuestDifficulty difficulty) {
        return resolveCurrencyId(difficulty, CurrencyProvider::existsInRegistry);
    }

    /**
     * Decides <em>which item id</em> to pay in for {@code difficulty}, given a predicate that says
     * whether a canonical {@link ResourceLocation} string is registered and usable.
     *
     * <p>When {@code currencyProvider == CUSTOM} and a nonblank per-difficulty override fails validation or
     * registry lookup, {@code currencyFallback} is applied directly (never falling back to
     * {@code customCurrencyItem}).
     */
    public static Optional<String> resolveCurrencyId(@Nullable QuestDifficulty difficulty,
                                                     Predicate<String> exists) {
        ConfiguredCurrency selected = configured(difficulty);
        String raw = selected.trimmedId();
        Optional<ResourceLocation> parsed = parseUsableItemId(raw);
        if (parsed.isPresent()) {
            String canonical = parsed.get().toString();
            if (exists.test(canonical)) {
                return Optional.of(canonical);
            }
        }
        warnOnce(selected.mode(), selected.configKey(), raw);
        return applyFallback(exists);
    }

    /**
     * Resolves a stored/frozen currency item snapshot. Missing/removed/unusable stored items apply
     * {@code currencyFallback} directly.
     */
    public static Optional<String> resolveStoredItemId(@Nullable String storedItemId, Predicate<String> exists) {
        String raw = trimOrEmpty(storedItemId);
        Optional<ResourceLocation> parsed = parseUsableItemId(raw);
        if (parsed.isPresent()) {
            String canonical = parsed.get().toString();
            if (exists.test(canonical)) {
                return Optional.of(canonical);
            }
        }
        warnOnceStored(raw);
        return applyFallback(exists);
    }

    /**
     * Resolves a frozen item state:
     * <ul>
     *   <li>{@code Optional.empty()}: legacy save lacking an item snapshot — uses global provider behavior
     *       ({@code difficulty == null}, ignoring per-difficulty overrides).</li>
     *   <li>{@code Optional.of("")}: explicitly frozen as skipped ({@code DISABLE}) — stays skipped.</li>
     *   <li>{@code Optional.of(id)}: stored item id — resolves that item directly or applies
     *       {@code currencyFallback} if it disappeared.</li>
     * </ul>
     */
    public static Optional<String> resolveFrozenItemId(Optional<String> frozenItem, Predicate<String> exists) {
        if (frozenItem == null || frozenItem.isEmpty()) {
            return resolveCurrencyId(null, exists);
        }
        String raw = trimOrEmpty(frozenItem.get());
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        return resolveStoredItemId(raw, exists);
    }

    /** Resolves a frozen item snapshot against the live item registry. */
    public static Optional<Item> resolveFrozenItem(Optional<String> frozenItem) {
        return resolveFrozenItemId(frozenItem, CurrencyProvider::existsInRegistry)
                .flatMap(CurrencyProvider::lookupRegisteredItem);
    }

    /**
     * Selects the configured entry (mode, config key, trimmed raw id) for {@code difficulty} without
     * touching the item registry.
     */
    public static ConfiguredCurrency configured(@Nullable QuestDifficulty difficulty) {
        CurrencyProviderMode mode = McaQuestsConfig.COMMON.currencyProvider.get();
        return switch (mode) {
            case VANILLA -> new ConfiguredCurrency(mode, "currencyProvider", EMERALD_ID);
            case NUMISMATICS -> new ConfiguredCurrency(
                    mode, "numismaticsCurrencyItem", trimOrEmpty(McaQuestsConfig.COMMON.numismaticsCurrencyItem.get()));
            case NUMISMATIC_OVERHAUL -> new ConfiguredCurrency(
                    mode, "numismaticOverhaulCurrencyItem",
                    trimOrEmpty(McaQuestsConfig.COMMON.numismaticOverhaulCurrencyItem.get()));
            case CUSTOM -> selectCustom(difficulty);
        };
    }

    /** Global configured item id, purely for display and diagnostics (never touches the registry). */
    public static String configuredId() {
        return configured(null).trimmedId();
    }

    /** Difficulty-aware configured item id, purely for display and diagnostics (never touches the registry). */
    public static String configuredId(@Nullable QuestDifficulty difficulty) {
        return configured(difficulty).trimmedId();
    }

    /**
     * Parses and validates an item id string for currency use: rejects blank ids, leading {@code :},
     * empty paths (such as {@code "mod:"}), invalid {@link ResourceLocation} syntax, and {@code minecraft:air}.
     */
    public static Optional<ResourceLocation> parseUsableItemId(@Nullable String raw) {
        String trimmed = trimOrEmpty(raw);
        if (trimmed.isEmpty() || trimmed.startsWith(":")) {
            return Optional.empty();
        }
        ResourceLocation parsed = ResourceLocation.tryParse(trimmed);
        if (parsed == null || parsed.getPath().isEmpty() || AIR_ID.equals(parsed.toString())) {
            return Optional.empty();
        }
        return Optional.of(parsed);
    }

    /**
     * Registry lookup by id. Checks {@code containsKey}, rejects {@code Items.AIR}, and rejects items
     * whose default stack is empty so absent or unusable entries take {@code currencyFallback}.
     */
    public static Optional<Item> lookupRegisteredItem(@Nullable String id) {
        Optional<ResourceLocation> parsedOpt = parseUsableItemId(id);
        if (parsedOpt.isEmpty()) {
            return Optional.empty();
        }
        ResourceLocation parsed = parsedOpt.get();
        if (!BuiltInRegistries.ITEM.containsKey(parsed)) {
            return Optional.empty();
        }
        Item item = BuiltInRegistries.ITEM.get(parsed);
        if (item == null || item == Items.AIR || new ItemStack(item).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(item);
    }

    private static boolean existsInRegistry(String id) {
        return lookupRegisteredItem(id).isPresent();
    }

    private static ConfiguredCurrency selectCustom(@Nullable QuestDifficulty difficulty) {
        if (difficulty != null) {
            String key = switch (difficulty) {
                case EASY -> "easyCurrencyItem";
                case MEDIUM -> "mediumCurrencyItem";
                case HARD -> "hardCurrencyItem";
            };
            String override = trimOrEmpty(switch (difficulty) {
                case EASY -> McaQuestsConfig.COMMON.easyCurrencyItem.get();
                case MEDIUM -> McaQuestsConfig.COMMON.mediumCurrencyItem.get();
                case HARD -> McaQuestsConfig.COMMON.hardCurrencyItem.get();
            });
            if (!override.isEmpty()) {
                return new ConfiguredCurrency(CurrencyProviderMode.CUSTOM, key, override);
            }
        }
        return new ConfiguredCurrency(
                CurrencyProviderMode.CUSTOM,
                "customCurrencyItem",
                trimOrEmpty(McaQuestsConfig.COMMON.customCurrencyItem.get()));
    }

    private static Optional<String> applyFallback(Predicate<String> exists) {
        if (McaQuestsConfig.COMMON.currencyFallback.get() != CurrencyFallback.EMERALDS) {
            return Optional.empty();
        }
        return exists.test(EMERALD_ID) ? Optional.of(EMERALD_ID) : Optional.empty();
    }

    private static String trimOrEmpty(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private static void warnOnce(CurrencyProviderMode mode, String configKey, String id) {
        CurrencyFallback fallback = McaQuestsConfig.COMMON.currencyFallback.get();
        String dedupeKey = mode.name() + "|" + configKey + "|" + id + "|" + fallback.name();
        if (!WARNED.add(dedupeKey)) {
            return;
        }
        String consequence = fallback == CurrencyFallback.EMERALDS
                ? "Falling back to emeralds"
                : "Skipping that currency reward";
        McaQuests.LOGGER.warn("[MCA: Quests] currencyProvider is {} ({} = '{}'), which is missing, malformed,"
                        + " or unusable in the item registry (is the mod installed?). {} until this is fixed.",
                mode, configKey, id, consequence);
    }

    private static void warnOnceStored(String storedId) {
        CurrencyFallback fallback = McaQuestsConfig.COMMON.currencyFallback.get();
        String dedupeKey = "STORED|" + storedId + "|" + fallback.name();
        if (!WARNED.add(dedupeKey)) {
            return;
        }
        String consequence = fallback == CurrencyFallback.EMERALDS
                ? "Falling back to emeralds"
                : "Skipping that currency reward";
        McaQuests.LOGGER.warn("[MCA: Quests] Frozen currency reward item '{}' is missing, malformed, or"
                        + " unusable in the item registry. {} until the item is available.",
                storedId, consequence);
    }

    /** Clears cached warning state on config/datapack reloads and server lifecycle transitions. */
    public static void resetCache() {
        WARNED.clear();
        GENERATION.incrementAndGet();
    }

    /** Test hook: clears the once-per-issue warning memo and advances the cache generation. */
    public static void resetWarnings() {
        resetCache();
    }

    /** Monotonic counter incremented on every {@link #resetCache()} call. */
    public static int generation() {
        return GENERATION.get();
    }

    /** Snapshot of distinct issue keys already warned on in the current reload window (for tests). */
    public static Set<String> warnedIssues() {
        return Set.copyOf(WARNED);
    }
}
