# Mod Compatibility & Ecosystem Bridges

MCA: Quests is built to sit cleanly beside MCA Reborn and popular village, progression, map, economy, and adventure mods without hard dependencies outside **MCA Reborn** itself. Optional bridges activate automatically when the target mod is installed and cleanly skip their conditional content otherwise.

> [!NOTE]
> Use `/mcaquests compat status` in-game to inspect every detected bridge, active capabilities, and diagnostic messages in one screen.

---

## Required Dependency: MCA Reborn

- **Side**: Required on **both client and server**.
- **Integration mechanism**: Never overrides `VillagerEntity#mobInteract` or swallows sneak-right-clicks. Injects a **Quests** button onto MCA villager interaction screens via Forge/NeoForge Screen events (and Fabric Screen API on Fabric ports), plus optional dialogue/gift hooks.
- **Native features used**:
  - MCA villager profiles, professions, traits, personalities, moods, family/spouse relations, optional genetics gender helper (`McaHandles#genderName` via Genetics or `FamilyTreeNode`), home blocks, and village memberships.
  - Native **MCA Gift** interaction for item deliveries (`enableMcaGiftDelivery = true`).
  - Villager heart adjustments (`hearts`), spouse/family awareness, and safe escort movement (`follow` / `lead`).
  - Tolerant profession matching via `professionMatchingMode` (`STRICT`, `NORMALIZED`, `LOOSE`).

---

## Major Content & Progression Integrations

### Townstead

When **Townstead** (`0.7.x` or `0.8.0+`) is installed:

- **Bundled content unlocked**: `79` quests across villager needs/schedules, professions, calendar/life transitions, and village spirit/buildings, plus `12` Townstead village projects and `14` emergent Townstead situations (`enableDefaultQuestPack` + `compat.townstead.content.*` must be enabled).
- **Adapter layer**: Automatically uses Townstead's typed `api.v1` package on `Townstead 0.8.0+` (both `1.20.1` Forge and `1.21.1` NeoForge, e.g. `0.8.1+1.21.1`), falling back to a hardened reflective adapter on `Townstead 0.7.x`.
- **Custom datapack types unlocked**:
  - **14 Objectives**: `townstead_state`, `townstead_change`, `townstead_profession_progress`, `townstead_building_registered`, `townstead_spirit_progress`, `townstead_healthy_residents`, `townstead_schedule_streak`, `townstead_work_completed`, `townstead_order_configured`, `townstead_stock`, `townstead_need_band`, `townstead_hangout_visit`, `townstead_villager_conversation`, `townstead_player_career`.
  - **6 Project Objectives**: `townstead_building_project`, `townstead_spirit_project`, `townstead_workforce_project`, `townstead_work_project`, `townstead_stock_project`, `townstead_resident_wellbeing_project`.
  - **8 Situation Triggers**: `townstead_need`, `townstead_collapse`, `townstead_profession_tier`, `townstead_spirit`, `townstead_building`, `townstead_calendar_transition`, `townstead_life_transition`, `townstead_schedule_disruption`.
  - **8 Conditions**: `mcaquests:townstead_available`, `townstead_value`, `townstead_building`, `townstead_spirit`, `townstead_skill`, `townstead_profession_track`, `townstead_faction`, `townstead_authority`.
  - **5 Rewards**: `townstead_needs`, `townstead_profession_xp`, `townstead_skill`, `townstead_reaction`, `townstead_player_career_xp`.
- **Chronicles & UI**: Completed quests, projects, and resolved situations can write village Chronicle entries (`recordChronicles`), and villager quest menus show Townstead need/mood context (`showTownsteadQuestContext`).
- **Performance guardrails**: Scans are throttled per pass (`maxVillagersPerPass = 64`, `maxVillagesPerPass = 8`, `pollIntervalTicks = 20`) and use `needCrisisHysteresis = 10` to avoid threshold flapping.
- **Diagnostics**: `/mcaquests compat townstead status`, `probe`, `snapshot`, and `/mcaquests validate` (which checks achievability via `TownsteadAchievabilityReport`).
- **Important limitation**: `townstead_village_storage` is **not** an implemented objective or delivery destination type — do not reference it in datapacks.

### MCA Capitals

When **MCA Capitals** is installed (supported on `1.20.1` Forge and `1.21.1` NeoForge):

- **Bundled conditional pack**: `capitals_court` (`8` court quests + `2` situations covering interregnums and capital warfare), controlled by `compat.capitals.enabled` and `compat.capitals.enableBuiltinContent`.
- **Institutional Commissions (`1.20.1` Forge) & World State**: On `1.20.1` Forge, institutional commissions and their `institutional_service_available` gate connect alongside **MCA Capitals** diplomacy and `CapitalsCompat` polling (every `pollIntervalTicks`, default `200` ticks on both `1.20.1` Forge and `1.21.1` NeoForge).
- **Datapack types**:
  - **5 Conditions**: `capital_present`, `capital_role`, `capital_allegiance`, `capital_relation`, `capital_interregnum`.
  - **3 Rewards**: `capital_title`, `capital_chronicle`, `capital_villager_title`.
  - **2 Situation Triggers**: `capital_interregnum`, `capital_war`.
- **Diagnostics**: `/mcaquests compat capitals status` and `/mcaquests compat capitals probe`.

### Bountiful

When **Bountiful** is installed (`1.20.1` Forge & `1.21.1` NeoForge):

- **How it connects**: Tracks claimed and completed Bountiful bounty contracts via the `bountiful_bounties` quest objective.
- **Bundled conditional packs**:
  - `bountiful_core` (`3` bounty-board discovery and contractor quests).
  - `bountiful_iafce` (loaded when **both** Bountiful and Ice and Fire are installed: `2` bounty pools + the `mcaquests_dragons` decree).
- **Config modes (`[rewards.rewards.compat.bountiful]`)**:
  - `AUTO` (default): Enables runtime Bountiful hooks plus conditional datapack/compat pools.
  - `DATA_ONLY`: Loads bounty pools without registering runtime hook listeners.
  - `OFF`: Disables Bountiful integration completely.
- **Diagnostics**: `/mcaquests compat bountiful status` and `/mcaquests compat bountiful probe`.

### Ice and Fire (Community Edition)

When **Ice and Fire** is installed (`1.20.1` Forge & `1.21.1` NeoForge):

- **Bundled conditional packs**: `iafce_quests` (`8` quests + the `mcaquests:iceandfire_dread` entity tag covering Dread mobs and dragon/mythical hunts). Pairs with `bountiful_iafce` when Bountiful is also present.
- **Config**: Toggle via `[rewards.rewards.compat.iceandfire]` (`enabled`, `enableBuiltinContent`).
- **Diagnostics**: `/mcaquests compat iceandfire status` and `/mcaquests compat iceandfire probe`.

### MCA: Mob Compatibility (`2.0.1` + `0.4.0+` Surrender & Redemption)

When **MCA: Mob Compatibility** (`mcamobcompat`) is installed:

- **All 14 character families supported**: Pillagers (`pillager`), Vindicators/Evokers/Illusioners/modded Illagers (`illager_warrior`, `illager_caster`, `illager_artificer`), Witches (`witch`), Wandering Traders & Vinery Winemakers (`wandering_trader`, `wandering_winemaker`), Iron's Spells Merchant Wizards (`irons_wizard`), Ribbits & Guard Ribbits (`ribbit`, `guard_ribbit`), Kobolds (`kobold`), Dwarves (`dwarf`), Goblins (`goblin`), Sea Dwellers (`sea_dweller`), Guard Villagers (`guard_villager`), Villager Recruits (`recruit`), and Villager Workers (`worker`), with sub-role detection (`MobCompatArchetype`) and species-specific role headers and CINEMATIC badges.
- **Bundled conditional pack (`mobcompat_quests`)**: Ships `76` thematic quests across all 14 families, surrender/non-lethal pacification, rehabilitation/reintegration, redeemed former-outlaw personal quests, and branching kill/spare/redeem storylines (`illager_blood_oath`, `coven_accord`, `song_of_the_marsh`, `mountain_hall_oath`, and the 3-stage `second_chances` rehabilitation arc), plus `4` high-priority faction `VoicePool` files (`greeting`, `cooldown`, `locked`, `no_quests`) including `redeemed` voice lines.
- **Surrender & Redemption (`0.4.0+`, `surrender_api`)**:
  - **New objectives**: `mcaquests:surrender_mob` (disarming/subduing hostiles) and `mcaquests:redeem_character` (restoring surrendered outlaws into village residents). Both track canonical character UUIDs, retired native actor UUIDs, and redemption transaction IDs via `MobCompatObjectiveDedupe` so retaliation resets, unarmed spawns, and kill-after-surrender never double-count.
  - **Non-lethal alternatives & identity continuity**: `kill_entity`, `defend_villager`, and `defend_location` accept non-lethal surrender/redemption resolution when `nonLethalCountsForElimination = true` unless overridden with `"allow_non_lethal": false`. Active quest target UUIDs pointing at a retired native actor automatically remap onto the redeemed villager's canonical UUID.
  - **Redeemed villager integration**: Redeemed villagers transition cleanly into village life (`isActiveOutlaw() == false`, resident roles/badges, bonus completion reputation via `redeemedVillagerReputationBonus`), do not trigger hostile Illager Parley / Witch's Bargain interceptors, and offer unique quests via `redeemed` / `redeemed_by_player` filters.
  - **Branching outcomes**: Multi-path quest graphs (`OBJECTIVE_COMPLETE` transitions + `PLAYER_CHOICE` decisions + node-specific `outcome_rewards` and `complete_dialogue_key` dialogue) unlock divergent consequences and follow-up quests depending on whether targets are slain, spared, or redeemed.
- **Survival Illager Parley & Witch's Bargain**:
  - **Illager Parley** (`enableIllagerParley`): Non-raiding, non-surrendered Pillagers and Illagers hold fire and open quest contracts when approached while wearing/holding an Ominous Banner, carrying Bad Omen, holding MCA: Crime outlaw/wanted status, holding an active Illager quest, holding `mcaquests:illager_pact`, or sneak-offering 4 Emeralds (or 1 Emerald Block). Attacking shatters truces and bars diplomacy for `parleyDurationTicks`.
  - **Witch's Bargain** (`enableWitchBargain`): Non-raiding, non-surrendered Witches hold fire and negotiate when holding brewing reagents, accompanied by a tamed Cat within 12 blocks, holding an active Witch quest, holding `mcaquests:witch_accord`, or sneak-offering a brewing reagent.
  - **Offer & World Isolation**: Distinct species and active outlaws receive exclusive MobCompat-targeted quests (`speciesExclusiveOffers`), active outlaws suppress default village reputation/project sponsorships/situations/MCA follow forcing, and outlaws + Goblins remain open to wanted players under MCA: Crime.
- **Datapack & Diagnostics**: Adds `mcaquests:mobcompat_character` (`adapters`, `archetypes`, `actor_types`, `sub_roles`, `standings`, `present`, `redeemed`, `surrender_stages`, `redeemed_by_player`), `surrender_api` / `surrender_events` capabilities, and `/mcaquests compat mobcompat status|probe|inspect`.

### FTB Quests

When **FTB Quests** is installed (`1.20.1` Forge `2001.4.22`, `1.21.1` NeoForge `2101.1.37+` / `2101.1.41`, `1.20.1` Fabric `1.3.0`):

- **Bidirectional bridge**:
  - **FTB → MCA: Quests**: Use `ftbq_complete_quest` objectives (supports specific FTB Quest IDs/hex tags) and conditions (`ftbq_quest_completed`, `ftbq_chapter_completed`, `ftbq_task_completed`) so MCA villagers unlock or progress quests alongside your FTB Quests chapter progression.
  - **MCA: Quests → FTB**: Grant `ftbq_progress` rewards inside villager quests to complete/advance FTB Quests tasks or quests directly (controlled by `allowFtbqProgressRewards = true`).
- **Editor & Sync**: Enable `syncFtbqEditorIds = true` and inspect with `/mcaquests ftbq status`, `validate`, and `recheck [player]`. External FTB completion is polled every `ftbqStatePollIntervalTicks` (`100` ticks default).

---

## Sister MCA Ecosystem Mods

| Mod | Platform Support | Capabilities |
| :--- | :--- | :--- |
| **MCA: Reputation** | All (incl. `26.2` Fabric seam; verified `0.6.6+`) | Adds `mcareputation:has_incident`, `mcareputation:villager_opinion`, and `mcareputation:profile` conditions; `mcareputation:resolve_incident` and `mcareputation:record_incident` rewards; shares village reputation signals and incident narrative hooks. |
| **MCA: Crime** | `1.20.1` Forge, `1.21.1` NeoForge (verified `0.9.7+`) | Adds `crime_status` condition. Guards/responders refuse Wanted players (`responderRefusesWanted = true`), optional full-village refusal (`allGiversRefuseWanted`), quest timer/progress pausing in jail (`pauseWhileJailed = true`), and crime/arrest/bounty narrative events. |
| **MCA: Kingdoms** | Built-in bridge: `1.20.1` Forge **only** | Adds `mcakingdoms:standing` (legacy alias `ultima_kingdoms:standing`) condition, `mcakingdoms:faction_standing` reward, `KingdomCompatProvider` (`compat_capability` checks), institutional commissions, `KingdomNarrativeBridge`, and `ExternalMapPoint` hooks. The built-in Kingdoms bridge is **not available** on `1.21.1` NeoForge or Fabric ports. *(The generic `ExternalContractApi`, `GuildOrganizationProvider` SPI, and `mcaquests:external_reward` contract API with durable completion/delivery receipts and `adoptConsumer` migration support are available on both `1.20.1` Forge and `1.21.1` NeoForge.)* |
| **MCA: Conversations** | `1.20.1` Forge, `1.21.1` NeoForge (`2.0.0`) | Hooks MCA dialogue routing (`McaDialogueHookProbe` via `/mcaquests debug mca`) and exposes `HintQuestion`, `QuestDialogueHooks`, and `NarrativeApi.notifyConversationTopic` so conversational villagers know about active/available quests. |

---

## Map & Economy Mods

### Map Mods (JourneyMap, Xaero's Map, Map Atlases)

MCA: Quests publishes live client waypoints to **JourneyMap**, **Xaero's World Map / Minimap**, and **Map Atlases** (`1.20-6.0.20` on Forge `1.20.1`; `1.21-6.7.3` & `1.21-7.0.1` with Moonlight `3.9.6` on NeoForge `1.21.1`), including world map, minimap, held Atlas pages, vertical slice hints, and primary off-page rim arrows.
- See [Wayfinder & Maps](WAYFINDER_AND_MAPS.md) for visual marker behavior, slice rules, and client diagnostics (`/mcaquestsclient waypoints status|probe`).
- Note: **Map Atlases** integration is available on `1.20.1` Forge and `1.21.1` NeoForge, and omitted on `26.2` Fabric.

### Economy Mods (Create: Numismatics & Numismatic Overhaul)

Under `[rewards.currency]` in `mcaquests-common.toml`:
- `VANILLA`: Pays `minecraft:emerald`.
- `NUMISMATICS`: Pays `numismatics:spur` (or any configured item via `numismaticsCurrencyItem`) when **Create: Numismatics** is loaded.
- `NUMISMATIC_OVERHAUL`: Pays `numismaticoverhaul:silver_coin` (verified on `4.0.0` / `2.0.1` on `1.21.1` and `1.9.1+` on `1.20.1`) when **Numismatic Overhaul** is loaded. `NumismaticPurseBridge` also reads and debits Numismatic Overhaul's player purse (`bronze_coin`, `silver_coin`, `gold_coin`) cleanly alongside inventory stacks during item deliveries and project coin donations.
- `CUSTOM`: Pays `customCurrencyItem`, with optional per-difficulty overrides via `easyCurrencyItem`, `mediumCurrencyItem`, and `hardCurrencyItem` (blank tiers inherit `customCurrencyItem`).
- If the chosen mod or item is missing, `currencyFallback` lets you choose between paying `EMERALDS` or disabling currency payouts (`DISABLE`).

### Runecraft RPG Ecosystem & Future `contract_only` SPIs (`2.0.0`)

Every companion adapter below uses `ReflectiveEvents` (dotted-name reflection or `IntegrationContracts` SPI lookup with zero compile-time hard linkage, verified by `NoNewCompatStaticLinkTest`). Unbuilt future companion mods register honest `contract_only` capabilities and remain `ABSENT` unless installed or fulfilled via an external provider:

| Mod / Adapter ID | Status When Installed | Capabilities & Authoritative Boundaries |
| :--- | :--- | :--- |
| **Townstead** (`townstead`) | **Live Bridge** | Typed `api.v1` + `0.7.x` reflective bridge, Chronicles publishing (`WorldChronicleProvider`), Roots identity, needs/buildings -> narrative event hooks. |
| **MCA: Kingdoms** (`mcakingdoms`) | **Live Bridge** *(Built-in bridge: Forge `1.20.1` only)* | On `1.20.1` Forge: `KingdomNarrativeBridge` polls war/peace/shortage/population signals safely, connects `GuildOrganizationProvider` via `OrganizationApi`, and runs realm contracts via `ExternalContractApi`. On `1.21.1` NeoForge, the built-in Kingdoms bridge is absent (`GuildOrganizationProvider` SPI and `ExternalContractApi` remain available). |
| **MCA: Reputation** (`mcareputation`) | **Live Bridge** (`0.6.6+`) | Delegates canonical village reputation & connects incident changes into emergent narrative events. |
| **MCA: Crime** (`mcacrime`) | **Live Bridge** (`0.9.7+`) | Enforces wanted/custody gates and bridges crime/arrest/bounty events onto `NarrativeEventBus` while Crime remains authoritative over legal state. |
| **MCA: Conversations** | **Live Bridge** (`2.0.0`) | Hooks `QuestDialogueHooks` and `NarrativeApi.notifyConversationTopic(player, npcUuid, topicKey)` for voiced narrative dialogue. |
| **MCA Mob Compat** (`mcamobcompat`) | **Live Bridge** (`2.0.1`) | `MobCompatBridge` binds `MobCompatibilityAPI` reflectively (`character_api`, `actor_api`, `vanilla_outlaws`, `species.*`), drives `mcaquests:mobcompat_character`, mounts `mobcompat_quests` (`56` quests + `4` VoicePools), and powers survival Illager Parley & Witch's Bargain without overriding MCA's proxy lifecycle. |
| **Runic Skills** (`runicskills`) | **Live Bridge** | `RunicSkillsCompat` reads player skill levels (`mining`, `smithing`, `farming`, `combat`, etc.) via `ProfessionSkillProvider`, powers `SkillCheckSpec`, `negotiate_agreement`, and `skill_training`, and inspects smith/toolmaker NBT / `custom_data` quality. |
| **Runic Classes** (`runicclasses`) | **Live Bridge** | `RunicClassesCompat` exposes active class via `ProfessionSkillProvider#getActiveClass` for discovery/mentorship weighting without locking out other lifestyles. |
| **Runic Races & Roots** (`runic_races`) | **Live Bridge** | `RunicRacesCompat` implements `CulturalIdentityProvider` for contextual storytelling while preserving individual NPC personalities. |
| **Runic Gods** (`runic_gods`) | **Live Bridge** | `RunicGodsCompat` integrates divine allegiance and `mcaquests:divine_favor` rewards via `ReligionFavorProvider`. |
| **RPG Lore / Lorecraft** (`rpg_lore`) | **Live Bridge** (`rpg_lore`) / `contract_only` (`lorecraft`) | `RpgLoreCompat` reads `lore_id`/`lore_category` item tags / `custom_data` cleanly; standalone `Lorecraft` binds via `ItemQualityAdapter`. |
| **Immersive Crafting Series** (`immersive_crafting`) | **Live Bridge** | `ImmersiveCraftingCompat` wires reflective crafting event bridges for **all 6 mods** (`immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_enchanting`, `immersive_brewing`, `immersive_wool`); `ItemQualityRegistry` inspects quality/workmanship/maker NBT & `1.21.1` data components across `immersive_smithing`, `immersive_tanning`, `immersive_jewelry`, `immersive_brewing`, and `immersive_wool` (plus checks specialization presence for `immersive_enchantment` / `immersive_enchanting`), falling back gracefully to vanilla condition/enchantment checks. |
| **MCA: Activities** (`mca_activities`) | **`contract_only` SPI** | Defined in `SocialActivityProvider` (`IntegrationContracts#registerSocialActivityProvider`). Reports `ABSENT` honestly until an Activities add-on registers. |
| **MCA: Commerce** (`mca_commerce`) | **`contract_only` SPI** | Defined in `CommerceContractProvider` + `EconomyAccountingProvider`. Reports `ABSENT` honestly until Commerce registers. |
| **MCA: Guilds** (`mca_guilds`) | **`contract_only` SPI** | Defined in `GuildOrganizationProvider` (live via Kingdoms `OrganizationApi` on `1.20.1` Forge; `ABSENT` unless another Guilds provider registers). |
| **MCA: Traditions** (`mca_traditions`) | **`contract_only` SPI** | Defined in `CulturalTraditionProvider`. Reports `ABSENT` honestly until Traditions registers. |
| **Immersive Apotheosis & Immersive Spellcraft** (`immersive_apotheosis`, `immersive_spellcraft`) | **`contract_only` SPIs** | Registered in `FutureIntegrationContracts`: report present when loaded for specialization checks, while quest/completion events remain `contract_only` until those companion event contracts are supplied. |
| **Runic Roots / Runic Chronicles / Runecraft Core** | **`contract_only` SPIs** | Defined in `CulturalIdentityProvider`, `WorldChronicleProvider`, and `PackRulesProvider` (`FutureIntegrationContracts`); report `ABSENT` when absent. |

### Modpack Gameplay Bridges (`1.9.2` / `2.0.0` Runecraft RPG Compatibility)

- **RightClickHarvest & TreeChop**: Reflective listeners in `HarvestAndChopCompat` observe `RightClickHarvest` (`AfterHarvest`) and `TreeChop` (`BeforeFellEvent`) so crop harvests and chopped logs credit `break_block` quest objectives without vanilla `BlockEvent.BreakEvent`.
- **Hardcore Torches, Tide & Modded Villages**: Bundled `#mcaquests:ordinary_torches`, `#mcaquests:harbor_catch`, and `#mcaquests:villages` tags include optional entries for Hardcore Torches, Tide fish, and modpack village structures.
- **Bountiful Mixin Guard**: `BountifulMixinPlugin` supports obfuscated and `$`-suffixed `tryCashIn` Mixin targets while remaining safely `required: false`.

---

## Missing Optional Mods & Multiplayer Sync

- **Graceful absence**: Conditional datapacks (`bountiful_core`, `bountiful_iafce`, `capitals_court`, `iafce_quests`, and Townstead content) only register or offer quests when their required mod is actually loaded. Missing optional mods never crash the server; `/mcaquests validate` lists skipped optional packs clearly once at startup if `logMissingOptionalContent = true`.
- **Client/server state**: All quest progress, delivery ledgers, village projects, situations, reputation, and titles are authoritative on the server and persist in world `SavedData` + player capabilities/attachments. Clients render HUD trackers, Quest Logs, Wayfinder markers, and map overlays from synced packets.
- **No external API key or client setup needed** beyond standard matching mod versions (`1.20.1` Forge `2.0.0` and `1.21.1` NeoForge `2.0.0` both use network protocol `"22"`).
