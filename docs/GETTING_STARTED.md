# Getting Started

**MCA: Quests** turns **Minecraft Comes Alive: Reborn** villagers into quest givers with multi-offer conversations, branching relationship chains, shared multi-stage village projects, dynamic village emergencies, a reputation and title Journal, and **Wayfinder** guidance.

Everything is **server-authoritative** and **datapack-driven**: quest selection, progress tracking, item transfers, and rewards are validated on the server, and every quest, project, situation, reputation ladder, and villager voice pool is plain JSON.

---

## Supported versions and loaders

MCA: Quests is maintained across four version/loader targets. Check the target you are playing on before installing optional companion mods:

| Target | Mod Version | Loader Requirement | Java | MCA Reborn Requirement | Protocol | Notes |
|---|---|---|---|---|---|---|
| **1.20.1 Forge** | `2.0.2` | Forge `47.x` (`47.4.10+`) | Java 17 | `[7.6, 8)` | `"23"` | `2.0.2` release (Wayfinder, Emergent Narrative, 4-tab Quest Book, Runecraft Living Economy/Civic & Notice Board, Cinematic Quest UI theme, MCA: Mob Compatibility `0.4.2`, plus built-in MCA: Kingdoms bridge) |
| **1.21.1 NeoForge** | `2.0.2` | NeoForge `21.1.0–21.1.x` (`21.1.268`) | Java 21 | `[7.7, 8)` (verified `7.8.2`) | `"23"` | `2.0.2` parity (Wayfinder, Emergent Narrative, 4-tab Quest Book, Runecraft Living Economy/Civic & Notice Board, Cinematic Quest UI theme, MCA: Mob Compatibility `0.4.2`, Townstead `0.7.x`/`0.8.1` `api.v1`, `ExternalContractApi`, Numismatic `4.0.0`/`2.0.1` purse bridge, Runecraft/Immersive bridges, FTBQ `2101.1.37+`, Reputation `0.7.2`, Crime `1.0.1`, plus built-in MCA: Kingdoms bridge); auto-migrates `ForgeCaps` player saves |
| **1.20.1 Fabric** | `1.3.0` | Fabric Loader `0.16.14+` & Fabric API `0.92.0+` | Java 17 | `7.7.1-alpha.2` (`>=7.7.1-alpha.2 <7.8.0`) | `9` | Pre-Wayfinder feature set (1.3.0); supports FTB Quests & Create: Numismatics; see [Ports & Migration](PORTS_AND_MIGRATION.md) |
| **26.2 Fabric** | `1.6.4` | Fabric Loader `0.19.5+` & Fabric API `0.160.0+` | Java 25 | `>=8.1.11` | `17` | Requires Forge Config API Port (`26.2.1+`); core + MCA: Reputation + JourneyMap/Xaero; see [Ports & Migration](PORTS_AND_MIGRATION.md) |

---

## Dependencies

MCA: Quests registers the **`mcaquests:notice_board`** block, item, block entity, and crafting recipe for local settlement logistics, adds **no new entities**, and requires **MCA Reborn** to run. Both the client and the server must install MCA: Quests with matching network protocol versions.

| Mod | Requirement | Side | Notes |
|---|---|---|---|
| **MCA Reborn** | **Mandatory** | Client & Server | Bound by name across MCA's package layouts on Forge 1.20.1 / NeoForge 1.21.1 / Fabric 26.2; strictly pinned to `7.7.1-alpha.2` on Fabric 1.20.1 |
| **Architectury API** | Conditional | Client & Server | Required at runtime by **MCA Reborn 7.6.x** on 1.20.1 Forge and **MCA 7.7.1-alpha.2** on 1.20.1 Fabric; optional/unused on MCA 7.7+ Forge, 1.21.1 NeoForge, and 26.2 Fabric |
| **Forge Config API Port** | **Mandatory (26.2 Fabric only)** | Client & Server | Supplies `ForgeConfigSpec` / `ModConfigSpec` on Fabric 26.2 |
| **Townstead** | Optional (`[0.7.5, 0.9)`) | Client & Server | Adds villager needs, shifts, careers, buildings, spirit, Chronicles, and 79 quests / 12 projects / 14 situations (reflective `0.7.x` and typed `0.8.x` `api.v1` on both Forge 1.20.1 & NeoForge 1.21.1) |
| **MCA Capitals** | Optional (`1.3.5+`) | Client & Server | Adds sovereign/court quests (`8` quests, `2` situations); requires MCA `7.7.1-alpha.2+` (Forge & NeoForge) |
| **Bountiful** | Optional | Client & Server | Links bounty boards and cash-ins to quests; adds 3 quests + optional Ice & Fire bounty pools (Forge & NeoForge) |
| **Ice & Fire** | Optional | Client & Server | Original or Community Edition; adds 8 dragon/dread/armor quests (Forge & NeoForge) |
| **FTB Quests** | Optional (`2001.4.22` Forge / `2101.1.37+` NeoForge) | Client & Server | Two-way bridge: 10 FTB tasks, 3 FTB rewards, and MCA-side conditions/objectives/rewards |
| **MCA: Reputation** | Optional (`0.2+`, verified `0.6.6+`) | Client & Server | Canonical village standing, incidents, villager opinion, and public profiles |
| **MCA: Crime** | Optional (`0.9.7+`) | Client & Server | Wanted refusals, jail clock pause, arrest/crime narrative events, and `crime_status` condition (Forge & NeoForge) |
| **MCA: Conversations** | Optional (`2.0.2` / `[0.8,)`) | Client & Server | Voiced personality quest dialogue, topic objectives, Cinematic header shortcut, and narrative conversation hooks |
| **MCA: Kingdoms** | Optional | Client & Server | Built-in bridge on both `1.20.1` Forge and `1.21.1` NeoForge (`mcakingdoms:*` gates, faction standing, institutional commissions, `KingdomNarrativeBridge`) |
| **Create: Numismatics / Numismatic Overhaul** | Optional (`4.0.0` / `2.0.1` on `1.21.1`) | Client & Server | Pay `mcaquests:currency` rewards in coins by setting `currencyProvider`; Numismatic purse debiting included |
| **JourneyMap** | Optional (`6.0.0+`) | **Client only** | Map-only automatic quest waypoints and persistent pins |
| **Xaero's Minimap** | Optional (`26.0.0+`) | **Client only** | Automatic quest waypoints and session pins (active dimension only) |
| **Map Atlases** | Optional (`1.20-6.0.20` on 1.20.1 Forge; `1.21-6.7.3` & `1.21-7.0.1` + Moonlight `3.9.6` on 1.21.1 NeoForge) | **Client only** | Fullscreen atlas, minimap, and held-atlas overlays plus native pins |

See [Compatibility](COMPATIBILITY.md) for full version rules and integration details.

---

## Installation

1. Install the matching mod loader (Forge, NeoForge, or Fabric) for your Minecraft version.
2. Place **MCA Reborn**, **MCA: Quests**, and any loader-required library (**Architectury API** for 1.20.1 MCA 7.6 / Fabric 1.20.1, or **Forge Config API Port** for Fabric 26.2) into `mods/`.
3. Add any optional mods you want to integrate with (such as Townstead, FTB Quests, JourneyMap, or Xaero's Minimap).
4. Launch the game or server. On multiplayer servers, install MCA: Quests on **both** the server and every client.

---

## Controls and keybinds

Open **Options → Controls → Key Binds** and scroll to the **MCA: Quests** category. Only the HUD tracker toggle ships bound by default:

> [!NOTE]
> **Default `J` keybind conflict with MCA: Conversations `2.0.0`:** Both MCA: Quests (`key.mcaquests.toggle_hud`) and MCA: Conversations `2.0.0+` (`key.mcaconversations.open_journal`) bind **`J`** by default. If you play with both installed, rebind one key in Options → Controls → Key Binds.

| Keybind | Translation Key | Default | What it does |
|---|---|---|---|
| **Show/Hide Quest Tracker** | `key.mcaquests.toggle_hud` | `J` | Toggles the on-screen quest & project tracker HUD |
| **Open Quest Log** | `key.mcaquests.quest_log` | Unbound | Opens your active Quest Log (with tabs to switch to the Journal) |
| **Open Journal** | `key.mcaquests.journal` | Unbound | Opens your Reputation, Earned Titles, and Completed Quests archive |
| **Follow Next Quest** | `key.mcaquests.cycle_tracked` | Unbound | Cycles Wayfinder guidance: `Auto` → each active quest → each active project → `Off` |
| **Inspect Quest Task** | `key.mcaquests.inspect` | Unbound | Activates the **Action Lens** (hold or toggle per `actionLensMode`) to check what the block or entity under your crosshair means |
| **Open Task Details** | `key.mcaquests.detail` | Unbound | Opens the **Task Details** page for the currently followed or recommended task |

---

## Your first 10 minutes

![Cinematic villager quest card offering A Fire That Stays with objectives and emerald rewards](/screenshots/docs/mca-quests/cinematic-quest-dialogue-card.webp "Redesigned 2.0 quest dialogue card integrated with MCA Conversations framing.")

1. **Find an adult MCA villager.** Walk up to any adult villager (farmers, guards, librarians, or even jobless villagers) and **normal right-click** them to open MCA's interaction menu.
   - Do **not** sneak-right-click: sneak-right-click is MCA's own trade/inventory shortcut and is intentionally left untouched.
2. **Open the Quests menu.** Click the **Quests** button injected directly below *Interact* in MCA's villager menu.
   - If the villager is sponsoring a shared community goal, a **View Project** button also appears at the bottom of their Quests menu.
3. **Review and accept an offer.** Villagers present up to 3 offers at a time (configurable via `offersPerVillager`), showing flavor dialogue, difficulty pips, objectives, and reward icons with tooltips. Click **Accept** on a job you want, or **Decline** to swap it out.
4. **Follow your quest.** Newly accepted quests are prioritized by Wayfinder recommendations when in **Auto** mode (or you can open your **Quest Log** and click the compass button to **Follow** a specific quest or step).
   - The **HUD tracker** shows what to do next, live progress, distance, compass bearing, and coordinates.
   - The **world marker** highlights the person, block, village, or search area you need next.
   - Need help? Click **Ask about this quest** in the villager menu or open **Task Details** from the Quest Log.
5. **Complete, decide, or hand in goods.**
   - For gathering, crafting, hunting, or exploration tasks, finish the objectives in the world; a toast + chime notifies you when the quest is ready (`NarrativeToast` also notifies you of `2.0.0` opportunity claims and narrative choice outcomes per `[client] narrativeNotificationsMode`).
   - For quests carrying a `2.0.0` branching graph (`QuestGraphDefinition`), open **Task Details** from the Quest Log to make interactive **Narrative Decisions** (`QuestDetailScreen`).
   - For **delivery** quests, return to the recipient, open **Quests**, and click **Deliver** (or **Deliver & complete**), or hold the item and use MCA's **Gift** button to hand them over one at a time.
   - Click **Complete** on a ready quest to collect your currency, items, XP, MCA hearts, and village reputation.
6. **Browse the 4-tab Quest Book (`Log`, `World & Opportunities`, `Journal`, `World Chronicle`).** Switch tabs at the top of the Quest Log screen to manage active quests (**Log**), browse and claim emergent village affairs (**World & Opportunities**), track village standing, earned titles, and completed quests (**Journal**), and read verified facts vs. rumors in **World Chronicle**.
