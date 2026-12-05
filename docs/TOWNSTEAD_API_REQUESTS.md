# Requests to Townstead from MCA: Quests

Townstead (AetherianArtificer) is a third-party mod; MCA: Quests adapts to it and never ships changes to it.
This lists what MCA: Quests 1.8.2 could not build, or could only build weaker, against Townstead 0.8.0's
public `api.v1` (commit `c0c1634`, API version 1 revision 2), and the smallest public addition that would let
it. Each item says what MCA: Quests does today instead, so nothing here is a dependency: every feature that
needs one of these stays unavailable until a Townstead release publishes it, and is then bound behind its own
capability.

## 1. The MCA: Quests page of Townstead's journal

`client/gui/quest/adapter/McaQuestsProvider` is Townstead's code. Against MCA: Quests 1.8.2 it already gets
quest descriptions (it asks a log entry for `description()`, which now exists) and refreshes when the archive
changes. To show the rest, it would need to change:

- **Read `dev.otectus.mcaquests.api.client.McaQuestsClientApi`** when present (reflectively, as now), keeping
  the current path for older MCA: Quests. It gives immutable views with stable keys: `ClientQuestView`
  (`instanceKey`, description, giver, chain, `state` = `READY`/`ACTIVE`/`SUSPENDED`/`TARGET_LOST`, the
  suspension reason, deadline, contextual help, objectives, reward lines, tracked), `ClientArchiveView`
  (`archiveKey` = the quest id) and `ClientProjectView`.
- **Change token.** `QuestLedgerService` compares `changeToken()` by identity. `McaQuestsClientApi.revision()`
  is built for exactly that: the same object until something the views show changes, then one new object.
  (`revisionNumber()` is the same revision as a value.)
- **States.** Map `SUSPENDED` to a paused row with its reason and no progress counter, `READY` to "ready to
  hand in", `TARGET_LOST` distinctly; keep `ClientObjectiveView.handover()` `DELIVERED` apart from goods merely
  carried (`carried()`), and `SHOW_*`/`SHOWN` (proof only, nothing taken) apart from both.
- **Stable keys.** Key active rows by `instanceKey` and archive rows by `archiveKey`, not by list index and
  title hash, so pins survive a resync and the same quest from two givers is two rows.
- **Open in MCA: Quests.** `openQuestLog(instanceKey)` opens the log scrolled to that quest and returns to the
  calling screen when closed; `track(instanceKey)` / `untrack()` send MCA: Quests' own tracking request.
- **Labels.** Translate "Quest giver", "Ready to turn in", "Waiting for an optional integration", "Completed
  N times" instead of English literals.

MCA: Quests keeps everything the current provider reflects on unchanged, and a test pins it.

## 2. A durable order and production record

`OrderSnapshot.index` is a list position and `WorkCompletedEvent` names no order, worksite, event id or output
stack, so "this order produced 32 loaves" cannot be proven. MCA: Quests offers only "an order is configured"
(`townstead_order_configured`) and "this much work was done" (`townstead_work_completed`, counted in work
events). Requested: a durable order id on `OrderSnapshot`; on `WorkCompletedEvent` (or a new event) the worksite
id, the order id when the work was for an order, the output stack, and a stable event id; and, for crash-safe
counting, a per-order fulfilled counter readable through `WorkApi`.

## 3. Product-aware stock counts with coverage

`WorkApi.countItem` / `countTag` count by id only (no potion or component variants) and answer `0` for an empty
store, unloaded storage and a caught error alike, with nothing about how much of the village was seen.
MCA: Quests therefore treats a zero as "no evidence" and never claims a shortage or a complete census.
Requested: a count by item predicate or exact stack, returning a structured result -- count, containers
counted, containers known but not loaded, and whether the read failed.

## 4. Idempotent Chronicle emission

`ChroniclesApi.emit` increments its counter itself and can return empty when no template wrote a story, and it
has no idempotency key, so a retried emission can count twice. MCA: Quests offers each completion receipt once
and acknowledges it whatever the answer (best effort, documented as such). Requested: an
`emitOnce(consumerId, idempotencyKey, ...)` that records the key with the story or the counter, so a consumer
can retry safely.

## 5. A building-tracker entry point

Townstead 0.8.0's building tracker would be the natural destination for a "show building requirements" action,
but `TownsteadClientApiV1` has no method to open it, and reflecting into GUI constructors is not stable
integration. MCA: Quests uses its own location guidance instead. Requested: a client method that opens the
tracker for a village and, optionally, a building family.

## 6. Snapshots for clothing, aspects, personas and rebirth

No public snapshot exists for a villager's outfit, livery or Curios slots; for vampirism or werewolf state; for
persona and authored-story identity, state and lifecycle; or for rebirth identity mapping. A root id alone does
not prove an aspect or an infection. MCA: Quests offers none of these as objectives or prerequisites. Requested,
each separately: an equipment snapshot; an aspect/provider-state snapshot; a persona/story identity and
lifecycle (with events); a rebirth event mapping old to new identity.

## 7. Smaller things

- **Rank names as components.** `ProfessionSnapshot.levelNames()` are strings resolved in the server's language,
  so a client in another language sees the server's words. A parallel list of `Component`s would fix it.
- **Settings at load.** `WorldSettingsChangedEvent` is not posted when a world loads, so every consumer must
  read the settings itself at start and on world change. Documenting that, or posting an initial event, would
  save every consumer from discovering it.
- **Refuel source.** `VillagerRefueledEvent` names the item but not where it came from (inventory, storage,
  served meal), so a quest cannot credit "your food was eaten". MCA: Quests describes such tasks as community
  recovery instead.
- **Revision numbers.** The prerelease reported revision 4 and 0.8.0 reports revision 2. MCA: Quests probes
  methods rather than comparing revisions; a note in `docs/API.md` that revisions restarted at the release would
  stop other consumers gating on `>= 4`.
