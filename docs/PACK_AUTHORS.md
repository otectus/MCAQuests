# Pack Authors & Datapack Guide

MCA: Quests is data-driven from the ground up. Modpack authors and server administrators can add custom quests, procedurally scaled quest templates, branching quest chains, shared village projects, emergent village situations, reputation ladders, villager titles, personality-aware voice lines, Townstead Chronicle policies, and tags using standard Minecraft datapacks.

> [!TIP]
> Run `/mcaquests export-schema` in-game to write `config/mcaquests/example_quest.json` plus all `7` draft-2020-12 JSON schemas (`config/mcaquests/schemas/*.schema.json`), and always test pack edits with `/mcaquests validate` followed by `/mcaquests reload`.

---

## Datapack Folder Layout & `pack.mcmeta`

Place your datapack at `<world>/datapacks/<your_pack>/` (or load globally via Paxi / Open Loader):

```text
<your_pack>/
├── pack.mcmeta
├── assets/
│   └── <namespace>/lang/en_us.json          (optional if you use inline {"text": "..."} strings; bundled mod supports en_us, es_es, pt_br, zh_cn)
└── data/
    └── <namespace>/
        ├── mcaquests/
        │   ├── quests/<any_nested_folder>/<quest>.json
        │   ├── projects/<project>.json
        │   ├── situations/<situation>.json
        │   ├── circumstances/<circumstance_type>.json   (2.0.0 emergent catalysts & escalation rules)
        │   ├── profession_categories/<category>.json    (2.0.0 craft & lifestyle profession mapping)
        │   ├── story_archetypes/<archetype>.json        (2.0.0 weighted approaches & NPC autonomy)
        │   ├── narrative_dialogue/<template>.json       (2.0.0 role & knowledge-scoped dialogue)
        │   ├── reputation_tiers/<ladder>.json
        │   ├── titles/<title>.json
        │   ├── dialogue/<pool>.json                     (greeting, cooldown, locked, no_quests)
        │   └── townstead_chronicles/<policy>.json
        ├── chronicle_event/<story>.json     (Townstead 0.8+ Chronicle templates)
        ├── mcareputation/
        │   └── incident_profiles/<id>.json  (MCA: Reputation incident profiles)
        └── tags/
            ├── items/*.json                 (1.20.1; singular tags/item/*.json on 1.21.1+)
            ├── blocks/*.json                (1.20.1; singular tags/block/*.json on 1.21.1+)
            ├── entity_types/*.json          (1.20.1; singular tags/entity_type/*.json on 1.21.1+)
            └── worldgen/structure/*.json
```

Use the matching `pack_format` for your target Minecraft version:

| Target Version & Loader | `pack_format` | Example `pack.mcmeta` Notes |
| :--- | :---: | :--- |
| `1.20.1` Forge & Fabric | `15` | Plural tag folders (`tags/items`, `tags/blocks`, `tags/entity_types`) |
| `1.21.1` NeoForge | **Data pack:** `48` · **Resource pack:** `34` | Singular tag folders (`tags/item`, `tags/block`, `tags/entity_type`) |
| `26.2` Fabric | `107` (`min_format`/`max_format`: `[107, 1]`) | Pre-Wayfinder subset; see [Ports & Migration](PORTS_AND_MIGRATION.md) |

```json
{
  "pack": {
    "pack_format": 15,
    "description": "Custom villager quests, chains, and civic projects"
  }
}
```

---

## Inline Quest Example (Delivery, Wayfinder Guidance & Condition Composites)

Text fields accept either translation components (`{"translate": "yourpack.quest.id"}`) or direct inline strings (`{"text": "Bring me four blaze rods"}`).

The complete standalone quest below demonstrates `item_delivery` / `deliver_to_villager`, structure-sourced objectives, a Wayfinder `guidance` block with explicit `navigation_order`, and a `conditions.all_of` composite gate:

```json
{
  "format_version": 1,
  "id": "yourpack:crimson_assay",
  "enabled": true,
  "weight": 8,
  "priority": 2,
  "offer_group": "pack_adventure",
  "category": "expedition",
  "difficulty": "hard",
  "repeat": {
    "type": "cooldown",
    "cooldown_ticks": 120000
  },
  "giver": {
    "professions": [
      "minecraft:cleric",
      "minecraft:weaponsmith"
    ],
    "adult_only": true
  },
  "title": {
    "text": "Ember & Rod Assay"
  },
  "dialogue": {
    "offer": {
      "text": "The forge cools too quickly without Nether fuel, {player}. Venture beyond a portal, strike down blazes inside a fortress, and bring back six blaze rods."
    },
    "accept": {
      "text": "Carry fire protection if you have it."
    },
    "decline": {
      "text": "Perhaps when your gear is sharper."
    },
    "in_progress": {
      "text": "Still hunting blazes in the fortress?"
    },
    "ready": {
      "text": "You made it back! Present the rods as a gift when you are ready."
    },
    "complete": {
      "text": "True Nether heat at last. Here is your share."
    }
  },
  "objectives": [
    {
      "type": "mcaquests:visit_dimension",
      "dimension": "minecraft:the_nether"
    },
    {
      "type": "mcaquests:kill_entity",
      "entity": "minecraft:blaze",
      "count": 8,
      "source": {
        "structure": "minecraft:fortress"
      }
    },
    {
      "type": "mcaquests:deliver_to_villager",
      "recipient": {
        "mode": "self"
      },
      "item": "minecraft:blaze_rod",
      "count": 6
    }
  ],
  "guidance": {
    "schema_version": 1,
    "objectives": [
      {
        "objective": 0,
        "key": "enter_nether",
        "hints": [
          {
            "text": "Step through any active Nether Portal."
          }
        ],
        "reveal": "standard"
      },
      {
        "objective": 1,
        "key": "defeat_blazes",
        "sources": [
          {
            "key": "fortress",
            "provider": "mcaquests:source_hint",
            "role": "suggested_source",
            "source": {
              "dimension": "minecraft:the_nether",
              "structure": "minecraft:fortress"
            }
          }
        ],
        "hints": [
          {
            "text": "Locate a Nether Fortress and defeat 8 blazes."
          }
        ],
        "reveal": "standard"
      },
      {
        "objective": 2,
        "key": "deliver_rods",
        "hints": [
          {
            "text": "Gift 6 blaze rods back to the quest giver."
          }
        ],
        "reveal": "standard"
      }
    ],
    "navigation_order": [
      "enter_nether",
      "defeat_blazes",
      "deliver_rods"
    ]
  },
  "conditions": {
    "all_of": [
      {
        "type": "mcaquests:player_level",
        "min": 15
      },
      {
        "not": {
          "type": "mcaquests:crime_status",
          "wanted": true
        }
      }
    ]
  },
  "rewards": [
    {
      "type": "mcaquests:currency"
    },
    {
      "type": "mcaquests:xp",
      "amount": 55
    },
    {
      "type": "mcaquests:hearts",
      "amount": 14
    }
  ]
}
```

### Condition Logic & Nesting

Condition blocks accept either a single object `{"type": "mcaquests:...", ...}` or boolean combinators (`all_of`, `any_of`, `not`) nested arbitrarily:

```json
"conditions": {
  "all_of": [
    {
      "any_of": [
        { "type": "mcaquests:hearts", "min": 25 },
        { "type": "mcaquests:reputation_tier", "min_tier": "trusted" }
      ]
    },
    {
      "not": {
        "type": "mcaquests:infected"
      }
    }
  ]
}
```

---

## Scaled Quest Templates

Templates roll dynamic item tags and player-scaled integer counts when a villager offers the quest. Place them alongside regular quests under `data/<namespace>/mcaquests/quests/...`:

```json
{
  "format_version": 1,
  "id": "yourpack:template_butcher_order",
  "weight": 14,
  "category": "delivery",
  "difficulty": "easy",
  "offer_group": "market_order",
  "repeat": {
    "type": "cooldown",
    "cooldown_ticks": 24000
  },
  "giver": {
    "professions": ["minecraft:butcher"],
    "adult_only": true
  },
  "title": {
    "text": "Butcher's Order: {cut_name}"
  },
  "dialogue": {
    "offer": {
      "text": "I need {count} {cut_name} before the evening rush, {player}."
    },
    "accept": {
      "text": "Keep them fresh."
    },
    "decline": {
      "text": "Maybe tomorrow then."
    },
    "in_progress": {
      "text": "Still rounding up those {cut_name}?"
    },
    "ready": {
      "text": "Right on time — hand them over via Gift."
    },
    "complete": {
      "text": "Prime cuts! Take {pay} emeralds for your trouble."
    }
  },
  "template": {
    "variables": {
      "cut": {
        "kind": "item",
        "tags": ["yourpack:market_cuts"]
      },
      "count": {
        "kind": "int",
        "min": 6,
        "max": 14,
        "per_player_level": 0.4,
        "limit": 32
      },
      "pay": {
        "kind": "int",
        "min": 2,
        "max": 5,
        "per_heart": 0.05,
        "limit": 12
      }
    },
    "objectives": [
      {
        "type": "mcaquests:item_delivery",
        "item": "{cut}",
        "count": "{count}",
        "consume": true
      }
    ],
    "rewards": [
      { "type": "mcaquests:item", "item": "minecraft:emerald", "count": "{pay}" },
      { "type": "mcaquests:xp", "amount": "{count}" },
      { "type": "mcaquests:hearts", "amount": 4 }
    ]
  }
}
```

---

## Multi-Stage Quest Chains, Deadlines & Dynamic Weights

Use `"chain"` to link multi-stage narratives (with Quest Log Arc/Chapter UI grouping), `"failure"` for deadlines and heart penalties on expiry, and `"weight_bonus"` to raise offer weight when prior conditions are met:

```json
{
  "format_version": 1,
  "id": "yourpack:kiln_stage_2",
  "weight": 10,
  "category": "crafting",
  "difficulty": "medium",
  "offer_group": "kiln_arc",
  "priority": 2,
  "title": { "text": "Fire the Kiln" },
  "repeat": { "type": "once" },
  "giver": {
    "professions": ["minecraft:mason"],
    "adult_only": true
  },
  "dialogue": {
    "offer": { "text": "Lay four brick courses and fetch sixteen bricks before dawn, {player}." },
    "accept": { "text": "Charcoal burns cleanest." },
    "decline": { "text": "Another cold night then." },
    "in_progress": { "text": "Watch the smoke before sunrise." },
    "ready": { "text": "Sixteen bricks and true brickwork — finish up!" },
    "complete": { "text": "A kiln master could not do better." },
    "failed": { "text": "Dawn broke and the load spoiled." }
  },
  "objectives": [
    { "type": "mcaquests:obtain_item", "item": "minecraft:brick", "count": 16 },
    { "type": "mcaquests:place_block", "block": "minecraft:bricks", "count": 4 }
  ],
  "rewards": [
    { "type": "mcaquests:currency" },
    { "type": "mcaquests:xp", "amount": 40 },
    { "type": "mcaquests:hearts", "amount": 8 }
  ],
  "failure": {
    "deadline_time": 23000,
    "fail_on_giver_death": true,
    "failure_hearts": -4,
    "retry_after": 48000
  },
  "weight_bonus": [
    { "when": { "type": "mcaquests:hearts", "min": 40 }, "amount": 6 },
    { "when": { "type": "mcaquests:quest_completed", "quest": "yourpack:kiln_stage_1", "scope": "giver" }, "amount": 4 }
  ],
  "chain": {
    "chain": "yourpack:the_winter_kiln",
    "stage": 2,
    "stage_total": 3,
    "relationship_arc": { "text": "The Winter Kiln" },
    "chapter": { "text": "Fire the Kiln" },
    "prerequisites": ["yourpack:kiln_stage_1"],
    "unlocks": ["yourpack:kiln_stage_2b", "yourpack:kiln_stage_3"]
  }
}
```

---

## Village Projects (`data/<namespace>/mcaquests/projects/*.json`)

Village projects are shared multi-phase cooperative objectives pooled across villagers and players:

```json
{
  "format_version": 1,
  "id": "yourpack:chapel_restoration",
  "scope": { "scope": "profession", "professions": ["minecraft:librarian"] },
  "sponsor": { "professions": ["minecraft:librarian"], "on_death": "pause" },
  "title": { "text": "Restore the Parish Archive" },
  "category": "culture",
  "reputation": { "on_project_complete": 6 },
  "phases": [
    {
      "key": "gather_texts",
      "dialogue": {
        "offer": { "text": "The town needs parchment and bindings for the parish archive." },
        "in_progress": { "text": "Keep contributing paper and books whenever you pass by." }
      },
      "objectives": [
        { "type": "mcaquests:donate_item", "item": "minecraft:paper", "count": 64 },
        { "type": "mcaquests:donate_item", "item": "minecraft:book", "count": 16 }
      ],
      "guidance": {
        "schema_version": 1,
        "objectives": [
          { "objective": 0, "key": "paper", "hints": [{ "text": "Donate 64 paper via any sponsor villager." }] },
          { "objective": 1, "key": "books", "hints": [{ "text": "Donate 16 books to complete the shelves." }] }
        ]
      },
      "rewards": [
        { "reward": { "type": "mcaquests:xp", "amount": 30 }, "target": "contributors" }
      ]
    },
    {
      "key": "catalogue",
      "dialogue": {
        "offer": { "text": "Now speak with our librarians to index the collection." },
        "in_progress": { "text": "Consult three librarians around the village." }
      },
      "objectives": [
        { "type": "mcaquests:project_talk_to_profession", "profession": "minecraft:librarian", "count": 3 }
      ],
      "rewards": [
        { "reward": { "type": "mcaquests:loot_table", "loot_table": "minecraft:chests/stronghold_library" }, "target": "all_participants" },
        { "reward": { "type": "mcaquests:hearts_with_participants", "amount": 10 }, "target": "all_participants" }
      ]
    }
  ]
}
```

---

## Emergent Situations (`data/<namespace>/mcaquests/situations/*.json`)

Situations react automatically to village events and inject high-priority time-limited quests with success/failure village reputation outcomes:

```json
{
  "format_version": 1,
  "id": "yourpack:after_raid_cleanup",
  "scope": "village",
  "duration_ticks": 9600,
  "cooldown_ticks": 48000,
  "trigger": {
    "type": "mcaquests:raid"
  },
  "outcomes": {
    "success": { "reputation": 18 },
    "failure": { "reputation": -12 }
  },
  "offer": {
    "weight": 12,
    "difficulty": "hard",
    "giver": {
      "professions": ["mca:guard"],
      "adult_only": true
    },
    "title": { "text": "Clear the Outskirts" },
    "dialogue": {
      "offer": { "text": "Stragglers followed the raiders! Push back the undead before nightfall." },
      "accept": { "text": "Watch the perimeter fence." },
      "decline": { "text": "Stay inside with the gates barred then." },
      "in_progress": { "text": "Patrol around the outer walls." },
      "ready": { "text": "The lanes are quiet again — report back." },
      "complete": { "text": "The village breathes easier tonight." },
      "failed": { "text": "We waited too long and the perimeter folded." }
    },
    "objectives": [
      { "type": "mcaquests:kill_entity", "entity": "minecraft:zombie", "count": 6 }
    ],
    "rewards": [
      { "type": "mcaquests:currency" },
      { "type": "mcaquests:xp", "amount": 40 },
      { "type": "mcaquests:hearts", "amount": 14 }
    ]
  }
}
```

---

## Reputation Tiers, Titles, Voice Pools & Chronicles

### Reputation Ladder (`data/<namespace>/mcaquests/reputation_tiers/default.json`)

Override `mcaquests:reputation_tiers/default` or supply an additional tier definition following the bundled schema (`id`, inclusive ascending `threshold`, display `name`, and optional `grants_title`):

```json
{
  "tiers": [
    { "id": "stranger", "threshold": 0, "name": "Stranger" },
    { "id": "acquaintance", "threshold": 25, "name": "Acquaintance" },
    { "id": "friend", "threshold": 75, "name": "Friend" },
    { "id": "honored", "threshold": 150, "name": "Honored", "grants_title": "mcaquests:honored_of_village" },
    { "id": "revered", "threshold": 300, "name": "Revered", "grants_title": "mcaquests:revered_of_village" }
  ]
}
```

### Titles (`data/<namespace>/mcaquests/titles/<title>.json`)

```json
{
  "name": "Bellwarden",
  "scope": "village"
}
```

Grant titles via `{"type": "mcaquests:grant_title", "title": "yourpack:bellwarden"}` rewards or `/mcaquests title grant <player> <title> [village]`.

### Personality Voice Pools (`data/<namespace>/mcaquests/dialogue/<state>.json`)

Valid voice pool states are `greeting`, `cooldown`, `locked`, and `no_quests`:

```json
{
  "format_version": 1,
  "state": "greeting",
  "lines": [
    {
      "when": {
        "type": "mcaquests:personality",
        "personalities": ["grumpy", "greedy"]
      },
      "text": "Make it quick — I have ledger work."
    },
    {
      "text": "Good day! Looking for work around the square?"
    }
  ]
}
```

### Townstead Chronicles (`data/<namespace>/mcaquests/townstead_chronicles/<policy>.json`)

Map quest/project/situation milestones into Townstead Chronicle records:

```json
{
  "outcome": "project_completed",
  "trigger": "mcaquests:project_completed",
  "magnitude": 2.0
}
```

### Custom Tags (`data/mcaquests/tags/...` or `data/<namespace>/tags/...`)

Bundled quests use shared tag groups you can extend cleanly with `"replace": false`:
- Entity tags: `mcaquests:common_undead`, plus `mcaquests:iceandfire_dread` when Ice and Fire is loaded (`tags/entity_types/` on `1.20.1`; `tags/entity_type/` on `1.21.1+`)
- **Item tags:** `mcaquests:harbor_catch` (includes optional Tide fish entries), `mcaquests:pottery_sherds`, `mcaquests:approved_staple_rations` (`tags/items/` on `1.20.1`; `tags/item/` on `1.21.1+`)
- Block tags: `mcaquests:ordinary_torches` (includes optional Hardcore Torches entries), `mcaquests:route_portals` (`tags/blocks/` on `1.20.1`; `tags/block/` on `1.21.1+`)
- Structure tags: `mcaquests:worldgen/structure/ocean_ruins`, `trail_ruins`, `villages` (includes optional Runecraft/modded village structures) (`tags/worldgen/structure/`)

---

## External Contracts & Ecosystem Notes (`1.9.1` / `1.9.2`)

- **External contracts (`ExternalContractApi`, contract version `1`, `1.20.1` Forge & `1.21.1` NeoForge):** Third-party mods (such as MCA: Kingdoms `0.4.0+` realm jobs) can file frozen, instance-bound delivery contracts using the reserved `mcaquests:external/contract` placeholder and non-paying `mcaquests:external_reward` display lines. Each hand-over records a persistent `DeliveryReceipt` (`DELIVERY_BUTTON`, `DELIVERY_GIFT`, `TURN_IN_DELIVERY`) released only after the player save persists it, completion writes an `external:<consumer>|<binding>` receipt, and `adoptConsumer(player, from, to)` migrates legacy consumer receipts.
- **Currency & Purse Compatibility:** `mcaquests:currency` supports `VANILLA`, `NUMISMATICS`, `NUMISMATIC_OVERHAUL`, and `CUSTOM`. On `1.20.1` Forge and `1.21.1` NeoForge, `NumismaticPurseBridge` also reads and debits Numismatic Overhaul's player purse seamlessly during coin deliveries (`item_delivery`, `deliver_to_villager`, `obtain_item`, `donate_item`) alongside physical stacks.
- **Modpack Compatibility Bridges:** Reflective listeners for **RightClickHarvest** (`AfterHarvest`) and **TreeChop** (`BeforeFellEvent`) credit `break_block` objectives cleanly alongside vanilla block breaking. `compat_capability` checks support `mca`, `townstead`, `iceandfire`, `bountiful`, `mcacapitals`, `ftbquests`, `mcakingdoms`, `mcacrime`, and `mcamobcompat`.

---

## Complete Registered Datapack Type Catalog

All IDs below belong to the `mcaquests:` namespace unless an explicit namespace prefix is shown.

### Quest Objective Types (`52`)

| Category | Type IDs |
| :--- | :--- |
| **Inventory, Crafting & Gathering** | `mcaquests:obtain_item`, `mcaquests:craft_item`, `mcaquests:fish_item`, `mcaquests:profession_commission` *(2.0.0)*, `mcaquests:craft_commission` *(2.0.2)* |
| **Villager Delivery & Social** | `mcaquests:item_delivery`, `mcaquests:deliver_to_villager`, `mcaquests:talk_to_profession`, `mcaquests:trade_with_villager`, `mcaquests:social_activity` *(2.0.0)*, `mcaquests:negotiate_agreement` *(2.0.0)* |
| **World, Building & Interaction** | `mcaquests:break_block`, `mcaquests:place_block`, `mcaquests:interact_block`, `mcaquests:use_item`, `mcaquests:build_near_location`, `mcaquests:install_at_site` *(2.0.2)*, `mcaquests:sleep_or_rest` |
| **Exploration & Location** | `mcaquests:visit_biome`, `mcaquests:visit_dimension`, `mcaquests:enter_structure`, `mcaquests:reach_location`, `mcaquests:find_missing_relative`, `mcaquests:investigate_clue` *(2.0.0)*, `mcaquests:fieldwork_study` *(2.0.2)* |
| **Combat, Escort & Care** | `mcaquests:kill_entity`, `mcaquests:escort_entity`, `mcaquests:protect_entity`, `mcaquests:defend_villager`, `mcaquests:defend_location`, `mcaquests:heal_entity`, `mcaquests:cure_villager`, `mcaquests:breed_animals`, `mcaquests:tame_animal`, `mcaquests:surrender_mob` *(2.0.2)*, `mcaquests:redeem_character` *(2.0.2)* |
| **Bountiful & FTB Quests** | `mcaquests:bountiful_bounties`, `mcaquests:ftbq_complete_quest` |
| **Townstead Bridges** | `mcaquests:townstead_state`, `mcaquests:townstead_change`, `mcaquests:townstead_profession_progress`, `mcaquests:townstead_building_registered`, `mcaquests:townstead_spirit_progress`, `mcaquests:townstead_healthy_residents`, `mcaquests:townstead_schedule_streak`, `mcaquests:townstead_work_completed`, `mcaquests:townstead_order_configured`, `mcaquests:townstead_stock`, `mcaquests:townstead_need_band`, `mcaquests:townstead_hangout_visit`, `mcaquests:townstead_villager_conversation`, `mcaquests:townstead_player_career` |

> [!WARNING]
> Do **not** use `townstead_village_storage` — it is not a registered or implemented objective or delivery destination type.

### Condition Types (`62` Canonical + `1` Legacy Alias = `63`, Plus `3` Boolean Combinators on `1.20.1` Forge & `1.21.1` NeoForge)

| Category | Type IDs |
| :--- | :--- |
| **Boolean Combinators** | `all_of`, `any_of`, `not` |
| **MCA Villager & Kin** | `mcaquests:hearts`, `mcaquests:profession`, `mcaquests:is_player_spouse`, `mcaquests:relationship_state`, `mcaquests:is_family_member`, `mcaquests:age_group`, `mcaquests:personality`, `mcaquests:mood`, `mcaquests:village_member`, `mcaquests:has_home`, `mcaquests:health_below`, `mcaquests:infected`, `mcaquests:related_villager_status`, `mcaquests:giver_distance_from_village`, `mcaquests:giver_distance_from_any_village`, `mcaquests:npc_motivation` *(2.0.0)* |
| **Player, World & Progression** | `mcaquests:biome`, `mcaquests:dimension`, `mcaquests:time`, `mcaquests:weather`, `mcaquests:item_held`, `mcaquests:advancement`, `mcaquests:player_level`, `mcaquests:random_chance`, `mcaquests:quest_completed`, `mcaquests:quest_not_completed`, `mcaquests:quest_failed`, `mcaquests:quest_abandoned`, `mcaquests:quest_declined`, `mcaquests:village_reputation`, `mcaquests:reputation_tier`, `mcaquests:audience_standing` *(2.0.2)*, `mcaquests:compat_capability` |
| **Emergent Narrative (`2.0.0+`)** | `mcaquests:circumstance_active`, `mcaquests:world_history`, `mcaquests:knowledge_flag`, `mcaquests:profession_recognition`, `mcaquests:apprenticeship`, `mcaquests:verb_unlocked` *(2.0.2)* |
| **Townstead** | `mcaquests:townstead_available`, `mcaquests:townstead_value`, `mcaquests:townstead_building`, `mcaquests:townstead_spirit`, `mcaquests:townstead_skill`, `mcaquests:townstead_profession_track`, `mcaquests:townstead_faction`, `mcaquests:townstead_authority` |
| **MCA Capitals** | `mcaquests:institutional_service_available`, `mcaquests:capital_present`, `mcaquests:capital_role`, `mcaquests:capital_allegiance`, `mcaquests:capital_relation`, `mcaquests:capital_interregnum` |
| **MCA Ecosystem & FTB Quests** | `mcareputation:has_incident`, `mcareputation:villager_opinion`, `mcareputation:profile`, `mcakingdoms:standing` *(legacy alias `ultima_kingdoms:standing`)*, `mcaquests:crime_status`, `mcaquests:mobcompat_character` *(2.0.1)*, `mcaquests:ftbq_quest_completed`, `mcaquests:ftbq_chapter_completed`, `mcaquests:ftbq_task_completed` |

### Reward Types (`36` Canonical + `1` Legacy Alias = `37` on `1.20.1` Forge & `1.21.1` NeoForge)

| Category | Type IDs |
| :--- | :--- |
| **Core & Project Payouts** | `mcaquests:item`, `mcaquests:item_pool`, `mcaquests:xp`, `mcaquests:xp_levels`, `mcaquests:hearts`, `mcaquests:hearts_with_sponsor`, `mcaquests:hearts_with_participants`, `mcaquests:effect`, `mcaquests:loot_table`, `mcaquests:command`, `mcaquests:external_reward`, `mcaquests:currency`, `mcaquests:village_reputation`, `mcaquests:unlock`, `mcaquests:grant_title` |
| **Emergent Narrative (`2.0.0+`)** | `mcaquests:professional_recognition`, `mcaquests:narrative_consequence`, `mcaquests:knowledge_unlock`, `mcaquests:apprenticeship_grant`, `mcaquests:social_invitation`, `mcaquests:trade_agreement`, `mcaquests:skill_training`, `mcaquests:divine_favor`, `mcaquests:audience_standing` *(2.0.2)* |
| **Townstead** | `mcaquests:townstead_needs`, `mcaquests:townstead_profession_xp`, `mcaquests:townstead_skill`, `mcaquests:townstead_reaction`, `mcaquests:townstead_player_career_xp` |
| **MCA Capitals** | `mcaquests:capital_title`, `mcaquests:capital_chronicle`, `mcaquests:capital_villager_title` |
| **Ecosystem & FTB Quests** | `mcareputation:resolve_incident`, `mcareputation:record_incident`, `mcakingdoms:faction_standing` *(legacy alias `ultima_kingdoms:faction_standing`)*, `mcaquests:ftbq_progress` |

### Village Project Objective Types (`10`)

- **Core**: `mcaquests:donate_item`, `mcaquests:project_kill_entity`, `mcaquests:project_place_block`, `mcaquests:project_talk_to_profession`
- **Townstead**: `mcaquests:townstead_building_project`, `mcaquests:townstead_spirit_project`, `mcaquests:townstead_workforce_project`, `mcaquests:townstead_work_project`, `mcaquests:townstead_stock_project`, `mcaquests:townstead_resident_wellbeing_project`

### Situation Trigger Types (`18`)

- **Core**: `mcaquests:raid`, `mcaquests:villager_death`, `mcaquests:infection`, `mcaquests:missing_kin`, `mcaquests:low_food`, `mcaquests:night`, `mcaquests:villager_stranded`, `mcaquests:hostiles_near_home`
- **Townstead**: `mcaquests:townstead_need`, `mcaquests:townstead_collapse`, `mcaquests:townstead_profession_tier`, `mcaquests:townstead_spirit`, `mcaquests:townstead_building`, `mcaquests:townstead_calendar_transition`, `mcaquests:townstead_life_transition`, `mcaquests:townstead_schedule_disruption`
- **MCA Capitals**: `mcaquests:capital_interregnum`, `mcaquests:capital_war`

---

## Validation & 2.0.3 Emergent Packs Workflow

1. Edit JSON files in your datapack directory (validate against `config/mcaquests/schemas/*.schema.json` generated by `/mcaquests export-schema`). Ensure quest graph node/choice IDs stay within `128` UTF-16 code units (`QuestWireLimits`), use exact graph enum names (`execution_mode`: `sequential`/`parallel`/`optional_side`, `objective_mode`: `all`/`any`/`weighted`, `terminal_outcome`: `none`/`success`/`partial_success`/`negotiated`/`failure`/`abandoned`), and avoid negative `cooldown_ticks`.
2. Run `/mcaquests validate` to print a deterministic pack-grouped diagnostic summary (`NarrativeValidationResult`) covering invalid registry IDs, missing translation keys, cyclic quest graphs, out-of-bounds objective/substitution indices, unsupported enum values, negative cooldowns, paused active copy counts, broken progression chains, or unachievable Townstead conditions before rolling out to players.
3. Run `/mcaquests reload` to apply updated definitions atomically across all five narrative/quest registries (`NarrativeReloadBatch`) and receive the identical pack-grouped validation report. Enable `strictJsonValidation = true` in `config/mcaquests-common.toml` during pack development to roll back the entire reload cleanly on validation errors instead of quarantining broken definitions.
4. Study `datapack_samples/11_emergent_shortage_arc` (emergent shortage circumstance, multi-approach archetype, branching DAG + delayed consequences) and `datapack_samples/12_artisan_commissions` (non-combat craftsmanship quality commissions) for copy-pasteable emergent pack patterns.
5. Remember existing worlds preserve in-progress quest copies per player: if you change objectives or graphs on a live server, broken graph state quarantines non-destructively (auto-restoring when definitions return) and admins can run `/mcaquests quest rebase <player> <id>`, `/mcaquests repair narrative`, `/mcaquests repair claims preview`, or `/mcaquests project instance <id> <n> rebase` to migrate active copies cleanly.
> [!NOTE]
> **Bundled `2.0.3` content counts:** `283` JSON files under `quests/` (`276` quest JSONs — `275` playable + `external/contract.json` — plus `7` template JSONs), `22` projects, `25` situations, `9` titles, `24` circumstances, `24` story archetypes, `16` profession categories, `6` narrative dialogue templates, `7` draft-2020-12 schemas, `5,545` localization keys across all `4` shipped languages, and `12` worked sample packs (`01`–`12` in `datapack_samples/`).

6. See [Architecture (2.0.3)](ARCHITECTURE_2_0.md), [Circumstances & Narrative](CIRCUMSTANCES_AND_NARRATIVE.md), and [Events & Consequences](EVENT_AND_CONSEQUENCE_CONTRACTS.md) for the full `2.0.3` lifecycle, director weighting, and consequence specification.
