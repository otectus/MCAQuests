# MCA: Quests — Configuration

Two TOML files are generated in your instance's `config/` folder on first run:

- **`mcaquests-common.toml`** — gameplay rules (server-authoritative). On a dedicated server this is the server's copy that matters.
- **`mcaquests-client.toml`** — purely visual / local options.

The configuration system is now NeoForge `ModConfigSpec` (was Forge `ForgeConfigSpec`). File names, all keys, defaults, and ranges are identical to the Minecraft 1.20.1 version — 1.20.1 config files load as-is.

Edit with the game closed (or close the world), then relaunch / rejoin — these are loaded at startup, not via `/reload` (that command only reloads the quest **datapack**, not the config).

> **Automatic migration of legacy layouts (`2.0.5`):** Earlier releases serialized several `mcaquests-common.toml` sections under repeated parent prefixes (`[rewards.*]`, `[rewards.rewards.*]`, `[rewards.rewards.compat.compat.crime]`, and `[rewards.rewards.compat.compat.compat.townstead]`). `MCA: Quests` now writes every section at its clean top-level path shown below and automatically migrates existing legacy files on startup (preserving a copy at `mcaquests-common.toml.bak`) so existing server overrides are kept.

---

## Common (`mcaquests-common.toml`)

### `[quests]`
| Option | Default | What it does |
|---|---|---|
| `enableDefaultQuestPack` | `true` | Load the built-in content this mod ships with. Set `false` to run only your own datapacks' quests, projects, situations, titles, tier ladders and voice pools. That includes the quests and situations in the optional-mod packs it mounts for Ice and Fire, Bountiful and MCA Capitals; their own `enableBuiltinContent` switches only decide whether a pack is mounted at all. A datapack that *overrides* a bundled file keeps its override — what is skipped is decided by which pack won the merge, not by the namespace. Read at every datapack load (server start and `/reload`); while it is off, each loader logs how many built-in definitions it skipped. Quests players already hold from the built-in content stay in their log, paused with a line saying the built-in quests are turned off, and can be abandoned. Before 1.8.0 this switch had no effect on either loader. |
| `maxActiveQuestsPerPlayer` | `10` | Hard cap on a player's simultaneously-active quests. |
| `maxActiveQuestsPerVillager` | `1` | Cap on active quests per individual villager, per player. |
| `offersPerVillager` | `3` | How many quest cards a villager shows at once. The cards scroll, so this is not limited by screen height. |
| `offerRefreshTicks` | `24000` | Ticks a villager keeps the same offers before drawing a fresh set (24000 = 1 MC day). Reopening the menu inside this window shows exactly what it showed before — the same quests, the same numbers, the same dialogue. Counted on the monotonic game clock, so sleeping through a night does not reroll a village. |
| `defaultQuestCooldownTicks` | `24000` | Cooldown applied to quests that don't define their own. A quest with an explicit `cooldown_ticks` always wins. |
| `declineCooldownTicks` | `0` | Ticks a quest stays out of a villager's offers after you decline it. `0` means the refusal lasts until that villager's offers next refresh, which is the gentler reading — turning something down should not lock it away for a week. Declining is never punitive: no hearts, no reputation, no failure is recorded. |
| `declineRefillsSlot` | `true` | Whether declining draws a replacement into that slot straight away. The other offers never change either way; only the card you turned down is replaced. |

### `[turn_in]`
| Option | Default | What it does |
|---|---|---|
| `requireOriginalVillagerForTurnIn` | `true` | What a quest that states no `turn_in.mode` means: `true` hands it back to the villager who gave it, `false` to any MCA villager. A quest that *does* state a mode always wins; this only fills in the blank. |
| `allowTurnInToSameProfessionIfOriginalMissing` | `false` | Let an `ORIGINAL_GIVER` quest be handed to any villager of the giver's trade, but only while the giver is **not present** in the world. A giver standing right there always takes their own quest back, flag or no flag. An unloaded giver cannot be told apart from a dead one — the quest stores no last-known position — so an unloaded giver also permits the fallback. |
| `failQuestIfGiverDies` | `false` | If `true`, a quest fails when its giver dies; otherwise it waits / can be turned in elsewhere per its mode. |
| `enableMcaGiftDelivery` | `true` | Let MCA's own **Gift** action pay a quest delivery: one item per gift, to the villager the quest actually named. A gift no quest asked for keeps MCA's ordinary behaviour untouched — hearts, mood, saturation and every special case. Turn it off to diagnose a compatibility problem; the **Deliver** button in the quest menu is unaffected either way. |
| `legacyInteractDelivery` | `false` | Restore the pre-1.6.5 behaviour where simply right-clicking the recipient handed over a whole delivery payload. **Off by default, deliberately:** that click is also the click that opens a conversation, so a player who meant to talk could lose the goods without ever choosing to hand them over. When on, it uses exactly the same transaction as the **Deliver** button and explains a refusal instead of failing silently — except for a click on the wrong villager or on an already-finished delivery, which stay silent so an ordinary conversation click says nothing. |

### `[rewards]`
| Option | Default | What it does |
|---|---|---|
| `allowCommandRewards` | `false` | Master switch for `mcaquests:command` rewards. **Off by default for safety** — only enable for trusted packs. |
| `allowLootTableRewards` | `true` | Allow `mcaquests:loot_table` rewards. |
| `heartsRewardMultiplier` | `1.0` | **The relationship-pacing lever.** Scales every hearts reward before the clamps below. See [Relationship pacing](#relationship-pacing) for what to set it to. |
| `minHeartsReward` | `0` | Lower clamp on a single hearts reward after scaling. |
| `maxHeartsReward` | `100` | Upper clamp on a single hearts reward after scaling. |
| `currencyRewardMultiplier` | `1.0` | Scales every `mcaquests:currency` reward. Explicit `mcaquests:item` rewards are **not** scaled — only semantic currency is. |
| `xpRewardMultiplier` | `1.0` | Scales every `mcaquests:xp` and `mcaquests:xp_levels` reward. |
| `maxRewardEnchantmentLevel` | `1` | Caps the enchantment **level** any `mcaquests:item` or `mcaquests:item_pool` reward may carry (`0`–`5`; `0` strips enchantments from every reward). This is a level, not enchanting-table power — Sharpness I is `1`. Applied before the card is shown and before the item is granted, so the preview and the payout always agree. |

There is deliberately no item reward multiplier: `currencyRewardMultiplier` above scales only semantic currency, and an explicit `mcaquests:item` or `mcaquests:item_pool` reward is never scaled — it means exactly what it says.

Scaling is applied **before** the amount is displayed, and a randomized currency amount is frozen when the quest is accepted — so the number on the card is always exactly the number you are paid.

### `[rewards.currency]`

*(1.1.0; per-difficulty `CUSTOM` items in 2.0.1)*

The `mcaquests:currency` reward says *"pay the player some money"* and lets the server decide what money is. Switching every currency reward in every installed pack to another mod's coin is config-only; no datapack is rewritten.

| Option | Default | What it does |
|---|---|---|
| `currencyProvider` | `VANILLA` | What currency is paid in: `VANILLA` (emeralds), `NUMISMATICS` (Create: Numismatics coins), `NUMISMATIC_OVERHAUL` (Numismatic Overhaul Reforged / Reforged Again coins), or `CUSTOM`. |
| `numismaticsCurrencyItem` | `numismatics:spur` | Item id used when the provider is `NUMISMATICS`. The spur is the smallest denomination, so small datapack amounts stay meaningful. |
| `numismaticOverhaulCurrencyItem` | `numismaticoverhaul:silver_coin` | Item id used when the provider is `NUMISMATIC_OVERHAUL`. Numismatic Overhaul prices an emerald at 125 bronze, so a silver coin (100 bronze) is about one emerald and the default bands keep their meaning. `bronze_coin` and `gold_coin` also work. |
| `customCurrencyItem` | `minecraft:emerald` | Default item id used when `currencyProvider = CUSTOM`, and inherited by any difficulty tier whose `*CurrencyItem` override is blank. |
| `easyCurrencyItem` | `""` | Optional item id override for `"difficulty": "easy"` when `currencyProvider = CUSTOM`. Trimmed; blank inherits `customCurrencyItem`. |
| `mediumCurrencyItem` | `""` | Optional item id override for `"difficulty": "medium"` (and unclassified quests/rewards) when `currencyProvider = CUSTOM`. Trimmed; blank inherits `customCurrencyItem`. |
| `hardCurrencyItem` | `""` | Optional item id override for `"difficulty": "hard"` when `currencyProvider = CUSTOM`. Trimmed; blank inherits `customCurrencyItem`. |
| `currencyFallback` | `EMERALDS` | What happens when the selected item cannot be resolved (blank `customCurrencyItem`, malformed id, mod not installed, or `minecraft:air`): `EMERALDS` pays emeralds instead, `DISABLE` skips only that currency reward. Each distinct offending key and id is logged **once** per session (cleared on config/datapack reload), not once per turn-in. |
| `easyCurrencyMin` / `easyCurrencyMax` | `1` / `2` | Payout range for a quest or reward with `"difficulty": "easy"`. |
| `mediumCurrencyMin` / `mediumCurrencyMax` | `2` / `4` | Payout range for `"difficulty": "medium"` (and unclassified quests). |
| `hardCurrencyMin` / `hardCurrencyMax` | `4` / `8` | Payout range for `"difficulty": "hard"`. |

**How per-difficulty `CUSTOM` resolution works:**

1. `easyCurrencyItem`, `mediumCurrencyItem`, and `hardCurrencyItem` apply **only** when `currencyProvider = "CUSTOM"`. `VANILLA`, `NUMISMATICS`, and `NUMISMATIC_OVERHAUL` keep their existing behavior unchanged.
2. Each `mcaquests:currency` reward resolves its difficulty independently: the reward's own `"difficulty"` wins, then the parent quest's `"difficulty"`, then `"medium"`.
3. The chosen override is trimmed; missing or blank (`""` / whitespace) values inherit `customCurrencyItem`.
4. Nonblank malformed, missing, or unusable (`minecraft:air`) IDs apply `currencyFallback` **directly** (never falling back from a bad tier override to `customCurrencyItem`). Valid tiers continue paying normally.
5. Both the resolved item ID (or skipped outcome) and the rolled amount are frozen at quest acceptance or project phase distribution and synced to the client, so reopening, reconnecting, reloading, or editing config never rerolls or switches an accepted reward. Legacy saves lacking a frozen item snapshot keep their stored amount and resolve via global `CUSTOM` behavior (`customCurrencyItem`).

**Example — tiered coins by difficulty (Numismatic Overhaul items under `CUSTOM`):**

```toml
[rewards.currency]
currencyProvider = "CUSTOM"
customCurrencyItem = "minecraft:emerald"
currencyFallback = "EMERALDS"

easyCurrencyItem = "numismaticoverhaul:bronze_coin"
easyCurrencyMin = 1
easyCurrencyMax = 2

mediumCurrencyItem = "numismaticoverhaul:silver_coin"
mediumCurrencyMin = 2
mediumCurrencyMax = 4

hardCurrencyItem = "numismaticoverhaul:gold_coin"
hardCurrencyMin = 4
hardCurrencyMax = 8
```

**Example — partial override (hard quests pay gold coins; easy and medium inherit `customCurrencyItem`):**

```toml
[rewards.currency]
currencyProvider = "CUSTOM"
customCurrencyItem = "minecraft:emerald"
currencyFallback = "EMERALDS"

hardCurrencyItem = "numismaticoverhaul:gold_coin"
```

### `[rewards.reputation]`

| Key | Default | Meaning |
|---|---|---|
| `easyQuestReputation` | `2` | Village standing granted for completing an `"difficulty": "easy"` quest that declares no `reputation` block and no `mcaquests:village_reputation` reward. |
| `mediumQuestReputation` | `4` | The same for `"difficulty": "medium"` — and for a quest that declares no difficulty at all, which most do not. |
| `hardQuestReputation` | `7` | The same for `"difficulty": "hard"`. |

**A quest that authors its own outcome always wins**; these only fill in the blank, and they only ever fill in a *reward* — failing or abandoning a quest still costs nothing unless the pack says so.

They exist because the blank was almost always there. Only 10 of the 262 bundled quests carried a `village_reputation` reward and none used the `reputation` block, so 252 of them were worth no standing at all, while seven quests were gated on standing and the ladder put Acquaintance at 25 and Friend at 75. Set all three to `0` for the pre-1.5.0 behaviour.

**Numismatics is never a hard dependency.** The coin is looked up by registry id at runtime; MCA: Quests contains no reference to any Numismatics class and cannot classload one. An uninstalled Numismatics is simply an id that does not resolve, and takes the `currencyFallback` path.

The band defaults reproduce the built-in pack's pre-1.1.0 emerald payouts, so enabling nothing changes nothing.

### Relationship pacing

MCA Reborn's own thresholds (7.6.x defaults) are what quest rewards are pacing you towards:

| Milestone | Hearts |
|---|---|
| Gift a bouquet / begin courting | 10 |
| Considered a friend | 40 |
| Engagement | 50 |
| Greeting threshold | 75 |
| **Marriage** | **100** |

Before 1.1.0 the built-in pack granted up to 35 hearts for a single repeatable quest on a one-day cooldown, so a player could reach marriage with a villager in about **three in-game days** of repeating one trivial errand. Built-in hearts rewards are now banded by difficulty — **4 / 8 / 14** for easy / medium / hard — and hard repeatables carry at least a two-day cooldown, putting marriage at roughly 12–25 in-game days of sustained attention to *one* villager.

To pace it differently, use `heartsRewardMultiplier`: `0.5` roughly doubles the number of quests needed, `2.0` restores something close to the old speed.

### `[matching]`
| Option | Default | What it does |
|---|---|---|
| `professionMatchingMode` | `NORMALIZED` | How a quest's `giver.professions` match a villager: `STRICT` (exact id), `NORMALIZED` (ignores namespace/case), `LOOSE` (alias-aware). |

### `[behavior]`
| Option | Default | What it does |
|---|---|---|
| `followGiverAfterAccept` | `false` | If `true`, the giver follows the player after a quest is accepted (escort-style). **Default `false`: accepting never makes a villager follow you, and an existing auto-follow is cleared.** |
| `leadVillagerSpeed` | `0.6` | Walk-speed multiplier for a villager **leading** the player in a lead-style escort (`escort_entity` with `lead:true`). Lower keeps it near walking pace so the player can stay close and guard it. Range `0.1`–`2.0`. |
| `minEscortJourney` | `24` | How far, in blocks, the subject of an `escort_entity` or `reach_location` objective must **start** from the destination for the quest to be worth doing. A quest whose subject is already inside this distance is **not offered**, and one granted some other way (a quest chain, a command) will not credit arrival until the subject has genuinely travelled. This is what stops *"walk me to my bed"* being offered by a villager standing at their bed and completed instantly for the reward. A datapack can override it per objective with `min_journey`; set `0` here to fall back to the objective's own arrival radius. Range `0`–`512`. |
| `minEscortDistanceFromVillage` | `500` | How far, in blocks measured horizontally, the giver villager must be from the **nearest village** before **any** `escort_entity` quest is offered — the check that stops a villager standing in the middle of town asking to be walked home. A village here means a vanilla or modded village structure in the `#mcaquests:villages` tag, an MCA Reborn village, or an MCA Capitals capital. Finding structure villages happens off the server thread, so while the answer is still pending escort quests are withheld rather than offered. Set `0` to disable the check entirely. Range `0`–`2048`. |
| `villagePoiDetectionRadius` | `64` | Radius, in blocks, of the cheap meeting-point (village bell) check used by `minEscortDistanceFromVillage` above; the effective radius is the smaller of this and the gate distance. The lookup can read point-of-interest data from disk for chunks that are not loaded, so it is capped well below the gate distance to bound that cost; the structure scan covers the rest. Set `0` to skip the bell check. Range `0`–`128`. |
| `extraVillageStructures` | *(empty)* | Extra structure ids, or `#tag` ids, counted as villages by the escort gate above, for village mods that do not join `#minecraft:village`. Entries that do not resolve are ignored. Example: `["somemod:big_town", "#somemod:settlements"]`. |
| `highlightQuestTargets` | `true` | Outline, through walls, the villager the task guidance is on currently wants you to reach — the quest you follow, or under **Auto** the recommended one: the delivery recipient, the escortee, the villager to heal/cure/protect/defend, or (once every objective is done) the villager you hand the quest back to. Sent to the quest owner only; other players never see your outlines. Since 1.9.0 nothing is outlined while your guidance is **Off**, nor for a step whose place the quest's pack withholds or shows only as an area. Through 1.4.3 this outlined a villager for *every* objective of *every* active quest, plus the giver of any quest that named nobody, for the quest's whole lifetime — see `highlightAllActiveQuests`. |
| `highlightAllActiveQuests` | `false` | Restore the pre-1.5.0 behaviour: outline every active quest's target at once instead of only the quest you are following. The giver fallback is **not** restored — outlining somebody because they once gave you a quest carried no information. Since 1.9.0 it keeps the same limits as the default outline: nothing while your guidance is **Off**, nothing for a paused quest, and nobody whose place the pack withholds or shows only as an area. |
| `guidanceSearchIntervalTicks` | `200` | How long before an objective retries a completed world search that found nothing. Pending structure searches are polled without this delay; successful coordinates remain saved on the objective across restarts. The shared structure cache also retains completed misses for 200 ticks. Range `20`–`24000`. |
| `guidanceSearchesPerPass` | `1` | How many synchronous searches one player's guidance pass may run. Since 1.7.0 the built-in biome and block searches no longer count against it — they run on the server-wide queue described below — so it limits only an add-on objective that searches through `LocateCache.resolve`. Other objectives retry next pass. Structure searches use a separate server-wide queue with one outstanding chunk request, at most eight queue steps per tick, and a soft 2 ms processing budget. Range `1`–`8`. |
| `guidanceStructureSearchRadius` | `8` | Maximum random-spread structure search radius in **placement regions**, not chunks. A region spans the structure's configured spacing (27 chunks for a vanilla Nether fortress). The previous vanilla radius of 100 could examine up to 40,401 candidate regions per placement; 8 limits that to 289. Higher values reach farther but request more chunk data over time. Strongholds use their finite ring-position list instead. Range `0`–`100`. |
| `autoTrackNewQuests` | `true` | A quest you have just accepted is the one **recommendations** put forward first. Since 1.9.0 accepting a quest no longer pins it: a player following another task keeps following it, and a player with guidance **Off** stays off. Set `false` to let recommendations rank a new quest with the rest. A **server** setting, because the server decides what to point you at. |
| `guidanceMostExplicitReveal` | `STANDARD` | The most explicit place guidance may give for any quest (1.9.0). `STANDARD` shows the place the mod resolves; `REGION` rounds every place to a 96-block area to search; `WITHHELD` sends no place at all, leaving the instructions and the pack's hints. A quest's own `guidance` block may ask for less than this and never more. Applied on the server before anything is sent, so no client setting can reveal what this withholds. |
| `guidanceRememberWhereabouts` | `true` | Remember where a player's own quest givers were last seen while loaded, and the portals that player has actually walked through (1.9.0). A finished quest whose giver is in an unloaded chunk then says *last seen near…* instead of nothing, and a dimension objective can point at a portal the player has used. Kept in that player's own quest data — at most 64 people and 16 portals — so it belongs to one world. Nothing is searched for or force-loaded. `false` records nothing new. |
| `guidanceWhereaboutsMaxAgeDays` | `20` | How many in-game days a remembered sighting or portal is kept. `0` keeps them until the 64/16 limits push the oldest out. Range `0`–`365`. |
| `guidanceProgressFeedback` | `true` | Tell a player when something they did counted (*"The Fevered Word: 2 / 3 people"*), and keep the short history the journal's detail page shows under **Recent progress** (1.9.0). Earned progress only: what a player is carrying and conditions being held are never announced. |
| `guidanceInspectDistance` | `12` | How far away, in blocks, a villager, creature or block may be for the **Inspect Quest Task** key (the Action Lens) to ask about it (1.9.0). The server checks this itself; the target must also be loaded and in the player's own dimension. Range `4`–`32`. |
| `highlightUsesGlowingEffect` | `false` | Legacy highlighting mode. Applies the vanilla **Glowing status effect** to the villager itself instead of drawing a per-player outline. That effect is world state, so **every player on the server sees it** and it can appear in minimaps and shader outlines — which is why it is no longer the default. Only enable it if you want that behaviour back. |
| `questChatMessages` | `true` | Send a short chat confirmation when a quest is accepted or completed. |

Structure guidance checks nearby candidates over multiple ticks and requests only the chunk's
structure-start data through Minecraft's asynchronous chunk API. It verifies a real structure before
drawing a marker; the result is an approximate nearby destination, not necessarily the exact nearest
result of `/locate`. Nearby searches for the same target share work within a 128-block region and
dimension. The queue holds at most 128 searches/results, expires unpolled work after 200 ticks, and
clears on server shutdown, level unload, and datapack reload. A pending marker does not stop quest
progress. Chunk generation still consumes resources, and the soft tick budget cannot preempt a slow
modded operation.

Biome and block searches run on the same server-wide lifecycle since 1.7.0. A biome search walks
vanilla's `/locate biome` spiral 256 noise samples per step and a block search scans outward from the
player 4,096 positions per step (reading only loaded blocks), each under its own 1 ms-per-tick budget, and both answer with
exactly the position a one-call search would have found. Measured on a real world, a single biome
search used to take 140–170 ms and a block search 10–20 ms inside one player's guidance pass; a pass
now stays under 2 ms once warm. A biome answer is kept like a structure's; a block answer is trusted
only briefly and re-checked every pass, since a crop can be harvested.

### `[debug]`
| Option | Default | What it does |
|---|---|---|
| `strictJsonValidation` | `false` | Reject reloads containing malformed definitions instead of skipping affected resources. Invalid optional quest/project rules are errors; omitted fields keep defaults. |
| `debugLogging` | `false` | Verbose logging for troubleshooting. |
| `situationTrace` | `false` | Log rate-limited `[MCA: Quests][trace]` lines for situations: each village food reading (status, reason, containers read/expected, stored and queued food, storage identity, previous reading, decision), throttle refusals, openings with their instance id and source pack, and every toast packet with its recipient. An unchanged reading logs at most once a minute per village. `/mcaquests situation trace on|off|config` overrides it until restart. Added in 2.0.5. |

### `[projects]`
| Option | Default | What it does |
|---|---|---|
| `enableVillageProjects` | `true` | Master switch for creating and advancing shared village projects — offers, contributions and phase advancement (0.4.0). It does not stop delivery of rewards already owed: a banked FTB-claim reward still pays out on login while this is off, and a pending project-phase reward is held until it is turned back on. |
| `defaultScopeFallbackRadius` | `64` | Block radius used to find or anchor a village when MCA village data is unavailable, and the radius around a project anchor that counts for in-village contributions; a project's own `fallback_radius` overrides it. Clamp `8`–`512`. Since 1.7.0 an anchor project freezes its radius when it starts. |
| `defaultSponsorDeathBehavior` | `PAUSE` | What happens to a project when its last sponsor dies, if it does not say: `FAIL`, `PAUSE`, `TRANSFER` or `TURN_IN_TO_VILLAGE`. |
| `oneSponsorPerProjectPerDay` | `true` | Only one deterministically chosen villager per village offers a given project each day, so it does not flood every eligible villager. |
| `projectOffersPerVillager` | `1` | How many community projects one villager presents at once. Clamp `0`–`5`. |
| `projectContributeMinIntervalTicks` | `5` | Minimum ticks between accepted contributions from one player (anti-spam). Clamp `0`–`200`. |
| `defaultPerPlayerContributionCap` | `0` | Default per-player cap on a single project objective; `0` is unlimited. |
| `allowProjectCommandRewards` | `false` | Allows `command` rewards inside project phases (also needs `allowCommandRewards`). |
| `maxConcurrentProjectsPerScope` | `8` | Cap on simultaneously active project instances sharing one scope identity. Applies to new projects only; one already under way is never hidden by a lowered cap. Clamp `1`–`100`. |

The project tracker's two client keys, `showProjectTrackerHud` and `projectTrackerMaxEntries`, are under
[`[client]`](#client). Datapack fields are in [DATAPACK.md](DATAPACK.md#village-projects).

### `[progression]`
| Option | Default | What it does |
|---|---|---|
| `enableReputationTiers` | `true` | Master switch for reputation tiers, player titles, and the journal screen (0.7.0). When off, the `reputation_tier` condition fails safe, tier-up toasts/titles are not granted, and tier/title ladders are not loaded; raw village reputation still accrues. |

### `[situations]`
| Option | Default | What it does |
|---|---|---|
| `enableSituations` | `true` | Master switch for the Living Village situations system (0.8.0). When off, no situations are detected, opened, or surfaced; existing quests are unaffected. |
| `maxConcurrentSituationsPerVillage` | `2` | Cap on simultaneously-open situations in one village. Excess detections are suppressed (and logged). `0` disables the cap. |
| `situationGlobalCooldownTicks` | `6000` | Minimum ticks between any two situations opening in the same village (anti-spam). |
| `situationDetectionIntervalTicks` | `200` | How often (ticks) villages near players are scanned for tick-driven situations (famine, missing kin, nightfall) and open situations are maintained. Death is detected immediately. |
| `maxSituationOffersPerMenu` | `2` | Cap on how many situation offers a single villager surfaces at once (they compete with static offers via the usual priority/weight shaping). |
| `situationDefaultPriority` | `5` | Default offer-priority tier for situation offers that don't set their own, so the village's needs fill menu slots first. |

### `[compat.validation]`
| Option | Default | What it does |
|---|---|---|
| `logMissingOptionalContent` | `true` | Warn once per reload for each quest that could not be loaded because it names content from a mod that is not installed. Such a quest is quarantined either way — a copy a player already holds is paused rather than lost, and it comes back when the content does. Turn this off on a server that deliberately ships packs for mods it does not run. Suppressed for bundled packs when `enableDefaultQuestPack = false`, and relative load warnings require `debugLogging = true`. |

### `[compat.iceandfire]`
| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch for the optional Ice & Fire integration. When false, every iceandfire capability reports unavailable, so gated quests are never offered and any a player already holds pause rather than break. The registry probe still runs, so `/mcaquests compat iceandfire status` keeps telling the truth about what is installed. |
| `enableBuiltinContent` | `true` | Whether MCA: Quests mounts its own Ice & Fire quest pack. Turn this off to keep the capability probing and the `compat_capability` condition, but author all Ice & Fire content yourself. |

### `[compat.bountiful]`
| Option | Default | What it does |
|---|---|---|
| `mode` | `AUTO` | How far the optional Bountiful integration goes. `AUTO` uses the completion hook when Bountiful's own cash-in method is present with the shape it needs, and falls back to data-only when it is not. `DATA_ONLY` mounts our bounty pools and reads bounty rarity but never observes a cash-in, so bounty-completion quests are not offered. `OFF` makes the integration behave exactly as if Bountiful were not installed. |
| `enableBuiltinContent` | `true` | Whether MCA: Quests mounts its own Bountiful quest pack. Turn this off to keep the capability probing and the `compat_capability` condition, but author all bounty-board content yourself. |
| `enableIceAndFirePools` | `true` | Whether MCA: Quests offers its Ice & Fire bounty pools and decree to Bountiful's loader when both mods are installed. Separate from `enableBuiltinContent` because these become part of what a bounty board generates, which is Bountiful's economy to balance rather than ours. |

### `[compat.capitals]`
| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch for the optional MCA Capitals integration. When false, every Capitals capability reports unavailable, so gated quests are never offered and any a player already holds pause rather than break. The registry probe still runs, so `/mcaquests compat capitals status` keeps telling the truth about what is installed. Role gating is done through `capital_role` conditions in quest JSON, not through config. |
| `enableBuiltinContent` | `true` | Whether MCA: Quests mounts its own MCA Capitals quest pack. Turn this off to keep the capability probing and the `compat_capability` condition, but author all court content yourself. |
| `pollIntervalTicks` | `200` | How often (ticks) the capital situation poller samples thrones and diplomacy. Persistent changes are normally detected within this interval; a vacancy that starts and ends between samples can be missed. The first successful sample establishes the baseline without replaying existing events. Failed samples preserve the baseline. Polled because reading beside Capitals' own succession handler would race. Clamp `20`–`6000`. |

### `[compat.mobcompat]` (`2.0.1`)
| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch for deep MCA: Mob Compatibility integration. When false, the `mcamobcompat` provider reports `DISABLED`, survival Illager Parley / Witch's Bargain hooks no-op, and `mobcompat_character` conditions evaluate unmet. |
| `enableBuiltinContent` | `true` | Whether MCA: Quests mounts its bundled `mobcompat_quests` datapack covering all 14 MCA: Mob Compatibility character families and themed dialogue voice pools. |
| `speciesExclusiveOffers` | `true` | When true, distinct species and traveling visitors (Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, Sea Dwellers, Wandering Traders, Winemakers, Iron's Wizards) draw exclusively from `mobcompat_character`-targeted quests rather than generic human villager quests. Outlaws (Illagers and Witches) are always exclusive. |
| `enableIllagerParley` | `true` | Enables survival **Illager Parley** truces and direct quest contract opening on non-raiding bridged Pillagers and Illagers (Ominous Banner, Bad Omen, MCA: Crime outlaw/wanted status, active Illager quest, `mcaquests:illager_pact`, or sneaking with 4 Emeralds / 1 Emerald Block). |
| `enableWitchBargain` | `true` | Enables survival **Witch's Bargain** truces and direct quest contract opening on non-raiding bridged Witches (holding alchemical reagents, tamed Cat companion nearby, active Witch quest, `mcaquests:witch_accord`, or sneaking with a brewing reagent). |
| `parleyDurationTicks` | `6000` | Duration (ticks) for emerald/reagent bribe truces and attack-shatter cooldowns under Illager Parley and Witch's Bargain (`600`–`72000`; default 5 minutes). |
| `enableSurrenderIntegration` | `true` | Enables integration with MCA: Mob Compatibility `0.4.0+` Surrender & Redemption mechanics (new surrender/redemption objectives, redeemed character roles/voice lines/quests, and identity tracking across actor retirement). |
| `nonLethalCountsForElimination` | `true` | When true, `kill_entity`, `defend_villager`, and `defend_location` objectives treat forcing a surrender or redeeming an eligible foe as non-lethal completion unless the objective explicitly sets `"allow_non_lethal": false`. |
| `redeemedVillagerReputationBonus` | `5` | Additional village reputation granted on completion of quests offered directly by redeemed former outlaws (`0`–`50`). |

### `[compat.ftbquests]`
| Option | Default | What it does |
|---|---|---|
| `enableFtbQuestsIntegration` | `true` | Master switch for the [FTB Quests integration](FTBQUESTS.md) (1.0.0). When off (or FTB Quests isn't installed): `mcaquests:` FTB tasks never progress, `mcaquests:` FTB rewards no-op with a one-time server-log WARN, `ftbq_*` datapack conditions follow their `when_missing` policy, the `mcaquests:ftbq_progress` reward no-ops, and `/mcaquests ftbq *` commands report "disabled". The task/reward **types stay registered** either way — only the behavior is gated. |
| `ftbqStatePollIntervalTicks` | `100` | How often (ticks) the poll-driven FTB tasks re-check MCA: Quests state as a safety net (event pushes are primary). Clamp `20`–`1200`. |
| `ftbqHeartsScanRadius` | `16.0` | Block radius the `mcaquests:hearts` FTB task scans for nearby villagers. Clamp `4.0`–`64.0`. |
| `allowFtbqProgressRewards` | `true` | Gates the MCA-side `mcaquests:ftbq_progress` reward (pushes FTB book progress at turn-in). Scope is limited to quest-book progress, hence default-on; still a server-owner lever. |
| `syncFtbqEditorIds` | `true` | Send MCA: Quests' known ids (quests, chains, tiers, titles, projects, situations) to the client on login/reload, so the FTB editor's id fields can offer a dropdown. Purely an editor convenience — free-text entry always works regardless. |

See [FTBQUESTS.md](FTBQUESTS.md) for the full task/reward/condition reference.

### `[compat.crime]`

Each of these is a no-op without MCA: Crime installed (1.7.1).

| Option | Default | What it does |
|---|---|---|
| `responderRefusesWanted` | `true` | Guards and archers refuse quest business — offers, acceptance and turn-ins — with a player MCA: Crime currently records as **wanted**. The menu shows a refusal card instead of an empty board. Nothing is failed or taken away: quests already held keep running and can be handed in once the warrant is settled. |
| `allGiversRefuseWanted` | `false` | Every giver refuses a wanted player, not only the law. |
| `pauseWhileJailed` | `true` | Freeze every active quest's clock while the player is serving an MCA: Crime jail sentence, the way a quest pauses for a missing optional mod, so a sentence cannot expire a deadline. |

### `[compat.townstead]`
| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch for the [Townstead integration](TOWNSTEAD.md) (1.4.0). When off (or Townstead isn't installed): no Townstead class is loaded and no Townstead state is read, `townstead_*` conditions answer false so the bundled content never becomes eligible, `townstead_*` rewards no-op, and an already-accepted Townstead quest **suspends** rather than failing — it keeps its progress and frozen baselines and resumes if Townstead comes back. Datapack **types stay registered** either way, so a pack always parses. Takes effect on restart. |
| `contentEnabled` | `true` | Offer the quests, projects and situations MCA: Quests ships for Townstead. Turn off to keep the mechanics available to your own datapacks without the built-in content competing for menu slots. **Before 1.4.1 this only hid the situations**, despite the description; it now does what it says. Only affects *bundled* content — a third-party pack's Townstead quests are its author's to switch off, not this option's. |
| `reactionsEnabled` | `true` | Let quest, project and situation transitions play Townstead reactions, and gate the `mcaquests:townstead_reaction` reward. Purely cosmetic: a reaction never affects quest state, and one that fails never blocks a completion. |
| `recordChronicles` | `true` | (1.8.2) Record selected quest, project and situation outcomes in Townstead's Chronicles, the village's own history (Townstead 0.8 and later). Which outcomes are recorded is data-driven (`data/<ns>/mcaquests/townstead_chronicles/`, see `TOWNSTEAD.md`). Narrative only and best effort: each outcome is offered to Townstead once, nothing is retried, and nothing is ever paid from a story. Also stops on its own when a world switches Townstead's `chronicles` system off. |
| `needRewardsEnabled` | `true` | Gates `mcaquests:townstead_needs`. Values are always clamped to Townstead's own range for that need, which differ (hunger `100`, thirst/quenched/energy `20`). |
| `professionXpRewardsEnabled` | `true` | Gates `mcaquests:townstead_profession_xp`. |
| `skillRewardsEnabled` | `true` | Gates `mcaquests:townstead_skill`. |
| `allowUncappedProfessionXp` | `false` | Permit XP rewards that ask to bypass Townstead's daily cap, and skill rewards that ask to skip its prerequisites. Bypassing needs **both** this and the request in the reward JSON, because uncapped XP lets a repeatable quest outrun the progression pacing Townstead deliberately sets — and a datapack alone should not decide that for someone else's server. |
| `rewardFailureBlocksCompletion` | `false` | Refuse a turn-in when a Townstead reward cannot be applied, instead of completing without it. Default off: the player has already done the work, and trapping them with a finished quest they can never hand in is worse than quietly skipping the villager-facing half of the reward. |
| `pollIntervalTicks` | `20` | How often (ticks) Townstead-backed quest objectives re-read villager state, per player. Rides the existing once-per-second objective pass, so `20` is that pass unchanged; raising it trades responsiveness for tick time. Clamp `10`–`1200`. |
| `projectPollIntervalTicks` | `20` | How often (ticks) Townstead-backed project objectives re-read village state. Clamp `10`–`1200`. |
| `maxVillagersPerPass` | `64` | Cap on residents inspected per pass. Larger villages are visited round-robin across passes, so nobody is skipped and no pass is unbounded. Clamp `1`–`256`. |
| `maxVillagesPerPass` | `8` | Cap on villages inspected per situation scan, also round-robin. Clamp `1`–`64`. |
| `needCrisisHysteresis` | `10` | Gap in percentage points between the share of a village that opens a need crisis and the share that closes it. A village sitting exactly on one threshold would otherwise flap the same emergency on and off every scan. Clamp `0`–`100`. |
| `debugBindingLogs` | `false` | Log every binding decision at startup, and add a counters line to `/mcaquests compat townstead status` — reads, cache hits, villages and residents observed, signals fired, capability misses, mutation failures, and average/max scan time. For diagnosing a problem or checking the performance budget, not for normal play. |

### `[compat.townstead.content]`

Per-theme switches for the bundled Townstead content (1.4.1). "Townstead content" is not one thing, and a
server that wants the needs and schedule quests but not the civic-identity ones previously had to take all
of it or none.

All default `true`, and all are **subordinate to `contentEnabled`** above: turning the master off hides
everything regardless, so an owner who wants none of it still only has one switch to find. Changes affect
future offers only — a quest already accepted is never taken away from a player because a server owner
changed their mind about a theme.

| Option | Default | Covers |
|---|---|---|
| `needsAndSchedules` | `true` | Hunger, thirst, energy, collapse, shifts and work routine. Offer groups `townstead_need` and `townstead_schedule`. |
| `professions` | `true` | Profession progression, workplaces and apprenticeships. Offer group `townstead_work`. |
| `calendarAndLife` | `true` | Seasons, the Townstead calendar, coming of age and later life. Offer groups `townstead_life` and `townstead_season`. |
| `spiritAndBuildings` | `true` | Village character, registered buildings and the identity commissions. Offer group `townstead_spirit`. |
| `projects` | `true` | The twelve village projects that read Townstead state. |
| `situations` | `true` | The fourteen situations Townstead state can trigger. |

See [TOWNSTEAD.md](TOWNSTEAD.md) for the full condition/objective/reward reference.

### `[narrative]` — Emergent Narrative & Living World (2.0.0)

| Option | Default | What it does |
|---|---|---|
| `enableEmergentNarrative` | `true` | Master switch for MCA: Quests 2.0.0 persistent world circumstances, event-driven storytelling bus, and narrative director. |
| `narrativeCycleIntervalTicks` | `200` | Ticks between staggered narrative director evaluation cycles (default 200 = 10 seconds). Range `20`–`24000`. |
| `maxActiveCircumstancesGlobal` | `128` | Maximum simultaneously active world circumstances across all dimensions. Range `1`–`2048`. |
| `maxActiveCircumstancesPerSettlement` | `6` | Maximum active world circumstances per settlement. Range `1`–`64`. |
| `maxActiveOpportunitiesPerSettlement` | `8` | Maximum active dynamic opportunities tied to one circumstance/settlement. Range `1`–`64`. |
| `enableNpcAutonomy` | `true` | Allow NPCs to pursue bounded endeavors and occasionally resolve eligible circumstances without player intervention. |
| `npcAutonomyIntervalTicks` | `600` | Ticks between bounded NPC autonomy passes. Range `20`–`72000`. |
| `maxAutonomyActionsPerCycle` | `6` | Maximum NPC autonomy actions executed per pass. Range `0`–`64`. |
| `enableCircumstanceEscalation` | `true` | Allow unresolved circumstances to escalate across stages over time. |
| `narrativeComplexity` | `3` | Maximum emergent narrative complexity tier (`1` = focused, `2` = balanced, `3` = full multi-role arcs). |
| `nonCombatOpportunityWeight` | `1.15` | Relative narrative weight multiplier for non-combat lifestyle opportunities. Range `0.1`–`10.0`. |
| `combatOpportunityWeight` | `1.0` | Relative narrative weight multiplier for combat-oriented opportunities. Range `0.1`–`10.0`. |
| `maxEventsPerTick` | `32` | Maximum narrative events drained from the event bus per server tick. Range `1`–`256`. |
| `maxCircumstancesEvaluatedPerCycle` | `16` | Maximum active circumstances evaluated per staggered narrative director cycle. Range `1`–`256`. |
| `opportunityDensityMultiplier` | `1.0` | Scales emergent opportunity generation density per settlement. Range `0.1`–`5.0`. |
| `enableOffscreenSimulation` | `true` | Allow bounded off-screen NPC endeavor resolution without chunk force-loading. |
| `offscreenTimeMode` | `"elapsed_capped"` | Off-screen time handling for unloaded chunks: `pause_unloaded`, `elapsed_capped`, or `full_realtime`. |
| `allowSharedCompetitiveOpportunities` | `true` | Allow shared cooperative and competing exclusive emergent opportunities in multiplayer. |
| `maxCooperativeParticipants` | `4` | Default maximum participants on shared cooperative emergent opportunities. Range `1`–`16`. |
| `enableProfessionCommissions` | `true` | Enforce item quality, condition, and maker provenance requirements on profession commission objectives when supported crafting mods are installed. |
| `maxWorldHistoryRecords` | `512` | Maximum detailed world history records retained before oldest entries compact into settlement era summaries. Range `32`–`4096`. |
| `historySignificanceThreshold` | `1` | Minimum historical significance level recorded (`1` = minor, `2` = notable, `3` = major, `4` = epoch). Range `1`–`4`. |
| `enforceRewardRealism` | `true` | Apply realistic giver profession payout bounds and anti-duplication guards to quest rewards. |
| `returnSummaryMinAbsenceDays` | `3` | Minimum elapsed business days offline before displaying the calm 3-item Return Summary on login. Range `1`–`30`. |
| `pauseCivicSimulationWhenEmpty` | `true` | Pause settlement civic business-clock advancement and remote regional stepping when zero players are connected. |
| `enableZeroMenuSpotDelivery` | `true` | Allow direct main-hand MCA Gift hand-ins to fulfill matching open town notices without opening a quest acceptance menu first. |
| `enableBuybackArbitrageGuard` | `true` | Enable datapack and settlement resale guards blocking positive buyback/subsidy arbitrage loops in the same town. |
| `enablePerfTelemetry` | `false` | Collect opt-in server snapshot, guidance flush, and journal layout telemetry counters inspectable via `/mcaquests debug perf`. |

---

## Client (`mcaquests-client.toml`)

### `[client]`
These keys live in `config/mcaquests-client.toml`, registered as a NeoForge `CLIENT` config — per-instance like the common file, not per-world. The quest tracker keys below are read fresh every frame the HUD is drawn, so an edit to any of them applies as soon as the file is saved, with no restart and no world reload.

| Option | Default | What it does |
|---|---|---|
| `showQuestButtonInMcaMenu` | `true` | Inject the **Quests** button into MCA's villager interaction menu. |
| `showTownsteadQuestContext` | `true` | Show a short read-only summary under each [Townstead](TOWNSTEAD.md) quest in the log — the villager's trade and tier, the need or schedule the quest is about, the village's spirit (1.4.0). Only what that quest actually reads is shown, and quests that are not about Townstead state show nothing. Server-rendered, so this hides it for you alone and has no effect on quests. |
| `showQuestToasts` | `true` | Toast popup when a quest becomes ready to turn in. |
| `showSituationToast` | `true` | Toast popup when a nearby village opens a situation that needs help (0.8.0). |
| `narrativeNotificationsMode` | `IMPORTANT_ONLY` | How emergent narrative and choice outcome toasts appear on the client (`ALL`, `IMPORTANT_ONLY`, or `OFF`) (2.0.0). |
| `showBuildAreaSeconds` | `60` | How long a project's build area stays outlined after **Show build area** on its card, in seconds (0–600). The outline is the area the server counts placements and kills in, with a HUD line saying whether the block you look at is inside. `0` turns the outline off; the area is still described in chat (1.7.0). |
| `playQuestSounds` | `true` | Play a sound with the ready toast. |
| `showQuestTrackerHud` | `true` | Show the on-screen active-quest tracker. |
| `showQuestTargetDirection` | `true` | Add a line to the tracker saying where a quest is sending you, how far it is and which way to turn ("Nether Fortress — 412 blocks ahead-left"). **Every** active quest that can name a place gets its own line, and each follows the objective that quest is actually on, so it moves to the next step as each one lands. The world marker still stands on only one of them. Needs `showQuestTrackerHud`. |
| `showQuestTargetCoordinates` | `true` | Append the destination's coordinates to that line, and to the quest log's — "Nether Fortress — 412 blocks ahead-left (1024, 68, -330)". Before this the mod could say how far away somewhere was and never where it was, so there was nothing to write down, type into a minimap or send to somebody else. A destination in **another dimension** shows its coordinates too: a bearing across dimensions would be a lie, but a coordinate is exactly what you want written down before you go looking for a portal. |
| `showQuestLogDestination` | `true` | Show each quest's destination in the quest log as well as on the HUD tracker. The log listed objectives and never said where any of them were. Each row gains a button to copy the coordinates, and — where a supported minimap is installed — one to drop a waypoint you keep. |
| `questTrackerMaxEntries` | `5` | Max quests listed in the HUD tracker. Range `1`–`15`. The quest you follow is always shown, even past the limit, with a "+N more" line for the rest (1.7.0). |
| `showProjectTrackerHud` | `true` | Show the community projects you take part in on the HUD tracker. |
| `projectTrackerMaxEntries` | `3` | How many projects the HUD tracker shows at once. Range `1`–`10`. |
| `questTrackerBackground` | `true` | Draw a background behind the tracker at all. |
| `questTrackerStyle` | `PANEL` | Which background the tracker draws when `questTrackerBackground` is on (1.5.0): `PANEL` for the mod's textured, nine-sliced HUD panel, `SHADED` for a soft, borderless translucent wash that fades in from the top. Ignored when `questTrackerBackground` is `false`. Previously, `SHADED` was a flat half-transparent black box that sat inside the same footprint as `PANEL` and read as the same dark slab in most scenes, so switching styles looked like nothing happened. Now `SHADED` is a genuinely lighter gradient. |
| `questTrackerOpacity` | `100` | Opacity of the tracker background, `0` (invisible) to `100` (as drawn); applies to both `PANEL` and `SHADED`. Text, icons and progress bars are never faded. |
| `questTrackerAnchor` | `TOP_LEFT` | Screen corner the tracker anchors to: `TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`. |
| `questTrackerX` | `4` | Horizontal pixel offset from the anchored corner. |
| `questTrackerY` | `4` | Vertical pixel offset from the anchored corner. |

> The anchor + X/Y offset together make any on-screen tracker position reachable. Example: `TOP_RIGHT` with `questTrackerX = 4`, `questTrackerY = 28` tucks it under the top-right corner.

### `[client.tracking]`, `[client.directions]`, `[client.maps]`, `[client.inspection]`, `[client.accessibility]` (1.9.0)

These change what **you** see. None of them can reveal anything the server withholds, and hiding a
surface is not the same as stopping guidance: **Off** is chosen in the quest log (or with the Follow
Next Quest key), not here.

| Option | Default | What it does |
|---|---|---|
| `trackerPreset` | `HELPFUL` | How much the tracker says. `HELPFUL` shows the followed or recommended task in full — what to do, progress in its own unit, where, and one line when something is in the way — and every other task as one line. `QUIET` shows titles and the followed task's action. `DETAILED` shows every task in full, with what comes after and how each number behaves (counted for good, carried now, held, shared). |
| `questTrackerScale` | `100` | Size of the tracker's text as a percentage of normal, independent of the GUI scale, the world marker and the background opacity. Range `50`–`200`. |
| `guidanceAutoAdvance` | `true` | When the task you follow ends, hand guidance back to **Auto** (`true`) or leave it **Off** until you pick again (`false`). The focus is never moved to another task on its own. Sent to the server when you join and when the file changes. |
| `showVerticalDirections` | `true` | Say when a nearby target is well above or below you (*"about 18 blocks below you"*). Only for a height that is a real reading — a loaded person, a bed, a workstation, an authored point — never for a search result's or a last-known position's. |
| `questMarkerVerbLabels` | `true` | Lead the world marker's label with what is done there: *Talk*, *Deliver*, *Build*, *Protect*, *Search*, *Return*. |
| `actionLensMode` | `HOLD` | How the **Inspect Quest Task** key works: `HOLD` shows the Action Lens while held, `TOGGLE` turns it on and off. The key is unbound by default; the journal's detail page has an **Inspect in the world** button that does the same. |
| `actionLensShowUnrelated` | `true` | Say so when what you look at has nothing to do with any of your tasks. Off, the lens stays silent until it has something to tell you. |
| `showQuestItemTooltips` | `true` | Add *Needed for: Bread for the apprentice · 4 remaining* to the tooltip of an item an active quest still needs handed over. Nothing is reserved or moved; at most two quests are named, and the journal lists the rest. |
| `showProgressFeedback` | `true` | Show a short line under the tracker when something you did counted. |
| `progressFeedbackSeconds` | `4` | How long that line stays, in seconds. Range `1`–`15`. |
| `progressFeedbackSound` | `true` | A quiet sound with that line — once per update, never once per item. Also needs `playQuestSounds`. Every sound has a line of text. |
| `narrateGuidance` | `false` | Have the narrator read the followed task's action when it changes, and each line that says something counted. Distance is never narrated. |

| Option | Default | What it does |
|---|---|---|
| `showQuestMarker` | `true` | Draw a marker in the world at the place the quest you are following is currently sending you: a diamond frame with a glyph, visible through walls, fading out as you arrive. Only ever one at a time, for the objective you are actually on. Turn it off for the tracker text alone. |
| `questMarkerMaxDistance` | `256` | How far away the world marker is still drawn, in blocks. Past this only the tracker line names the target. Range `16`–`4096`. |
| `questMarkerStyle` | `COMPACT` | Marker appearance: `COMPACT` (24 px diamond frame, glyph, ring, label), `ICON_ONLY` (glyph and ring only), `HIGH_VISIBILITY` (6-block solid column). |
| `questMarkerOcclusion` | `DIM_OUTLINE` | When behind terrain: `DIM_OUTLINE` (faint outline only), `HIDDEN` (disappear), `FULL` (see through). |
| `questMarkerLabels` | `NEARBY` | When to show marker labels: `NEARBY` (within 48 blocks), `ALWAYS` (always show), `NEVER` (never show). |
| `questMarkerHighContrast` | `false` | Apply extra contrast to marker shapes for improved visibility in bright environments. |
| `questMarkerReducedMotion` | `false` | Disable opacity fades on acquire/clear/retarget for accessibility. |

### `[client.marker.edge]`

The arrow at the edge of the screen that points at a target you are not looking at.

| Option | Default | What it does |
|---|---|---|
| `mode` | `AUTO` | When the edge arrow appears: `AUTO` (follows deprecated `questMarkerEdgeIndicator` for backward compatibility), `DISABLED` (never show it), `OFFSCREEN_ONLY` (when the target is outside the view or behind you), `OFFSCREEN_OR_OCCLUDED` (also when on screen but hidden behind terrain and `questMarkerOcclusion` is `HIDDEN` — costs rate-limited raycasts). |
| `inset` | `18` | How far inside the screen the arrow stays, in GUI pixels. The icon's own half-size is added to this, so the whole arrow is inside the inset rather than its centre. Range `0`–`128`. |
| `smoothingMs` | `80` | Time constant of the arrow's direction filter, in milliseconds; it settles in about three times this. Zero turns smoothing off, as does `questMarkerReducedMotion`. Range `0`–`500`. |
| `enterHysteresisPx` | `4` | How far outside the screen the target must be before the world marker gives way to the arrow, in GUI pixels. Range `0`–`32`. |
| `exitHysteresisPx` | `2` | How far back inside the screen it must come before the arrow gives way to the world marker. Smaller than the entry threshold on purpose: the gap between the two is what stops a target sitting on the frustum boundary flickering between them. Range `0`–`32`. |
| `transitionFrames` | `2` | How many consecutive frames either threshold must hold before the marker changes. Range `1`–`10`. |
| `showDistance` | `true` | Write the distance next to the arrow. It is placed inward from the edge, so the number is never the thing that falls off the screen. |
| `occlusionSampleMs` | `50` | Shortest gap between the terrain raycasts `OFFSCREEN_OR_OCCLUDED` needs, in milliseconds. Ignored entirely in every other mode, which casts none at all. Range `25`–`1000`. |

**Backward compatibility:** `questMarkerEdgeIndicator` is now read only when `mode = AUTO`. The old boolean maps to `OFFSCREEN_ONLY` (true) or `DISABLED` (false); existing configs keep their behaviour, and new configs use `AUTO` which defaults to `OFFSCREEN_ONLY`.

| Option | Default | What it does |
|---|---|---|
| `mapWaypoints` | `true` | Put your quest destinations on **JourneyMap**, **Xaero's Minimap** and **Map Atlases**, where any is installed. One waypoint per quest that has somewhere to send you, created when it resolves, moved as the quest advances, and taken away when it is done. They are not saved into your own waypoint list — they belong to the quest, not to you — so uninstalling this mod leaves nothing behind. A destination in another dimension is put on a map only where that map can show it: JourneyMap and Map Atlases keep each waypoint in its own dimension, while Xaero's third-party waypoints carry none, so on Xaero's only destinations in the dimension you are standing in appear. Guidance **Off** puts nothing on the map. Master switch; overrides `journeyMapWaypoints`, `xaeroWaypoints` and `mapAtlasesWaypoints` below. |
| `mapWaypointsSuggestedSources` | `true` | Also put a task's **suggested sources** and **areas to search** on the map, labelled *Suggested:* and *Search:* (1.9.0). With this off the map carries only the places a task requires. Manual pins are never affected. |
| `journeyMapWaypoints` | `true` | Put quest destinations on **JourneyMap** (if installed). Only matters when `mapWaypoints=true`. |
| `xaeroWaypoints` | `true` | Put quest destinations on **Xaero's Minimap** (if installed). Only matters when `mapWaypoints=true`. |
| `mapAtlasesWaypoints` | `true` | Put quest destinations on **Map Atlases** (if installed), as automatic overlays on its atlas screen, minimap and, where allowed below, a held atlas's own map. Only matters when `mapWaypoints=true`. |
| `mapWaypointsFollowedOnly` | `false` | Restrict those waypoints to the quest you are following, so the map carries one at a time rather than one per quest. The in-world marker shows only one quest at a time; this makes the map match it. |

### `[client]` Living World Audio & Accessibility (`2.0.0`)

| Option | Default | What it does |
|---|---|---|
| `quietMode` | `false` | Mute all three settlement/quest sound cues (`hand_in_settled`, `notice_amended`, `significant_gathering`) and replace them with visual action-bar captions. |
| `handInSoundVolume` | `1.0` | Volume scale for the `hand_in_settled` cue (`0.0`–`1.0`). |
| `noticeSoundVolume` | `1.0` | Volume scale for the `notice_amended` cue (`0.0`–`1.0`). |
| `gatheringSoundVolume` | `1.0` | Volume scale for the `significant_gathering` cue (`0.0`–`1.0`). |
| `highContrastCommitmentBadges` | `false` | Draw high-contrast guaranteed/open commitment labels and colors on settlement notices and opportunity cards. |

### `[client.gui]` CINEMATIC Interface & Accessibility

| Option | Default | What it does |
|---|---|---|
| `guiStyle` | `CINEMATIC` | Visual style for MCA: Quests screens (`CINEMATIC` for the medieval dark-umber, gold, and parchment RPG interface matching MCA: Conversations; `CLASSIC` for the legacy vanilla-grey container panels). |
| `guiBackdropOpacity` | `35` | World backdrop dimming percentage (`0`–`100`) behind CINEMATIC screens so surrounding gameplay remains visible. |
| `guiMotionMode` | `FULL` | Transition animation intensity (`FULL`, `REDUCED`, or `OFF`). Automatically steps down from `FULL` to `REDUCED` when `questMarkerReducedMotion` is enabled. |
| `guiShowKeyHints` | `true` | Display the bottom keycap shortcut bar on CINEMATIC screens. |
| `guiScaleFactor` | `1.0` | Scale multiplier (`0.8`–`1.35`) for CINEMATIC screens on top of Minecraft's GUI scale. |
| `guiCinematicToasts` | `true` | Render quest, project, reputation tier, situation, and narrative toasts using the CINEMATIC dark-gold plate when `guiStyle` is `CINEMATIC`. |
| `guiCinematicHud` | `true` | Render the quest tracker HUD, Action Lens, and Build Area banner using the CINEMATIC theme when `guiStyle` is `CINEMATIC`. |
| `guiReturnToConversation` | `true` | Return smoothly to the open MCA villager / MCA: Conversations interface when closing a villager's quest screen. |

### Map Atlases

`mapAtlasesWorldMap`, `mapAtlasesMinimap`, `mapAtlasesInHand`, `mapAtlasesPrimaryEdgeArrow`,
`mapAtlasesMarkerScale`, `mapAtlasesLabels`, `mapAtlasesWorldMapBudget` and `mapAtlasesMinimapBudget`
only matter when `mapAtlasesWaypoints=true`, since they all shape the automatic overlays that switch
gates. `mapAtlasesCoverage`, `mapAtlasesSlicePolicy` and `mapAtlasesSliceTolerance` are different:
they feed the same placement check the automatic overlays use to decide whether a destination is
drawable, and that same check also decides whether the explicit **Show in atlas** and **Save pin**
actions are offered — so they matter whenever `mapAtlasesWaypoints`, `mapAtlasesNavigation` or
`mapAtlasesPins` is on, not only under `mapAtlasesWaypoints`. `mapAtlasesNavigation` and
`mapAtlasesPins` are themselves independent of `mapAtlasesWaypoints`: they gate the explicit actions,
which work whether or not the automatic overlays are on.

| Option | Default | What it does |
|---|---|---|
| `mapAtlasesWorldMap` | `true` | Draw automatic quest destinations on the atlas fullscreen. |
| `mapAtlasesMinimap` | `true` | Draw them on Map Atlases' native minimap HUD. |
| `mapAtlasesInHand` | `true` | Draw them on the map shown by a held atlas item. |
| `mapAtlasesPrimaryEdgeArrow` | `true` | Show the quest you are following at the minimap's rim when it is covered by the active atlas but off the visible map. |
| `mapAtlasesNavigation` | `true` | Offer the explicit **Show in atlas** action from the quest log and the atlas's own destination list, independently of the automatic overlays above. |
| `mapAtlasesPins` | `true` | Offer the explicit **Save pin** action into Map Atlases' own personal-pin store, independently of the automatic overlays above. |
| `mapAtlasesCoverage` | `COVERED_MAPS` | What counts as "on the map": `COVERED_MAPS` needs only an existing map sheet covering that spot; `EXPLORED_PIXELS` additionally needs that spot to be explored on the map (vanilla maps only — other map types are withheld rather than guessed at). |
| `mapAtlasesSlicePolicy` | `SHOW_WITH_HEIGHT_HINT` | How strict a destination's height must be before it is drawn on a sliced (vertical-layer) map: `SHOW_WITH_HEIGHT_HINT` still draws it with an above/below hint, `STRICT_SLICE` withholds a target outside `mapAtlasesSliceTolerance`. |
| `mapAtlasesSliceTolerance` | `8` | Vertical tolerance in blocks used only by `STRICT_SLICE`. Range `0`–`64`. |
| `mapAtlasesMarkerScale` | `1.0` | Extra scale applied to Map Atlases markers, on top of the atlas's own icon scaling. Range `0.5`–`2.0`. |
| `mapAtlasesLabels` | `HOVER_AND_PRIMARY` | Marker label density: `HOVER_AND_PRIMARY` (hover tooltip plus a short label on the followed quest), `HOVER_ONLY` (tooltip only), or `NONE` (no hover tooltip either). |
| `mapAtlasesWorldMapBudget` | `128` | Maximum quest glyphs drawn on the atlas fullscreen at once; anything past the limit still shows in **Quest destinations**. Range `8`–`256`. |
| `mapAtlasesMinimapBudget` | `32` | Same limit for the minimap and the held atlas. Range `4`–`64`. |

---

See [DATAPACK.md](DATAPACK.md) for authoring quests.
