# MCA: Quests 2.0.3 Save & Datapack Migration Guide

**Applies to:** Upgrading existing `1.9.x` or `2.0.0`–`2.0.2` (`1.20.1` Forge or `1.21.1` NeoForge) worlds and custom datapacks to **MCA: Quests `2.0.3`** (protocol `"25"`, player schema `3`).

> [!WARNING]
> Always take a full backup of `<world>/` before upgrading an active modded server. Clients and servers must match on protocol `"25"`.

## From 2.0.2

Back up the world and replace all Quests jars together. Protocol `25` carries exact active quest instance turn-ins, optimistic opportunity revisions with server-authoritative claimability, node-bound branching choices, and objective semantics. No config reset, quest abandonment, or routine rebase is needed.

### Pre-Upgrade Rollback Procedure

Never downgrade the only copy of a migrated world. Before upgrading a production server to `2.0.3`:

1. Stop the server cleanly (`/stop`) and archive a complete backup copy of `<world>/` (including `playerdata/`, Overworld `data/mcaquests_*.dat`, and all dimension folders), `config/`, and installed mod JARs.
2. Test `2.0.3` on a copy first. If you need to roll back, stop the server, preserve the candidate world separately for diagnostics, restore the exact pre-upgrade `<world>/` directory, `config/`, and prior MCA: Quests JARs, then restart.
3. Future-schema safety: if a player save written by a newer schema (`schema_version > 3`) is ever loaded by `2.0.3`, the player record enters read-only quarantine (preserving the raw root NBT verbatim without silent data loss) until a compatible version runs.

New journeys save the departure position and dimension. Old armed journeys stay armed. If departure is uncertain, step outside the arrival radius and return to the assigned site. A finished visit stays complete. Existing shift time, deposits and deadlines stay with the active copy. The first scheduled-work reading after load establishes a baseline.

Use `/mcaquests debug active <player> <instance>` to check a live assignment. Restore a missing job site through normal gameplay. Quests reads the resident's assignment again automatically. Custom objective edits remain subject to the usual drift checks.

---

## 1. World & Player Save Migration (`v1` -> `2.0.0`)

### Player Capability / Attachment Data (`PlayerQuestData.SCHEMA_VERSION = 3`)

- Existing `1.x` and `2.0.0–2.0.2` player saves (`schema_version` absent, `1`, or `2`) migrate cleanly and idempotently via `QuestStateMigration` into schema `3` with zero destructive resets (including hardened one-way `ForgeCaps` → `neoforge:attachments` migration via `ForgeCapsMigration` when moving a `1.20.1` Forge save onto `1.21.1` NeoForge, where a failed legacy file read paired with an absent sibling stays retryable rather than permanently marked absent):
  - Active quests (`active`), completion history (`history`), titles (`titles`), stats (`stats`), offer sessions (`offers`), pending items (`pending_items`, including preserved `unresolved_stacks` when an optional modded item cannot currently decode), external contracts (`external_contracts`), completion receipts (`completion_receipts`), held rewards (`held_rewards`), reward grant ledger (`reward_grants`), consequence delivery receipts (`consequence_receipts`), and Wayfinder selection (`guidance` / `known_places`) all preserve intact.
  - New `2.0.0` optional fields (`knowledge_flags`, `profession_recognition`, `apprenticeships`, `trade_agreements`, `reward_tokens`) and per-quest `ActiveQuest.graphState` are omitted on serialization until used and default to empty/null when absent on disk.
  - Unreadable active quest compounds are preserved verbatim in `unreadableActive` (instead of dropped) with a warning in `latest.log`.

### World `SavedData` Additions

On first load of a `1.9.x` world in `2.0.0`, existing `mcaquests_*.dat` files remain intact while the new Overworld `SavedData` files initialize lazily on demand:

- `mcaquests_circumstances.dat` (`CircumstanceSavedData`)
- `mcaquests_opportunities.dat` (`OpportunitySavedData`)
- `mcaquests_narrative_events.dat` (`NarrativeEventSavedData`)
- `mcaquests_delayed_consequences.dat` (`DelayedConsequenceSavedData`)
- `mcaquests_npc_profiles.dat` (`NpcProfileSavedData`)
- `mcaquests_npc_autonomy.dat` (`NpcAutonomySavedData`)
- `mcaquests_world_history.dat` (`WorldHistorySavedData`)

Legacy `1.9.2` situation dimension keys (`minecraft:overworld|<villageId>`) continue to upgrade automatically in `SituationSavedData`.

---

## 2. Removing or Changing Optional Companion Mods Mid-World

MCA: Quests `2.0.0` ensures removing optional companion mods never corrupts world or player save data:

- **Optional Integrations Removed (`Townstead`, `MCA Capitals`, `MCA: Kingdoms`, `MCA: Crime`, `MCA: Reputation`, `Runic*`, `Immersive*`):**
  - Dependent quests/objectives/projects pause safely with baselines preserved (`QuestQuarantineTest` / `ContentOutageData`).
  - Commission quality requirements fall back cleanly to vanilla durability/enchantment verification (`ItemQualityRegistry`).
  - `ExternalContractApi` ledgers preserve pending delivery/completion receipts cleanly across restarts.
- **Optional Mods Added Mid-World:** `CompatRegistry.reprobeAll(...)` runs on server load and `/reload`, activating newly installed bridges automatically and allowing `NarrativeDirector` / situation detectors to consume authoritative state from that tick forward.

---

## 3. Datapack Backward Compatibility & Recovery

- Existing `format_version: 1` quests, templates, chains, projects, situations, dialogue pools, titles, and reputation ladders load unmodified without rewriting any JSON.
- New emergent features (`circumstances/`, `profession_categories/`, `story_archetypes/`, `narrative_dialogue/`, `"narrative"`, `"graph"`, and additive `schema_version: 2` Runecraft fields) use `format_version: 2` optionally and degrade safely when omitted.
- **Definition Drift & Orphaned References:**
  - Use `/mcaquests validate` to inspect cyclic/unreachable graphs, missing quest references, missing `receiver_policy.deputy_fallback`, missing mentor `fallback_learning_path`, ungrounded causal chronicle citations, or positive buyback arbitrage loops.
  - Run `/mcaquests repair narrative` or `/mcaquests repair claims` (admin permission `3`) to cleanly retire broken opportunities/graph pointers or release expired reservations and claims.
  - Use `/mcaquests debug economy [settlement]` and `/mcaquests debug simulation` to inspect ledger conservation, business clock state, 3-LOD trips, and `0` chunk tickets.
  - Use `/mcaquests quest rebase <player> <id>` for drifted objective lists on in-progress quests.

---

## 4. Network Protocol Change (`"21"` -> `"25"`)

`QuestNetwork.PROTOCOL_VERSION` is `"25"` across all `40` network packets/payloads in matching registration order on Forge and NeoForge. Version `2.0.3` appends exact active instance UUIDs to `QuestTurnInC2SPacket`, optimistic revisions to `C2SAcceptOpportunityPacket`, bounded `expectedNodeId` to `C2SSelectQuestChoicePacket`, and server-authoritative `(revision, canClaim, reasonKey)` to `S2CSyncWorldAffairsPacket.OpportunitySummary`. Use protocol `"25"` on both client and server.
