package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import dev.otectus.mcaquests.project.SponsorDeathBehavior;
import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/**
 * Forge common + client configuration (spec section 25). Only the options needed by the early
 * phases are wired today; the remainder are added as their subsystems land.
 */
public final class McaQuestsConfig {

    public static final Common COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Client CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        final Pair<Common, ForgeConfigSpec> common = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = common.getLeft();
        COMMON_SPEC = common.getRight();

        final Pair<Client, ForgeConfigSpec> client = new ForgeConfigSpec.Builder().configure(Client::new);
        CLIENT = client.getLeft();
        CLIENT_SPEC = client.getRight();
    }

    private McaQuestsConfig() {
    }

    /**
     * Rewrites every enum-typed value held in {@code data} to its constant's exact name, in place, and
     * returns how many it rewrote. Leaves invalid non-enum names for the loader's validation and leaves
     * all non-enum keys untouched.
     */
    public static int canonicalizeEnumValues(UnmodifiableConfig spec, Config data) {
        int rewritten = 0;
        for (UnmodifiableConfig.Entry entry : spec.entrySet()) {
            List<String> key = List.of(entry.getKey());
            Object specValue = entry.getValue();
            Object stored = data.get(key);
            if (specValue instanceof UnmodifiableConfig section) {
                if (stored instanceof Config child) {
                    rewritten += canonicalizeEnumValues(section, child);
                }
            } else if (specValue instanceof ForgeConfigSpec.ValueSpec value
                    && value.getDefault() instanceof Enum<?> fallback) {
                String canonical = canonicalEnumName(fallback.getDeclaringClass(), stored);
                if (canonical != null && !canonical.equals(stored)) {
                    data.set(key, canonical);
                    rewritten++;
                }
            }
        }
        return rewritten;
    }

    private static String canonicalEnumName(Class<?> type, Object stored) {
        if (stored instanceof Enum<?> constant) {
            return type.isInstance(constant) ? constant.name() : null;
        }
        if (stored instanceof String name) {
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equalsIgnoreCase(name)) {
                    return ((Enum<?>) constant).name();
                }
            }
        }
        return null;
    }

    public static final class Common {
        public final ForgeConfigSpec.BooleanValue enableDefaultQuestPack;
        public final ForgeConfigSpec.IntValue maxActiveQuestsPerPlayer;
        public final ForgeConfigSpec.IntValue maxActiveQuestsPerVillager;
        public final ForgeConfigSpec.IntValue offersPerVillager;
        public final ForgeConfigSpec.IntValue offerRefreshTicks;
        public final ForgeConfigSpec.IntValue defaultQuestCooldownTicks;
        public final ForgeConfigSpec.IntValue declineCooldownTicks;
        public final ForgeConfigSpec.BooleanValue declineRefillsSlot;
        public final ForgeConfigSpec.BooleanValue requireOriginalVillagerForTurnIn;
        public final ForgeConfigSpec.BooleanValue allowTurnInToSameProfessionIfOriginalMissing;
        public final ForgeConfigSpec.BooleanValue failQuestIfGiverDies;
        public final ForgeConfigSpec.BooleanValue enableMcaGiftDelivery;
        public final ForgeConfigSpec.BooleanValue legacyInteractDelivery;
        public final ForgeConfigSpec.BooleanValue allowCommandRewards;
        public final ForgeConfigSpec.BooleanValue allowLootTableRewards;
        public final ForgeConfigSpec.DoubleValue heartsRewardMultiplier;
        public final ForgeConfigSpec.IntValue minHeartsReward;
        public final ForgeConfigSpec.IntValue maxHeartsReward;
        public final ForgeConfigSpec.EnumValue<ProfessionMatchingMode> professionMatchingMode;

        // Semantic currency + reward scaling (spec 1.1.0).
        public final ForgeConfigSpec.DoubleValue currencyRewardMultiplier;
        public final ForgeConfigSpec.DoubleValue xpRewardMultiplier;
        public final ForgeConfigSpec.IntValue maxRewardEnchantmentLevel;
        public final ForgeConfigSpec.EnumValue<CurrencyProviderMode> currencyProvider;
        public final ForgeConfigSpec.ConfigValue<String> customCurrencyItem;
        public final ForgeConfigSpec.ConfigValue<String> easyCurrencyItem;
        public final ForgeConfigSpec.ConfigValue<String> mediumCurrencyItem;
        public final ForgeConfigSpec.ConfigValue<String> hardCurrencyItem;
        public final ForgeConfigSpec.ConfigValue<String> numismaticsCurrencyItem;
        public final ForgeConfigSpec.ConfigValue<String> numismaticOverhaulCurrencyItem;
        public final ForgeConfigSpec.EnumValue<CurrencyFallback> currencyFallback;
        public final ForgeConfigSpec.IntValue easyCurrencyMin;
        public final ForgeConfigSpec.IntValue easyCurrencyMax;
        public final ForgeConfigSpec.IntValue mediumCurrencyMin;
        public final ForgeConfigSpec.IntValue mediumCurrencyMax;
        public final ForgeConfigSpec.IntValue hardCurrencyMin;
        public final ForgeConfigSpec.IntValue hardCurrencyMax;
        public final ForgeConfigSpec.IntValue easyQuestReputation;
        public final ForgeConfigSpec.IntValue mediumQuestReputation;
        public final ForgeConfigSpec.IntValue hardQuestReputation;
        public final ForgeConfigSpec.BooleanValue followGiverAfterAccept;
        public final ForgeConfigSpec.DoubleValue leadVillagerSpeed;
        public final ForgeConfigSpec.IntValue minEscortJourney;
        public final ForgeConfigSpec.IntValue minEscortDistanceFromVillage;
        public final ForgeConfigSpec.IntValue villagePoiDetectionRadius;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> extraVillageStructures;
        public final ForgeConfigSpec.BooleanValue highlightQuestTargets;
        public final ForgeConfigSpec.BooleanValue highlightUsesGlowingEffect;
        public final ForgeConfigSpec.BooleanValue highlightAllActiveQuests;
        public final ForgeConfigSpec.IntValue guidanceSearchIntervalTicks;
        public final ForgeConfigSpec.IntValue guidanceSearchesPerPass;
        public final ForgeConfigSpec.IntValue guidanceStructureSearchRadius;
        public final ForgeConfigSpec.BooleanValue autoTrackNewQuests;
        public final ForgeConfigSpec.EnumValue<dev.otectus.mcaquests.quest.guidance.GuidanceMeta.Reveal> guidanceMostExplicitReveal;
        public final ForgeConfigSpec.BooleanValue guidanceRememberWhereabouts;
        public final ForgeConfigSpec.IntValue guidanceWhereaboutsMaxAgeDays;
        public final ForgeConfigSpec.BooleanValue guidanceProgressFeedback;
        public final ForgeConfigSpec.IntValue guidanceInspectDistance;
        public final ForgeConfigSpec.BooleanValue questChatMessages;
        public final ForgeConfigSpec.BooleanValue strictJsonValidation;
        public final ForgeConfigSpec.BooleanValue debugLogging;
        public final ForgeConfigSpec.BooleanValue situationTrace;

        // Village projects (spec 0.4.0).
        public final ForgeConfigSpec.BooleanValue enableVillageProjects;
        public final ForgeConfigSpec.IntValue defaultScopeFallbackRadius;
        public final ForgeConfigSpec.EnumValue<SponsorDeathBehavior> defaultSponsorDeathBehavior;
        public final ForgeConfigSpec.BooleanValue oneSponsorPerProjectPerDay;
        public final ForgeConfigSpec.IntValue projectOffersPerVillager;
        public final ForgeConfigSpec.IntValue projectContributeMinIntervalTicks;
        public final ForgeConfigSpec.IntValue defaultPerPlayerContributionCap;
        public final ForgeConfigSpec.BooleanValue allowProjectCommandRewards;
        public final ForgeConfigSpec.IntValue maxConcurrentProjectsPerScope;

        public final ForgeConfigSpec.BooleanValue enableReputationTiers;

        // Living Village — situations (spec 0.8.0).
        public final ForgeConfigSpec.BooleanValue enableSituations;
        public final ForgeConfigSpec.IntValue maxConcurrentSituationsPerVillage;
        public final ForgeConfigSpec.IntValue situationGlobalCooldownTicks;
        public final ForgeConfigSpec.IntValue situationDetectionIntervalTicks;
        public final ForgeConfigSpec.IntValue maxSituationOffersPerMenu;
        public final ForgeConfigSpec.IntValue situationDefaultPriority;

        // FTB Quests optional integration (spec section 10/13, v1.0.0).
        public final ForgeConfigSpec.BooleanValue enableFtbQuestsIntegration;
        public final ForgeConfigSpec.IntValue ftbqStatePollIntervalTicks;
        public final ForgeConfigSpec.DoubleValue ftbqHeartsScanRadius;
        public final ForgeConfigSpec.BooleanValue allowFtbqProgressRewards;
        public final ForgeConfigSpec.BooleanValue syncFtbqEditorIds;

        // Townstead optional integration (Townstead spec section 11, v1.4.0).
        public final ForgeConfigSpec.BooleanValue logMissingOptionalContent;

        // Ice & Fire optional integration (1.5.4 spec, WP2).
        public final ForgeConfigSpec.BooleanValue iceAndFireEnabled;
        public final ForgeConfigSpec.BooleanValue iceAndFireEnableBuiltinContent;

        // Bountiful optional integration (1.5.4 spec, WP5).
        public final ForgeConfigSpec.EnumValue<BountifulMode> bountifulMode;
        public final ForgeConfigSpec.BooleanValue bountifulEnableBuiltinContent;
        public final ForgeConfigSpec.BooleanValue bountifulEnableIceAndFirePools;

        // MCA Capitals optional integration (1.6.0 spec, WP1).
        public final ForgeConfigSpec.BooleanValue capitalsEnabled;
        public final ForgeConfigSpec.BooleanValue capitalsEnableBuiltinContent;
        public final ForgeConfigSpec.IntValue capitalsPollIntervalTicks;

        // MCA: Mob Compatibility deep integration (2.0.1).
        public final ForgeConfigSpec.BooleanValue mobCompatEnabled;
        public final ForgeConfigSpec.BooleanValue mobCompatEnableBuiltinContent;
        public final ForgeConfigSpec.BooleanValue mobCompatSpeciesExclusiveOffers;
        public final ForgeConfigSpec.BooleanValue mobCompatEnableIllagerParley;
        public final ForgeConfigSpec.BooleanValue mobCompatEnableWitchBargain;
        public final ForgeConfigSpec.IntValue mobCompatParleyDurationTicks;
        public final ForgeConfigSpec.BooleanValue mobCompatEnableSurrenderIntegration;
        public final ForgeConfigSpec.BooleanValue mobCompatNonLethalCountsForElimination;
        public final ForgeConfigSpec.IntValue mobCompatRedeemedVillagerReputationBonus;
        public final ForgeConfigSpec.BooleanValue crimeResponderRefusesWanted;
        public final ForgeConfigSpec.BooleanValue crimeAllGiversRefuseWanted;
        public final ForgeConfigSpec.BooleanValue crimePauseWhileJailed;
        public final ForgeConfigSpec.BooleanValue townsteadEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadContentEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadReactionsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadRecordChronicles;
        public final ForgeConfigSpec.BooleanValue townsteadNeedRewardsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadProfessionXpRewardsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadSkillRewardsEnabled;
        public final ForgeConfigSpec.BooleanValue townsteadAllowUncappedProfessionXp;
        public final ForgeConfigSpec.BooleanValue townsteadRewardFailureBlocksCompletion;
        public final ForgeConfigSpec.IntValue townsteadPollIntervalTicks;
        public final ForgeConfigSpec.IntValue townsteadProjectPollIntervalTicks;
        public final ForgeConfigSpec.IntValue townsteadMaxVillagersPerPass;
        public final ForgeConfigSpec.IntValue townsteadMaxVillagesPerPass;
        public final ForgeConfigSpec.IntValue townsteadNeedCrisisHysteresis;
        public final ForgeConfigSpec.BooleanValue townsteadDebugBindingLogs;

        /**
         * Per-theme switches for the bundled Townstead content (spec 5.10). All default true and all
         * are subordinate to {@link #townsteadContentEnabled}: turning the master off hides everything
         * regardless of these, so a server owner who wants none of it still only has one switch to find.
         *
         * <p>They exist because "Townstead content" is not one thing. A server that loves the needs and
         * schedule quests may have no interest in the spirit and building ones, and before this the only
         * way to express that was to disable the lot.
         */
        public final ForgeConfigSpec.BooleanValue townsteadContentNeedsAndSchedules;
        public final ForgeConfigSpec.BooleanValue townsteadContentProfessions;
        public final ForgeConfigSpec.BooleanValue townsteadContentCalendarAndLife;
        public final ForgeConfigSpec.BooleanValue townsteadContentSpiritAndBuildings;
        public final ForgeConfigSpec.BooleanValue townsteadContentProjects;
        public final ForgeConfigSpec.BooleanValue townsteadContentSituations;

        // Emergent Storytelling & Living World (2.0.0)
        public final ForgeConfigSpec.BooleanValue enableEmergentNarrative;
        public final ForgeConfigSpec.IntValue narrativeCycleIntervalTicks;
        public final ForgeConfigSpec.IntValue maxActiveCircumstancesGlobal;
        public final ForgeConfigSpec.IntValue maxActiveCircumstancesPerSettlement;
        public final ForgeConfigSpec.IntValue maxActiveOpportunitiesPerSettlement;
        public final ForgeConfigSpec.BooleanValue enableNpcAutonomy;
        public final ForgeConfigSpec.IntValue npcAutonomyIntervalTicks;
        public final ForgeConfigSpec.IntValue maxAutonomyActionsPerCycle;
        public final ForgeConfigSpec.BooleanValue enableCircumstanceEscalation;
        public final ForgeConfigSpec.IntValue narrativeComplexity;
        public final ForgeConfigSpec.DoubleValue nonCombatOpportunityWeight;
        public final ForgeConfigSpec.DoubleValue combatOpportunityWeight;
        public final ForgeConfigSpec.IntValue maxEventsPerTick;
        public final ForgeConfigSpec.IntValue maxCircumstancesEvaluatedPerCycle;
        public final ForgeConfigSpec.DoubleValue opportunityDensityMultiplier;
        public final ForgeConfigSpec.BooleanValue enableOffscreenSimulation;
        public final ForgeConfigSpec.ConfigValue<String> offscreenTimeMode;
        public final ForgeConfigSpec.BooleanValue allowSharedCompetitiveOpportunities;
        public final ForgeConfigSpec.IntValue maxCooperativeParticipants;
        public final ForgeConfigSpec.BooleanValue enableProfessionCommissions;
        public final ForgeConfigSpec.IntValue maxWorldHistoryRecords;
        public final ForgeConfigSpec.IntValue historySignificanceThreshold;
        public final ForgeConfigSpec.BooleanValue enforceRewardRealism;
        public final ForgeConfigSpec.IntValue returnSummaryMinAbsenceDays;
        public final ForgeConfigSpec.BooleanValue pauseCivicSimulationWhenEmpty;
        public final ForgeConfigSpec.BooleanValue enableZeroMenuSpotDelivery;
        public final ForgeConfigSpec.BooleanValue enableBuybackArbitrageGuard;
        public final ForgeConfigSpec.BooleanValue enablePerfTelemetry;

        Common(ForgeConfigSpec.Builder b) {
            b.push("quests");
            enableDefaultQuestPack = b.comment("Load the content this mod ships with: its quests, projects, situations, "
                            + "titles, tier ladders and voice pools, including its optional-mod packs. Set false to run "
                            + "datapack content only; a datapack's override of a built-in file is kept. Read at every "
                            + "datapack load (server start and /reload).")
                    .define("enableDefaultQuestPack", true);
            maxActiveQuestsPerPlayer = b.comment("Maximum simultaneously-active MCA quests per player.")
                    .defineInRange("maxActiveQuestsPerPlayer", 10, 1, 1000);
            maxActiveQuestsPerVillager = b.comment("Maximum simultaneously-active quests per villager per player.")
                    .defineInRange("maxActiveQuestsPerVillager", 1, 1, 100);
            offersPerVillager = b.comment("How many quest offers a villager presents at once.")
                    .defineInRange("offersPerVillager", 3, 1, 10);
            offerRefreshTicks = b.comment(
                    "Ticks a villager keeps the same set of offers before drawing a fresh one",
                    "(24000 = 1 MC day). Counted on the monotonic game clock, so sleeping through a night",
                    "does not reroll a villager's offers -- time has to actually pass.",
                    "Reopening the menu inside this window shows exactly what it showed before: the same",
                    "quests, the same numbers, the same dialogue.")
                    .defineInRange("offerRefreshTicks", 24000, 1, Integer.MAX_VALUE);
            defaultQuestCooldownTicks = b.comment("Default cooldown applied to quests that do not specify one.")
                    .defineInRange("defaultQuestCooldownTicks", 24000, 0, Integer.MAX_VALUE);
            declineCooldownTicks = b.comment(
                    "Ticks a quest stays out of a villager's offers after you decline it.",
                    "0 (default) means the refusal lasts until that villager's offers next refresh, which",
                    "is the gentler behaviour: turning something down should not lock it away for a week.",
                    "Declining is never punitive -- no hearts, no reputation, no failure is recorded.")
                    .defineInRange("declineCooldownTicks", 0, 0, Integer.MAX_VALUE);
            declineRefillsSlot = b.comment(
                    "Whether declining an offer immediately draws a replacement into that slot.",
                    "The other offers never change either way; only the card you turned down is replaced.")
                    .define("declineRefillsSlot", true);
            b.pop();

            b.push("turn_in");
            requireOriginalVillagerForTurnIn = b.comment(
                    "What a quest that does not state a \"turn_in\": {\"mode\"} means.",
                    "  true  (default) - hand it back to the villager who gave it",
                    "  false           - hand it to any MCA villager",
                    "A quest that DOES state a mode always wins; this only fills in the blank.")
                    .define("requireOriginalVillagerForTurnIn", true);
            allowTurnInToSameProfessionIfOriginalMissing = b.comment(
                    "Let an ORIGINAL_GIVER quest be handed to any villager of the giver's trade,",
                    "but only while the giver is NOT present in the world. A giver standing next to",
                    "the player always takes their own quest back, flag or no flag.",
                    "An unloaded giver cannot be told apart from a dead one - the quest stores no",
                    "last-known position - so an unloaded giver also permits the fallback.")
                    .define("allowTurnInToSameProfessionIfOriginalMissing", false);
            failQuestIfGiverDies = b.define("failQuestIfGiverDies", false);
            enableMcaGiftDelivery = b.comment(
                    "Let MCA's own Gift action pay a quest delivery: one item per gift, to the villager",
                    "the quest actually named. A gift that no quest asked for keeps MCA's ordinary",
                    "behaviour untouched - hearts, mood, saturation and every special case.",
                    "Turn it off to diagnose a compatibility problem; the Deliver button in the quest",
                    "menu is unaffected either way.")
                    .define("enableMcaGiftDelivery", true);
            legacyInteractDelivery = b.comment(
                    "Restore the pre-1.6.5 behaviour where simply right-clicking the recipient handed",
                    "over a whole delivery payload. OFF by default, and deliberately: that click is also",
                    "the click that opens a conversation, so a player who meant to talk could lose the",
                    "goods without ever choosing to hand them over. When on, it uses exactly the same",
                    "transaction as the Deliver button and now explains a refusal instead of failing",
                    "silently.")
                    .define("legacyInteractDelivery", false);
            b.pop();

            b.push("rewards");
            allowCommandRewards = b.comment("Command rewards are disabled by default for safety (spec section 26).")
                    .define("allowCommandRewards", false);
            allowLootTableRewards = b.define("allowLootTableRewards", true);
            heartsRewardMultiplier = b.comment(
                    "Scales every hearts reward before the min/max clamp below. THE key relationship-pacing",
                    "lever: MCA needs 100 hearts to marry (50 to engage, 40 to be a friend), so halving this",
                    "roughly doubles how many quests a player must complete with one villager to court them.")
                    .defineInRange("heartsRewardMultiplier", 1.0, 0.0, 100.0);
            minHeartsReward = b.defineInRange("minHeartsReward", 0, -1000, 1000);
            maxHeartsReward = b.defineInRange("maxHeartsReward", 100, 0, 10000);
            currencyRewardMultiplier = b.comment(
                    "Scales every mcaquests:currency reward. Applied to the rolled amount, then clamped to at",
                    "least 0. Explicit mcaquests:item rewards are NOT scaled - only semantic currency is.")
                    .defineInRange("currencyRewardMultiplier", 1.0, 0.0, 100.0);
            xpRewardMultiplier = b.comment(
                    "Scales every mcaquests:xp and mcaquests:xp_levels reward.")
                    .defineInRange("xpRewardMultiplier", 1.0, 0.0, 100.0);
            maxRewardEnchantmentLevel = b.comment(
                    "Caps the enchantment LEVEL any mcaquests:item or mcaquests:item_pool reward may carry.",
                    "Levels above this are clamped down before the card is shown and before the item is",
                    "granted, so the preview and the payout always agree. 0 strips enchantments from every",
                    "reward. This is an enchantment level (Sharpness I = 1), not enchanting-table power.")
                    .defineInRange("maxRewardEnchantmentLevel", 1, 0, 5);
            b.pop();

            b.push("rewards.currency");
            currencyProvider = b.comment(
                    "Which item the semantic mcaquests:currency reward pays out in.",
                    "  VANILLA      - emeralds (default; always available)",
                    "  NUMISMATICS  - Create: Numismatics coins, resolved by registry id at runtime",
                    "  NUMISMATIC_OVERHAUL - Numismatic Overhaul (Reforged / Reforged Again) coins, by registry id",
                    "  CUSTOM       - the item named by customCurrencyItem below (optionally overridden per",
                    "                 difficulty by easyCurrencyItem / mediumCurrencyItem / hardCurrencyItem)",
                    "MCA: Quests never links against either mod's classes; the item is looked up by id, so an",
                    "absent mod is simply an unresolvable id, handled by currencyFallback.")
                    .defineEnum("currencyProvider", CurrencyProviderMode.VANILLA);
            customCurrencyItem = b.comment(
                    "Default item id used when currencyProvider = CUSTOM, and inherited by any difficulty tier",
                    "whose own *CurrencyItem override is blank.")
                    .define("customCurrencyItem", "minecraft:emerald");
            numismaticsCurrencyItem = b.comment(
                    "Item id used when currencyProvider = NUMISMATICS. Defaults to the spur, Numismatics'",
                    "smallest denomination, so datapack amounts stay meaningful at small numbers.")
                    .define("numismaticsCurrencyItem", "numismatics:spur");
            numismaticOverhaulCurrencyItem = b.comment(
                    "Item id used when currencyProvider = NUMISMATIC_OVERHAUL. Defaults to the silver coin (100",
                    "bronze): Numismatic Overhaul prices an emerald at 125 bronze, so a silver coin is about one",
                    "emerald and the default currency bands keep their meaning. bronze_coin and gold_coin also work.")
                    .define("numismaticOverhaulCurrencyItem", "numismaticoverhaul:silver_coin");
            currencyFallback = b.comment(
                    "What to do when the selected provider or difficulty item cannot be resolved (blank",
                    "customCurrencyItem, malformed id, missing mod, or minecraft:air):",
                    "  EMERALDS - pay out vanilla emeralds instead (default; the reward still happens)",
                    "  DISABLE  - skip only that currency reward",
                    "Either way each distinct offending key/id is logged once per session (cleared on reload).")
                    .defineEnum("currencyFallback", CurrencyFallback.EMERALDS);
            // Defaults chosen to reproduce the built-in pack's pre-1.1.0 emerald economy (which ranged 1-8,
            // clustered on 2-3), so switching those payouts to semantic currency changed nothing in practice.
            easyCurrencyItem = b.comment(
                    "Optional item id override for \"difficulty\": \"easy\" when currencyProvider = CUSTOM.",
                    "Leave blank (default) to inherit customCurrencyItem.")
                    .define("easyCurrencyItem", "");
            easyCurrencyMin = b.comment("Currency range for a quest with \"difficulty\": \"easy\".")
                    .defineInRange("easyCurrencyMin", 1, 0, 10000);
            easyCurrencyMax = b.defineInRange("easyCurrencyMax", 2, 0, 10000);
            mediumCurrencyItem = b.comment(
                    "Optional item id override for \"difficulty\": \"medium\" (and unclassified quests) when",
                    "currencyProvider = CUSTOM. Leave blank (default) to inherit customCurrencyItem.")
                    .define("mediumCurrencyItem", "");
            mediumCurrencyMin = b.comment("Currency range for a quest with \"difficulty\": \"medium\".")
                    .defineInRange("mediumCurrencyMin", 2, 0, 10000);
            mediumCurrencyMax = b.defineInRange("mediumCurrencyMax", 4, 0, 10000);
            hardCurrencyItem = b.comment(
                    "Optional item id override for \"difficulty\": \"hard\" when currencyProvider = CUSTOM.",
                    "Leave blank (default) to inherit customCurrencyItem.")
                    .define("hardCurrencyItem", "");
            hardCurrencyMin = b.comment("Currency range for a quest with \"difficulty\": \"hard\".")
                    .defineInRange("hardCurrencyMin", 4, 0, 10000);
            hardCurrencyMax = b.defineInRange("hardCurrencyMax", 8, 0, 10000);
            b.pop(2);

            b.push("rewards.reputation");
            // What finishing a quest is worth to the village when the quest does not say.
            //
            // It had to say, and 252 of the 262 bundled quests did not: only ten carried a
            // village_reputation reward, none used the documented "reputation" block at all, and six of
            // the seven quests GATED on standing were themselves among those ten. So an ordinary village
            // playthrough earned nothing from 96% of the pack, against a ladder with Acquaintance at 25,
            // Friend at 75, Honored at 150 and Revered at 300. A player reported it as "no matter what I
            // do I have 25 more to acquaintance and my rank is stranger", which is precisely correct
            // arithmetic over a score almost nothing was adding to.
            //
            // These bands mirror the currency bands beside them and are applied ONLY when a quest
            // authors nothing of its own; anything it does author still wins outright. Set all three to
            // 0 for the pre-1.5.0 behaviour, where quests were worth no standing at all.
            easyQuestReputation = b.comment(
                    "Village standing granted for completing a quest with \"difficulty\": \"easy\" that",
                    "declares no \"reputation\" block and no mcaquests:village_reputation reward.")
                    .defineInRange("easyQuestReputation", 2, 0, 1000);
            mediumQuestReputation = b.comment(
                    "As easyQuestReputation, for \"difficulty\": \"medium\". Also the amount used by a",
                    "quest that declares no difficulty at all, which most do not.")
                    .defineInRange("mediumQuestReputation", 4, 0, 1000);
            hardQuestReputation = b.comment(
                    "As easyQuestReputation, for \"difficulty\": \"hard\".")
                    .defineInRange("hardQuestReputation", 7, 0, 1000);
            b.pop(2);

            b.push("matching");
            professionMatchingMode = b.comment("How giver professions are matched: STRICT, NORMALIZED, or LOOSE.")
                    .defineEnum("professionMatchingMode", ProfessionMatchingMode.NORMALIZED);
            b.pop();

            b.push("behavior");
            followGiverAfterAccept = b.comment(
                    "If true, a quest giver follows the player after they accept a quest (escort-style).",
                    "If false (default), accepting never makes the villager follow you, and an existing auto-follow is cleared.")
                    .define("followGiverAfterAccept", false);
            leadVillagerSpeed = b.comment(
                    "Walk-speed multiplier for a villager LEADING the player in a lead-style escort objective",
                    "(escort_entity with \"lead\": true). Lower keeps the villager near walking pace so the",
                    "player can stay close and guard it.")
                    .defineInRange("leadVillagerSpeed", 0.6, 0.1, 2.0);
            minEscortJourney = b.comment(
                    "How far, in blocks, the subject of an escort_entity or reach_location objective must",
                    "START from the destination for the quest to be worth doing. A quest whose subject is",
                    "already inside this distance is not offered, and one granted some other way (a quest",
                    "chain, a command) will not credit arrival until the subject has genuinely travelled.",
                    "This is what stops 'walk me to my bed' being offered by a villager standing at their",
                    "bed and completed instantly for the reward. A datapack can override it per objective",
                    "with \"min_journey\"; set 0 here to fall back to the objective's own arrival radius.")
                    .defineInRange("minEscortJourney", 24, 0, 512);
            minEscortDistanceFromVillage = b.comment(
                    "How far, in blocks measured horizontally, the giver villager must be from the nearest",
                    "village before ANY escort_entity quest is offered. This is what stops a villager standing",
                    "in the middle of town asking to be walked home. A village here means a vanilla or modded",
                    "village structure in the #mcaquests:villages tag, an MCA Reborn village, or an MCA",
                    "Capitals capital. Finding structure villages is done off the server thread, so while the",
                    "answer is still pending escort quests are withheld rather than offered; set 0 to disable",
                    "the check entirely.")
                    .defineInRange("minEscortDistanceFromVillage", 500, 0, 2048);
            villagePoiDetectionRadius = b.comment(
                    "Radius, in blocks, of the cheap meeting-point (village bell) check used by the escort gate",
                    "above; the effective radius is the smaller of this and the gate distance. The lookup can",
                    "read point-of-interest data from disk for chunks that are not loaded, so it is capped well",
                    "below the gate distance to bound that cost; the structure scan covers the rest. Set 0 to",
                    "skip the bell check.")
                    .defineInRange("villagePoiDetectionRadius", 64, 0, 128);
            extraVillageStructures = b.comment(
                    "Extra structure ids, or #tag ids, counted as villages by the escort gate above, for village",
                    "mods that do not join #minecraft:village. Entries that do not resolve are ignored.",
                    "Example: [\"somemod:big_town\", \"#somemod:settlements\"]")
                    .defineList("extraVillageStructures", List.of(), o -> o instanceof String);
            highlightQuestTargets = b.comment(
                    "If true (default), a villager that is the target of one of your active quests (the",
                    "recipient of a delivery, a missing relative to find, or the villager to",
                    "heal/cure/escort/protect/defend) is outlined through walls while it is loaded, so you can",
                    "find it. Sent to the quest owner only — other players do not see your quest markers.")
                    .define("highlightQuestTargets", true);
            highlightUsesGlowingEffect = b.comment(
                    "Legacy highlighting mode. If true, quest targets are highlighted with the vanilla Glowing",
                    "status effect applied to the villager itself instead of a per-player outline. That effect",
                    "is part of world state, so EVERY player on the server sees it and it can show up in",
                    "minimaps and shader outlines. Only enable it if you want that behaviour back.")
                    .define("highlightUsesGlowingEffect", false);
            highlightAllActiveQuests = b.comment(
                    "If true, every active quest highlights its target at once, as versions before 1.5.0 did.",
                    "The default (false) highlights only the quest you are tracking, and within it only the",
                    "villager the objective you are actually on is about — plus the villager you hand the",
                    "quest back to, once it is ready. Highlighting everything meant a player holding five",
                    "quests had five glowing villagers and no way to tell which one mattered. Either way, nothing",
                    "is outlined while a player's guidance is Off, for a paused quest, or for a step whose",
                    "place the quest's pack withholds or shows only as an area.")
                    .define("highlightAllActiveQuests", false);
            guidanceSearchIntervalTicks = b.comment(
                    "How long, in ticks, before the quest marker retries a world search that found nothing.",
                    "Structure searches are queued; biome searches still run on the server thread.",
                    "A search that SUCCEEDS is remembered permanently on the objective, so this only",
                    "governs how often a failed one is tried again as the player travels. Lower it if you",
                    "want markers to appear sooner after a long journey; raise it on a busy server.")
                    .defineInRange("guidanceSearchIntervalTicks", 200, 20, 24000);
            guidanceSearchesPerPass = b.comment(
                    "How many synchronous biome/block searches one player's guidance pass may run.",
                    "Quests that do not get a turn are asked again on the next pass. Structure searches",
                    "use a separate server-wide queue, with one outstanding chunk request at a time.")
                    .defineInRange("guidanceSearchesPerPass", 1, 1, 8);
            guidanceStructureSearchRadius = b.comment(
                    "Maximum structure search radius in placement regions, NOT individual chunks.",
                    "A region spans the structure's configured spacing (27 chunks for vanilla fortresses).",
                    "Default 8 limits exploration compared with vanilla /locate's 100. Higher values",
                    "can find more distant structures but request more chunk data over time.",
                    "Does not limit strongholds, which use a finite list of concentric-ring positions.")
                    .defineInRange("guidanceStructureSearchRadius", 8, 0, 100);
            autoTrackNewQuests = b.comment(
                    "If true (default), a quest you have just accepted is the one recommendations put",
                    "forward first. Since 1.9.0 accepting a quest no longer pins it: a player who is",
                    "following another quest keeps following it, and a player with guidance off stays off.",
                    "Set false to let recommendations rank a new quest with the rest. A server setting",
                    "because the server decides what to point you at.")
                    .define("autoTrackNewQuests", true);
            guidanceMostExplicitReveal = b.comment(
                    "The most explicit place guidance any quest may give (1.9.0). STANDARD shows the place",
                    "the mod resolves; REGION rounds every place to a wide area to search; WITHHELD sends no",
                    "place at all, leaving the instructions and the pack's hints. A quest's own guidance",
                    "block may ask for less than this and never more. Applied on the server before anything",
                    "is sent, so a client setting cannot reveal what this withholds.")
                    .defineEnum("guidanceMostExplicitReveal",
                            dev.otectus.mcaquests.quest.guidance.GuidanceMeta.Reveal.STANDARD);
            guidanceRememberWhereabouts = b.comment(
                    "Remember where a player's own quest givers were last read while loaded, and which",
                    "portals that player has walked through (1.9.0), so a finished quest whose giver is in",
                    "an unloaded chunk can say 'last seen near...' and a dimension objective can point at a",
                    "portal the player has used. Kept in that player's own quest data, at most 64 people and",
                    "16 portals. Nothing is searched for or force-loaded. False records nothing new.")
                    .define("guidanceRememberWhereabouts", true);
            guidanceWhereaboutsMaxAgeDays = b.comment(
                    "How many in-game days a remembered sighting or portal is kept before it is dropped.",
                    "0 keeps them until the 64/16 limits push them out.")
                    .defineInRange("guidanceWhereaboutsMaxAgeDays", 20, 0, 365);
            guidanceProgressFeedback = b.comment(
                    "Tell a player when something they did counted toward a quest ('2 / 3 people'), and",
                    "keep the short per-player history the journal's detail page shows (1.9.0). Earned",
                    "progress only: what a player is carrying and held conditions are never announced.")
                    .define("guidanceProgressFeedback", true);
            guidanceInspectDistance = b.comment(
                    "How far away, in blocks, a villager or block may be for a player's Inspect Quest Task",
                    "key to ask about it (1.9.0). The server checks this itself; the target must also be",
                    "loaded and in the player's own dimension.")
                    .defineInRange("guidanceInspectDistance", 12, 4, 32);
            questChatMessages = b.comment("Send a short chat confirmation when a quest is accepted or completed.")
                    .define("questChatMessages", true);
            b.pop();

            b.push("debug");
            strictJsonValidation = b.comment("Treat any malformed/unknown quest JSON as a hard error.")
                    .define("strictJsonValidation", false);
            debugLogging = b.define("debugLogging", false);
            situationTrace = b.comment(
                    "Log rate-limited situation traces (food readings, open decisions, throttles and toast",
                    "packets) for troubleshooting, e.g. unexpected \"Empty Granaries\" alerts (2.0.5).",
                    "Also toggled at runtime with /mcaquests situation trace on|off.")
                    .define("situationTrace", false);
            b.pop();

            b.push("projects");
            enableVillageProjects = b.comment("Master switch for the shared village-projects system (0.4.0).")
                    .define("enableVillageProjects", true);
            defaultScopeFallbackRadius = b.comment(
                    "Block radius used to find/anchor a village when MCA village data is unavailable,",
                    "and the radius around a project anchor counted for in-village contributions.")
                    .defineInRange("defaultScopeFallbackRadius", 64, 8, 512);
            defaultSponsorDeathBehavior = b.comment(
                    "What happens to a project when its last sponsor dies, if the project does not specify:",
                    "FAIL, PAUSE, TRANSFER, or TURN_IN_TO_VILLAGE.")
                    .defineEnum("defaultSponsorDeathBehavior", SponsorDeathBehavior.PAUSE);
            oneSponsorPerProjectPerDay = b.comment(
                    "If true, only one deterministically-chosen villager per village surfaces a given",
                    "project each day, so the same project does not flood every eligible villager.")
                    .define("oneSponsorPerProjectPerDay", true);
            projectOffersPerVillager = b.comment("How many community projects a villager presents at once.")
                    .defineInRange("projectOffersPerVillager", 1, 0, 5);
            projectContributeMinIntervalTicks = b.comment("Minimum ticks between accepted contributions from one player (anti-spam).")
                    .defineInRange("projectContributeMinIntervalTicks", 5, 0, 200);
            defaultPerPlayerContributionCap = b.comment("Default per-player cap on a single project objective (0 = unlimited).")
                    .defineInRange("defaultPerPlayerContributionCap", 0, 0, Integer.MAX_VALUE);
            allowProjectCommandRewards = b.comment("Allow command rewards inside project phases (off by default for safety).")
                    .define("allowProjectCommandRewards", false);
            maxConcurrentProjectsPerScope = b.comment("Cap on simultaneously-active project instances sharing one scope identity.")
                    .defineInRange("maxConcurrentProjectsPerScope", 8, 1, 100);
            b.pop();

            b.push("progression");
            enableReputationTiers = b.comment(
                    "Master switch for reputation tiers, player titles, and the journal screen (0.7.0).",
                    "When off, the reputation_tier condition fails safe, tier-up toasts/titles are not granted,",
                    "and tier ladders are not loaded; existing village reputation still accrues unchanged.")
                    .define("enableReputationTiers", true);
            b.pop();

            b.push("situations");
            enableSituations = b.comment(
                    "Master switch for the Living Village situations system (0.8.0): emergent, world-driven,",
                    "time-limited quest offers opened by gameplay events (raids, deaths, infection, famine, ...).",
                    "When off, no situations are detected, opened, or surfaced; existing quests are unaffected.")
                    .define("enableSituations", true);
            maxConcurrentSituationsPerVillage = b.comment(
                    "Cap on simultaneously-open situations in one village. Excess detections are suppressed",
                    "(and logged). 0 disables the cap.")
                    .defineInRange("maxConcurrentSituationsPerVillage", 2, 0, 100);
            situationGlobalCooldownTicks = b.comment(
                    "Minimum ticks between any two situations opening in the same village (anti-spam).")
                    .defineInRange("situationGlobalCooldownTicks", 6000, 0, Integer.MAX_VALUE);
            situationDetectionIntervalTicks = b.comment(
                    "How often (ticks) the periodic detector scans villages for tick-driven situations",
                    "(famine, missing kin, nightfall). Event-driven triggers (raid/death/infection) are immediate.")
                    .defineInRange("situationDetectionIntervalTicks", 200, 20, Integer.MAX_VALUE);
            maxSituationOffersPerMenu = b.comment(
                    "Cap on how many situation offers a single villager surfaces at once (they compete with",
                    "static offers via the usual priority/weight shaping).")
                    .defineInRange("maxSituationOffersPerMenu", 2, 0, 10);
            situationDefaultPriority = b.comment(
                    "Default offer-priority tier for situation offers that do not set their own. Higher fills",
                    "menu slots first; situations default above standalone quests so the village's needs stand out.")
                    .defineInRange("situationDefaultPriority", 5, 0, 1000);
            b.pop();

            b.push("compat.validation");
            logMissingOptionalContent = b.comment(
                    "Warn once per reload for each quest that could not be loaded because it names",
                    "content from a mod that is not installed. Such a quest is quarantined either way:",
                    "a copy a player already holds is paused rather than lost, and it comes back when",
                    "the content does. Turn this off on a server that deliberately ships packs for mods",
                    "it does not run.")
                    .define("logMissingOptionalContent", true);
            // Two levels pushed, two popped -- "compat.validation" must not leave "compat" behind for
            // the sections that follow.
            b.pop(2);

            b.push("compat.iceandfire");
            iceAndFireEnabled = b.comment(
                    "Master switch for the optional Ice & Fire integration. When false, every",
                    "iceandfire capability reports unavailable, so gated quests are never offered and",
                    "any a player already holds pause rather than break. The registry probe still runs,",
                    "so '/mcaquests compat iceandfire status' keeps telling the truth about what is",
                    "installed.")
                    .define("enabled", true);
            iceAndFireEnableBuiltinContent = b.comment(
                    "Whether MCA: Quests mounts its own Ice & Fire quest pack. Turn this off to keep the",
                    "capability probing and the compat_capability condition, but author all Ice & Fire",
                    "content yourself.")
                    .define("enableBuiltinContent", true);
            // Two levels pushed, two popped -- "compat.iceandfire" must not leave "compat" behind for
            // the sections that follow.
            b.pop(2);

            b.push("compat.bountiful");
            bountifulMode = b.comment(
                    "How far the optional Bountiful integration goes. AUTO uses the completion hook when",
                    "Bountiful's own cash-in method is present with the shape it needs, and falls back to",
                    "data-only when it is not. DATA_ONLY mounts our bounty pools and reads bounty rarity",
                    "but never observes a cash-in, so bounty-completion quests are not offered. OFF makes",
                    "the integration behave exactly as if Bountiful were not installed.")
                    .defineEnum("mode", BountifulMode.AUTO);
            bountifulEnableBuiltinContent = b.comment(
                    "Whether MCA: Quests mounts its own Bountiful quest pack. Turn this off to keep the",
                    "capability probing and the compat_capability condition, but author all bounty-board",
                    "content yourself.")
                    .define("enableBuiltinContent", true);
            bountifulEnableIceAndFirePools = b.comment(
                    "Whether MCA: Quests offers its Ice & Fire bounty pools and decree to Bountiful's",
                    "loader when both mods are installed. Separate from enableBuiltinContent because",
                    "these become part of what a bounty board generates, which is Bountiful's economy to",
                    "balance rather than ours.")
                    .define("enableIceAndFirePools", true);
            // Two levels pushed, two popped -- "compat.bountiful" must not leave "compat" behind for
            // the sections that follow.
            b.pop(2);

            b.push("compat.capitals");
            capitalsEnabled = b.comment(
                    "Master switch for the optional MCA Capitals integration. When false the provider",
                    "reports DISABLED and every capital condition, role target and title reward answers",
                    "as if Capitals were absent, so gated quests are never offered and any a player",
                    "already holds pause rather than break. Which court offices a quest requires is not",
                    "configured here: that is what the capital_role condition in quest JSON is for.")
                    .define("enabled", true);
            capitalsEnableBuiltinContent = b.comment(
                    "Whether MCA: Quests mounts its own MCA Capitals quest pack. Turn this off to keep the",
                    "capability probing and the compat_capability condition, but author all court content",
                    "yourself.")
                    .define("enableBuiltinContent", true);
            capitalsPollIntervalTicks = b.comment(
                    "How often (ticks) the capital situation poller samples thrones and diplomacy. Polled",
                    "rather than event-driven because Capitals resolves a succession on its own death",
                    "handler, and reading the throne from beside it would race. This is therefore the",
                    "ceiling on how long a vacant throne or a fresh war can go unnoticed -- and an",
                    "interregnum Capitals resolves inside one interval can be missed entirely.")
                    .defineInRange("pollIntervalTicks", 200, 20, 6000);
            // Two levels pushed, two popped -- "compat.capitals" must not leave "compat" behind for
            // the sections that follow.
            b.pop(2);

            b.push("compat.mobcompat");
            mobCompatEnabled = b.comment(
                    "Master switch for deep MCA: Mob Compatibility integration (2.0.1). When false",
                    "the provider reports DISABLED, faction parley/bargain hooks no-op, and",
                    "mobcompat_character conditions stay unmet.")
                    .define("enabled", true);
            mobCompatEnableBuiltinContent = b.comment(
                    "Whether MCA: Quests mounts its bundled mobcompat_quests pack covering all",
                    "MCA: Mob Compatibility factions and species.")
                    .define("enableBuiltinContent", true);
            mobCompatSpeciesExclusiveOffers = b.comment(
                    "When true, distinct MobCompat species and visitors (Ribbits, Kobolds, Dwarves,",
                    "Goblins, Sea Dwellers, Wandering Traders, Winemakers, Iron's Wizards) draw",
                    "exclusively from MobCompat-targeted quests instead of generic villager quests.",
                    "Hostile outlaws (Illagers and Witches) are always exclusive.")
                    .define("speciesExclusiveOffers", true);
            mobCompatEnableIllagerParley = b.comment(
                    "Enable survival Illager Parley truces and direct quest contract opening on",
                    "non-raiding bridged Pillagers and Illagers.")
                    .define("enableIllagerParley", true);
            mobCompatEnableWitchBargain = b.comment(
                    "Enable survival Witch's Bargain truces and direct quest contract opening on",
                    "non-raiding bridged Witches.")
                    .define("enableWitchBargain", true);
            mobCompatParleyDurationTicks = b.comment(
                    "Duration (ticks) for emerald/reagent bribe truces and attack-shatter cooldowns",
                    "under Illager Parley and Witch's Bargain (default 6000 = 5 minutes).")
                    .defineInRange("parleyDurationTicks", 6000, 600, 72000);
            mobCompatEnableSurrenderIntegration = b.comment(
                    "Enable MCA: Mob Compatibility 0.4.0+ Surrender & Redemption quest objectives,",
                    "redeemed-character identity tracking, and branching mercy outcomes.")
                    .define("enableSurrenderIntegration", true);
            mobCompatNonLethalCountsForElimination = b.comment(
                    "When true, forcing an enemy to surrender or redeeming them satisfies",
                    "kill_entity, defend_location, and defend_villager objectives unless the quest",
                    "explicitly sets allow_non_lethal.")
                    .define("nonLethalCountsForElimination", true);
            mobCompatRedeemedVillagerReputationBonus = b.comment(
                    "Bonus village reputation awarded when completing a quest given by a redeemed",
                    "former outlaw or a quest containing a redeem_character objective (0 disables).")
                    .defineInRange("redeemedVillagerReputationBonus", 5, 0, 50);
            // Two levels pushed, two popped -- keep outer nesting intact before compat.ftbquests.
            b.pop(2);

            b.push("compat.ftbquests");
            enableFtbQuestsIntegration = b.comment(
                    "Master behavior switch for the optional FTB Quests integration. When false (or FTB",
                    "Quests is absent): mcaquests tasks never progress (poll returns early, pushes skip),",
                    "mcaquests rewards no-op with a one-time WARN, ftbq_* conditions follow their",
                    "when_missing policy, ftbq_progress rewards no-op with log, and commands report",
                    "\"disabled\". Type registration is unaffected by this switch either way.")
                    .define("enableFtbQuestsIntegration", true);
            ftbqStatePollIntervalTicks = b.comment(
                    "autoSubmitOnPlayerTick() interval (ticks) for the stateful FTB Quests tasks. Counter",
                    "tasks are event-pushed and additionally poll at 4x this interval as a safety net.")
                    .defineInRange("ftbqStatePollIntervalTicks", 100, 20, 1200);
            ftbqHeartsScanRadius = b.comment(
                    "Radius (blocks) for McaCompat.maxHeartsWithin, used by the FTB Quests hearts task.")
                    .defineInRange("ftbqHeartsScanRadius", 16.0, 4.0, 64.0);
            allowFtbqProgressRewards = b.comment(
                    "Gates the mcaquests:ftbq_progress reward. Scope is limited to quest-book progress",
                    "(not commands), hence default-on; still a server-owner lever.")
                    .define("allowFtbqProgressRewards", true);
            syncFtbqEditorIds = b.comment(
                    "Send the known-ids packet to clients on login/reload when FTB Quests is present,",
                    "so the mcaquests condition/reward editor dropdowns can offer real quest/task ids.")
                    .define("syncFtbqEditorIds", true);
            b.pop(2);

            b.push("compat.crime");
            crimeResponderRefusesWanted = b.comment(
                    "With MCA: Crime installed, guards and archers refuse quest business -- offers, acceptance",
                    "and turn-ins -- with a player who is currently WANTED. Nothing is failed or taken away;",
                    "the quest waits until the warrant is settled. A no-op without MCA: Crime.")
                    .define("responderRefusesWanted", true);
            crimeAllGiversRefuseWanted = b.comment(
                    "Every quest giver refuses a wanted player, not only the law. Off by default: a farmer",
                    "who still deals with an outlaw is the more interesting village.")
                    .define("allGiversRefuseWanted", false);
            crimePauseWhileJailed = b.comment(
                    "Freeze every active quest's clock while the player is serving an MCA: Crime jail",
                    "sentence, the way a quest pauses for a missing optional mod, so a sentence cannot",
                    "expire a deadline.")
                    .define("pauseWhileJailed", true);
            b.pop(2);

            b.push("compat.townstead");
            townsteadEnabled = b.comment(
                    "Master switch for the optional Townstead integration. When false (or Townstead is",
                    "absent) no Townstead class is loaded, no Townstead state is queried, and Townstead",
                    "content stays ineligible. Datapack type registration is unaffected either way, so",
                    "packs still parse. Takes effect on restart.")
                    .define("enabled", true);
            townsteadContentEnabled = b.comment(
                    "Offer the quests, projects and situations that MCA: Quests ships for Townstead. Turn",
                    "this off to keep the mechanics available to your own datapacks without the built-in",
                    "content competing for menu slots.")
                    .define("contentEnabled", true);
            townsteadReactionsEnabled = b.comment(
                    "Let quest, project and situation transitions play Townstead reactions (villagers",
                    "applaud, wave, and so on). Purely cosmetic: a reaction never affects quest state, and",
                    "a failed one never blocks a completion.")
                    .define("reactionsEnabled", true);
            townsteadRecordChronicles = b.comment(
                    "Record selected quest, project and situation outcomes in Townstead's Chronicles, the",
                    "village's own history (Townstead 0.8+). Which outcomes are recorded is data-driven",
                    "(data/<ns>/mcaquests/townstead_chronicles/). Narrative only and best effort: a story is",
                    "written at most once per outcome, nothing is retried, and nothing is ever paid from it.")
                    .define("recordChronicles", true);
            townsteadNeedRewardsEnabled = b.comment(
                    "Allow the mcaquests:townstead_needs reward to change a villager's hunger, thirst or",
                    "energy. Values are always clamped to Townstead's own ranges.")
                    .define("needRewardsEnabled", true);
            townsteadProfessionXpRewardsEnabled = b.comment(
                    "Allow the mcaquests:townstead_profession_xp reward to award Townstead profession XP.")
                    .define("professionXpRewardsEnabled", true);
            townsteadSkillRewardsEnabled = b.comment(
                    "Allow the mcaquests:townstead_skill reward to teach or remove Townstead skills.")
                    .define("skillRewardsEnabled", true);
            townsteadAllowUncappedProfessionXp = b.comment(
                    "Permit profession XP rewards that ask to bypass Townstead's daily cap. Bypassing needs",
                    "BOTH this switch and \"respect_daily_cap\": false in the reward JSON, because uncapped",
                    "XP lets a quest loop outrun Townstead's intended progression pacing.")
                    .define("allowUncappedProfessionXp", false);
            townsteadRewardFailureBlocksCompletion = b.comment(
                    "When a Townstead reward cannot be applied (mod removed mid-quest, villager gone,",
                    "capability missing), refuse the turn-in instead of completing without it. Default off:",
                    "removing Townstead should never trap a player in a quest they have finished.")
                    .define("rewardFailureBlocksCompletion", false);
            townsteadPollIntervalTicks = b.comment(
                    "How often (ticks) Townstead-backed quest objectives re-read villager state. Shares the",
                    "existing once-per-second objective pass; raising this trades responsiveness for tick time.")
                    .defineInRange("pollIntervalTicks", 20, 10, 1200);
            townsteadProjectPollIntervalTicks = b.comment(
                    "How often (ticks) Townstead-backed project objectives re-read village state.")
                    .defineInRange("projectPollIntervalTicks", 20, 10, 1200);
            townsteadMaxVillagersPerPass = b.comment(
                    "Cap on how many village residents one player's pass inspects. Larger villages are",
                    "visited round-robin across passes, so nobody is ignored and no pass is unbounded.")
                    .defineInRange("maxVillagersPerPass", 64, 1, 256);
            townsteadMaxVillagesPerPass = b.comment(
                    "Cap on how many villages one situation scan inspects, also round-robin.")
                    .defineInRange("maxVillagesPerPass", 8, 1, 64);
            townsteadNeedCrisisHysteresis = b.comment(
                    "Gap between the value that opens a need crisis and the value that closes it. With a",
                    "hunger crisis at 20 and a hysteresis of 10, the village leaves the crisis at 30 -- so a",
                    "villager hovering on the threshold cannot flap the situation on and off.")
                    .defineInRange("needCrisisHysteresis", 10, 0, 100);
            townsteadDebugBindingLogs = b.comment(
                    "Log every Townstead binding decision at startup and each capability miss at runtime.",
                    "Verbose; for diagnosing an integration problem, not for normal play.")
                    .define("debugBindingLogs", false);

            b.push("content");
            b.comment(
                    "Which themes of the built-in Townstead content are offered. All of these are",
                    "subordinate to contentEnabled above: turning that off hides everything regardless.",
                    "Changing any of them affects future offers only -- a quest already accepted is never",
                    "taken away from a player because a server owner changed their mind about a theme.");
            townsteadContentNeedsAndSchedules = b.comment(
                    "Hunger, thirst, energy, collapse, shifts and work routine.")
                    .define("needsAndSchedules", true);
            townsteadContentProfessions = b.comment(
                    "Profession progression, workplaces and apprenticeships.")
                    .define("professions", true);
            townsteadContentCalendarAndLife = b.comment(
                    "Seasons, the Townstead calendar, coming of age and later life.")
                    .define("calendarAndLife", true);
            townsteadContentSpiritAndBuildings = b.comment(
                    "Village character, registered buildings and the identity commissions.")
                    .define("spiritAndBuildings", true);
            townsteadContentProjects = b.comment(
                    "The village projects that read Townstead state.")
                    .define("projects", true);
            townsteadContentSituations = b.comment(
                    "The situations that Townstead state can trigger.")
                    .define("situations", true);
            b.pop();

            b.pop(2);

            b.push("narrative");
            enableEmergentNarrative = b.comment(
                    "Master switch for MCA: Quests 2.0.0 emergent world circumstances, event bus, and narrative director.")
                    .define("enableEmergentNarrative", true);
            narrativeCycleIntervalTicks = b.comment(
                    "Ticks between staggered narrative director evaluation cycles (default 200 = 10s).")
                    .defineInRange("narrativeCycleIntervalTicks", 200, 20, 24000);
            maxActiveCircumstancesGlobal = b.comment(
                    "Hard cap on simultaneously active world circumstances across all dimensions.")
                    .defineInRange("maxActiveCircumstancesGlobal", 128, 1, 2048);
            maxActiveCircumstancesPerSettlement = b.comment(
                    "Maximum active world circumstances per settlement.")
                    .defineInRange("maxActiveCircumstancesPerSettlement", 6, 1, 64);
            maxActiveOpportunitiesPerSettlement = b.comment(
                    "Maximum active dynamic quest opportunities bound to a single circumstance/settlement.")
                    .defineInRange("maxActiveOpportunitiesPerSettlement", 8, 1, 64);
            enableNpcAutonomy = b.comment(
                    "Allow NPCs to pursue bounded autonomous endeavors and occasionally resolve eligible issues without player intervention.")
                    .define("enableNpcAutonomy", true);
            npcAutonomyIntervalTicks = b.comment(
                    "Ticks between bounded NPC autonomy passes.")
                    .defineInRange("npcAutonomyIntervalTicks", 600, 20, 72000);
            maxAutonomyActionsPerCycle = b.comment(
                    "Maximum NPC autonomy actions executed per pass to bound tick duration.")
                    .defineInRange("maxAutonomyActionsPerCycle", 6, 0, 64);
            enableCircumstanceEscalation = b.comment(
                    "Allow unresolved circumstances to escalate or shift stage over time according to their rules.")
                    .define("enableCircumstanceEscalation", true);
            narrativeComplexity = b.comment(
                    "Maximum emergent narrative complexity tier (1 = focused, 2 = balanced, 3 = full interconnected arcs).")
                    .defineInRange("narrativeComplexity", 3, 1, 3);
            nonCombatOpportunityWeight = b.comment(
                    "Relative narrative weighting multiplier for non-combat lifestyle opportunities.")
                    .defineInRange("nonCombatOpportunityWeight", 1.15, 0.1, 10.0);
            combatOpportunityWeight = b.comment(
                    "Relative narrative weighting multiplier for combat-oriented opportunities.")
                    .defineInRange("combatOpportunityWeight", 1.0, 0.1, 10.0);
            maxEventsPerTick = b.comment(
                    "Maximum narrative events drained from the event bus per server tick.")
                    .defineInRange("maxEventsPerTick", 32, 1, 256);
            maxCircumstancesEvaluatedPerCycle = b.comment(
                    "Maximum active circumstances evaluated per staggered narrative director cycle.")
                    .defineInRange("maxCircumstancesEvaluatedPerCycle", 16, 1, 256);
            opportunityDensityMultiplier = b.comment(
                    "Scales emergent opportunity caps per settlement.")
                    .defineInRange("opportunityDensityMultiplier", 1.0, 0.1, 5.0);
            enableOffscreenSimulation = b.comment(
                    "Allow bounded off-screen NPC endeavor progression for unloaded settlements without force-loading chunks.")
                    .define("enableOffscreenSimulation", true);
            offscreenTimeMode = b.comment(
                    "How abstract off-screen endeavors treat unloaded chunks: 'pause_unloaded', 'elapsed_capped', or 'full_realtime'.")
                    .define("offscreenTimeMode", "elapsed_capped");
            allowSharedCompetitiveOpportunities = b.comment(
                    "Allow shared cooperative and mutually exclusive competitive emergent opportunities in multiplayer.")
                    .define("allowSharedCompetitiveOpportunities", true);
            maxCooperativeParticipants = b.comment(
                    "Default maximum players allowed to jointly claim a shared cooperative opportunity.")
                    .defineInRange("maxCooperativeParticipants", 4, 1, 16);
            enableProfessionCommissions = b.comment(
                    "Enforce quality, workmanship, and maker requirements on profession commission objectives when supported mods are installed.")
                    .define("enableProfessionCommissions", true);
            maxWorldHistoryRecords = b.comment(
                    "Maximum detailed historical records retained before oldest low-significance records compact into settlement era summaries.")
                    .defineInRange("maxWorldHistoryRecords", 512, 32, 4096);
            historySignificanceThreshold = b.comment(
                    "Minimum significance level recorded to persistent world history (1 = minor, 2 = notable, 3 = major, 4 = epoch).")
                    .defineInRange("historySignificanceThreshold", 1, 1, 4);
            enforceRewardRealism = b.comment(
                    "Apply realistic giver wealth bounds and anti-duplication guards to contextual quest rewards.")
                    .define("enforceRewardRealism", true);
            returnSummaryMinAbsenceDays = b.comment(
                    "Minimum business days of absence before presenting a concise 3-item Return Summary on join.")
                    .defineInRange("returnSummaryMinAbsenceDays", 3, 1, 30);
            pauseCivicSimulationWhenEmpty = b.comment(
                    "Pause civic and economic world-clock progression while no players are online on a dedicated server.")
                    .define("pauseCivicSimulationWhenEmpty", true);
            enableZeroMenuSpotDelivery = b.comment(
                    "Allow players to settle open settlement notice orders directly via MCA Gift without accepting a quest beforehand.")
                    .define("enableZeroMenuSpotDelivery", true);
            enableBuybackArbitrageGuard = b.comment(
                    "Block profitable same-settlement buyback and subsidized resale arbitrage loops on open orders.")
                    .define("enableBuybackArbitrageGuard", true);
            enablePerfTelemetry = b.comment(
                    "Collect opt-in snapshot, tick-flush, and journal layout counters for /mcaquests debug perf (default false).")
                    .define("enablePerfTelemetry", false);
            b.pop();
        }
    }

    public static final class Client {
        public final ForgeConfigSpec.BooleanValue showQuestButtonInMcaMenu;
        public final ForgeConfigSpec.BooleanValue showTownsteadQuestContext;
        public final ForgeConfigSpec.BooleanValue showQuestToasts;
        public final ForgeConfigSpec.BooleanValue showQuestTrackerHud;
        public final ForgeConfigSpec.BooleanValue showQuestTargetDirection;
        public final ForgeConfigSpec.BooleanValue showQuestTargetCoordinates;
        public final ForgeConfigSpec.BooleanValue showQuestLogDestination;
        public final ForgeConfigSpec.BooleanValue playQuestSounds;
        public final ForgeConfigSpec.IntValue questTrackerMaxEntries;
        public final ForgeConfigSpec.BooleanValue questTrackerBackground;
        public final ForgeConfigSpec.EnumValue<HudBackground> questTrackerStyle;
        public final ForgeConfigSpec.IntValue questTrackerOpacity;
        public final ForgeConfigSpec.EnumValue<HudAnchor> questTrackerAnchor;
        public final ForgeConfigSpec.IntValue questTrackerX;
        public final ForgeConfigSpec.IntValue questTrackerY;
        public final ForgeConfigSpec.BooleanValue showQuestMarker;
        public final ForgeConfigSpec.IntValue questMarkerMaxDistance;
        public final ForgeConfigSpec.EnumValue<MarkerStyle> questMarkerStyle;
        public final ForgeConfigSpec.EnumValue<MarkerOcclusion> questMarkerOcclusion;
        public final ForgeConfigSpec.BooleanValue questMarkerEdgeIndicator;
        public final ForgeConfigSpec.EnumValue<MarkerLabels> questMarkerLabels;
        public final ForgeConfigSpec.BooleanValue questMarkerHighContrast;
        public final ForgeConfigSpec.BooleanValue questMarkerReducedMotion;
        public final ForgeConfigSpec.EnumValue<EdgeIndicatorMode> markerEdgeMode;
        public final ForgeConfigSpec.IntValue markerEdgeInset;
        public final ForgeConfigSpec.IntValue markerEdgeSmoothingMs;
        public final ForgeConfigSpec.IntValue markerEdgeEnterHysteresisPx;
        public final ForgeConfigSpec.IntValue markerEdgeExitHysteresisPx;
        public final ForgeConfigSpec.IntValue markerEdgeTransitionFrames;
        public final ForgeConfigSpec.BooleanValue markerEdgeShowDistance;
        public final ForgeConfigSpec.IntValue markerEdgeOcclusionSampleMs;
        public final ForgeConfigSpec.BooleanValue mapAtlasesWaypoints, mapAtlasesWorldMap, mapAtlasesMinimap, mapAtlasesInHand,
                mapAtlasesPrimaryEdgeArrow, mapAtlasesNavigation, mapAtlasesPins;
        public final ForgeConfigSpec.IntValue mapAtlasesSliceTolerance, mapAtlasesWorldMapBudget, mapAtlasesMinimapBudget;
        public final ForgeConfigSpec.DoubleValue mapAtlasesMarkerScale;
        public final ForgeConfigSpec.EnumValue<AtlasCoverage> mapAtlasesCoverage;
        public final ForgeConfigSpec.EnumValue<AtlasSlicePolicy> mapAtlasesSlicePolicy;
        public final ForgeConfigSpec.EnumValue<AtlasLabels> mapAtlasesLabels;
        public enum AtlasCoverage { COVERED_MAPS, EXPLORED_PIXELS }
        public enum AtlasSlicePolicy { SHOW_WITH_HEIGHT_HINT, STRICT_SLICE }
        public enum AtlasLabels { HOVER_AND_PRIMARY, HOVER_ONLY, NONE }
        public final ForgeConfigSpec.BooleanValue mapWaypoints;
        public final ForgeConfigSpec.BooleanValue mapWaypointsFollowedOnly;
        public final ForgeConfigSpec.BooleanValue journeyMapWaypoints;
        public final ForgeConfigSpec.BooleanValue xaeroWaypoints;
        public final ForgeConfigSpec.BooleanValue showProjectTrackerHud;
        public final ForgeConfigSpec.IntValue projectTrackerMaxEntries;
        public final ForgeConfigSpec.BooleanValue showSituationToast;
        public final ForgeConfigSpec.IntValue showBuildAreaSeconds;
        // Wayfinder (1.9.0)
        public final ForgeConfigSpec.EnumValue<TrackerPreset> trackerPreset;
        public final ForgeConfigSpec.IntValue questTrackerScale;
        public final ForgeConfigSpec.BooleanValue guidanceAutoAdvance;
        public final ForgeConfigSpec.BooleanValue showVerticalDirections;
        public final ForgeConfigSpec.BooleanValue questMarkerVerbLabels;
        public final ForgeConfigSpec.BooleanValue mapWaypointsSuggestedSources;
        public final ForgeConfigSpec.EnumValue<LensMode> actionLensMode;
        public final ForgeConfigSpec.BooleanValue actionLensShowUnrelated;
        public final ForgeConfigSpec.BooleanValue showProgressFeedback;
        public final ForgeConfigSpec.IntValue progressFeedbackSeconds;
        public final ForgeConfigSpec.BooleanValue progressFeedbackSound;
        public final ForgeConfigSpec.BooleanValue narrateGuidance;
        public final ForgeConfigSpec.BooleanValue showQuestItemTooltips;
        public final ForgeConfigSpec.EnumValue<NarrativeNotificationMode> narrativeNotificationsMode;
        public final ForgeConfigSpec.BooleanValue quietMode;
        public final ForgeConfigSpec.DoubleValue handInSoundVolume;
        public final ForgeConfigSpec.DoubleValue noticeSoundVolume;
        public final ForgeConfigSpec.DoubleValue gatheringSoundVolume;
        public final ForgeConfigSpec.BooleanValue highContrastCommitmentBadges;
        public final ForgeConfigSpec.EnumValue<GuiStyle> guiStyle;
        public final ForgeConfigSpec.IntValue guiBackdropOpacity;
        public final ForgeConfigSpec.EnumValue<UiMotionMode> guiMotionMode;
        public final ForgeConfigSpec.BooleanValue guiShowKeyHints;
        public final ForgeConfigSpec.DoubleValue guiScaleFactor;
        public final ForgeConfigSpec.BooleanValue guiCinematicToasts;
        public final ForgeConfigSpec.BooleanValue guiCinematicHud;
        public final ForgeConfigSpec.BooleanValue guiReturnToConversation;

        /** How subtle world-affairs & emergent story notifications appear on the client. */
        public enum NarrativeNotificationMode {
            ALL,
            IMPORTANT_ONLY,
            OFF
        }

        /** How much the tracker says. It changes what is drawn, never what the server allows to be known. */
        public enum TrackerPreset {
            /** One task in full, the rest as a line each: the default. */
            HELPFUL,
            /** Titles and the followed task's action only. */
            QUIET,
            /** Every task in full, with what follows and how each number behaves. */
            DETAILED
        }

        /** How the Inspect Quest Task key behaves. */
        public enum LensMode {
            /** Active while the key is held. */
            HOLD,
            /** Press to turn on, press again to turn off. */
            TOGGLE
        }

        Client(ForgeConfigSpec.Builder b) {
            b.push("client");
            showQuestButtonInMcaMenu = b.comment("Inject the Quests button into MCA's villager interaction menu.")
                    .define("showQuestButtonInMcaMenu", true);
            showTownsteadQuestContext = b.comment(
                    "Show a short read-only summary of Townstead state under each Townstead quest in the",
                    "log -- the villager's trade and tier, the need or schedule the quest is about, the",
                    "village's spirit. Server-rendered, so this only hides it for you; it has no effect on",
                    "quests, and nothing is shown for quests that are not about Townstead state.")
                    .define("showTownsteadQuestContext", true);
            showQuestToasts = b.define("showQuestToasts", true);
            showQuestTrackerHud = b.define("showQuestTrackerHud", true);
            showQuestTargetDirection = b.comment(
                    "Add a line to the quest tracker naming the villager the quest wants you to find, with",
                    "the distance to it and which way to turn -- \"Nether Fortress -- 412 blocks ahead-left\".",
                    "Every active quest that can name a place gets its own line; the world marker still",
                    "stands on only one of them. Needs showQuestTrackerHud.")
                    .define("showQuestTargetDirection", true);
            showQuestTargetCoordinates = b.comment(
                    "Add the destination's coordinates to that line, and to the quest log's. The mod could",
                    "say how far away somewhere was and never where it was, so there was nothing to write",
                    "down, type into a minimap or send to somebody else. A destination in another dimension",
                    "shows its coordinates too -- a bearing across dimensions would be a lie, but a",
                    "coordinate is exactly what you want written down before you go looking for a portal.")
                    .define("showQuestTargetCoordinates", true);
            showQuestLogDestination = b.comment(
                    "Show each quest's destination in the quest log as well as on the HUD tracker. The log",
                    "listed objectives and never said where any of them were. Click the line to copy the",
                    "coordinates.")
                    .define("showQuestLogDestination", true);
            playQuestSounds = b.define("playQuestSounds", true);
            questTrackerMaxEntries = b.comment("How many quests the tracker HUD shows at once.")
                    .defineInRange("questTrackerMaxEntries", 5, 1, 15);
            questTrackerBackground = b.comment("Draw a background behind the quest tracker HUD.")
                    .define("questTrackerBackground", true);
            questTrackerStyle = b.comment(
                    "Which background the quest tracker draws, when questTrackerBackground is on:",
                    "PANEL for the mod's textured panel, SHADED for a soft, borderless translucent",
                    "wash that fades in from the top. Ignored entirely when questTrackerBackground is false.",
                    "Read every frame, so edits apply as soon as the file is saved - no restart.")
                    .defineEnum("questTrackerStyle", HudBackground.PANEL);
            questTrackerOpacity = b.comment(
                    "Opacity of the tracker background, 0 (invisible) to 100 (as drawn). Applies to both",
                    "PANEL and SHADED; text is never faded. Read every frame like the other tracker keys.")
                    .defineInRange("questTrackerOpacity", 100, 0, 100);
            questTrackerAnchor = b.comment("Screen corner the quest tracker HUD anchors to: TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT.")
                    .defineEnum("questTrackerAnchor", HudAnchor.TOP_LEFT);
            questTrackerX = b.comment("Quest tracker horizontal offset in pixels from its anchored corner.")
                    .defineInRange("questTrackerX", 4, 0, 10000);
            questTrackerY = b.comment("Quest tracker vertical offset in pixels from its anchored corner.")
                    .defineInRange("questTrackerY", 4, 0, 10000);
            showQuestMarker = b.comment(
                    "Draw a marker in the world at the place your tracked quest is currently sending you --",
                    "a small glyph on the target itself, with a ring on the ground under it, which fades out",
                    "as you arrive. Only ever one at a time, for the objective you are actually on. Turn it",
                    "off for the tracker text alone.")
                    .define("showQuestMarker", true);
            questMarkerMaxDistance = b.comment(
                    "How far away, in blocks, the world marker is still drawn. Past this only the tracker",
                    "line names the target, which keeps a marker from standing on the horizon for a",
                    "destination two thousand blocks away.")
                    .defineInRange("questMarkerMaxDistance", 256, 16, 4096);
            questMarkerStyle = b.comment(
                    "How much of the marker is drawn: COMPACT for the glyph, its ground ring and its label,",
                    "ICON_ONLY for the glyph alone -- the quietest thing that still says where to go --",
                    "and HIGH_VISIBILITY to add a short translucent column over the target for finding it",
                    "across a crowded village.")
                    .defineEnum("questMarkerStyle", MarkerStyle.COMPACT);
            questMarkerOcclusion = b.comment(
                    "What the marker looks like when the target is behind terrain: DIM_OUTLINE leaves a",
                    "faint hollow diamond, so a wall reads as a wall; HIDDEN shows nothing at all; FULL",
                    "draws the whole marker through the wall the way versions before 1.5.3 did.")
                    .defineEnum("questMarkerOcclusion", MarkerOcclusion.DIM_OUTLINE);
            questMarkerEdgeIndicator = b.comment(
                    "Deprecated compatibility input: read only when marker.edge.mode = AUTO. It said",
                    "whether a target off the edge of the screen or behind you gets a small arrow at the",
                    "edge pointing at it; marker.edge.mode now says that, and says more. Kept so an",
                    "existing config keeps the behaviour it had, and left alone otherwise.")
                    .define("questMarkerEdgeIndicator", true);
            questMarkerLabels = b.comment(
                    "When the marker carries its target's name and distance: NEARBY within 48 blocks,",
                    "ALWAYS at any distance it is drawn at, NEVER for the glyph alone. The tracker line",
                    "names the target either way.")
                    .defineEnum("questMarkerLabels", MarkerLabels.NEARBY);
            questMarkerHighContrast = b.comment(
                    "Draw the marker in white on a thick black outline instead of its kind's colour, and",
                    "darken the label background. The glyph still says what the target is, so nothing is",
                    "lost by not being able to tell the colours apart.")
                    .define("questMarkerHighContrast", false);
            questMarkerReducedMotion = b.comment(
                    "Skip the marker's fade in and its cross-fade between targets, so it simply appears.",
                    "Only ever affects opacity over time -- the marker never moves, scales or spins either",
                    "way.")
                    .define("questMarkerReducedMotion", false);
            mapAtlasesWaypoints = b.comment("Automatic Map Atlases quest overlays. The master mapWaypoints switch also applies.").define("mapAtlasesWaypoints", true);
            mapAtlasesWorldMap = b.comment("Draw automatic quest destinations on the atlas screen.").define("mapAtlasesWorldMap", true);
            mapAtlasesMinimap = b.comment("Draw automatic quest destinations on the native atlas minimap.").define("mapAtlasesMinimap", true);
            mapAtlasesInHand = b.comment("Draw automatic quest destinations on the map displayed by a held atlas.").define("mapAtlasesInHand", true);
            mapAtlasesPrimaryEdgeArrow = b.comment("Show the primary destination on the minimap rim when covered by this atlas.").define("mapAtlasesPrimaryEdgeArrow", true);
            mapAtlasesNavigation = b.comment("Allow explicit Show in atlas actions, independently of automatic overlays.").define("mapAtlasesNavigation", true);
            mapAtlasesPins = b.comment("Allow explicit personal pins in the native atlas store, independently of automatic overlays.").define("mapAtlasesPins", true);
            mapAtlasesCoverage = b.comment("COVERED_MAPS requires an existing map. EXPLORED_PIXELS additionally requires explored vanilla pixels; other types are withheld.").defineEnum("mapAtlasesCoverage", AtlasCoverage.COVERED_MAPS);
            mapAtlasesSlicePolicy = b.comment("Show vertical hints or require reliable target height within the selected slice tolerance.").defineEnum("mapAtlasesSlicePolicy", AtlasSlicePolicy.SHOW_WITH_HEIGHT_HINT);
            mapAtlasesSliceTolerance = b.comment("Vertical tolerance in blocks for STRICT_SLICE.").defineInRange("mapAtlasesSliceTolerance", 8, 0, 64);
            mapAtlasesMarkerScale = b.comment("Additional marker scale, applied once with native icon scaling.").defineInRange("mapAtlasesMarkerScale", 1.0, 0.5, 2.0);
            mapAtlasesLabels = b.comment("Label density; destination details remain keyboard accessible.").defineEnum("mapAtlasesLabels", AtlasLabels.HOVER_AND_PRIMARY);
            mapAtlasesWorldMapBudget = b.comment("Maximum fullscreen glyphs; overflow remains in Quest destinations.").defineInRange("mapAtlasesWorldMapBudget", 128, 8, 256);
            mapAtlasesMinimapBudget = b.comment("Maximum minimap glyphs; overflow remains in Quest destinations.").defineInRange("mapAtlasesMinimapBudget", 32, 4, 64);
            mapWaypoints = b.comment(
                    "Put your quest destinations on JourneyMap and Xaero's Minimap, where either is",
                    "installed. One waypoint per quest that has somewhere to send you, created when it",
                    "resolves, moved as the quest advances, and taken away when it is done. They are not",
                    "saved to your own waypoint list -- they belong to the quest, not to you.")
                    .define("mapWaypoints", true);
            mapWaypointsFollowedOnly = b.comment(
                    "Restrict those waypoints to the quest you are following, so the map carries one at a",
                    "time rather than one per quest. The in-world marker beam has always worked this way;",
                    "this makes the map match it.")
                    .define("mapWaypointsFollowedOnly", false);
            journeyMapWaypoints = b.comment(
                    "Put quest destinations on JourneyMap, when it is installed. With both minimaps",
                    "installed the same destination is on both maps, and this is how you keep it on only",
                    "the one you actually read. mapWaypoints=false turns both off regardless.")
                    .define("journeyMapWaypoints", true);
            xaeroWaypoints = b.comment(
                    "Put quest destinations on Xaero's Minimap, when it is installed. Xaero's third-party",
                    "waypoints carry no dimension of their own, so only destinations in the dimension you",
                    "are standing in appear there. mapWaypoints=false turns both off regardless.")
                    .define("xaeroWaypoints", true);
            showProjectTrackerHud = b.comment("Show participating community projects in the HUD tracker.")
                    .define("showProjectTrackerHud", true);
            projectTrackerMaxEntries = b.comment("How many community projects the tracker HUD shows at once.")
                    .defineInRange("projectTrackerMaxEntries", 3, 1, 10);
            showSituationToast = b.comment("Show a toast when the village opens a new situation that needs help (0.8.0).")
                    .define("showSituationToast", true);
            showBuildAreaSeconds = b.comment(
                    "How long a project's build area stays outlined after you press Show build area on its",
                    "card, in seconds (1.7.0). The outline is the area the server actually counts placements",
                    "and kills in. 0 turns the outline off; the area is still described in chat.")
                    .defineInRange("showBuildAreaSeconds", 60, 0, 600);

            b.push("tracking");
            trackerPreset = b.comment(
                    "How much the quest tracker says (1.9.0). HELPFUL shows the followed or recommended task",
                    "in full -- what to do, progress, where, and one reason when something is in the way --",
                    "and every other task as a single line. QUIET shows titles and the followed task's",
                    "action. DETAILED shows every task in full, with what comes after and how each number",
                    "behaves. This changes what is drawn; it cannot reveal anything the server withholds.")
                    .defineEnum("trackerPreset", TrackerPreset.HELPFUL);
            questTrackerScale = b.comment(
                    "Size of the tracker's text, as a percentage of the normal GUI text size. Independent",
                    "of the world marker's size and of the tracker background's opacity.")
                    .defineInRange("questTrackerScale", 100, 50, 200);
            guidanceAutoAdvance = b.comment(
                    "When the quest or project you are following ends, hand guidance back to",
                    "recommendations (true, the default) or leave it off until you pick again (false).",
                    "Either way the focus is never moved to another task on its own.")
                    .define("guidanceAutoAdvance", true);
            b.pop();

            b.push("directions");
            showVerticalDirections = b.comment(
                    "Say when a nearby target is well above or below you ('about 18 blocks below you').",
                    "Only for a height that is a real reading -- a loaded person, a bed, a workstation, an",
                    "authored point -- and never for a search result's or a last-known position's.")
                    .define("showVerticalDirections", true);
            questMarkerVerbLabels = b.comment(
                    "Lead the world marker's label with what is done there: Talk, Deliver, Build, Protect,",
                    "Search, Return. Shapes and words, so the marker does not rely on colour.")
                    .define("questMarkerVerbLabels", true);
            b.pop();

            b.push("maps");
            mapWaypointsSuggestedSources = b.comment(
                    "Also put suggested sources and search areas on the map, labelled as such. With this",
                    "off the map carries only the places a task requires. Manual pins are never affected.")
                    .define("mapWaypointsSuggestedSources", true);
            b.pop();

            b.push("inspection");
            actionLensMode = b.comment(
                    "How the Inspect Quest Task key works: HOLD shows the answer while the key is held,",
                    "TOGGLE turns it on and off with a press. The journal's detail page has a button that",
                    "does the same for a player who would rather not use a key.")
                    .defineEnum("actionLensMode", LensMode.HOLD);
            actionLensShowUnrelated = b.comment(
                    "Say so when the thing you are looking at has nothing to do with any of your tasks.",
                    "Off, the lens stays silent until it has something to tell you.")
                    .define("actionLensShowUnrelated", true);
            showQuestItemTooltips = b.comment(
                    "Add 'Needed for: <quest> · N remaining' to the tooltip of an item an active quest still",
                    "needs handed over. Nothing is reserved or moved; at most two quests are named.")
                    .define("showQuestItemTooltips", true);
            showProgressFeedback = b.comment(
                    "Show a short line under the tracker when something you did counted ('2 / 3 people').")
                    .define("showProgressFeedback", true);
            progressFeedbackSeconds = b.comment("How long such a line stays on screen, in seconds.")
                    .defineInRange("progressFeedbackSeconds", 4, 1, 15);
            progressFeedbackSound = b.comment(
                    "Play a quiet sound with such a line: one per update, never one per item. Also needs",
                    "playQuestSounds. Every sound has a line of text; nothing is told by sound alone.")
                    .define("progressFeedbackSound", true);
            b.pop();

            b.push("accessibility");
            narrateGuidance = b.comment(
                    "Have the narrator read the followed task's action when it changes, and each line that",
                    "says something counted. Distance is never narrated, and a repeated line is read once.")
                    .define("narrateGuidance", false);
            b.pop();

            narrativeNotificationsMode = b.comment(
                    "How emergent narrative & choice outcome toasts appear on the client:",
                    "ALL, IMPORTANT_ONLY (default), or OFF.")
                    .defineEnum("narrativeNotificationsMode", NarrativeNotificationMode.IMPORTANT_ONLY);
            quietMode = b.comment(
                    "Mute non-essential UI sound cues while preserving visual subtitles and high-visibility cues.")
                    .define("quietMode", false);
            handInSoundVolume = b.comment("Volume scale for the hand_in_settled audio cue.")
                    .defineInRange("handInSoundVolume", 1.0, 0.0, 1.0);
            noticeSoundVolume = b.comment("Volume scale for the notice_amended audio cue.")
                    .defineInRange("noticeSoundVolume", 1.0, 0.0, 1.0);
            gatheringSoundVolume = b.comment("Volume scale for the significant_gathering audio cue.")
                    .defineInRange("gatheringSoundVolume", 1.0, 0.0, 1.0);
            highContrastCommitmentBadges = b.comment(
                    "Use text-and-border high-contrast commitment badges without relying on color or texture overrides.")
                    .define("highContrastCommitmentBadges", false);

            b.push("gui");
            guiStyle = b.comment(
                    "Visual style for MCA: Quests screens: CINEMATIC (medieval-fantasy dark umber, gold, and parchment",
                    "matching MCA: Conversations, default) or CLASSIC (legacy vanilla container-grey chrome).")
                    .defineEnum("guiStyle", GuiStyle.CINEMATIC);
            guiBackdropOpacity = b.comment(
                    "World backdrop dimming percentage behind CINEMATIC quest screens (0 = transparent, 100 = nearly opaque).")
                    .defineInRange("guiBackdropOpacity", 35, 0, 100);
            guiMotionMode = b.comment(
                    "UI transition style for CINEMATIC screens: FULL (smooth fade + gentle settle), REDUCED (short fade only),",
                    "or OFF (instant). Automatically degrades to REDUCED when questMarkerReducedMotion is true.")
                    .defineEnum("guiMotionMode", UiMotionMode.FULL);
            guiShowKeyHints = b.comment(
                    "Show the bottom keycap navigation hints strip on CINEMATIC quest screens.")
                    .define("guiShowKeyHints", true);
            guiScaleFactor = b.comment(
                    "Size multiplier for CINEMATIC quest screens relative to the adaptive layout baseline (0.8 to 1.35).")
                    .defineInRange("guiScaleFactor", 1.0D, 0.8D, 1.35D);
            guiCinematicToasts = b.comment(
                    "Style quest, project, tier, situation, and narrative toasts with the CINEMATIC dark-gold plate.")
                    .define("guiCinematicToasts", true);
            guiCinematicHud = b.comment(
                    "Style the active quest tracker HUD, Action Lens, and Build Area banner with CINEMATIC plates and colors.")
                    .define("guiCinematicHud", true);
            guiReturnToConversation = b.comment(
                    "When opening a villager's quest menu from MCA's interaction / MCA: Conversations dialogue screen,",
                    "closing the quest screen returns directly to that conversation instead of dropping to the world.")
                    .define("guiReturnToConversation", true);
            b.pop();

            // Forge's builder splits a dotted path into one level per segment, so this pushes two.
            b.push("marker.edge");
            b.comment(
                    "The arrow at the edge of the screen that points at a target you are not looking at.",
                    "The defaults are the behaviour of 1.5.3 with its flicker taken out; the rest of these",
                    "exist because a player on a 30 Hz laptop and one on a 144 Hz monitor do not want the",
                    "same amount of smoothing.");
            markerEdgeMode = b.comment(
                    "When the edge arrow appears. AUTO follows the deprecated questMarkerEdgeIndicator",
                    "above, so an existing config keeps its behaviour; DISABLED never shows it;",
                    "OFFSCREEN_ONLY shows it when the target is outside the view or behind you;",
                    "OFFSCREEN_OR_OCCLUDED also shows it when the target is on screen but hidden behind",
                    "terrain and questMarkerOcclusion is HIDDEN -- which costs a rate-limited raycast.")
                    .defineEnum("mode", EdgeIndicatorMode.AUTO);
            markerEdgeInset = b.comment(
                    "How far inside the screen the arrow stays, in GUI pixels. The icon's own half-size is",
                    "added to this, so the whole arrow is inside the inset rather than its centre.")
                    .defineInRange("inset", 18, 0, 128);
            markerEdgeSmoothingMs = b.comment(
                    "Time constant of the arrow's direction filter, in milliseconds; it settles in about",
                    "three times this. Zero turns smoothing off, as does questMarkerReducedMotion.")
                    .defineInRange("smoothingMs", 80, 0, 500);
            markerEdgeEnterHysteresisPx = b.comment(
                    "How far outside the screen the target must be before the world marker gives way to",
                    "the arrow, in GUI pixels.")
                    .defineInRange("enterHysteresisPx", 4, 0, 32);
            markerEdgeExitHysteresisPx = b.comment(
                    "How far back inside the screen it must come before the arrow gives way to the world",
                    "marker. Smaller than the entry threshold on purpose: the gap between the two is what",
                    "stops a target sitting on the frustum boundary flickering between them.")
                    .defineInRange("exitHysteresisPx", 2, 0, 32);
            markerEdgeTransitionFrames = b.comment(
                    "How many consecutive frames either threshold must hold before the marker changes.")
                    .defineInRange("transitionFrames", 2, 1, 10);
            markerEdgeShowDistance = b.comment(
                    "Write the distance next to the arrow. It is placed inward from the edge, so the",
                    "number is never the thing that falls off the screen.")
                    .define("showDistance", true);
            markerEdgeOcclusionSampleMs = b.comment(
                    "Shortest gap between the terrain raycasts OFFSCREEN_OR_OCCLUDED needs, in",
                    "milliseconds. Ignored entirely in every other mode, which casts none at all.")
                    .defineInRange("occlusionSampleMs", 50, 25, 1000);
            b.pop(2);

            b.pop();
        }

        /**
         * How much of the world marker is drawn.
         *
         * <p>Nested here, and not beside {@code HudBackground}, because these three are read only by
         * the marker renderer and the HUD indicator. The enums themselves stay in the common config
         * class for the usual reason: common code must never import anything under {@code client/},
         * and a config value's type is part of the common config.
         */
        public enum MarkerStyle {
            /** Glyph, ground ring, stem and label: the default. */
            COMPACT,
            /** The glyph alone, with nothing drawn around it. */
            ICON_ONLY,
            /** COMPACT plus a short translucent column standing on the target. */
            HIGH_VISIBILITY
        }

        /** What remains of the marker when the target is behind terrain. */
        public enum MarkerOcclusion {
            /** A faint hollow diamond, visibly different from the marker in the open. */
            DIM_OUTLINE,
            /** Nothing. */
            HIDDEN,
            /** The whole marker, through the wall, as it was drawn before 1.5.3. */
            FULL
        }

        /**
         * When the edge indicator appears at all.
         *
         * <p>{@code AUTO} is not a behaviour, it is a migration: it means "whatever
         * {@code questMarkerEdgeIndicator} said", so a config written before 1.5.4 keeps the answer it
         * already had without anybody reading the TOML for whether a key was written explicitly.
         * {@code MarkerSettings.resolveEdgeMode} is where it turns into one of the other three.
         */
        public enum EdgeIndicatorMode {
            /** Follow the deprecated {@code questMarkerEdgeIndicator} boolean. */
            AUTO,
            /** Never; a target off screen is simply not drawn. */
            DISABLED,
            /** When the target is outside the view or behind the camera: the 1.5.3 behaviour. */
            OFFSCREEN_ONLY,
            /** That, and when the target is on screen but hidden behind terrain and drawn as nothing. */
            OFFSCREEN_OR_OCCLUDED
        }

        /** When the marker carries its target's name and distance. */
        public enum MarkerLabels {
            /** Within 48 blocks, where the text is legible and the target is close enough to matter. */
            NEARBY,
            /** At every distance the marker is drawn at. */
            ALWAYS,
            /** Never; the glyph alone. */
            NEVER
        }
    }

    /** Profession matching strategy (spec section 12). */
    public enum ProfessionMatchingMode {
        STRICT,
        NORMALIZED,
        LOOSE
    }

    /** Which item the semantic {@code mcaquests:currency} reward pays out in (spec 1.1.0). */
    /** How far the optional Bountiful integration goes; see {@code compat.bountiful.mode}. */
    public enum BountifulMode {
        /** Use the cash-in hook when Bountiful's bytes allow it; fall back to data-only when not. */
        AUTO,
        /** Mount pools and read rarity, but never observe a cash-in. */
        DATA_ONLY,
        /** Behave exactly as if Bountiful were not installed. */
        OFF
    }

    public enum CurrencyProviderMode {
        /** Vanilla emeralds. Always resolvable, so this is the default and the universal fallback. */
        VANILLA,
        /** Create: Numismatics coins, resolved by registry id — never by linking against its classes. */
        NUMISMATICS,
        /**
         * Numismatic Overhaul Reforged / Reforged Again coins (mod id {@code numismaticoverhaul}), resolved by
         * registry id like {@link #NUMISMATICS} (1.9.1).
         */
        NUMISMATIC_OVERHAUL,
        /**
         * Whatever item {@code customCurrencyItem} names, with optional per-difficulty overrides
         * ({@code easyCurrencyItem}, {@code mediumCurrencyItem}, {@code hardCurrencyItem}).
         */
        CUSTOM
    }

    /** What a currency reward does when its configured provider item cannot be resolved (spec 1.1.0). */
    public enum CurrencyFallback {
        /** Pay vanilla emeralds instead, so the player is still rewarded. */
        EMERALDS,
        /** Grant nothing for that reward. */
        DISABLE
    }

    /**
     * Which background the quest tracker draws, when it draws one at all.
     *
     * <p>Whether there is a background stays {@code questTrackerBackground}'s decision, so every
     * existing config keeps the meaning it had; this only picks between the textured panel and the
     * flat shading the tracker used before it had a texture to draw.
     */
    public enum HudBackground {
        /** The mod's nine-sliced panel. */
        PANEL,
        /** The plain translucent-black box the tracker used through 1.4.3. */
        SHADED
    }

    /** Screen corner the quest-tracker HUD anchors to (spec section 21). */
    public enum HudAnchor {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT
    }

    /** Visual presentation style for MCA: Quests screens, HUDs, and notifications. */
    public enum GuiStyle {
        CINEMATIC,
        CLASSIC
    }

    /** Transition animation intensity for CINEMATIC interfaces. */
    public enum UiMotionMode {
        FULL,
        REDUCED,
        OFF
    }
}
