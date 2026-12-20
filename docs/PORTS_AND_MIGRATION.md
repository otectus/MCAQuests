# Supported Ports & Cross-Version Migration

MCA: Quests maintains active ports across multiple Minecraft versions and mod loaders. **1.20.1 Forge (`2.0.3`)** and **1.21.1 NeoForge (`2.0.3`)** both carry the full `2.0.3` Wayfinder + Emergent Narrative codebase (emergent circumstances, Narrative Director, dynamic opportunities, branching quest DAGs, non-combat lifestyles, Notice Board & living economy, World Chronicle history, and Runecraft RPG ecosystem bridges), while the **Fabric** ports are maintained at earlier feature baselines tailored to each loader's mod ecosystem.

---

## Version & Loader Comparison Matrix

| Feature / Property | `1.20.1` Forge (`2.0.3`) | `1.21.1` NeoForge (`2.0.3`) | `1.20.1` Fabric (`1.3.0`) | `26.2` Fabric (`1.6.4`) |
| :--- | :--- | :--- | :--- | :--- |
| **Mod Version / Protocol** | **`2.0.3`** (Protocol `"25"`, Schema `v3`) | **`2.0.3`** (Protocol `"25"`, Schema `v3`) | `1.3.0` (Protocol `9`) | `1.6.4` (Protocol `17`) |
| **Java / Datapack Format** | Java `17`, `pack_format: 15` | Java `21`, `pack_format: 48` (datapack) / `34` (resource pack) | Java `17`, `pack_format: 15` | Java `25`, `pack_format: 107` (`[107, 1]`) |
| **Required Dependencies** | MCA Reborn (`mca` `7.6.x`/`7.7.x`), Forge `47.4.10+` | MCA Reborn (`mca` `[7.7, 8)`, verified `7.8.2`), NeoForge `21.1.268` | MCA Reborn `7.7.1-alpha.2` (`<7.8.0`), Architectury `9.2+`, Fabric API | MCA Reborn `>=8.1.11`, Forge Config API Port `26.2.1+`, Fabric API |
| **Emergent Narrative (`2.0.3`)** | Full (`24` circumstances, `16` professions, `24` archetypes, `6` dialogues, DAGs, 4-tab UI, Notice Board, 16 SPIs) | Full (`24` circumstances, `16` professions, `24` archetypes, `6` dialogues, DAGs, 4-tab UI, Notice Board, 16 SPIs) | Not included | Not included |
| **Bundled Quests / Projects / Situations** | `283` files under `quests/` (`276` quest JSONs + `7` templates), `22` projects, `25` situations, `9` titles + emergent sets | Same `2.0.3` content | Core quest suite, projects, situations, reputation, titles | `189` quests, `10` projects, `11` situations (pre-Wayfinder `1.6.x`) |
| **Wayfinder (`1.9.0`) & Action Lens (Unbound)** | Full | Full | Not included | Not included |
| **Persistent Item-Delivery Ledger** | Full (MCA Gift hook) | Full (MCA Gift hook) | Earlier turn-in flow | Included (`1.6.x` port) |
| **Map Integrations** | JourneyMap, Xaero, Map Atlases (`1.20-6.0.20`) | JourneyMap, Xaero, Map Atlases (`1.21-6.7.3` & `1.21-7.0.1` + Moonlight `3.9.6`) | Not included | JourneyMap, Xaero *(no Map Atlases)* |
| **Townstead Integration** | `0.7.x` reflective + `0.8.x` typed `api.v1` | `0.7.x` reflective + `0.8.x` typed `api.v1` | Not included | Stripped |
| **MCA Capitals / Bountiful / Ice & Fire / MCA: Crime** | Full | Full (`Crime 0.9.7+`, `Reputation 0.6.6+`) | Not included | Stripped |
| **FTB Quests Integration** | Full (`2001.4.22`) | Full (`2101.1.37+`) | Full | Stripped |
| **MCA: Kingdoms & Runecraft Bridges** | Full (built-in `mcakingdoms` bridge + `mcamobcompat`, `runicskills`, `runicclasses`, `runic_races`, `runic_gods`, `rpg_lore`, `immersive_*`, `contract_only` SPIs) | Full (built-in `mcakingdoms` bridge + `mcamobcompat`, `runicskills`, `runicclasses`, `runic_races`, `runic_gods`, `rpg_lore`, `immersive_*`, `contract_only` SPIs) | Not included | Stripped |
| **Currency Providers** | Vanilla, Numismatics, **Numismatic Overhaul**, Custom | Vanilla, Numismatics, **Numismatic Overhaul** (`4.0.0`/`2.0.1`), Custom | Vanilla, Numismatics, Custom *(bundled NightConfig)* | Vanilla, Numismatics, Custom *(no `NUMISMATIC_OVERHAUL`)* |
| **Client Commands (`/mcaquestsclient`)** | `waypoints [status\|probe]`, `debug marker` | `waypoints [status\|probe]`, `debug marker` | Not included | `waypoints [status\|probe]`, `debug marker` |
| **Server Commands (`/mcaquests`)** | Full command suite | Full command suite | Core (`list`, `validate`, `reload`, `export-schema`, `debug villager\|quest`, `project list\|info\|validate\|reset\|advance\|debug`, `situation`, `reputation`, `title`, `ftbq`) | Core + `debug mca\|guidance\|waypoints\|anchor\|offers`, `compat status`, `project instances\|instance` *(no `ftbq` or mod-specific `compat`)* |

---

## Detailed Port Notes

### `1.21.1` NeoForge (`2.0.3`)

- **Feature parity**: Matches `1.20.1` Forge `2.0.3` across emergent circumstances, Narrative Director, branching DAGs, dynamic opportunities, NPC autonomy/motivations, 4-tab UI, Notice Board & living economy, Runecraft RPG & Immersive Crafting bridges (`custom_data` & data components), Wayfinder 3D/edge markers, Action Lens, Map Atlases (`1.21-6.7.3` & `1.21-7.0.1` with Moonlight `3.9.6`), JourneyMap, Xaero, Bountiful, Ice and Fire, MCA Capitals, FTB Quests (`2101.1.37+`), MCA: Reputation (`0.7.2`), MCA: Crime (`1.0.1`), RightClickHarvest, TreeChop, Numismatic Overhaul (`4.0.0` / `2.0.1`), `ExternalContractApi`, villager profession-change reconciliation, and 4 locales (`en_us`, `es_es`, `pt_br`, `zh_cn`).
- **Built-in MCA: Kingdoms bridge**: Both `1.20.1` Forge and `1.21.1` NeoForge ship the built-in `mcakingdoms:*` conditions/rewards, `institutional_service_available`, institutional commissions, `KingdomNarrativeBridge`, `ExternalMapPoint`, `ExternalContractApi`, and `GuildOrganizationProvider` SPI.
- **Townstead adapter**: Supports both Townstead `0.7.x` reflective bindings (`0.7.7+1.21.1`) and Townstead `0.8.x` typed `api.v1` (`0.8.1+1.21.1`) automatically.
- **Datapack format & tag paths**: `1.21.1` datapacks use `"pack_format": 48` (resource packs use `34`), and vanilla `1.21` moved item, block, and entity type tags to singular directories (`tags/item/`, `tags/block/`, `tags/entity_type/`). Custom `1.20.1` datapacks must update `pack_format` and rename those three folders when updating to `1.21.1`.

### `1.20.1` Fabric (`1.3.0`)

- **Strict dependency versions**: Built against **MCA Reborn `7.7.1-alpha.2`** (`>=7.7.1-alpha.2 <7.8.0`) and **Architectury `>=9.2.0 <10.0.0`**; NightConfig is bundled via jar-in-jar.
- **Scope**: Represents the earlier `1.3.0` core release (plus FTB Quests and Create: Numismatics support). It does **not** include the Wayfinder system, Action Lens, delivery ledger, Townstead, Capitals, Bountiful, Ice and Fire, or map mod waypoint sync.

### `26.2` Fabric (`1.6.4`)

- **Requirements**: Needs **MCA Reborn `>=8.1.11`**, **Forge Config API Port `26.2.1+`**, and **Java 25**.
- **Scope**: Ported from the pre-Wayfinder `1.6.x` codebase (`189` core quests, `10` projects, `11` situations) with JourneyMap and Xaero waypoint support plus an MCA: Reputation seam.
- **Stripped optional bridges**: FTB Quests, Bountiful, Map Atlases, Ice and Fire, Townstead, MCA Capitals, MCA: Kingdoms, Wayfinder `1.9.0`, and `NUMISMATIC_OVERHAUL` are not present.
- **Config differences**: Uses flatter TOML headers (`[rewards.situations]` instead of `[rewards.rewards.situations]`, adding `maxVillagesPerPass = 8` `[1..256]`) and omits `mapAtlases*`, `showTownsteadQuestContext`, and removed `[compat.*]` subsections.
- **Save layout**: Stores world data in `<world>/data/mcaquests/{dead_givers,pending_hearts,situations,projects}.dat` and player data via Fabric Data Attachments (`mcaquests:player_quests`).

---

## World Upgrades & Loader Migration

### Upgrading Within `1.20.1` Forge or `1.21.1` NeoForge (`1.9.x -> 2.0.3`)

1. **Always back up your world directory first.** (See [Save Migration (2.0.3)](MIGRATION_2_0.md) for `1.9.x–2.0.2 -> 2.0.3` `PlayerQuestData` v3 NBT, new `SavedData` files, rollback procedure, and protocol `"25"` upgrade steps.)
2. **Dimension-scoped Situations (`1.9.2`)**: Pre-`1.9.2` situation records in `SavedData` migrate automatically to Overworld-prefixed dimension keys (`minecraft:overworld|<villageId>`) on first load without losing active timers or cooldowns.
2. **Pre-`1.8.1` saved coordinates**: Active quest copies recorded prior to `1.8.1` may lack saved dimension metadata on bound locations. Run:
   ```text
   /mcaquests quest repair <player> <instance> legacy-dimension <objective> <dimension> confirm
   ```
3. **Drifted quest definitions**: If a quest or project changed objectives after a player accepted it, active progress is protected rather than wiped. Run `/mcaquests quest rebase <player> <id>` (and add `confirm` after previewing) or `/mcaquests project instance <id> <n> rebase` followed by `/mcaquests project confirm <token>`.
4. **Config changes**: Keep `config/mcaquests-common.toml` when updating within `1.20.1`/`1.21.1`; new keys like `NUMISMATIC_OVERHAUL` or `[client.marker.edge]` are appended automatically on launch.

### Migrating Player Saves Across Loaders

- **`1.20.1` Forge -> `1.21.1` NeoForge**: Automatically performs a one-way import of Forge `ForgeCaps` player quest data via `ForgeCapsMigration` when the player loads in NeoForge (using a 16-state `IMPORTED > FAILED > ABSENT` precedence matrix so failed legacy file reads stay retryable, never overwriting populated NeoForge attachments, and preserving undecodable legacy stacks in `unresolved_stacks`).
- **`1.20.1` Forge -> `1.20.1` Fabric (`1.3.0`)**: Automatically imports `ForgeCaps` player save tags via `PlayerMixin`. Note that Wayfinder/Townstead/compat progress from `1.9.x` cannot carry back to `1.3.0`.
- **Forge / NeoForge / Older Fabric -> `26.2` Fabric (`1.6.4`)**: Automatically imports legacy player quest compounds into the `mcaquests:player_quests` attachment via `LegacyPlayerImport`.

> [!WARNING]
> Save migration across loaders and major versions (`ForgeCaps` -> NeoForge Data Attachments or Fabric Attachments) is **one-way**. Do not downgrade a migrated world back to Forge `1.20.1` without restoring your pre-migration backup.
