# Circumstances, Narrative Director & Emergent Storytelling

MCA: Quests (`2.0.0`–`2.0.3`) separates **what is happening in the world** (`Circumstance`), **what a player can get involved in** (`QuestOpportunity`), and **how an accepted quest unfolds** (`QuestDefinition` + optional `QuestGraphDefinition`).

---

## 1. World Circumstance Lifecycle

A `Circumstance` represents a persistent settlement, NPC, regional, or faction condition saved in `mcaquests_circumstances`.

### Provenance Classification (`CircumstanceProvenance`)

Every circumstance carries an immutable provenance origin indicating truth authority:

- `OBSERVED_WORLD` — Authoritative state observed directly in Minecraft/MCA world data (e.g., low village food, villager injury/death, raid).
- `EXTERNAL_SIMULATION` — Authoritative state pushed or validated by an integrated companion mod (e.g., MCA: Kingdoms, MCA: Crime, Townstead).
- `GENERATED_NARRATIVE` — Procedurally spawned story catalyst, subject to contradiction evaluators before activation.

### Contradiction Protection

In `CircumstanceManager.openOrUpdatePure(...)`, `GENERATED_NARRATIVE` settlement circumstances execute built-in and SPI contradiction checks:
- Built-in checks reject `"surplus_food"` / `"food_shortage"` / `"failed_harvest"` when `McaCompat.getVillageFoodCount(level, villageId)` reports `>= 64`, and reject `"no_active_raid"` when no raid is active near the village center.
- Any registered `WorldCircumstanceContributor` can veto a generated circumstance via `contradictionReason(server, typeId, dimension, settlementId)`.
- Authoritative updates upgrade matching non-authoritative circumstances rather than spawning parallel conflicting entries.

### States & Escalation (`CircumstanceStatus`)

1. **Live states (`isLive() == true`):** `EMERGING`, `ACTIVE`, `ESCALATING`, `RESOLVING`.
2. **Terminal states (`isTerminal() == true`):** `RESOLVED`, `EXPIRED`, `RETIRED`.

When `enableCircumstanceEscalation = true`, unresolved live circumstances check stage transition rules defined in `circumstances/*.json` (`from_stage`, `to_stage`, `min_elapsed_ticks`, `min_severity`, `severity_delta`, `urgency_delta`, `consequence_tags`) and emit `CircumstanceEvent.Escalated` / `CircumstanceEvent.Resolved` on resolution or expiry. As of `2.0.3`, non-terminal progress updates publish `mcaquests:circumstance_progressed` rather than prematurely emitting `mcaquests:circumstance_resolved`.

---

## 2. The Narrative Director & Weighting

`NarrativeDirector` runs in two staggered rhythms on the server tick thread:

1. **Every server tick (`tick(MinecraftServer)`):** Drains up to `maxEventsPerTick` (`32`) queued events from `NarrativeEventBus` and fires up to `16` due entries from `DelayedConsequenceSavedData`.
2. **Independent maintenance deadline (`1200` ticks):** Runs opportunity expiry and claim-binding cleanup on its own monotonic schedule regardless of `narrativeCycleIntervalTicks`, so raising the director interval never stalls expiry maintenance (`2.0.3`).
3. **Every `narrativeCycleIntervalTicks` (`200` ticks = 10s):** Processes up to `maxCircumstancesEvaluatedPerCycle` (`16`) live circumstances round-robin across `evaluationCursor`, evaluates eligible `story_archetypes/*.json`, enforces live-only opportunity caps and persisted `archetype_cooldowns` in `OpportunitySavedData` (negative `cooldown_ticks` are rejected at datapack load), spawns bounded `QuestOpportunity` records, and every `npcAutonomyIntervalTicks` (`600` ticks = 30s) invokes `NpcAutonomyEngine` up to `maxAutonomyActionsPerCycle` (`6`).

### Multi-Factor Narrative Weighting (`NarrativeWeights`)

Every archetype candidate is scored across 13 normalized axes + lifestyle scaling, recorded in `OpportunityTrace` for `/mcaquests narrative trace`:

- Local need severity (`0.7` – `1.8`)
- NPC motivation match (`1.35` / `0.95`)
- Settlement condition match (`1.15` / `0.75`)
- Player profession interest (`1.25` aligned / `0.85` discovery-eligible)
- Skills & class alignment (`1.20` / `0.95`)
- Existing villager hearts (`1.30` at `>= 50`, `1.12` at `>= 15`)
- Village reputation (`1.25` at `>= 150`, `1.10` at `>= 25`)
- Historical callback continuity (`1.30` / `1.0`)
- Direct circumstance match (`1.50` / `0.80`)
- Urgency (`0.85` – `1.50`)
- Geographic proximity (`1.15` within `64` blocks, `0.75` beyond `256` blocks)
- Variety / repetition decay (`0.65 ^ recentSameArchetypeCount`)
- Unresolved story saturation (`0.75` when `> 6` unresolved stories)
- Lifestyle config balance (`nonCombatOpportunityWeight = 1.15`, `combatOpportunityWeight = 1.0`)

`MINIMUM_DISCOVERY_FLOOR = 0.25` guarantees that unfamiliar professions, non-combat lifestyles, and novel story archetypes can never be multiplied down to zero.

---

## 3. Dynamic Quest Opportunities

An opportunity (`QuestOpportunity`) connects a parent `Circumstance` to a concrete playable `QuestDefinition`:

| Property | Values / Semantics |
| :--- | :--- |
| **Ownership (`OpportunityOwnership`)** | `personal`, `shared_cooperative` (up to `maxParticipants`, default `maxCooperativeParticipants = 4`; additional players may **Join** while `IN_PROGRESS` until full), `settlement_exclusive`, `faction_exclusive`, `competitive` |
| **Discovery (`DiscoveryChannel`)** | `direct_offer` (villager menu), `conversation` (chat/informal prompt), `noticeboard` (Opportunities UI), `correspondence` (mail/commissions), `exploration` (ruin/field discovery, withheld from board until explored), `autonomous_rumor` |
| **Claim Integrity (`2.0.3`)** | Server-side `OpportunityEligibility` evaluates `canClaim` / `claimBlockedReasonKey`, enforces optimistic `revision` matching on `C2SAcceptOpportunityPacket`, persists `claim_bindings` (`player -> (questId, giverUuid)`), and reconciles `COMPLETE`, `FAIL`, `ABANDON`, and `EXPIRE` uniformly through `onQuestTerminal`. |
| **Competing Siblings** | Assigning the same `competing_group` retires rival opportunities cleanly as soon as an exclusive/competitive claim wins. |
| **Dynamic Retirement** | When a parent circumstance resolves (by player action, another villager, or autonomous NPC action) or expires, linked `AVAILABLE` opportunities automatically transition to `RETIRED`; expired opportunities with active claimants remain protected until those claimants finish. |

---

## 4. Branching Quest Graphs (`QuestGraphEngine`)

Quests may declare an optional `narrative.graph` (`QuestGraphDefinition`) structured as a validated Directed Acyclic Graph (iterative cycle detection, terminal reachability, `128`-char UTF-16 node/choice ID limits via `QuestWireLimits`, and strict enum validation in `QuestGraphDefinition#validate` at datapack reload):

- **Execution modes (`NodeExecutionMode`):** `sequential`, `parallel`, `optional_side`.
- **Objective completion modes (`ObjectiveMode`):** `all`, `any` (`required_count`), `weighted`.
- **Player choices (`NarrativeChoice`):** Surfaced dynamically in `QuestDetailScreen` (`C2SSelectQuestChoicePacket`, bound to `expectedNodeId` in Protocol `"25"` so stale clicks on earlier nodes are rejected cleanly), optionally gated on `QuestCondition` or `SkillCheckSpec` (`check_mode`: `require` or `advantage`).
- **Dynamic substitutions (`ObjectiveSubstitutionRule`):** Automatically swaps active objectives when linked circumstance status/type or quest conditions shift mid-quest (for example switching from urgent relief to post-crisis recovery).
- **Outcomes (`OutcomeKind`):** `none`, `success`, `partial_success`, `negotiated`, `failure`, `abandoned`. Terminal `failure` nodes or choices fail the active quest via `QuestFailedEvent.Reason.GRAPH_FAILED` rather than awarding completion payouts (`2.0.3`).
- **Non-destructive quarantine (`2.0.3`):** If a datapack reload removes a referenced graph node or quest graph definition, active player progress is quarantined in `ActiveQuest.graphRecovery` and restores automatically if the definition returns.

---

## 5. Bounded NPC Agency, Motivations & Rumors

### Motivations & Episodic Memories (`NpcMotivationEngine`)

`NpcMotivationEngine` lazily derives motivations from live MCA traits (adolescent -> `seek_apprenticeship`, smith/artisan -> `craft_masterwork_and_train`, merchant/ambitious -> `expand_venture`, kind/friendly -> `host_community_gathering`, etc.) at most once every `6000` ticks and records lasting `NpcMemoryEntry` trust deltas when players complete (`+15`), fail (`-5`), or abandon (`-12`) quests.

### Bounded NPC Autonomy (`NpcAutonomyEngine`)

- Prefers external physical delegates (`NpcAutonomyDelegate`) when loaded (`SimulationMode.PHYSICAL_DELEGATED`).
- Otherwise schedules deterministic `NpcEndeavor` timers (`SimulationMode.ABSTRACT_OFFSCREEN`) gated on `offscreenTimeMode` (persisting `elapsed_eligible`, `last_sample`, and `was_loaded` with zero forced chunk loads in all modes):
  - `pause_unloaded`: freezes endeavor progress while settlement anchor chunks are unloaded, resuming once loaded.
  - `elapsed_capped`: accrues bounded offscreen progress up to the configured cap while unloaded, preventing instant multi-day catch-up spikes.
  - `full_realtime`: advances unconditionally against server game time.
- On completion, `NpcAutonomyEngine` adjusts circumstance progress/severity cleanly without fabricating physical chest/inventory transfers or forced villager deaths.

### Knowledge-Scoped Dialogue & Chronicle History

- `NarrativeDialogueComposer` infers an NPC's epistemic scope (`DIRECT_WITNESS`, `SETTLEMENT_COMMON`, `PROFESSION_NETWORK`, `RUMOR_HEARSAY`, `FACTION_INTERNAL`, `UNKNOWN`):
  - `UNKNOWN` returns `"I haven't heard anything solid about that yet."` (`mcaquests.dialogue.narrative.unknown_inquiry`), never leaking distant or unverified facts.
  - `RUMOR_HEARSAY` wraps templated speech inside `mcaquests.dialogue.narrative.rumor_frame` (`"Word around town is that %s"`).
- `WorldHistoryService` writes significance-filtered (`historySignificanceThreshold`) `HistoricalRecord` entries distinguishing `VERIFIED_FACT` vs `RUMOR` / `UNCERTAIN` and forwards them to registered `WorldChronicleProvider` integrations (such as Townstead Chronicles or a future Runic Chronicles mod).
