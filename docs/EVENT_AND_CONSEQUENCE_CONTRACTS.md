# Event Architecture & Consequence Contracts (`2.0.3`)

`NarrativeEventBus` provides bounded, deduplicated, loop-safe event routing for internal systems (`MCA: Quests` `2.0.3` on `1.20.1` Forge & `1.21.1` NeoForge) and optional companion mods (`MCA Reborn`, `Townstead`, `MCA: Kingdoms` on `1.20.1` Forge & `1.21.1` NeoForge, `MCA: Reputation`, `MCA: Crime`, `MCA Capitals`, `MCA: Mob Compatibility`, `Runic*`, `Immersive*`).

---

## 1. Event Guarantees & Safeguards

| Safeguard | Mechanism & Exact Thresholds (`NarrativeEventBus`) |
| :--- | :--- |
| **Loop & Recursion Protection** | Rejects synchronous dispatch recursion at `DISPATCH_DEPTH >= MAX_RECURSION_DEPTH` (`4`) with `PublishOutcome.REJECTED_RECURSION`. |
| **Correlation Chain Cycle Break** | Tracks `(correlationId -> sourceModId\|typeId)` signatures and hop counts across up to `CORRELATION_CAP = 512` IDs; rejects chains exceeding `MAX_CORRELATION_HOPS = 12` or re-entering an already visited `(sourceModId, typeId)` signature with a non-null `causeEventId` (`REJECTED_LOOP`). |
| **Idempotent Deduplication** | Keys recent events by `typeId\|dedupeKey` across an LRU ring of `DEDUPE_RING_CAP = 1024` entries within each type's `dedupeWindowTicks` (`100..2400` ticks), returning `DEDUPLICATED`. |
| **Queue Capacity & Backpressure** | Bounds `PENDING` at `MAX_QUEUE_CAPACITY = 512`. Under saturation, `authoritative = true` events preempt the oldest non-authoritative entry; otherwise excess events return `DROPPED_BACKPRESSURE` rather than stalling server ticks. |
| **Tick Budget & Reload Safety** | Drains at most `maxEventsPerTick` (`32` default) per tick on the server thread. Types marked `persistAcrossReload = true` save to `mcaquests_narrative_events` until drained and purge expired events cleanly on reload (`isExpiredAt`). |

---

## 2. Built-in Event Types (`NarrativeEventTypes`)

Every event defines a schema version (`1`), default category, TTL (ticks), dedupe window (ticks), reload persistence flag, and optional auto-circumstance mapping (`opensCircumstance -> defaultCircumstance`):

| Event ID | Category | TTL (Ticks) | Dedupe Window | Persist | Default Circumstance (When Auto-Opened) |
| :--- | :--- | :---: | :---: | :---: | :--- |
| `mcaquests:settlement_founded` | `migration` | `24000` | `1200` | `true` | — |
| `mcaquests:settlement_expanded` | `infrastructure` | `24000` | `1200` | `true` | — |
| `mcaquests:settlement_damaged` | `infrastructure` | `48000` | `600` | `true` | `mcaquests:damaged_infrastructure` |
| `mcaquests:settlement_shortage` | `resource_shortage` | `48000` | `1200` | `true` | `mcaquests:resource_shortage` |
| `mcaquests:trade_disrupted` | `economy` | `48000` | `1200` | `true` | `mcaquests:disrupted_trade_route` |
| `mcaquests:caravan_attacked` | `conflict` | `48000` | `600` | `true` | `mcaquests:disrupted_trade_route` |
| `mcaquests:npc_injured` | `health` | `24000` | `600` | `false` | `mcaquests:injured_villager` |
| `mcaquests:npc_died` | `family` | `48000` | `200` | `true` | `mcaquests:family_difficulty` |
| `mcaquests:npc_married` | `social` | `24000` | `1200` | `true` | `mcaquests:community_celebration` |
| `mcaquests:npc_profession_changed` | `profession` | `24000` | `200` | `false` | — |
| `mcaquests:npc_migrated` | `migration` | `24000` | `1200` | `true` | `mcaquests:refugee_arrival` |
| `mcaquests:crime_committed` | `crime` | `48000` | `400` | `true` | `mcaquests:criminal_activity` |
| `mcaquests:criminal_apprehended` | `crime` | `24000` | `400` | `true` | — |
| `mcaquests:leadership_changed` | `politics` | `48000` | `1200` | `true` | `mcaquests:political_instability` |
| `mcaquests:war_declared` | `conflict` | `72000` | `1200` | `true` | `mcaquests:military_conflict` |
| `mcaquests:peace_established` | `politics` | `48000` | `1200` | `true` | `mcaquests:community_celebration` |
| `mcaquests:construction_completed` | `infrastructure` | `24000` | `600` | `true` | — |
| `mcaquests:artifact_discovered` | `scholarship` | `48000` | `1200` | `true` | `mcaquests:academic_discovery` |
| `mcaquests:profession_milestone` | `profession` | `24000` | `600` | `false` | `mcaquests:professional_ambition` |
| `mcaquests:relationship_changed` | `social` | `24000` | `600` | `false` | — |
| `mcaquests:religious_celebration` | `religion` | `48000` | `2400` | `true` | `mcaquests:religious_celebration` |
| `mcaquests:harvest_failed` | `food_supply` | `48000` | `2400` | `true` | `mcaquests:failed_harvest` |
| `mcaquests:ruin_discovered` | `exploration` | `48000` | `2400` | `true` | `mcaquests:discovered_ruins` |
| `mcaquests:quest_completed` | `social` | `12000` | `100` | `false` | — |
| `mcaquests:quest_failed` | `social` | `12000` | `100` | `false` | — |
| `mcaquests:circumstance_opened` | `custom` | `12000` | `100` | `false` | — |
| `mcaquests:circumstance_escalated` | `custom` | `12000` | `100` | `false` | — |
| `mcaquests:circumstance_progressed` | `custom` | `12000` | `100` | `false` | — |
| `mcaquests:circumstance_resolved` | `custom` | `12000` | `100` | `false` | — |
| `mcaquests:mobcompat_character_surrendered` | `conflict` | `24000` | `200` | `true` | — |
| `mcaquests:mobcompat_character_redeemed` | `social` | `48000` | `200` | `true` | — |
| `mcaquests:mobcompat_surrender_broken` | `conflict` | `24000` | `200` | `false` | — |

*(Total: `32` built-in `NarrativeEventTypes`; branching terminal failure nodes also fire `QuestFailedEvent.Reason.GRAPH_FAILED`.)*

---

## 3. Event Provenance & Authority Contract

1. **Authoritative Companion State:** Companion mods calling `NarrativeApi.publishEvent(...)` should set `authoritative = true` and their own `sourceModId`. When translating an authoritative event into a `Circumstance`, `NarrativeDirector` assigns `CircumstanceProvenance.EXTERNAL_SIMULATION` (for companion mods) or `OBSERVED_WORLD` (for verified world events).
2. **Feedback Prevention Across Mods:** External listeners reacting to `NarrativeEventPublishedEvent` or `CircumstanceEvent` must pass the incoming `correlationId` and `eventId` (as `causeEventId`) if emitting follow-up events, and must ignore events whose `sourceModId` equals their own consumer ID unless intentionally refining distinct phases.
3. **Never Duplicate External Systems:** External crime incidents, kingdom treaties, or Townstead shortages remain authoritative inside their originating mod. `MCA: Quests` listens cleanly (`ReflectiveEvents`, `KingdomNarrativeBridge`) and exposes `ExternalContractApi` / `WorldCircumstanceContributor` without copying or overwriting authoritative ledgers.

---

## 4. Immediate & Delayed Consequence Contracts (`NarrativeConsequenceSpec`)

Graph node entry, `NarrativeChoice` selection, `BranchTransition`, and `mcaquests:narrative_consequence` rewards apply `NarrativeConsequenceSpec`:

- **Immediate (`delay_ticks <= 0`):** Applies right away on the server thread during quest progression or choice commit.
- **Delayed (`delay_ticks > 0`, hardened in `2.0.3`):** Persisted atomically in `DelayedConsequenceSavedData` (`mcaquests_delayed_consequences`, non-evicting `1,024`-entry capacity pre-check — never drops oldest pending entries). Tracks `WorldState` (`PENDING`, `APPLIED`, `FAILED`) separately from `personalDone` so world effects execute once on schedule while personal effects (`reputation_delta`, `knowledge_flag`, `message_key`) deliver cleanly upon player login and are deduplicated by `PlayerQuestData.consequence_receipts`.
- **Supported Effects:**
  - `circumstance_progress_delta` / `circumstance_severity_delta` (non-terminal updates emit `mcaquests:circumstance_progressed`; `+ outcome_tag` resolves matching circumstance when severity `<= 15` or progress `>= 100`)
  - `reputation_delta` (routed through `QuestReputation`, delegating to `MCA: Reputation` when canonical)
  - `history_category` (records a `HistorySignificance.NOTABLE` `VERIFIED_FACT` via `WorldHistoryService`)
  - `knowledge_flag` (unlocks persistent player knowledge flag)
  - `follow_up_archetype` (enqueues or boosts follow-up emergent opportunity generation)
  - `message_key` (notifies online participant respectfully of delayed outcome)
- **Reward Idempotency, Ledger & Realism (`RewardEconomyGuard` + `RewardGrantLedger`, `2.0.3`):** `RewardEconomyGuard.runGuarded` executes external/currency payouts through `RewardGrantLedger` (`reward_grants` alongside legacy `reward_tokens`), recording explicit `UNPAID` vs `UNCERTAIN_EXTERNAL` (`REVIEW`) failure outcomes so `/mcaquests rewards retry` never double-pays uncertain external transfers while preserving a non-evicting held-reward queue. Currency and recognition quantities remain clamped by giver profession when `enforceRewardRealism = true`.
- **Order Settlement Receipts (`OrderSettlementLedger.ReceiptPage`, `2.0.3`):** `pollReceiptsSince(cursor, limit)` returns `Status.OK` when all receipts after the cursor remain in history or `Status.GAP` when pruning evicted intermediate entries, letting companion consumers resync explicitly instead of silently missing settlements.
