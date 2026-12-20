# MCA: Quests

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-brightgreen)](https://www.minecraft.net/)
[![Loader](https://img.shields.io/badge/Loader-Forge%2047.x-1f425f)](https://files.minecraftforge.net/)
[![Requires](https://img.shields.io/badge/Requires-MCA%20Reborn%207.6.x%20%2F%207.7.x-orange)](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE.md)

An RPG-style, **datapack-driven quest system** for **[Minecraft Comes Alive: Reborn](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn)** villagers. Right-click a villager, open the new **Quests** menu, accept a job, complete it out in the world, and turn it in for items, XP, status effects — and a meaningful boost to your **MCA hearts** with that specific villager.

> Server-authoritative and fully data-driven: every quest is a JSON file, so modpacks and players can add their own without writing code.

---

## Features

- 🌱 **Emergent Storytelling & Living World (`2.0.0`)** — MCA: Quests `2.0.0` introduces persistent **world circumstances** (`24` built-in circumstance types across shortages, damaged infrastructure, crime, health, family, trade, religion, exploration, and politics), **`16` profession categories**, **`24` weighted story archetypes**, and **`6` knowledge-scoped narrative dialogue pools**. Towns evolve independently of player prompts, residents pursue bounded autonomous endeavors without force-loading chunks, branching quest graphs support real player choices and delayed consequences, and non-combat lifestyles (craftsmanship commissions, scholarship, diplomacy, celebrations, and investigations) stand on equal footing with combat.
- 📓 **4-Tab Quest Book & Branching Decisions (`2.0.0`)** — browse your active quests (**Log**), **World & Opportunities** (filtered by Commissions, Settlement, Personal, and Invitations), **Journal** (village standing & titles), and **World Chronicle** (confirmed history vs unverified rumors). Branching quests surface interactive **Narrative Decisions** directly in **Quest Details**, while client notification verbosity respects `narrativeNotificationsMode` (`ALL`, `IMPORTANT_ONLY`, `OFF`).
- 🗨️ **Integrated menu** — a **Quests** button is injected directly into MCA's villager interaction screen (no extra steps, no separate UI to learn).
- 📜 **196 built-in quests** on a plain MCA install (**275** with Townstead, **283** with Townstead and MCA Capitals, **294** across all built-in compatibility packs) spanning **every villager profession** — farmer, fisherman, shepherd, librarian, cleric, armorer, weaponsmith, toolsmith, mason, butcher, fletcher, leatherworker, cartographer — plus **jobless/nitwit** villagers and MCA's **guard** (with bonus content for archers, adventurers, and mercenaries).
- 🎭 **Multi-offer conversation UI** — villagers present several quests at once, each with flavor dialogue, objectives, and a reward summary; Accept / Decline / Complete / Abandon inline. The villager themselves stands in the header, turning to follow your cursor.
- 🖼️ **A real interface, in vanilla's own language** — nine-sliced panels, framed cards, textured buttons and scrollbars you can actually drag, reward **item icons** with vanilla tooltips, per-objective progress bars, difficulty badges, and heart icons. The quest log and journal share one tabbed window. Every screen adapts from a 320×240-equivalent display up to 4K, at any GUI scale, and is reachable by keyboard and narrator.
- 🔗 **Relationship quest chains** — link quests into multi-stage arcs that remember what you did: a farmer asks for wheat, then to expand the farm, then to help an apprentice, then invites you to a feast. Chains branch on whether you completed, failed, or abandoned earlier steps, and the UI shows the arc name and "Part 2 of 4". All datapack-driven — no code required (4 sample arcs included).
- 🌾 **Living Village situations** — villages **react to what happens in the world**. Raids, deaths, zombie infections, missing kin, famine, nightfall, a resident stranded outside the walls after dark, mobs gathering at somebody's door — and, with Townstead, a season turning, a villager coming of age or retiring, and a village losing its routine — open transient **situations** that surface dynamic, **time-limited** quest offers on nearby villagers — "drive back the raid", "cure the infected", "find the missing child", "fill the empty granary" — and resolve into village reputation when you help (or fail to). Server-authoritative, throttled so they never spam, and persisted in the world save. Fully datapack-driven (`situations/`) and backward compatible; 11 built-in situations on a plain install, 25 with Townstead and 27 with Townstead and MCA Capitals.
- 🏘️ **Village projects** — shared, multi-stage **community goals** that the whole server works on together. A sponsor villager rallies the town — repair the well, restock the guardhouse, restore the library — and **any player can contribute**: progress is shared and lives in the world save, so donations, kills, and builds all bank into one common pool. Pick a **scope** (player, villager, family, profession, or village), and phases hand out **shared rewards** (to contributors, the top contributor, everyone who helped, or the village) plus mod-side village reputation. Fully datapack-driven and backward compatible; 10 built-in projects on a plain install, 22 with Townstead.
- 🏅 **Progression: reputation tiers & titles** — village reputation now climbs a named ladder (Stranger → Acquaintance → Friend → Honored → Revered), with a tier-up toast and auto-earned **titles**. Gate quests on a player's standing with the `reputation_tier` condition, award titles with the `grant_title` reward, and track it all in a new **Journal** screen (village reputation, tiers, titles, and a completed-quest archive). Fully datapack-driven (`reputation_tiers/`, `titles/`) and backward compatible.
- 🎯 **Objective types for what a quest is actually about** — deliver, gather, craft, fish, kill, break and place blocks, visit biomes, dimensions and structures, reach and defend places, escort and protect villagers, breed and tame animals, cure the infected, find missing kin, talk to professions — and, with Townstead, hold a state, move a value, work whole shifts, raise a building, grow a village's character and keep its people well.
- 🎁 **Rewards and optional integration rewards** — items, **currency**, XP, XP levels, status effects, loot tables, commands (off by default), and **MCA hearts**.
- 💰 **Semantic currency & difficulty bands** — a quest asks for *money*, not for emeralds. Tag a quest `easy` / `medium` / `hard` and the server decides the payout range and the coin: vanilla emeralds by default, **Create: Numismatics** coins, **Numismatic Overhaul** coins (including player purse support for deliveries via `NumismaticPurseBridge`), or any item you like — one config line, no datapack rewritten. Currency mods are resolved by registry id or reflection and never linked against, so they stay genuinely optional. Amounts are rolled **once at accept time** and frozen, so the number on the card is the number you're paid and reopening the menu can't reroll it.
- 🌍 **Fully localizable, fully translated** — every built-in player-facing string is a translation key, and **English (`en_us`)**, **Spanish (`es_es`)**, **Brazilian Portuguese (`pt_br`)**, and **Simplified Chinese (`zh_cn`)** ship complete across interface, objectives, rewards, quest dialogue, relationship arcs, projects, and situations. Automated parity checks keep every locale honest.
- 🔒 **Conditions** + `all_of` / `any_of` / `not` composites — gate offers by hearts, profession, biome, dimension, time, weather, held item, advancement, level, random chance, and quest history (completed / not-completed / failed / abandoned).
- 💞 **MCA-aware conditions** — gate quests on the villager's life-sim state: whether they're your **spouse** or **family**, their **relationship status**, **age**, **personality**, **mood**, **village/home**, **health**, or **infection**, and even whether a **relative is missing or has died**. All optional, datapack-driven, and fail-safe; 6 sample quests included (spouse errand, child's request, sick-villager remedy, guard patrol, missing-child search, memorial).
- 🗣️ **Villagers who explain themselves** — a villager with nothing to offer tells you *why*: you did that yesterday, or you have not earned it yet. Greetings and refusals vary with their **personality**, and with anything else the condition language can see — mood, time of day, weather, how well they know you. Shipped as datapack `dialogue/` pools, so a pack can add a voice, shadow the built-in one, or gate a line on whatever it likes.
- 🧭 **Quest tracking** — a keybind-toggled **Quest Log** (with an **Abandon** button per quest, so you can always drop one even if its giver is gone), a fully repositionable **HUD tracker** that names the giver, and a **toast + sound** when a quest is ready to turn in.
- 🔦 **Never lose your quest target** — follow a quest from the log and the mod answers *where next*: a **compact marker in the world** (24 px diamond frame with glyph and ring), visible through walls, standing on the place the objective you are actually on is about, and a tracker line naming it with a live distance and bearing ("Anna's home — 84 blocks ahead-right"). It moves by itself as each step lands — a portal until you reach the Nether, a fortress once you are there, the villager to hand it back to when you are done — and fades out as you arrive. An optional on-screen **edge indicator** (18 px diamond with distance/angle) shows when the quest is off-screen or behind the camera. Behind terrain the marker either dims to a faint outline or vanishes (configurable). The villager a quest wants you to reach is **outlined**, for you alone, and only while reaching them is what you are doing. Family quests bind one *specific* relative when you accept, so the name on the card, the villager that glows, and the one who takes the parcel are always the same person — and a relative who has genuinely gone **missing** is found out in the world, materialised with their real name and every family link intact.
- 🧭 **A truthful next step for every task** (1.9.0) — every quest and village project you hold says, in one line, what to do next, what will count and how to recover when it cannot be done yet: *Gather 4 more Bread · afterward deliver them to Rowan*, *Talk to Mira (2 / 3)*, *No other librarian you have not spoken to is nearby*, *This quest changed in the datapack and is paused*. Choose **Auto** (the mod recommends a task and says why), **follow** one quest, project or single step (never swapped for another), or turn guidance **Off**. A **Task Details** page shows every step's rules, supplies, people and the pack's hints, and explains why there may be no marker; the **Action Lens** key tells you whether the villager or block you are looking at counts; and any villager can be asked *Where should I go? Why did that not count?* — every answer from the same server-side guide.
- 🛡️ **Server-authoritative & exploit-resistant** — all selection, validation, and reward granting happen on the server; turn-in is atomic and idempotent, so packet-spam can't duplicate rewards.
- 🧩 **Extensible** — a public Java API lets add-ons register their own objective/reward/condition types (including where their objective sends the player, via `QuestObjective.guidance`), and six Forge events (`QuestAccepted/Declined/Ready/Completed/Abandoned/Failed`) let other mods react. A reward may also override `grant(player, villager, RewardContext)` to deliver itself when the quest giver is not loaded, using the giver identity and village the quest froze when it was accepted.
- 💬 **MCA: Conversations integration** (optional) — with the **MCA: Conversations** add-on installed, villagers **speak** a quest's offer / progress / completion / failure line in their own personality instead of the static text, and the add-on brings its own topic objective (`mcaconversations:talk_about`) and topic rewards. Ordinary "talk to this villager" objectives are credited from MCA's own dialogue, with or without the add-on. MCA: Quests ships only the hooks and safe fallbacks — without the add-on, dialogue stays as written and nothing else changes.
- 👑 **MCA: Kingdoms integration** (optional, Forge) — with **MCA: Kingdoms** installed, a quest can be gated on a kingdom or on faction standing, bound to the kingdom or civic building it was accepted in, pay faction standing, or be issued as an institution's paid commission; add-ons can read durable completion receipts, and Kingdoms `0.4.0` realm jobs run cleanly through `ExternalContractApi`. Without MCA: Kingdoms none of that content is loaded — see the [MCA: Kingdoms section of DATAPACK.md](DATAPACK.md#mca-kingdoms-forge).
- 📖 **FTB Quests integration** (optional) — ten task types and three reward types let an FTB Quests book read and grant real MCA: Quests progress (villager quests, relationship arcs, reputation, titles, projects, situations, hearts, marriage), and three conditions plus an objective and a reward let MCA: Quests datapacks read and write FTB book progress right back. Fully optional in both directions — see **[FTBQUESTS.md](FTBQUESTS.md)**.
- 🏡 **Townstead integration** (optional) — with **[Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead)** installed, a villager's **hunger, thirst, energy, shift schedule, profession track, learned skills** and their village's **calendar, buildings and character** all become things a quest can be about. **Seventy-nine quests, twelve community projects and fourteen situations** ship with it. Spend a whole year with one farmer, season by season, on the calendar your server actually loaded. Take a dock from wet stones to deep water and light the way back in. Stay through every dull year of somebody's apprenticeship. Grow a nameless settlement into a place people describe without being prompted. Bread you hand over goes **into the villager's own inventory**, where Townstead lets them actually eat it. Without Townstead none of that content is loaded — a base installation never offers a Townstead quest, project or situation — and removing Townstead later **suspends** anything already under way with its progress intact rather than failing it — see **[TOWNSTEAD.md](TOWNSTEAD.md)**.

- 🕰️ **Quests that take real time, honestly** — "work a week at the forge" counts *shifts the villager completed*, across your logouts and server restarts, rather than asking you to stand and watch a timer. A shift you were not there for ends **unknown** rather than missed, so walking away for a night never silently breaks a streak. "Once a season" means once a season **on your calendar**, whether a Townstead season is three days or thirty.

## Requirements

| | |
|---|---|
| **Minecraft** | 1.20.1 |
| **Mod loader** | Forge 47.x (built against 47.4.10; dedicated-server runs on 47.4.23) |
| **[MCA Reborn](https://www.curseforge.com/minecraft/mc-mods/minecraft-comes-alive-reborn)** | **Required** — 7.6.x / 7.7.x |
| **[Architectury API](https://www.curseforge.com/minecraft/mc-mods/architectury-api)** | *Required on MCA 7.6.x only* — MCA 7.7+ dropped the dependency |
| **MCA: Conversations** | *Optional* — voiced quest dialogue, and its own topic objectives and rewards |
| **MCA: Reputation** | *Optional* — `[0.2,)`; takes over village standing and adds incident, profile and opinion conditions and rewards |
| **[FTB Quests](https://www.curseforge.com/minecraft/mc-mods/ftb-quests-forge)** | *Optional* — compiled against 2001.4.22; enables the FTB task/reward integration ([FTBQUESTS.md](FTBQUESTS.md)) |
| **[Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead)** | *Optional* — `[0.7.5,0.9)`; the reflective binding is verified against **0.7.6** and **0.7.7** (legacy and modern MCA builds), and the typed `api.v1` binding against released **0.8.0** and **0.8.1** on Forge 1.20.1; adds villager needs, professions, skills and village character as quest state ([TOWNSTEAD.md](TOWNSTEAD.md)) |
| **[Ice & Fire](https://www.curseforge.com/minecraft/mc-mods/iceandfire)** | *Optional* — original or Community Edition; hunt dragons and mythical creatures ([ICEANDFIRE.md](ICEANDFIRE.md)) |
| **[Bountiful](https://www.curseforge.com/minecraft/mc-mods/bountiful)** | *Optional* — discover the contract board and complete bounties ([BOUNTIFUL.md](BOUNTIFUL.md)) |
| **[MCA Capitals](https://www.curseforge.com/minecraft/mc-mods/mca-capitals)** | *Optional* — serve a sovereign, earn a title, and keep peace between capitals ([CAPITALS.md](CAPITALS.md)) |
| **MCA: Kingdoms** | *Optional* (Forge) — kingdom and faction gates, faction-standing rewards, institutional commissions ([DATAPACK.md](DATAPACK.md#mca-kingdoms-forge)) |
| **[JourneyMap](https://www.curseforge.com/minecraft/mc-mods/journeymap)** | *Optional*, client — quest destinations as waypoints through its plugin API 2.0 |
| **[Xaero's Minimap](https://www.curseforge.com/minecraft/mc-mods/xaeros-minimap)** | *Optional*, client — quest destinations as waypoints |
| **[Map Atlases](https://www.curseforge.com/minecraft/mc-mods/map-atlases-forge)** | *Optional*, client — quest destinations on the atlas; verified against 6.0.20 ([MAPATLASES.md](MAPATLASES.md)) |
| **Create: Numismatics** | *Optional* — set `currencyProvider = NUMISMATICS` to pay quest rewards in coins ([CONFIG.md](CONFIG.md#rewardscurrency)) |
| **Numismatic Overhaul Reforged / Reforged Again** | *Optional* — set `currencyProvider = NUMISMATIC_OVERHAUL` to pay quest rewards in its coins (silver by default) ([CONFIG.md](CONFIG.md#rewardscurrency)) |

MCA: Quests does nothing on its own — it is an add-on for MCA Reborn.

## Installation

1. Install **Forge** for Minecraft 1.20.1.
2. Drop **MCA Reborn** (plus **Architectury API** if running MCA 7.6.x) and **MCA: Quests** into your `mods/` folder.
3. Launch. Right-click an adult MCA villager and click **Quests**.

## How it works

Right-click a villager → **Quests** → pick an offer → **Accept**.

**Talking to villagers.** A "talk to" objective counts a conversation: MCA opening its dialogue with the
villager, which an ordinary right-click does — with or without something in your hand. A sneak-click opens
MCA's trading screen and is not a conversation. Each villager counts once per objective. Some quests say
*where* to talk ("speak to the cartographer **there**"): then only villagers of that destination count, and
the marker only ever points at one who would.

**Village projects.** A project card shows what each phase needs; **Details** explains every objective —
what counts, where, and why it may be stuck — and **Show build area** outlines where building and fighting
for the phase count, with a HUD line saying whether the block you are looking at is inside. A block placed
outside the area, or before its phase, tells you why it did not count.

**Hearts, standing and reputation are separate.** MCA's own relationship hearts with each villager, vanilla
villager gossip, MCA: Quests' village **Reputation** (standing), and the optional MCA: Reputation mod are
four different values. MCA: Quests adds hearts and standing as quest rewards; it does not intercept MCA's
ordinary chat, gifts or trades. The one deliberate exception: an item you hand over *as a quest delivery*
through MCA's **Gift** button pays the quest instead of also counting as an ordinary gift, so one item is
never paid for twice.

**Handing items over.** A quest that asks you to bring or deliver items has two routes, and both count
the same. Open the recipient's **Quests** menu and press **Deliver** on the card — it takes as many as
you are carrying, up to what is still owed, so partial hand-ins are fine and the card keeps a running
`Delivered: x / y` (items in your pack or hotbar only — worn armour and your offhand are left alone) — or
simply hold the item and choose **Gift** in MCA's own menu, which pays one item per gift to the
villager the quest named. A quest that only wants to be *shown* something has **Show items** instead,
and nothing is taken. Anything you have already handed over stays with the recipient: abandoning the
quest does not bring it back, and the Abandon button says so before you confirm. If a hand-in is
refused, the menu now tells you why. (`/mcaquests debug delivery` reports the same state for a server
admin, including whether the Gift route is available on that installation.)

**What a quest takes, and what you keep (1.8.0).** A request that asks you to bring goods takes the amount
it still owes when you hand it in: bring ten eggs to a request for six and four stay with you, and anything
you already handed over is never charged again. Some requests used to check only that you had collected,
crafted or caught the goods and then let you keep them; those now take what they ask for, and a crafting or
fishing commission can ask for both the work and the finished goods. A quest that only wants to *see*
something still takes nothing, and its objective line says the items are yours to keep. Quests you had
already accepted are upgraded safely, and quests you completed before are not charged again.

**Where building and defending count (1.8.1).** A quest that asks you to build or fight "near the village"
counts work within its radius of the marked village centre **measured across the ground, at any height** —
a village on a mountainside is built at the height it stands, not at the Y the map marker happens to show.
A quest that names a bed, a workstation or exact coordinates still means that spot, in three dimensions. The
place a job is about is fixed when you accept it and kept in its own world: walking to another town, or the
quest giver wandering out of loaded range, no longer changes which village the job means. The Quest Log
states the rule under each such objective, the **Show area** button outlines exactly where work counts, and a
block of the right kind placed somewhere it does not count tells you why on the action bar. Wall-mounted
torches now count for Torch the Dark. Goods for a hand-in must be in your main inventory or hotbar —
backpacks and other storage are never searched, and the log says so.

For server operators, two commands look at and repair one *accepted* quest:

- `/mcaquests debug active <player> [instance]` (permission 2) lists a player's quests with their instance
  ids, or inspects one: its definition fingerprints, each objective's progress and counted positions (and
  any written before 1.8.1, which have no world), outstanding deliveries, each destination's binding, world,
  provenance and area, the last refusal, and why it is paused.
- `/mcaquests quest repair <player> <instance> <operation>` (permission 3) previews one repair and changes
  nothing; append `confirm` (and optionally a reason) within five minutes to apply exactly what was
  previewed. `rebind <objective> giver|here` re-chooses a village or building destination from the giver or
  binds it where you stand; `legacy-dimension <objective> <dimension>` gives positions recorded before 1.8.1
  their world; `credit <objective> <amount>` is bounded compensation for counted work the server refused,
  which never completes a quest or grants a reward by itself. `<instance>` is an instance id, a unique prefix
  of one, or a quest id the player holds once. Every repair is written to the quest's own repair log and the
  server log. `/mcaquests quest repair <player> <instance> preview` shows the same inspection as
  `debug active`.

> **Note for players upgrading from 1.0.0:** sneak-right-clicking a villager no longer opens the quest menu. That was a leftover debug shortcut, and because it cancelled the interaction it also swallowed MCA's own sneak actions (the villager editor book, inventory, trading) and broke other mods that use sneak-right-click. The injected **Quests** button is now the only entry point, and MCA: Quests never cancels an entity interaction. Track it via the HUD or the Quest Log keybind (bind "Open Quest Log" in Controls). When the objective is done you'll get a toast; return to an eligible villager and **Complete** it to claim your rewards and earn hearts. Changed your mind? **Abandon** it from the villager's menu or straight from the Quest Log.

## Documentation

Full player and pack-maker guides live in **[docs/README.md](docs/README.md)** (start with **[Getting Started](docs/GETTING_STARTED.md)**):

- **Players**: [Getting Started](docs/GETTING_STARTED.md), [Quests & Delivery](docs/QUESTS_AND_DELIVERY.md), [Wayfinder & Maps](docs/WAYFINDER_AND_MAPS.md), [Villages & Progression](docs/LIVING_VILLAGE_AND_PROGRESSION.md), and [FAQ & Troubleshooting](docs/FAQ.md)
- **Pack Makers & Server Admins**: [Commands](docs/COMMANDS.md), [Configuration](docs/CONFIGURATION.md), [Compatibility](docs/COMPATIBILITY.md), [Pack Authors & Datapacks](docs/PACK_AUTHORS.md), [Ports & Migration](docs/PORTS_AND_MIGRATION.md), and [Save Migration (2.0.0)](docs/MIGRATION_2_0.md)
- **2.0.0 Architecture & Specs**: [Architecture Overview](docs/ARCHITECTURE_2_0.md), [Circumstances & Narrative Director](docs/CIRCUMSTANCES_AND_NARRATIVE.md), [Event & Consequence Contracts](docs/EVENT_AND_CONSEQUENCE_CONTRACTS.md), [Public & Integration API](docs/INTEGRATION_API.md), [Performance Report](docs/PERFORMANCE_REPORT_2_0.md), [Manual Testing](docs/MANUAL_TESTING_2_0.md), and [Implementation Report](docs/IMPLEMENTATION_REPORT_2_0.md)

## Configuration

Two files are generated in `config/` on first run:

- `mcaquests-common.toml` — gameplay rules (offer counts, cooldowns, hearts scaling, turn-in rules, the villager-follow toggle, …).
- `mcaquests-client.toml` — visuals (HUD position, toasts, sounds, the menu button).

See **[CONFIG.md](CONFIG.md)** for every option and its default.

## Add your own quests

Quests load from any datapack at `data/<namespace>/mcaquests/quests/**.json`. Run `/mcaquests export-schema` in-game for a working example, and see **[DATAPACK.md](DATAPACK.md)** for the full field reference and a step-by-step datapack walkthrough. Useful commands: `/mcaquests list`, `/mcaquests validate`, `/mcaquests reload`.

Shared **village projects** load alongside them from `data/<namespace>/mcaquests/projects/**.json` — see the [Village projects](DATAPACK.md#village-projects) section of DATAPACK.md and the `/mcaquests project list|info|validate` commands.

Emergent **situations** load from `data/<namespace>/mcaquests/situations/**.json` — pair a world-event trigger (raid, death, infection, missing kin, famine, night) with a time-limited offer. See the [Situations](DATAPACK.md#situations-the-living-village) section of DATAPACK.md and the `/mcaquests situation list|info|validate|debug` commands.

## Building from source

See **[Ports & Migration](docs/PORTS_AND_MIGRATION.md)** for loader, Java, and `pack_format` targets across versions.

Requires **JDK 17**.

```bash
./gradlew build
```

The jar lands in `build/libs/`. Compile-only sibling API jars (`MCA: Reputation` and `MCA: Crime`) are vendored and hash-pinned in `libs/api/` (`gradle/sibling-apis.properties`, checked by `verifySiblingApis`, with `-PmcaReputationApiPath=<jar>` / `-PmcaReputationClasses=<dir>` and `-PmcaCrimeApiPath=<jar>` overrides); players do not need Reputation or Crime installed. MCA Reborn and the published compile dependencies resolve automatically (MCA via Modrinth Maven). `gradle.properties` leaves `org.gradle.java.home` unset, so point `JAVA_HOME` at a JDK 17 install (or let the toolchain resolver fetch one) — Gradle itself must run on 17, since ForgeGradle 6 does not tolerate 21.

`./gradlew build` also produces `build/libs/mcaquests-<version>-api.jar`, a compile-only API artifact for sibling add-ons (such as MCA: Conversations) to compile against. It is not a runtime dependency and must never be bundled inside another mod.

To put the result in a mods folder, use:

```bash
./gradlew installMod -PmodsDir="<path to your instance's mods folder>"
```

Do not copy `build/libs/` by hand while a build is running. ForgeGradle reobfuscates **in place**, so between `jar` and `reobfJar` the file at that path is still the dev-mapped jar; installing it gives you a mod that loads normally right up until it touches Minecraft, then dies with `NoSuchFieldError`. `installMod` copies only after reobfuscation, and `./gradlew build` now fails outright on a jar that was never reobfuscated.

## Compatibility note

MCA Reborn exposes no public API, so MCA: Quests reaches into its internal classes. It supports the **7.6.x and 7.7.x** lines from one jar: rather than linking MCA at compile time, every MCA class and member is resolved **by name at runtime**, against whichever package layout is installed. MCA repackaged mid-7.7; the tested Forge artifacts use `forge.net.mca.*` and `forge.net.conczin.mca.*`, while the binding also recognizes unmerged roots — and the layout cannot be inferred from the version number, so the mod probes for it on startup.

The Forge artifact targets **Minecraft 1.20.1 / Forge 47.x / Java 17**. Its mandatory MCA binding probes cover **`7.6.20`**, **`7.6.26`**, **`7.7.0-beta.2`**, **`7.7.1-alpha.2`**, **`7.7.1-beta.1`**, **`7.7.1-beta.2`**, **`7.7.1-beta.6`**, and **`7.7.2`** for 1.20.1, each in isolation (`mca_probe_versions`). This verifies the binding manifest across the supported package layouts; it is not a substitute for a production client/server playthrough of every MCA point release. The **NeoForge 1.21.1** port is a separate artifact with Java 21 and its own MCA probe fleet; the two jars are not interchangeable.

If an MCA build ever ships a layout this version does not recognise, MCA-backed features disable themselves with a single log line and **the server keeps running**; run `/mcaquests debug mca` to see which package root matched and whether anything is missing. All MCA access stays isolated behind the `McaCompat` adapter and its binding layer (`compat.mca`), and a build-time check fails the build if any class ever references an MCA type directly again.

The **MCA: Conversations** integration is a soft dependency: MCA: Quests exposes the dialogue and objective hooks (`QuestDialogueHooks`, `ExternalSignalObjective`) and the add-on registers itself against them. When it isn't installed the hooks simply no-op — quest dialogue falls back to the static datapack text and objectives progress through their normal detectors.

The **FTB Quests** integration is likewise a soft, optional dependency (`mandatory=false`, compiled against **2001.4.22**): every FTB-facing task/reward routes through an internal bridge that becomes an inert no-op if FTB Quests is absent, disabled, or throws, so nothing about MCA: Quests' own datapack format or world save depends on it being installed. The integration compiles against FTB's publicly published maven artifacts and ships none of them — the jar contains zero FTB code. See **[FTBQUESTS.md](FTBQUESTS.md)** for the full task/reward/condition reference.

The **Townstead** integration is optional in the same way, and is reached even more carefully. Townstead is itself built against MCA, so its own method signatures name MCA classes — binding any of them directly would tie this mod to one MCA package layout and undo the runtime resolution described above. So nothing is bound by parameter type: Townstead members are matched by name and arity — a method Townstead overloads under one name is told apart by its first parameter's vanilla or JDK type, and anything still ambiguous is left unbound rather than guessed — and invoked through handles whose arguments are all `Object`, and a build-time check fails the build if any compiled class so much as mentions a Townstead type. The jar contains zero Townstead code and is not compiled against it.

Binding reports **capabilities** rather than a single yes or no, so a Townstead point release that moves one internal method disables exactly the feature that needed it and nothing else. `/mcaquests compat townstead status` says what bound; `probe` checks each capability by actually using it. **Content that needs Townstead or MCA Capitals is not loaded without it** — worked out from what each quest, project and situation actually uses, in every phase, not from its name — so neither mod is ever needed to run MCA: Quests. **Removing Townstead from an existing world is safe**: quests and projects that depend on it stay in the log, paused, with their progress, baselines and owed rewards intact, and resume where they left off if it comes back. See **[TOWNSTEAD.md](TOWNSTEAD.md)** and the [optional-mod section of DATAPACK.md](DATAPACK.md#content-that-needs-an-optional-mod-is-not-loaded-without-it-170).

**Conversations with MCA villagers** are observed at MCA's own dialogue handler (`EntityCommandHandler.interactAt`) by an observe-only mixin — it never cancels or changes anything, applies to whichever of MCA's four package roots is installed, and stands aside cleanly if a future MCA moves the method (a Forge-event fallback then counts empty-handed clicks). `/mcaquests debug mca` reports which route is live.


The **JourneyMap** integration (optional, client-side) now uses JourneyMap's documented **plugin API 2.0** (`@JourneyMapPlugin`, `IClientPlugin`), discovered and initialized by JourneyMap's own classloader. The automatic quest waypoints are created with the in-world icon and beacon hidden so MCA: Quests' own marker is the only in-world visual. Waypoints are one per active quest, moved as the quest advances, and taken away when it ends. They are never written into JourneyMap's player waypoint list — they belong to the quest — so uninstalling this mod leaves nothing behind. The **pin waypoint** button in the quest log uses persistent waypoints that survive uninstall.

The **Xaero's Minimap** integration (optional, client-side) works similarly: one waypoint per active quest, moved and cleared with quest state. On Xaero-alone installs (no JourneyMap), pinned waypoints are explicitly labelled as **session waypoints** that exist only while the instance is running: the quest log's map button opens the same backend-agnostic "Map actions" screen either way, but that screen's own per-backend button label and success message call out a session pin by name. With JourneyMap installed, pins go there instead (persistent). Both backends use a per-waypoint recovery mechanism with exponential backoff, so failures are retried rather than silently skipped.

The **Map Atlases** integration (optional, client-side) draws the same automatic quest destinations on Map Atlases' own atlas screen, minimap and held-map rendering, adds a "Quest destinations" list and "Focus followed quest" action to the atlas screen, and offers explicit "Show in atlas" and "Save pin" actions alongside JourneyMap's and Xaero's. It is checked against one exact, version-pinned Map Atlases release and disables itself, with a diagnosable reason, on any other build. See **[MAPATLASES.md](MAPATLASES.md)**.

`/mcaquestsclient waypoints status` and `probe` report what bound and test the backends. `mapWaypoints` turns the whole thing off; `journeyMapWaypoints`, `xaeroWaypoints` and `mapAtlasesWaypoints` toggle each backend independently.
## License & credits

Licensed under **[GPL-3.0](LICENSE.md)**, matching MCA Reborn (whose internals this mod links against).

- **Minecraft Comes Alive: Reborn** by Luke100000 and contributors — the mod this builds on.
- Created by **otectus**.

## What's New in 2.0.3

- **First Workday & Travel:** Visit the named resident's assigned workstation within six horizontal blocks. Another mason's stonecutter won't count. If the journal asks you to leave and return, cross the displayed distance first. The resident's 30 seconds of scheduled work accumulate separately. Keep your existing quest. A compass or book marked **Ready to deliver** is still yours until you hand it over or turn in the quest.
- **Exact Turn-Ins, Cooperative Work & Reliability:** Ordinary quest turn-ins now bind the exact selected active copy, overlapping delivery/commission rows settle in one validated allocation, shared cooperative opportunities stay joinable after the first claim until full or closed, base and branch node rewards share idempotent recovery with non-evicting held queues, delayed personal consequences deliver cleanly on login, and reloads validate and swap all narrative registries atomically.
- **Diagnostics & Performance:** Inspect optional mixin/integration status with `/mcaquests debug hooks`, enable opt-in snapshot and journal layout metrics via `enablePerfTelemetry = true` + `/mcaquests debug perf`, and keep open journals and opportunities boards synchronized with coalesced sync and O(1) layout caching.

Update both clients and server to **protocol 25** (player save schema `3`). See [migration & rollback notes](docs/MIGRATION_2_0.md).
