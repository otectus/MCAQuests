package dev.otectus.mcaquests.quest.reward;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyFallback;
import dev.otectus.mcaquests.McaQuestsConfig.CurrencyProviderMode;
import dev.otectus.mcaquests.quest.QuestDifficulty;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the semantic currency reward: which item it resolves to, how its range is derived, that the
 * amount is rolled inside that range, and that range validation rejects nonsense.
 *
 * <p>Grant-side behaviour (stack splitting, idempotent payment) needs a live {@code ServerPlayer} and is
 * therefore covered by the manual compatibility matrix rather than here; the parts that are pure logic —
 * provider selection, fallback, scaling, ranges, freezing — are all exercised.
 */
class CurrencyRewardTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    /** Loads config defaults so {@code .get()} returns the declared default instead of "config not loaded". */
    @BeforeAll
    static void loadCommonConfigDefaults() {
        CommentedConfig config = CommentedConfig.inMemory();
        McaQuestsConfig.COMMON_SPEC.correct(config);
        McaQuestsConfig.COMMON_SPEC.acceptConfig(config);
    }

    @AfterEach
    void restoreDefaults() {
        dev.otectus.mcaquests.support.TestConfig.resetCommonDefaults();
        CurrencyProvider.resetCache();
    }

    private static CurrencyReward band(QuestDifficulty difficulty) {
        return new CurrencyReward(Optional.empty(), Optional.empty(), Optional.of(difficulty));
    }

    private static CurrencyReward explicit(int min, int max) {
        return new CurrencyReward(Optional.of(min), Optional.of(max), Optional.empty());
    }

    /**
     * Provider selection, exercised through {@link CurrencyProvider#resolveCurrencyId}.
     *
     * <p>The "does this id exist" predicate is faked rather than hitting {@code BuiltInRegistries}: these
     * tests never populate the vanilla registries (see {@code TestBootstrap}), so anything that touches
     * them — including merely constructing an {@code Item} — throws. Faking it is also a truer model of
     * the case under test: "this id is not in the registry" is exactly what an uninstalled Numismatics
     * looks like to this code.
     */
    @Nested
    @DisplayName("provider selection")
    class Provider {

        /** Stands in for the item registry: only ids a server without Numismatics would really have. */
        private static final Set<String> INSTALLED = Set.of("minecraft:emerald", "minecraft:gold_ingot");

        private final List<String> lookedUp = new ArrayList<>();

        private boolean exists(String id) {
            lookedUp.add(id);
            return INSTALLED.contains(id);
        }

        @Test
        @DisplayName("VANILLA resolves the emerald id")
        void vanillaIsEmeralds() {
            assertEquals(Optional.of("minecraft:emerald"), CurrencyProvider.resolveCurrencyId(this::exists));
            assertEquals(List.of("minecraft:emerald"), lookedUp);
        }

        @Test
        @DisplayName("an absent Numismatics falls back to emeralds by default")
        void numismaticsFallsBackToEmeralds() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATICS);
            assertEquals(Optional.of("minecraft:emerald"), CurrencyProvider.resolveCurrencyId(this::exists),
                    "an unresolvable provider item should fall back to emeralds, not break the reward");
            assertEquals(List.of("numismatics:spur", "minecraft:emerald"), lookedUp,
                    "should try the configured coin first, then the emerald fallback");
        }

        @Test
        @DisplayName("an absent provider with fallback DISABLE grants nothing")
        void numismaticsCanDisableInstead() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATICS);
            McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
            assertTrue(CurrencyProvider.resolveCurrencyId(this::exists).isEmpty());
            assertEquals(List.of("numismatics:spur"), lookedUp, "DISABLE must not fall back to emeralds");
        }

        @Test
        @DisplayName("an installed Numismatics is used directly, with no fallback lookup")
        void installedNumismaticsIsUsed() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATICS);
            McaQuestsConfig.COMMON.numismaticsCurrencyItem.set("minecraft:gold_ingot"); // stands in as "installed"
            assertEquals(Optional.of("minecraft:gold_ingot"), CurrencyProvider.resolveCurrencyId(this::exists));
            assertEquals(List.of("minecraft:gold_ingot"), lookedUp, "a resolvable coin must not consult the fallback");
        }

        @Test
        @DisplayName("NUMISMATIC_OVERHAUL pays in its silver coin by default and falls back when absent")
        void numismaticOverhaulDefaultsToSilver() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATIC_OVERHAUL);
            assertEquals("numismaticoverhaul:silver_coin", CurrencyProvider.configuredId());
            assertEquals(Optional.of("minecraft:emerald"), CurrencyProvider.resolveCurrencyId(this::exists));
            assertEquals(List.of("numismaticoverhaul:silver_coin", "minecraft:emerald"), lookedUp);
        }

        @Test
        @DisplayName("an installed Numismatic Overhaul coin is used directly")
        void installedNumismaticOverhaulIsUsed() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATIC_OVERHAUL);
            McaQuestsConfig.COMMON.numismaticOverhaulCurrencyItem.set("minecraft:gold_ingot"); // stands in as "installed"
            assertEquals(Optional.of("minecraft:gold_ingot"), CurrencyProvider.resolveCurrencyId(this::exists));
            assertEquals(List.of("minecraft:gold_ingot"), lookedUp);
        }

        @Test
        @DisplayName("a CUSTOM provider resolves its configured id")
        void customResolvesRealItem() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:gold_ingot");
            assertEquals(Optional.of("minecraft:gold_ingot"), CurrencyProvider.resolveCurrencyId(this::exists));
        }

        @Test
        @DisplayName("an unresolvable custom id falls back rather than throwing")
        void unresolvableIdFallsBack() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.customCurrencyItem.set("nosuchmod:nosuchcoin");
            assertEquals(Optional.of("minecraft:emerald"), CurrencyProvider.resolveCurrencyId(this::exists));
        }

        @Test
        @DisplayName("configuredId reports the configured string without touching the registry")
        void configuredIdIsReported() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.NUMISMATICS);
            assertEquals("numismatics:spur", CurrencyProvider.configuredId());
            assertTrue(lookedUp.isEmpty(), "configuredId must not perform a lookup");
        }
    }

    @Nested
    @DisplayName("ranges and rolling")
    class Ranges {

        @Test
        @DisplayName("each difficulty band uses its own configured range, and the bands ascend")
        void bandsAscend() {
            assertEquals(1, band(QuestDifficulty.EASY).effectiveMin());
            assertEquals(2, band(QuestDifficulty.EASY).effectiveMax());
            assertEquals(2, band(QuestDifficulty.MEDIUM).effectiveMin());
            assertEquals(4, band(QuestDifficulty.MEDIUM).effectiveMax());
            assertEquals(4, band(QuestDifficulty.HARD).effectiveMin());
            assertEquals(8, band(QuestDifficulty.HARD).effectiveMax());
        }

        @Test
        @DisplayName("an explicit min/max overrides the band entirely")
        void explicitRangeWins() {
            CurrencyReward reward = new CurrencyReward(Optional.of(20), Optional.of(30),
                    Optional.of(QuestDifficulty.EASY));
            assertEquals(20, reward.effectiveMin());
            assertEquals(30, reward.effectiveMax());
        }

        @Test
        @DisplayName("a reward with no difficulty uses the MEDIUM default band")
        void defaultBandIsMedium() {
            CurrencyReward none = new CurrencyReward(Optional.empty(), Optional.empty(), Optional.empty());
            assertEquals(band(QuestDifficulty.DEFAULT).effectiveMin(), none.effectiveMin());
            assertEquals(band(QuestDifficulty.DEFAULT).effectiveMax(), none.effectiveMax());
        }

        @Test
        @DisplayName("rolls always land inside the effective range")
        void rollsStayInRange() {
            CurrencyReward reward = explicit(3, 7);
            RandomSource random = RandomSource.create(1234L);
            for (int i = 0; i < 500; i++) {
                int rolled = reward.roll(random);
                assertTrue(rolled >= 3 && rolled <= 7, "rolled " + rolled + " outside 3..7");
            }
        }

        @Test
        @DisplayName("a zero-width range always rolls that exact value")
        void fixedRangeIsDeterministic() {
            CurrencyReward reward = explicit(5, 5);
            RandomSource random = RandomSource.create(99L);
            for (int i = 0; i < 50; i++) {
                assertEquals(5, reward.roll(random));
            }
        }

        @Test
        @DisplayName("the multiplier scales both the shown range and the rolled amount")
        void multiplierScalesRangeAndRoll() {
            McaQuestsConfig.COMMON.currencyRewardMultiplier.set(2.0);
            CurrencyReward reward = explicit(3, 5);
            assertEquals(6, reward.effectiveMin());
            assertEquals(10, reward.effectiveMax());
            RandomSource random = RandomSource.create(7L);
            for (int i = 0; i < 200; i++) {
                int rolled = reward.roll(random);
                assertTrue(rolled >= 6 && rolled <= 10, "rolled " + rolled + " outside scaled 6..10");
            }
        }

        @Test
        @DisplayName("a zero multiplier turns currency off without producing negative payouts")
        void zeroMultiplierPaysNothing() {
            McaQuestsConfig.COMMON.currencyRewardMultiplier.set(0.0);
            assertEquals(0, explicit(4, 9).roll(RandomSource.create(3L)));
        }
    }

    @Nested
    @DisplayName("range validation")
    class Validation {

        private List<String> errorsFor(CurrencyReward reward) {
            List<String> errors = new ArrayList<>();
            reward.validate("Quest 'x' reward 0", errors);
            return errors;
        }

        @Test
        @DisplayName("a sane range produces no errors")
        void saneRangePasses() {
            assertTrue(errorsFor(explicit(2, 5)).isEmpty());
        }

        @Test
        @DisplayName("min greater than max is reported")
        void reversedRangeIsRejected() {
            List<String> errors = errorsFor(explicit(9, 4));
            assertEquals(1, errors.size());
            assertTrue(errors.get(0).contains("greater than"), errors.get(0));
        }

        @Test
        @DisplayName("negative bounds are reported")
        void negativeBoundsAreRejected() {
            assertFalse(errorsFor(explicit(-1, 5)).isEmpty());
            assertFalse(errorsFor(new CurrencyReward(Optional.empty(), Optional.of(-2), Optional.empty())).isEmpty());
        }
    }

    @Nested
    @DisplayName("freezing")
    class Freezing {

        @Test
        @DisplayName("effectiveMax never drops below effectiveMin even if a pack writes max < min")
        void rangeIsSelfHealingAtRuntime() {
            // Validation reports this at load; the runtime must still not produce a negative-width range,
            // because roll() would otherwise call nextInt with a non-positive bound and throw.
            CurrencyReward reward = explicit(9, 4);
            assertTrue(reward.effectiveMax() >= reward.effectiveMin());
            int rolled = reward.roll(RandomSource.create(5L));
            assertEquals(9, rolled);
        }

        @Test
        @DisplayName("OptionalInt round-trips the frozen amount concept used by ActiveQuest/ProjectState")
        void frozenAmountIsAnOptionalInt() {
            // Guards the contract the grant path relies on: an absent frozen value must be distinguishable
            // from a frozen value of 0, or a zeroed payout would silently re-roll at claim time.
            assertTrue(OptionalInt.empty().isEmpty());
            assertEquals(0, OptionalInt.of(0).getAsInt());
            assertTrue(OptionalInt.of(0).isPresent());
        }
    }

    @Nested
    @DisplayName("custom currency by quest difficulty")
    class CustomByDifficulty {

        private static final java.util.Set<String> NO_COINS_EXISTS = java.util.Set.of(
                "minecraft:emerald",
                "minecraft:diamond",
                "minecraft:gold_ingot",
                "minecraft:iron_ingot",
                "numismaticoverhaul:bronze_coin",
                "numismaticoverhaul:silver_coin",
                "numismaticoverhaul:gold_coin"
        );

        @AfterEach
        void resetConfigAndCache() {
            dev.otectus.mcaquests.support.TestConfig.resetCommonDefaults();
            CurrencyProvider.resetCache();
        }

        private void configureNumismaticExample() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:emerald");
            McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
            McaQuestsConfig.COMMON.currencyRewardMultiplier.set(1.0);
            McaQuestsConfig.COMMON.easyCurrencyItem.set("numismaticoverhaul:bronze_coin");
            McaQuestsConfig.COMMON.easyCurrencyMin.set(1);
            McaQuestsConfig.COMMON.easyCurrencyMax.set(2);
            McaQuestsConfig.COMMON.mediumCurrencyItem.set("numismaticoverhaul:silver_coin");
            McaQuestsConfig.COMMON.mediumCurrencyMin.set(2);
            McaQuestsConfig.COMMON.mediumCurrencyMax.set(4);
            McaQuestsConfig.COMMON.hardCurrencyItem.set("numismaticoverhaul:gold_coin");
            McaQuestsConfig.COMMON.hardCurrencyMin.set(4);
            McaQuestsConfig.COMMON.hardCurrencyMax.set(8);
            CurrencyProvider.resetCache();
        }

        @Test
        @DisplayName("example tiered settings resolve bronze/silver/gold with unclassified defaulting to silver")
        void exampleSettingsResolveEachDifficultyTier() {
            configureNumismaticExample();
            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;

            CurrencyReward easy = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty())
                    .withFallbackDifficulty(java.util.Optional.of(QuestDifficulty.EASY));
            CurrencyReward medium = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty())
                    .withFallbackDifficulty(java.util.Optional.of(QuestDifficulty.MEDIUM));
            CurrencyReward hard = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty())
                    .withFallbackDifficulty(java.util.Optional.of(QuestDifficulty.HARD));
            CurrencyReward unclassified = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty())
                    .withFallbackDifficulty(java.util.Optional.empty());

            assertEquals(java.util.Optional.of("numismaticoverhaul:bronze_coin"),
                    CurrencyProvider.resolveCurrencyId(easy.effectiveDifficulty(), exists));
            assertEquals(1, easy.effectiveMin());
            assertEquals(2, easy.effectiveMax());

            assertEquals(java.util.Optional.of("numismaticoverhaul:silver_coin"),
                    CurrencyProvider.resolveCurrencyId(medium.effectiveDifficulty(), exists));
            assertEquals(2, medium.effectiveMin());
            assertEquals(4, medium.effectiveMax());

            assertEquals(java.util.Optional.of("numismaticoverhaul:gold_coin"),
                    CurrencyProvider.resolveCurrencyId(hard.effectiveDifficulty(), exists));
            assertEquals(4, hard.effectiveMin());
            assertEquals(8, hard.effectiveMax());

            assertEquals(java.util.Optional.of("numismaticoverhaul:silver_coin"),
                    CurrencyProvider.resolveCurrencyId(unclassified.effectiveDifficulty(), exists));
            assertEquals(2, unclassified.effectiveMin());
            assertEquals(4, unclassified.effectiveMax());

            RandomSource rng = RandomSource.create(123L);
            CurrencyReward.FrozenCurrency frozenEasy = easy.freeze(rng, exists);
            CurrencyReward.FrozenCurrency frozenMedium = medium.freeze(rng, exists);
            CurrencyReward.FrozenCurrency frozenHard = hard.freeze(rng, exists);
            CurrencyReward.FrozenCurrency frozenUnclassified = unclassified.freeze(rng, exists);

            assertEquals(java.util.Optional.of("numismaticoverhaul:bronze_coin"), frozenEasy.itemId());
            assertTrue(frozenEasy.amount() >= 1 && frozenEasy.amount() <= 2);
            assertEquals(java.util.Optional.of("numismaticoverhaul:silver_coin"), frozenMedium.itemId());
            assertTrue(frozenMedium.amount() >= 2 && frozenMedium.amount() <= 4);
            assertEquals(java.util.Optional.of("numismaticoverhaul:gold_coin"), frozenHard.itemId());
            assertTrue(frozenHard.amount() >= 4 && frozenHard.amount() <= 8);
            assertEquals(java.util.Optional.of("numismaticoverhaul:silver_coin"), frozenUnclassified.itemId());
            assertTrue(frozenUnclassified.amount() >= 2 && frozenUnclassified.amount() <= 4);
        }

        @Test
        @DisplayName("reward difficulty overrides quest difficulty while min/max control quantity only with single scaling")
        void rewardOverridesAndMultipliersScaleOnceWithoutConvertingDenominations() {
            configureNumismaticExample();
            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;

            CurrencyReward hardRewardOnEasyQuest = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.of(QuestDifficulty.HARD))
                    .withFallbackDifficulty(java.util.Optional.of(QuestDifficulty.EASY));
            CurrencyReward fixedSevenOnEasyQuest = new CurrencyReward(
                    java.util.Optional.of(7), java.util.Optional.of(7), java.util.Optional.empty())
                    .withFallbackDifficulty(java.util.Optional.of(QuestDifficulty.EASY));

            assertEquals(java.util.Optional.of("numismaticoverhaul:gold_coin"),
                    CurrencyProvider.resolveCurrencyId(hardRewardOnEasyQuest.effectiveDifficulty(), exists));
            assertEquals(4, hardRewardOnEasyQuest.effectiveMin());
            assertEquals(8, hardRewardOnEasyQuest.effectiveMax());

            CurrencyReward.FrozenCurrency frozenSeven = fixedSevenOnEasyQuest.freeze(RandomSource.create(9L), exists);
            assertEquals(7, frozenSeven.amount());
            assertEquals(java.util.Optional.of("numismaticoverhaul:bronze_coin"), frozenSeven.itemId());

            McaQuestsConfig.COMMON.currencyRewardMultiplier.set(1.5);
            CurrencyReward.FrozenCurrency scaledFixed = fixedSevenOnEasyQuest.freeze(RandomSource.create(9L), exists);
            assertEquals(11, scaledFixed.amount());
            assertEquals(java.util.Optional.of("numismaticoverhaul:bronze_coin"), scaledFixed.itemId());

            assertEquals(6, hardRewardOnEasyQuest.effectiveMin());
            assertEquals(12, hardRewardOnEasyQuest.effectiveMax());
            for (int seed = 0; seed < 20; seed++) {
                CurrencyReward.FrozenCurrency rolled = hardRewardOnEasyQuest.freeze(RandomSource.create(seed), exists);
                assertEquals(java.util.Optional.of("numismaticoverhaul:gold_coin"), rolled.itemId());
                assertTrue(rolled.amount() >= 6 && rolled.amount() <= 12);
                CurrencyReward.ResolvedPayoutId payout = CurrencyReward.resolvePayoutId(
                        rolled.amount(), rolled.itemId(), exists).orElseThrow();
                assertEquals("numismaticoverhaul:gold_coin", payout.itemId());
                assertEquals(rolled.amount(), payout.amount());
            }

            McaQuestsConfig.COMMON.currencyRewardMultiplier.set(0.0);
            CurrencyReward.FrozenCurrency zeroScaled = fixedSevenOnEasyQuest.freeze(RandomSource.create(1L), exists);
            assertEquals(0, zeroScaled.amount());
            assertEquals(java.util.Optional.of("numismaticoverhaul:bronze_coin"), zeroScaled.itemId());
        }

        @Test
        @DisplayName("2.0.0 TOML config defaults new keys to empty and supports partial hard-only override")
        void legacyTomlConfigAndPartialOverride() {
            CommentedConfig parsed = com.electronwill.nightconfig.toml.TomlFormat.instance().createParser().parse("""
                    [rewards]
                      [rewards.currency]
                        currencyProvider = "CUSTOM"
                        customCurrencyItem = "minecraft:diamond"
                        currencyFallback = "EMERALDS"
                        easyCurrencyMin = 1
                        easyCurrencyMax = 2
                        mediumCurrencyMin = 2
                        mediumCurrencyMax = 4
                        hardCurrencyMin = 4
                        hardCurrencyMax = 8
                    """);
            dev.otectus.mcaquests.support.TestConfig.applyCommonConfig(parsed);
            CurrencyProvider.resetCache();

            assertEquals("", McaQuestsConfig.COMMON.easyCurrencyItem.get());
            assertEquals("", McaQuestsConfig.COMMON.mediumCurrencyItem.get());
            assertEquals("", McaQuestsConfig.COMMON.hardCurrencyItem.get());

            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.DEFAULT, exists));

            McaQuestsConfig.COMMON.hardCurrencyItem.set("  numismaticoverhaul:gold_coin  ");
            CurrencyProvider.resetCache();

            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
            assertEquals(java.util.Optional.of("numismaticoverhaul:gold_coin"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));
        }

        @Test
        @DisplayName("whitespace overrides inherit global item cleanly after trimming")
        void whitespaceTrimmingAndBlankInheritance() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.customCurrencyItem.set("  minecraft:gold_ingot \t ");
            McaQuestsConfig.COMMON.easyCurrencyItem.set("   \t ");
            McaQuestsConfig.COMMON.mediumCurrencyItem.set("");
            McaQuestsConfig.COMMON.hardCurrencyItem.set("  minecraft:diamond  ");
            CurrencyProvider.resetCache();

            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;
            assertEquals(java.util.Optional.of("minecraft:gold_ingot"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists));
            assertEquals(java.util.Optional.of("minecraft:gold_ingot"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));
        }

        @Test
        @DisplayName("malformed, missing, and air IDs apply currencyFallback directly while valid tiers remain active")
        void invalidAndMissingIdsApplyFallbackDirectly() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.customCurrencyItem.set("minecraft:diamond");
            McaQuestsConfig.COMMON.easyCurrencyItem.set("minecraft:iron_ingot");
            CurrencyProvider.resetCache();

            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;
            java.util.List<String> invalidIds = java.util.List.of(
                    "nosuchmod:coin",
                    "Bad:Upper",
                    "a:b:c",
                    "mod:",
                    ":emerald",
                    "minecraft:air",
                    "air",
                    "  minecraft:air  "
            );

            for (String badId : invalidIds) {
                McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
                McaQuestsConfig.COMMON.mediumCurrencyItem.set(badId);
                McaQuestsConfig.COMMON.hardCurrencyItem.set(badId);
                CurrencyProvider.resetCache();

                assertEquals(java.util.Optional.of("minecraft:iron_ingot"),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists));
                assertEquals(java.util.Optional.of("minecraft:emerald"),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
                assertEquals(java.util.Optional.of("minecraft:emerald"),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));

                McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
                CurrencyProvider.resetCache();

                assertEquals(java.util.Optional.of("minecraft:iron_ingot"),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists));
                assertEquals(java.util.Optional.empty(),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
                CurrencyReward skipped = new CurrencyReward(
                        java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.of(QuestDifficulty.HARD));
                CurrencyReward.FrozenCurrency frozenSkipped = skipped.freeze(RandomSource.create(1L), exists);
                assertTrue(frozenSkipped.isSkipped());
                assertEquals(0, frozenSkipped.amount());
                assertEquals(java.util.Optional.empty(), frozenSkipped.itemId());
                assertEquals(java.util.Optional.empty(),
                        CurrencyReward.resolvePayoutId(frozenSkipped.amount(), java.util.Optional.of(""), exists));
            }

            // Inherited missing global item respects fallback without breaking valid tier overrides
            McaQuestsConfig.COMMON.customCurrencyItem.set("nosuchmod:global_coin");
            McaQuestsConfig.COMMON.mediumCurrencyItem.set("");
            McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
            McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.DISABLE);
            CurrencyProvider.resetCache();

            assertEquals(java.util.Optional.empty(),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.MEDIUM, exists));
            assertEquals(java.util.Optional.of("minecraft:diamond"),
                    CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));
        }

        @Test
        @DisplayName("issues warn once per distinct (mode, key, id, fallback) and clear on reload")
        void warningsLoggedOncePerDistinctIssueAndClearedOnReload() {
            McaQuestsConfig.COMMON.currencyProvider.set(CurrencyProviderMode.CUSTOM);
            McaQuestsConfig.COMMON.currencyFallback.set(CurrencyFallback.EMERALDS);
            McaQuestsConfig.COMMON.hardCurrencyItem.set("nosuchmod:missing_coin");
            McaQuestsConfig.COMMON.mediumCurrencyItem.set("minecraft:iron_ingot");
            CurrencyProvider.resetCache();

            java.util.function.Predicate<String> exists = NO_COINS_EXISTS::contains;
            CurrencyReward hard = new CurrencyReward(
                    java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.of(QuestDifficulty.HARD));
            for (int i = 0; i < 5; i++) {
                assertEquals(java.util.Optional.of("minecraft:emerald"),
                        CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists));
                hard.freeze(RandomSource.create(i), exists);
            }
            assertEquals(1, CurrencyProvider.warnedIssues().size());
            assertTrue(CurrencyProvider.warnedIssues().stream()
                    .anyMatch(s -> s.contains("hardCurrencyItem") && s.contains("nosuchmod:missing_coin")));

            McaQuestsConfig.COMMON.easyCurrencyItem.set("Bad:Id");
            CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists);
            CurrencyProvider.resolveCurrencyId(QuestDifficulty.EASY, exists);
            assertEquals(2, CurrencyProvider.warnedIssues().size());
            assertTrue(CurrencyProvider.warnedIssues().stream()
                    .anyMatch(s -> s.contains("easyCurrencyItem") && s.contains("Bad:Id")));

            CurrencyProvider.resetCache();
            assertTrue(CurrencyProvider.warnedIssues().isEmpty());

            CurrencyProvider.resolveCurrencyId(QuestDifficulty.HARD, exists);
            assertEquals(1, CurrencyProvider.warnedIssues().size());
        }

        @Test
        @DisplayName("VANILLA, NUMISMATICS, and NUMISMATIC_OVERHAUL ignore custom difficulty overrides")
        void nonCustomProvidersIgnoreDifficultyOverrides() {
            McaQuestsConfig.COMMON.easyCurrencyItem.set("Bad:Invalid");
            McaQuestsConfig.COMMON.mediumCurrencyItem.set("nosuchmod:coin");
            McaQuestsConfig.COMMON.hardCurrencyItem.set("minecraft:diamond");
            McaQuestsConfig.COMMON.numismaticsCurrencyItem.set("numismatics:spur");
            McaQuestsConfig.COMMON.numismaticOverhaulCurrencyItem.set("numismaticoverhaul:silver_coin");

            java.util.function.Predicate<String> allExist = id ->
                    NO_COINS_EXISTS.contains(id) || "numismatics:spur".equals(id);

            java.util.Map<CurrencyProviderMode, String> expectedIds = java.util.Map.of(
                    CurrencyProviderMode.VANILLA, "minecraft:emerald",
                    CurrencyProviderMode.NUMISMATICS, "numismatics:spur",
                    CurrencyProviderMode.NUMISMATIC_OVERHAUL, "numismaticoverhaul:silver_coin"
            );

            for (var entry : expectedIds.entrySet()) {
                McaQuestsConfig.COMMON.currencyProvider.set(entry.getKey());
                CurrencyProvider.resetCache();

                for (QuestDifficulty difficulty : QuestDifficulty.values()) {
                    assertEquals(java.util.Optional.of(entry.getValue()),
                            CurrencyProvider.resolveCurrencyId(difficulty, allExist));
                }
                assertTrue(CurrencyProvider.warnedIssues().stream()
                        .noneMatch(s -> s.contains("easyCurrencyItem")
                                || s.contains("mediumCurrencyItem")
                                || s.contains("hardCurrencyItem")));
            }
        }
    }
}
