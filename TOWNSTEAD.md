# MCA: Quests × Townstead

**[Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead)** gives MCA villagers hunger,
thirst and tiredness, a shift schedule, a data-driven profession with experience and skills, and gives
each village a character built from what it has raised. This integration makes all of that into
something a quest can be *about*.

A farmer who has not eaten asks you for bread — and the bread goes into their inventory, where
Townstead lets them actually eat it, so the quest completes when they genuinely recover rather than
when you press a button. An apprentice asks you to stay while they work a real shift. A village asks
you to raise it a dock, and later notices it has become the kind of place that has one.

Everything here is **optional in both directions**. Without Townstead the types still register, so your
datapacks parse identically, the bundled content simply never becomes eligible, and nothing else about
MCA: Quests changes.

---

## Install

1. Install **MCA Reborn**, **MCA: Quests**, and **Townstead**. The declared range is
   `[0.7.5,0.9)`. **Townstead 0.8.0** (and **0.8.1+**) released for Forge 1.20.1; it requires
   MCA Reborn **7.7.1-beta.5+** (Modrinth), no longer needs Patchouli, and ships the public `api.v1`
   this integration binds through. Townstead's 0.8.x for NeoForge 1.21.1 has not been released ("tied to
   the new MCA:R"), so a NeoForge server runs **0.7.6**, through the reflective binding. 0.7.6 needs MCA
   in the older `forge.net.mca` layout and **Patchouli** — if the game will not start, check that first,
   it is the most common cause and has nothing to do with this integration.
2. Start the server. That is all — no configuration is needed.

Confirm it took with `/mcaquests compat townstead status`. On Townstead 0.8.0+ you want all twenty-five
capabilities; on 0.7.x, all fifteen that 0.7.x can offer — the ten that need 0.8's public API are listed
separately as "not offered by this Townstead", which is not a fault.

---

## How it works

MCA: Quests binds Townstead one of two ways, chosen once at startup from what the installed
Townstead ships.

**Typed, through Townstead's public API.** Townstead 0.8 and later ship a frozen, versioned
integration surface, `com.aetherianartificer.townstead.api.v1`. It names no MCA type anywhere, so
compiling against it can never link this mod to one MCA package layout. When that API is present
*and* this build carries the compiled-in typed adapter, the typed bridge binds. Since 1.8.2 each
capability is bound only when every `api.v1` method it stands on is present in the *installed*
Townstead: the methods are probed once at startup, a method whose only body is the API's permissive
default (a settings API that says every system is on) does not count, and a Townstead event this
build cannot subscribe to costs only the capability that needs it. API revision numbers are not
compared — Townstead's prerelease reported revision 4 and the 0.8.0 release reports revision 2 —
because a method either exists with the signature this build calls or it does not. Before 1.8.2
every capability reported bound whenever the API generation was 1. If the API is present but this build has no adapter (a `reflective-only`
build), or the installed Townstead speaks an API generation the adapter was not written for, or the
typed bridge's own start-up throws, the integration is **disabled** with the reason and stops
there — it is never handed to the reflective binding instead, because that binding was written
against 0.7.x internals and would bypass the API's write policy.

**Reflective, for Townstead 0.7.x.** When the installed Townstead ships no `api.v1` at all, every
member is looked up by name at runtime, and what bound is reported as **capabilities** rather than
as a single yes-or-no. If a Townstead update moves one internal method, only the feature that needed
it stops working, and only the quests that declared it suspend.

`/mcaquests compat townstead status` prints a "Bound through: …" line saying which path is live —
`reflective`, `api-v1`, or `disabled: <reason>` — and the typed path reports its variant as
`api-v1-r<revision>`, beside Townstead's own version string.

**A capability that breaks is a capability that is gone (1.8.2).** If a Townstead update moves a
method the typed bridge calls, the JVM's `LinkageError` is caught where it happens, the method is
named once in the log and in `status`, it is not called again, and exactly the capabilities that
stand on it are withdrawn — which turns `FULL` into `PARTIAL`, withholds new offers that need them,
and pauses accepted quests that read them, with their progress kept. Before 1.8.2 the method was
logged and the capability kept being reported bound.

On the typed path, every write this mod makes is attributed to the source `mcaquests:quests`, which
a server can refuse per-source in Townstead's own `<world>/serverconfig/townstead-server.toml`
(`[api] deniedWriteSources = ["mcaquests"]`); a refused write comes back as a failed reward, never a
silent success. The numbers a mutation reports — requested, applied, before, after — mean the same
thing on both paths, on the axis the caller spoke in: a fatigue mutation reports fatigue even though
Townstead's own API only speaks energy.

**Events, on the typed path only.** Townstead's own events replace the matching scans the moment
they happen: a villager's collapse, a profession tier rise, a life-stage crossing, a village's spirit
tier or identity change, a building established or upgraded, and a calendar day rollover. A villager's
recovery is never a signal by itself — it only re-arms the collapse, so the next one is news again —
and a villager's death is never a signal either, only forgetting that villager's baselines so they are
not compared against again. Each signal is checked against the same persisted baselines the polling
scan uses, so an event and a scan seeing the same moment — in either order, or the same event
delivered twice — produce exactly one signal; when no baseline exists yet, the event's own
before/after decides what changed. Events honour the same gates the scan does (situations on,
Townstead content on, the bridge bound with the capability the signal needs, a loaded definition that
wants it) and are filed under the villager's MCA home village exactly as the scan files residents, so
a villager with no home village produces no signal either way. A calendar rollover only reaches the
villages a scan would have visited that pass (nearest to each online player, capped by
`maxVillagesPerPass` under `[compat.townstead]`). The scans keep running regardless — for need crises
and schedule streaks, which have no event, and as the safety net for everything else.

| Capability | What it unlocks |
|---|---|
| `READ_VILLAGER` | Identity, life stage, age, personality, fertility, heritage |
| `READ_NEEDS` | Hunger, thirst, energy, collapse |
| `READ_SCHEDULE` | Shift mode and template, what they are doing versus what was planned |
| `READ_PROFESSION` | Profession id, tier and experience |
| `READ_PROFESSION_SPEC` | The progression **track** behind a profession: how many tiers exist, the XP ceiling, and whether it advances at all |
| `READ_SKILL_REGISTRY` | Proving a skill id exists before a condition tests it or a reward teaches it |
| `READ_CALENDAR` | World day, season, weekday, calendar profile |
| `READ_BUILDING` | Registered buildings and their tiers |
| `READ_ROOT` | Species, ancestry and lineage |
| `READ_GENE` | Gene definitions and variants |
| `READ_SPIRIT` | A village's spirit points, tier and identity |
| `MUTATE_NEEDS` | Rewards that feed, water or rest a villager |
| `AWARD_PROFESSION_XP` | Rewards that grant profession experience |
| `MUTATE_SKILLS` | Rewards that teach or remove a skill |
| `DISPATCH_REACTION` | Villagers reacting to quest, project and situation transitions |

Townstead 0.8's public API adds ten more (1.8.2). The reflective 0.7.x binding never offers these:

| Capability | What it unlocks |
|---|---|
| `READ_SETTINGS` | The world's Townstead settings: which systems run here, the per-need switches |
| `READ_CAREERS` | Career profiles: a named career's own stored progress, acquired careers, canonical ids, aliases and rank names |
| `READ_NEED_LEVELS` | Every need on its own scale with Townstead's band word, crisis flag and whether it is simulated — temperature included |
| `READ_WORK` | Worksites and their production orders |
| `OBSERVE_WORK` | Townstead's report that a worker finished a unit of work |
| `READ_STOCK` | Items counted in a village's recognised storage |
| `READ_HANGOUTS` | Hangout visits and whether one succeeded |
| `OBSERVE_CONVERSATIONS` | Townstead's report that two villagers held a conversation |
| `RECORD_CHRONICLES` | Recording a moment in the village's Chronicles |
| `READ_POLITICS` | Factions, governance and Townstead-scoped authority, read-only |

**Every bundled definition names the exact capabilities it uses**, and you should do the same. That is
what makes content degrade precisely instead of all at once.

---

## World settings (1.8.2)

Townstead 0.8 lets each world switch whole systems off — `careers`, `work`, `farming`, `fishing`,
`shepherding`, `hospitality`, `clothing`, `shifts`, `hangouts`, `reactions`, `roots`, `cultures`,
`naming`, `chronicles`, `politics`, `spirit`, `calendar`, `stories`, `personas` — and gives hunger,
thirst, fatigue and temperature their own switches. That is a separate question from binding: the API
is bound either way, and the switches can change while the server runs. MCA: Quests reads them when the
server starts, when the Overworld loads, whenever Townstead reports a change, and every ten seconds in
case a report was missed (Townstead does not report the settings a world *loads* with).

What a switched-off system does, by the system each type runs on:

| Runs on | Types |
|---|---|
| `careers` | `townstead_profession_progress`, `townstead_player_career`, `townstead_workforce_project`, the profession-XP, player-career-XP and skill rewards, the `townstead_profession_tier` trigger, `townstead_state`/`townstead_change` on a `profession*` path |
| `work` | `townstead_work_completed` (plus any `systems` it names, such as `farming`), `townstead_order_configured`, `townstead_stock`, `townstead_work_project`, `townstead_stock_project` |
| `shifts` | `townstead_schedule_streak`, `townstead_state`/`townstead_change` on a `schedule.*` path, the `townstead_schedule_disruption` trigger |
| `hangouts` | `townstead_hangout_visit`, a query on the `hangout` source |
| `spirit` | `townstead_spirit_progress`, `townstead_spirit_project`, the `townstead_spirit` trigger, a query on `spirit` |
| `calendar` | a query on `calendar`, the `townstead_calendar_transition` trigger |
| `roots` | a query on `root` or `gene` |
| `reactions` | `townstead_reaction` |
| `chronicles` | Chronicle recording, below |
| a need's switch | anything reading that need: `needs.*` paths, `townstead_need_band`, `townstead_healthy_residents`, `townstead_resident_wellbeing_project`, the `townstead_need` and `townstead_collapse` triggers, the needs reward |

- **A new offer** that needs a switched-off system is withheld; `/mcaquests debug quest` names it
  (`TOWNSTEAD_SYSTEM_OFF (system 'careers' is switched off in this world)`). A project is not sponsored
  and a situation does not open.
- **Accepted content pauses** through the ordinary suspension path: progress, baselines and frozen
  targets are kept, the deadline stops, and the log says which system is off. Switching it back on
  resumes everything where it stopped — nothing is re-baselined and no transition is replayed.
- **A reward** whose system is off does not withhold its quest; its card line says it will not be given
  while the system is off, and the turn-in reports it.
- Townstead's own **`quests` system switches its quest ledger**, not anybody else's quests: MCA: Quests
  never consults it.

A need can also be switched on but not simulated for one villager — thirst without a thirst mod,
temperature without a temperature mod. An objective reading such a need pauses with "Townstead is not
simulating thirst for Mira" rather than waiting for a reading that will never move.

`/mcaquests compat townstead status` prints the switched-off systems and needs, or says the installed
Townstead does not report its settings (0.7.x), in which case every system is assumed to be on, as
before 1.8.2.

### Why `READ_PROFESSION_SPEC` is separate from `READ_PROFESSION`

They answer different questions, and 1.4.0 shipped a bug because it only had the first.
`READ_PROFESSION` says where a villager currently stands. `READ_PROFESSION_SPEC` says whether their trade
goes anywhere at all — and Townstead answers a progression query for *every* profession, handing back a
zero/default track for the ones it has no progression for. A villager reports profession XP of 0 whether
their trade has a hundred tiers or none.

So MCA: Quests 1.4.0 offered a fisherman 120 profession XP that no Townstead 0.7.6 work task ever awards.
The quest parsed, validated, was offered, was accepted, and then waited forever. See
[`townstead_profession_track`](#townstead_profession_track--is-this-trade-actually-going-anywhere) for
how to write content that cannot do that.

**In Townstead 0.7.6, only farmer, butcher, cook and shepherd have progression.** Fisherman and
leatherworker have work tasks that award no XP at all. That is a fact about the bundled content of one
Townstead version, not a rule: Townstead 0.8.0 ships a track for every vanilla profession (a fisherman
now has five ranks) and adds its own careers — baker, cook, hunter, scribe, tailor and others — and a
datapack can add more. Never write a hard-coded profession whitelist — ask the loaded registry.

---

## Gating content — `mcaquests:townstead_available`

Open every Townstead definition with this. It is true only when Townstead is installed, bound, and
providing the capabilities you list.

```json
{ "type": "mcaquests:townstead_available", "capabilities": ["READ_VILLAGER", "READ_NEEDS"] }
```

`capability` (singular) is accepted for a single one. Capability names are case-insensitive, and a name
that is not a real capability **fails the datapack reload** rather than silently gating on nothing.

---

## Reading Townstead state — the query

Four of the types below share one query language: a `source`, a dot `path` into it, an `operator`, and
a `value`.

```json
{
  "source": "villager",
  "target": "giver",
  "path": "needs.hunger",
  "operator": "lte",
  "value": 30
}
```

| Field | Default | Meaning |
|---|---|---|
| `source` | (required) | `villager`, `calendar`, `building`, `spirit`, `root`, `gene`, `hangout` (1.8.2: the hangout visit the target is on — `phase`, `venue`, `exitReason`; missing when they are on none) |
| `target` | `giver` | `giver`, `bound`, `related`, `nearest`, `village_any` |
| `path` | (required) | Dot path, max 128 characters and 8 segments |
| `operator` | (required) | `eq`, `ne`, `lt`, `lte`, `gt`, `gte`, `contains`, `in`, `matches`, `exists` |
| `value` | (required except `exists`) | A JSON primitive, or an array for `in` |
| `missing` | `false` | What to answer when the source, target, path or capability is unavailable |

**Comparison rules.** Numbers compare by value, so `30` and `30.0` agree. Strings compare
case-insensitively. A bare id matches a `minecraft:`-namespaced one — but *only* when the other side
actually has a namespace, so `"work"` is never quietly turned into `"minecraft:work"`. `contains` works
on a string, a list, or a map's keys. `matches` is a full match, not a substring, and is compiled when
the datapack loads so a broken expression fails the reload rather than a quest.

**`missing` is the important one.** It defaults to `false`, which means an unreadable value makes
content *ineligible* rather than accidentally satisfied — a hunger check against a mod that is not
installed must not read as "starving" and start handing out famine quests.

### Paths worth knowing

| Path | Notes |
|---|---|
| `needs.hunger` | `0`–`100` |
| `needs.thirst`, `needs.quenched` | `0`–`20` |
| `needs.fatigue` | `0`–`20`, where **lower is more rested** |
| `needs.energy` | The same axis the other way up, so higher is better. Usually what you want |
| `needs.collapsed`, `needs.gated` | `gated` is true when Townstead is not simulating thirst |
| `needs.levels.<need>.band` | Townstead 0.8: the need's own band word — `hungry`, `parched`, `tired`, `chilly`. `<need>` is `hunger`, `thirst`, `energy` or `temperature` (or the full `townstead:` id) |
| `needs.levels.<need>.value`, `.min`, `.max`, `.neutral`, `.fraction`, `.crisis`, `.enabled` | The same need on its own scale; `enabled` is false when Townstead is not simulating it for this villager, and then the value means nothing |
| `needs.temperature` | Body temperature in °C; *missing* — never a number — when Townstead is not simulating it |
| `schedule.currentActivity` | What they are doing: `work`, `meet`, `rest`, `idle` |
| `schedule.plannedActivity` | What their shift said they should be doing |
| `schedule.onSchedule` | Whether those two agree |
| `professionId`, `professionLevel`, `professionXp` | |
| `lifeStage`, `apparentAgeYears`, `senior` | |
| `heritage.<root id>` | Their share of one ancestry |

`/mcaquests compat townstead snapshot` prints the nearby villager's state **using these exact paths**,
so its output pastes straight into a condition.

---

## Conditions

| `type` | Fields |
|---|---|
| `mcaquests:townstead_available` | `capability`, `capabilities` |
| `mcaquests:townstead_value` | the query fields above |
| `mcaquests:townstead_building` | `building_type` (required), `minimum_level`, `count`, `minimum_size` |
| `mcaquests:townstead_spirit` | `spirit`, `minimum_points`, `minimum_tier`, `classification`, `primary`, `minimum_share` |
| `mcaquests:townstead_skill` | `target`, `skill` (required), `has` |
| `mcaquests:townstead_profession_track` | `target`, `profession`, `minimum_max_tier`, `minimum_remaining_xp`, `missing` |
| `mcaquests:townstead_faction` | `kinds`, `minimum_legitimacy`, `bands`, `missing` (1.8.2) |
| `mcaquests:townstead_authority` | `capability` (required), `allowed`, `missing` (1.8.2) |

`townstead_faction` is true when the giver's settlement — its world and village id — is held by a
Townstead faction of one of the `kinds` (such as `townstead:village_council`), optionally governing with
at least `minimum_legitimacy` (0–100) or in one of the legitimacy `bands` (`resented`, `uneasy`,
`tolerated`, `accepted`, `beloved`). `townstead_authority` asks Townstead's own authority question: may
this player use `capability` (such as `townstead:govern_faction`) for the faction holding the giver's
settlement? It counts only bonds with that faction — an office, a membership — and `allowed: false`
inverts it for content meant for outsiders; Townstead's reason for its answer goes to the debug log.
Both are read-only: MCA: Quests writes no politics, and a Townstead faction is never treated as an MCA:
Kingdoms settlement or an MCA: Reputation community. When politics cannot be read — 0.7.x, or politics
switched off in this world — both take their `missing` answer, `false` by default.

`building_type` matches a **canonical family**, including documented aliases (`butcher` / `butcher_shop`),
unless an explicit tier suffix is named (`dock_l1` matches tier 1 docks only, never upgrading to `dock_l2`).
Condition composition is three-valued: when the giver's village or dimension census is unreadable,
`townstead_building` and `townstead_spirit` evaluate to `UNKNOWN` rather than `false` — so `not` never turns
an unreadable village or missing home into offer permission (matching `OfferFilters` acceptance validation,
which rejects negative construction offers when no readable baseline can be taken). On `townstead_spirit`,
points and share are per-spirit when `spirit` names one and village-wide when it does not.

### `townstead_profession_track` — is this trade actually going anywhere?

Townstead answers "what is this profession's progression?" for **every** profession, handing back a
zero/default track for the ones it has none for. That is the trap this condition exists to close: MCA:
Quests 1.4.0 shipped quests asking a fisherman for 120 profession XP, and no fisherman work task in
Townstead 0.7.6 awards a single point. The quest parsed, validated, was offered, was accepted — and then
waited forever.

So a profession goal must prove itself against the **loaded** registry before it is offered:

```json
{
  "type": "mcaquests:townstead_profession_track",
  "target": "giver",
  "minimum_max_tier": 3,
  "missing": false
}
```

With no `profession`, it asks about whatever the target currently practises, which is what pairs it with
`townstead_profession_progress`'s own "the trade they were doing when you accepted" rule.
`minimum_remaining_xp` additionally requires that much XP to still be *reachable*, so a villager already
at the ceiling is not asked to earn more.

This is deliberately **not** a whitelist of professions. Townstead supports datapack-provided progression
definitions, so a pack that supplies a real fisherman track makes fisherman content eligible with no
code change here — and removing one makes it ineligible again. It needs the `READ_PROFESSION_SPEC`
capability; without it the condition takes its `missing` answer, which defaults to `false` so unproven
content hides rather than misleads.

---

## Objectives

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:townstead_state` | query fields, `hold_ticks`, `reset_on_false` | Hold a value true for a stretch |
| `mcaquests:townstead_change` | query fields, `direction` (required), `amount` (required), `minimum_final`, `maximum_final`, `baseline_on_accept` | Move a value from where it started |
| `mcaquests:townstead_profession_progress` | `target`, `profession`, one of `xp_delta` / `target_xp` / `target_tier`, `require_current_profession` | Advance a trade |
| `mcaquests:townstead_building_registered` | `building_type` (required), `minimum_level`, `count`, `minimum_size`, `require_new_or_upgraded` | Get something built |
| `mcaquests:townstead_spirit_progress` | `spirit`, one of `points_delta` / `target_tier` | Grow a village's character |
| `mcaquests:townstead_healthy_residents` | `minimum_observed`, `minimum_fraction`, `hunger_min`, `thirst_min`, `energy_min`, `require_not_collapsed`, `minimum_loaded_fraction`, `hold_ticks`, `last_known_max_age_days` | Keep a village well |
| `mcaquests:townstead_schedule_streak` | `target`, `activity`, `required_shifts` (required), `minimum_coverage`, `require_on_schedule`, `reset_on_miss` | Work whole shifts, across days |
| `mcaquests:townstead_player_career` | `career` (required), one of `xp_delta` / `target_xp` / `target_tier`, `require_acquired` | Advance the player's own career (1.8.2) |
| `mcaquests:townstead_work_completed` | `target`, `profession`, `verb`, `object`, `count` (required), `unit`, `after_acceptance`, `systems` | Get work done (1.8.2) |
| `mcaquests:townstead_order_configured` | `item`, `mode`, `minimum_target`, `require_unpaused`, `profession` | Set up a production order (1.8.2) |
| `mcaquests:townstead_stock` | `scope`, `item` or `tag`, `minimum_count` (required), `hold_ticks`, `reset_on_false` | Keep the village's stores stocked (1.8.2) |
| `mcaquests:townstead_need_band` | `target`, `need` (required), `bands` (required), `require_enabled`, `hold_ticks`, `reset_on_false` | Keep a need in a band, two-sided (1.8.2) |
| `mcaquests:townstead_hangout_visit` | `target`, `venue`, `count` (required) | Hangout visits that succeeded (1.8.2) |
| `mcaquests:townstead_villager_conversation` | `target`, `topic`, `outcome`, `count` (required) | Villagers talking with each other (1.8.2) |

### `townstead_profession_progress` — the career is bound when the quest is accepted (1.8.2)

On acceptance the objective binds **who** it is about, **which career** — the named `profession`,
canonical, or with none named the career the villager practises at that moment — and, for `xp_delta`,
that career's own starting experience. Every reading after that is the bound career's own stored
progress (Townstead 0.8's career profiles), whether or not it is the career practised now.

- `require_current_profession: true` (the default) pauses the objective while the villager practises
  another career; it never moves the goal to the new one. Back at the old career, it resumes. A villager
  with no trade practises none: Townstead 0.8 reports them as `minecraft:none`, which binds nothing and
  counts toward no workforce.
- `require_current_profession: false` keeps counting the bound career's stored progress whatever they
  practise now. On Townstead 0.7.x, which can only read the career practised now, that pauses instead,
  with the reason.
- A career named by an alias binds the career it aliases; namespaces are kept, so `othermod:farmer` is
  never merged into `minecraft:farmer`, and a bare name shared by two mods' careers is refused as
  ambiguous rather than guessed. A career a datapack removes pauses the objective, naming it.
- Rank names are the career's own where Townstead defines them, always with the number beside them,
  because Townstead 0.8 publishes them already in the server's language. There is no universal
  Novice-to-Master ladder: a career may have more or fewer ranks.

**Before 1.8.2** the reading was the current profession's at every poll: a named farmer goal with
`require_current_profession: false` could be met with butcher experience, and an absolute goal naming
no career followed the villager into any new trade. **Quests accepted before 1.8.2** are migrated once,
by evidence: a named career is the career; a career the old code froze for an `xp_delta` is kept; and an
absolute goal that recorded nothing is unresolved until the villager is next read, when the career they
practise then is bound — once, logged, never moved again — because no record of the career at
acceptance exists to recover. No historical experience baseline is invented.

### `townstead_player_career` — the player's own career (1.8.2)

Townstead 0.8 keeps a career profile for players in the same shape as for villagers. This is its own
type rather than a new `target`, so no selector written for villagers changes meaning. The career is
named and canonical; the reading is the player's stored progress in it; `xp_delta` counts from the
player's experience in it at acceptance; `require_acquired` additionally asks that the player has
acquired the career. Needs `READ_CAREERS`.

### `townstead_building_registered` — the accepted village (1.8.2+)

The village is the giver's village frozen when the quest was accepted — a world (`ResourceLocation`) and
integer village ID together — read consistently across offers, acceptance, polling, project census, anchors,
and HUD/journal guidance whether or not the giver is loaded or the player changes dimensions. Unreadable
censuses remain distinct from genuinely empty villages (`0` buildings) and missing centers (never collapsed
to `BlockPos.ZERO`); valid negative synthetic MCA building IDs (`-2147454765`, etc.) are preserved cleanly.

`TownsteadEvaluation.evaluateVillageBuildings` distinguishes five building states (`COMPLETE`,
`VERIFIED_LEGACY_SYNTHETIC`, `INCOMPLETE`, `UNKNOWN`, plus unreadable/empty village reports):

- Fresh rule-2 copies (`require_new_or_upgraded: true`, schema v2 baseline `K_BASELINE_SCHEMA = 2`) freeze an
  explicit baseline snapshot at acceptance in the bound village/dimension — including incomplete or undersized
  entries, with an empty snapshot persisted immediately in a readable 0-building village — and reject
  acceptance if no readable baseline can be captured. Later polls never silently re-snapshot a missing
  baseline.
- Pre-existing qualifying entries remain excluded until genuinely upgraded (`tier` raised); pre-existing
  incomplete or undersized entries become eligible once finished or expanded to meet completeness and
  size/tier requirements. Pre-2.0.2 registration-only copies (`K_RULE < 2`) remain backward compatible.
- `LocationAnchor.TOWNSTEAD_BUILDING` ranks valid targets deterministically, separates arrival ("you are
  here") from completion, labels upgrade/repair sites clearly, and reports specific blocker reasons (missing
  registration, incomplete/unverified geometry, unchanged pre-existing building, insufficient tier or size,
  wrong village when provable, or unreadable census) to dialogue, HUD hints, journal lines, and project
  cards without flooding empty `"Nothing registered"` boilerplate.
- Construction-order reconciliation: `build_near_location` objectives anchored to a `townstead_building` site
  (for example `townstead_a_real_workshop` and `townstead_rooms_for_the_road`) buffer bounded post-acceptance
  placements (`K_BUILD_PENDING`) while the target building is unbound and reconcile them once the site binds
  in the contracted village, without crediting pre-existing blocks or blocks in other villages/dimensions.
- Sibling village objectives (`townstead_spirit_progress`, `townstead_healthy_residents`,
  `townstead_resident_wellbeing_project`, and `townstead_schedule_streak`) share the frozen village/dimension
  scope, honour named-spirit target tiers (`target_tier` on `townstead_spirit_progress`), pause rather than
  resetting a hold timer when the census is temporarily unreadable or the giver is unloaded, and clear held
  streak keys only when `reset_on_miss` genuinely resets a streak.

### `townstead_work_completed` — work, counted in work (1.8.2)

```json
{ "type": "mcaquests:townstead_work_completed", "target": "bound", "profession": "minecraft:farmer",
  "count": 12, "unit": "work_events", "after_acceptance": true }
```

Counted from Townstead's report that a worker finished a unit of work — which it makes even when the
worker has reached the day's experience cap. Experience a quest *awards* is not work and is never
reported, so it never counts. One report is one unit: the report carries a `magnitude`, but none of
Townstead's tasks promise it is an item count, so `count: 32` means thirty-two pieces of work, not
thirty-two loaves. `unit` must be `work_events`, and `after_acceptance` must be true — a definition
asking for anything else fails the reload rather than counting wrongly. `target` `giver`, `bound`,
`related` or `nearest` binds one villager at acceptance; `village_any` counts any resident of the village
the quest was accepted in, by MCA's own residency. A player's own career work never counts. `verb` (such
as `townstead:harvested`) and `object` (what was made) narrow it; `systems` names a production system it
also needs, such as `farming`. Counted through one subscription only — Townstead also mirrors its events
onto the loader's bus, and listening there too would count every unit twice — and never deduplicated by
likeness: two loaves in one tick are two units. The count is saved progress like any other; Townstead's
report names no order, worksite or event id, so nothing can be replayed after a crash or tied to one
order.

### `townstead_order_configured` — an order, not production (1.8.2)

True the first time one of the accepted village's worksites has an order saying what the definition asks:
what it makes (`item`, which may be omitted for "any order"), its `mode`, a `target` of at least
`minimum_target`, not paused (`require_unpaused`), and the career it is restricted to (`profession`).
Orders are a list the player reorders, and Townstead publishes no order id, so every poll re-reads what
the orders *say*; nothing remembers "order 2". It proves an order is set up — never that anything was
produced. A village with no worksite at all is told so at the offer instead of being handed a quest it
cannot start.

### `townstead_stock` — observed, never taken (1.8.2)

```json
{ "type": "mcaquests:townstead_stock", "scope": "accepted_village", "item": "minecraft:bread",
  "minimum_count": 32, "hold_ticks": 1200, "reset_on_false": true }
```

Townstead's count of the accepted village's recognised storage — double chests, wrapped containers and
the rest already handled by Townstead — held at or over `minimum_count` for `hold_ticks`. Nothing is
taken and nothing proves new production; handing goods over is `item_delivery`'s job. **Zero is not
evidence**: Townstead answers zero for an empty store, storage that is not loaded and an error alike, and
says nothing about how much of the village it could see. So a reading at or over the minimum advances the
hold; a reading under it but above zero, while the village's centre is loaded, is a real shortfall and
resets it under `reset_on_false`; a zero, or any reading from a village that is not loaded, pauses it. The
count is always taken in the village's own world. Item and tag ids only: a potion, a dyed stack, anything
told apart by its components is counted under its item id, because Townstead publishes no exact-product
count. `scope` accepts only `accepted_village`.

### `townstead_need_band` — two-sided comfort (1.8.2)

```json
{ "type": "mcaquests:townstead_need_band", "target": "bound", "need": "townstead:temperature",
  "bands": ["comfortable"], "require_enabled": true, "hold_ticks": 600 }
```

Holds while the villager's need sits in one of `bands`, Townstead's own words for where a reading is.
Comfort is a band in the middle of the temperature scale, so too cold and too hot are both outside it,
which no "at least this much" threshold can say. The need and bands are checked at load against what
Townstead 0.8.0 publishes: `hunger` (`well_fed`, `adequate`, `hungry`, `famished`, `starving`), `thirst`
(`quenched`, `hydrated`, `thirsty`, `parched`, `dehydrated`), `energy` — `fatigue` is accepted for it —
(`rested`, `alert`, `tired`, `drowsy`, `exhausted`) and `temperature` (`freezing`, `cold`, `chilly`,
`comfortable`, `warm`, `hot`, `sweltering`). A need Townstead is not simulating for the villager — no
temperature mod, a switched-off need — pauses the objective under `require_enabled` (the default), and
is never satisfied. Completion means the villager was observed in band; a delivery may start the
recovery, but pressing Deliver is not recovering. When the villager eats or drinks, the objective is
looked at again at once rather than at its next interval — which does not say who supplied the food.

### `townstead_hangout_visit` and `townstead_villager_conversation` (1.8.2)

A hangout visit counts when Townstead reports it **ended successfully** — setting out is not visiting,
and a visit cut short is not one — each visit once by its own id, optionally only at one `venue`.
`village_any` counts residents of the accepted village, placed by MCA's residency when they are loaded
and by Townstead's resident register when not, never by loading a chunk.

A conversation counts when Townstead reports two villagers finished one, optionally on a `topic` with an
`outcome`. It is never a player's conversation: talking to a villager is `talk_to_profession`'s, credited
through MCA: Quests' own conversation service, and no chatter between villagers can satisfy it.
`village_any` needs one side to live in the accepted village; any other target binds one villager who
must take part.

### `last_known_max_age_days` — counting who isn't standing in front of you

Default `0`, off. `minimum_observed` and `minimum_fraction` above can only be judged against
**loaded** residents, because only a loaded villager can be read live. When set, Townstead 0.8's
resident register additionally lets a record of an *unloaded* resident stand in, provided it is
alive, filed under the village being judged, and no older than the given number of world days — a
reading is as old as the register says, since needs do not advance while a villager is unloaded, so a
record from ten days ago is evidence about ten days ago, not today. This widens how many residents
the check has an opinion about; it never relaxes `minimum_loaded_fraction`, which stays measured
against residents seen live, and at most 256 records are consulted per poll. Townstead 0.7.x keeps no
such register, so on 0.7.x the field changes nothing. The same field, with the same rule, is on
`townstead_resident_wellbeing_project` below.

### `townstead_schedule_streak` — whole shifts, not one long stare

`townstead_state` with a large `hold_ticks` is the wrong tool for "help them through a few days at the
forge". A hold demands one unbroken stretch, which in practice demands the player stand and watch. A
streak counts **shifts the villager completed**, which is a thing the world does whether or not anyone
is looking:

```json
{
  "type": "mcaquests:townstead_schedule_streak",
  "activity": "work",
  "required_shifts": 3,
  "minimum_coverage": 0.65
}
```

A shift is identified by calendar profile, year, day, schedule template and shift ordinal, and credited
keys are persisted — so the same shift survives a logout, a restart, a dimension change and a `/reload`,
and a clock running backwards cannot mint a second one.

A finished shift ends **credited**, **missed**, or **unknown**. Unknown is what makes this honest: if the
villager was unloaded for most of the shift there is no evidence either way, so it neither counts nor
breaks a streak. Without it, walking away for a night would silently break a streak the player had no way
to see coming — and the opposite mistake would credit shifts nobody observed. `reset_on_miss` is off by
default for the same reason: an accumulating count is kinder than a fragile one, and the fragile version
is available to authors who want it.

Requires `READ_VILLAGER`, `READ_SCHEDULE` and `READ_CALENDAR`.

**Baselines are frozen once, when the quest is accepted, and never re-taken.** "Raise their hunger by
45" means nothing without a record of how hungry they were when you were asked, and re-reading it on a
later poll — or after a restart — would either make the quest unwinnable or complete it for free. The
baseline also records *which* question it answered and about *whom*, so editing a datapack under a live
quest stops the objective rather than comparing a hunger baseline against a fatigue reading.

**`minimum_final` and `maximum_final` are worth using.** A delta alone is satisfiable by starving a
villager to 5 and feeding them to 50: forty-five hunger gained, and nobody well fed.

**`require_new_or_upgraded`** is what makes "build us a dock" mean building one. On acceptance it
records the buildings that already qualify; only something that appears afterwards, or an existing
building raised to a higher tier, counts.

**Leave `profession` out** of `townstead_profession_progress` and it means *whatever trade they
practise*, fixed at accept time. That is what you want for a quest several professions can offer —
naming one would give every other giver a quest that could never progress.

**`minimum_observed` is not optional in spirit.** Only loaded villagers can be read, so without a floor
on how many the check actually sees, standing next to one contented farmer would satisfy "the village
is well fed".

Hold progress is counted in **seconds**, so a `hold_ticks` of `1200` reads as `(17/60)` in the log.

---

## Project objectives

These watch the world rather than waiting to be told about it — "the village has three docks" is not an
event, it is a condition that becomes true quietly, usually with nobody nearby.

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:townstead_building_project` | `building_type` (required), `minimum_level`, `count` | The village has the buildings |
| `mcaquests:townstead_spirit_project` | `spirit`, `points_delta`, `target_tier`, `baseline` (`phase` or `project`) | The village has grown into something |
| `mcaquests:townstead_workforce_project` | `professions` (required), `minimum_tier`, `count`, `profession_policy` (`listed` or `any_progressive`), `career_scope` (`current` or `any_acquired`), `count_mode` (`high_water`, `current_roster` or `distinct_trained`), `last_known_max_age_days` | Enough people can do the job |
| `mcaquests:townstead_resident_wellbeing_project` | `minimum_observed`, `minimum_fraction`, `hunger_min`, `thirst_min`, `energy_min`, `require_not_collapsed`, `minimum_loaded_fraction`, `hold_ticks`, `last_known_max_age_days` | The village has been well for a while |
| `mcaquests:townstead_work_project` | `profession`, `verb`, `object`, `count` (required), `unit`, `systems` | The village's own workers have done the work (1.8.2) |
| `mcaquests:townstead_stock_project` | `item` or `tag`, `minimum_count` (required), `hold_ticks`, `reset_on_false` | The village's stores stayed stocked (1.8.2) |

**`townstead_workforce_project` says what its count means (1.8.2).** Two fields, both defaulting to the
behaviour every pack written before 1.8.2 has:

- `career_scope`: `current` counts the career a resident practises now; `any_acquired` counts any career
  they have acquired or practised, each read from its own stored progress (Townstead 0.8). A resident with
  several qualifying careers counts once.
- `count_mode`: `high_water` is the most qualified residents seen together in one sweep, never going down.
  `current_roster` is the residents qualified *now*, remembered one by one by UUID — an unloaded resident
  keeps their last observation while MCA still lists them, and one who dies or leaves stops counting; a
  rank reached before the project began counts. `distinct_trained` is distinct residents trained during
  the project — seen below the rank after the phase opened, then at it — and a training achievement stays
  even if the resident later leaves; a resident first seen already at the rank is not counted, because
  nothing shows when they got there.

`last_known_max_age_days` (default `0`, off) lets a fresh-enough resident-register record stand in for an
unloaded resident's current career, under the same rule as the wellbeing objectives. The project card now
names who was counted and who is below the rank — "Counted: Ada (Farmer, 3), Bo (Baker, 2)" — how many
residents could not be observed, and which rule the count follows. The village is the project's own
world and village id; a village with the same number in another world is never read.

**`townstead_work_project` and `townstead_stock_project`** are the project twins of
`townstead_work_completed` (residents of the project's village, each report counted once however many
players watch) and `townstead_stock` (the same observed-not-taken rule, progress counted in seconds).
Residents did that work, so the phase records no contributors.

**`townstead_workforce_project` counts Townstead profession tiers, and only trades that can get there.**
The tier is Townstead's own career rank — on its default ladder Novice (1), Apprentice (2), Journeyman
(3), Expert (4), Master (5), though since 0.8 a career may name its ranks, and have more or fewer of them
— which residents raise by doing their trade's work tasks, up to a daily XP cap (Townstead's guide:
*Professions → Leveling Up*). It is not the vanilla trading level and not the player's experience. A
resident is counted when they live in the project's village, their trade has a Townstead track whose
maximum reaches `minimum_tier`, and they have reached it. Which trades are eligible is
`profession_policy` (1.7.0):

- `listed` (the default): only the `professions` named. Every pack written before 1.7.0 behaves exactly
  as it did. (The 1.4.1 notes described this list as "the baseline, not the whole answer"; the code never
  did that, and 1.7.0 makes the broader behaviour an explicit choice rather than changing anyone's list.)
- `any_progressive`: any trade whose track reaches the tier; the list becomes an example. The bundled
  **A Working Village** and **The Apprentices' Guild** use it, so a village of cooks is not told to go and
  find farmers. A fisherman still does not count: Townstead gives that trade no progression.

Only loaded residents can be read. The card says how many were loaded at the last check, how many
qualified, how many are in an eligible trade but below the tier, and how many work a trade with no track
that high, and the count is a high-water mark: a resident who walks out of range has not stopped being
qualified. Jobs are assigned in MCA's Blueprint screen under *Professions*; the trade's workstation must be
in the village.

**`townstead_spirit_project` measures growth from a reading taken at a boundary (1.7.0).** Spirit is the
character a Townstead village gets from its **completed** buildings — in Townstead 0.7.6 an inn gives
*Tourism* +2 and *Commercial* +5, a music store *Commercial* +5 and *Scholar* +2. With `points_delta`,
`baseline: "phase"` (the default) measures from the moment the phase opened and `baseline: "project"`
from the moment the project began. Before 1.7.0 the phase reading was taken on the first project sweep
*after* the phase opened, so spirit earned in between became part of the starting value and was asked for
a second time; it is now taken as the phase opens. When the village cannot be read at that moment the
reading is recorded as pending and the phase pauses — deadline included — until it can be taken; missing
data is never read as zero. Spirit already there does not count as growth, and progress never goes
backwards if a building is later lost. MCA: Quests names these values by Townstead's own names
(*Tourism*, *Commercial*); its flavour words — "welcoming", "mercantile" — appear only in quest text.

**Known Far and Wide** now measures from the project's start: phase 2 wants an inn and Tourism +2 since
the project began, phase 3 a music store and Commercial +10 since the project began (the inn's 5 and the
music store's 5). An inn built while the welcome fund was still being collected therefore counts for both
phases, as players expected; before, it fell into the phase-2 starting value and the phase silently asked
for a second inn. A project already under way when 1.7.0 arrived keeps the rule it was started under
(phase-2 Tourism +2 and phase-3 Commercial +5, each from its phase) — no starting value is invented for
it — and an operator can set one with `/mcaquests project instance <id> <n> rebaseline`.

**`townstead_building_project` counts complete, registered buildings (1.7.0).** It reads MCA's building
registry, so a building must be registered with MCA — stand inside it and add it in MCA's Blueprint
screen — and, since 1.7.0, **complete**: a registered inn that is missing a bed no longer counts, the same
rule Townstead's spirit uses, and the card says "registered but incomplete" and lists MCA's requirements
for the type (in MCA 7.6: an inn needs four beds, a jukebox and a smoker). A building that already stood
when the phase opened counts at once; one registered later counts on the next sweep. A village that cannot
be read leaves the count where it was instead of dropping it to zero.

**`minimum_loaded_fraction` (default `0.50`) is why an empty village no longer reads as a healthy one.**
`minimum_observed` alone was not enough: in a village of forty, seeing three contented residents is
evidence about three people, not about the village. The hold now waits until that share of MCA's resident
roll is actually observable.

**`last_known_max_age_days` works exactly as it does on `townstead_healthy_residents`**, described
under Objectives above — default `0`, off; when set it lets a fresh-enough, alive, correctly-filed
last-known record from Townstead 0.8's resident register stand in for an unloaded resident, without
touching `minimum_loaded_fraction`.

**A phase finished by watching the world records no contributions**, because nobody handed anything
over. The `contributors` and `top_contributor` reward targets therefore have nobody to pay on such a
phase — this is real, not a bug, and the fix is compositional: pair a contribution phase with a state
phase and put contributor-targeted rewards on the first. Every bundled project does exactly that.

---

## Rewards

| `type` | Fields | Notes |
|---|---|---|
| `mcaquests:townstead_needs` | `target`, `need` (required), `mode`, `amount` (required) | `mode` is `delta` (default) or `target`. Clamped to that need's own range |
| `mcaquests:townstead_profession_xp` | `target`, `profession` (required), `amount` (required), `respect_daily_cap` | |
| `mcaquests:townstead_skill` | `target`, `skill` (required), `forget`, `force` | Teaching a known skill is a success that changes nothing |
| `mcaquests:townstead_reaction` | `target`, `task` (required), `phase` | An *extra* flourish; lifecycle reactions are automatic |
| `mcaquests:townstead_player_career_xp` | `career` (required), `amount` (required), `respect_daily_cap` | Career experience for the player (1.8.2). The only Townstead write made to a player |

**Bypassing the daily XP cap takes two keys**: `"respect_daily_cap": false` in the pack *and*
`allowUncappedProfessionXp` on the server. A repeatable quest with an uncapped award would let a player
outrun the pacing Townstead deliberately sets, and a datapack alone should not decide that for somebody
else's server. `force` on a skill reward works the same way.

**A reward that cannot be applied does not block the turn-in**, by default. The player has already done
the work; trapping them with a finished quest they can never hand in is worse than skipping the
villager-facing half. Set `rewardFailureBlocksCompletion` if you disagree.

**Since 1.8.2 the player is told what happened**, instead of a DEBUG log line: "Mira could only take 40 of
120 today (+120 Farmer experience): Townstead's daily limit", "not given: Townstead's Careers and skills
system is switched off in this world", "this server does not let MCA: Quests change Townstead state",
"has not met that skill's prerequisites". A failure a later attempt could fix — the villager could not be
found, Townstead's call failed — is also **held** for an operator (`/mcaquests rewards retry`); nothing of
it was applied, so paying it again cannot pay any part twice. A daily cap is Townstead's pacing, not a
debt: what it held back is reported, never held. Reactions stay silent. A quest's claim latch makes the
turn-in exactly-once on MCA: Quests' side; it does not make Townstead's villager data part of the same
save, which is why nothing retries on its own.

---

## Delivering goods to a villager

Give any `mcaquests:item_delivery` objective a `destination` and the goods go somewhere instead of
being destroyed:

```json
{
  "type": "mcaquests:item_delivery",
  "item": "minecraft:bread",
  "count": 12,
  "destination": { "type": "townstead_villager_inventory", "target": "giver" }
}
```

| `type` | Meaning |
|---|---|
| `consume` | Destroy them. The default, and what every pre-1.4.0 quest does |
| `townstead_villager_inventory` | Put them in the villager's inventory, where Townstead lets them be used |

The transfer is **exact-once and atomic**. Capacity is checked before the turn-in is committed, so a
villager with no room refuses the hand-over and says so rather than the player paying for a transfer
that cannot happen. Items exist in exactly one place at every step, and anything that will not fit is
handed straight back.

`townstead_village_storage` is **not implemented**. Townstead exposes no registered storage API that
can be written to safely, and guessing at a nearby chest would be worse than refusing — so the parse
error says so plainly rather than leaving you wondering.

---

## Situation triggers

Villages ask for help on their own account.

| `type` | Fields | Fires when |
|---|---|---|
| `mcaquests:townstead_need` | `need` (required), `minimum_fraction` | Enough of a village crosses into a need crisis |
| `mcaquests:townstead_collapse` | *(none)* | A villager collapses |
| `mcaquests:townstead_profession_tier` | `profession`, `minimum_tier` | Somebody rises a tier |
| `mcaquests:townstead_spirit` | `spirit`, `minimum_tier` | A village gains a spirit tier or changes identity |
| `mcaquests:townstead_building` | `building_type`, `minimum_level` | A building is registered or upgraded |

**These fire on transitions, never on states.** A villager who is still collapsed is not news; the
moment they collapsed was. Need crises additionally use two thresholds — one to open, a lower one to
close — so a village sitting on the line cannot flap the same emergency in and out of your quest list.
The gap is `needCrisisHysteresis`.

**Nothing is replayed after a restart**, and a first sighting is never news: installing this on an
existing world will not open a situation for every villager in it.

**On Townstead 0.8, `townstead_collapse`, `townstead_profession_tier`, `townstead_spirit` and
`townstead_building` are event-fed**: Townstead's own event reports the transition the moment it
happens instead of waiting for the next poll, deduplicated against the same baseline a scan would
use (using order-independent per-village building snapshots that preserve negative synthetic IDs,
detect in-place upgrades on existing IDs, match canonical aliases/tiers cleanly, and ignore restarts,
reloads, reorders, and removals). `townstead_need` stays scan-driven by design on every version: Townstead's `api.v1` does post a
`VillagerCrisisEvent` and a `VillageNeedsBandChangedEvent`, but neither carries this trigger's
configured-threshold, hysteresis-gated, village-fraction crisis semantics, so nothing here consumes
them. The scans themselves keep running throughout — as the only mechanism for `townstead_need`, and
as the safety net for the event-fed ones.

---

### Transition triggers (1.4.1)

The five triggers above answer "what is true now". These three answer "what just changed", which is
what a festival, a coming-of-age or an emergency actually needs:

| `type` | Fields | Fires when |
|---|---|---|
| `mcaquests:townstead_calendar_transition` | `transition` (`week`/`season`/`year`), `from`, `to` | The calendar turns over |
| `mcaquests:townstead_life_transition` | `transition` (`canonical_stage`/`life_stage`/`senior`), `from`, `to` | A villager crosses a life threshold |
| `mcaquests:townstead_schedule_disruption` | `minimum_observed`, `minimum_fraction`, `hold_ticks` | A village stops keeping to its routine |

```json
{ "type": "mcaquests:townstead_calendar_transition", "transition": "season", "to": "winter" }
```

**Nothing here assumes four seasons or a seven-day week.** Every value comes from the loaded calendar
profile, so a datapack that defines two seasons or a thirty-day year works untouched — and a definition
naming a season the profile does not contain is reported by `/mcaquests validate` rather than waiting
forever for a winter that will never come.

**Prefer `canonical_stage` over `life_stage`.** Townstead roots may name their stages anything; the
canonical axis resolves the stage through the root's own `presentsAs` value, so a custom root whose
adult stage is called "butterfly" still produces the semantic `child → adult` crossing. The raw
`life_stage` axis is there for a pack that knows exactly which root it is writing for.

`townstead_spirit` also gained `from_classification`, `to_classification` and `transition_only`, so a
definition can ask "has this village become a **blend**" rather than only "which spirit went up".
Without those fields it behaves exactly as it did before.

**A first sighting never fires.** Baselines are seeded silently, so installing this update on an
existing world does not greet the player with a backlog of seasons that already happened, and neither
a restart, a chunk reload nor a `/reload` replays one. Changing calendar profile seeds a fresh baseline
rather than synthesising a season change out of two incomparable calendars.

**On Townstead 0.8, `townstead_calendar_transition` and `townstead_life_transition` are event-fed**,
the same way the situation triggers above are — Townstead's day-rollover and life-stage events report
the crossing immediately, deduplicated against the same baseline a scan would use.
`townstead_schedule_disruption` has no matching Townstead event and is scan-only on every version. The
scans keep running throughout, both as the mechanism for `townstead_schedule_disruption` and as the
safety net for the event-fed ones.

Two more triggers are **not** Townstead at all and work on a plain MCA install:

| `type` | Fields | Fires when |
|---|---|---|
| `mcaquests:villager_stranded` | `minimum_distance`, `hold_ticks`, `require_night` | A resident is far outside their village after dark |
| `mcaquests:hostiles_near_home` | `count`, `radius`, `hold_ticks` | Hostiles gather at a resident's bed |

Both search a small box around a bed or village centre rather than sweeping the world, and both require
the condition to persist across sweeps — a villager who stepped past the border for a moment is not
stranded, and a zombie passing through is not a siege.

---

## Chronicles — the village remembers (1.8.2)

Townstead 0.8 keeps each village's history, told back by its villagers. MCA: Quests records selected
outcomes there — a Townstead quest completed, a community project finished, a situation resolved — as
stories under its own trigger keys (`mcaquests:quest_completed`, `mcaquests:project_completed`,
`mcaquests:situation_resolved`), with templates in Townstead's own format bundled at
`data/mcaquests/chronicle_event/`. Which outcomes are recorded is data:
`data/<ns>/mcaquests/townstead_chronicles/*.json` names an `outcome`, the `trigger`, and optionally `ids`,
`categories`, `exclude` and a `magnitude`; the first matching file by id wins. A trigger in the
`townstead`, `minecraft` or `cd` namespace is refused, as Townstead refuses it. The bundled policy
records Townstead-category quests, every project and every resolved situation; each template's own
`cooldown_days` keeps one player from filling the history.

Townstead owns the story; MCA: Quests owns the fact and everything paid for it — **nothing is ever paid
from a story**. Quest completions come from MCA: Quests' public completion receipts, read as the consumer
`mcaquests:townstead_chronicles`: the recorder subscribes when a player logs in and so sees completions
from then on, never older history, and runs a tick after the turn-in, never inside it. It is **best
effort**: Townstead's `emit` has no idempotency key, and an empty answer can mean "no template wrote a
story" even though the moment was counted, so each receipt is offered once and acknowledged whatever the
answer — no story is retried, and a crash between the two could at worst lose or repeat one story.
Exactly-once would need an `emitOnce` contract Townstead does not publish. Switch it off with
`compat.townstead.recordChronicles`; it also stops when the world switches `chronicles` off.

---

## The quest journal (1.8.2)

Townstead 0.8.0 ships its own journal with an MCA: Quests page. That page is Townstead's code, and MCA:
Quests cannot change what it reads; what it can do is give it, and anything like it, a stable surface:

- Every synced log entry now carries the quest's **description** (the giver's request), its **reward
  lines**, the sentence a **paused** quest is paused with, and a stable **instance key** that tells the
  same quest from two givers, or a repeat of it, apart. Townstead 0.8.0's page already asks an entry for its
  `description()`, so descriptions appear there with no Townstead update.
- Each completion-archive line carries the **quest id** it counts — the archive's durable identity — not
  only its title.
- An unchanged resend no longer replaces the active list, and a change to the archive alone re-issues it,
  so a journal that watches that list by identity (Townstead's does) refreshes exactly when something it
  shows changed.
- **`dev.otectus.mcaquests.api.client.McaQuestsClientApi`** is a supported, client-only read model:
  immutable views of the active quests (`ClientQuestView`, with held, delivered, proof-only and
  actionable hand-overs kept apart), the archive (`ClientArchiveView`) and community projects
  (`ClientProjectView`); a change token, `revision()`, that is the same object until any of those changes
  and then one new object; and the actions MCA: Quests' own log offers — `track`, `untrack`, and
  `openQuestLog(instanceKey)`, which opens the log on that quest and returns to the calling screen when it
  closes. MCA: Quests stays the owner of its one tracked quest and its world guidance; claims, hand-ins and
  donations happen at the villager and are not offered here.

Everything Townstead 0.8.0's page reaches by name — `ClientQuestData.active()`, the entry and objective
accessors, `ClientJournalData.archive()`, the log screen's no-argument constructor, `QuestTrackC2SPacket`'s
`none()`/`of(...)` and the network channel — is unchanged and pinned by a test. What would let Townstead's
page use the richer model, and what this integration cannot do against 0.8.0's API is described below under "What 0.8.0's API does not allow, yet".

---

## What 0.8.0's API does not allow, yet

These need something Townstead's public API does not publish, so they are not offered rather than built on
internals:

- **An exact order fulfilled** — orders have no durable id and work reports name no order, so "this order
  made 32 loaves" cannot be proven. `townstead_order_configured` and `townstead_work_completed` say what can.
- **Exact products** — counts are by item id or tag only; a potion or a component-bearing stack cannot be
  told apart, and a zero count says nothing about coverage.
- **Clothing, livery or a Curios slot** — no equipment snapshot is published. Quests can ask for a garment
  to be delivered and observe the villager warming up; they cannot certify an outfit.
- **A building tracker deep link** — the client API has no way to open Townstead's tracker; MCA: Quests'
  own location guidance points at buildings instead.
- **Personas, stories, vampirism and werewolf aspects, rebirth** — no public identity, state or lifecycle
  is published. A root id alone does not prove an aspect or an infection, so nothing here asks for one.
- **Changing a villager's root** — Townstead's `setRoot` re-rolls genes, heritage, personality and body; no
  bundled reward ever calls it.
- **Political writes** — authority is read-only here.

---

## What happens when Townstead is removed

This is the case worth understanding before you build a pack around it.

A quest you accepted while Townstead was installed **does not fail**. It:

- keeps its progress and its frozen baselines, exactly as they were;
- stops polling, so nothing advances and nothing regresses;
- never reads as complete, so it cannot be turned in;
- can never be failed by a deadline — **the clock stops too**, so a quest suspended for three in-game
  days is not instantly expired the moment Townstead comes back;
- shows an amber **"On hold — waiting on a mod that is not installed"** line in the quest log;
- stays abandonable, from both the log and the villager menu;
- and picks up exactly where it left off if Townstead returns.

Suspension is decided fresh every pass rather than written into the save, so recovery needs no
migration and nothing can go stale.

**Since 1.7.0 Townstead content is not loaded at all without Townstead.** Every quest, project and
situation that needs Townstead — in any phase, including a project whose first phase is only a donation —
is left out of the registries, so nothing offers it. A quest or project already under way keeps its
record: it stays in the log, paused and named ("needs Townstead"), its clock stops, rewards it owes wait
rather than failing, and a follow-up it earned is seeded once Townstead returns. Adding or removing the
mod needs a restart.

The same applies at a finer grain: if a Townstead update moves one internal method, only the quests
that declared the capability that needed it suspend.

---

## Commands

All at permission level 2 (read-only except `/mcaquests repair`).

| Command | What it tells you / does |
|---|---|
| `/mcaquests compat townstead status` | Townstead's detected version and variant (`api-v1-r<revision>` on the typed path, the MCA root it was built against on the reflective path), which path is bound ("Bound through: …"), how many of the capabilities this path can offer bound, which did not, which this Townstead does not offer at all, any `api.v1` member that is absent or drifted, the world's switched-off systems and needs (1.8.2), and the feature toggles. With `debugBindingLogs` on it also reports the performance counters |
| `/mcaquests compat townstead probe` | Checks each capability by **actually using it** against a nearby villager — "bound" and "returns something" are not the same thing. Read-only throughout: the work and conversation events and Chronicle recording can only be shown bound, because proving them would write to the world, and the work, stock and politics reads need a villager with a home village and say so when there is none |
| `/mcaquests compat townstead snapshot` | The nearby villager's state, printed as quest-author paths you can paste into a condition |
| `/mcaquests compat townstead buildings [villageId]` | Lists the unified building evaluation for the specified village (or nearest village to a player), including bridge/version, ID, raw type, canonical family, tier, size, raw MCA completeness, resolved completeness status (`COMPLETE`, `VERIFIED_LEGACY_SYNTHETIC`, `INCOMPLETE`, `UNKNOWN`), evidence source, and verification/rejection reason |
| `/mcaquests debug active` | Includes bound village ID + dimension, Townstead bridge, baseline presence/schema/rule, candidate building ID/type/tier/size/raw completeness, evidence/rejection reason, and last poll result for building objectives (bounded, on-demand) |
| `/mcaquests repair <player> <copy> accept-building <objectiveIndex> <buildingId> [confirm [reason]]` | Narrowly scoped operator recovery when legacy save data cannot distinguish an eligible building from a lost baseline: previews changes, issues a short-lived confirm token, checks stale-state/building movement on confirm, writes an audit entry on `ActiveQuest`, never auto-completes or pays rewards, and never affects other players |

---

## Legacy 0.7.x synthetic buildings, recovery & upstream incompatibilities

### Read-only legacy 0.7.x synthetic building verifier (`LegacySyntheticBuildingVerifier`)

In Townstead `0.7.6` (`EnclosureBuildingSync` / `DockBuildingSync`), synthetic enclosures and docks write at
most eight positions per block ID to MCA's `blocks2` NBT tag as compound `{x, y, z}` entries. On NeoForge
MCA builds using `BlockPos.CODEC` list encoding (observed in **MCA `7.7.36-beta.3+`** and **`7.8.x`**,
verified against real 1.21.1 `BlockPos.CODEC`), those compound entries decode as zero blocks, causing MCA's
`Building.isComplete()` to return `false` (`decodedBlocks=0` vs the stock pen minimum of `6`). Single-material
docks at tiers `2` and `3` (`dock_l2` requires `24`, `dock_l3` requires `48`) can also be undercounted by the
8-per-block-ID cap even when compounds decode cleanly.

When MCA reports `complete=false` (with `0` decoded blocks) or a synthetic building hits the 8-per-ID cap on
Townstead `0.7.x`, MCA: Quests consults a narrow, read-only verifier without modifying Townstead or MCA state
or registries:

- Reads `TownsteadVillageSavedData.getRecord(level, villageId).buildings()` only for a building already
  registered in the contracted world and village matching geometry and family (`enclosure` / `dock`).
- Checks Townstead suppression (`EnclosureSuppression` / `DockSuppression`), loads **no chunks**, uses a
  bounded 2D horizontal loaded-chunk closure precheck before invoking `EnclosureScanner.scan` when chunks at
  the full 48-block scan radius are unloaded, rejects broken/open enclosures, mismatched bounds, and stale dock
  tiers via `DockScanner.scanForReport`, and caches per-key outcomes for `20` ticks (`MAX_CACHE_ENTRIES = 256`).
- Surfaces verified results transparently as `VERIFIED_LEGACY_SYNTHETIC` (`MCA_LEGACY_SYNTHETIC_VERIFIED`).

### Recovering an existing stuck `0/1` quest copy

1. Update MCA: Quests and confirm the building status with `/mcaquests compat townstead buildings <villageId>`
   and `/mcaquests debug active`. If the building now evaluates as `COMPLETE` or `VERIFIED_LEGACY_SYNTHETIC`
   and is eligible under the copy's baseline, the next eligible server poll (`0/1 → 1/1`) advances it
   automatically without reacceptance, relogging, or rebuilding.
2. Only if an older copy still shows `PRE_EXISTING` (for example, an incomplete/compound building captured in
   an old pre-2.0.2 baseline before proof existed) and cannot be distinguished automatically, an operator with
   permission level 2 may run:
   - `/mcaquests repair <player> <quest_or_prefix> accept-building 0 <buildingId>` to preview and obtain the
     confirmation token;
   - `/mcaquests repair <player> <quest_or_prefix> accept-building 0 <buildingId> confirm <reason>` to accept
     that exact verified building into the copy without auto-completing or granting rewards early.

### Upstream incompatibilities Quests cannot fix directly

- **Townstead `0.7.6` vs MCA `7.7.36-beta.3+` compound `blocks2` encoding & Townstead `0.7.6` spirit/work:**
  Because MCA: Quests never mutates MCA or Townstead saves, Townstead `0.7.6` buildings stored with compound
  `blocks2` on MCA `7.7.36-beta.3+` still appear as `rawComplete=false` inside Townstead's own `0.7.6`
  building/spirit/work checks (which rely on MCA's `Building.isComplete()`). MCA: Quests verifies eligibility
  read-only for quest/project/anchor evaluation; updating to Townstead `0.8.x` (version-specific `McaBuildingNbt`)
  or a matching MCA release resolves Townstead's own spirit aggregation upstream.
- **Townstead `0.7.6` single-material dock cap:** On `0.7.6`, a pure-slab `dock_l2`/`dock_l3` stores at most
  `8` entries per block ID in MCA `blocks2`, below MCA's block-count thresholds unless scanned live.
- **Townstead `0.7.6` + MCA `7.8.4` (`1.21.1`):** Observed crashing during server startup in NeoForge mod init
  (`MixinTransformerError` inside MCA `EntityAttributeCreationEvent`).
- **MCA `1.21.1-SNAPSHOT` vs release range `[7.7,8)` (`1.21.1`):** Snapshot-versioned MCA builds report version
  `1.21.1-SNAPSHOT`, which NeoForge rejects against MCA: Quests' `[7.7,8)` dependency range; paired release/beta
  MCA builds (`7.8.0-beta.1+1.21.1`, verified with `townstead-0.8.1+1.21.1`) load normally.

---

## What happens when things aren't installed, or come and go

| Situation | Result |
|---|---|
| Townstead absent | Types register and packs parse, but every definition that needs Townstead is left out of the registries (1.7.0) — one INFO line per kind says how many. No Townstead class is loaded |
| Townstead present, all capabilities bound | Everything in this document works |
| Townstead present, some capabilities missing | One WARN naming them. Content declaring those capabilities is ineligible; everything else works. `status` lists what is missing |
| Townstead installed but unbindable | One WARN, the integration disables itself, the server keeps running |
| Townstead removed from an existing world | Active quests suspend as described above. The world loads normally |
| Townstead restored | Suspended quests resume against their **original** baselines. Nothing is duplicated and nothing is re-announced |
| `enabled = false` | As "absent", except one INFO at startup saying so |

---

## Building against the Townstead API

Townstead publishes no Maven artifact for `api.v1`, so the build fetches its sources at a pinned
commit (`townstead_api_commit` in `gradle.properties`) into `.gradle/townstead-api/<commit>/` and
compiles them itself (the `buildTownsteadApiJar` task), producing
`build/townstead-api/townstead-api-<version>-v1.jar`. Nothing from that jar is shipped; Townstead
supplies the real classes at runtime.

Three `-P` properties change how that compile happens:

| Property | Effect |
|---|---|
| `-PtownsteadApiJar=<jar>` | Compile against an explicit API jar instead of fetching source. Validated: it must contain `api/v1/TownsteadApiV1.class` and nothing outside `api/v1`. |
| `-PtownsteadApiSources=<checkout>` | Compile the API from a local Townstead checkout instead of downloading it. |
| `-PtownsteadApi=reflective-only` | Build without the typed adapter at all. The artifact is named `mcaquests-<version>-reflective-only.jar` and binds every Townstead the way releases before this one did. |

`verifyReobfJar` guards the result: a `typed` build must carry the compiled adapter classes, declare
`MCAQuests-Townstead-Api: typed:<commit>` in its manifest, and its jar name must not contain
`-reflective-only`; a `reflective-only` build must not carry the adapter classes, and its jar must be
both named and declared `reflective-only`.

---

## Release checklist

These need a real client and a dedicated server with MCA and Townstead installed, so they are not part
of the automated suite — MCA's mixins ship without a refmap and cannot load in a development run, which
makes an in-development GameTest against an MCA villager impossible. Run them before shipping.

**Installation matrix**

| MCA line | Townstead | Client | Server | Expect |
|---|---|---|---|---|
| 7.6.x | absent | ☐ | ☐ | 1.3.x behaviour, unchanged, nothing logged |
| 7.7.x | absent | ☐ | ☐ | As above |
| matched | 0.7.5 | ☐ | ☐ | `status` reports `FULL` |
| matched | 0.7.6 | ☐ | ☐ | `status` reports `FULL` |
| matched | 0.8 (api.v1) | ☐ | ☐ | `status` reports `FULL`, "Bound through" says `api-v1` |
| matched | removed after a save | ☐ | ☐ | World loads; active quests suspend; abandonable |
| matched | restored | ☐ | ☐ | Original baselines resume; nothing duplicated |
| mismatched MCA/Townstead | — | ☐ | ☐ | A clear loader or binding message, **not** a crash and **not** a misleading `FULL` |

**Scenarios**

1. ☐ Spawn an MCA villager; `snapshot` prints a complete, sensible state.
2. ☐ A hunger quest freezes its baseline on accept and completes only on observed recovery.
3. ☐ Thirst content is not offered when Townstead has thirst gated off, and works when it is on.
4. ☐ A rest quest's hold resets when the villager is interrupted.
5. ☐ A profession XP reward respects the daily cap, and tiers up correctly across a day boundary.
6. ☐ A skill reward applied twice is an idempotent success, not an error.
7. ☐ A registered building completes a building objective; a lookalike pile of blocks does not.
8. ☐ Spirit delta, tier and identity-change objectives all complete.
9. ☐ `townstead_healthy_residents` refuses to complete on fewer than `minimum_observed` loaded villagers.
10. ☐ Collapse, tier, building and spirit signals each fire once — whichever of the event and the scan
    notices first — and do **not** replay after a restart.
11. ☐ Inventory delivery is exact-once; a full villager refuses the hand-over and the player keeps the goods.
12. ☐ An active quest survives Townstead being removed, suspends, and resumes its original baseline when restored.
13. ☐ Completion still succeeds when a reaction dispatch throws.

**What 1.7.0 verified.** On production Forge dedicated servers the Townstead fixture reported `FULL`,
15 of 15 capabilities, against Townstead 0.7.6 and 0.7.7 legacy (MCA 7.6.26) and 0.7.7 modern (MCA
7.7.1-beta.2), all through the reflective binding, and against a Townstead 0.8.0 built from the pinned
`api.v1` commit through `api-v1` (variant `api-v1-r4`). That 0.8.0 build needed a one-line local guard:
the unreleased alpha loads a client-only class during the server's datapack load and cannot start a
dedicated server as published. On every build it covered scenario 1 and the
daily-cap half of scenario 5; scenario 6 on 0.8, the only build whose registry had a known skill to
learn. The reliability fixture's restart row covered the content half of scenario 12 — Townstead removed,
its content excluded and the outage recorded, then restored and credited — without a real player.
NeoForge rows ran 0.7.6 and 0.7.7. The run results and exact versions are in the `1.7.0` changelog entry. The client column and the remaining scenarios still need a person.

**What 1.8.2 verified.** Against the released Townstead 0.8.0 (Forge 1.20.1, with MCA 7.7.1-beta.5) on a
production dedicated server, through the Townstead runtime fixture: `FULL` with 25 of 25 capabilities,
world settings and a live switch, careers, need bands, a real MCA village's buildings and stock, and a story
recorded from each bundled Chronicle template. Also against Townstead 0.7.6 (`FULL`, 15 of 15, reflective)
and without Townstead, on Forge and on NeoForge 21.1.250. The rows, versions and results are in this
release's changelog entry. NeoForge has no Townstead 0.8.0 release to test against.

Part of scenarios 1, 5 and 6 need no client at all: `./gradlew townsteadRuntimeTestJar -PtownsteadRuntimeFixture=true`
builds a disposable fixture mod that spawns an MCA villager on a dedicated server, reads its state
(scenario 1), then awards profession XP past any daily cap and confirms the award lands capped (the
daily-cap half of scenario 5 — the day-boundary tier-up still needs a real clock and a client; on 0.7.x a
further award that day is refused, while Townstead 0.8.0's cap is soft and lands its track's
`over_cap_percent`, 25 by default, of whatever goes past it), and learns then forgets a known skill twice each to confirm both
are idempotent (scenario 6). Outcomes are written to `townstead-fixture-results.txt`. Run the built
jar on a dedicated server alongside MCA and Townstead with `-Dmcaquests.townstead.fixture=true`.

**Performance** — on a dedicated server with 100+ villagers, `debugBindingLogs` on, check
`status`: average scan under 1 ms, no scan above 5 ms, and cache hits clearly outnumbering reads.

**UI** — the Quests button is visible and overlaps nothing at GUI scales 1–4 with Townstead's Pose
button present; Talk still opens Townstead's RPG dialogue afterwards and restores camera and HUD; the
quest log's context lines show only what the quest is about.

---

## FAQ

**Do I need Townstead?** No. Without it MCA: Quests behaves exactly as it did in 1.3.x.

**Will my existing quests break?** No. Every new field is optional and every new type is additive. A
pack written for 1.3.x loads unchanged.

**Can I write Townstead quests without Townstead installed?** Yes — the types register regardless, so
your pack parses and validates. Definitions that need Townstead are then left out of the registries until
Townstead is there (`/mcaquests validate` lists how many).

**How do I train villagers for A Working Village?** It asks for residents of *that* village at
**Townstead profession tier 2** (Apprentice) — Townstead's work tier, not vanilla trading. Residents earn
it by working their trade; any trade with a Townstead track that reaches tier 2 counts. Open the project
card and press **Details** to see who was counted and why. Before 1.7.0, a binding defect in MCA: Quests
could make every trade read as having no track on some server starts, so no resident was ever counted;
that is fixed.

**What are the "welcoming points" in Known Far and Wide?** Townstead's **Tourism** spirit. A completed,
registered inn gives +2. Since 1.7.0 it is measured from when the project began, so the inn you built for
the project counts.

**Why does my Townstead quest say "On hold"?** Townstead is not installed, the specific capability that
quest needs did not bind, or — since 1.8.2 — the world has switched off the Townstead system it runs on,
or Townstead is not simulating the need it reads for that villager. The quest's line says which. Run
`/mcaquests compat townstead status`.

**My villager changed jobs. What happens to their profession quest?** Since 1.8.2 the quest stays about
the career it was accepted for. It pauses while they practise another one, keeps every point, and
resumes when they return — unless it asked not to care which career they practise now, in which case it
keeps counting the original career's own progress.

**Why did my villager only get 40 of the 120 XP I awarded?** Townstead's daily cap. That is deliberate,
and the reward reports what actually landed rather than what was asked for. On Townstead 0.8.0 the cap is
soft: past it, the career's `over_cap_percent` of the excess (25 by default) still lands.

**Why will my villager not take the bread?** Their inventory is full. The hand-over is refused rather
than the goods vanishing — you keep them.

**Does the client need Townstead?** No. Everything Townstead-related is read on the server and sent as
finished text, so a vanilla-ish client sees the same thing.
