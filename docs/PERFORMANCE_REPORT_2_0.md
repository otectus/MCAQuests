# MCA: Quests 2.0.0 Performance & Scalability Report

All benchmarks were measured under `NarrativePerformanceBenchmarkTest` (offline JUnit execution in the NeoForge `1.21.1` workspace, Java `21`) with production tick-budget defaults active (`maxEventsPerTick = 32`, `maxCircumstancesEvaluatedPerCycle = 16`, `maxAutonomyActionsPerCycle = 6`, `maxWorldHistoryRecords = 512`).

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
- **`WorldAffairsSync#buildSnapshot`:** Filters live circumstances and opportunities to settlements in the player's current dimension, settlements where the player has standing or an active quest, or claimed opportunities — never flooding clients with unrelated distant worlds.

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
- Cross-check in-game counters immediately via `/mcaquests narrative stats` (microsecond min/avg/max cycle timings + event bus queue/drop metrics) or export JSON telemetry with `/mcaquests narrative export`.
