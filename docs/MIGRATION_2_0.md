# MCA: Quests 2.0.3 Save & Datapack Migration Guide

**Applies to:** Upgrading existing `1.9.x` (`1.20.1` Forge or `1.21.1` NeoForge, protocol `"21"`) worlds and custom datapacks to **MCA: Quests `2.0.3`** (protocol `"24"`).

> [!WARNING]
> Always take a full backup of `<world>/` before upgrading an active modded server across a major version. Clients and servers must match on protocol `"24"`.

## From 2.0.2

Back up the world and replace all Quests jars together. Protocol 23 clients lack the objective icon and original index fields. No config reset, quest abandonment or routine rebase is needed.

New journeys save the departure position and dimension. Old armed journeys stay armed. If departure is uncertain, step outside the arrival radius and return to the assigned site. A finished visit stays complete. Existing shift time, deposits and deadlines stay with the active copy. The first scheduled-work reading after load establishes a baseline.

Use `/mcaquests debug active <player> <instance>` to check a live assignment. Restore a missing job site through normal gameplay. Quests reads the resident's assignment again automatically. Custom objective edits remain subject to the usual drift checks.

---

## 1. World & Player Save Migration (`v1` -> `2.0.0`)

### Player Capability / Attachment Data (`PlayerQuestData.SCHEMA_VERSION = 2`)

- Existing `1.x` player saves (`schema_version = 1` or absent) load cleanly into `PlayerQuestData` with zero destructive resets (including automatic one-way `ForgeCaps` → `neoforge:attachments` migration via `ForgeCapsMigration` when moving a `1.20.1` Forge save onto `1.21.1` NeoForge):
  - Active quests (`active`), completion history (`history`), titles (`titles`), stats (`stats`), offer sessions (`offers`), pending items (`pending_items`), external contracts (`external_contracts`), completion receipts (`completion_receipts`), held rewards (`held_rewards`), and Wayfinder selection (`guidance` / `known_places`) all preserve intact.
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

## 4. Network Protocol Change (`"21"` -> `"24"`)

`QuestNetwork.PROTOCOL_VERSION` bumped from `"21"` (`1.9.x`) to `"23"` (`2.0.2`) across all `40` network packets/payloads (adding `33..39`: `S2CSyncWorldAffairsPacket`, `C2SRequestWorldAffairsPacket`, `C2SAcceptOpportunityPacket`, `C2SSelectQuestChoicePacket`, `S2CNarrativeNotificationPacket`, `S2COpenNoticeBoardPacket`, `S2CReturnSummaryPacket`). Version `2.0.3` adds the objective semantic and definition index to the existing card payload. Use protocol `"24"` on both ends.
