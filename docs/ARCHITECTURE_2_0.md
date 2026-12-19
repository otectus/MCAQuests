# MCA: Quests 2.0.0 Architecture Overview

**Version:** `2.0.3` (Minecraft `1.20.1` Forge `47.4.10+` & Minecraft `1.21.1` NeoForge `21.1.268+`, Network Protocol `"24"`)

MCA: Quests `2.0.0` expands the questing framework into a **server-authoritative, event-driven emergent storytelling engine** while preserving full compatibility with `1.9.x` quests, chains, village projects, situations, reputation, and standalone MCA Reborn gameplay.

---

## Core Architectural Principles

1. **Living World Over Quest Boards:** Persistent `Circumstance` entities represent evolving settlement or regional conditions independently of individual players accepting or refusing quests.
2. **Data Ownership Separation:** MCA: Quests consumes and reacts to authoritative companion mod state (MCA Reborn villagers, MCA: Kingdoms economy/diplomacy, MCA: Crime custody/warrants, MCA: Reputation incidents/standing, Townstead villager needs/buildings) rather than maintaining conflicting parallel simulations.
3. **Contradiction Protection:** Generated narrative circumstances (`GENERATED_NARRATIVE`) run through `CircumstanceManager.ContradictionEvaluator` before creation so MCA: Quests never invents shortages or raids that contradict authoritative village storage or raid state.
4. **Server-Thread & Chunk Safety:** All server state mutations require `server.isSameThread()`. Off-screen autonomy operates deterministically within abstract data records without force-loading unloaded chunks (`ChunkPos` loading checks respect `offscreenTimeMode`).
5. **Bounded Staggered Work:** Event draining (`maxEventsPerTick = 32`), circumstance evaluation (`maxCircumstancesEvaluatedPerCycle = 16` every `200` ticks), NPC autonomy (`maxAutonomyActionsPerCycle = 6` every `600` ticks), world history (`maxWorldHistoryRecords = 512`), and sync snapshots (`32` circumstances / `48` opportunities / `48` chronicle entries) are strictly bounded.

---

## System Topology

```mermaid
flowchart TD
    EXT["MCA Reborn & Optional Companion Bridges"] -->|"Reflective / Typed Events"| BUS["NarrativeEventBus (Queue Cap 512, Dedupe & Loop Guard)"]
    BUS -->|"drainBudget (maxEventsPerTick)"| DIR["NarrativeDirector (Staggered Cycle)"]
    DIR -->|"openOrUpdate / escalate / resolve"| CIRC["CircumstanceSavedData (mcaquests_circumstances)"]
    CIRC -->|"Weighted Archetype Selection + Floor 0.25"| OPP["OpportunitySavedData (mcaquests_opportunities)"]
    DIR -->|"Bounded Self-Help Budget"| AUTO["NpcAutonomyEngine & NpcMotivationEngine"]
    AUTO -->|"PHYSICAL_DELEGATED / ABSTRACT_OFFSCREEN"| CIRC
    OPP -->|"Server-Validated Claim"| QM["QuestManager & QuestGraphEngine (DAGs)"]
    QM -->|"Immediate / Delayed Consequences"| DEL["DelayedConsequenceSavedData & WorldHistoryService"]
    DEL -->|"Notable & Era Records"| HIST["WorldHistorySavedData (mcaquests_world_history)"]
    QM -->|"QuestLog & Graph State"| SYNC["WorldAffairsSync (Protocol 24 S2C)"]
    HIST --> SYNC
    SYNC -->|"UI & ClientApi Views"| UI["4-Tab Quest Book UI (Log / Opportunities / Journal / Chronicle)"]
```

---

## Data Ownership Matrix

| Domain | Authoritative Mod (When Installed) | MCA: Quests Behavior | Fallback When Absent |
| :--- | :--- | :--- | :--- |
| Villager identity, family tree, hearts, traits, personality, mood, genetics gender | **MCA Reborn** (Required) | Read via `McaBinding` / `McaHandles`; heart deltas applied via validated API hooks | Mandatory runtime dependency |
| Needs, shift schedules, buildings, spirit, calendar, roots, chronicles | **Townstead** (Optional) | Typed `api.v1` (`0.8.0+`) / reflective (`0.7.x`) adapters feed objectives & chronicles | Townstead packs pause safely |
| Guilds / organizations, kingdom realms, trade routes, faction standing | **MCA: Kingdoms** (Optional, `1.20.1` Forge & `1.21.1` NeoForge) | Reflective bridges (`KingdomNarrativeBridge`, `GuildOrganizationProvider`, `ExternalContractApi`) | Standalone reputation & merchants |
| Incident profiles, village standing & villager opinion | **MCA: Reputation** (Optional) | Canonical standing delegated; quest/narrative outcomes emit incident updates | Built-in `QuestReputationSavedData` |
| Wanted warrants, custody & jail sentences | **MCA: Crime** (Optional) | Refuses wanted players per config, pauses timers in jail, forwards crime/arrest narrative events | Crime gates skipped safely |
| Monarch, allegiance, court roles, interregnums | **MCA Capitals** (Optional) | Polled via `CapitalsCompat` every `pollIntervalTicks` | Capital packs skipped cleanly |
| Player RPG skills & classes | **Runic Skills / Runic Classes** (Optional) | Read & XP-awarded via `ProfessionSkillProvider` (`skill_training`, `SkillCheckSpec`, `negotiate_agreement`) | Hearts/vanilla XP fallback |
| Craftsmanship quality & maker provenance | **Immersive Series / RPG Lore / SPI** (Optional) | Multi-mod NBT & `ItemQualityAdapter` inspection in `ItemQualityRegistry` | Vanilla condition & enchantment check |
| Emergent circumstances, opportunities, DAG quest state, history | **MCA: Quests** (Self) | Owned across overworld `SavedData` & `PlayerQuestData` schema v2 | N/A |

---

## Persistent Storage Layout

All world-wide data resides in Overworld `DimensionDataStorage` (`<world>/data/*.dat`) using `schema_version` tags and corrupt-entry quarantine handling:

| SavedData ID (`DATA_NAME`) | Class | Schema | Bounds / Eviction Policy |
| :--- | :--- | :---: | :--- |
| `mcaquests_circumstances` | `CircumstanceSavedData` | `1` | Capped by `maxActiveCircumstancesGlobal` (`128`) & per-settlement (`6`); terminal records pruned periodically |
| `mcaquests_opportunities` | `OpportunitySavedData` | `1` | Capped by `maxActiveOpportunitiesPerSettlement` (`8`) scaled by density; terminal opportunities pruned |
| `mcaquests_narrative_events` | `NarrativeEventSavedData` | `1` | Stores only `persistAcrossReload = true` undrained events; expired entries purged on load |
| `mcaquests_delayed_consequences` | `DelayedConsequenceSavedData` | `1` | `MAX_PENDING = 1024`; oldest due entries evicted under saturation |
| `mcaquests_npc_profiles` | `NpcProfileSavedData` | `1` | Lazily populated on interaction/completion; expired motivations pruned automatically |
| `mcaquests_npc_autonomy` | `NpcAutonomySavedData` | `1` | Holds active NPC endeavors; completed entries pruned after each autonomy cycle |
| `mcaquests_world_history` | `WorldHistorySavedData` | `1` | Bounded at `maxWorldHistoryRecords` (`512`); older low-significance records fold into settlement era summaries |
| `mcaquests_situations`, `mcaquests_projects`, `mcaquests_escort_holds`, `mcaquests_villager_professions`, `mcaquests_pending_hearts`, `mcaquests_dead_givers`, `mcaquests_content_outages`, `mcaquests_townstead_signals`, `mcaquests_capitals_signals` | Core `1.x` stores | Existing | Preserved unchanged for full `1.9.x -> 2.0.0` save continuity |

Per-player quest data upgrades cleanly to `PlayerQuestData.SCHEMA_VERSION = 2` (stored via Forge Capability `mcaquests:player_quests` on `1.20.1` Forge or `neoforge:attachments` on `1.21.1` NeoForge), writing new fields (`knowledge_flags`, `profession_recognition`, `apprenticeships`, `trade_agreements`, `reward_tokens`, and optional `ActiveQuest.graphState`) only when populated.

---

## Threading, Synchronization & Network Boundaries

- **Server-Thread Discipline:** `NarrativeApi` mutation calls verify `server.isSameThread()`. Off-thread callers throw `IllegalStateException` rather than mutating `SavedData` or `PlayerQuestData` asynchronously.
- **Scoped Syncing:**
  - `WorldAffairsSync` sends `S2CSyncWorldAffairsPacket` (`MAX_CIRCUMSTANCES = 32`, `MAX_OPPORTUNITIES = 48`, `MAX_CHRONICLE = 48`) prioritized by settlements the player has standing in or is near (`256` blocks) without exposing future `QuestGraphDefinition` outcome tags.
  - `ProjectManager#syncRelevantProjects` targets only project participants, players with open `ProjectMenuSessions`, and players within `256` blocks of an active project's anchors — avoiding global player broadcasts on unrelated project updates.
- **Channel Protocol `"24"`:** Registers `40` packet channels/payloads (adding packets `33..39`: `S2CSyncWorldAffairsPacket`, `C2SRequestWorldAffairsPacket`, `C2SAcceptOpportunityPacket`, `C2SSelectQuestChoicePacket`, `S2CNarrativeNotificationPacket`, `S2COpenNoticeBoardPacket`, `S2CReturnSummaryPacket`) over `QuestNetwork`.
- **Runecraft Living Economy & Civic Modules:** `BusinessClockSavedData` (monotonic day clock), `RegionalSimulationEngine` (0 chunk tickets, 3-LOD simulation + `O(deg)` routes), `SettlementRegistrySavedData` + `OrderSettlementLedger` (single-owner `DeliverySettledReceipt`, `PendingTransferJournal` crash recovery, `ArbitrageGuard`, zero-menu `SpotDeliveryBridge`), `EpistemicLedgerSavedData` (3-tier provenance + 6-step `NarrativeDialogueComposer`), `LegalCaseRecord`/`JurisdictionJailResolver`/`ProofExonerationService`, `HeirloomLedgerSavedData`, `WorkshopCircleService`, `ShopCounterService`, `DisciplineVerbRegistry`, `FieldworkDiscoverySavedData`, `GovernanceAuthorityResolver`/`BlockPermissionGuard`/`CouncilProposalSavedData`, `ChronicleCausalGuard`/`ChroniclePerspectiveRenderer`/`ReturnSummaryService`, 4-way succession controllers, `TraditionsFestivalService`, and physical `mcaquests:notice_board` + 3 `ModSounds` cues.

---

## Related Guides

- [Circumstances, Director & Emergent Narrative](CIRCUMSTANCES_AND_NARRATIVE.md)
- [Event & Consequence Contracts](EVENT_AND_CONSEQUENCE_CONTRACTS.md)
- [Public Java & Client Integration API](INTEGRATION_API.md)
- [Save & Datapack Migration (2.0.0)](MIGRATION_2_0.md)
