# Configuration Reference

MCA: Quests writes two TOML files into your Minecraft instance's `config/` folder on first startup:

1. `config/mcaquests-common.toml` — gameplay rules, offer limits, delivery mode, rewards, Wayfinder search behavior, projects, situations, and mod compatibility. Used by both singleplayer clients and dedicated servers.
2. `config/mcaquests-client.toml` — client-only visual settings: HUD tracker layout, sounds, Wayfinder 3D/edge markers, Action Lens, accessibility narration, and map overlays. Not generated on dedicated servers.

### Important Notes on Config Location & Reloading

- **No `defaultconfigs/` auto-copy**: MCA: Quests registers `mcaquests-common.toml` as a Forge/NeoForge `COMMON` config (not a `SERVER` per-world config). In modpacks and servers, edit or ship `config/mcaquests-common.toml` directly rather than placing a copy in `defaultconfigs/`.
- **When edits apply**:
  - `mcaquests-common.toml` loads at game/server startup. Running `/reload` reloads datapacks only — restart the server/client after editing `mcaquests-common.toml`.
  - `mcaquests-client.toml` hot-reloads on `ModConfigEvent.Reloading` when saved while running, updating HUD layout, marker style, Action Lens behavior, and map integration immediately.
- **Exact TOML Table Headers (`1.20.1` Forge & `1.21.1` NeoForge)**: On `1.20.1` Forge and `1.21.1` NeoForge, several nested sections in `mcaquests-common.toml` serialize under repeated parent prefixes (for example `[rewards.rewards.behavior]` and `[rewards.rewards.compat.compat.compat.townstead]`). The tables below print the **exact TOML header** emitted on disk so you can search directly for `[section]` or copy paths accurately. (`26.2` Fabric uses flatter headers under `[rewards.*]` — see [Ports & Migration](PORTS_AND_MIGRATION.md).)

---

## Common Config (`config/mcaquests-common.toml`)

### `[quests]` — Core Offer Pools & Limits

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `enableDefaultQuestPack` | `true` | `true` / `false` | Enables MCA: Quests' bundled quest datapack. Disable if building a 100% custom datapack quest pool. |
| `maxActiveQuestsPerPlayer` | `10` | `1` – `1000` | Maximum concurrent quests a single player can have accepted at once. |
| `maxActiveQuestsPerVillager` | `1` | `1` – `100` | Maximum simultaneous active quests anchored to one villager. |
| `offersPerVillager` | `3` | `1` – `10` | Maximum quests displayed in a villager's regular offer menu. |
| `offerRefreshTicks` | `24000` | `1` – `2147483647` | Time in ticks before a villager's remembered quest offers automatically roll fresh quests (`24000` = 1 Minecraft day). |
| `defaultQuestCooldownTicks` | `24000` | `0` – `2147483647` | Fallback cooldown applied after completing a repeatable quest if the quest JSON omits `cooldown_ticks`. |
| `declineCooldownTicks` | `0` | `0` – `2147483647` | Cooldown before a declined offer can reappear on that villager. |
| `declineRefillsSlot` | `true` | `true` / `false` | When `true`, declining an offer immediately tries to draw a replacement quest for that slot (if eligible candidates exist). |

### `[turn_in]` — Completion & Item Delivery Rules

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `requireOriginalVillagerForTurnIn` | `true` | `true` / `false` | When `true`, completed quests must be turned in to the exact villager who gave them (subject to the profession fallback below). |
| `allowTurnInToSameProfessionIfOriginalMissing` | `false` | `true` / `false` | Allows another MCA villager with the same profession to accept turn-in if the original giver is dead or gone. |
| `failQuestIfGiverDies` | `false` | `true` / `false` | Immediately marks active quests failed if their quest giver dies. |
| `enableMcaGiftDelivery` | `true` | `true` / `false` | Allows completing `item_delivery` / `deliver_to_villager` objectives via MCA's native Gift interaction button. |
| `legacyInteractDelivery` | `false` | `true` / `false` | Enables legacy direct right-click hand-in fallback for item delivery quests when `enableMcaGiftDelivery` is off or undesired. |

### `[rewards]` — Scaling & Safety Caps

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `allowCommandRewards` | `false` | `true` / `false` | Enables execution of `command` reward entries inside datapack quests. Leave `false` unless you trust all installed datapacks. |
| `allowLootTableRewards` | `true` | `true` / `false` | Allows datapack quests to grant rewards from vanilla/modded `loot_table` entries. |
| `heartsRewardMultiplier` | `1.0` | `0.0` – `100.0` | Global multiplier applied to quest `hearts` rewards. |
| `minHeartsReward` | `0` | `-1000` – `1000` | Lower clamp applied to scaled `hearts` rewards. |
| `maxHeartsReward` | `100` | `0` – `10000` | Upper clamp applied to scaled `hearts` rewards. |
| `currencyRewardMultiplier` | `1.0` | `0.0` – `100.0` | Global multiplier applied to `currency` rewards. |
| `xpRewardMultiplier` | `1.0` | `0.0` – `100.0` | Global multiplier applied to `xp` / `xp_levels` rewards. |
| `maxRewardEnchantmentLevel` | `1` | `0` – `5` | Maximum enchantment level permitted when quests generate enchanted reward items. |

### `[rewards.currency]` — Modded Coin & Emerald Payouts

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `currencyProvider` | `VANILLA` | `VANILLA`, `NUMISMATICS`, `NUMISMATIC_OVERHAUL`, `CUSTOM` | Economy item backend used when paying `currency` rewards. (`NUMISMATIC_OVERHAUL` added in `1.9.1` on Forge/NeoForge.) |
| `customCurrencyItem` | `"minecraft:emerald"` | Registry item ID | Default item ID awarded when `currencyProvider = CUSTOM` (inherited by blank per-difficulty overrides). |
| `easyCurrencyItem` | `""` | Registry item ID or `""` | Optional item ID override for `easy` difficulty under `CUSTOM` (blank inherits `customCurrencyItem`). |
| `mediumCurrencyItem` | `""` | Registry item ID or `""` | Optional item ID override for `medium` difficulty / unclassified quests under `CUSTOM` (blank inherits `customCurrencyItem`). |
| `hardCurrencyItem` | `""` | Registry item ID or `""` | Optional item ID override for `hard` difficulty under `CUSTOM` (blank inherits `customCurrencyItem`). |
| `numismaticsCurrencyItem` | `"numismatics:spur"` | Registry item ID | Base coin item awarded when `currencyProvider = NUMISMATICS` (Create: Numismatics). |
| `numismaticOverhaulCurrencyItem` | `"numismaticoverhaul:silver_coin"` | Registry item ID | Base coin item awarded when `currencyProvider = NUMISMATIC_OVERHAUL`. |
| `currencyFallback` | `EMERALDS` | `EMERALDS`, `DISABLE` | Behavior if the selected currency provider mod or item is missing: pay `minecraft:emerald` or skip payout. |
| `easyCurrencyMin` | `1` | `0` – `10000` | Minimum base currency count for quests without an explicit count rated easy. |
| `easyCurrencyMax` | `2` | `0` – `10000` | Maximum base currency count for easy quests. |
| `mediumCurrencyMin` | `2` | `0` – `10000` | Minimum base currency count for medium quests. |
| `mediumCurrencyMax` | `4` | `0` – `10000` | Maximum base currency count for medium quests. |
| `hardCurrencyMin` | `4` | `0` – `10000` | Minimum base currency count for hard quests. |
| `hardCurrencyMax` | `8` | `0` – `10000` | Maximum base currency count for hard quests. |

### `[rewards.rewards.reputation]` & `[rewards.rewards.matching]` & `[rewards.rewards.progression]`

| Section | Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- | :--- |
| `[rewards.rewards.reputation]` | `easyQuestReputation` | `2` | `0` – `1000` | Default village reputation gained on completing an easy quest (when not overridden by JSON). |
| `[rewards.rewards.reputation]` | `mediumQuestReputation` | `4` | `0` – `1000` | Default village reputation gained on completing a medium quest. |
| `[rewards.rewards.reputation]` | `hardQuestReputation` | `7` | `0` – `1000` | Default village reputation gained on completing a hard quest. |
| `[rewards.rewards.matching]` | `professionMatchingMode` | `NORMALIZED` | `STRICT`, `NORMALIZED`, `LOOSE` | Controls how datapack `profession` strings match MCA villager professions (`NORMALIZED` ignores namespace/case formatting). |
| `[rewards.rewards.progression]` | `enableReputationTiers` | `true` | `true` / `false` | Enables villager reputation tier unlocks, tier-up toasts/auto-granted titles, and tier-gated quests. |

### `[rewards.rewards.behavior]` — Escorts, Village POIs, Target Highlighting & Wayfinder Search

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `followGiverAfterAccept` | `false` | `true` / `false` | Experimental global toggle causing quest givers to follow the player after accepting any quest. Leave `false` in normal play; escort quests enable following automatically per objective. |
| `leadVillagerSpeed` | `0.6` | `0.1` – `2.0` | Movement speed modifier applied when an escort villager walks with you. |
| `minEscortJourney` | `24` | `0` – `512` | Default minimum travel distance (blocks) required for `escort_entity` objectives when unspecified. |
| `minEscortDistanceFromVillage` | `500` | `0` – `2048` | Default minimum separation distance when searching for distant escort/expedition destinations outside the village. |
| `villagePoiDetectionRadius` | `64` | `0` – `128` | Search radius around a villager used to resolve named village POIs (town halls, fields, etc.). |
| `extraVillageStructures` | `[]` | String list (`modid:structure`) | Additional structure IDs treated as valid village anchors alongside vanilla/MCA/Townstead settlements. |
| `highlightQuestTargets` | `true` | `true` / `false` | Enables server-driven quest target awareness/highlighting for active tracked quests. |
| `highlightUsesGlowingEffect` | `false` | `true` / `false` | Uses Minecraft's spectral `Glowing` outline on targeted mobs/villagers instead of Wayfinder markers alone. |
| `highlightAllActiveQuests` | `false` | `true` / `false` | Tracks and highlights targets for all active quests rather than only your tracked/pinned quest. |
| `guidanceSearchIntervalTicks` | `200` | `20` – `24000` | Ticks between asynchronous Wayfinder world/structure search passes per player. |
| `guidanceSearchesPerPass` | `1` | `1` – `8` | Maximum expensive locator searches run per player in a single search pass. |
| `guidanceStructureSearchRadius` | `8` | `0` – `100` | Chunk radius searched when resolving structure destinations (`enter_structure`, expedition targets, etc.). |
| `autoTrackNewQuests` | `true` | `true` / `false` | Automatically sets newly accepted quests as your tracked HUD/Wayfinder quest. |
| `guidanceMostExplicitReveal` | `STANDARD` | `STANDARD`, `REGION`, `WITHHELD` | Server upper cap on Wayfinder destination precision (`STANDARD` = exact pin when allowed; `REGION` = coarse `96`-block search area; `WITHHELD` = suppress pins server-wide). |
| `guidanceRememberWhereabouts` | `true` | `true` / `false` | Enables Wayfinder to remember recently visited villagers, structures, and Nether/End portals across sessions. |
| `guidanceWhereaboutsMaxAgeDays` | `20` | `0` – `365` | Age limit (in Minecraft days) before stale remembered whereabouts expire (`0` = no limit). |
| `guidanceProgressFeedback` | `true` | `true` / `false` | Sends transient progress update packets to the client HUD/Action Lens when objectives increment. |
| `guidanceInspectDistance` | `12` | `4` – `32` | Maximum block raycast distance for client-side Action Lens target inspection. |
| `questChatMessages` | `true` | `true` / `false` | Sends quest accept/complete/failure feedback to chat in addition to UI toasts. |

### `[rewards.rewards.projects]` — Shared Village Projects

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `enableVillageProjects` | `true` | `true` / `false` | Enables shared multi-player village projects on MCA villagers. |
| `defaultScopeFallbackRadius` | `64` | `8` – `512` | Anchor radius used when a project cannot bind to a formal MCA village record and falls back to area scope. |
| `defaultSponsorDeathBehavior` | `PAUSE` | `FAIL`, `PAUSE`, `TRANSFER`, `TURN_IN_TO_VILLAGE` | Default behavior if a project's sponsoring villager dies while the project is underway. |
| `oneSponsorPerProjectPerDay` | `true` | `true` / `false` | Prevents multiple villagers in the same village from simultaneously offering/sponsoring duplicate instances of the same project. |
| `projectOffersPerVillager` | `1` | `0` – `5` | Maximum shared project offers shown in a villager's menu (`0` disables villager-offered projects). |
| `projectContributeMinIntervalTicks` | `5` | `0` – `200` | Anti-spam cooldown (in ticks) between item contribution clicks on a project. |
| `defaultPerPlayerContributionCap` | `0` | `0` – `2147483647` | Optional cap limiting how much one player can contribute toward a single project (`0` = uncapped). |
| `allowProjectCommandRewards` | `false` | `true` / `false` | Allows village projects to execute `command` reward entries upon completion. |
| `maxConcurrentProjectsPerScope` | `8` | `1` – `100` | Maximum simultaneous active projects allowed per village/anchor scope. |

### `[rewards.rewards.situations]` — Emergent Village Events

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `enableSituations` | `true` | `true` / `false` | Enables emergent village situations triggered by raids, deaths, infections, famine, crises, or court events. |
| `maxConcurrentSituationsPerVillage` | `2` | `0` – `100` | Maximum active situations per village at the same time. |
| `situationGlobalCooldownTicks` | `6000` | `0` – `2147483647` | Minimum delay (`6000` ticks = 5 minutes) between new situation activations in the same village. |
| `situationDetectionIntervalTicks` | `200` | `20` – `2147483647` | Interval between situation trigger evaluation scans across active villages. |
| `maxSituationOffersPerMenu` | `2` | `0` – `10` | Maximum situation-linked urgent quests shown in a villager's quest menu. |
| `situationDefaultPriority` | `5` | `0` – `1000` | Default sorting priority assigned to situation offers when JSON omits priority. |

### `[rewards.rewards.debug]`

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `strictJsonValidation` | `false` | `true` / `false` | Treats datapack warnings (such as unknown fields or risky defaults) as strict load errors. Recommended for datapack testing, leave `false` for normal play. |
| `debugLogging` | `false` | `true` / `false` | Emits detailed offer-rolling, condition evaluation, and delivery trace logs to `latest.log`. |

### Mod Integration Toggles (`[rewards.rewards.compat.*]`)

| TOML Section | Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- | :--- |
| `[rewards.rewards.compat.validation]` | `logMissingOptionalContent` | `true` | `true` / `false` | Warns once per reload for unavailable optional-mod content; suppressed for built-in packs when `enableDefaultQuestPack = false`, and relative load warnings require `debugLogging = true`. |
| `[rewards.rewards.compat.iceandfire]` | `enabled` | `true` | `true` / `false` | Enables Ice and Fire compatibility hooks. |
| `[rewards.rewards.compat.iceandfire]` | `enableBuiltinContent` | `true` | `true` / `false` | Loads bundled `iafce_quests` conditional quests when Ice and Fire is installed. |
| `[rewards.rewards.compat.bountiful]` | `mode` | `AUTO` | `AUTO`, `DATA_ONLY`, `OFF` | `AUTO` binds hooks & packs; `DATA_ONLY` loads JSON pools without runtime hook tracking; `OFF` disables Bountiful compat. |
| `[rewards.rewards.compat.bountiful]` | `enableBuiltinContent` | `true` | `true` / `false` | Loads bundled `bountiful_core` conditional quests. |
| `[rewards.rewards.compat.bountiful]` | `enableIceAndFirePools` | `true` | `true` / `false` | Loads bundled `bountiful_iafce` Dragon/monster bounty pools & decree when both Bountiful and Ice and Fire are installed. |
| `[rewards.rewards.compat.capitals]` | `enabled` | `true` | `true` / `false` | Enables MCA Capitals compatibility adapter and court conditions/rewards. |
| `[rewards.rewards.compat.capitals]` | `enableBuiltinContent` | `true` | `true` / `false` | Loads bundled `capitals_court` quests and court situations when MCA Capitals is installed. |
| `[rewards.rewards.compat.capitals]` | `pollIntervalTicks` | `200` | `20` – `6000` | Ticks between MCA Capitals state polling updates. |
| `[rewards.rewards.compat.ftbquests]` | `enableFtbQuestsIntegration` | `true` | `true` / `false` | Master toggle for FTB Quests bidirectional bridge (`ftbq_*` objectives, conditions, and rewards). |
| `[rewards.rewards.compat.ftbquests]` | `ftbqStatePollIntervalTicks` | `100` | `20` – `1200` | Polling interval checking external FTB Quest/Task completion for active `ftbq_complete_quest` objectives. |
| `[rewards.rewards.compat.ftbquests]` | `ftbqHeartsScanRadius` | `16.0` | `4.0` – `64.0` | Radius around the player when FTB Quests MCA heart/villager rewards or listeners inspect nearby villagers. |
| `[rewards.rewards.compat.ftbquests]` | `allowFtbqProgressRewards` | `true` | `true` / `false` | Allows datapack `ftbq_progress` rewards to complete/advance FTB Quests tasks or quests. |
| `[rewards.rewards.compat.ftbquests]` | `syncFtbqEditorIds` | `true` | `true` / `false` | Syncs loaded FTB Quests IDs to editors/validators for `/mcaquests ftbq validate` and client helpers. |
| `[rewards.rewards.compat.compat.crime]` | `responderRefusesWanted` | `true` | `true` / `false` | Guards and law-enforcement responders refuse to offer quests to players who are currently Wanted in MCA: Crime. |
| `[rewards.rewards.compat.compat.crime]` | `allGiversRefuseWanted` | `false` | `true` / `false` | Causes **all** MCA villagers (not only guards/responders) to withhold quest offers from Wanted players. |
| `[rewards.rewards.compat.compat.crime]` | `pauseWhileJailed` | `true` | `true` / `false` | Pauses quest timers and active progression while a player is jailed under MCA: Crime. |

#### Townstead Compatibility (`[rewards.rewards.compat.compat.compat.townstead]` & `.content`)

| TOML Section | Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- | :--- |
| `[...compat.townstead]` | `enabled` | `true` | `true` / `false` | Master toggle for Townstead bridge (reflective `0.7.x` & typed `0.8.0+` `api.v1`). |
| `[...compat.townstead]` | `contentEnabled` | `true` | `true` / `false` | Enables all bundled Townstead quests, projects, and situations (subject to `.content` sub-toggles below). |
| `[...compat.townstead]` | `reactionsEnabled` | `true` | `true` / `false` | Allows `townstead_reaction` quest rewards to trigger villager Townstead reactions. |
| `[...compat.townstead]` | `recordChronicles` | `true` | `true` / `false` | Records completed milestone quests, projects, and resolved situations into Townstead's village Chronicles. |
| `[...compat.townstead]` | `needRewardsEnabled` | `true` | `true` / `false` | Enables `townstead_needs` rewards that refill villager hunger, rest, social, or warmth/need meters. |
| `[...compat.townstead]` | `professionXpRewardsEnabled` | `true` | `true` / `false` | Enables `townstead_profession_xp` rewards for villagers. |
| `[...compat.townstead]` | `skillRewardsEnabled` | `true` | `true` / `false` | Enables `townstead_skill` / `townstead_player_career_xp` progression rewards. |
| `[...compat.townstead]` | `allowUncappedProfessionXp` | `false` | `true` / `false` | Permits quest rewards to push Townstead profession XP above normal tier soft-caps. |
| `[...compat.townstead]` | `rewardFailureBlocksCompletion` | `false` | `true` / `false` | When `true`, blocks quest turn-in if a Townstead reward cannot apply (when `false`, holds or warns gracefully). |
| `[...compat.townstead]` | `pollIntervalTicks` | `20` | `10` – `1200` | Ticks between Townstead quest/state evaluation passes. |
| `[...compat.townstead]` | `projectPollIntervalTicks` | `20` | `10` – `1200` | Ticks between Townstead project progress polling passes. |
| `[...compat.townstead]` | `maxVillagersPerPass` | `64` | `1` – `256` | Caps how many loaded Townstead villagers are scanned per poll pass to protect server TPS. |
| `[...compat.townstead]` | `maxVillagesPerPass` | `8` | `1` – `64` | Caps how many Townstead villages are evaluated per poll pass. |
| `[...compat.townstead]` | `needCrisisHysteresis` | `10` | `0` – `100` | Buffer margin above/below need crisis thresholds preventing rapid flickering of Townstead crisis situations. |
| `[...compat.townstead]` | `debugBindingLogs` | `false` | `true` / `false` | Logs detailed Townstead adapter/method resolution diagnostics on startup. |
| `[...compat.townstead.content]` | `needsAndSchedules` | `true` | `true` / `false` | Enables bundled Townstead villager-need and daily-schedule quests. |
| `[...compat.townstead.content]` | `professions` | `true` | `true` / `false` | Enables bundled Townstead villager profession & career quests. |
| `[...compat.townstead.content]` | `calendarAndLife` | `true` | `true` / `false` | Enables bundled Townstead seasonal calendar and life-event quests. |
| `[...compat.townstead.content]` | `spiritAndBuildings` | `true` | `true` / `false` | Enables bundled Townstead village spirit & registered-building quests. |
| `[...compat.townstead.content]` | `projects` | `true` | `true` / `false` | Enables the `12` bundled Townstead village projects. |
| `[...compat.townstead.content]` | `situations` | `true` | `true` / `false` | Enables the `14` bundled Townstead emergent situations. |
| `[rewards.rewards.compat.mobcompat]` | `enabled` | `true` | `true` / `false` | Master switch for deep MCA: Mob Compatibility integration (`2.0.1+`). When `false`, disables faction parley/bargain hooks and keeps `mobcompat_character` conditions unmet. |
| `[rewards.rewards.compat.mobcompat]` | `enableBuiltinContent` | `true` | `true` / `false` | Mounts the bundled `mobcompat_quests` pack covering all bridged MCA: Mob Compatibility factions and species. |
| `[rewards.rewards.compat.mobcompat]` | `speciesExclusiveOffers` | `true` | `true` / `false` | Draws exclusively from MobCompat-targeted quests for distinct bridged species and visitors (hostile outlaws are always exclusive). |
| `[rewards.rewards.compat.mobcompat]` | `enableIllagerParley` | `true` | `true` / `false` | Enables survival Illager Parley truces and direct quest contract opening on non-raiding bridged Pillagers and Illagers. |
| `[rewards.rewards.compat.mobcompat]` | `enableWitchBargain` | `true` | `true` / `false` | Enables survival Witch's Bargain truces and direct quest contract opening on non-raiding bridged Witches. |
| `[rewards.rewards.compat.mobcompat]` | `parleyDurationTicks` | `6000` | `600` – `72000` | Duration (ticks) for emerald/reagent bribe truces and attack-shatter cooldowns under Illager Parley and Witch's Bargain (`6000` = 5 min). |
| `[rewards.rewards.compat.mobcompat]` | `enableSurrenderIntegration` | `true` | `true` / `false` | Enables MCA: Mob Compatibility `0.4.0+` Surrender & Redemption objectives, redeemed identity tracking, and mercy outcomes. |
| `[rewards.rewards.compat.mobcompat]` | `nonLethalCountsForElimination` | `true` | `true` / `false` | Satisfies `kill_entity`, `defend_location`, and `defend_villager` via surrender or redemption unless `allow_non_lethal: false` is set. |
| `[rewards.rewards.compat.mobcompat]` | `redeemedVillagerReputationBonus` | `5` | `0` – `50` | Bonus village reputation awarded when completing a quest given by a redeemed former outlaw or containing `redeem_character` (`0` disables). |

### `[narrative]` — Emergent Storytelling, Autonomy & Performance Budgets (`2.0.0`)

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `enableEmergentNarrative` | `true` | `true` / `false` | Master switch for MCA: Quests 2.0.0 emergent world circumstances, event bus, and narrative director. |
| `narrativeCycleIntervalTicks` | `200` | `20` – `24000` | Ticks between staggered narrative director evaluation cycles (`200` = 10s). |
| `maxActiveCircumstancesGlobal` | `128` | `1` – `2048` | Hard cap on simultaneously active world circumstances across all dimensions. |
| `maxActiveCircumstancesPerSettlement` | `6` | `1` – `64` | Maximum active world circumstances per settlement. |
| `maxActiveOpportunitiesPerSettlement` | `8` | `1` – `64` | Maximum active dynamic quest opportunities bound to a single circumstance/settlement. |
| `enableNpcAutonomy` | `true` | `true` / `false` | Allow NPCs to pursue bounded endeavors and occasionally resolve eligible issues without player intervention. |
| `npcAutonomyIntervalTicks` | `600` | `20` – `72000` | Ticks between bounded NPC autonomy passes (`600` = 30s). |
| `maxAutonomyActionsPerCycle` | `6` | `0` – `64` | Maximum NPC autonomy actions executed per pass to bound server tick duration. |
| `enableCircumstanceEscalation` | `true` | `true` / `false` | Allow unresolved circumstances to escalate or shift stage over time according to their rules. |
| `narrativeComplexity` | `3` | `1` – `3` | Maximum emergent narrative complexity tier (`1` = focused, `2` = balanced, `3` = full interconnected arcs). |
| `nonCombatOpportunityWeight` | `1.15` | `0.1` – `10.0` | Relative narrative weighting multiplier for non-combat lifestyle opportunities. |
| `combatOpportunityWeight` | `1.0` | `0.1` – `10.0` | Relative narrative weighting multiplier for combat-oriented opportunities. |
| `maxEventsPerTick` | `32` | `1` – `256` | Maximum narrative events drained from the event bus per server tick. |
| `maxCircumstancesEvaluatedPerCycle` | `16` | `1` – `256` | Maximum active circumstances evaluated per staggered narrative director cycle. |
| `opportunityDensityMultiplier` | `1.0` | `0.1` – `5.0` | Scales emergent opportunity caps per settlement. |
| `enableOffscreenSimulation` | `true` | `true` / `false` | Allow bounded off-screen NPC endeavor progression for unloaded settlements without force-loading chunks. |
| `offscreenTimeMode` | `"elapsed_capped"` | `pause_unloaded`, `elapsed_capped`, `full_realtime` | How abstract off-screen endeavors treat unloaded chunks (`pause_unloaded`, `elapsed_capped`, or `full_realtime`). |
| `allowSharedCompetitiveOpportunities` | `true` | `true` / `false` | Allow shared cooperative and mutually exclusive competitive emergent opportunities in multiplayer. |
| `maxCooperativeParticipants` | `4` | `1` – `16` | Default maximum players allowed to jointly claim a shared cooperative opportunity. |
| `enableProfessionCommissions` | `true` | `true` / `false` | Enforce quality, workmanship, and maker requirements on profession commission objectives when supported mods are installed. |
| `maxWorldHistoryRecords` | `512` | `32` – `4096` | Maximum detailed historical records retained before oldest low-significance records compact into settlement era summaries. |
| `historySignificanceThreshold` | `1` | `1` – `4` | Minimum significance level recorded to persistent world history (`1` = minor, `2` = notable, `3` = major, `4` = epoch). |
| `enforceRewardRealism` | `true` | `true` / `false` | Apply realistic giver wealth bounds and anti-duplication guards to contextual quest rewards. |
| `returnSummaryMinAbsenceDays` | `3` | `1` – `30` | Minimum business days of absence before presenting a concise 3-item Return Summary on join. |
| `pauseCivicSimulationWhenEmpty` | `true` | `true` / `false` | Pauses civic and economic world-clock progression while no players are online on a dedicated server. |
| `enableZeroMenuSpotDelivery` | `true` | `true` / `false` | Allows players to settle open settlement notice orders directly via MCA Gift without accepting a quest beforehand. |
| `enableBuybackArbitrageGuard` | `true` | `true` / `false` | Blocks profitable same-settlement buyback and subsidized resale arbitrage loops on open orders. |
| `enablePerfTelemetry` | `false` | `true` / `false` | Collects opt-in server snapshot, guidance flush, and client journal layout telemetry counters inspectable via `/mcaquests debug perf`. |

---

## Client Config (`config/mcaquests-client.toml`)

### `[client]` — UI, Tracker HUD, Toasts, Sounds & In-World Markers

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `showQuestButtonInMcaMenu` | `true` | `true` / `false` | Shows the **Quests** button in MCA villager interaction screens (`InteractScreen` / `DialogueScreen`). |
| `showTownsteadQuestContext` | `true` | `true` / `false` | Displays Townstead villager status/need context cues inside the villager quest menu. |
| `showQuestToasts` | `true` | `true` / `false` | Displays vanilla-style slide-in toast notifications on quest acceptance, objective completion, and quest completion. |
| `showQuestTrackerHud` | `true` | `true` / `false` | Renders the pinned Quest Tracker overlay on your gameplay HUD. |
| `showQuestTargetDirection` | `true` | `true` / `false` | Shows directional cardinal/relative arrow hints next to tracked Wayfinder targets. |
| `showQuestTargetCoordinates` | `true` | `true` / `false` | Displays approximate or exact coordinates on tracked objectives when guidance reveals them. |
| `showQuestLogDestination` | `true` | `true` / `false` | Displays resolved target destinations in the Quest Log detail pane. |
| `playQuestSounds` | `true` | `true` / `false` | Plays UI chimes on quest accept, objective done, and quest completion. |
| `questTrackerMaxEntries` | `5` | `1` – `15` | Maximum active quests shown simultaneously on the HUD tracker. |
| `questTrackerBackground` | `true` | `true` / `false` | Draws a dark backdrop box behind the HUD quest tracker. |
| `questTrackerStyle` | `PANEL` | `PANEL`, `SHADED` | Visual card style for the HUD quest tracker. |
| `questTrackerOpacity` | `100` | `0` – `100` | HUD quest tracker opacity percentage (`0` = transparent, `100` = solid). |
| `questTrackerAnchor` | `TOP_LEFT` | `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT` | Screen corner used as origin for `questTrackerX` and `questTrackerY`. |
| `questTrackerX` | `4` | `0` – `10000` | Horizontal pixel offset from `questTrackerAnchor`. |
| `questTrackerY` | `4` | `0` – `10000` | Vertical pixel offset from `questTrackerAnchor`. |
| `showQuestMarker` | `true` | `true` / `false` | Enables Wayfinder in-world 3D target diamond markers for tracked quests. |
| `questMarkerMaxDistance` | `256` | `16` – `4096` | Maximum block distance within which in-world Wayfinder markers render. |
| `questMarkerStyle` | `COMPACT` | `COMPACT`, `ICON_ONLY`, `HIGH_VISIBILITY` | Visual presentation of in-world Wayfinder target markers. |
| `questMarkerOcclusion` | `DIM_OUTLINE` | `DIM_OUTLINE`, `HIDDEN`, `FULL` | How markers behave when behind blocks/terrain (`DIM_OUTLINE` dims through walls, `HIDDEN` requires line-of-sight, `FULL` stays bright). |
| `questMarkerEdgeIndicator` | `true` | `true` / `false` | Draws a screen-edge chevron pointing toward tracked markers outside your camera view. |
| `questMarkerLabels` | `NEARBY` | `NEARBY`, `ALWAYS`, `NEVER` | Controls when distance/title text labels render on in-world markers. |
| `questMarkerHighContrast` | `false` | `true` / `false` | Switches Wayfinder markers and edge arrows to a high-contrast palette for visibility. |
| `questMarkerReducedMotion` | `false` | `true` / `false` | Disables bobbing, pulsing, and animated indicator transitions. |
| `showProjectTrackerHud` | `true` | `true` / `false` | Displays pinned/active Village Projects in the HUD tracker. |
| `projectTrackerMaxEntries` | `3` | `1` – `10` | Maximum simultaneous projects displayed on the HUD tracker. |
| `showSituationToast` | `true` | `true` / `false` | Displays a toast notification when an emergent village situation activates nearby. |
| `narrativeNotificationsMode` | `IMPORTANT_ONLY` | `ALL`, `IMPORTANT_ONLY`, `OFF` | Controls client toast notifications for 2.0.0 opportunity claims and narrative choice outcomes. |
| `quietMode` | `false` | `true` / `false` | Mutes non-essential UI sound cues while preserving visual subtitles and high-visibility cues. |
| `handInSoundVolume` | `1.0` | `0.0` – `1.0` | Volume scale for the `hand_in_settled` audio cue. |
| `noticeSoundVolume` | `1.0` | `0.0` – `1.0` | Volume scale for the `notice_amended` audio cue. |
| `gatheringSoundVolume` | `1.0` | `0.0` – `1.0` | Volume scale for the `significant_gathering` audio cue. |
| `highContrastCommitmentBadges` | `false` | `true` / `false` | Uses text-and-border high-contrast commitment badges without relying on color or texture overrides. |
| `showBuildAreaSeconds` | `60` | `0` – `600` | Duration (seconds) the translucent build-zone wireframe stays highlighted after accepting/inspecting a `build_near_location` quest (`0` disables auto-show). |

### `[client.gui]` — CINEMATIC Quest UI Theme & Presentation (`2.0.2+`)

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `guiStyle` | `CINEMATIC` | `CINEMATIC`, `CLASSIC` | Visual theme for MCA: Quests screens: `CINEMATIC` (medieval-fantasy dark umber, gold, and parchment matching MCA: Conversations) or `CLASSIC` (legacy vanilla grey chrome). |
| `guiBackdropOpacity` | `35` | `0` – `100` | World backdrop dimming percentage behind `CINEMATIC` quest screens (`0` = transparent, `100` = nearly opaque). |
| `guiMotionMode` | `FULL` | `FULL`, `REDUCED`, `OFF` | UI transition style for `CINEMATIC` screens (`FULL` smooth fade/settle, `REDUCED` short fade, `OFF` instant; auto-degrades when `questMarkerReducedMotion = true`). |
| `guiShowKeyHints` | `true` | `true` / `false` | Shows the bottom keycap navigation hints strip on `CINEMATIC` quest screens. |
| `guiScaleFactor` | `1.0` | `0.8` – `1.35` | Size multiplier for `CINEMATIC` quest screens relative to the adaptive layout baseline. |
| `guiCinematicToasts` | `true` | `true` / `false` | Styles quest, project, tier, situation, and narrative toasts with the `CINEMATIC` dark-gold plate. |
| `guiCinematicHud` | `true` | `true` / `false` | Styles the active quest tracker HUD, Action Lens, and Build Area banner with `CINEMATIC` plates and colors. |
| `guiReturnToConversation` | `true` | `true` / `false` | Closing a villager's quest menu opened from MCA interaction or MCA: Conversations dialogue returns directly to that conversation. |

### `[client]` — Map Mod Waypoint Toggles & Map Atlases

| Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- |
| `mapWaypoints` | `true` | `true` / `false` | Master toggle for publishing quest waypoints to supported map mods (JourneyMap, Xaero's Map, Map Atlases). |
| `mapWaypointsFollowedOnly` | `false` | `true` / `false` | When `true`, only your single followed/tracked quest publishes map waypoints instead of all active quests. |
| `journeyMapWaypoints` | `true` | `true` / `false` | Enables JourneyMap waypoint synchronization. |
| `xaeroWaypoints` | `true` | `true` / `false` | Enables Xaero's World Map / Minimap waypoint synchronization. |
| `mapAtlasesWaypoints` | `true` | `true` / `false` | Master toggle for Map Atlases integration. |
| `mapAtlasesWorldMap` | `true` | `true` / `false` | Renders quest pins on Map Atlases' full-screen Atlas view. |
| `mapAtlasesMinimap` | `true` | `true` / `false` | Renders quest pins on the Map Atlases HUD minimap. |
| `mapAtlasesInHand` | `true` | `true` / `false` | Renders quest pins directly onto held Map Atlases items in your hand. |
| `mapAtlasesPrimaryEdgeArrow` | `true` | `true` / `false` | Draws a directional edge arrow on Map Atlases toward your primary tracked destination when off-page. |
| `mapAtlasesNavigation` | `true` | `true` / `false` | Shows Wayfinder distance/navigation readout in Map Atlases views. |
| `mapAtlasesPins` | `true` | `true` / `false` | Draws quest category pin icons in Map Atlases overlays. |
| `mapAtlasesCoverage` | `COVERED_MAPS` | `COVERED_MAPS`, `EXPLORED_PIXELS` | Restricts which atlas pins display based on whether the tile exists in the atlas (`COVERED_MAPS`) or only on actually drawn terrain (`EXPLORED_PIXELS`). |
| `mapAtlasesSlicePolicy` | `SHOW_WITH_HEIGHT_HINT` | `SHOW_WITH_HEIGHT_HINT`, `STRICT_SLICE` | How Map Atlases handles targets on a different Y-slice (`STRICT_SLICE` hides pins outside tolerance). |
| `mapAtlasesSliceTolerance` | `8` | `0` – `64` | Vertical block tolerance used when evaluating Y-slice map layers. |
| `mapAtlasesMarkerScale` | `1.0` | `0.5` – `2.0` | Scale multiplier for quest pins inside Map Atlases. |
| `mapAtlasesLabels` | `HOVER_AND_PRIMARY` | `HOVER_AND_PRIMARY`, `HOVER_ONLY`, `NONE` | Label visibility policy for Map Atlases pins. |
| `mapAtlasesWorldMapBudget` | `128` | `8` – `256` | Maximum quest pins rendered per frame on the Map Atlases world screen. |
| `mapAtlasesMinimapBudget` | `32` | `4` – `64` | Maximum quest pins rendered per frame on the Map Atlases minimap. |

### Client Subsections (`[client.tracking]`, `[client.directions]`, `[client.maps]`, `[client.inspection]`, `[client.accessibility]`, `[client.marker.edge]`)

| Section | Key | Default | Valid Range | Description |
| :--- | :--- | :--- | :--- | :--- |
| `[client.tracking]` | `trackerPreset` | `HELPFUL` | `HELPFUL`, `QUIET`, `DETAILED` | Presets balancing HUD compactness, direction lines, and hint verbosity. |
| `[client.tracking]` | `questTrackerScale` | `100` | `50` – `200` | HUD tracker UI scale percentage (`100` = `1.0x`). |
| `[client.tracking]` | `guidanceAutoAdvance` | `true` | `true` / `false` | Automatically advances the HUD/Wayfinder focus to the next step as soon as the current objective finishes. |
| `[client.directions]` | `showVerticalDirections` | `true` | `true` / `false` | Appends `above` / `below` vertical offset hints when targets are above or below you. |
| `[client.directions]` | `questMarkerVerbLabels` | `true` | `true` / `false` | Shows short action verbs (`Talk`, `Deliver`, `Hunt`, `Inspect`) above Wayfinder markers. |
| `[client.maps]` | `mapWaypointsSuggestedSources` | `true` | `true` / `false` | Publishes softer map pins for Wayfinder's suggested nearby target sources (such as remembered POIs or biome hints). |
| `[client.inspection]` | `actionLensMode` | `HOLD` | `HOLD`, `TOGGLE` | Input style for the **Action Lens** keybind (`Inspect Quest Task`, unbound by default): hold while looking or toggle on/off. |
| `[client.inspection]` | `actionLensShowUnrelated` | `true` | `true` / `false` | When using Action Lens on a block/entity that does not match an active quest, shows a brief non-matching hint instead of hiding the lens. |
| `[client.inspection]` | `showQuestItemTooltips` | `true` | `true` / `false` | Appends active quest requirement tags to hovered inventory item tooltips. |
| `[client.inspection]` | `showProgressFeedback` | `true` | `true` / `false` | Shows live HUD action-bar / micro-feedback popups as objectives increment. |
| `[client.inspection]` | `progressFeedbackSeconds` | `4` | `1` – `15` | Display duration (seconds) for progress micro-feedback popups. |
| `[client.inspection]` | `progressFeedbackSound` | `true` | `true` / `false` | Plays subtle tick/chime audio cues when progress feedback updates. |
| `[client.accessibility]` | `narrateGuidance` | `false` | `true` / `false` | Speaks Wayfinder guidance cues and state updates via Minecraft's screen narrator. |
| `[client.marker.edge]` | `mode` | `AUTO` | `AUTO`, `DISABLED`, `OFFSCREEN_ONLY`, `OFFSCREEN_OR_OCCLUDED` | Controls when screen-edge directional chevrons appear around the viewport. |
| `[client.marker.edge]` | `inset` | `18` | `0` – `128` | Screen-edge margin in pixels preventing chevrons from touching viewport corners. |
| `[client.marker.edge]` | `smoothingMs` | `80` | `0` – `500` | Angular smoothing window (ms) preventing jitter when turning quickly. |
| `[client.marker.edge]` | `enterHysteresisPx` | `4` | `0` – `32` | Pixel hysteresis margin when transitioning from on-screen marker to edge indicator. |
| `[client.marker.edge]` | `exitHysteresisPx` | `2` | `0` – `32` | Pixel hysteresis margin when returning from edge indicator back to on-screen marker. |
| `[client.marker.edge]` | `transitionFrames` | `2` | `1` – `10` | Consecutive frames required before switching between on-screen marker and edge indicator. |
| `[client.marker.edge]` | `showDistance` | `true` | `true` / `false` | Displays distance in meters/blocks next to the edge-indicator chevron. |
| `[client.marker.edge]` | `occlusionSampleMs` | `50` | `25` – `1000` | Milliseconds between line-of-sight occlusion raycasts for `DIM_OUTLINE` / `OFFSCREEN_OR_OCCLUDED`. |
