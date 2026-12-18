# Wayfinder, Tracker & Maps

Introduced in **1.9.0 (Wayfinder)**, MCA: Quests builds a single server-side guide for every active quest and followed community project. The HUD tracker, Quest Log, Task Details page, world marker, map waypoints, villager directions, and Action Lens all read from that exact same guide so they never disagree about where to go or what counts.

---

## Guidance modes: Auto, Following, Off

Your guidance mode is persisted per player and works across restarts:

| Mode | What it does |
|---|---|
| **Auto** | The server recommends the highest-priority task and explains why. Priority order: active nearby dangers → the task you just advanced or accepted → a ready turn-in nearby → nearby work → work with a place → any actionable task. |
| **Following** | Locks onto **one exact quest, village project, or single objective step**. Even if that task has nowhere to mark yet (for instance, gathering before delivery), Wayfinder **never swaps it** for a different quest. |
| **Off** | Draws **no** world marker, **no** villager outline, and **no** automatic map waypoints, and withholds coordinates from the guidance feed. Your Quest Log and Task Details remain available whenever you open them. |

### Switching modes

- Click the **Guidance** cycle button at the top of the **Quest Log** (`Auto` / `Following` / `Off`), or
- Click the **compass/dot icon** on any quest or project card in the Quest Log (or **Follow** / **Follow this step** inside Task Details), or
- Press your **Follow Next Quest** keybind (`key.mcaquests.cycle_tracked`) to cycle `Auto` → each quest → each project → `Off`.

By default (`guidanceAutoAdvance = true`), when a task you are **Following** ends, guidance returns to **Auto**; set `guidanceAutoAdvance = false` in `mcaquests-client.toml` to drop to **Off** instead.

---

## Quest Log, Task Details & Ask a Villager

### Quest Log

Open the **Quest Log** via your keybind (`key.mcaquests.quest_log`). A top tab strip switches between **Quest Log** and **Journal**.

![MCA Quests Quest Log screen listing active villager errands, descriptions, and item delivery objectives](/screenshots/docs/mca-quests/quest-log-screen.webp "Filter active, ready, and timed villager contracts alongside objective bars inside the Quest Log.")

- Each active quest card shows its title, giver and village, chain label, difficulty, objective progress bars, destination line, and quick action buttons:
  - **Abandon** (confirm prompt; works even if the giver is dead or unloaded)
  - **Follow / Stop following** (pins or unpins Wayfinder focus)
  - **Details** (scroll icon — opens **Task Details**)
  - **Copy coordinates** (copies X Y Z to clipboard when the step has a position)
  - **Map…** (opens **Map actions** when JourneyMap, Xaero's Minimap, or Map Atlases is installed)
  - **Show area** (outlines valid build/defend/breed/tame zones in the world for `showBuildAreaSeconds`, default `60`s)
- Participating **Village Projects** also list below your active quests with Follow, Details, and **Show build area** controls.

### Task Details

Click the scroll icon on any task in the Quest Log (or press **Open Task Details** for the followed task) to see:

- **Next action:** Exact sentence of what to do next, why if blocked/waiting, current progress and unit, and what comes afterward.
- **Action buttons:** Follow / Stop following, **Show area**, **Copy coordinates**, **Map…**, and **Inspect in the world** (toggles the Action Lens without needing a keybind).
- **Steps:** Every objective in the task with a **Follow this step** button, **What counts** rules, **Supplies**, **People and places**, and pack-authored **Hints**.
- **Recent progress:** Short history of what recently counted (when `guidanceProgressFeedback = true`).
- **Why is there no marker?:** Explains whether guidance is Off, another task is followed, `showQuestMarker` is disabled, no map mod is installed, the step is non-spatial, a search is running, or the quest is paused.

### Asking a villager for help

In any villager's **Quests** menu, active **In Progress** and **Ready** quests include an **Ask about this quest** button. Choosing it lets you ask six questions answered directly by the server guide in the villager's voice:

1. *Where should I go?* (Withheld objectives reveal pack hints one more at a time each time you ask.)
2. *What exactly do you need?*
3. *How do I do that?*
4. *Why did that not count?*
5. *Who can help me?*
6. *What should I do next?*

---

## Action Lens

Bind **Inspect Quest Task** (`key.mcaquests.inspect`) in Controls—or click **Inspect in the world** inside Task Details—to activate the **Action Lens**. Look at any villager, creature, or block within `guidanceInspectDistance` (default `12` blocks, range `4–32`) to see a live, server-verified verdict beside your crosshair:

| Symbol | Verdict | Meaning |
|---|---|---|
| `✔` | **Counts** | Interacting with, placing, breaking, talking to, or trading with this target will advance an active task |
| `◆` | **Expected** | Target matches what a task expects (e.g. breeding/taming candidate or active objective entity) |
| `○` | **Already** | Already counted (for example, you already talked to this villager or placed at this coordinate) |
| `▶` | **Not yet** | You need to finish another step or requirement first (e.g. outside area, missing prerequisite) |
| `✖` | **No** | Does not count (wrong profession, wrong village, wrong block, or quest paused) |
| `◇` | **Subject** | This entity is the bound subject of one of your tasks (such as an escortee or defend target) |
| `–` | **Unrelated** | Not part of any active task (hidden if `actionLensShowUnrelated = false`) |

Configure **Hold** vs **Toggle** behavior under `[client.inspection]` (`actionLensMode`).

---

## HUD Tracker, World Marker & Outlines

### HUD Quest & Project Tracker

![Clean top-left MCA Quests HUD panel listing active objectives for Casimira, Francia, Delia, and Balasi](/screenshots/docs/mca-quests/quest-wayfinder-hud.webp "Pin live quest progress cleanly on your HUD while gathering resources across settlements.")

- Toggled with **`J`** (`key.mcaquests.toggle_hud`).
- **Three verbosity presets** (`trackerPreset`):
  - `HELPFUL` *(default)* — Shows the followed or recommended task in full (action, progress, destination, blockers) and every other task as one compact line.
  - `QUIET` — Shows titles and the followed task's action only.
  - `DETAILED` — Shows every task in full, including next steps and progress semantics.
- **Visual options:** Anchor to any screen corner (`TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`), set X/Y pixel offsets, text scale (`50–200%`), background style (`PANEL` nine-sliced frame or `SHADED` translucent wash), and opacity (`0–100`).
- **Progress feedback & tooltips:**
  - Earned progress flashes a brief line under the tracker (`showProgressFeedback`, `4` seconds) with an optional quiet sound (`progressFeedbackSound`).
  - Item tooltips on goods still owed for active delivery quests display *Needed for: &lt;Quest&gt; · N remaining* (`showQuestItemTooltips`).
  - Accessibility: enable `narrateGuidance = true` to have the narrator read followed-task action changes and progress updates (distances are never narrated).

### In-world Quest Marker & Edge Indicator

- **World Marker** (`showQuestMarker = true`, max range `questMarkerMaxDistance = 256` blocks): Draws a compact 24 px diamond frame with an action verb label (*Talk*, *Deliver*, *Build*, *Protect*, *Search*, *Return*), glyph, and ground ring, fading smoothly as you arrive.
  - **Styles** (`questMarkerStyle`): `COMPACT`, `ICON_ONLY`, or `HIGH_VISIBILITY` (adds a translucent beam column).
  - **Occlusion** (`questMarkerOcclusion`): `DIM_OUTLINE` (faint hollow diamond behind terrain), `HIDDEN`, or `FULL`.
  - **Accessibility:** `questMarkerHighContrast = true` switches to high-contrast white/black shapes; `questMarkerReducedMotion = true` disables fade animations.
- **Off-screen Edge Indicator** (`[client.marker.edge]`): Draws an edge arrow with distance when the target is outside your screen or behind you (`mode = AUTO` / `OFFSCREEN_ONLY` / `OFFSCREEN_OR_OCCLUDED` / `DISABLED`), with configurable smoothing (`smoothingMs`) and anti-flicker hysteresis.
- **Villager Outlines** (`highlightQuestTargets = true`): Outlines the target villager of your followed/recommended task through walls **for you alone** (per-player client rendering, never visible to other players unless legacy `highlightUsesGlowingEffect = true` is turned on). Steps whose location is `REGION` or `WITHHELD` never outline the target.

### Cross-dimension routing & whereabouts memory

- **Portal routing:** For `visit_dimension` or cross-dimension `source` goals, Wayfinder points to the nearest lit Nether portal, the nearest End stronghold (labelled as a search area), or a portal you previously walked through (including modded portals in `#mcaquests:route_portals`).
- **Whereabouts memory (`guidanceRememberWhereabouts = true`):** Remembers up to `64` loaded quest-giver sightings and `16` used portals per player for `20` in-game days (`guidanceWhereaboutsMaxAgeDays`), so an unloaded giver still displays *"last seen near…"* instead of leaving you guessing.

---

## Map & Minimap Integrations

All map integrations are **optional and client-side only** (master toggle: `mapWaypoints = true`). Set `mapWaypointsFollowedOnly = true` to sync only your currently followed/recommended task instead of all active tasks, and toggle `mapWaypointsSuggestedSources` to hide/show suggested source & search markers.

### JourneyMap (`6.0.0+`)

- Discovered via JourneyMap's client plugin API (`@JourneyMapPlugin`, `IClientPlugin`).
- Creates **map-only** automatic waypoints (`showOnMap` on; in-world icon & beacon off so they never fight MCA: Quests' own 3D marker).
- Supports destinations in **every dimension**. Automatic waypoints are never saved to JourneyMap's player file, so uninstalling MCA: Quests leaves zero leftover waypoints.
- Clicking **Map… → Save** in the Quest Log drops a **persistent** JourneyMap waypoint that you own.

### Xaero's Minimap (`26.0.0+`)

- Bound reflectively to Xaero's third-party waypoint store under origins `mcaquests:quests` (automatic) and `mcaquests:pins` (manual).
- Because Xaero third-party waypoints carry no dimension field, Xaero shows **only destinations in your current dimension**.
- On Xaero-only installs, manual pins are explicitly labelled **session waypoints** (they last until you quit/disconnect and are never written to Xaero's saved files).

### Map Atlases (`1.20-6.0.20` on Forge / `1.21-6.7.3` & `1.21-7.0.1` + Moonlight `3.9.6` on NeoForge)

- Draws quest markers directly onto Map Atlases' **fullscreen atlas screen** (`mapAtlasesWorldMap`), **native minimap** (`mapAtlasesMinimap`), **held atlas item** (`mapAtlasesInHand`), and a primary **rim arrow** (`mapAtlasesPrimaryEdgeArrow`).
- Adds a **Quest destinations** list button and **Focus followed quest** button to the fullscreen atlas screen; clicking a marker opens the list or **Map actions** (`Show in atlas` and `Save pin in Map Atlases`).
- Supports `COVERED_MAPS` vs `EXPLORED_PIXELS` coverage policies and `SHOW_WITH_HEIGHT_HINT` vs `STRICT_SLICE` vertical layer filtering. See [Compatibility](COMPATIBILITY.md) and [Configuration](CONFIGURATION.md) for every option.
