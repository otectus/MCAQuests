# MCA: Quests 2.0.3 Performance & Scalability Report

Baseline narrative benchmarks below were measured under `NarrativePerformanceBenchmarkTest` (offline JUnit execution in the NeoForge `1.21.1` workspace, Java `21`) with production tick-budget defaults active (`maxEventsPerTick = 32`, `maxCircumstancesEvaluatedPerCycle = 16`, `maxAutonomyActionsPerCycle = 6`, `maxWorldHistoryRecords = 512`), followed by `2.0.3` runtime/UI optimizations and live dedicated-server telemetry.

---

## 1. Verified Benchmark Results (`NarrativePerformanceBenchmarkTest`)

| Benchmark Scenario | Measurement (Observed) | Budget / Architectural Guard |
| :--- | :---: | :--- |
| **500 Villagers Lazy Trait/Motivation Pass** (`20` settlements x `25` NPCs) | **`1.93 ms`** | Lazy 6000-tick cooldown per villager (`NpcMotivationEngine#REDERIVE_INTERVAL_TICKS`) avoids per-tick scans |
| **5,000-Event Burst + Dedupe & Backpressure Drain** | **`26.13 ms`** (`512` queued, `4,488` dropped cleanly, `512` drained across budgeted passes) | `NarrativeEventBus.MAX_QUEUE_CAPACITY = 512`, LRU dedupe ring (`1,024`), authoritative preemption, `maxEventsPerTick = 32` |
| **Average Staggered Director Cycle** (`100` active circumstances across `20` settlements) | **`0.250 ms / cycle`** | Staggered `200`-tick interval + `evaluationCursor` evaluating at most `maxCircumstancesEvaluatedPerCycle = 16` per cycle |
| **Extended `35`-Day (`840,000` ticks) Autonomous & Compaction Sim** | **`14.19 ms` total** | Bounded `NpcAutonomyEngine` (`6` actions/cycle every `600` ticks), off-screen chunk safety, `WorldHistorySavedData` compaction at `512` records |
| **Combined Overworld `SavedData` NBT Size** (Circs + Opps + History + Profiles + Autonomy) | **`455,929 bytes`** (`~445.2 KB`) | Terminal pruning, era-summary compaction, optional field omission |
| **Worst-Case `S2CSyncWorldAffairsPacket` Wire Payload** (`32` circs + `48` opps + `48` chronicle records) | **`19,279 bytes`** (`~18.8 KB`) | Hard snapshot caps (`MAX_CIRCUMSTANCES = 32`, `MAX_OPPORTUNITIES = 48`, `MAX_CHRONICLE = 48`), scoped to player settlements |

---

## 2. Targeted Multiplayer Sync Optimization

- **`ProjectManager#syncRelevantProjects`:** Pre-`2.0.0` `ProjectManager` broadcast updates to every online player (`server.getPlayerList().getPlayers()`). `2.0.0` scopes project syncs strictly to:
  1. Recorded project participants / contributors,
  2. Players holding an open `ProjectMenuSessions` UI session, and
  3. Players within `256` blocks of an active project's anchor coordinates (`syncRelevantProjects`).
- **`WorldAffairsSync#buildSnapshot` & `2.0.3` Tick Coalescing:** Filters live circumstances and opportunities to settlements in the player's current dimension, settlements where the player has standing or an active quest, or claimed opportunities — never flooding clients with unrelated distant worlds. As of `2.0.3`, `WorldAffairsSync` coalesces dirty notifications onto a per-player dirty set flushed on server tick with a `4 ms` per-tick fairness budget (sending at most `1` snapshot per player per tick even during multi-event bursts).

---

## 2.5 `2.0.3` Runtime, Delivery & Client UI Optimizations

- **Coalesced `WorldAffairsSync`:** Collapses burst circumstance/opportunity mutations to `<= 1` `S2CSyncWorldAffairsPacket` per dirty player per tick within a `4 ms` fairness budget, continuing remaining dirty players on the next tick without frame spikes.
- **Bounded Pending Reward Flushing (`ItemRewardDelivery.flush`):** Bounds pending item delivery to `16` stack deliveries per call with fair round-robin alternation across queued quest entries so large backlogs cannot spike server ticks or starve later rewards.
- **`JournalLayoutKey` O(1) Client Layout Cache:** Keys Quest Log card wrapping on `(syncRevision, guiScalePercent, width, height, selectedKey, filterState, localeCode, reducedMotion, highContrast)` so unchanged client ticks execute `0` card re-wraps.
- **Opt-In Microsecond Telemetry (`enablePerfTelemetry`):** Disabled by default (`0` hot-path overhead); when enabled in `mcaquests-common.toml`, `/mcaquests debug perf [reset]` reports `WORLD_AFFAIRS_SNAPSHOT`, `GUIDANCE_WALK`, and client layout cache hit/miss rates.
- **Live Dedicated Server `GUIDANCE` Warm Timings (`2.0.3` verification):** Measured on headless dedicated servers running MCA Reborn with active quests:
  - **Forge `1.20.1` (`47.4.23`):** warm `GUIDANCE` walk avg `465 µs`, max `1,854 µs` (`< 2 ms`, `0` errors).
  - **NeoForge `1.21.1` (`21.1.250`):** warm `GUIDANCE` walk avg `458 µs`, max `1,949 µs` (`< 2 ms`, `0` errors).

---

## 3. Server-Thread & Chunk Safety

- No chunk loading (`getChunkNow` without load) is ever triggered by `NarrativeDirector`, `NpcAutonomyEngine`, or `WorldAffairsSync`.
- Under `offscreenTimeMode = "pause_unloaded"` (or `"elapsed_capped"`), unloaded settlements never force-load chunks or trigger synchronous neighbor structure searches during director cycles.

---

## 4. Profiling With Spark

On populated modpack servers (such as Runecraft RPG with `50+` settlements and multiple companion mods), verify live runtime budgets using Spark:

```text
/spark profiler start --thread * --timeout 60
```

Inspect hotspots for:
- `dev.otectus.mcaquests.narrative.director.NarrativeDirector.tick`
- `dev.otectus.mcaquests.quest.QuestProgressEvents`
- Cross-check in-game counters immediately via `/mcaquests narrative stats` (microsecond min/avg/max cycle timings + event bus queue/drop metrics), `/mcaquests debug perf` (when `enablePerfTelemetry = true`), or export JSON telemetry with `/mcaquests narrative export`.
