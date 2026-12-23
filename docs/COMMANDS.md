# Commands Reference

MCA: Quests registers one server/admin command tree (`/mcaquests`) for quest management, datapack validation, recovery, projects, situations, reputation, titles, and compatibility diagnostics, plus one client-side command tree (`/mcaquestsclient`) for Wayfinder marker and map-backend debugging.

- **Server permission levels**: Read-only inspection and debug commands generally require permission level `2` (Game Master / OP). Commands that reload datapacks, modify player/village state, repair active quests, or reset projects require permission level `3` (Admin).
- **Client commands**: `/mcaquestsclient` runs purely on the local client with no OP permission needed.
- **Port differences**: `1.21.1` NeoForge matches `1.20.1` Forge command-for-command; earlier Fabric ports expose a smaller subset. See [Ports & Migration](PORTS_AND_MIGRATION.md) for the exact command matrix.

---

## Core Datapack & Content Commands

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests list` | 2 | Lists all loaded quest IDs in `QuestRegistry` (counts depend on enabled packs and optional compat mods). |
| `/mcaquests validate` | 3 | Validates all loaded quests, narrative graphs (DAG cycles, reachability, `128`-char ID bounds, strict enums), circumstance types, archetypes, dialogue templates, progression chains, Townstead content, registry IDs, and translation keys; prints a deterministic pack-grouped `NarrativeValidationResult` summary (including paused active copy counts, errors, and warnings). |
| `/mcaquests reload` | 3 | Reloads datapack definitions atomically via `NarrativeReloadBatch` (strict rollback on error when `strictJsonValidation = true`; lenient quarantine otherwise), prints the same pack-grouped validation summary as `/mcaquests validate`, runs Townstead achievability checks, and rechecks/syncs FTB Quests editor IDs for online players. Note: does **not** reload `mcaquests-common.toml`. |
| `/mcaquests export-schema` | 3 | Exports `example_quest.json` into `config/mcaquests/example_quest.json` AND all `7` draft-2020-12 JSON schemas (`quest`, `situation`, `circumstance_type`, `profession_category`, `story_archetype`, `narrative_dialogue`, `quest_graph`) into `config/mcaquests/schemas/`. |

---

## Notice Board & Fieldwork Publication (`2.0.2`)

Player and operator commands for local `mcaquests:notice_board` logistics and `mcaquests:missing_half_of_the_sky` fieldwork publication:

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests publication <public\|carrier_license\|patron_restricted\|held_private>` | 0 | Sets your next cartography-table study publication choice (`mcaquests:missing_half_of_the_sky`); `public` and `carrier_license` register public regional routes while `patron_restricted` and `held_private` restrict access. |
| `/mcaquests board` | 0 | Shows local Notice Board help (`reserve`, `deliver`, `deposit`, `collect`, `withdraw`, `survey`, `publish`, `propose`, `vote`, `meal`, `letters`, `proof`, plus level-2 admin actions). |
| `/mcaquests board <reserve\|deliver\|deposit\|collect\|withdraw\|survey\|publish\|propose\|vote\|meal\|letters\|proof>` | 0 | Interacts with the active local `mcaquests:notice_board` you are standing within `6` blocks of (reserving/delivering pantry bread shares, depositing/withdrawing bread or collecting proceeds, surveying & linking regional routes, voting on road improvements, and board proof/letters/meals). |
| `/mcaquests board <approve\|retire\|investigate>` | 2 | Operator moderation actions on the nearby active local `mcaquests:notice_board` (`approve`, `retire`, or `investigate` a receiver). |

---

## Live Diagnostics (`/mcaquests debug ...`)

All `/mcaquests debug` subcommands require permission level `2` and target the executor unless `<player>` is specified. Villager-targeted probes inspect the nearest MCA villager within `10` blocks.

| Command | Effect |
| :--- | :--- |
| `/mcaquests debug villager` | Inspects the nearest MCA villager within `10` blocks: UUID, profession, relationship/hearts, active quest state, and chain availability. |
| `/mcaquests debug mca` | Reports the resolved MCA Reborn package root, conversation hook route (`McaDialogueHookProbe`), and MCA hook health. Useful for diagnosing mod-loader or sibling-mod dialogue conflicts. |
| `/mcaquests debug hooks` | Reports optional mixin and integration hook health (detected branch, loaded version, probe outcome, and active fallback path) across MCA, Bountiful, and Map Atlases. |
| `/mcaquests debug perf [reset]` | Displays (or resets) opt-in server snapshot, guidance flush, and client journal layout cache telemetry counters when `enablePerfTelemetry = true`. |
| `/mcaquests debug delivery` | Inspects item-delivery state for the executor: active delivery objective status, persistent ledger counts, MCA Gift hook status (`McaGiftHookProbe`), and the nearest eligible recipient. |
| `/mcaquests debug quest <id>` | Evaluates every condition and eligibility rule for quest `<id>` against the nearest MCA villager within `10` blocks, explaining exactly why it is or is not being offered. |
| `/mcaquests debug guidance` | Prints the executor's current Wayfinder guidance mode, every active objective's next action, execution status, location hint status, queued rewards, and remembered whereabouts or portals. |
| `/mcaquests debug waypoints` | Runs the server-side waypoint diagnostic summary for active quests. For client map-backend status and live marker round-trip tests, use `/mcaquestsclient waypoints`. |
| `/mcaquests debug offers` | Inspects the remembered offer menu currently cached on the nearest MCA villager within `10` blocks. |
| `/mcaquests debug offers reroll` | Clears the cached offer set on the nearest MCA villager within `10` blocks so fresh quests are rolled immediately. |
| `/mcaquests debug active <player> [instance]` | Without `[instance]`, lists all active quest copies for `<player>` with their copy/instance IDs. With `[instance]`, dumps definition fingerprints, objective progress, counted block/entity positions, delivery ledger entries, bound destination coordinates, refusal state, and pause flags. For resident travel check owner, source, assignment status, dimension, horizontal distance and departure latch. Live assignments refresh automatically. |
| `/mcaquests debug economy [settlement]` | Inspects living economy ledger conservation, business clock state, treasury totals, and active open orders (global or scoped to `<settlement>`). |
| `/mcaquests debug simulation` | Prints 3-LOD regional simulation statistics, active route graph degree stats, and confirms `0` forced chunk tickets. |

---

## Active Quest Repair & Unsticking (`/mcaquests quest ...`)

These commands require permission level `3` and operate safely with a **preview step before committing**. You can copy `<instance>` IDs from `/mcaquests debug active <player>`.

| Command | Effect |
| :--- | :--- |
| `/mcaquests quest rebase <player> <id>` | Previews datapack definition changes (drifted objectives) for `<player>`'s active quest `<id>`. |
| `/mcaquests quest rebase <player> <id> confirm` | Accepts the drifted objective definition onto `<player>`'s active copy while preserving compatible progress. |
| `/mcaquests quest release <player> <id>` | Previews releasing an active quest copy locked after an unverified failed delivery transaction. |
| `/mcaquests quest release <player> <id> confirm` | Releases the held lock on `<player>`'s quest copy. |
| `/mcaquests quest repair <player> <instance> preview` | Prints full diagnostic inspection for `<instance>` (same deep view as `debug active <player> <instance>`). |
| `/mcaquests quest repair <player> <instance> rebind <objectiveIndex> giver [confirm [reason]]` | Previews or rebinds a bound objective destination (0-based `<objectiveIndex>`) to the original quest giver's current position. |
| `/mcaquests quest repair <player> <instance> rebind <objectiveIndex> here [confirm [reason]]` | Previews or rebinds a bound objective destination to the command executor's current position and dimension. |
| `/mcaquests quest repair <player> <instance> legacy-dimension <objectiveIndex> <dimension> [confirm [reason]]` | Previews or assigns an explicit `<dimension>` resource location to pre-`1.8.1` recorded positions that lacked dimension metadata. |
| `/mcaquests quest repair <player> <instance> credit <objectiveIndex> <amount> [confirm [reason]]` | Previews or grants bounded compensation progress `<amount>` toward 0-based `<objectiveIndex>` on `<instance>`. |

---

## Held Rewards & Escort Safety

### Held Reward Queue (`/mcaquests rewards ...`)

If a quest reward throws an exception or fails validation at turn-in, it is safely placed in a per-player held queue rather than lost.

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests rewards held <player>` | 2 | Lists all held quest rewards waiting for `<player>` by 1-based index. |
| `/mcaquests rewards retry <player> <n>` | 3 | Retries paying out held reward entry `#n` for `<player>`. Returns `1` on confirmed payment or `0` on refusal/operator-review entries. |
| `/mcaquests rewards dismiss <player> <n>` | 3 | Discards held reward entry `#n` without paying it. Returns `1` on dismissal or `0` if not found. |

### Escort Release

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests escort release <targets>` | 2 | Releases frozen MCA villager escort holds on matching villager/entity targets and clears follow/lead state if an escort becomes stuck. |

---

## Village Projects (`/mcaquests project ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests project list` | 2 | Lists all loaded village project definitions. |
| `/mcaquests project info <id>` | 2 | Shows scope, sponsor behavior, objectives, and rewards for project `<id>`. |
| `/mcaquests project validate` | 3 | Validates loaded project definitions and references. |
| `/mcaquests project debug <id>` | 2 | Evaluates why project `<id>` is or is not available at the nearest MCA villager within `10` blocks. |
| `/mcaquests project pending <player>` | 2 | Lists queued or held project rewards for `<player>` (supports offline `GameProfile` lookup). |
| `/mcaquests project pending <player> retry` | 3 | Retries queued or held project rewards for `<player>`. |
| `/mcaquests project reset <id>` | 3 | Resets project `<id>` in the nearest/current scope. |
| `/mcaquests project reset <id> all` | 3 | Resets project `<id>` across all village scopes world-wide. |
| `/mcaquests project advance <id>` | 3 | Advances project `<id>` by one completion step in the current scope. |
| `/mcaquests project advance <id> all` | 3 | Advances project `<id>` across all scopes world-wide. |
| `/mcaquests project instances <id>` | 2 | Lists numbered runtime instances (`1`, `2`, ...) of project `<id>` with scope and sponsor status. |
| `/mcaquests project instance <id> <n> info` | 2 | Prints detailed progress, anchor/village binding, and objective state for project instance `<n>`. |
| `/mcaquests project instance <id> <n> recheck` | 2 | Forces an immediate objective re-evaluation pass on instance `<n>`. |
| `/mcaquests project instance <id> <n> skip [normal_rewards]` | 3 | Generates a preview confirmation token to complete/skip instance `<n>` (add `normal_rewards` to grant completion rewards instead of skipping silently). |
| `/mcaquests project instance <id> <n> reset` | 3 | Generates a preview confirmation token to reset instance `<n>`. |
| `/mcaquests project instance <id> <n> rebase` | 3 | Generates a preview confirmation token to rebase drifted objectives on instance `<n>`. |
| `/mcaquests project instance <id> <n> rebind anchor` | 3 | Generates a preview confirmation token to rebind instance `<n>` to the executor's current anchor position. |
| `/mcaquests project instance <id> <n> rebind village` | 3 | Generates a preview confirmation token to rebind instance `<n>` to the resolved nearest village scope. |
| `/mcaquests project instance <id> <n> rebaseline <objective> <value>` | 3 | Generates a preview confirmation token setting baseline/progress `<value>` for `<objective>` on instance `<n>`. |
| `/mcaquests project confirm <token>` | 3 | Executes a previously previewed `/mcaquests project instance ...` recovery action using its one-time `<token>`. |

---

## Situations, Reputation & Titles

### Situations (`/mcaquests situation ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests situation list` | 2 | Lists all loaded emergent situation definitions. |
| `/mcaquests situation info <id>` | 2 | Prints trigger type, cooldown, scope, duration, and active/queued state for situation `<id>`. |
| `/mcaquests situation validate` | 3 | Validates loaded situation JSON files. |
| `/mcaquests situation debug` | 2 | Inspects active situations, cooldowns, and evaluated triggers for the nearest MCA villager's village within `10` blocks. |
| `/mcaquests situation food` | 2 | For the nearest MCA village within `128` blocks, prints the storage reading used by `low_food` (status and reason, chests read of expected, stored food, food queued in MCA's tax queue, storage fingerprint), the saved food baseline, and the village's open situations with their evidence. Added in 2.0.5. |
| `/mcaquests situation trace on\|off\|config` | 3 | Turns situation trace logging on or off until the server restarts, or (`config`) goes back to the `situationTrace` config value. Added in 2.0.5. |

### Village Reputation (`/mcaquests reputation ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests reputation get <villageId>` | 2 | Prints your current numeric reputation and unlocked tier for integer `<villageId>`. |
| `/mcaquests reputation set <villageId> <amount>` | 3 | Sets your reputation in integer `<villageId>` to `<amount>`. |
| `/mcaquests reputation add <villageId> <delta>` | 3 | Adds (or subtracts, if negative) `<delta>` reputation in integer `<villageId>`. |
| `/mcaquests reputation tiers` | 2 | Displays the configured reputation tier thresholds, display names, and auto-granted titles. |

### Titles (`/mcaquests title ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests title list <player>` | 2 | Lists all earned/granted MCA: Quests titles on `<player>`. |
| `/mcaquests title grant <player> <title> [village]` | 3 | Grants `<title>` ID to `<player>`, optionally scoped/attributed to `[village]`. |
| `/mcaquests title clear <player>` | 3 | Removes all MCA: Quests titles from `<player>`. |

---

## Emergent Narrative & Living World Commands (`2.0.0`)

Commands below clearly separate read-only `[DIAGNOSTIC]` commands (perm `2`), `[SIMULATION]` commands (perm `3`), and state `[MUTATION]` / repair commands (perm `3`).

| Command | Perm | Class | Effect |
| :--- | :---: | :---: | :--- |
| `/mcaquests narrative status` | 2 | `[DIAGNOSTIC]` | Prints director switch state, live/total circumstances, live opportunities, history count, registry sizes, validator issue counts, cycle duration telemetry (µs), and event bus queue/dedup/drop counters. |
| `/mcaquests narrative stats` | 2 | `[DIAGNOSTIC]` | Alias of `/mcaquests narrative status`. |
| `/mcaquests narrative weights` | 2 | `[DIAGNOSTIC]` | Displays active combat vs non-combat multipliers, max complexity tier, density multiplier, and guaranteed `MINIMUM_DISCOVERY_FLOOR`. |
| `/mcaquests narrative trace [limit]` | 2 | `[DIAGNOSTIC]` | Lists the last `[limit]` (default `15`, `1..128`) archetype `[ACCEPT]` / `[REJECT]` weight decisions with reasons. |
| `/mcaquests narrative export` | 2 | `[DIAGNOSTIC]` | Writes a JSON telemetry & world-state snapshot bundle into `config/mcaquests/diagnostics/narrative_report_<epoch>.json`. |
| `/mcaquests narrative reevaluate` | 3 | `[SIMULATION]` | Immediately drains up to `maxEventsPerTick` queued events and runs one staggered `NarrativeDirector` cycle. |
| `/mcaquests circumstance list` | 2 | `[DIAGNOSTIC]` | Lists all live persistent world circumstances with UUID, type, severity, stage, settlement ID, and status. |
| `/mcaquests circumstance info <uuid>` | 2 | `[DIAGNOSTIC]` | Prints category, status, severity, urgency, stage, progress, and linked opportunity count for `<uuid>`. |
| `/mcaquests circumstance spawn <type> [severity]` | 3 | `[SIMULATION]` | Spawns a circumstance of `<type>` (severity `1..100`, default `50`) at executor's nearest settlement, honoring contradiction/capacity rules. |
| `/mcaquests circumstance escalate <uuid>` | 3 | `[MUTATION]` | Advances circumstance `<uuid>` by `+1` stage (`+15` severity, `+10` urgency). |
| `/mcaquests circumstance resolve <uuid> [outcome]` | 3 | `[MUTATION]` | Resolves circumstance `<uuid>` with `[outcome]` (default `admin_resolved`), retiring stale offers. |
| `/mcaquests circumstance remove <uuid>` | 3 | `[MUTATION]` | Deletes circumstance `<uuid>` from `CircumstanceSavedData`. |
| `/mcaquests event list [limit]` | 2 | `[DIAGNOSTIC]` | Prints the newest `[limit]` (default `15`, `1..128`) events from `NarrativeEventBus.recentEvents()`. |
| `/mcaquests event publish <type> [settlementId]` | 3 | `[SIMULATION]` | Publishes a synthetic narrative event of registered `<type>` onto `NarrativeEventBus` and reports its `PublishOutcome`. |
| `/mcaquests opportunity list` | 2 | `[DIAGNOSTIC]` | Lists all live opportunities with UUID, quest ID, approach, claim count/cap, and status. |
| `/mcaquests opportunity info <uuid>` | 2 | `[DIAGNOSTIC]` | Displays parent archetype, parent circumstance UUID, ownership mode, discovery channel, claims, and status. |
| `/mcaquests opportunity retire <uuid> [reason]` | 3 | `[MUTATION]` | Retires opportunity `<uuid>` with `[reason]` (default `admin_retired`). |
| `/mcaquests graph inspect <player> [questId]` | 2 | `[DIAGNOSTIC]` | Dumps current node ID, pending-choice flag, outcome, visited nodes, and disabled objective indices for active branching quests on `<player>`. |
| `/mcaquests npc profile <uuid>` | 2 | `[DIAGNOSTIC]` | Prints lazy derived NPC identity, profession, home settlement, active autonomous endeavor, motivations, and memory count. |
| `/mcaquests history list [limit]` | 2 | `[DIAGNOSTIC]` | Lists the latest `[limit]` (default `15`, `1..100`) `WorldHistorySavedData` records (`significance`, `reliability`, category, key). |
| `/mcaquests history compact` | 3 | `[MUTATION]` | Forces compaction of older lower-significance chronicle records into settlement era summaries. |
| `/mcaquests repair narrative` | 3 | `[MUTATION]` | Retires orphaned live opportunities whose parent circumstance or quest definition disappeared and quarantines broken active graph state non-destructively (auto-restoring when the definition returns). |
| `/mcaquests repair claims [preview\|confirm]` | 3 | `[DIAGNOSTIC]` / `[MUTATION]` | Previews (`preview`, default) or closes (`confirm`) expired unclaimed opportunities while preserving expired rows that still hold active claimants. |

---

## Compatibility & Integration Commands (`/mcaquests ftbq ...`, `/mcaquests compat ...`)

### FTB Quests (`/mcaquests ftbq ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests ftbq status` | 2 | Reports whether FTB Quests detected properly, integration config flags, and synced editor ID counts. |
| `/mcaquests ftbq validate` | 3 | Validates all loaded quests referencing `ftbq_*` objectives, conditions, or `ftbq_progress` rewards against active FTB Quests data. |
| `/mcaquests ftbq recheck [player]` | 2 | Re-evaluates active `ftbq_complete_quest` objectives for `[player]` (or the command executor). |

### Mod Integration Diagnostics (`/mcaquests compat ...`)

| Command | Perm | Effect |
| :--- | :---: | :--- |
| `/mcaquests compat status` | 2 | Lists every registered compatibility provider (`townstead`, `mca`, `ftbquests`, `iceandfire`, `bountiful`, `mcacapitals`, `mcakingdoms`, `mcacrime`, `mcamobcompat`), live binding status, and capabilities. |
| `/mcaquests compat mobcompat <status\|probe\|inspect>` | 2 | Checks MCA: Mob Compatibility binding/pack state, probes loaded character adapters, or inspects the nearest bridged entity's archetype/surrender/redemption state. |
| `/mcaquests compat townstead status` | 2 | Shows Townstead adapter mode (reflective `0.7.x` vs typed `api.v1`), poll budgets, and enabled content sub-categories. |
| `/mcaquests compat townstead probe` | 2 | Probes nearby villagers/buildings to test live Townstead API reads and hook responsiveness. |
| `/mcaquests compat townstead snapshot` | 2 | Dumps a live snapshot of cached Townstead villager needs, spirit, buildings, professions, and calendar state. |
| `/mcaquests compat iceandfire status` | 2 | Shows Ice and Fire detection status and whether `iafce_quests` content is active. |
| `/mcaquests compat iceandfire probe` | 2 | Tests entity/dragon registry bindings against Ice and Fire CE. |
| `/mcaquests compat bountiful status` | 2 | Reports Bountiful compat mode (`AUTO`/`DATA_ONLY`/`OFF`) and loaded bounty pools. |
| `/mcaquests compat bountiful probe` | 2 | Verifies live Bountiful event hooks and bounty-completion tracking. |
| `/mcaquests compat capitals status` | 2 | Shows MCA Capitals adapter status, poll interval, and `capitals_court` pack state. |
| `/mcaquests compat capitals probe` | 2 | Probes live capital allegiance, roles, interregnum state, and court contracts around the nearest village. |

---

## Client-Side Commands (`/mcaquestsclient`)

These run exclusively on your client with no server permissions required.

| Command | Effect |
| :--- | :--- |
| `/mcaquestsclient waypoints` | Alias for `/mcaquestsclient waypoints status`. |
| `/mcaquestsclient waypoints status` | Prints binding state for JourneyMap, Xaero's Map, and Map Atlases, along with accepted/visible marker counts, last sync status, and any backend errors. |
| `/mcaquestsclient waypoints probe` | Executes a live round-trip create/update/remove self-test on every usable map backend, then marks active quest waypoints dirty to restore normal markers immediately. |
| `/mcaquestsclient debug marker` | Toggles an on-screen Wayfinder edge-indicator overlay displaying raw vs smoothed bearing angles and hysteresis state. |

---

## Next Steps

- Adjust server limits, reward scaling, and integration toggles in [Configuration](CONFIGURATION.md).
- Diagnose third-party mod bridges in [Compatibility](COMPATIBILITY.md).
- Check which commands exist on older Fabric ports in [Ports & Migration](PORTS_AND_MIGRATION.md).
