# Mod Compatibility & Ecosystem Bridges

MCA: Quests is built to sit cleanly beside MCA Reborn and popular village, progression, map, economy, and adventure mods without hard dependencies outside **MCA Reborn** itself. Optional bridges activate automatically when the target mod is installed and cleanly skip their conditional content otherwise.

> [!NOTE]
> Use `/mcaquests compat status` in-game to inspect every detected bridge, active capabilities, and diagnostic messages in one screen.

---

## Required Dependency: MCA Reborn

- **Side**: Required on **both client and server**.
- **Integration mechanism**: Never overrides `VillagerEntity#mobInteract` or swallows sneak-right-clicks. Injects a **Quests** button onto MCA villager interaction screens via Forge/NeoForge Screen events (and Fabric Screen API on Fabric ports), plus optional dialogue/gift hooks.
- **Native features used**:
  - MCA villager profiles, professions, traits, personalities, moods, family/spouse relations, home blocks, and village memberships.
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
- **Institutional Commissions (`1.20.1` Forge) & World State**: On `1.20.1` Forge, integrates with MCA Capitals' institutional commission bridge (`institutional_service_available` condition). On both `1.20.1` Forge and `1.21.1` NeoForge, polls capital leadership state every `pollIntervalTicks` (`200` ticks default).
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

### FTB Quests

When **FTB Quests** is installed (`1.20.1` Forge, `1.21.1` NeoForge, `1.20.1` Fabric `1.3.0`):

- **Bidirectional bridge**:
  - **FTB → MCA: Quests**: Use `ftbq_complete_quest` objectives (supports specific FTB Quest IDs/hex tags) and conditions (`ftbq_quest_completed`, `ftbq_chapter_completed`, `ftbq_task_completed`) so MCA villagers unlock or progress quests alongside your FTB Quests chapter progression.
  - **MCA: Quests → FTB**: Grant `ftbq_progress` rewards inside villager quests to complete/advance FTB Quests tasks or quests directly (controlled by `allowFtbqProgressRewards = true`).
- **Editor & Sync**: Enable `syncFtbqEditorIds = true` and inspect with `/mcaquests ftbq status`, `validate`, and `recheck [player]`. External FTB completion is polled every `ftbqStatePollIntervalTicks` (`100` ticks default).

---

## Sister MCA Ecosystem Mods

| Mod | Platform Support | Capabilities |
| :--- | :--- | :--- |
| **MCA: Reputation** | All (incl. `26.2` Fabric seam) | Adds `mcareputation:has_incident`, `mcareputation:villager_opinion`, and `mcareputation:profile` conditions; `mcareputation:resolve_incident` and `mcareputation:record_incident` rewards; shares village reputation signals. |
| **MCA: Crime** | `1.20.1` Forge, `1.21.1` NeoForge | Adds `crime_status` condition. Guards/responders refuse Wanted players (`responderRefusesWanted = true`), optional full-village refusal (`allGiversRefuseWanted`), and quest timer/progress pausing in jail (`pauseWhileJailed = true`). |
| **MCA: Kingdoms** | `1.20.1` Forge **only** | Adds `mcakingdoms:standing` (legacy alias `ultima_kingdoms:standing`) condition, `mcakingdoms:faction_standing` reward, `KingdomCompatProvider` (`compat_capability` checks), institutional commissions, and `ExternalMapPoint` hooks. **Not available** on `1.21.1` NeoForge or Fabric ports. *(The generic `ExternalContractApi` / `mcaquests:external_reward` contract API with durable completion and delivery receipts and `adoptConsumer` migration support is available on both `1.20.1` Forge and `1.21.1` NeoForge `1.9.2`.)* |
| **MCA: Conversations** | `1.20.1` Forge, `1.21.1` NeoForge | Hooks MCA dialogue routing (`McaDialogueHookProbe` via `/mcaquests debug mca`) and exposes `HintQuestion` / quest context APIs so conversational AI villagers know about active/available quests. |

---

## Map & Economy Mods

### Map Mods (JourneyMap, Xaero's Map, Map Atlases)

MCA: Quests publishes live client waypoints to **JourneyMap**, **Xaero's World Map / Minimap**, and **Map Atlases** (world map, minimap, and held Atlas pages), including vertical slice hints and primary off-page arrows on Map Atlases.
- See [Wayfinder & Maps](WAYFINDER_AND_MAPS.md) for visual marker behavior, slice rules, and client diagnostics (`/mcaquestsclient waypoints status|probe`).
- Note: **Map Atlases** integration is available on `1.20.1` Forge and `1.21.1` NeoForge, and omitted on `26.2` Fabric.

### Economy Mods (Create: Numismatics & Numismatic Overhaul)

Under `[rewards.currency]` in `mcaquests-common.toml`:
- `VANILLA`: Pays `minecraft:emerald`.
- `NUMISMATICS`: Pays `numismatics:spur` (or any configured item via `numismaticsCurrencyItem`) when **Create: Numismatics** is loaded.
- `NUMISMATIC_OVERHAUL`: Pays `numismaticoverhaul:silver_coin` (`1.9.1+` Forge/NeoForge) when **Numismatic Overhaul** is loaded. Since `1.9.2`, `NumismaticPurseBridge` also reads and debits Numismatic Overhaul's player purse (`bronze_coin`, `silver_coin`, `gold_coin`) cleanly alongside inventory stacks during item deliveries and project coin donations.
- `CUSTOM`: Pays `customCurrencyItem`.
- If the chosen mod or item is missing, `currencyFallback` lets you choose between paying `EMERALDS` or disabling currency payouts (`DISABLE`).

### Modpack Gameplay Bridges (`1.9.2` / Runecraft RPG Compatibility)

- **RightClickHarvest & TreeChop**: Reflective listeners in `HarvestAndChopCompat` observe `RightClickHarvest` (`AfterHarvest`) and `TreeChop` (`BeforeFellEvent`) so crop harvests and chopped logs credit `break_block` quest objectives without vanilla `BlockEvent.BreakEvent`.
- **Hardcore Torches, Tide & Modded Villages**: Bundled `#mcaquests:ordinary_torches`, `#mcaquests:harbor_catch`, and `#mcaquests:villages` tags include optional entries for Hardcore Torches, Tide fish, and modpack village structures.
- **Bountiful Mixin Guard**: `BountifulMixinPlugin` supports obfuscated and `$`-suffixed `tryCashIn` Mixin targets while remaining safely `required: false`.

---

## Missing Optional Mods & Multiplayer Sync

- **Graceful absence**: Conditional datapacks (`bountiful_core`, `bountiful_iafce`, `capitals_court`, `iafce_quests`, and Townstead content) only register or offer quests when their required mod is actually loaded. Missing optional mods never crash the server; `/mcaquests validate` lists skipped optional packs clearly once at startup if `logMissingOptionalContent = true`.
- **Client/server state**: All quest progress, delivery ledgers, village projects, situations, reputation, and titles are authoritative on the server and persist in world `SavedData` + player capabilities/attachments. Clients render HUD trackers, Quest Logs, Wayfinder markers, and map overlays from synced packets.
- **No external API key or client setup needed** beyond standard matching mod versions (`1.20.1` Forge and `1.21.1` NeoForge use network protocol `"21"`).
