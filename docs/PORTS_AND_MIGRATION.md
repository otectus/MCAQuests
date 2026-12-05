# Supported Ports & Cross-Version Migration

MCA: Quests maintains active ports across multiple Minecraft versions and mod loaders. **1.20.1 Forge (`1.9.2`)** and **1.21.1 NeoForge (`1.9.2`)** carry the full Wayfinder codebase, while the **Fabric** ports are maintained at earlier feature baselines tailored to each loader's mod ecosystem.

---

## Version & Loader Comparison Matrix

| Feature / Property | `1.20.1` Forge (`1.9.2`) | `1.21.1` NeoForge (`1.9.2`) | `1.20.1` Fabric (`1.3.0`) | `26.2` Fabric (`1.6.4`) |
| :--- | :--- | :--- | :--- | :--- |
| **Mod Version / Protocol** | `1.9.2` (Protocol `"21"`) | `1.9.2` (Protocol `"21"`) | `1.3.0` (Protocol `9`) | `1.6.4` (Protocol `17`) |
| **Java / Datapack Format** | Java `17`, `pack_format: 15` | Java `21`, `pack_format: 34` (`[34, 48]`) | Java `17`, `pack_format: 15` | Java `25`, `pack_format: 107` (`[107, 1]`) |
| **Required Dependencies** | MCA Reborn (`mca`), Forge `47.4.10+` | MCA Reborn (`mca`), NeoForge | MCA Reborn `7.7.1-alpha.2` (`<7.8.0`), Architectury `9.2+`, Fabric API | MCA Reborn `>=8.1.11`, Forge Config API Port `26.2.1+`, Fabric API |
| **Bundled Content** | `275` quests (`196` core + `79` Townstead), `22` projects, `25` situations, `9` titles | Same as `1.20.1` Forge (minus `MCA: Kingdoms` integration) | Core quest suite, projects, situations, reputation, titles | `189` quests, `10` projects, `11` situations (pre-Wayfinder `1.6.x`) |
| **Wayfinder (`1.9.0`) & Action Lens (Unbound)** | Full | Full | Not included | Not included |
| **Persistent Item-Delivery Ledger** | Full (MCA Gift hook) | Full (MCA Gift hook) | Earlier turn-in flow | Included (`1.6.x` port) |
| **Map Integrations** | JourneyMap, Xaero, Map Atlases (`1.20-6.0.20`) | JourneyMap, Xaero, Map Atlases (`1.21-6.7.3`) | Not included | JourneyMap, Xaero *(no Map Atlases)* |
| **Townstead Integration** | `0.7.x` reflective + `0.8.x` typed `api.v1` | `0.7.x` reflective + `0.8.x` typed `api.v1` | Not included | Stripped |
| **MCA Capitals / Bountiful / Ice & Fire / MCA: Crime** | Full | Full | Not included | Stripped |
| **FTB Quests Integration** | Full | Full | Full | Stripped |
| **MCA: Kingdoms Integration** | Full (`mcakingdoms` + contracts) | **Not available** (`Forge`-only; `ExternalContractApi` still present) | Not included | Stripped |
| **Currency Providers** | Vanilla, Numismatics, **Numismatic Overhaul**, Custom | Vanilla, Numismatics, **Numismatic Overhaul**, Custom | Vanilla, Numismatics, Custom *(bundled NightConfig)* | Vanilla, Numismatics, Custom *(no `NUMISMATIC_OVERHAUL`)* |
| **Client Commands (`/mcaquestsclient`)** | `waypoints [status\|probe]`, `debug marker` | `waypoints [status\|probe]`, `debug marker` | Not included | `waypoints [status\|probe]`, `debug marker` |
| **Server Commands (`/mcaquests`)** | Full command suite | Full command suite | Core (`list`, `validate`, `reload`, `export-schema`, `debug villager\|quest`, `project list\|info\|validate\|reset\|advance\|debug`, `situation`, `reputation`, `title`, `ftbq`) | Core + `debug mca\|guidance\|waypoints\|anchor\|offers`, `compat status`, `project instances\|instance` *(no `ftbq` or mod-specific `compat`)* |

---

## Detailed Port Notes

### `1.21.1` NeoForge (`1.9.2`)

- **Feature parity**: Matches `1.20.1` Forge `1.9.2` across quests, projects, situations, Wayfinder 3D/edge markers, Action Lens, Map Atlases, JourneyMap, Xaero, Bountiful, Ice and Fire, MCA Capitals, FTB Quests, MCA: Reputation, MCA: Crime, RightClickHarvest, TreeChop, Numismatic Overhaul (plus player purse support), `ExternalContractApi` (`mcaquests:external_reward`), and 4 locales (`en_us`, `es_es`, `pt_br`, `zh_cn`).
- **No MCA: Kingdoms**: MCA: Kingdoms is only available on `1.20.1` Forge, so `mcakingdoms:*` conditions/rewards, `institutional_service_available`, institutional commissions, and `ExternalMapPoint` hooks are absent on NeoForge (generic `ExternalContractApi` / `mcaquests:external_reward` remain available for other `1.21.1` mods).
- **Townstead adapter**: Supports both Townstead `0.7.x` reflective bindings (`0.7.7+1.21.1`) and Townstead `0.8.x` typed `api.v1` (`0.8.1+1.21.1`) automatically.
- **Datapack tag paths**: Vanilla `1.21` moved item, block, and entity type tags to singular directories (`tags/item/`, `tags/block/`, `tags/entity_type/`). Custom `1.20.1` datapacks must rename those three folders when updating to `1.21.1`.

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

### Upgrading Within `1.20.1` Forge or `1.21.1` NeoForge (Older `MCAQuests` -> `1.9.x`)

1. **Always back up your world directory first.**
2. **Dimension-scoped Situations (`1.9.2`)**: Pre-`1.9.2` situation records in `SavedData` migrate automatically to Overworld-prefixed dimension keys (`minecraft:overworld|<villageId>`) on first load without losing active timers or cooldowns.
2. **Pre-`1.8.1` saved coordinates**: Active quest copies recorded prior to `1.8.1` may lack saved dimension metadata on bound locations. Run:
   ```text
   /mcaquests quest repair <player> <instance> legacy-dimension <objective> <dimension> confirm
   ```
3. **Drifted quest definitions**: If a quest or project changed objectives after a player accepted it, active progress is protected rather than wiped. Run `/mcaquests quest rebase <player> <id>` (and add `confirm` after previewing) or `/mcaquests project instance <id> <n> rebase` followed by `/mcaquests project confirm <token>`.
4. **Config changes**: Keep `config/mcaquests-common.toml` when updating within `1.20.1`/`1.21.1`; new keys like `NUMISMATIC_OVERHAUL` or `[client.marker.edge]` are appended automatically on launch.

### Migrating Player Saves Across Loaders

- **`1.20.1` Forge -> `1.21.1` NeoForge**: Automatically performs a one-way import of Forge `ForgeCaps` player quest data via `ForgeCapsMigration` when the player loads in NeoForge.
- **`1.20.1` Forge -> `1.20.1` Fabric (`1.3.0`)**: Automatically imports `ForgeCaps` player save tags via `PlayerMixin`. Note that Wayfinder/Townstead/compat progress from `1.9.x` cannot carry back to `1.3.0`.
- **Forge / NeoForge / Older Fabric -> `26.2` Fabric (`1.6.4`)**: Automatically imports legacy player quest compounds into the `mcaquests:player_quests` attachment via `LegacyPlayerImport`.

> [!WARNING]
> Save migration across loaders and major versions (`ForgeCaps` -> NeoForge Data Attachments or Fabric Attachments) is **one-way**. Do not downgrade a migrated world back to Forge `1.20.1` without restoring your pre-migration backup.
