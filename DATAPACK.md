# MCA: Quests — Datapack Format

> Stabilization note: omitted optional fields retain their documented defaults, but malformed
> quest/project rules and partially decoded definitions are rejected as a whole. In lenient mode
> the affected resource is skipped and logged; strict validation rejects the reload. Correct the
> reported field and reload to restore paused quests. Existing valid datapacks need no migration.


Quests are data-driven. Drop JSON files into a datapack (or this mod's bundled data) at:

```
data/<namespace>/mcaquests/quests/**/*.json
```

One quest per file. The file path is cosmetic — a quest's identity is its `id` field. After editing, run `/reload` (or `/mcaquests reload`); check results with `/mcaquests validate` and `/mcaquests list`. `/mcaquests export-schema` writes a working example to `config/mcaquests/example_quest.json`.

Malformed or unknown quests are skipped with a logged error and listed by `/mcaquests validate`; the rest still load. Set `strictJsonValidation = true` in the config to treat any bad quest as a hard error instead.

**Note:** All custom JSON schemas are identical to Minecraft 1.20.1. Datapacks authored for the Forge version load without modification on the NeoForge 1.21.1 version.

> Looking for **shared, multi-player community goals** rather than per-player quests? See
> [Village projects](#village-projects), loaded from `data/<namespace>/mcaquests/projects/**/*.json`.

---

## Adding quests with a datapack (walkthrough)

You don't need to make a mod — quests load from any datapack. To add your own pack of quests to a single world:

1. **Make the folder structure** inside the world's `datapacks` directory (`saves/<world>/datapacks/` for singleplayer, `<server>/world/datapacks/` for a server):

   ```
   datapacks/
     my_quests/
       pack.mcmeta
       data/
         mypack/                      <- your namespace (pick anything but "mcaquests")
           mcaquests/
             quests/
               errands/wood_run.json
               combat/rat_problem.json
   ```

   Use **your own namespace** for the folder under `data/` (here, `mypack`) and for each quest's `id` (`mypack:wood_run`). Don't reuse `mcaquests` — that's the bundled pack, and a same-id quest would collide. Subfolders under `quests/` (like `errands/`) are organizational only.

2. **Add `pack.mcmeta`** (the `pack_format` for a standalone 1.21.1 datapack is `48`). A folder that also ships an `assets/` half — so it doubles as a resource pack — needs `"supported_formats"` to span both formats (`34` for resources, `48` for data); either format can be the primary `pack_format`, as shown by this mod's own combined pack declaring `34` with `[34, 48]` (`src/main/resources/pack.mcmeta`) alongside `datapack_samples/02_market_day_templates/pack.mcmeta`, which declares `48` with the same range.

   ```json
   {
     "pack": {
       "pack_format": 48,
       "description": "My MCA quests"
     }
   }
   ```

3. **Write quest files.** Run `/mcaquests export-schema` to drop a complete, valid example at `config/mcaquests/example_quest.json` — copy it into `quests/`, change its `id` to your namespace, and edit. See the [field reference](#top-level-fields) below.

4. **Load it.** Run `/reload` (or `/mcaquests reload`). Confirm with `/mcaquests list` and `/mcaquests validate`. If a file is wrong, `validate` names it and the reason; the rest still load.

To **disable the built-in quests** entirely and ship only your own, set `enableDefaultQuestPack = false` in the config (see [CONFIG.md](CONFIG.md)). To ship a pack to *every* world, distribute it as a normal datapack zip, or place it in the global pack folder.

---

## Top-level fields

| Field | Type | Required | Default | Notes |
|---|---|---|---|---|
| `format_version` | int | no | `1` | The file format. Absent or `1` loads; a larger number is refused with an error saying the file was written for a newer MCA: Quests, and the definition is not loaded (1.7.0). Projects and situations are checked the same way. |
| `id` | resource location | **yes** | — | Unique quest id, e.g. `mcaquests:farmer_wheat_request`. |
| `enabled` | bool | no | `true` | `false` removes the quest from selection. |
| `weight` | int (>0) | no | `1` | Relative odds of being offered (higher = more likely). |
| `category` | string | no | — | Free-form tag (e.g. `delivery`, `combat`), for your own grouping. |
| `title` | text | no | derived | Inline title; if omitted, uses lang key `mcaquests.quest.<path>.title`. |
| `repeat` | object | no | cooldown 24000 | See [Repeat](#repeat). |
| `giver` | object | **yes** | — | Who offers it. See [Giver](#giver). |
| `dialogue` | object | **yes** | — | The conversation lines. See [Dialogue](#dialogue). |
| `objectives` | array | yes¹ | — | One or more objectives (all must complete). See [Objectives](#objectives). |
| `rewards` | array | no | none | Granted on turn-in. See [Rewards](#rewards). |
| `turn_in` | object | no | `original_giver` | Where/how to hand in. See [Turn-in](#turn-in). |
| `conditions` | object | no | none | Extra gate on being offered. See [Conditions](#conditions). |
| `priority` | int | no | — | Offer priority tier; higher tiers fill a villager's slots first. Defaults so chain continuations (stage > 1) outrank standalone offers. See [Offer priority & weight bonuses](#offer-priority--weight-bonuses). |
| `weight_bonus` | array | no | none | Conditional additions to `weight` (e.g. likelier as hearts rise). See [Offer priority & weight bonuses](#offer-priority--weight-bonuses). |
| `chain` | object | no | none | Relationship-arc metadata: stage, prerequisites, unlocks. See [Quest chains](#quest-chains). |
| `template` | object | no | none | Turns the quest into a randomized template: variable pools + the objective/reward JSON that uses them. See [Quest templates](#quest-templates). |
| `difficulty` | string | no | — | `easy`, `medium`, or `hard`. Optional metadata that supplies default reward amounts. See [Difficulty](#difficulty). |
| `offer_group` | string | no | — | Names the *kind* of quest this is, so the offer menu does not fill every slot with the same one. See [Offer groups](#offer-groups). |

¹ Required for a hand-authored quest. A **template** quest omits top-level `objectives`/`rewards` and supplies them inside its `template` block instead.

### Difficulty

*(1.1.0)*

`"difficulty"` describes how demanding a quest is, so rewards can be tuned server-side instead of hard-coded in every file:

```json
"difficulty": "hard"
```

- `easy` — a fetch-or-errand finishable without leaving the village.
- `medium` — needs a trip or a fight.
- `hard` — real risk, or a long expedition.

It is **purely optional and purely additive**. A quest that omits it keeps every explicit reward amount exactly as written, so datapacks authored before 1.1.0 behave identically. Difficulty only supplies a default to rewards that ask for one — today that means [`mcaquests:currency`](#rewards). A currency reward with no `difficulty` of its own inherits the quest's; if neither declares one, `medium` is assumed.

### Text values

Any "text" field is either an inline literal or a translation key:

```json
{ "text": "Bring me 10 wheat." }
{ "translate": "mcaquests.quest.my_quest.offer" }
```

**Both are fully supported and always will be** — a small pack can stay inline. But only `translate` can be localized, so if you want your pack to be translatable, use keys and ship a `lang/` folder alongside it.

As of 1.1.0 the entire built-in pack uses `translate`; see [Localization](#localization).

#### Placeholders in translated text

A template quest's `{token}` placeholders can't live inside a translation key, because a translator can't be expected to preserve them. Pass them as ordered arguments instead:

```json
{
  "translate": "mcaquests.quest.my_quest.offer",
  "with": ["{count}", "{crop_name}"]
}
```

with the English string using positional format specifiers:

```json
"mcaquests.quest.my_quest.offer": "The market wants %2$s — could you bring me %1$s of them?"
```

Using `%1$s` / `%2$s` rather than bare `%s` lets a translation reorder the arguments, which many languages need. A translation whose placeholders don't match the source is a build failure, not a crash at runtime.

---

## Giver

```json
"giver": {
  "professions": ["minecraft:farmer", "minecraft:fisherman"],
  "adult_only": true,
  "min_hearts": 0,
  "max_hearts": 1000
}
```

| Field | Type | Default | Notes |
|---|---|---|---|
| `professions` | list of resource locations | — | Villager professions that may offer this. `minecraft:none` = jobless/nitwit; MCA's guard is `mca:guard`. |
| `adult_only` | bool | `true` | Children never offer quests when `true`. |
| `min_hearts` / `max_hearts` | int | `0` / very high | The player's current MCA hearts with that villager must fall in range. |

Profession matching honors the `professionMatchingMode` config: `STRICT` (exact id), `NORMALIZED` (path-insensitive, default), `LOOSE` (alias-aware).

---

## Dialogue

Nine states; each is a [text value](#text-values). All optional — missing lines fall back to the title.

```json
"dialogue": {
  "offer":       { "text": "Could you bring me 10 wheat?" },
  "accept":      { "text": "Thank you kindly!" },
  "decline":     { "text": "Maybe another time." },
  "in_progress": { "text": "Any luck with that wheat?" },
  "ready":       { "text": "You have it all? Wonderful!" },
  "complete":    { "text": "Bless you, friend." },
  "failed":      { "text": "Too late for that now." },
  "cooldown":    { "text": "You have done enough for me this week." },
  "locked":      { "text": "Perhaps when I know you better." }
}
```

| State | When the villager says it |
|---|---|
| `offer` | On the card, while the quest is being offered. |
| `accept` | You took it on. |
| `decline` | You turned it down. |
| `in_progress` | You come back with work still to do. |
| `ready` | You come back with every objective satisfied. |
| `complete` | You hand it in. |
| `failed` | It failed — a deadline ran out, the giver or the escortee died, the weather turned. |
| `cooldown` | They would offer it again, but you did it too recently. |
| `locked` | They have it, and you have not met its conditions yet. |

The last three are about the *villager* having nothing to give you, so a quest that authors none of them
falls back to the shared [voice pools](#shared-voice-pools--datansmcaquestsdialoguejson) below.

### Shared voice pools — `data/<ns>/mcaquests/dialogue/*.json`

A quest's `dialogue` covers the six states a quest actually reaches. The two states that explain a
villager having **nothing** to offer — `cooldown` and `locked` — are reached by the *villager*, not by
any one quest, and no quest in the bundled pack authored them, so every busy villager in the game said
the same flat refusal. Voice pools are lines any villager can fall back on.

```json
{
  "format_version": 1,
  "state": "cooldown",
  "priority": 0,
  "lines": [
    {
      "when": { "type": "mcaquests:personality", "personalities": ["grumpy", "greedy"] },
      "translate": "mcaquests.voice.cooldown.brusque"
    },
    { "text": "You have done enough for me lately. Come back tomorrow.", "weight": 2 }
  ]
}
```

| Field | Default | Meaning |
|---|---|---|
| `state` | **required** | One of `greeting`, `cooldown`, `locked`, `no_quests`. Any other value fails to load — a pool naming a state nothing reads is a file that silently does nothing. |
| `priority` | `0` | Higher pools are consulted first, so a pack can shadow the built-in voice without deleting it. |
| `lines` | **required**, non-empty | The things that might be said. |
| `lines[].when` | none | The **same** [condition language](#conditions) quests are gated with. A line with no `when` is the pool's fallback: always eligible, never preferred. |
| `lines[].text` / `.translate` | **required** | A [text value](#text-values). |
| `lines[].weight` | `1` | Relative likelihood among the lines that match. |

The four states:

| State | When it is said |
|---|---|
| `greeting` | In the menu header whenever the villager *does* have offers. |
| `cooldown` | They have nothing because you did their quest recently. |
| `locked` | They have something, but you have not earned it yet. |
| `no_quests` | They have nothing, and there is no more specific reason. |

**A quest's own line always wins where it has one.** This is the floor, not the ceiling.

Selection is deterministic per player, villager, day and state, so reopening a menu does not re-voice a
villager — the guarantee offers got in 1.4.3, applied one layer down.

Reusing the condition language rather than inventing a dialogue mini-language is the whole design:
personality, mood, time of day, weather, hearts, reputation tier, relationship state, age group and
every condition added later are available to dialogue for free, and there is no second grammar to
document, validate or teach.

---

## Objectives

Every objective shares an optional `count` (default `1`). Progress is stored **positionally**, so append
new objectives to the end of a quest or stage players may already be holding — never insert one in the
middle, or their progress shifts onto the wrong objective. "Targets" accept **either** a concrete id **or** a tag:

- item target: `"item": "minecraft:wheat"` or `"tag": "minecraft:planks"`
- block target: `"block": "minecraft:stone"` or `"tag": "minecraft:logs"`
- entity target: `"entity": "minecraft:zombie"` or `"tag": "minecraft:skeletons"`
- biome target: `"biome": "minecraft:plains"` or `"tag": "minecraft:is_forest"`

One exception: **`mcaquests:item_delivery` takes a single `item` id, never a `tag`.** To ask for any
mixture of a tag's items to be handed over, use `mcaquests:deliver_to_villager` (see
[Possession, activity, hand-in and transfer](#possession-activity-hand-in-and-transfer)).

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:item_delivery` | `item` (one item id; **not** a tag), `count`, `consume` (bool, default `true`), `destination` (optional) | Bring items; consumed on turn-in unless `consume:false`, and only the units still owed are taken. Since 1.6.5 the player may also hand them over **early** — the **Deliver** button on the quest card, or MCA's **Gift** gesture — and those units are recorded and never charged again, so completion is *deposits plus what is still carried*. Partial hand-ins are fine, and surplus is never taken. From 1.6.5 only the hotbar and main inventory count towards progress and may be taken: an item that is worn or in the offhand reads as short until it is moved into the pack, rather than being taken silently. (A pure **proof** objective takes nothing, so it still counts the whole inventory.) A `consume:false` objective with no `destination` is a pure **proof** objective: it is answered with **Show items**, nothing is taken, and it still asks whether all of the goods are carried right now. **`destination`** sends the goods somewhere instead of destroying them: `{"type": "townstead_villager_inventory", "target": "giver"}` puts them in the villager's own inventory, where [Townstead](TOWNSTEAD.md) lets them be eaten or used. A destination overrides `consume`, and a hand-over is **refused** rather than half-done when the goods will not fit. The default, `consume`, is the behaviour every existing pack already has. |
| `mcaquests:obtain_item` | item target, `count` | Have the items in inventory. **Possession only: nothing is taken**, and the player keeps the goods (the card says so). For goods the villager receives, use `item_delivery` or `deliver_to_villager`. |
| `mcaquests:craft_item` | item target, `count` | Craft that many. **An activity only**: the crafted items stay with the player. Pair it with a hand-in when the villager receives them. |
| `mcaquests:fish_item` | item target, `count` | Fish up that many. **An activity only**: the catch stays with the player. Pair it with a hand-in when the villager receives it. |
| `mcaquests:use_item` | `item` (resource location), `count`, `require_success` (bool, default `false`), `source` (optional) | Use an item (right-click). `require_success:false` credits any use attempt; `require_success:true` credits only a finished use for items with a use duration (e.g., eating). Neither a **bow** nor a **crossbow** ever fires the finish event `require_success` otherwise relies on: a bow's use ends on release and a crossbow's use ends on loading, with the shot itself happening later, outside any use. Both are instead credited through the actual shot — a bow needs ammunition and a draw held long enough to loose an arrow, a crossbow (already charged) needs only ammunition. An item id that is not registered makes the quest unofferable/paused rather than failing to load. |
| `mcaquests:kill_entity` | entity target, `count`, `allow_non_lethal` (bool, optional), `exclude_entity_tags` (list of strings, optional) | Player-credited kills. Credit follows the blow, the player's **tamed animal**, or — when something else lands the last hit (TNT, lava, a fall after the player struck) — vanilla's own kill credit, the same rule the death message uses. When MCA: Mob Compatibility `0.4.0+` surrender integration is active and `allow_non_lethal` is omitted (`nonLethalCountsForElimination = true`) or `true`, forcing a target to surrender or redeeming them also satisfies the objective (once per character UUID, preventing surrender + kill double-counting); set `"allow_non_lethal": false` on lethal-only bounties. A target carrying any of the `exclude_entity_tags` does not count; these are the scoreboard tags that `/tag` sets, not entity type tags. Use it when a summoned copy of a boss, marked by the mod or pack that summons it, must not pay a hunt in the world. |
| `mcaquests:break_block` | block target, `count` | Player-broken blocks. A block the player placed while the objective was open does not count when they break it (1.7.0), so place-and-break cannot farm it. Since 1.8.1 that memory carries the world: a block placed in the Overworld no longer suppresses a natural block at the same coordinates in the Nether. Automation (fake players) never earns credit. |
| `mcaquests:place_block` | block target, `count` | Player-placed blocks. Each position counts once: breaking a counted block and placing another in the same spot does not count again (1.7.0). Since 1.8.1 a position is a position **in a world**, a placement counts only once it has survived every other mod's veto (a claim-protected or rolled-back placement counts nothing), and a placement that makes several blocks counts its **logical objects**: a bed or a door counts once at its foot / lower half, independent blocks placed together each count. Automation (fake players) never earns credit. |
| `mcaquests:interact_block` | exactly one of `block` or `tag`, `count`, `source` (optional) | Right-click a block. The interaction is never cancelled and its result is never changed — credited only on server-side success. A block id that is not registered makes the quest unofferable/paused rather than failing to load; a tag is strict (a tag that resolves to nothing is always unmatched). |
| `mcaquests:visit_biome` | biome target | Enter a matching biome. |
| `mcaquests:visit_dimension` | `dimension` (resource location) | Enter that dimension, e.g. `minecraft:the_nether`. |
| `mcaquests:talk_to_profession` | `profession` (resource location), `count`, `at_location_of` (optional objective index) | Hold a conversation with that many **different** villagers of a profession — opening MCA's dialogue with them. With `at_location_of`, only villagers at the destination of that sibling objective count (see below). |

The objectives below center on living villagers, homes, families, and places. They all track
progress **server-side** and persist through the existing quest state, so they survive logout, death,
dimension change, villager/chunk unload, and dedicated-server restart. They never trust client packets.

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:escort_entity` | `villager` (default self), `destination` (anchor, req.), `radius` (1–64, def 6), `follow` (bool, def true), `lead` (bool, def false), `wait_distance` (1–64, def 6), `stage_until_near` (bool, optional), `min_journey` (0–512, optional) | Get a villager to a location; arrival sticks complete. With `follow` (default) the **player** leads and the villager trails. With `lead:true` the **villager** walks to the destination itself (re-pathed every tick), pausing whenever the player is farther than `wait_distance` blocks (so the player must stay close to guard it); `follow` is ignored. The destination is **resolved and frozen when the quest is accepted** — position and dimension both — so a `nearest_village`/relative target never drifts. When the player is in another dimension than the frozen destination, guidance shows a text-only instruction naming that dimension instead of a marker; arrival is likewise checked against the destination's own dimension, not whichever level happens to be evaluating the objective. **Arrival** is border-aware: for a `home_village`/`nearest_village` anchor the villager need only be **inside the village border**; for any other anchor it is a horizontal (Y-ignored) distance within `radius`. Pair with `failure.fail_on_giver_death` so it fails if the escorted villager dies.<br>**`min_journey`** is how far the escortee must **start** from the destination for the trip to count, defaulting to the `minEscortJourney` config (24). Below it the quest is **not offered at all**, and if it is granted some other way (a chain stage, a command) arrival is **not credited** until the escortee has genuinely been that far away — otherwise a villager standing at the destination completes the quest on the first poll and the reward is free. A quest already in flight when this was introduced is treated as having travelled, so it completes exactly as it always would have.<br>**Staged escort:** when `lead` is on and the escortee is **not the giver** (a relative/other villager), the escort is *staged* — the escortee waits **invulnerable and motionless** at its spot until the player comes within `wait_distance`, then the escort begins and from that point the escortee's **death fails the quest**. Auto-detected for `lead` + non-`self` villager; `stage_until_near` forces it on (`true`) or off (`false`). Every `escort_entity` quest is additionally gated by the `minEscortDistanceFromVillage` config: on top of `min_journey` above, it is not offered unless the giver villager is that far from any village — see [Village structure tag](#village-structure-tag). |
| `mcaquests:protect_entity` | `villager` (default self), `duration_ticks` (≥20, def 2400), `require_near_player` (bool), `near_radius` (1–64, def 16), `fail_on_death` (bool, def true) | Keep a villager alive for a duration (shown in seconds). |
| `mcaquests:defend_villager` | `villager` (default self), `threat` (entity target, req.), `radius` (1–64, def 16), `count` (def 5), `allow_non_lethal` (bool, optional) | Kill hostile threats near a villager (or pacify them via surrender/redemption when non-lethal resolution is allowed). |
| `mcaquests:defend_location` | `location` (anchor, req.), `threat` (entity target, req.), `radius` (1–64, def 16), `count` (def 5), `allow_non_lethal` (bool, optional) | Kill or pacify hostile threats near a fixed place (a gate, well, village center) — the place-anchored sibling of `defend_villager`. The range is an [objective area](#where-area-work-counts-181): around a village anchor it is measured **horizontally**, at any height. |
| `mcaquests:surrender_mob` | inline entity target (`entity` or `tag`), `count` (def 1), `archetypes` (optional string list), `near` (anchor, optional), `radius` (1–128, def 32) | Force hostile outlaws to disarm/surrender (`mcamobcompat` `0.4.0+` `surrender_api`). Credits once per character UUID on initial surrender; retaliation resets do not replay credit. |
| `mcaquests:redeem_character` | `target` (optional `{entity\|tag}` object), `count` (def 1), `archetypes` (optional string list), `near` (anchor, optional), `radius` (1–128, def 48) | Redeem calmly surrendered outlaws into village residents (`mcamobcompat` `0.4.0+` `surrender_api`). Tracks both canonical character UUID and transaction ID across entity conversion, and automatically remaps active escort/deliver/protect target bindings onto the redeemed villager's UUID. |
| `mcaquests:trade_with_villager` | `villager` **or** `profession` (both optional), `count` (def 1) | Complete trades with a villager / profession. A completed trade counts, not opening the trade screen. Since 1.8.1 `profession` is matched under `professionMatchingMode` exactly as `talk_to_profession` matches it, and a named or family `villager` is bound once (at acceptance) so the merchant the log names is the one whose trades count. A `profession` with no villager stays open: any such merchant will do. |
| `mcaquests:bountiful_bounties` | `count`, `min_rarity` (optional, one of `COMMON`/`UNCOMMON`/`RARE`/`EPIC`/`LEGENDARY`), `source` (optional) | Cash in Bountiful bounties (hand them to a bounty board). Requires the Bountiful cash-in hook capability; when absent, the quest is not offered / pauses. When `min_rarity` is set, it additionally requires the rarity-reading capability — an objective with an unreadable rarity is also unavailable. |
| `mcaquests:workstation_craft` | `craft` (req., one of `smithing`, `tanning_hide`, `tanning_stitch`, `gem_cutting`, `jewelry_craft`, `jewelry_rework`, `enchant_ritual`, `brewing`, `brewing_refine`, `wool_spun`, `textile_woven`), `count` (def 1), `source` (optional) | Finish work at a workstation of Immersive Smithing, Tanning, Jewelry, Enchanting, Brewing or Wool. One credit for each piece the station reports as completed, whatever its size; practice runs and unfinished work report nothing. An unknown `craft` is a load error. While the craft's mod is missing the quest is not offered, and an accepted copy pauses. |
| `mcaquests:heal_entity` | `villager` (default self), item target (req.), `below_health_fraction` (0–1, def 1.0), `count` (def 1), `consume` (bool, def false) | Use a remedy item on a hurt villager — a **tending** objective: it counts a main-hand right-click with the remedy on the bound villager while they are hurt enough, and does not itself heal anybody or measure health restored (a healing spell is not tending). A villager at **full health never credits**, whatever `below_health_fraction` is set to — the default of `1.0` means "hurt at all," not "any health." An unreadable health fraction is treated as full and does not credit either. Since 1.8.1 the click is read through both of MCA's interaction routes, once, and settled at the end of the tick: a cancelled click neither counts nor costs a remedy, and with `consume` one remedy is taken from the hand that was used, once, however many quests the click satisfied. |
| `mcaquests:cure_villager` | `villager` (default self), `cure_item` (anchored item, def golden apple) | Cure an infected (zombifying) MCA villager. Since 1.8.1 the villager's infection is read the moment the quest is accepted and at the moment of each cure-item click, so curing straight after accepting is not lost. |
| `mcaquests:breed_animals` | `animal` (entity target, req.), `near` (anchor, optional), `radius` (def 32), `count` (def 1) | Breed animals, optionally near a place. |
| `mcaquests:tame_animal` | `animal` (entity target, req.), `near` (anchor, optional), `radius` (def 48), `count` (def 1) | Tame animals, optionally near a place. |
| `mcaquests:sleep_or_rest` | `require_morning` (bool, def true) | Sleep, or rest. With `require_morning:true` (default) the credit comes when the night is actually skipped for everyone; with `require_morning:false` it comes when the player **gets out of bed** after sleeping long enough, whether or not morning has come — but a bounce-out (a disconnect, a dimension change, a bed made unusable underneath the player) never credits either way. Guidance points at the player's own respawn bed, and only calls it a bed when a loaded, unforced bed block is actually there; otherwise it gives a plain "sleep in a bed" instruction instead of pointing at a mined-out bed, a respawn anchor, or a forced `/spawnpoint` location. |
| `mcaquests:build_near_location` | block target (req.), `location` (anchor, req.), `radius` (1–64, def 8), `count` (def 8) | Place blocks near a place (each position counts once, in its world). The range is an [objective area](#where-area-work-counts-181): around a village anchor it is measured **horizontally**, at any height; around a bed, workstation, villager or coordinates it stays a sphere. Nothing recognises a physical well, wall or gate — "the village well" in a quest's text means the area around the bound village centre, and the quest log says so. Placements follow the same logical-object, veto and automation rules as `place_block`. |
| `mcaquests:enter_structure` | `structure` (id) **or** `structure_tag` (tag) | Enter a generated structure. |
| `mcaquests:deliver_to_villager` | `recipient` (villager, req.), item target (req.), `count` (def 1), `consume` (bool, def true), `destination` (object, optional) | Hand an item to a specific villager. **Progress counts items, not the hand-off:** since 1.6.5 `required` is `count` rather than `1`, so "deliver two crossbows" reads 0/2, 1/2, 2/2 — anything that displayed `current/required` for this objective now shows items. Credited by an **explicit** hand-in: the **Deliver** button on the quest card, MCA's **Gift** gesture (one item per gift), or the old right-click, which is now opt-in behind `legacyInteractDelivery`. Partial deposits are kept and counted, surplus is never taken, and a committed unit is never charged again. Every route, turn-in included, draws only from the hotbar and main inventory — never worn armour or the offhand — and prefers plain stacks over named or enchanted ones. With `consume:false` and no `destination` the objective asks only to be **shown** the goods: **Show items** answers it and nothing is taken. Consumed at hand-off by default; with a `destination` of `townstead_villager_inventory` the goods go **into the recipient's own inventory** instead. That transfer is all-or-nothing — capacity is simulated before a single item leaves the player, a recipient with no room refuses rather than swallowing half a stack, and a replayed request cannot pay twice. Set `"target": "recipient"` on the destination; it is the only value that makes sense here and the validator rejects the others. **Goods already handed over are not returned if the quest is abandoned** — the player is warned before they confirm. |
| `mcaquests:find_missing_relative` | `relative` (villager, req. — `family` mode), `biome` (biome target, optional), `structure` (structure target, optional), `min_distance` (0–4096, def 96), `discover_radius` (1–64, def 24), `spawn_distance` (1–64, def 12) | Search the wilds for a relative of the giver who has gone **missing**, and find them. MCA's `missing` means *in the family tree, not deceased, and no entity anywhere in the world* — so there is nobody to walk up to. This objective **materialises** them: once the player is inside the named `biome`/`structure` and at least `min_distance` from the giver, the relative appears `spawn_distance` blocks away with their real identity (same UUID, name, gender, profession — MCA's family tree keeps every link) and is highlighted. **Spawning is not finding them** — the objective completes only once the player is within `discover_radius`, the same rule applied to a relative who was already in the world, so a `spawn_distance` greater than `discover_radius` means the player must walk the rest of the way in. A load-time validator warns when that is the case, since comparing the two numbers is the only way to notice it. Never spawns twice, and never spawns a relative who is merely unloaded: an alive villager on any village's resident roll is skipped. Gate the quest on `related_villager_status <relation> missing`. Once found they are an ordinary villager, so later chain stages can `escort_entity` or `deliver_to_villager` them through the usual `"mode": "family"` path — and `missing` flips to false, so a `once` search quest stops being re-offered. **Finding someone is permanent:** abandoning or failing the quest drops the quest, never the villager. |
| `mcaquests:reach_location` | `location` (anchor, req.), `radius` (1–64, def 6), `min_journey` (0–512, optional) | The **player** travels to a location anchor; arrival sticks complete. Border-aware like `escort_entity`: a `home_village`/`nearest_village` anchor completes anywhere **inside the village border**; other anchors use a horizontal (Y-ignored) distance within `radius`. (Distinct from `enter_structure`, which keys off a named structure.) `min_journey` works exactly as it does for `escort_entity`, measured on the **player**: a quest whose destination the player is already standing in is not offered, and arrival is not credited until they have genuinely left and come back. |

#### `talk_to_profession` at a destination (`at_location_of`, 1.7.0)

"Find the next village and speak to whoever keeps *their* maps" is two objectives, and without a link the
second was satisfied by the giver's own cartographer. `at_location_of` names the index of a sibling
objective with a location — `reach_location`, `escort_entity`, `build_near_location` or
`defend_location` — and the conversation then counts only with a villager who **lives in** that
objective's destination village, or stands within MCA's villager margin (48 blocks) of its buildings; for
a destination that is not a village, within the sibling's radius. The destination is the sibling's
**frozen** one, so it never re-binds as the player travels, and the guidance marker uses the same test,
so it never points at a villager who would not count. Until the destination is known nothing is marked
and nothing counts. An index that does not name a location objective is a load error under
`strictJsonValidation`; otherwise the quest is skipped at load with a warning, since it could never finish.

```json
"objectives": [
  { "type": "mcaquests:reach_location", "location": { "anchor": "nearest_other_village", "radius": 2048 }, "radius": 8 },
  { "type": "mcaquests:talk_to_profession", "profession": "minecraft:cartographer", "count": 1, "at_location_of": 0 }
]
```

**What counts as talking (1.7.0).** A conversation is MCA opening its dialogue for the player, observed on
the server. MCA decides which clicks open it — an ordinary right-click does, with or without most items
in hand; a sneak-click opens trading and is not a conversation; the editor book, needle, comb and
potions are not conversations either. An add-on such as MCA: Conversations can also report one through
`McaQuestsApi.notifyVillagerConversation`. One click reported by several routes counts once, and each
villager counts once per objective.

### Possession, activity, hand-in and transfer

Four different promises can be made about a player's goods, and each has its own objective. Pick the one
the quest's words actually describe: a quest that says "bring me six eggs" but is authored as possession
completes and leaves the eggs with the player, which reads as a bug however the code is behaving.

| The quest means | Use | What happens to the goods |
|---|---|---|
| "Show me you have them" | `obtain_item`, or a delivery with `"consume": false` and no `destination` (**Show items**) | Nothing is taken. `obtain_item` is a live check at turn-in; a shown `deliver_to_villager` stays answered once shown. |
| "Make them" / "catch them" | `craft_item` / `fish_item` | Nothing is taken: these count the activity, not the goods. |
| "Give them to me" | `item_delivery` (one `item`), or `deliver_to_villager` (an `item` **or** a `tag`) | Taken. `item_delivery` pays at turn-in or earlier through **Deliver** or **Gift**; `deliver_to_villager` pays through **Deliver** or **Gift** only. Only the units still owed are taken; extra stays with the player. |
| "Put them into someone's inventory" | either delivery with a `destination` | Moved into that inventory, all at once or not at all. A `destination` takes the goods even with `"consume": false`. |

**Making something and handing it over** is two objectives: the activity, then the hand-in, appended after
it. Both must be satisfied, so a bought bow does not count as crafted, and crafting credit stays earned if
the bow is lost before the hand-in.

```json
"objectives": [
  { "type": "mcaquests:craft_item", "item": "minecraft:bow", "count": 1 },
  { "type": "mcaquests:item_delivery", "item": "minecraft:bow", "count": 1, "consume": true }
]
```

**Any mixture of a tag's items** is a `deliver_to_villager`, since `item_delivery` names one item:

```json
{ "type": "mcaquests:deliver_to_villager", "recipient": { "mode": "self" },
  "tag": "minecraft:small_flowers", "count": 8, "consume": true }
```

`"mode": "self"` is the quest giver. Any matching flowers count toward the eight, exactly eight are taken,
and the player hands them over with **Deliver** (or **Deliver & complete** when it is the last thing owed)
or by giving them one at a time with MCA's **Gift**.

### Villager targets

Fields named `villager` / `recipient` select an MCA villager **relative to the quest giver**. The
object always carries a `mode`:

```json
{ "mode": "self" }                                       // the giver
{ "mode": "profession", "profession": "minecraft:weaponsmith" }
{ "mode": "family", "relation": "sibling" }              // any | spouse | parent | child | sibling | grandparent
{ "mode": "family", "relation": "child", "require": "missing" }
{ "mode": "situation_focus" }                            // the villager an open situation is about
{ "mode": "capital_role", "role": "sovereign" }          // holds a specific office in the giver's capital
{ "mode": "uuid", "uuid": "<uuid>" }
```

Where `villager` is optional it defaults to `self`. Resolution is by UUID, so an **unloaded** target
just pauses the objective (no false completion or failure).

`any` means immediate family — spouse, parents, children, siblings. `grandparent` is a two-hop walk and must
be asked for explicitly; it is deliberately *not* part of `any`.

**One villager, for the whole quest.** A `family` target is **bound to one concrete villager when the quest is
accepted** and never re-resolves. Without that, MCA's family lookup prefers whichever relative happens to be
loaded, so a giver with two children could have the quest log naming one, the highlight glowing another, and
the hand-off crediting either. A quest accepted before this existed binds on its next tick.

Because of that binding, delivering to *a* relative of the right relation is no longer enough — it must be **the
villager the quest named**. If the bound villager dies or is gone for good the objective simply pauses (it never
fails on its own); abandon the quest to drop it.

**Finding the target.** For an *active* quest the objective line resolves the target's **real name** and home
village — e.g. "Deliver 1× Paper to **Hans (the quest giver's sibling) — Oakvale**" (the name comes from MCA and
works even when the relative is unloaded); the target villager is **outlined** through walls while it is loaded,
and the HUD tracker names them with a live distance and compass bearing. The outline is sent to the quest owner
alone — other players never see your markers. Toggle with `highlightQuestTargets` (and
`showQuestTargetDirection` client-side); a quest whose objectives target nobody falls back to highlighting the
**giver**, which is the right answer for the many quests written in the first person ("bring *me* six loaves").

#### `require` — who a family target is allowed to name

A `family` target states which villagers it is willing to be about. `require` takes any of the seven
relative statuses below, and **defaults to `reachable`**: a real person, not dead, not one of the two
ancestors MCA invents for every villager it spawns, and either loaded or on a village roll that says where
to find them.

```json
{ "mode": "family", "relation": "sibling", "require": "same_village" }
```

The default is the safe one, so a pack that has never heard of `require` gets the right behaviour. A quest
that *deliberately* names someone dead or missing has to say so — `"require": "dead"`, `"require":
"missing"` — and `"require": "any_known"` is the old loose behaviour for a pack that genuinely wants
"anybody in the family tree at all".

**A family target needs a gate, and the loader now says so.** A quest whose target requires the villager to
be findable (`reachable`, `alive`, `nearby`, `same_village`, `infected`) must establish that one exists, with
a `related_villager_status` leaf on the same relation:

```json
"conditions": { "type": "mcaquests:related_villager_status", "relation": "sibling", "status": "same_village" }
```

Without it the reload reports the file, the objective index, the relation and the block to add. Since
1.7.0 it is an **error**: under `strictJsonValidation` it fails the reload, and otherwise the quest is
**skipped at load** — never offered, rather than offered for a relative who may not exist. (From 1.4.3 to
1.6.5 it was only a warning outside strict mode.)

Two things that do *not* count as a gate:

- **A leaf inside `any_of`.** An alternative is not a guarantee.
- **`is_family_member`.** That condition asks how the *player* is related to the giver, in the opposite
  direction. It says nothing about whether the giver has a findable relative.

A gate on a narrower relation does count: proving a sibling exists proves a member of `any` exists. The
reverse does not, and `grandparent` covers neither — `any` is the union of spouse, parents, children and
siblings, deliberately excluding grandparents.

#### `situation_focus`

`{ "mode": "situation_focus" }` names the villager an open situation is **about** — the one who collapsed,
caught the infection, or went missing — rather than a relative of whoever happens to be telling you about
it. Only meaningful inside a situation's `offer`; anywhere else it resolves to nobody, which makes the
objective unofferable rather than silently pointing somewhere else.

#### `capital_role`

`{ "mode": "capital_role", "role": "sovereign" }` names a villager who holds a specific court office in the giver's capital. The `role` field is required and must be a valid office name (see Role names below). The holder is bound to one concrete villager when the quest is accepted and never re-resolves, exactly like `family` targets — a quest accepted before this existed binds on its next tick.

If the giver has no active capital, or if the office has no holder, or if the only holder is a player, the objective is **unofferable** with reason `mcaquests.unofferable.no_capital_role` (using the role label and capital name as arguments).

A quest that does not bind successfully suspends rather than failing; if Capitals is later installed, or if a new officeholder is appointed, the same quest picks up where it was.

**Role names:** `sovereign`, `consort`, `dowager`, `heir`, `royal_child`, `hand`, `commander`, `herald`, `grand_maester`, `master_of_laws`, `ambassador`, `duke`, `lord`, `knight`, `royal_guard`, `member` (any member of the court). `archduke` is player-only and does not apply to villagers. Invalid role names fail validation at load.

### Location anchors

Fields named `destination` / `location` / `near` resolve to a position via an `anchor`:

```json
{ "anchor": "home_village" }                             // the giver's MCA home village (arrival = inside its border)
{ "anchor": "nearest_village", "radius": 128 }           // nearest village to the giver, within radius (arrival = inside its border)
                                                         // falls back to the nearest VANILLA village (#minecraft:village) when MCA knows none
{ "anchor": "giver_pos" }                                 // the giver's current position
{ "anchor": "villager", "villager": { "mode": "family", "relation": "spouse" } }
{ "anchor": "workstation" }                               // the giver's job site
{ "anchor": "bed" }                                       // the giver's home/bed
{ "anchor": "bed", "villager": { "mode": "family", "relation": "parent" } }   // that relative's bed
{ "anchor": "coords", "pos": [100, 64, -200] }
{ "anchor": "nearest_other_village", "radius": 2048 }     // the next MCA village along, never the giver's own
{ "anchor": "townstead_building", "building_type": "dock", "minimum_level": 2 }
```

**Four of these are bound; the rest resolve live.** A bed that moves with its owner should keep being the
right destination, so `bed` is re-resolved every poll. But `townstead_building` and
`nearest_other_village` are *choices* among several valid answers, and a choice re-made every second is
not a destination — the map marker would jump the moment a closer dock was built. Both are decided once
when the quest is accepted and kept.

**Since 1.8.1 `home_village` and `nearest_village` are bound too**, at acceptance, from the giver the
player is talking to and the world they are both in. Before, they were resolved again on every poll
through the giver — so an unloaded giver emptied a home-village job, and `nearest_village` then measured
from the *player*: walking to another town changed which village the job meant. Now:

- **The binding keeps its world.** Work, guidance and arrival are judged in the destination's own
  dimension; the same coordinates in another world never count, and the tracker names the world to go to.
- **The vanilla fallback is pinned and bounded.** When MCA knows no village near the giver, the nearest
  `#minecraft:village` start is searched for from the giver's position at acceptance — not from wherever the
  player walks — and accepted only if it lies within the anchor's `radius` (horizontally). Its position is a
  structure locator's chunk corner, at Y 0, so it is marked *approximate*. While the search runs the quest
  says it is finding the destination; a search that finds nothing within the radius says so and retries
  every few minutes.
- **MCA can enrich, never retarget.** A vanilla-located village that MCA later takes over gains its MCA
  village id; the bound position does not move.
- **Quests accepted before 1.8.1 recover only from evidence.** `home_village` binds to the giver's village
  recorded at acceptance; `nearest_village` adopts the vanilla fallback 1.7.x recorded, or is chosen from
  the giver the next time the giver is loaded. It is never chosen from the player's surroundings. An operator
  can rebind one with `/mcaquests quest repair` (see the README).

### Where area work counts (1.8.1)

`build_near_location`, `defend_location` and the `near` of `breed_animals` / `tame_animal` count work in an
**area** around their anchor, decided by what the anchor *means* — never by the value of a coordinate:

| Anchor | Area | Why |
|---|---|---|
| `home_village`, `nearest_village`, `nearest_other_village` | a **horizontal** circle of `radius` around the bound village centre, at **any height** | A village centre's Y is not a place anyone builds: MCA's centre is an average of its buildings, and the vanilla locator's is Y 0. A village on a mountain is built at the height it stands. |
| `bed`, `workstation`, `villager`, `giver_pos`, `coords`, `townstead_building` | a **sphere** of `radius` around the point | These are real points; their height means something. |

The boundary is inclusive (a block exactly `radius` away counts) and measured block-centre to block-centre;
a kill is measured from where the foe fell. The authored `radius` is never widened. The quest log states
the rule under the objective ("within 12 blocks horizontally of the marked village centre … each new position
counts once"), and the **Show area** button on the log outlines exactly the area the server credits, with a
line above the hotbar saying whether the block you are looking at is inside. A placement or kill of the
right kind that does not count is explained once on the action bar (outside the area, already counted,
another world, destination still being found, quest paused), at most once every two seconds, and never when
the same action counted for something.

That freezing is also what makes two objectives agree. "Place six lanterns at the dock" and "place twelve
chains at the dock" in the same quest are one instruction about one dock; they share a binding, so they
cannot drift to different docks the moment a second one qualifies.

| Field | Anchor | Default | Meaning |
|---|---|---|---|
| `building_type` | `townstead_building` | **required** | The building family. `dock` covers `dock_l1` through `dock_l3`; `butcher` and `butcher_shop` are the same family. |
| `minimum_level` | `townstead_building` | `1` | Minimum registered tier. |
| `selection` | both frozen anchors | `nearest_to_giver` | Or `nearest_to_player_at_accept`. Ties break on the lower registered id, so the same world always chooses the same one. |
| `radius` | `nearest_other_village` | `2048` | How far to look. |
| `villager` | `villager`, `bed`, `workstation` | the giver | Whose home or workplace is meant. Stating it anywhere else is a load error, because it would be read by nothing. |

**Whose bed?** `bed` and `workstation` mean *the giver's* unless the anchor names somebody. That is right
for the common "walk me home", where the giver is the person being walked, and silently wrong the moment
the escortee is anyone else: through 1.5.0 the bundled "one last walk" told the player to see an ageing
parent "safely back to their bed" and sent them to the parent's child's house instead — the escort
completed, at the wrong building. So an `escort_entity` whose escortee is not the giver and whose
destination is an unowned `bed` or `workstation` is now a **load error**. Say whose it is.

If the building is demolished later the frozen position stays a perfectly good place to walk to, build at
or defend. An objective that needs the building to still be *registered* reads that live and separately.

### `source` — where a thing can be got

Any of `obtain_item`, `craft_item`, `fish_item`, `kill_entity`, `break_block`, `place_block` and
`item_delivery` may carry an optional `source`, which is what the world marker and the tracker's
direction line point at while that objective is the one the player is on.

```json
{ "type": "mcaquests:kill_entity", "entity": "minecraft:blaze", "count": 8,
  "source": { "structure": "minecraft:fortress" } }

{ "source": { "structure_tag": "mcaquests:ocean_ruins" } }
{ "source": { "biome": "minecraft:warm_ocean" } }
{ "source": { "biome_tag": "minecraft:is_ocean" } }
{ "source": { "block": "minecraft:sweet_berry_bush" } }
{ "source": { "block_tag": "minecraft:iron_ores" } }
{ "source": { "dimension": "minecraft:the_nether" } }
{ "source": { "anchor": { "anchor": "workstation" } } }
```

| Field | Meaning |
|---|---|
| `structure` / `structure_tag` | Locate the nearest generated instance. Vanilla's `/locate`. |
| `biome` / `biome_tag` | Locate the nearest matching biome. Vanilla's `/locatebiome`. |
| `block` / `block_tag` | The nearest matching block within 48 blocks, searched outward from the player and **only in loaded chunks**. For the things a village errand is actually about: wheat comes from `minecraft:wheat`, iron from `minecraft:iron_ores`. Re-checked against the world each pass and dropped the moment it stops matching, because a berry bush gets picked and a marker on empty ground is worse than none. |
| `dimension` | Point at **the way in** — the nearest lit nether portal, a portal this player has walked through before (1.9.0), or the nearest stronghold for the End, labelled as a place to search rather than a portal — and stop pointing once the player is through. Not the dimension itself, which is not a place you can walk to. With no known way in, the player is told so in words ("Find or build a Nether portal", "This mod does not know how … is entered") instead of being shown nothing. A modded dimension is routed only through a portal the player has used whose block is in the `#mcaquests:route_portals` block tag; add your mod's portal block to that tag. |
| `anchor` | Any [location anchor](#location-anchors). Use it to point at a **village**: `{"anchor": {"anchor": "nearest_village"}}` marks the nearest one, `home_village` the giver's own, `nearest_other_village` the next one along. There is no separate `village` field — the anchor language already says all three, and a second spelling would be a second thing to keep in step. |

At least one must be set, or the pack fails to load: a `source` that names nothing is a marker that
never appears with no way to find out why. When several are set, the dimension and the anchor win first,
then `block` — a berry bush twenty blocks away is a better answer than an ocean two thousand blocks
away, and far cheaper to have found — then the structure and biome searches.

**Nothing is inferred, and that is deliberate.** There is no index of where eight prismarine crystals
are, and a guess would send the player somewhere confidently wrong — worse than sending them nowhere,
because they would go. An objective with no `source` draws no marker at all and its text carries the
whole instruction, exactly as before this field existed.

**Cost.** A structure or biome `source` runs a real world search, once, on the first pass that needs it;
the answer is written into the objective's own progress and survives a restart. A search that finds
nothing is retried no more often than `guidanceSearchIntervalTicks`. Searches are shared and budgeted
server-wide, so many players and quests asking for the same fortress cost one search. Since 1.9.0 a
search that is still running, one that is waiting for room on the server's queue, one that failed and
one that genuinely found nothing are reported to the player in different words; only the last starts the
retry interval.

**Preparation comes before delivery (1.9.0).** While goods for an `item_delivery` or a
`deliver_to_villager` are still missing, its next action is *Gather N more …*, pointed at the `source`
when it has one and at nothing when it does not, with *Afterward: deliver them to …* as what follows.
Once the player carries enough, the action becomes *Deliver …* and points at somebody the hand-in will
actually accept — the same rule the hand-in itself uses for every turn-in mode. Rows of one quest that
spend the same item are counted together: two rows of eight bread each need sixteen, and the quest says so.

`visit_dimension`, `enter_structure`, `visit_biome`, `reach_location`, `defend_location`,
`build_near_location`, `escort_entity`, `talk_to_profession`, `trade_with_villager`,
`sleep_or_rest`, every `townstead_*` objective and every villager-targeted objective already
know where they are sending the player and need no `source`.

A Townstead objective points at the resident its query names, or — for the ones about the
settlement as a whole — at the giver's home village; `townstead_building_registered` points at
the nearest building of the family it asks for, and at the village when there is not one yet to
point at. `sleep_or_rest` points at the **player's own** bed, not the giver's: it is the player
who has to sleep, and sending them to somebody else's house would be a marker on a place the
quest is not about.

### `guidance` — keys, hints, suggested sources and order (1.9.0)

A quest (and a project phase) may carry a top-level `guidance` block. It sits **beside** the objectives,
never inside one, so adding, editing or removing it never changes an objective's drift fingerprint and
never pauses an accepted copy. It never changes what counts either: it is how the quest is explained.

```json
"guidance": {
  "schema_version": 1,
  "objectives": [
    { "objective": 0, "key": "enter_nether",
      "hints": [ { "translate": "mypack.guide.relay.portal" } ] },
    { "objective": 1, "key": "defeat_blazes",
      "sources": [ { "key": "fortress", "provider": "mcaquests:source_hint", "role": "suggested_source",
                     "source": { "dimension": "minecraft:the_nether", "structure": "minecraft:fortress" } } ],
      "hints": [ { "translate": "mypack.guide.relay.blazes" } ],
      "reveal": "standard" }
  ],
  "navigation_order": ["enter_nether", "defeat_blazes"]
}
```

| Field | Contract |
|---|---|
| `schema_version` | `1`. Any other version is refused with a message, and the quest loads without the block. |
| `objectives[].objective` | The objective's zero-based index, as written. Must exist. |
| `objectives[].key` | A stable name for the objective: 1–48 characters of `a-z`, `0-9`, `_`, `-`, `.`, unique within the quest or phase. Players' "follow this step" choices are saved against it, so do not reuse a key for a different objective. An objective without one is keyed by its type and index. |
| `objectives[].hints` | Up to four [text values](#text-values), shown in the quest's detail page in order and used for a villager's answers. Current quantities and names are generated by the mod; write the advice, not the numbers. |
| `objectives[].sources` | Up to four suggestions for where the objective's goods or creatures may be found, each a `key`, the `provider` `mcaquests:source_hint` (the only one), the `role` `suggested_source` (the only one) and a [`source`](#source--where-a-thing-can-be-got). Used, in order, only while the objective has no place of its own, and always labelled as a suggestion. |
| `objectives[].reveal` | `standard` (default): the place the mod resolves. `region`: the place rounded to a 96-block area to search, with no person to follow. `withheld`: no place at all — finding it is the task — and the hints are given one more at a time each time a villager is asked *Where should I go?*. A `withheld` objective must have at least one hint. Neither `region` nor `withheld` outlines the person in the world. The server's `guidanceMostExplicitReveal` caps every quest. |
| `navigation_order` | Objective keys in the order guidance recommends them. Objectives it does not name follow in declared order. **Credit stays parallel**: an objective later in the order still counts the moment its own rule is met. |

A mistake in a guidance block never refuses the quest. A block that does not parse is dropped with one
log line; one that parses but would bind a hint to the wrong objective or to none (an index that does
not exist, a key used twice, an unknown key in `navigation_order`) is dropped with a warning listed by
`/mcaquests validate`. A key with no hint, source or reveal is accepted with a quality warning. A
vanilla Nether or End structure named by a `source` without its `dimension` is warned about too, unless
the quest's guidance block names the dimension for that objective: without it the mod searches the
player's own world for a fortress that cannot be there.

A project phase takes the same block, beside its `objectives`; its keys are scoped to the phase. Its
`hints`, `reveal` and `navigation_order` apply as they do for a quest: a `withheld` or `region` step
hides or blurs the phase's work area, its sponsor or the next resident to talk to, and nobody is
outlined. `sources` are not used, because a phase's places are its own work area, sponsor and
residents; a phase that lists them is warned about when it loads.

### Why is nothing marked?

Since 1.9.0 every quest's detail page (the scroll button on its card in the quest log) has a **Why is
there no marker?** section that tells apart the player's own choices (guidance **Off**, another task
followed or recommended, the marker or tracker hidden in the client settings), a missing map mod, a
place that is unknown or still being searched for, a step that can be done anywhere, and a quest that is
paused.

For an operator, run **`/mcaquests debug guidance`**. It prints the player's guidance mode (Auto,
Following, Off) and, for every quest and followed project, the objective its next action is about, the
action, whether it can be worked on (actionable, waiting, blocked, unavailable, paused) and what is known
about where (a live person, a fixed place, an approximate area, a last-known place, a search running or
waiting its turn, nothing found, or no place needed) — so "the objective has no place attached",
"a search is still queued", "the quest is paused" and "guidance is off" can be told apart. It also lists a
reward waiting to be paid, and how many whereabouts and portals the player's quests remember.

And **`/mcaquests debug waypoints`** for the map half: which of JourneyMap and Xaero bound, which
members did not, and the result of a round-trip probe. Both mods can decline a waypoint without
throwing, and neither says so, which from inside the game is indistinguishable from having no
minimap installed at all.

### Validation & MCA limitations

- Unknown item/block/entity ids fail at load (registry-backed codecs). Radius/duration/count ranges are
  enforced by the codec. The objective validator additionally reports a `villager`/`recipient` missing
  the field its `mode` needs, a `coords` anchor without `pos`, an unknown family `relation`, a
  `trade_with_villager` setting both `villager` and `profession`, and an `enter_structure` with neither
  selector — each message names the quest and objective index.
- **`enter_structure`** ids belong to a *dynamic* registry, so they can only be checked for syntax at
  load (a warning, never a hard error); an unknown/unloaded structure simply never matches at runtime.
- **`cure_villager`** observes MCA's infection state (it latches "seen infected", then completes on the
  return to not-infected). MCA's infection/cure model is the authority; if that state is unavailable the
  objective never completes (it never crashes). Targets that are never infected can't be completed.
- **`sleep_or_rest`** implements player sleep only; "make a villager use their bed" is not implemented
  (MCA does not expose villager sleep reliably).
- **`find_missing_relative`** will not act on a relative who is deceased, is a player, is a filler ancestor
  MCA generated to pad a family tree, is already in the world, or is on any village's resident roll. Any of
  those simply pauses the objective — it never errors. In multiplayer two players searching for the same
  relative produce exactly one villager: the second spawn is refused and both complete on proximity.
- **Workstation/bed anchors** depend on the villager they name having an assigned job site / home in
  MCA; otherwise they resolve empty and the objective pauses.
- **Empty tags** (1.8.1): an objective whose block, item or entity `tag` is bound and has no members can
  never advance. It is now not offered, and a copy already accepted shows "Paused: nothing on this server is
  in …" in place of its counter, keeps its progress and resumes by itself if a datapack or mod fills the tag.
  Nothing is concluded before tags are bound. `interact_block` follows the same rule. A **structure** that
  stops existing after a quest was accepted pauses an `enter_structure` the same way; one that is registered
  but disabled by a pack's world generation still reads as present, because registration is all that can be
  seen.
- **`mcaquests:ordinary_torches`** (block tag, 1.8.1) is exactly `minecraft:torch` and
  `minecraft:wall_torch` — a torch on a wall is a different block. Soul and redstone torches are not in it.
  The bundled Torch the Dark uses it, so wall torches count.
- **`source`** ids for structures and biomes belong to *dynamic* registries, so a name this world has
  never heard of cannot be caught at load. It produces no marker rather than an error, and the quest
  still says in words where to go.

---

## Rewards

Granted after turn-in inventory validation and the completion claim guard (items insert-or-drop,
then XP, effects, loot, and MCA hearts). A broken reward is reported without preventing later
rewards; arbitrary command or add-on side effects cannot be rolled back as an inventory transaction.

| `type` | Fields | Notes |
|---|---|---|
| `mcaquests:item` | `item`, `count` (default 1), `enchantments` (optional map of enchantment id → level) | Item stack. Never scaled by config — an explicit item reward means exactly what it says. `enchantments` values are enchantment **levels**, not enchanting-table power (Sharpness I is `1`), applied exactly and then clamped by `maxRewardEnchantmentLevel` (see [CONFIG.md](CONFIG.md)). An unknown item id still fails the quest's load; an unknown *enchantment* id does not — see [Item pools](#item-pools). `minecraft:enchanted_book` stores the enchantment rather than wearing it. |
| `mcaquests:item_pool` | `entries` (non-empty list, each `item`, `count` default 1, `weight` default 1, `enchantments` optional) | One item chosen from a weighted list. See [Item pools](#item-pools). |
| `mcaquests:currency` | `min`, `max`, `difficulty` — all optional | Semantic money. See [Currency rewards](#currency-rewards). |
| `mcaquests:xp` | `amount` | XP points. Scaled by `xpRewardMultiplier`. |
| `mcaquests:xp_levels` | `levels` | XP levels. Scaled by `xpRewardMultiplier`. |
| `mcaquests:effect` | `effect`, `duration` (ticks), `amplifier` | Status effect. |
| `mcaquests:hearts` | `amount` | MCA hearts with the giver. Clamped by `min/maxHeartsReward` and scaled by `heartsRewardMultiplier`. |
| `mcaquests:loot_table` | `loot_table` (resource location) | Rolls a loot table. Requires `allowLootTableRewards` (on by default). |
| `mcaquests:command` | `command` (string) | Runs a command. **Disabled** unless `allowCommandRewards = true`. |
| `mcaquests:external_reward` | `label` (text), `amount`, `unit` (text), `state` | *(1.9.1 / 1.9.2)* A line another mod pays for an external contract ([External contracts](#external-contracts-191--192)). MCA: Quests grants nothing for it and shows its state (`reserved`, `payable`, `paid`, `waiting`, `failed`). Authored by that mod, not by datapacks. |
| `mcaquests:village_reputation` | `amount` | Adds independent mod-side reputation to the giver's village (see Progression). |
| `mcaquests:grant_title` | `title` (resource location), `scope` (`village`/`global`, default `village`) | Awards a player title (see Progression). |
| `mcaquests:capital_title` | `title` (required; one of `knight`, `lord`, `duke`, `archduke`), `female_title` (optional; a title from either half of the gendered pairs) | Grants the player a noble title in the original giver's capital. The gendered constants (KNIGHT/DAME, LORD/LADY, DUKE/DUCHESS, ARCHDUKE/ARCHDUCHESS) follow player gender (unknown → masculine), and `female_title` overrides the feminine constant. Requires `capitals.title_grants`. |
| `mcaquests:capital_chronicle` | `key` (required; a translation key), `herald` (bool, default `true`), `fallback` (optional string) | Writes a line to the original giver's capital's chronicle, rendered once on the server. The two `%s` arguments are the player and capital names. Bundled chronicle keys have an English fallback for dedicated servers; custom keys should supply `fallback` text when their client translations are unavailable there. When `herald=true`, the herald announces it; otherwise it is recorded silently. Requires `capitals.chronicle`. |
| `mcaquests:capital_villager_title` | `villager` (villager target, defaults to `self`), `title` (required; one of `knight`, `lord`, `duke`) | Raises a villager in the original giver's capital to a noble rank, using the villager's gender. `self` uses the saved giver UUID and works while unloaded; `uuid` also needs no loaded entity. Other selectors resolve at reward time relative to the original giver or saved capital. A substitute turn-in villager never becomes the recipient. Requires `capitals.villager_titles`. |

### Currency rewards

*(1.1.0)*

`mcaquests:currency` asks for *money* without naming an item. The server decides what money is (emeralds by default, or Create: Numismatics coins, **Numismatic Overhaul** coins, or any item) via `currencyProvider` — so your pack works on an economy modpack and a vanilla-ish server without being rewritten, and without depending on either currency mod. (When Numismatic Overhaul is installed, `NumismaticPurseBridge` also reads and debits coins from the player's purse during `item_delivery`, `deliver_to_villager`, `obtain_item`, and `donate_item`.)

```json
{ "type": "mcaquests:currency" }                        // range from the quest's difficulty
{ "type": "mcaquests:currency", "difficulty": "hard" }  // range from an explicit band
{ "type": "mcaquests:currency", "min": 4, "max": 9 }    // explicit range, ignores the bands
```

- With no `min`/`max`, the range comes from the difficulty band's `[rewards.currency]` config (see [CONFIG.md](CONFIG.md#rewardscurrency)).
- Each currency reward resolves its difficulty band independently: its own `"difficulty"` wins, then the parent quest's `"difficulty"`, then `medium`.
- Explicit `min`/`max` override quantity only (scaled once by `currencyRewardMultiplier`): they still pay in the resolved difficulty's item when `currencyProvider = "CUSTOM"`, never convert denominations, and never scale twice.
- Under `currencyProvider = "CUSTOM"`, servers can assign distinct items per difficulty via `easyCurrencyItem`, `mediumCurrencyItem`, and `hardCurrencyItem` (or configure a partial override such as only `hardCurrencyItem`, leaving blank tiers to inherit `customCurrencyItem`; see [CONFIG.md](CONFIG.md#rewardscurrency)).
- `min`/`max` are validated at load: negative values or `min > max` are reported by `/mcaquests validate`.

**Both the resolved item and the amount are frozen once, when the quest is accepted** (or when a project phase completes), including a skipped outcome when `currencyFallback = "DISABLE"`. Reopening the menu, reconnecting, reloading the world, changing config, or a retried turn-in packet all reuse that stored result — offers show the item icon, name, and range, while accepted quests show and pay the exact frozen item and amount. (If a stored item is later removed from the pack, `currencyFallback` applies consistently in the UI and payout; legacy saves lacking an item snapshot keep their stored amount under global `CUSTOM` rules.)

If the selected currency item is malformed, missing, or unusable (`minecraft:air`), `currencyFallback` applies directly (`EMERALDS` pays emeralds; `DISABLE` skips only that currency reward) and logs the offending key and ID once per distinct issue until reload.

### Item pools

`mcaquests:item_pool` chooses one entry from a weighted list, so a single quest can pay a themed item without every player getting the exact same one:

```json
{ "type": "mcaquests:item_pool", "entries": [
    { "item": "minecraft:iron_sword", "weight": 2, "enchantments": { "minecraft:sharpness": 1 } },
    { "item": "minecraft:iron_axe" } ] }
```

`entries` must be a non-empty list — an empty list fails the quest's load. Each entry is `item` (required), `count` (default `1`), `weight` (default `1`), and an optional `enchantments` map with the same level semantics as `mcaquests:item`'s.

**Enchantment ids resolve lazily, not at load.** Because enchantments are a datapack registry in this port, an id authored in `enchantments` (on either `mcaquests:item` or an `item_pool` entry) cannot be checked while the quest JSON is parsed — the registry does not exist yet. It parses either way; an unknown enchantment id is simply skipped when the reward is actually built (granted or previewed), logging one warning per id, and `/mcaquests validate` reports it as a warning too, without failing the quest's load. An unknown `item` id is different for `mcaquests:item`, and unchanged from 1.20.1 there: it still fails the quest's load immediately. An `item_pool` entry's `item` field does not — see below.

**The choice is rolled once, when the quest is accepted, and frozen with it** — the same rule `mcaquests:currency` follows. The offer card before acceptance shows every entry the pool could give; the accepted card and the eventual payout afterwards show only the one chosen entry, so nothing they display can diverge from what turn-in actually pays.

An entry whose `item` id is not installed is skipped rather than failing the quest's load, and logged once per id — a pool may safely name items from an optional mod. A pool left with no resolvable entry grants nothing when it is paid. This is unique to `mcaquests:item_pool`'s `item` field: a plain `mcaquests:item` with an unknown item id still fails the quest's load, unchanged.

`/mcaquests validate` additionally warns, without failing the load, when a declared enchantment does not belong on that item (an enchanted book is exempt, since it can store anything) or asks for a level above that enchantment's own maximum, and when an `item_pool` reward has no entry this install can resolve at all.

A reward that cannot be reduced to an item id and a plain count — an enchanted stack, or a roll from `mcaquests:loot_table` — goes through the same pending-reward ledger as other item rewards when the inventory is full, instead of dropping at the player's feet; it is delivered on a later tick once space frees up, exactly like an overflowing plain item reward.

**Built-in reward tiers.** The bundled pack follows a policy for its own item rewards, partly enforced by a unit test: an `easy` quest never carries an enchantment and never a tiered tool, a piece of armour, or a shield (consumables, materials and simple tools such as shears are fine); a `medium` quest sticks to unenchanted items — materials, food, or an unenchanted tool, armour piece or shield; `hard` is the only tier that may carry an enchanted item, and only when the quest is `once` or on a cooldown of at least 48000 ticks, though a hard quest may just as well give an unenchanted item; no enchantment level ever goes above 1; and a freely `repeatable` quest carries no item reward at all.

---

## Conditions

An extra gate on whether the quest is **offered**. A single condition object, which is either a leaf (`type` + fields) or a composite.

### Leaf conditions

| `type` | Fields |
|---|---|
| `mcaquests:hearts` | `min`, `max` — hearts with the prospective giver |
| `mcaquests:profession` | `professions` (list) |
| `mcaquests:biome` | biome target (`biome` or `tag`) |
| `mcaquests:dimension` | `dimension` |
| `mcaquests:giver_distance_from_any_village` | `min_distance` (default `0`) — true when the giver is at least that many blocks (horizontal) from **any** village: a vanilla or modded village structure in the [`#mcaquests:villages`](#village-structure-tag) tag, an MCA Reborn village, or an MCA Capitals capital. Does not require MCA Reborn — it falls back to a village-bell point-of-interest check and a structure scan when MCA answers nothing. Finding structure villages happens off the server thread, so the answer can be *not yet known* for a few ticks; a pending check counts as **not met**. |
| `mcaquests:time` | `period` (`DAY`/`NIGHT`) **or** `min`/`max` (day-time ticks) |
| `mcaquests:weather` | `weather` (`CLEAR`/`RAIN`/`THUNDER`) |
| `mcaquests:item_held` | item target (`item` or `tag`) |
| `mcaquests:advancement` | `advancement` (resource location) |
| `mcaquests:player_level` | `min`, `max` |
| `mcaquests:random_chance` | `chance` (0.0–1.0) |
| `mcaquests:quest_completed` | `quest` (resource location), `scope` (`global`/`giver`, default `global`) |
| `mcaquests:crime_status` | `wanted` (bool), `band` (`lawful` / `neutral` / `outlaw`), `jailed` (bool), `min_heat` (int ≥ 0) — all optional, at least one required, every present one must hold. Reads MCA: Crime; **never met without it** (1.7.1). |
| `mcaquests:quest_not_completed` | `quest` (resource location), `scope` (`global`/`giver`, default `global`) |
| `mcaquests:quest_failed` | `quest` (resource location), `scope` — true once that quest has failed (giver died / timed out) |
| `mcaquests:quest_abandoned` | `quest` (resource location), `scope` — true once the player abandoned that quest |
| `mcaquests:quest_declined` | `quest` (resource location), `scope` — true once the player turned that offer down. Declining costs nothing, so branch on it as a preference ("offer the softer version instead"), not as a punishment |
| `mcaquests:village_reputation` | `min`, `max` — raw reputation with the giver's village |
| `mcaquests:reputation_tier` | `min_tier` (required), `max_tier`, `ladder` (default `mcaquests:default`) — tier with the giver's village (see Progression) |
| `mcaquests:compat_capability` | `provider` (required), `capability` (required), `present` (bool, default `true`) | True when a registered optional-mod provider reports a capability as present (or absent, when `present: false`). Used to gate content on third-party mods: Ice & Fire, Bountiful, MCA Capitals, MCA: Mob Compatibility, and built-in facilities like Townstead. An unknown provider or capability id is simply not present — it is not a parse error, because a pack may legitimately name a provider that an add-on registers. See Optional-mod compatibility below. |
| `mcaquests:mobcompat_character` | `adapters`, `archetypes`, `actor_types`, `sub_roles`, `standings` (string lists, optional), `present` (bool, default `true`), `redeemed` (bool, optional), `surrender_stages` (string list, optional), `redeemed_by_player` (bool, optional) | True when the quest giver is bridged by MCA: Mob Compatibility (`mcamobcompat`) and matches every non-empty filter (archetype ids include `pillager`, `illager_warrior`, `illager_caster`, `illager_artificer`, `witch`, `wandering_trader`, `wandering_winemaker`, `irons_wizard`, `ribbit`, `guard_ribbit`, `kobold`, `dwarf`, `goblin`, `sea_dweller`, `guard_villager`, `recruit`, `worker`). When `redeemed` is omitted and `standings` does not explicitly list `"resident"`, already-redeemed former outlaws are excluded from active outlaw quests. `redeemed_by_player: true` restricts the offer to the player who redeemed that villager. |
| `mcaquests:capital_present` | `subject` (`"giver"`/`"player_village"`, default `"giver"`), `present` (bool, default `true`) | True when the subject's village has an ACTIVE capital. `subject=giver` checks whether the giver belongs to a capital; `subject=player_village` checks the player's village as the nearest MCA village within 128 blocks (`CapitalsQueries.VILLAGE_RESOLUTION_RADIUS`). |
| `mcaquests:capital_role` | `subject` (`"player"`/`"giver"`, default `"player"`), `role` (required; see Role names below), `capital` (`"giver"`/`"any"`, default `"giver"`), `present` (bool, default `true`) | True when the subject holds the office in the capital. `subject=player` checks whether the player holds the role in the capital (or any capital if `capital=any`); `subject=giver` checks whether the giver holds it in their own capital. A role only applies to villagers or players; `subject=player` rejects roles a player cannot hold, and `subject=giver` rejects roles a villager cannot hold. Invalid combinations are validated at load (e.g., `subject=giver role=archduke` is an error because villagers cannot hold archduke). |
| `mcaquests:capital_allegiance` | `match` (`"giver"`/`"any"`, default `"giver"`), `present` (bool, default `true`) | True when the player's declared allegiance matches the subject. `match=giver` is true when the player is sworn to the giver's capital (or that capital is absent, in which case the condition is false); `match=any` is true when the player is sworn to any capital at all. |
| `mcaquests:capital_relation` | `other` (`"any"`/`"allegiance"`, default `"any"`), `state` (list of `"peace"`, `"non_aggression_pact"`, `"alliance"`, `"truce"`, `"war"`), `present` (bool, default `true`) | True when a diplomatic relation matches the selector. `other=any` checks the giver's capital against any other capital; `other=allegiance` checks the player's declared capital (if any) against the giver's capital. The values in `state` name the relations as capitals see them (case-insensitive). |
| `mcaquests:capital_interregnum` | `present` (bool, default `true`) | True when the giver's capital's throne is currently vacant (an interregnum is open). |

> **`scope`** on the four quest-state conditions chooses whose history they read. `global` (the default)
> counts the quest across all villagers — the historical behaviour. `giver` counts only what the player did
> with the villager currently being talked to, which is how **per-villager relationship arcs** work (see
> [Quest chains](#quest-chains)).

### MCA-aware conditions

These gate a quest on the giver's **MCA Reborn** state (relationship to the player, family, age, personality, mood, village/home, health, infection). They are evaluated server-side when the quest menu is opened, and all **fail safe**: if MCA data is missing or the giver is not an MCA villager, the condition is treated as **not met** and a debug line is logged — the server never crashes. Enum-like field values are validated when the pack loads; an unknown value skips the quest with a logged error (or is a hard error when `strictJsonValidation = true`). All are **supported** unless noted.

| `type` | Fields | True when |
|---|---|---|
| `mcaquests:is_player_spouse` | *(none)* | The giver is married to the interacting player. |
| `mcaquests:relationship_state` | `states` (list, required) | The giver's relationship state is in the list. Values: `single`, `promised`, `engaged`, `married_to_villager`, `married_to_player`, `widow`. |
| `mcaquests:is_family_member` | `relation` (default `any`) | The giver is that relation **to the player** in the family tree. Values: `any`, `spouse`, `parent`, `child`, `sibling`, `grandparent`. Player-relative, and so the *opposite direction* to `related_villager_status`: the giver being the player's `child` means the player is one of the giver's parents. **This is not a gate for a `family` target** — it says nothing about whether the giver has a findable relative. |
| `mcaquests:age_group` | `groups` (list, required) | The giver's age is in the list. Values: `baby`, `toddler`, `child`, `teen`, `adult`. *(MCA has no "elder" age — see Limitations.)* |
| `mcaquests:personality` | `personalities` (list, required) | The giver's personality is in the list. Values: `athletic`, `confident`, `friendly`, `flirty`, `witty`, `shy`, `gloomy`, `sensitive`, `greedy`, `odd`, `lazy`, `grumpy`, `peppy`. |
| `mcaquests:mood` | `min`/`max` (ints) and/or `moods` (list); at least one required | The giver's mood value is within `min`/`max` **and** (if given) its mood name is in `moods`. Mood names are data-driven in MCA, so they are not checked against a fixed list. |
| `mcaquests:village_member` | `value` (bool, default `true`) | Whether the giver belongs to a home village equals `value`. |
| `mcaquests:has_home` | `value` (bool, default `true`) | Whether the giver has an assigned home equals `value`. |
| `mcaquests:health_below` | `threshold` (required, `(0,1]`) | The giver's health fraction (current ÷ max) is below `threshold`. |
| `mcaquests:infected` | `min_progress` (default `0`) | The giver's zombie-infection progress is `> 0` and at least `min_progress` (range `[0,1]`). |
| `mcaquests:related_villager_status` | `relation` + `status` (both required) | The giver has at least one relative of `relation` (`any`/`spouse`/`parent`/`child`/`sibling`/`grandparent` — the same set `"mode": "family"` targets accept) whose `status` matches. The seven statuses are listed below, and are **exactly** what a target's `require` accepts, so a quest can gate on precisely the question its objective will later ask. |
| `mcaquests:giver_distance_from_village` | `min_distance` (default `0`), `require_outside_border` (bool, default `false`) | The giver is at least `min_distance` blocks from its **home-village center** (and, when `require_outside_border`, also outside the village border). Fails safe to *not met* when the giver has no home village — so a villager standing in its own square is never offered an "escort me home" quest. The gate for lead-style escorts and "out after dark" content; pair with `time:NIGHT` via `any_of`. See `mcaquests:giver_distance_from_any_village` (Leaf conditions, above) for the "any village" variant, which does not need MCA. |

Examples:

```json
"conditions": { "type": "mcaquests:is_player_spouse" }
```

```json
"conditions": {
  "all_of": [
    { "type": "mcaquests:is_player_spouse" },
    { "type": "mcaquests:hearts", "min": 50 }
  ]
}
```

```json
"conditions": { "type": "mcaquests:related_villager_status", "relation": "child", "status": "missing" }
```

A lead-style escort is gated to "far from home, or a little out after dark" like so:

```json
"conditions": {
  "any_of": [
    { "type": "mcaquests:giver_distance_from_village", "min_distance": 80 },
    { "all_of": [
        { "type": "mcaquests:time", "period": "NIGHT" },
        { "type": "mcaquests:giver_distance_from_village", "min_distance": 24 }
    ] }
  ]
}
```

#### Relative statuses

Used by `related_villager_status`'s `status` and by a villager target's `require`. One vocabulary, so the
gate and the target cannot disagree about who is in scope.

| `status` | Means |
|---|---|
| `reachable` | **The default for a `family` target.** A real person a quest can send you to: not dead, not one of MCA's invented ancestors, not a player, and either loaded or on some village's resident roll. |
| `alive` | A real person who is not dead. Includes the missing — being missing is not being dead. |
| `nearby` | Alive and standing within interaction range of the giver. |
| `same_village` | Alive **and** on the giver's own village roll. The "alive" half matters: MCA never removes the dead from a village's resident roll, so this used to be satisfied by relatives who had died. |
| `missing` | Alive, with no body anywhere in the world and on no village's resident roll. That last part separates "genuinely vanished" from "merely outside render distance", and is what stops `find_missing_relative` spawning a duplicate of someone alive and well. |
| `dead` | Flagged deceased in the family tree, and not one of MCA's invented ancestors — a villager the game made up to pad a family tree was never alive, so mourning them is not a thing. |
| `infected` | Alive and part-way through MCA's zombie infection **right now**. Read off a loaded body, so an unloaded relative never satisfies it — which is the point: this is the gate a `cure_villager` objective about a relative needs, and a cure quest about kin nobody can see turning is a quest that cannot advance. |
| `any_known` | Anyone with a family-tree node at all, dead or invented. The old unfiltered behaviour, available to a pack that deliberately wants it. |

**Failure behavior.** A non-MCA giver, a missing/partly-loaded relationship or family graph, or any internal MCA error all evaluate to *not met* (debug-logged), never an exception. `health_below` and `related_villager_status` read live/persistent state, so a quest can appear or disappear as that state changes — reopen the menu to refresh.

**Limitations.** `age_group` does **not** support `elder`: MCA Reborn has no elder age state (its ages are baby/toddler/child/teen/adult). All MCA access is isolated behind the mod's compatibility layer; if MCA Reborn is absent these conditions simply never match. See the built-in `relations/` quests for working examples of every category.

### Village structure tag

`giver_distance_from_any_village` and the built-in `escort_entity` gate (`minEscortDistanceFromVillage`,
see [CONFIG.md](CONFIG.md)) both treat a position as "in a village" if it is inside a structure in the
`#mcaquests:villages` structure tag, an MCA Reborn village, or an MCA Capitals capital. The tag ships
containing only `#minecraft:village`, so any village-adding or village-replacing mod whose structures
already join that vanilla tag is covered without any extra setup.

For a village mod that does not join `#minecraft:village`, a pack author has two ways to extend the
gate:

- Add the mod's structure (or its own tag) to `#mcaquests:villages` with a datapack tag file at
  `data/mcaquests/tags/worldgen/structure/villages.json` (`{"values": ["somemod:hamlet"]}`). Extra
  entries are merged with the shipped ones — additive is the default when `replace` is omitted —
  unless the file sets `"replace": true`.
- List the structure or `#tag` id directly in the `extraVillageStructures` config key, which resolves
  the same way without needing a datapack. Entries that do not resolve to a real structure or tag are
  ignored rather than erroring.

### Offer groups

A villager offers three quests at a time. With a catalogue this size, plain weighted selection regularly
fills all three with variations of the same errand, and the menu stops looking like a village with things
going on.

```json
"offer_group": "townstead_need"
```

During a reroll the menu takes **at most one quest from each group** before allowing seconds. Grouping
happens *inside* a priority tier, never across tiers, so an emergency can never be crowded out by
diversity — and a quest with no `offer_group` is never excluded by this pass, so every pre-1.4.1 datapack
selects exactly as it always did.

The built-in groups are `townstead_need`, `townstead_schedule`, `townstead_work`, `townstead_life`,
`townstead_spirit`, `townstead_season`, `core_adventure` and `core_relationship`. Your own names work
just as well — the group is only ever compared against other groups, so any string that means "this kind
of quest" will do.

`offer_group` is server-only and never crosses the wire.

---

### Composites

Composites nest other conditions (any depth):

```json
"conditions": {
  "all_of": [
    { "type": "mcaquests:time", "period": "NIGHT" },
    { "not": { "type": "mcaquests:weather", "weather": "THUNDER" } }
  ]
}
```

- `{ "all_of": [ ... ] }` — every child must pass
- `{ "any_of": [ ... ] }` — at least one child must pass
- `{ "not": { ... } }` — child must fail

---

### Delivering into a villager's inventory

Both `mcaquests:item_delivery` and `mcaquests:deliver_to_villager` take an optional `destination`:

```json
"destination": { "type": "townstead_villager_inventory", "target": "giver" }
```

Without it the goods are consumed on hand-over, which is what every quest did before 1.4.0 and still the
default.

Either way, from 1.6.5 the hand-over has **two routes by default** (a third, the old right-click, is
behind `legacyInteractDelivery`) and all of them pay the same ledger: the **Deliver** button on the quest
card in the recipient's Quests menu, and MCA's own **Gift** gesture, which pays one item per gift to the
villager the quest named. Deposits are per-objective, partial hand-ins are counted, and they are **not
refunded when a quest is abandoned**. Every route, final turn-in included, takes goods only from the
hotbar and the main inventory — never worn armour, never the offhand — and prefers a plain stack over a
named or enchanted one (read from the stack's data components: no custom name, no enchantments).

With it they land in the villager's real inventory, where **Townstead lets them actually be
eaten and used** — which is what turns "bring me bread" from a token gesture into the thing that keeps
somebody alive.

**No Townstead capability is required.** The inventory belongs to MCA and the whole transfer is vanilla
container work; Townstead only supplies the reason to care. A delivery quest therefore keeps working when
Townstead is absent rather than suspending, because nothing about it has stopped being possible.

`townstead_village_storage` is **not** implemented and never parses: Townstead exposes no registered
storage API that could be written to safely, and a destination that silently ate a donation would be
worse than none.

---

## Optional-mod compatibility

Optional mods with built-in integration include **Townstead**, **Ice & Fire**, **Bountiful**, **MCA Capitals**, **MCA: Reputation** and **FTB Quests**. Content that uses them gates on the mod's availability via the `compat_capability` condition, and when the mod is absent the content is *paused* rather than *lost* — a player holding a quest that names absent content keeps it in their log, and it resumes when the mod returns.

### Conditional compatibility packs

MCA: Quests ships built-in quest and bounty content for these mods, mounted as datapacks only when their requirements are met. Requirements combine two things: a **capability probe** (is the mod and its content actually here?) and a **config switch** (does this server want our take on it?). When both are true the pack is loaded; when either is false it is skipped but can be overridden or re-authored by a datapack.

| Pack ID | Mounted when | Contents |
|---|---|---|
| `mcaquests/iafce_quests` | Ice & Fire installed with dragons, and `compat.iceandfire.enableBuiltinContent` on | Quest ids: `mcaquests:compat/iceandfire/*` — dragon, hydra and dread hunts, the Dragon Seeker trial, and netherite armor quests |
| `mcaquests/bountiful_core` | Bountiful installed with board registered, and `compat.bountiful.enableBuiltinContent` on | Quest ids: `mcaquests:compat/bountiful/*` — bounty board discovery, quest chains for contract specialties |
| `mcaquests/bountiful_iafce` | Both mods above, and `compat.bountiful.enableIceAndFirePools` on | Bounty pools and decrees for Ice & Fire hunts (not quests), fed to Bountiful's own generator |
| `mcaquests/capitals_court` | MCA Capitals installed with registry capability, and `compat.capitals.enableBuiltinContent` on | Quest ids: `mcaquests:compat/capitals/*` — court duties and succession (eight quests, two situations) |
| `mcaquests/mobcompat_quests` | MCA: Mob Compatibility installed with `character_api`, and `compat.mobcompat.enableBuiltinContent` on | Quest ids: `mcaquests:compat/mobcompat/*` — `76` quests across all 14 MobCompat character families plus surrender, redemption, rehabilitated resident quests, and branching outcomes, and `4` high-priority faction voice pools |

A pack author can override or disable a quest by creating a datapack with an identical resource path. For example, to shadow `mcaquests:compat/iceandfire/dragon_seeker_trial` (which conventionally matches its quest id), create a datapack at `data/mcaquests/mcaquests/quests/compat/iceandfire/dragon_seeker_trial.json` — the merge resolves the override by resource path (which conventionally matches the quest id), so you can shadow a built-in quest completely or copy it and vary one field. An owner's datapack wins over the mounted compat pack at the same path.

### Content that needs an optional mod is not loaded without it (1.7.0)

A quest, project or situation that **needs** Townstead or MCA Capitals is not loaded on an installation
that does not have that mod — or has it without the capability the definition reads. It is not hidden
or paused at offer time; it is absent from the registries, so nothing offers it, assigns it, seeds it as
a follow-up or opens it as a situation. `/mcaquests validate` lists how many definitions were left out
and why.

What a definition needs is **derived from its typed content**, never from its id, namespace or path:

- an objective that reads the mod (every `townstead_*` objective, a location anchored on a Townstead
  building, a `capital_role` target) — in **any** phase of a project;
- a Capitals reward (`capital_title`, `capital_chronicle`, `capital_villager_title`);
- a condition that asks the mod something, in a position the definition cannot be offered without: a
  top-level condition or phase `unlock`, or an `all_of`. An `any_of` needs only what **every** branch
  needs, and `not` of a Townstead gate is an absent-mod gate, not a requirement.

For MCA: Kingdoms: a `mcakingdoms:faction_standing` reward (turn-in waits until it is durably
written, so it is a requirement, not a side effect); a `kingdom_lifecycle`, unless it is an `offer_only`
inline gate that sets `"when_unknown": "allow"` and asks nothing about `standing`; a civic-building
binding; a `mcakingdoms:standing` or `mcaquests:institutional_service_available` condition in a
required position (under `not` it is an absent-mod gate); and `institutional_commission`. See
[MCA: Kingdoms](#mca-kingdoms).

**Townstead rewards are optional side effects** — one that cannot apply is skipped and the quest still
completes — so they never make a core quest unavailable. Needs combine with AND: a definition that needs
both mods needs both, and one that needs one never waits on the other.

**A file that names another mod's own content is excluded the same way.** A definition can use a type,
item or entity that only the other mod registers — `mcakingdoms:kingdom`, `mcaconversations:talk_about`,
an Ice & Fire item. Without that mod it cannot even be parsed. For the namespaces `townstead`,
`mcacapitals`, `mcakingdoms`, `ultima_kingdoms`, `mcareputation`, `mcaconversations`, `ftbquests`,
`iceandfire` and `bountiful` that is an exclusion, not an error, strict mode included (1.7.0). Any other
unknown namespace still fails the file, because on a server without the mod a typo and an absent mod look
the same. `mcakingdoms` and `ultima_kingdoms` are one mod (MCA: Kingdoms was Ultima Kingdoms before its
0.1.1 rename): with it installed under either id, a file naming a type the installed jar does not register
is an error you can fix, not content for a missing mod.

This is a supported outcome, never a validation error, including under `strictJsonValidation`; a
malformed file still fails as before. A chain `unlocks` or `prerequisites` entry, or a project
`follow_up`, that names excluded content is not reported as dangling. Datapack precedence is unchanged:
the file that wins the merge is the one judged, so a core-only override of a Townstead file loads, and an
override that still uses Townstead is still gated wherever it lives.

**Records already accepted are kept.** A player's quest or a village's project whose definition was left
out stays in the log, paused and named with the mod it needs; its clock stops, rewards it owes wait
instead of failing, and a follow-up it earned is seeded once the mod returns. Adding or removing a mod
needs a restart; `/reload` re-applies config and datapack changes against the mods already running.

### How missing content behaves

When a datapack or a player's active quest names an item, entity, block, or mod capability that is not available (a bounty rarity reader that is absent, an Ice & Fire creature that does not exist in this build):

- **Parsing:** The quest still loads. An item/entity/block id that is not registered is kept as written (not silently dropped) so a round-trip through the codec on a world that cannot resolve it does not lose the data.
- **Offering:** The quest is not offered to new players.
- **Active copies:** A copy a player already holds is **paused**, not removed. The objective reads as unavailable rather than broken, and the quest cannot be turned in or completed.
- **Recovery:** When the content returns (a mod is installed or re-enabled), the same save picks the quest straight back up and resumes progress.

**Related settings:**

- `compat.validation.logMissingOptionalContent` (default on) — warn when a quest names content that is not installed. Useful for development; turn off on a server that deliberately ships packs for mods it does not have.
- `compat.iceandfire.enabled` — master switch for the Ice & Fire integration. When off, all iceandfire capabilities report unavailable and gated content pauses.
- `compat.bountiful.mode` — how far the Bountiful integration goes (AUTO / DATA_ONLY / OFF). AUTO uses the full integration when Bountiful has the right hooks; DATA_ONLY reads pools and rarity but never tracks completions; OFF disables it entirely.

When naming a capability in a `compat_capability` condition, capability and provider matching is case-insensitive (`1.9.2`), and the capability id must match one listed below (e.g. `read_needs` for Townstead, or `iceandfire.fire_dragon` for Ice & Fire).

### Available providers and capabilities

The registry queried by `mcaquests:compat_capability` is populated at startup with these built-in providers. Add-ons may register additional ones. Query with `/mcaquests compat status` to see what is available in your installation.

| `provider` | Loaded when | Capabilities | Example |
|---|---|---|---|
| `mca` | MCA Reborn is installed | `villagers` (MCA villagers are bindable) | `{"type": "mcaquests:compat_capability", "provider": "mca", "capability": "villagers"}` |
| `townstead` | Townstead is installed | Data-driven; varies by configuration. Common: `read_villager`, `read_calendar`, `read_building`, `read_root`, `read_gene`, `read_needs`, `read_schedule`, `read_profession`, `read_profession_spec`, `read_skill_registry`, `read_spirit`, `mutate_needs`, `award_profession_xp`, `mutate_skills`, `dispatch_reaction`; on Townstead 0.8+ also `read_settings`, `read_careers`, `read_need_levels`, `read_work`, `observe_work`, `read_stock`, `read_hangouts`, `observe_conversations`, `record_chronicles` and `read_politics` (`1.8.2+`). | `{"type": "mcaquests:compat_capability", "provider": "townstead", "capability": "read_needs"}` |
| `iceandfire` | Ice & Fire is installed | `iceandfire.core` (at least one dragon); `iceandfire.fire_dragon`, `iceandfire.ice_dragon`, `iceandfire.lightning_dragon`, `iceandfire.myrmex` (absent from Community Edition), `iceandfire.dread_mobs`, `iceandfire.dragon_seekers`, `iceandfire.netherite_dragon_armor`, `iceandfire.netherite_hippogryph_armor`, `iceandfire.structures`, `iceandfire.brush_scales` (Community Edition only), `iceandfire.dragon_forge_blood` (Community Edition only). | `{"type": "mcaquests:compat_capability", "provider": "iceandfire", "capability": "iceandfire.fire_dragon"}` |
| `bountiful` | Bountiful is installed | `bountiful.data_pack` (our pools can be mounted), `bountiful.board_registry` (the bounty board block exists), `bountiful.cash_in_hook` (cash-ins are observable), `bountiful.read_rarity` (bounty rarity can be read), `bountiful.read_objectives` (bounty objective lists can be read). | `{"type": "mcaquests:compat_capability", "provider": "bountiful", "capability": "bountiful.cash_in_hook"}` |
| `mcacapitals` | MCA Capitals is installed | `capitals.registry`, `capitals.roles`, `capitals.player_titles`, `capitals.title_grants`, `capitals.allegiance`, `capitals.diplomacy`, `capitals.interregnum`, `capitals.chronicle`, `capitals.villager_titles`. | `{"type": "mcaquests:compat_capability", "provider": "mcacapitals", "capability": "capitals.registry"}` |
| `ftbquests` | FTB Quests is installed | `book` (FTB Quests is reachable), `progress` (reads/writes to the book are allowed). | `{"type": "mcaquests:compat_capability", "provider": "ftbquests", "capability": "progress"}` |
| `mcakingdoms` *(alias `ultima_kingdoms`)* | MCA: Kingdoms is installed | `gating`, `factions`, `civic_buildings`, `institutions`. | `{"type": "mcaquests:compat_capability", "provider": "mcakingdoms", "capability": "institutions"}` |
| `mcacrime` | MCA: Crime is installed | `wanted`, `custody`. | `{"type": "mcaquests:compat_capability", "provider": "mcacrime", "capability": "wanted"}` |
| `mcamobcompat` | MCA: Mob Compatibility is installed | `proxy_tags`, `character_api`, `actor_api`, `vanilla_outlaws`, `surrender_api` (`0.4.0+`), `surrender_events` (`0.4.0+`), plus per-mod `species.*` probes (`ribbits`, `guard_ribbits`, `kobolds`, `dwarfs_tyranny`, `goblins_tyranny`, `sea_dwellers`, `vinery`, `irons_spellbooks`, `guard_villagers`, `recruits`, `workers`). | `{"type": "mcaquests:compat_capability", "provider": "mcamobcompat", "capability": "character_api"}` |

---

## Turn-in

```json
"turn_in": { "mode": "same_profession", "professions": ["minecraft:farmer"] }
```

| `mode` (lowercase) | Meaning |
|---|---|
| `original_giver` | Only the villager who gave it (default). |
| `same_profession` | Any villager of the giver's profession. |
| `specified_profession` | Any villager in the `professions` list. |
| `any_villager` | Any MCA villager. |
| `self_complete` | Auto-completes the moment objectives are met; no hand-in. |

---

## Repeat

```json
"repeat": { "type": "cooldown", "cooldown_ticks": 24000 }
```

| `type` | Fields | Meaning |
|---|---|---|
| `cooldown` | `cooldown_ticks` | Repeatable after the cooldown (24000 ticks = 1 MC day). |
| `once` | — | Completable a single time, ever (per villager for a chain stage, per player otherwise). |
| `repeatable` | — | Available again immediately. |
| `period` | `period`, `scope`, `fallback_cooldown_ticks` | Once per Townstead calendar period. |

### Calendar-relative repeats

```json
"repeat": { "type": "period", "period": "season", "scope": "giver", "fallback_cooldown_ticks": 96000 }
```

`period` is `townstead_week`, `season` or `year`. A tick cooldown cannot express "once a season", because
a Townstead season may be three days on one server and thirty on another — so a completion records a
**token** naming the period it happened in, and the quest is eligible again exactly when the live token
differs. The token includes the calendar profile id, so switching profiles mid-world does not collide two
different definitions of spring.

Nothing here assumes four seasons, seven-day weeks or a fixed year length; every value comes from the
loaded profile. `scope` is `giver` (default) or `global`, matching cooldown scoping.

**A missing calendar never grants a second reward.** If `READ_CALENDAR` is unavailable the quest falls
back to `fallback_cooldown_ticks`, which is armed at completion alongside the token for exactly this case,
and an already-accepted calendar-bound objective suspends rather than completing on an unreadable clock.

---

## Failure & deadlines

The optional `failure` block lets a quest **expire** while it's active. A quest with no `failure`
block never fails on its own — it lives until you complete or abandon it. Failure is fully
server-authoritative and the deadline is anchored to the moment you accepted (it survives
logout/restart). A failed quest is removed from your log, grants **no** rewards, and records a
`FAILED` outcome that follow-up quests can branch on with the `mcaquests:quest_failed` condition.

```json
"failure": {
  "deadline_ticks": 12000,
  "deadline_time": 23000,
  "require_weather": "rain",
  "fail_on_giver_death": true,
  "fail_on_target_lost": false,
  "failure_hearts": -10,
  "retry_after": 24000,
  "block_retry": false
}
```

### Triggers — *why* the quest fails

Declare one or more. The first to fire wins. (A `failure` block with no trigger is a validation error.)

| Field | Type | Meaning |
|---|---|---|
| `deadline_ticks` | int (>0) | Fail this many ticks after acceptance. 24000 = 1 MC day. Best for "before it worsens" urgency. |
| `deadline_time` | int (0–24000) | Fail when the world clock next reaches this **time-of-day** after acceptance, e.g. `23000` for "before sunrise". Accepting exactly on the boundary grants a full day. Measured on the world clock, so sleeping through a night and `/time set` both advance it; `deadline_ticks` is elapsed time and neither affects it. |
| `require_weather` | `clear` / `rain` / `thunder` | The quest demands this weather; it fails the instant the weather stops matching. Pair with a `conditions` weather gate so it's only offered when the weather is right. |
| `fail_on_giver_death` | bool | Fail if the quest giver dies, regardless of the global `failQuestIfGiverDies` config. |
| `fail_on_target_lost` | bool (default `false`) | Fail if the villager an objective **bound** dies or leaves the world for good. Off by default: the standing contract is that a quest you cannot currently play is *suspended*, not taken away, so by default the objective shows a reason line instead of a counter, the deadline stops running down, the quest stays abandonable, and it resumes if they come back. Turn it on for a story that should close rather than wait. |

When both `deadline_ticks` and `deadline_time` are set, whichever runs out first wins. Time deadlines
drive the live countdown shown in the HUD tracker; weather/giver-death failures show no countdown.
Quests accepted before 1.5.1 keep the game-time `deadline_time` they were given until they are
re-accepted; only quests accepted from 1.5.1 on follow the world clock.

> **Grace window:** a quest whose objectives are already met (it's "ready to turn in") is **not**
> failed by a deadline or weather trigger — you keep your reward as long as you finish in time. Giver
> death still fails it.

### Outcome — *what happens* on failure

| Field | Type | Default | Meaning |
|---|---|---|---|
| `failure_hearts` | int | `0` | Hearts applied to the giver on failure. Negative = a relationship penalty; `0` = non-punitive. |
| `retry_after` | int (≥0) | — | Cooldown (ticks) before the quest can be offered again after a **failure**. Omit to follow the normal `repeat` rule. Pairs well with `fail_on_giver_death` — without it, losing the giver of a chain finale means restarting the arc with somebody else. Contradicts `block_retry`. |
| `block_retry` | bool | `false` | If true, the quest is locked permanently after a single failure. |

The **failure dialogue** is the giver's `failed` entry in the quest's `dialogue` map (shown as the
failure message). Add it alongside `offer` / `complete`:

```json
"dialogue": {
  "offer":    { "text": "Bring the medicine before the fever turns!" },
  "failed":   { "text": "You came too late..." }
}
```

### Recovery quests

There's no dedicated field — a recovery quest is just a normal quest gated on the failure:

```json
"conditions": { "type": "mcaquests:quest_failed", "quest": "mcaquests:cleric_urgent_medicine" }
```

It only becomes offerable after the player fails that quest. See
`cleric/urgent_medicine.json` + `cleric/urgent_medicine_recovery.json` for a worked pair.

### Validation

`/mcaquests validate` reports a `failure` block with no trigger, a `failure_hearts` magnitude past the
configured hearts clamp, and `block_retry` combined with `retry_after` (contradictory). Numeric ranges
are enforced at load time.

It also reports, as **warnings** (they never stop a server starting):

- **Empty or unknown item/block/entity tags** named by an objective. The id parses, but nothing is in the
  tag, so the objective can never advance. Template pools have been checked for this since 1.2.0; plain
  objectives now are too.
- **Biome, dimension and structure ids this world does not have** (including `#tags` that resolve to
  nothing). These live in datapack-driven dynamic registries, so they cannot be checked at load — only
  against a running world, which is what `validate` has. A quest naming one is silently unfinishable.

And as an **error** (a warning outside `strictJsonValidation`):

- A **`cure_villager` objective about a relative with no infection gate**. Conditions are evaluated at offer
  time only, so the gate is the one moment anything asks whether the kin is actually turning. Say either
  `"require": "infected"` on the villager target or
  `{"type": "mcaquests:related_villager_status", "relation": "...", "status": "infected"}`.

### Built-in examples

- `guard/dawn_defense.json` — kill 6 zombies **before sunrise** (`deadline_time`), small heart penalty.
- `cleric/urgent_medicine.json` — deliver medicine within a **tick deadline**, with a recovery quest.
- `fisherman/rain_catch.json` — fish **while it's raining** (`require_weather`); fails when the rain stops.

---

## Quest chains

The optional `chain` block turns a set of standalone quests into a **relationship arc**: one quest
unlocks the next, the UI shows "Part 2 of 4", and follow-ups can branch on whether you completed,
failed, or abandoned an earlier step. Quests with no `chain` block are unaffected.

**A quest with no `chain` can be active with only one villager at a time.** It is one job, and the progress
events credit every active copy of it, so holding "bring me ten wheat" from two farmers would have completed
and paid both from one harvest. Once the player accepts it anywhere, no other villager offers it until it is
turned in, failed or abandoned (`/mcaquests debug quest` says `ALREADY_ACTIVE (with another villager)`).
Chain stages are the deliberate exception, for the reason below.

**Arcs are per-villager.** Chain progress is tracked against the individual villager you are dealing with: a
prerequisite is satisfied only when you completed the earlier stage **with that same villager**, so the same
arc can be lived out independently with different villagers. Standalone (non-chain) quests are unaffected and
stay global. (Under the hood, `prerequisites` compile to `quest_completed` with `scope: giver`; give branch
conditions the same `scope: giver` to keep the whole arc per-villager.)

```json
"chain": {
  "chain": "mcaquests:farmer_family",
  "stage": 2,
  "stage_total": 4,
  "relationship_arc": { "text": "The Family Farm" },
  "chapter": { "text": "Breaking New Ground" },
  "prerequisites": ["mcaquests:farmer_family_1_wheat"],
  "unlocks": ["mcaquests:farmer_family_3_apprentice"]
}
```

| Field | Type | Default | Notes |
|---|---|---|---|
| `chain` | string | **yes** | Arc id grouping the stages. The villager only ever offers the **furthest unlocked** stage of a chain at once. |
| `stage` | int (≥1) | `1` | Position in the arc; drives the "Part N" label and offer ordering. Branches may share a stage number. |
| `stage_total` | int | — | Total stages, for the "Part 2 of 4" label. |
| `relationship_arc` | text | — | Arc name shown in the menu / quest log. |
| `chapter` | text | — | This stage's subtitle, shown after the part number. |
| `prerequisites` | list of quest ids | `[]` | The arc gate: every listed quest must be **completed with this villager** before this one is offered. Compiles into `quest_completed` (`scope: giver`) conditions, merged with any `conditions` block. |
| `unlocks` | list of quest ids | `[]` | Forward pointers to the quests this one leads to. Used for validation (reachability, cycle detection); the actual gating lives on the downstream quest's `prerequisites`/`conditions`. |

> **Deadlines moved.** Per-quest time limits used to live here as `chain.time_limit_ticks`. They are
> now part of the dedicated [`failure`](#failure--deadlines) block (`deadline_ticks`), which works on
> any quest — not just chains — and supports more triggers and outcomes.

### Linear vs. branching

- **Linear** chains use `prerequisites` — "must have completed the previous stage." That's the common case.
- **Branching** uses the explicit outcome conditions in a `conditions` block. A redemption quest gated on
  `{ "type": "mcaquests:quest_failed", "quest": "...", "scope": "giver" }` only appears after the player fails
  that quest **with this villager**; a "no hard feelings" follow-up can use `mcaquests:quest_abandoned`. Add
  `"scope": "giver"` so the branch stays per-villager like the prerequisites (omit it for the old global
  behaviour). To let two branches converge on the same finale, gate the finale with `any_of` over the
  `quest_completed` (`scope: giver`) of each branch (leave `prerequisites` empty and list it in each branch's
  `unlocks` so validation still sees it as reachable).

### Offer priority & weight bonuses

Two optional top-level fields shape *which* eligible quest a villager offers (both work on any quest, not just
chains):

- **`priority`** (int) groups offers into tiers. A villager fills its offer slots from the highest tier down,
  so a higher-priority quest is shown ahead of lower ones. Unset, a chain continuation (stage > 1) defaults to
  tier 1 and everything else to tier 0 — an in-progress arc is preferred over unrelated standalone offers. Set
  `priority` to override (including `0` to opt a continuation out of the default preference).
- **`weight_bonus`** is a list of `{ "when": <condition>, "amount": <int> }`. Each entry adds `amount` to the
  quest's `weight` when its condition holds, so an offer grows likelier as a relationship deepens, as MCA
  hearts rise, or as earlier stages are completed (`quest_completed` with `scope: giver`). `amount` may be
  negative to make a quest rarer.

```json
"priority": 2,
"weight_bonus": [
  { "when": { "type": "mcaquests:hearts", "min": 50 }, "amount": 10 },
  { "when": { "type": "mcaquests:quest_completed",
              "quest": "mcaquests:mapmaker_expedition_1_survey", "scope": "giver" }, "amount": 5 }
]
```

Selection stays deterministic and server-authoritative — the same player/villager/day always yields the same
offers. Within a tier the weighted draw uses each quest's effective weight (base `weight` plus matching
bonuses, floored at 1).

### Validation

`/mcaquests validate` reports chain problems in two tiers, each naming the quest, chain, field, and referenced
id. **Errors** (these also block load when `strictJsonValidation` is on): unknown or disabled
`prerequisites`/`unlocks`/condition targets, a blank chain id, `stage` below 1, `stage` above `stage_total`,
a quest listing itself, a later stage nothing can reach, circular `prerequisites` or `unlocks`, and impossible
gates (requiring a quest to be both completed and not-completed). **Warnings** (reported but never fatal):
inconsistent `stage_total` across a chain, two non-branching quests sharing a stage (they'd be offered
together), an `unlocks` pointer the target never references back, and a branch gated on a quest that can never
fail. Fix and `/mcaquests reload`.

`/mcaquests debug villager` lists every chain stage the nearest villager could give and why each is offered /
eligible / locked / hidden / completed / on cooldown; `/mcaquests debug quest <id>` prints the full gate
checklist and per-villager progress for one quest — use these to trace a stuck arc.

The five built-in arcs under `data/mcaquests/mcaquests/quests/chains/` — `farmer_family` (linear),
`guard_safety` and `jobless_friendship` (branching), `librarian_knowledge`, and `mapmaker_expedition` (a
branching arc that also shows `priority`, `weight_bonus`, and a `failure` deadline with `retry_after`) — are
complete worked examples; copy one as a starting point.

---

## Quest templates

A **template** turns one quest file into many concrete quests: instead of hand-writing 30 near-identical
"bring me X crops" quests, you declare *variable pools* and reference them from the objectives, rewards,
and dialogue with `{placeholders}`. When a villager offers the quest, the server picks one concrete value
per variable and substitutes them in. Add a `template` block and move the objectives/rewards inside it:

```json
{
  "id": "mcaquests:template_farmer_crop_request",
  "giver": { "professions": ["minecraft:farmer"] },
  "title": { "translate": "mcaquests.quest.template_farmer_crop_request.title", "with": ["{crop_name}"] },
  "dialogue": {
    "offer": { "text": "The market's hungry for {crop_name}. Could you bring me {count} of them?" }
  },
  "template": {
    "variables": {
      "crop":  { "kind": "item", "ids": ["minecraft:wheat", "minecraft:carrot", "minecraft:potato"] },
      "count": { "kind": "int", "min": 8, "max": 20, "per_player_level": 0.5, "limit": 48 }
    },
    "objectives": [
      { "type": "mcaquests:item_delivery", "item": "{crop}", "count": "{count}", "consume": true }
    ],
    "rewards": [
      { "type": "mcaquests:xp", "amount": "{count}" }
    ]
  }
}
```

### How resolution works

- Values are chosen **at offer time**, server-side, and are **deterministic per villager per day** — the
  same villager offers the same concrete quest all day, so what you see on the board is what you accept.
- On accept, the chosen values are **frozen onto the active quest** and persisted. They never reroll for
  that copy — through logout, death, dimension change, villager unload, or server restart — until the quest
  is completed, failed, or abandoned. Different players (or the same quest accepted on another day) get
  their own independent roll.
- Resolution is **server-authoritative**: the client only renders the already-resolved card.

### Variable kinds

Every variable has a `kind` discriminator.

| `kind` | Pool fields | Resolves to | Notes |
|---|---|---|---|
| `item` / `block` / `entity` | `ids` (list) and/or `tags` (list) | one registry id | `ids` + all `tags` members are merged, de-duplicated, and sorted; one is picked. |
| `biome` / `dimension` | `ids` (list) and/or `tags`† | one registry id | Dynamic registries — ids are format-checked at load and re-checked against the live world. `dimension` has no tags. |
| `int` | `min`, `max`, optional `per_player_level`, `per_heart`, `limit` | one integer | Base value uniform in `[min, max]`, plus `per_player_level × player level` and `per_heart × giver hearts`, clamped to `limit`. |
| `text` | `options` (list of [text values](#text-values)) | one phrase | For dialogue/title flavor only; never substituted into objective/reward JSON. |

† `biome` tags are expanded from the live world at offer time. `dimension` does not support tags.

### Placeholders

- In **objective/reward JSON**, a string that is *exactly* `"{var}"` is replaced by that variable's value:
  a registry id becomes its id string (`"{crop}"` → `"minecraft:wheat"`), an `int` becomes a JSON number
  (`"count": "{count}"` → `"count": 12`). The existing objective/reward codecs then parse the result, so
  every objective, reward, and target field works unchanged.
- In **dialogue, titles, and objective summaries**, `{var}` inserts the value and `{var_name}` inserts the
  registry object's translated display name (`{crop_name}` → "Wheat"). Translation keys are preserved: a
  `title`/dialogue line may use `"translate"` with a `"with": ["{count}", "{crop_name}"]` list so the
  sentence stays translatable. Use `{{` and `}}` for literal braces.
- The reserved token **`{player}`** inserts the player's MCA character name (the name set in MCA's
  character-creation screen), falling back to their Minecraft username when MCA is absent or no name was set.
  It works in the dialogue, title, and chain arc/chapter text of **any** quest — not just templates — and
  cannot be shadowed by a template variable named `player`. Being dialogue-only, `{player}` is never
  substituted into objective/reward JSON. Example: `"offer": { "text": "Well met, {player}! Could you help me?" }`.
  Because hand-authored (non-template) `text` dialogue now runs through this same placeholder pass, the
  `{{`/`}}` escapes apply to it too (a literal `{{` renders as `{`), and a `"with"` list on a hand-authored
  `"translate"` line is now filled in rather than ignored.

### Validation

`/mcaquests validate` reports template problems, each naming the quest and field: registry `ids` that don't
exist, `tags` that are empty/unknown, `{placeholders}` that reference no declared variable, a template
variable named `player` (which would shadow the reserved `{player}` token — rename it), and substituted
objective/reward JSON that fails to parse. The reserved `{player}` token is exempt from the
declared-variable check. Empty pools also **fail safe at runtime** — the offer is simply skipped (with a
debug log) rather than crashing. Under `strictJsonValidation` these become hard errors.

The five built-in templates under `data/mcaquests/mcaquests/quests/templates/` (farmer crop request, guard
mob cull, fisherman catch, librarian knowledge, cartographer survey) are complete worked examples — copy one
as a starting point.

---

## Progression: reputation tiers & titles

*(spec 0.7.0; gated by `enableReputationTiers`, on by default.)*

Every village carries an independent mod-side **reputation** value, raised by the `village_reputation`
reward (on quests and projects). **Reputation tiers** put named, ordered thresholds on top of that value,
and players can earn **titles** as they climb.

### Reputation tier ladders

Define a ladder in `data/<ns>/mcaquests/reputation_tiers/<name>.json`. The id `mcaquests:default` is the
ladder used by the UI and by any `reputation_tier` condition that omits `ladder`; ship your own
`default.json` to override the built-in one.

```json
{
  "tiers": [
    { "id": "stranger",     "threshold": 0,   "name": "Stranger" },
    { "id": "acquaintance", "threshold": 25,  "name": "Acquaintance" },
    { "id": "friend",       "threshold": 75,  "name": "Friend" },
    { "id": "honored",      "threshold": 150, "name": "Honored",  "grants_title": "mcaquests:honored_of_village" },
    { "id": "revered",      "threshold": 300, "name": "Revered",  "grants_title": "mcaquests:revered_of_village" }
  ]
}
```

- `threshold` is the **inclusive minimum** reputation for the tier. Tiers must **strictly ascend**, and the
  lowest threshold must be `<= 0` so every value maps to a tier (validated; invalid ladders are skipped).
- `grants_title` (optional) auto-awards a village-scoped title the first time a village reaches this tier.

Gate a quest on a tier with the `reputation_tier` condition:

```json
{ "type": "mcaquests:reputation_tier", "min_tier": "friend" }
```

### Titles

A title is just a resource location. Award one with the `grant_title` reward:

```json
{ "type": "mcaquests:grant_title", "title": "mcaquests:village_friend", "scope": "village" }
```

`scope` is `village` (attached to the giver's village; no-op if no village resolves) or `global`. Titles
work even without a definition (the id is displayed), but you can supply a display name and scope in
`data/<ns>/mcaquests/titles/<name>.json`:

```json
{ "name": "Friend of the Village", "scope": "village" }
```

Players see their reputation, tiers, and titles in the **Journal** (Open Journal keybind, or the button in
the Quest Log). `/mcaquests reputation get|set|add|tiers` and `/mcaquests title grant|list|clear` help with
testing; `/mcaquests validate` warns about `grant_title` rewards with undefined titles and `reputation_tier`
conditions naming unknown tiers.

---

### Large item payouts

Item and currency rewards preserve their full calculated amount while sharing a limit of 16 immediate
stacks per player per game tick. Any remainder is saved on the player and announced in chat. While the player is alive,
up to 16 stacks of queued rewards are inserted into available inventory space each second; make
room to collect the rest. The queue survives logout and respawn, and keeps rewards for an absent
item registry ID until the owning mod returns. Ordinary small payouts retain their existing
inventory/drop behavior.

Pending project rewards also keep the original instance identity, anchor dimension, and frozen
payout. Missing definitions or unreadable saved entries are retained for recovery. Restoring
content can make those entries deliverable again; a later reset or retry cannot claim ownership
of a newer snapshot that was saved for an earlier instance.

## Village projects

A **project** is a shared, multi-stage community goal that several players contribute to at once.
Unlike a quest — whose progress lives on the individual player — a project's progress is **shared**:
items donated, mobs killed, and blocks placed are banked into one common pool stored in the world
save, so the whole server (or village, or family) works toward the same objective. Projects are a
separate system layered alongside quests; **existing quests are unchanged** and pre-0.4.0 worlds load
without conversion.

Projects are data-driven, in their own folder:

```
data/<namespace>/mcaquests/projects/**/*.json
```

One project per file; the file path is cosmetic — a project's identity is its `id` field. After
editing, run `/reload` (or `/mcaquests reload`); inspect with `/mcaquests project list`,
`/mcaquests project info <id>`, and `/mcaquests project validate`. Use **your own namespace** (not
`mcaquests`) for custom projects, exactly as with quests.

When a project is available, eligible **sponsor** villagers gain a **View Project** button in their
MCA interaction menu — the sponsor menu surfaces the active phase's `offer`/`in_progress` dialogue and
lets players donate or report progress. Individual quests stay visually simple; only sponsors of an
available project show the extra button.

### Top-level fields

| Field | Type | Required | Default | Notes |
|---|---|---|---|---|
| `id` | resource location | **yes** | — | Unique project id, e.g. `mcaquests:well_repair`. |
| `enabled` | bool | no | `true` | `false` removes the project from selection. |
| `weight` | int (>0) | no | `1` | Relative odds of being surfaced when several projects are eligible. |
| `title` | text | no | — | Inline title or a `translate` key. See [Text values](#text-values). |
| `category` | string | no | — | Free-form tag (e.g. `infrastructure`, `defense`), for your own grouping. |
| `scope` | string **or** object | **yes** | — | Who shares the progress. See [Scope](#scope). |
| `sponsor` | object | no | any adult villager | Which villagers offer the project. See [Sponsor](#sponsor). |
| `conditions` | object | no | none | Gate on whether the project is available at all. Reuses the **existing** quest [condition tree](#conditions). |
| `reputation` | object | no | all `0` | Mod-side village reputation deltas. See [Reputation](#reputation-deltas). |
| `follow_up` | resource location | no | none | Another project id seeded in the **same scope** when this one completes. |
| `failure` | object | no | none | Shared project deadlines, weather and sponsor-loss rules; see below. |
| `phases` | array | **yes** | — | One or more phases, run **in order**. Non-empty. See [Phases](#phases). |

### Scope

`scope` declares **who shares one project's progress**. It is either a bare string or an object:

```json
"scope": "village"
```

```json
"scope": { "scope": "profession", "professions": ["minecraft:librarian"], "fallback_radius": 64 }
```

| Field | Type | Default | Notes |
|---|---|---|---|
| `scope` | enum | — | One of the five values below. |
| `professions` | list of resource locations | — | Only meaningful for the `profession` scope — restricts which professions share the goal. |
| `fallback_radius` | int | config `defaultScopeFallbackRadius` (64) | Used to find/anchor a village when MCA village data is unavailable. |

| Scope | Progress shared by | MCA data needed |
|---|---|---|
| `player` | a single player | no |
| `villager` | one villager (and everyone who helps it) | no |
| `family` | a villager's lineage | **yes** — uses a derived lineage id (see [MCA compatibility](#mca-compatibility)) |
| `profession` | all villagers of the listed `professions` in the village | **yes** |
| `village` | the whole village | **yes** — uses MCA's stable village id (anchor fallback) |

When a scope needs MCA data that isn't present, the project simply **never becomes available** (it
fails safe — it never crashes).

### Sponsor

The `sponsor` block controls **which villagers offer** the project and what happens if the offering
villager dies. Omit it for "any adult villager".

```json
"sponsor": {
  "professions": ["mca:guard"],
  "required_count": 1,
  "adult_only": true,
  "pinned_sponsors": ["<uuid>"],
  "on_death": "transfer"
}
```

| Field | Type | Default | Notes |
|---|---|---|---|
| `professions` | list of resource locations | empty = **any** adult villager | Villager professions that may sponsor. |
| `required_count` | int | `1` | Desired sponsor count displayed on the project card; contributions are allowed before it is reached. |
| `adult_only` | bool | `true` | Children never sponsor when `true`. |
| `pinned_sponsors` | list of UUIDs | — | Specific villagers that always sponsor (by UUID). |
| `on_death` | enum | config `defaultSponsorDeathBehavior` (`pause`) | What happens when the sponsor dies: `fail`, `pause`, `transfer` (hand off to another eligible villager), or `turn_in_to_village`. |

### Shared failure and retry rules

Projects accept the [failure fields](#failure--deadlines) used by quests, with shared-project
semantics. `deadline_ticks`, `deadline_time`, and `require_weather` are checked before accepting
contributions and while polling active projects. The clock starts when the instance is created;
an older save without a failure clock starts one on its first eligible check. A completed final
phase is protected from a subsequent deadline check.

`fail_on_giver_death` and `fail_on_target_lost` refer to the project's bound sponsors: the death of
any bound sponsor fails the shared instance when either option is enabled. Otherwise,
`sponsor.on_death` controls loss of the last sponsor. Failure records the terminal state once,
applies `failure_hearts` between participants and sponsors (banking offline hearts), applies
`reputation.on_fail`, fires the project failure event, and notifies online participants.

`retry_after` permits a fresh instance after that many ticks; omission permits an immediate
fresh attempt. `block_retry` prevents retry. This differs from individual quests, whose omitted
`retry_after` follows their repeat rule. Old failed project records without a retry timestamp
remain terminal rather than being unexpectedly restarted by an upgrade. A new attempt does not
inherit contributions or redirect rewards owed by the old instance.

Paused instances, missing definitions or dimensions, changed scopes, disabled projects, and unavailable
required integrations freeze deadline time. Restore the original definition or capability to
resume. `follow_up` and `unlock` reward targets must have the same scope as their source project.

### Reputation deltas

Independent **mod-side village reputation** changes, applied as the project progresses. All default `0`.

```json
"reputation": { "on_phase_complete": 2, "on_project_complete": 8, "on_fail": 0 }
```

| Field | Type | Default | When applied |
|---|---|---|---|
| `on_phase_complete` | int | `0` | Each time a phase finishes. |
| `on_project_complete` | int | `0` | When the final phase finishes. |
| `on_fail` | int | `0` | When the project fails. |

This reputation is also testable from any condition tree (quest **or** project) via the new
[`mcaquests:village_reputation`](#village-reputation-condition) condition.

### Phases

`phases` is a non-empty array that runs **in order**: a phase is entered only after **every earlier
phase completes**. Each phase has its own dialogue, shared objectives, shared rewards, and an optional
extra unlock gate.

| Field | Type | Required | Notes |
|---|---|---|---|
| `key` | string | no | Optional label, e.g. `gather_stone`. |
| `dialogue` | object | no | Map of state → [text](#text-values). The sponsor menu shows `offer` and `in_progress`. |
| `objectives` | array | yes¹ | The phase's shared objectives — see [Project objectives](#project-objectives). |
| `rewards` | array | no | Shared rewards granted when the phase completes — see [Shared rewards](#shared-rewards). |
| `unlock` | object | no | An **extra** [condition tree](#conditions) that must pass before this phase is entered (on top of "prior phase done"). |

¹ A non-final phase normally has objectives; the last phase may be a reward-only "payoff" phase.

### Project objectives

Project objectives are **distinct from quest objectives** — they track **shared** progress banked into
the project's pool, not a single player's inventory or kill count. **Quest objective types such as
`mcaquests:item_delivery` are not valid in a project** (different progress model) — use
`mcaquests:donate_item` instead. Targets accept **either** a concrete id **or** a `tag`, as elsewhere.

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:donate_item` | `item` or `tag`, `count`, `per_player_cap` (default `0`) | A player donates items to the sponsor; the stack is **consumed immediately** and banked into the shared pool. `per_player_cap` (`0` = unlimited / config default) caps one player's total contribution. |
| `mcaquests:project_kill_entity` | `entity` or `tag`, `count`, `border_margin` (def `0`, max `64`) | Kills inside the project's village/scope, banked into the pool. |
| `mcaquests:project_place_block` | `block` or `tag`, `count`, `border_margin` (def `0`, max `64`) | Blocks placed inside the scope during this phase, one credit per block position. |
| `mcaquests:project_talk_to_profession` | `profession` (resource location), `count` | Talk to that many **distinct** villagers of a profession: a resident of the project's village counts wherever you meet them, anyone else inside the village. |
| `mcaquests:townstead_building_project` | `building_type` (required), `minimum_level` (def `1`), `count` (def `1`) | *(optional [Townstead](TOWNSTEAD.md))* The village has that many buildings of the family at the tier. **Polled**, not banked: it reads the village's real building registry, so it is satisfied by whoever raises the dock, and it un-satisfies if the dock is lost. |
| `mcaquests:townstead_spirit_project` | `spirit` (optional), `points_delta` **or** `target_tier`, `baseline` (`phase` default, or `project`) | *(optional Townstead)* The village's Townstead spirit has grown — by so many points, or up to a tier outright. `points_delta` is measured from a reading taken **when the phase opens** (`baseline: "phase"`) or **when the project began** (`baseline: "project"`, 1.7.0), so spirit the village already had does not count. |
| `mcaquests:townstead_workforce_project` | `professions` (list, required), `minimum_tier` (def `1`), `count` (def `1`), `profession_policy` (`listed` default, or `any_progressive`), `career_scope` (`current` default, or `any_acquired`), `count_mode` (`high_water` default, `current_roster` or `distinct_trained`), `last_known_max_age_days` (def `0`) | *(optional Townstead)* That many residents of the village reach **Townstead career rank** `minimum_tier` — Townstead's work rank, not the vanilla trading level. `listed` counts only the trades named; `any_progressive` (1.7.0) counts any trade whose Townstead track reaches the tier, and the list becomes an example. `career_scope` and `count_mode` (1.8.2) say which of a resident's careers count and whether the count is a high-water mark, the residents qualified now, or distinct residents trained during the project; see [TOWNSTEAD.md](TOWNSTEAD.md). |
| `mcaquests:townstead_work_project` | `profession`, `verb`, `object`, `count` (required), `unit` (`work_events`), `systems` | *(optional Townstead 0.8+, 1.8.2)* The village's own residents finish that many units of matching work while the phase is open. Credited by Townstead's work reports, once each however many players watch; records no contributors. |
| `mcaquests:townstead_stock_project` | `item` **or** `tag`, `minimum_count` (required), `hold_ticks` (def `20`), `reset_on_false` (def `true`) | *(optional Townstead 0.8+, 1.8.2)* The village's recognised storage holds at least that many for the hold. Observed, never taken; a zero or unloaded reading pauses rather than resets. |
| `mcaquests:townstead_resident_wellbeing_project` | `minimum_observed` (def `3`), `minimum_fraction` (0–1), `hunger_min`, `energy_min`, `hold_ticks`, `last_known_max_age_days` (def `0`) | *(optional Townstead)* Enough of the village has been fed and rested for long enough. `minimum_observed` stops a one-resident village trivially satisfying a fraction. `last_known_max_age_days` (Townstead 0.8+) additionally counts a fresh-enough last-known record of an unloaded resident; `0` (default) counts only loaded residents. |

The `townstead_*` project objectives are **polled** rather than contributed to: they read village state on the project sweep instead of banking a player's donation. The exception is `townstead_work_project` (1.8.2), which is credited by Townstead's own work reports and banks no donation either. A project that uses one in **any** phase is Townstead content, and since 1.7.0 it is **not loaded at all** without Townstead — see [Content that needs an optional mod](#content-that-needs-an-optional-mod-is-not-loaded-without-it-170). See **[TOWNSTEAD.md](TOWNSTEAD.md)**.

**Where positional work counts (`border_margin`, 1.7.0).** A village-bound project tests a placement or a
kill against MCA's own village border: the box spanned by the village's **registered buildings**. With
the default margin of `0` that box is all there is, and a defensive wall or a road around the village
lies outside it by construction. `border_margin` widens it by that many blocks for that one objective —
the bundled wall, road and defence projects use `32`, the margin MCA itself uses to decide a player is
in the village. Credit, the **Show build area** outline on the project card and the operator diagnostics
all use the same test. For a project with no village behind it the area is a radius around its
anchor, frozen when the instance starts. Blocks placed before the phase began do not count, and
breaking and re-placing a counted block does not count it twice.

### Shared rewards

A shared reward **wraps an existing quest reward** and adds a `target` — who receives it when the phase
completes:

```json
{ "reward": { "type": "mcaquests:item", "item": "minecraft:emerald", "count": 3 }, "target": "contributors" }
```

| `target` | Receives |
|---|---|
| `contributors` (default) | Players who helped **this** phase. |
| `all_participants` | Everyone who ever helped the project. |
| `sponsor_village` | The village — used for reputation rewards. |
| `top_contributor` | The single biggest helper of the phase. |

The wrapped `reward` may be **any existing quest reward type** (`item`, `xp`, `xp_levels`, `hearts`,
`effect`, `loot_table`, `command`) — all with the same config safety gates (command rewards are off
unless `allowCommandRewards` **and** `allowProjectCommandRewards` are enabled; loot tables need
`allowLootTableRewards`) — **or** one of these new reward types:

| `type` | Fields | Notes |
|---|---|---|
| `mcaquests:hearts_with_sponsor` | `amount` | MCA hearts with the sponsor villager. |
| `mcaquests:hearts_with_participants` | `amount`, `include_residents` (bool, default `false`) | MCA hearts with the participants (and, optionally, village residents). |
| `mcaquests:village_reputation` | `amount` | Mod-side village reputation. Also valid as a **normal quest reward**. |
| `mcaquests:unlock` | `target` (project resource location) | Seeds another project in the same scope. |

### Village reputation condition

A new condition usable in **either** a quest **or** a project condition tree — it tests the **giver's
village reputation**:

```json
{ "type": "mcaquests:village_reputation", "min": 10, "max": 50 }
```

Both `min` and `max` are optional bounds. It composes inside `all_of`/`any_of`/`not` like any other leaf.

### Shared storage & multiplayer

- **Shared progress** lives in world save data (`<world>/data/mcaquests_projects.dat`), keyed by
  *(project id, scope, scope-identity)*. It survives logout, death, dimension change, villager
  unload/reload, chunk unload, and server restart. Pre-0.4.0 worlds load cleanly — the file is created
  on first need. The format is **save-compatible and additive**.
- **Any eligible player** may contribute. Contributions are **atomic and server-authoritative**: items
  are validated and consumed server-side, then banked, then synced to clients. Duplicate reward claims
  and packet-spam are prevented (one-shot per-phase reward distribution plus a contribution rate
  limit, `projectContributeMinIntervalTicks`). Per-player contribution is tracked for the
  `contributors` and `top_contributor` targets.
- **Reward distribution** happens **once**, when a phase completes. Online recipients are paid
  immediately; offline players' non-hearts rewards are **queued and delivered on next login**; hearts
  destined for unloaded villagers are queued via MCA. Reward order respects the existing config clamps
  (hearts scaling/min/max, etc.).
- **Sponsor surfacing / anti-flood.** A project is offered by eligible sponsor villagers (by
  profession). With `oneSponsorPerProjectPerDay` (default `true`), only **one deterministically chosen
  villager per village** offers a given project per day, so a town doesn't flood you with the same
  request.

### MCA compatibility

- The `family`, `profession`, and `village` scopes require MCA relationship/village data.
- **Village identity** uses MCA's stable village id; if MCA village data is unavailable it falls back
  to an **anchor** (the sponsor villager plus the scope's `fallback_radius`).
- **Family scope** uses a derived **lineage id** — the minimum UUID over the villager's ancestors. This
  is a heuristic that groups a *lineage*, not strictly a single household.
- When required MCA data is missing, the project simply **never becomes available** (fails safe, never
  crashes).

### Project config keys

Projects add a `projects` block to the common config plus two client keys (full reference in
[CONFIG.md](CONFIG.md)):

| Key | Default | Notes |
|---|---|---|
| `enableVillageProjects` | `true` | Master switch for creating and advancing projects — offers, contributions and phase advancement. It does not stop delivery of rewards already owed: a banked FTB-claim reward (reputation, hearts, titles) still pays out on login while this is off. A pending project-phase reward is held rather than paid until it is turned back on. |
| `defaultScopeFallbackRadius` | `64` | Default `fallback_radius` for anchoring a village. |
| `defaultSponsorDeathBehavior` | `PAUSE` | Default `sponsor.on_death`. |
| `oneSponsorPerProjectPerDay` | `true` | Only one villager per village offers a given project per day. |
| `projectOffersPerVillager` | `1` | How many projects a single villager surfaces at once. |
| `projectContributeMinIntervalTicks` | `5` | Per-player contribution rate limit. |
| `defaultPerPlayerContributionCap` | `0` | Default `donate_item` `per_player_cap` (`0` = unlimited). |
| `allowProjectCommandRewards` | `false` | Gates `command` rewards inside projects (also needs `allowCommandRewards`). |
| `maxConcurrentProjectsPerScope` | `8` | Cap on simultaneously active projects sharing a scope. New projects only — one already under way is never hidden by a lowered cap. |
| `showProjectTrackerHud` *(client)* | `true` | Show the project tracker HUD. |
| `projectTrackerMaxEntries` *(client)* | `3` | Max project entries shown in the HUD. |

### Commands

| Command | Op level | Purpose |
|---|---|---|
| `/mcaquests project list` | 2 | List loaded projects and their state. |
| `/mcaquests project info <id>` | 2 | Show a project's phases, scope, and progress. |
| `/mcaquests project debug <id>` | 2 | Explain why a project is/isn't available from the nearest villager. |
| `/mcaquests project pending <player>` | 2 | List a player's undelivered rewards, including any held after repeated delivery failures. |
| `/mcaquests project pending <player> retry` | 3 | Clear the delivery attempt counts and retry — immediately if the player is online, on next login otherwise. |
| `/mcaquests project validate` | 3 | Re-run project validation and report problems. |
| `/mcaquests project instances <id>` | 2 | List every instance of a project, numbered, with its village, dimension, phase and revision. |
| `/mcaquests project instance <id> <n> info` | 2 | Diagnose one instance: key, geometry, dependencies, and per objective its target, evidence, baselines and state (in progress / blocked / paused / not observed). Read-only. |
| `/mcaquests project instance <id> <n> recheck` | 2 | Run exactly the periodic sweep for that one instance and refresh open menus. Pays nothing it has not earned and resets nothing. |
| `/mcaquests project instance <id> <n> skip [normal_rewards]` | 3 | **Preview** moving that one instance past its current phase. Without `normal_rewards` the phase is settled without payout; with it, the phase's normal rewards are paid once. Prints a token. |
| `/mcaquests project instance <id> <n> reset` | 3 | **Preview** removing that one instance. Prints a token. |
| `/mcaquests project instance <id> <n> rebaseline <objective> <value>` | 3 | **Preview** setting a `townstead_spirit_project` objective's starting value. Prints a token. |
| `/mcaquests project instance <id> <n> rebase` | 3 | **Preview** accepting a current phase that a datapack edit changed; each count stays at its position and nothing is paid, reset or re-counted (1.7.0). Prints a token. |
| `/mcaquests project instance <id> <n> rebind anchor\|village` | 3 | **Preview** moving an instance whose MCA village no longer exists to its anchor, or to the MCA village now within 64 blocks of the anchor, with its progress and owed rewards. Never merges into another instance (1.7.0). Prints a token. |
| `/mcaquests project confirm <token>` | 3 | Apply a previewed repair. A token is single-use, belongs to whoever previewed it, expires after a minute, and is refused if the instance changed since. Logged. |
| `/mcaquests project reset <id>` | 3 | Remove the instance of a project — only when exactly one exists; otherwise it refuses and lists them. `reset <id> all` previews removing every one. |
| `/mcaquests project advance <id>` | 3 | Move a project past its phase without rewards — only when exactly one instance exists; `advance <id> all` previews advancing every one. |

### Validation

At load, projects are validated; problems are listed by `/mcaquests project validate`, and with
`strictJsonValidation = true` hard errors abort the load. Checks include:

- **Errors:** unknown scope / objective / reward type ids (codec), no `phases`, a `follow_up` or `unlock`
  pointing at an unknown/disabled project or an incompatible scope, and circular `follow_up` chains.
- **Warnings:** a non-final phase with no objectives, an MCA-dependent scope while MCA isn't loaded, a
  `command` reward while disabled, a `sponsor_village` target with no village, and a
  `top_contributor`/`contributors` target on an objective-less phase.

### Built-in examples

Six worked projects ship under `data/mcaquests/mcaquests/projects/` — copy one as a starting point:

| File | Scope | Sponsor |
|---|---|---|
| `guardhouse_stockpile.json` | `village` | guard |
| `library_restoration.json` | `profession` (librarian) | librarian |
| `festival_preparation.json` | `village` | any |
| `well_repair.json` | `village` | mason |
| `after_raid_recovery.json` | `village` | guard |
| `missing_villager_search.json` | `family` | any |

**Village scope** — the mason rallies the town to fix the well (donate stone, then rebuild), based on
the built-in `well_repair.json`:

```json
{
  "format_version": 1,
  "id": "mypack:well_repair",
  "scope": { "scope": "village", "fallback_radius": 64 },
  "sponsor": { "professions": ["minecraft:mason"], "on_death": "transfer" },
  "title": { "text": "Repair the Village Well" },
  "category": "infrastructure",
  "reputation": { "on_project_complete": 10 },
  "phases": [
    {
      "key": "gather_stone",
      "dialogue": {
        "offer": { "text": "The well's run dry — bring stone and buckets and we'll set it right." },
        "in_progress": { "text": "How are we doing on that stone?" }
      },
      "objectives": [
        { "type": "mcaquests:donate_item", "item": "minecraft:stone", "count": 64 },
        { "type": "mcaquests:donate_item", "item": "minecraft:bucket", "count": 2 }
      ],
      "rewards": [
        { "reward": { "type": "mcaquests:xp", "amount": 30 }, "target": "contributors" }
      ]
    },
    {
      "key": "rebuild",
      "dialogue": {
        "offer": { "text": "Now lay the brickwork around the shaft." },
        "in_progress": { "text": "Mind the masonry — almost there." }
      },
      "objectives": [
        { "type": "mcaquests:project_place_block", "block": "minecraft:stone_bricks", "count": 8 }
      ],
      "rewards": [
        { "reward": { "type": "mcaquests:hearts_with_participants", "amount": 10 }, "target": "all_participants" },
        { "reward": { "type": "mcaquests:item", "item": "minecraft:emerald", "count": 4 }, "target": "top_contributor" },
        { "reward": { "type": "mcaquests:village_reputation", "amount": 5 }, "target": "sponsor_village" }
      ]
    }
  ]
}
```

**Profession scope** — the librarians restore their library (donate texts, then catalogue them),
based on the built-in `library_restoration.json`. The `professions` list scopes the shared progress to
that trade:

```json
{
  "format_version": 1,
  "id": "mypack:library_restoration",
  "scope": { "scope": "profession", "professions": ["minecraft:librarian"] },
  "sponsor": { "professions": ["minecraft:librarian"], "on_death": "pause" },
  "title": { "text": "Restore the Library" },
  "category": "culture",
  "conditions": { "type": "mcaquests:village_reputation", "min": 5 },
  "reputation": { "on_project_complete": 6 },
  "phases": [
    {
      "key": "gather_texts",
      "dialogue": {
        "offer": { "text": "Our shelves are bare — bring paper and books." },
        "in_progress": { "text": "Every page helps. Keep them coming." }
      },
      "objectives": [
        { "type": "mcaquests:donate_item", "item": "minecraft:paper", "count": 64 },
        { "type": "mcaquests:donate_item", "item": "minecraft:book", "count": 16 }
      ],
      "rewards": [
        { "reward": { "type": "mcaquests:xp", "amount": 30 }, "target": "contributors" }
      ]
    },
    {
      "key": "catalogue",
      "dialogue": {
        "offer": { "text": "Now help the librarians catalogue it all." },
        "in_progress": { "text": "So much to sort — thank you." }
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

## Situations (the Living Village)

*(spec 0.8.0; gated by `enableSituations`, on by default.)*

A **situation** is a transient, village-shared condition opened by something that happens in the world
(a raid, a death, an infection, missing kin, famine, nightfall). While it is open it surfaces a
**dynamic, time-limited quest offer** on eligible nearby villagers, then **resolves** with a
success/failure/cleared outcome that moves village reputation. Situations are server-authoritative,
persisted in the world save, and survive restart.

Define one in `data/<ns>/mcaquests/situations/<name>.json`:

```json
{
  "id": "mcaquests:after_raid_recovery",
  "scope": "village",
  "duration_ticks": 9600,
  "cooldown_ticks": 48000,
  "trigger": { "type": "mcaquests:raid" },
  "outcomes": {
    "success": { "reputation": 18 },
    "failure": { "reputation": -12 },
    "cleared": { "reputation": 0 }
  },
  "offer": {
    "weight": 12,
    "giver": { "professions": ["mca:guard"], "adult_only": true },
    "title": { "text": "Drive Them Back" },
    "dialogue": {
      "offer":   { "text": "The raid is upon us! Cut down the attackers — six of them, quickly!" },
      "ready":   { "text": "They're breaking! You've saved us." },
      "complete":{ "text": "The village still stands because of you." },
      "failed":  { "text": "We lost too much before help came." }
    },
    "objectives": [ { "type": "mcaquests:kill_entity", "entity": "minecraft:zombie", "count": 6 } ],
    "rewards":    [ { "type": "mcaquests:hearts", "amount": 25 } ]
  }
}
```

### Top-level fields

| Field | Default | Meaning |
| --- | --- | --- |
| `id` | (required) | Unique id. The offer reuses the quest lifecycle under a synthetic id `mcaquests:situation/<ns>/<path>`. |
| `enabled` | `true` | Set `false` to ship a definition without activating it. |
| `scope` | `village` | Who surfaces the offer / where the outcome lands: `village`, `villager` (the focal one), or `family` (an MCA lineage). |
| `duration_ticks` | `24000` | How long the situation stays open. The accepted quest's deadline is anchored to this, so the HUD countdown and failure machinery apply automatically. |
| `cooldown_ticks` | `24000` | Per-village cooldown before this definition can open again there. |
| `trigger` | (required) | What opens it (see below). |
| `outcomes` | none | `success` / `failure` / `cleared`, each `{ "reputation": <int>, "hearts": <int> }` (both default 0). Reputation goes to the giver's village; hearts go to the focal villager (scopes `villager`/`family`). |
| `offer` | (required) | The dynamic quest body (see below). |

### Triggers

The `"type"` field selects the trigger, exactly like objectives/conditions/rewards. Detection is
player-proximity-driven (villages near players are scanned periodically) plus event-driven on death.

| Type | Fields | Fires when |
| --- | --- | --- |
| `mcaquests:raid` | — | A raid is active at the village. Closes as **cleared** if the raid ends first. |
| `mcaquests:villager_death` | `relation` (default `any`) | A village resident dies. `relation` narrows **who may raise it**: with `child`, only a villager who lost a child offers the situation. Every death still opens it — the village has lost someone either way. |
| `mcaquests:infection` | `min_progress` (0–1, default 0) | A resident's zombie-infection reaches the threshold. |
| `mcaquests:missing_kin` | `relation` (default `any`) | A resident has a missing relative of that relation. Narrowing it means the situation fires **only** for that kind of loss — `child` will not open on a missing spouse. |
| `mcaquests:low_food` | `threshold` (default 16) | Edible items in the chests recorded by the village's MCA `storage` buildings drop from above `threshold` to at or below it, seen on two consecutive complete scans. Food in MCA's tax queue is not counted. Only a complete reading counts: if a recorded chest is unloaded, missing, replaced or half of a broken double chest, the scan is skipped. The baseline is saved with the storage's identity, and it is reseeded rather than compared when the storage changes or after a long gap. Fresh worlds, villages without a `storage` building and reorganised chests therefore do not trigger it. Closes as **cleared** if food recovers above `threshold`. |
| `mcaquests:night` | `require_full_moon` (default false) | Nightfall in the village. |
| `mcaquests:villager_stranded` | `minimum_distance`, `hold_ticks`, `require_night` | A resident is far outside their village after dark. |
| `mcaquests:hostiles_near_home` | `count`, `radius`, `hold_ticks` | Hostile mobs gather near a resident's bed. |
| `mcaquests:townstead_need` | `need` (required), `minimum_fraction` (0–1) | *(optional [Townstead](TOWNSTEAD.md))* That share of the village has crossed into a need crisis. Banded: it closes only once the village recovers past a margin (`needCrisisHysteresis`), so a village sitting on the line does not flap the same famine on and off. |
| `mcaquests:townstead_collapse` | *(none)* | *(optional Townstead)* A resident has collapsed. |
| `mcaquests:townstead_profession_tier` | `profession` (optional), `minimum_tier` | *(optional Townstead)* A resident **rises** to that tier. Edge-triggered from a persisted baseline, so an already-master blacksmith never fires it. |
| `mcaquests:townstead_spirit` | `spirit` (optional), `minimum_tier`, `from_classification`, `to_classification`, `transition_only` | *(optional Townstead)* The village gains a spirit tier, or its dominant character changes. |
| `mcaquests:townstead_building` | `building_type` (optional), `minimum_level` | *(optional Townstead)* A matching building is newly registered or upgraded. |
| `mcaquests:townstead_calendar_transition` | `transition` (`week`/`season`/`year`), `from`, `to` | *(optional Townstead)* The Townstead calendar turns over. |
| `mcaquests:townstead_life_transition` | `transition` (`canonical_stage`/`life_stage`/`senior`), `from`, `to` | *(optional Townstead)* A resident crosses a life-stage threshold. |
| `mcaquests:townstead_schedule_disruption` | `minimum_observed`, `minimum_fraction`, `hold_ticks` | *(optional Townstead)* A village stops keeping to its routine. |
| `mcaquests:capital_interregnum` | `sovereign` (`"any"`/`"villager"`/`"player"`, default `"any"`) | *(optional [MCA Capitals](CAPITALS.md))* A capital's throne becomes vacant. `sovereign=any` (default) fires when anyone held it; `sovereign=villager` fires only when a villager held it; `sovereign=player` only when a player was the sovereign. |
| `mcaquests:capital_war` | *(none)* | *(optional MCA Capitals)* A capital declares war on another capital (diplomatic state changes to WAR). Fires once per pair of capitals per cycle. |

### The `offer` block

The offer is the body of a quest: it accepts the same `weight`, `title`, `giver`, `dialogue`,
`objectives`, `rewards`, `turn_in`, `template`, `conditions`, and offer-shaping (`priority`,
`weight_bonus`, `difficulty`, `offer_group`) fields a normal quest does. It has no `id` and no `chain`.
A situation always *opens* on its signal; its scope, its giver gate and its `conditions` decide which
villager is allowed to be the one who asks. A `dialogue.failed` line is shown if the situation fails.

Objectives resolve relative to the giver, just like ordinary NPC/village objectives — **or** relative to
the villager the situation is about, with `{ "mode": "situation_focus" }`. Prefer the latter whenever the
situation names someone: "cure your relative" asked of any adult in the village is a different quest from
"cure the villager who is actually infected".

**Situation offers pass the same gates static quests do**, as of 1.4.3: conditions, cooldowns, repeat
rules, the already-satisfied check, and the check that the villager an objective names actually exists.
Before that they were appended to the offer pool *after* the static filter chain and skipped all of it.

### Resolution

- **Success** — the first player to complete the offer resolves the situation: its `success` outcome is
  applied and it stops being offered. (Other players' rewards for their own copies are unaffected.)
- **Failure** — the deadline expires: the `failure` outcome is applied and any still-active copies fail.
- **Cleared** — the underlying condition lifts on its own (raid ends, food recovers): the `cleared`
  outcome is applied, usually neutral.

### Throttling

`maxConcurrentSituationsPerVillage` caps how many are open in one village at once; `cooldown_ticks`
(per definition) and `situationGlobalCooldownTicks` (per village) space them out. Suppressed openings
are logged. `maxSituationOffersPerMenu` caps how many a single villager surfaces; situation offers
otherwise compete with static quests, defaulting above them via `situationDefaultPriority`.

### Commands

`/mcaquests situation list` (loaded definitions + open instances), `info <id>`, `debug` (open
situations for the nearest villager's village), and `validate` (op 3) report problems from the last load.

---

## FTB Quests integration (optional)

*(1.0.0; requires the optional [FTB Quests](https://www.curseforge.com/minecraft/mc-mods/ftb-quests-forge) mod — see [FTBQUESTS.md](FTBQUESTS.md) for the full guide, including the ten FTB-side task types and three FTB-side reward types you can use inside an FTB Quests book.)*

Three conditions, one objective, and one reward let your **datapack** quests read and write **FTB Quests book** progress. They're registered whether or not FTB Quests is installed — a datapack using them loads and validates identically either way, they just always fall back to their documented default when FTB Quests can't be consulted.

### Conditions

| `type` | Fields |
|---|---|
| `mcaquests:ftbq_quest_completed` | `quest` (FTB hex id), `when_missing` (`not_met`/`met`, default `not_met`) |
| `mcaquests:ftbq_chapter_completed` | `chapter` (FTB hex id), `when_missing` |
| `mcaquests:ftbq_task_completed` | `task` (FTB hex id), `when_missing` |

The id is FTB Quests' own 16-hex-digit code string (regex `#?[0-9a-fA-F]{1,16}`, leading `#` tolerated) — copy it straight out of the FTB editor. `when_missing` is the result used whenever the real answer can't be checked (FTB Quests absent, the integration disabled in config, the id not resolving to anything in the loaded book, or any internal failure) — `not_met` for "bonus content gated behind the book", `met` (usually paired with `not`) for "catch-up content hidden once the book is done".

```json
{ "type": "mcaquests:ftbq_quest_completed", "quest": "1A2B3C4D5E6F7081", "when_missing": "not_met" }
```

### Objective — `mcaquests:ftbq_complete_quest`

| Field | Default | Meaning |
|---|---|---|
| `quest` | (required) | FTB hex id. |
| `already_complete` | `satisfy` | `satisfy` — an FTB quest already done before accept satisfies this objective on the first check. `block_offer` — additionally hides the offer once the linked FTB quest is done (desugars into an implicit `not(ftbq_quest_completed)` condition). |
| `display_name` | *(none)* | Optional `QuestText` naming the FTB quest in the objective line; falls back to a generic line naming the raw hex id. |

If FTB Quests isn't installed, any quest using this objective is skipped at load (lenient mode, logged) rather than being offered unsatisfiable; strict mode treats it as a load error.

### Reward — `mcaquests:ftbq_progress`

| Field | Values |
|---|---|
| `action` | `complete_task`, `complete_quest`, `reset_task` |
| `id` | FTB hex id of the target task/quest |

Gated by the `allowFtbqProgressRewards` config option (on by default) — when disabled, the reward's description still renders on the card, but claiming it silently does nothing.

### Example

```json
{
  "id": "mypack:archivist_bonus",
  "giver": { "professions": ["minecraft:librarian"], "min_hearts": 20 },
  "dialogue": { "offer": {"text": "You finished the Ancient Tome chapter? Then you're ready for this."}, "...": "..." },
  "conditions": { "all_of": [
      { "type": "mcaquests:ftbq_chapter_completed", "chapter": "0123456789ABCDEF", "when_missing": "not_met" } ] },
  "objectives": [ { "type": "mcaquests:ftbq_complete_quest", "quest": "1A2B3C4D5E6F7081",
      "display_name": {"text": "the Librarian's Challenge"}, "already_complete": "block_offer" } ],
  "rewards": [ { "type": "mcaquests:hearts", "amount": 30 },
               { "type": "mcaquests:ftbq_progress", "action": "complete_task", "id": "F00DF00DF00DF00D" } ]
}
```

`/mcaquests ftbq validate` flags an `id` that doesn't currently resolve as a **warning** (not an error) in this direction too — datapacks legitimately reference FTB book content that hasn't been built yet. See [FTBQUESTS.md](FTBQUESTS.md#commands) for the full command reference.

---

## Townstead integration (optional)

*(1.4.0+; requires the optional [Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead) mod,
version range `[0.7.5,0.9)`, reflective binding verified against **0.7.6** and **0.7.7**, and typed `api.v1`
binding verified against **0.8.1+1.21.1** — see [TOWNSTEAD.md](TOWNSTEAD.md) for the
full guide, including the bundled quests, projects and situations, the capability model, and what
happens to a save when Townstead is removed.)*

Townstead gives MCA villagers **needs** (hunger, thirst, energy), a **shift schedule**, **profession
tiers**, **learned skills** and **ancestry**, and gives villages a **spirit** — a character built from
what they have built and who lives there. This integration turns all of that into things a quest can
read, wait for, and change: eight conditions, fourteen objectives, six project objectives, five rewards,
eight situation triggers, Chronicle recording (`data/<ns>/mcaquests/townstead_chronicles/` +
`data/<ns>/chronicle_event/`), and a delivery destination.

**They are registered whether or not Townstead is installed**, so a datapack using them parses and
validates identically either way. What changes is the answer: with Townstead absent every
`townstead_*` condition is **not met** (so the content is never offered), every `townstead_*` reward
no-ops, and an already-accepted quest **suspends** — it keeps its progress and its frozen baselines,
stays abandonable, stops counting down towards its deadline, and resumes exactly where it was if
Townstead comes back. Nothing fails and nothing is lost.

**Open every Townstead quest with `townstead_available`.** It is the gate that makes all of the above
true, and without it your content will be offered to players who cannot complete it.

```json
{ "type": "mcaquests:townstead_available", "capabilities": ["READ_VILLAGER", "READ_NEEDS"] }
```

Capability names are case-insensitive; one that is not a real capability **fails the reload** rather
than quietly gating on nothing. `/mcaquests compat townstead status` lists what bound on this server.

### The query

Four of the types below share one query language — a `source`, a dot `path` into it, an `operator`, and
a `value`:

| Field | Default | Meaning |
|---|---|---|
| `source` | (required) | `villager`, `calendar`, `building`, `spirit`, `root`, `gene` |
| `target` | `giver` | `giver`, `bound`, `related`, `nearest`, `village_any` |
| `path` | (required) | Dot path into the source; max 128 characters and 8 segments |
| `operator` | (required) | `eq`, `ne`, `lt`, `lte`, `gt`, `gte`, `contains`, `in`, `matches`, `exists` |
| `value` | (required except `exists`) | A JSON primitive, or an array for `in` |
| `missing` | `false` | The answer when the source, target, path or capability cannot be read |

Numbers compare by value; strings compare case-insensitively; `matches` is a full-match regex compiled
at load, so a broken expression fails the reload rather than a quest. **`missing` defaults to `false`**
on purpose: an unreadable hunger value must make content *ineligible*, not read as "starving" and start
handing out famine quests.

Useful paths: `needs.hunger` (0–100), `needs.thirst` / `needs.quenched` / `needs.energy` (0–20),
`needs.fatigue` (0–20, **lower is more rested**), `needs.collapsed`, `schedule.currentActivity`
(`work`/`meet`/`rest`/`idle`), `schedule.onSchedule`, `professionId`, `professionLevel`,
`professionXp`, `lifeStage`, `senior`, `heritage.<root id>`.
`/mcaquests compat townstead snapshot` prints a nearby villager using these exact paths, so its output
pastes straight into a condition.

### Conditions

| `type` | Fields |
|---|---|
| `mcaquests:townstead_available` | `capability` **or** `capabilities` (list) |
| `mcaquests:townstead_value` | the query fields above |
| `mcaquests:townstead_building` | `building_type` (required), `minimum_level`, `count`, `minimum_size` |
| `mcaquests:townstead_spirit` | `spirit`, `minimum_points`, `minimum_tier`, `classification`, `primary`, `minimum_share` |
| `mcaquests:townstead_skill` | `target`, `skill` (required), `has` (bool, default `true`) |
| `mcaquests:townstead_profession_track` | `target`, `profession`, `minimum_max_tier`, `minimum_remaining_xp`, `missing` |
| `mcaquests:townstead_faction` | `kinds`, `minimum_legitimacy`, `bands`, `missing` (`1.8.2+`, needs `READ_POLITICS`) |
| `mcaquests:townstead_authority` | `capability` (required), `allowed`, `missing` (`1.8.2+`, needs `READ_POLITICS`) |

`building_type` matches a **canonical family**, including documented aliases (`butcher` / `butcher_shop`),
unless an explicit tier suffix is requested (`dock_l1` matches tier 1 docks only, without blurring into
`dock_l2`). When a village or dimension census is unreadable, `townstead_building` and `townstead_spirit`
evaluate to three-valued `UNKNOWN` under `not`, `all_of`, and `any_of` — so negating `townstead_building`
never treats an unreadable settlement or missing home as offer permission. On `townstead_spirit`, points
and share are per-spirit when `spirit` names one and village-wide when it does not.

### Objectives

| `type` | Fields | Meaning |
|---|---|---|
| `mcaquests:townstead_state` | query fields, `hold_ticks` (def `0`), `reset_on_false` (bool, def `true`) | Hold a value true for a stretch — "keep them rested until morning". |
| `mcaquests:townstead_change` | query fields, `direction` (required, `increase`/`decrease`), `amount` (required), `minimum_final`, `maximum_final`, `baseline_on_accept` (bool, def `true`) | Move a value from where it started. |
| `mcaquests:townstead_profession_progress` | `target`, `profession` (optional), `xp_delta` **or** `target_xp` **or** `target_tier`, `require_current_profession` (bool, def `true`) | Advance a trade. Leave `profession` out to mean *whatever they practise*, frozen at accept. |
| `mcaquests:townstead_building_registered` | `building_type` (required), `minimum_level`, `count`, `minimum_size`, `require_new_or_upgraded` (bool, def `true`) | Get something built. |
| `mcaquests:townstead_spirit_progress` | `spirit` (optional), `points_delta` **or** `target_tier` | Grow a village's character. |
| `mcaquests:townstead_healthy_residents` | `minimum_observed`, `minimum_fraction`, `hunger_min`, `thirst_min`, `energy_min`, `require_not_collapsed`, `hold_ticks`, `last_known_max_age_days` (def `0`) | Keep a whole village well. `last_known_max_age_days` (Townstead 0.8+) additionally counts a fresh-enough last-known record of an unloaded resident; `0` (default) counts only loaded residents. |
| `mcaquests:townstead_schedule_streak` | `target`, `activity`, `required_shifts` (required), `minimum_coverage`, `require_on_schedule`, `reset_on_miss` | Work whole shifts across days. |
| `mcaquests:townstead_player_career` | `career` (required), `xp_delta` / `target_xp` / `target_tier`, `require_acquired` | Advance the player's own career (`1.8.2+`). |
| `mcaquests:townstead_work_completed` | `target`, `profession`, `verb`, `object`, `count` (required), `unit`, `after_acceptance`, `systems` | Count completed worker jobs (`1.8.2+`). |
| `mcaquests:townstead_order_configured` | `item`, `mode`, `minimum_target`, `require_unpaused`, `profession` | Verify a worksite production order is configured (`1.8.2+`). |
| `mcaquests:townstead_stock` | `scope`, `item` or `tag`, `minimum_count` (required), `hold_ticks`, `reset_on_false` | Observe village storage stock held over `hold_ticks` (`1.8.2+`). |
| `mcaquests:townstead_need_band` | `target`, `need` (required), `bands` (required), `require_enabled`, `hold_ticks`, `reset_on_false` | Keep a need within a two-sided comfort band (`1.8.2+`). |
| `mcaquests:townstead_hangout_visit` | `target`, `venue`, `count` (required) | Completed hangout visits (`1.8.2+`). |
| `mcaquests:townstead_villager_conversation` | `target`, `topic`, `outcome`, `count` (required) | Villager-to-villager conversations completed (`1.8.2+`). |

**Baselines are frozen once, when the quest is accepted**, and stored with the quest — including
dimension-and-village scope (`K_VILLAGE` + `K_VILLAGE_DIMENSION`) and building baseline entries (`K_BASELINE_SCHEMA = 2`)
for `townstead_building_registered` (rejecting acceptance when no readable baseline can be taken, saving an
explicit empty baseline in a readable 0-building village, excluding pre-existing qualifying entries until
legitimately upgraded, and automatically recognising finished/expanded entries or read-only verified
Townstead `0.7.x` synthetic enclosures/docks). That is what makes "raise their hunger by 40" mean *forty from
where they were when you took the job* rather than forty from wherever they happen to be at the moment of the
check — and it is why a quest survives a Townstead absence without silently re-basing itself on resume.
`townstead_spirit_progress` (`target_tier` honours named `spirit`), `townstead_healthy_residents`,
`townstead_resident_wellbeing_project`, and `townstead_schedule_streak` pause rather than resetting holds or
baselines when the contracted village is unreadable, while `build_near_location` objectives anchored to
`townstead_building` retain bounded post-acceptance placements (`K_BUILD_PENDING`) until the site binds. Both
`townstead_building_project` and `townstead_building` situation triggers share canonical alias/tier matching
and order-independent per-village building snapshots (preserving negative synthetic IDs and in-place upgrades).

### Rewards

| `type` | Fields | Notes |
|---|---|---|
| `mcaquests:townstead_needs` | `target`, `need` (required), `mode` (`delta`/`target`, def `delta`), `amount` (required) | Always clamped to that need's own range, and they differ (hunger `100`, thirst/quenched/energy `20`). Gated by `needRewardsEnabled`. |
| `mcaquests:townstead_profession_xp` | `target`, `profession` (required), `amount` (required), `respect_daily_cap` (bool, def `true`) | Bypassing the cap needs **both** `respect_daily_cap: false` here **and** `allowUncappedProfessionXp` in config — a datapack alone should not undo a server's progression pacing. Gated by `professionXpRewardsEnabled`. |
| `mcaquests:townstead_skill` | `target`, `skill` (required), `forget` (bool), `force` (bool) | Teaching an already-known skill is a **success that changes nothing**, not a failure. `force` skips prerequisites and also needs `allowUncappedProfessionXp`. Gated by `skillRewardsEnabled`. |
| `mcaquests:townstead_reaction` | `target`, `task` (required), `phase` | Purely cosmetic. Quest, project and situation lifecycle reactions already play automatically; this is an *extra* flourish. Gated by `reactionsEnabled`. |
| `mcaquests:townstead_player_career_xp` | `career` (required), `amount` (required), `respect_daily_cap` (bool, def `true`) | Grants career XP directly to the player (`1.8.2+`). |

By default a Townstead reward that cannot be applied is **skipped and the quest still completes** — the
player has already done the work, and trapping them with a finished quest they can never hand in is
worse. Set `rewardFailureBlocksCompletion` to reverse that.

### Delivering goods that arrive

`mcaquests:item_delivery` takes an optional `destination`:

```json
{ "type": "mcaquests:item_delivery", "item": "minecraft:bread", "count": 8,
  "destination": { "type": "townstead_villager_inventory", "target": "giver" } }
```

The bread goes **into that villager's inventory**, where Townstead lets them actually eat it, instead of
being destroyed on hand-over. The transfer is all-or-nothing: if it will not fit, the turn-in is refused
with a message rather than half-completing. `target` accepts the same values as a query target.

*(`townstead_village_storage` is **not** implemented — Townstead exposes no registered storage API that
can be written to safely — and the parse error names it explicitly so nobody has to find out the hard
way.)*

### Example

```json
{
  "id": "mypack:a_proper_supper",
  "difficulty": "easy",
  "giver": { "professions": ["minecraft:farmer"] },
  "dialogue": { "offer": {"text": "I have not eaten since the fields flooded."}, "...": "..." },
  "conditions": { "all_of": [
      { "type": "mcaquests:townstead_available", "capabilities": ["READ_NEEDS", "MUTATE_NEEDS"] },
      { "type": "mcaquests:townstead_value", "source": "villager", "target": "giver",
        "path": "needs.hunger", "operator": "lte", "value": 30 } ] },
  "objectives": [
      { "type": "mcaquests:item_delivery", "item": "minecraft:bread", "count": 6,
        "destination": { "type": "townstead_villager_inventory", "target": "giver" } },
      { "type": "mcaquests:townstead_change", "source": "villager", "target": "giver",
        "path": "needs.hunger", "direction": "increase", "amount": 30, "minimum_final": 60 } ],
  "rewards": [ { "type": "mcaquests:hearts", "amount": 10 },
               { "type": "mcaquests:townstead_reaction", "target": "giver", "task": "eat" } ]
}
```

Both halves of that are real: the bread physically arrives, and the objective waits for Townstead's own
simulation to register that they ate it. Neither is a stand-in for the other.

---

## MCA: Reputation integration (optional)

*(requires the optional [MCA: Reputation](https://www.curseforge.com/minecraft/mc-mods/mca-reputation) mod)*

Three conditions read the player's standing, public profile and the giver's opinion within the MCA: Reputation system. They are registered whether or not MCA: Reputation is installed — a datapack using them parses and validates identically either way, and they simply never match when the mod is absent or the data cannot be read, except where a condition lets you author that case yourself (`profile`'s `on_unavailable`).

### Conditions

| `type` | Fields | True when |
|---|---|---|
| `mcareputation:has_incident` | `incident` (resource location, optional), `status` (list of strings, optional), `tags` (list of strings, optional), `known_to_giver` (boolean, optional), `negate` (boolean, optional) | A deed on the player's public record with the giver's village matches the selector. |
| `mcareputation:villager_opinion` | `min_tier` (string, optional), `max_tier` (string, optional), `basis` (string or list, optional) | The giver's personal opinion of the player sits in the tier band and rests on how they came by it. |
| `mcareputation:profile` | `scope` (`community` / `giver`, optional), `recognition` (object with `min`/`max`, optional), `min_recognition_tier` (string, optional), `facets` (map, optional), `allow_partial_history` (boolean, optional), `on_unavailable` (`deny` / `allow`, optional) | The player's public profile — how widely they are known here, and what they are known for — satisfies every clause. Requires MCA: Reputation 0.6.0 or later. |

#### `has_incident` — public deeds on the village record

The giver's **village** has recorded a deed on the player's account that matches your selector.

```json
{
  "type": "mcareputation:has_incident",
  "incident": "mcareputation:villager_assaulted",
  "status": ["active", "apologized"],
  "known_to_giver": true
}
```

Fields:
- `incident` (optional): A specific incident kind, e.g. `mcareputation:villager_assaulted`. Omit to match any incident.
- `status` (optional list): Incident statuses to match. Valid values are `active`, `apologized`, `atoned`, `forgiven`, `disproven`, `expired` (case-insensitive). Omit to match any status.
- `tags` (optional list): Incident tags to match. Omit to match any tags.
- `known_to_giver` (optional boolean, default false): Only count incidents the quest giver actually knows about.
- `negate` (optional boolean, default false): Invert the condition — the deed must not match the selector.

Without MCA: Reputation, nothing is recorded and the condition is never met — the same honest degradation the complementary `villager_opinion` condition makes.

#### `villager_opinion` — what the giver personally thinks

The **giver themselves** holds an opinion of the player that differs from the village record. A villager who was directly involved in something (`involved` basis) is less swayed by village standing than one who only heard about it (`hearsay`). The five tiers ordered on the default Quests ladder are: `stranger`, `acquaintance`, `friend`, `honored`, `revered`.

```json
{ "type": "mcareputation:villager_opinion", "min_tier": "friend", "max_tier": "revered", "basis": ["involved", "witnessed"] }
```

Fields:
- `min_tier` (optional): Minimum tier for the condition to pass.
- `max_tier` (optional): Maximum tier.
- `basis` (optional): A single basis string or a list, case-insensitive. Values: `involved` (directly involved), `witnessed` (saw it happen), `hearsay` (heard from someone else), `none` (no knowledge yet). Matches only opinions resting on one of these bases.

Without MCA: Reputation, or without a build of MCA: Reputation that includes the per-villager opinion API, the condition is never met — answering "yes" to a question nobody can answer would have villagers reacting to things they never witnessed. (**PORT:** as of 1.7.0 this condition is live on the NeoForge line: MCA: Reputation's 1.21.1 builds carry the opinion API, Quests compiles against it directly, and it is gated on the `opinionEnabled` capability rather than on a reflective probe.)

#### `profile` — how well known, and known for what

*(1.7.0; needs MCA: Reputation **0.6.0** or later)*

A village's **public profile** of a player is two separate things: **recognition**, how widely they are known here, and **facets**, what they are known *for*. Neither is liking — an infamous murderer can be as recognised as a revered hero, so `recognition` asks "have they heard of you", not "do they approve of you". For approval use `mcaquests:reputation_tier` (the village's view) or `mcareputation:villager_opinion` (this villager's view).

```json
{
  "type": "mcareputation:profile",
  "scope": "giver",
  "recognition": { "min": 15 },
  "facets": {
    "mcareputation:reliability": { "min": 20, "min_evidence": 2 }
  },
  "allow_partial_history": false,
  "on_unavailable": "deny"
}
```

Fields:
- `scope` (optional, default `community`): `community` asks what the village as a whole can say; `giver` asks what the villager in front of you personally knows, filtered through their own awareness — including the delay before a rumour reaches them — before anything is added up. A `giver` scope **never** widens to the village view.
- `recognition` (optional): `{ "min": <int>, "max": <int> }`, inclusive, both optional and both `>= 0`. `{"min": 1}` with `"scope": "giver"` is the "does this villager know me at all" gate. `{"max": 0}` asks for a complete stranger.
- `min_recognition_tier` (optional): a rung of the recognition ladder the player must have reached. MCA: Reputation ships `unknown`, `noticed`, `recognized`, `well_known`, `renowned`, `famous`.
- `facets` (optional): facet id → `{ "min": <int>, "max": <int>, "min_evidence": <int>, "allow_unobserved": <bool> }`, at most 16 entries and at most one per facet. MCA: Reputation ships `mcareputation:reliability`, `generosity`, `bravery`, `compassion`, `mercy`, `lawfulness` and `violence`.
  - `min_evidence` defaults to **1**: a facet clause requires live evidence, because a facet nobody has ever observed is not evidence of the opposite. A village that has simply never seen the player does not thereby satisfy "nonviolent".
  - `allow_unobserved` (default false) is the named escape hatch for "no contrary evidence is known". Use it deliberately: with it, and with any `max`, the clause depends on a complete history (see below).
- `allow_partial_history` (optional, default false): a clause that relies on the *absence* of evidence cannot be answered on a save whose profile history is incomplete (a world migrated from an older MCA: Reputation). By default that refuses distinguishably and `on_unavailable` decides; set this to `true` to accept the partial answer anyway. A plain lower bound is unaffected — missing history can only hide more evidence.
- `on_unavailable` (optional, default `deny`): what to do when the question **cannot be answered** — no MCA: Reputation, profiles switched off in its config, a save still migrating, no resolvable village or giver, or the partial-history case above. `deny` leaves the quest unoffered; `allow` treats the gate as passed, which is right when the profile requirement is flavour rather than balance. Only these two spellings parse.

Every clause is ANDed. An **unknown** facet or recognition-tier id is a real "not met" rather than an unanswerable question: MCA: Reputation fails unknown ids closed so a typo in a datapack cannot open a gate.

Sample pack `08_ledger_of_standing` ships both halves of the intended shape: `a_first_commission`, an ordinary job any stranger can take, and `the_careful_commission`, which is offered only to someone whose finished work the giver has seen twice. Gate the *interesting* job on a profile, not every job — a village where nothing can be earned until something has been earned has no way in.

### Rewards and social profiles

| `type` | Fields | Effect |
|---|---|---|
| `mcareputation:record_incident` | `incident` (resource location, **required**), `delta` (int, optional), `visibility` (string, optional), `tags` (list, optional), `incident_profile` (resource location, optional) | Writes a second, differently-named deed alongside the quest's own completion outcome. |
| `mcareputation:resolve_incident` | `incident` (resource location, optional), `status` (list, optional), `tags` (list, optional), `resolution` (string, default `atoned`) | Marks a past deed apologised for, atoned for, forgiven or disproven. The selector must narrow something. |

`record_incident`'s `delta` is **optional and stays optional**: omit it and the deed is worth whatever its incident definition says (from 1.7.0 — earlier builds sent an explicit `0`), write `0` and the deed is recorded while standing does not move, which is how a deed contributes profile evidence without a number attached.

`incident_profile` (1.7.0) names which authored **social profile** a deed's evidence is read under. It is accepted wherever an outcome object is authored: each outcome of a quest's `reputation` block (`complete` / `fail` / `abandon`), each outcome of a project's `reputation` block (`on_phase_complete` / `on_project_complete` / `on_fail`), and the `record_incident` reward. A situation's `outcomes` block takes a bare integer and has no profile field; record the evidence from a follow-up quest's `record_incident` reward instead.

```json
"reputation": {
  "complete": {
    "delta": 8,
    "incident": "mcareputation:quest_completed",
    "incident_profile": "mcaquests:quest_commission",
    "visibility": "village",
    "recipients": "resolving_player"
  },
  "abandon": { "delta": -2, "incident_profile": "mcaquests:quest_commitment_broken" }
}
```

| Profile | Use it for | Evidence |
|---|---|---|
| `mcaquests:quest_commission` | `mcareputation:quest_completed` | Recognition, and reliability — in MCA: Reputation's `commission_work` repeat-credit group, so grinding one commission pays diminishing *social* credit. |
| `mcaquests:quest_commitment_broken` | `mcareputation:quest_failed`, `mcareputation:quest_abandoned` | Recognition, and reliability against you. Adverse, so it is never discounted for repetition. |
| `mcareputation:donation_project` | `mcareputation:project_completed`, `project_phase_completed` | Generosity. Shipped by MCA: Reputation with no attachment, for a producer to name. |
| `mcareputation:spared_outcome` | `mcareputation:situation_resolved` | Mercy. Same arrangement. |

A profile only applies to the incidents its own `allowed_incidents` list admits, so naming `spared_outcome` on a completed quest is refused and logged rather than quietly borrowing another deed's meaning. For a project, decide whether the *phase* or the *completion* is the socially significant moment and name the profile on that one — not on both, which tells the village the same story twice. (MCA: Reputation's repeat-credit policies already make the second and third telling worth progressively less, so the cost of getting this wrong is diminishing credit rather than runaway credit.) Without MCA: Reputation 0.6.0 the field is ignored and the deed records exactly as it did before. Quest completion is **one** social outcome regardless of how the goods arrived — several deposits, the Deliver button, MCA's Gift gesture, final turn-in or the legacy right-click all end in the single award that carries the profile.

---

## Complete example

`/mcaquests export-schema` writes this to `config/mcaquests/example_quest.json`:

```json
{
  "format_version": 1,
  "id": "mcaquests:example_quest",
  "weight": 10,
  "category": "delivery",
  "title": { "text": "An Example Quest" },
  "repeat": { "type": "cooldown", "cooldown_ticks": 24000 },
  "giver": { "professions": ["minecraft:farmer"], "adult_only": true, "min_hearts": 0 },
  "dialogue": {
    "offer": { "text": "Could you bring me 10 wheat?" },
    "accept": { "text": "Thank you kindly!" },
    "decline": { "text": "Maybe another time." },
    "in_progress": { "text": "Any luck with that wheat?" },
    "ready": { "text": "You have it all? Wonderful!" },
    "complete": { "text": "Bless you, friend." }
  },
  "objectives": [
    { "type": "mcaquests:item_delivery", "item": "minecraft:wheat", "count": 10, "consume": true }
  ],
  "rewards": [
    { "type": "mcaquests:item", "item": "minecraft:emerald", "count": 2 },
    { "type": "mcaquests:xp", "amount": 20 },
    { "type": "mcaquests:hearts", "amount": 20 }
  ],
  "turn_in": { "mode": "original_giver" },
  "conditions": { "all_of": [ { "type": "mcaquests:time", "period": "DAY" } ] },
  "chain": {
    "chain": "mcaquests:example_arc",
    "stage": 2,
    "stage_total": 4,
    "relationship_arc": { "text": "An Example Arc" },
    "chapter": { "text": "Chapter Two" },
    "prerequisites": ["mcaquests:example_arc_stage1"],
    "unlocks": ["mcaquests:example_arc_stage3"]
  }
}
```

---

## MCA Capitals integration (optional)

*(requires the optional [MCA Capitals](https://www.curseforge.com/minecraft/mc-mods/mca-capitals) mod,
version range `[1.3.5,)` and itself requires MCA Reborn 7.7.35-beta.3+ — see [CAPITALS.md](CAPITALS.md) for the
full guide, including the bundled quests and situations, the capability model, and what
happens to a save when Capitals is removed.)*

MCA Capitals makes one MCA villager the sovereign of a capital, assigns offices in the hierarchy below them, and manages diplomatic relations between capitals. This integration turns that into things a quest can read and react to: five conditions for gating on capital state, three rewards for granting titles and writing chronicle entries, a new villager target mode for finding officeholders, and two situation triggers for succession and war.

**They are registered whether or not Capitals is installed**, so a datapack using them parses and
validates identically either way. With Capitals absent, its leaf conditions are **not met**, including
their `present:false` forms: unavailable data does not prove absence. Use
`compat_capability` with `present:false` to author an explicit missing-mod alternative.
Required Capitals capabilities are also checked for objectives and rewards, so a quest needing
only a title reward is withheld when that reward cannot be granted. Accepted quests **pause** their
progress and deadlines while required capabilities are unavailable and resume when they return.
This does not recheck changing court politics at completion: losing a player role is different from
losing the ability to read roles. `any_of` alternatives retain their optional dependency semantics.

**Open every Capitals quest with `capital_present`.** It is the most basic gate and ensures the giver has an active capital. Without it your content will be offered even when no capital can be found.

```json
{
  "type": "mcaquests:capital_present"
}
```

### Villager targeting — `capital_role` mode

`{ "mode": "capital_role", "role": "sovereign" }` names a villager who holds a specific court office in the giver's capital. The `role` field is required and must be one of: `sovereign`, `consort`, `dowager`, `heir`, `royal_child`, `hand`, `commander`, `herald`, `grand_maester`, `master_of_laws`, `ambassador`, `duke`, `lord`, `knight`, `royal_guard`, or `member` (any member of the court).

Direct villager objectives (delivery, escort, protection, healing, curing, defense, finding and trading)
**bind one concrete villager when accepted**. Unbound saved quests bind on their next resolution,
even if that villager is unloaded. Later succession never changes that UUID. Multiple holders are
chosen deterministically. Location anchors remain live unless their anchor type freezes; reward
selectors resolve when the reward is granted. The `capital_role` selector always uses the giver's
capital and does not select an allied court.

If the giver has no active capital, or if the office has no villager holder (it may be held by a player, or be empty), the objective is **unofferable** with reason `mcaquests.unofferable.no_capital_role` (using the role label and capital name as arguments). A quest that does not bind successfully suspends rather than failing; if Capitals is later installed or a new officeholder is appointed, the same quest picks up where it was.

---

## Editing content that is in use (1.7.0)

Quests, projects and situations are saved with what they need to survive a datapack edit, a missing mod or
a restart. When something changes under a record it is paused with a reason, never quietly reinterpreted.

- **Objectives reordered, inserted or removed.** Progress is saved by position. An accepted quest and an
  open project phase remember a fingerprint of each objective as it was when accepted or opened, so an edit
  that is not a pure append pauses the record — *definition changed*, clock frozen, progress untouched —
  until the edit is reverted or an operator accepts it. **Appending** objectives after the existing ones is
  fine, and each appended objective starts from fresh progress (1.8.0) rather than anything left at that
  position by an objective the definition once had. An owed project reward whose reward row was edited is
  held for an operator rather than paying the new row.
- **A reviewed change to this mod's own quests (1.8.0).** When a release corrects a bundled quest's
  objectives, a copy a player already holds is upgraded in place, not paused — but only when its definition
  comes from MCA: Quests itself (a datapack overriding the same id keeps its own meaning) and the copy was
  accepted with exactly the shape that release replaced. A position whose objective changed starts with
  nothing paid, appended hand-ins start unpaid, and everything else the copy holds is kept. Anything else
  keeps the protection above. `/mcaquests debug delivery` names a copy that was upgraded.
- **A mod removed.** Content that needs it is left out at load and records already under way are paused
  (see [Content that needs an optional mod](#content-that-needs-an-optional-mod-is-not-loaded-without-it-170)).
  The world keeps a ledger of when each definition was missing, sampled at every start and `/reload`, so a
  deadline does not run while the content is gone — even if nobody was online.
- **An MCA village deleted or merged.** A project bound to it is paused and says why.
- **A reward that throws.** The quest still completes and the other rewards pay; the failed one is held on
  the player for an operator.
- **A staged escort interrupted by a restart.** The hold is saved with the world, and the villager's own
  flags are restored when it is released.

Operator commands:

| Command | Op level | Purpose |
|---|---|---|
| `/mcaquests quest rebase <player> <id>` | 3 | Preview accepting the current definition of a quest the player holds whose objectives changed. |
| `/mcaquests quest rebase <player> <id> confirm` | 3 | Accept it: the objectives are re-fingerprinted, counts stay at their positions. |
| `/mcaquests quest release <player> <id>` | 3 | Preview releasing a copy held after an item hand-over that failed and could not be verified undone (1.8.0). Nothing was credited for that hand-over; check the inventories first. |
| `/mcaquests quest release <player> <id> confirm` | 3 | Release it: the copy can take deliveries and be turned in again. Nothing is refunded or charged by releasing. |
| `/mcaquests rewards held <player>` | 2 | List quest rewards that threw at turn-in and are held. |
| `/mcaquests rewards retry <player> <n>` | 3 | Pay held reward `n` again. Refused if its definition changed since. |
| `/mcaquests rewards dismiss <player> <n>` | 3 | Drop held reward `n`. |
| `/mcaquests escort release <targets>` | 2 | Free MCA villagers an escort left frozen — restoring the flags a 1.7.0 hold recorded, or setting them moving and vulnerable when none was recorded (a hold from before 1.7.0). |

The project repairs `rebase` and `rebind` are in the [project commands](#commands).

## MCA: Kingdoms

**MCA: Kingdoms** (Ultima Kingdoms before its 0.1.1 rename) is optional. MCA: Quests reaches
it by reflection and links none of its types. It recognizes the mod under its current id, `mcakingdoms`, and
for one release under its old one, `ultima_kingdoms`, so a pack that still ships the old jar keeps working. Without it — or without the capability a definition reads — the definitions below are not loaded at
all (see [Content that needs an optional mod](#content-that-needs-an-optional-mod-is-not-loaded-without-it-170)).

### `kingdom_lifecycle` (quest field)

```json
"kingdom_lifecycle": {
  "mode": "bound_at_accept",
  "gate": {
    "subject": "giver_residence",
    "include": ["mcakingdoms:madera"],
    "when_unknown": "deny",
    "standing": { "scope": "effective", "min": 10 }
  }
}
```

| Field | Default | Notes |
|---|---|---|
| `mode` | `offer_only` | `offer_only`: the gate is checked when the quest is offered and accepted, and never again. `bound_at_accept`: the kingdom context is captured at acceptance and turn-in waits while the gate does not hold for that captured context. `live`: turn-in waits while the gate does not hold now. `fail_on_change`: the quest fails (`KINGDOM_CHANGED`) if the political context differs from the one captured at acceptance. Every mode but `offer_only` needs a `gate`. |
| `gate` | — | A named Kingdoms gate, `{"gate": "<id>"}`, **or** an inline one: `subject` (`giver_residence` default, `giver_origin`, `giver_location`, `player_location`, `explicit_settlement`), `include` and `exclude` (kingdom ids), `when_unknown` (`deny` default, or `allow`), `settlement_id` (a UUID, for `explicit_settlement`) and `standing` — `scope` (`local`, `faction`, `effective` default, `either`, `both`), optional `kingdom`, and at least one of `min`/`max` (inclusive). A named gate cannot be mixed with the inline fields. |
| `failure_reason` | — | Translation key shown when a `fail_on_change` quest fails. Required for that mode; otherwise `mcaquests.message.kingdom_context_changed`. |
| `civic_building` | — | Binds the civic building the giver (`"target": "giver"`, default) or player (`"player"`) occupies at acceptance. `recovery`: `wait` (default; turn-in waits while it is missing), `rebind_same_family`, or `fail_with_reason` (fails with `CIVIC_BUILDING_LOST`; needs `failure_reason`). |
| `binding_subject` | the gate's `subject` | Whose kingdom context is captured at acceptance; the same values as `subject`. |

A `kingdom_lifecycle` needs at least a `gate` or a `civic_building`. `assets/mcaquests/schemas/kingdom_lifecycle.schema.json`
in the jar describes the field.

### Condition, reward and commissions

| Type | Fields | Notes |
|---|---|---|
| `mcakingdoms:standing` (condition) | `standing` (as above, required), optional `gate`, `subject`, `include`, `exclude`, `when_unknown`, `settlement_id` | The player's faction standing, evaluated by Kingdoms. |
| `mcakingdoms:faction_standing` (reward) | `amount` (non-zero), optional `kingdom`, `subject` (`giver_residence` default, `giver_origin`, `giver_location`, `player_location`), `description`, `quiet` | Written through Kingdoms' durability fence with a stable receipt id before objective items are consumed; turn-in waits until it is written. |
| `mcaquests:institutional_service_available` (condition) | none | True only while Kingdoms' institution service is fully present. Required on an institutional commission. |

The condition and reward were `ultima_kingdoms:standing` and `ultima_kingdoms:faction_standing` before
MCA: Kingdoms' rename. Both old ids are still read, as the same types, for one release; rename them in your
files.

`"institutional_commission": true` marks a quest only Kingdoms' institution service may issue: it is never
in an ordinary villager's offers, it is opened by that service for one contract, and completing it is
reported back to the contract through a completion receipt.

## Two invariants

Everything the loader refuses, and much of what the runtime withholds, comes back to these two. They are
worth knowing before writing content, because content that breaks one of them tends to fail in the worst
possible way: silently, in front of a player, with nothing anywhere saying why.

> **No inert surface.** Every config key, datapack field, dialogue state and UI button either changes
> observable state or does not exist. A field that is parsed and ignored is a bug with a documentation
> page — and there were fourteen of them, including a Decline button that did nothing at all.

> **Nothing is offered that names something unresolvable.** Any content that references a villager, a
> structure, a biome, a location or a village must prove that reference resolves *before* it is offered,
> using the same predicate that will later resolve it for real. A quest gated on one question and
> targeted on another is how a player was asked to deliver a letter to a brother who had died.

---

## Localization

*(1.1.0)*

### Making your pack translatable

Everything a player reads — quest titles, dialogue lines, chain arc/chapter names, project phase text, situation offers — accepts either an inline literal or a translation key:

```json
"title":    { "text": "Sweet Tooth" },                              // not translatable
"title":    { "translate": "mypack.quest.sweet_tooth.title" }       // translatable
```

Inline `text` is **permanently supported** — small or personal packs need not bother with keys. But only `translate` can be overridden by a lang file, so a pack meant for others should use keys and ship `assets/<yournamespace>/lang/en_us.json` alongside its data.

If your quest is a template, pass `{token}` placeholders as ordered `with` arguments rather than embedding them in the key — see [Placeholders in translated text](#placeholders-in-translated-text).

### Key naming used by the built-in pack

Follow this scheme and your keys will read the same way as the shipped ones:

| Content | Key |
|---|---|
| Quest title | `mcaquests.quest.<quest id path>.title` |
| Quest dialogue | `mcaquests.quest.<quest id path>.dialogue.<state>` |
| Chain arc / chapter | `mcaquests.quest.<quest id path>.chain.arc` / `.chapter` |
| Project title | `mcaquests.project.<project id path>.title` |
| Project phase line | `mcaquests.project.<project id path>.<phase key>.<state>` |
| Situation offer | `mcaquests.situation.<situation id path>.offer.title` / `.offer.dialogue.<state>` |

Also supports MCA: Reputation incident profiles under `data/<namespace>/mcareputation/incident_profiles/*.json` (`allowed_incidents`, `recognition`, `facets`, `credit_class`, `credit_policy`, `major_evidence`) for shared commission and reputation evidence.

### Shipped locales

| Locale | Coverage |
|---|---|
| `en_us` | Source of truth |
| `es_es` (Español) | Complete parity with `en_us` |
| `pt_br` (Português do Brasil) | Complete parity with `en_us` |
| `zh_cn` (简体中文) | Complete parity with `en_us` |

`LocaleParityTest` enforces the rules that keep this honest: every locale must cover all of `en_us` and define nothing `en_us` lacks, placeholders must agree between a translation and its source, no value may be blank or left as a `TODO` marker, script consistency checks hold per locale, and no built-in data file may go back to hard-coding English via `text`.

### Contributing a translation

1. Copy `assets/mcaquests/lang/en_us.json`.
2. Translate the values; leave every key exactly as it is.
3. Keep the placeholders. `%s` counts must match the English, and you may reorder arguments with `%1$s` / `%2$s` where your language needs a different word order.
4. Run `./gradlew test` — the parity checks will point at anything that drifted.

---

## Extending with code

Add-on mods can register custom objective / reward / condition types under their own namespace via `dev.otectus.mcaquests.api.McaQuestsApi` (during mod setup), and react to quests through the Forge-bus events in `dev.otectus.mcaquests.api.event` (`QuestAccepted/Ready/Completed/Abandoned/Failed`).

### MCA: Conversations hooks

Two optional hooks let a conversation add-on such as **MCA: Conversations** drive quest text and progress. Both are code-facing (not datapack fields), and both are inert unless the add-on registers itself, so the base mod behaves identically without it:

- **Voiced dialogue** — register a `dev.otectus.mcaquests.api.QuestDialogueResolver` via `QuestDialogueHooks.setResolver(...)` to render a quest's lifecycle line (offer / in-progress / ready / complete / failed) in the villager's own voice instead of the static `dialogue` text. It runs server-side when the quest card is built and **falls back to the datapack text** whenever the resolver is absent, returns `null`, or throws.
- **Conversation-driven objectives** — an objective that implements `dev.otectus.mcaquests.api.ExternalSignalObjective` advances when the add-on calls `QuestManager.notifyExternalObjective(player, signalId, villagerUuid)` — e.g. signalling that the player discussed a given topic with a villager — rather than relying on a built-in detector.

## External contracts (1.9.1 / 1.9.2)

`dev.otectus.mcaquests.api.ExternalContractApi` (contract version 1) lets another mod put its own work in the quest
journal. MCA: Kingdoms 0.4.0 uses it for realm jobs, under the consumer `mcakingdoms:realm_contracts`. The inputs are
map-shaped so a mod can call it by reflection, and every call is total and runs on the server thread.

- `start(player, consumer, binding, giver, titleJson, deliveries, rewards)`: one quest copy per `(consumer, binding)`,
  given by a loaded MCA villager within 32 blocks. It has 1 to 6 item deliveries (`{item, count}`), consumed on
  hand-over, and up to 6 reward lines (`{label, amount, unit}`, text as `{"text": ...}` or `{"translate": ...}`). The
  terms are frozen at start; starting the same binding again answers `DUPLICATE`.
- `deliveries(player, consumer, limit)` and `acknowledgeDelivery(player, consumer, receiptId)`: one receipt per
  hand-over (`DELIVERY_BUTTON`, `DELIVERY_GIFT`, or `TURN_IN_DELIVERY`), released only after the player's save was read back holding it.
- `status`, `cancel`, `failQuest` (`Status.FAILED`; goods already delivered stay delivered) and `rewardProgress(player, consumer, binding, index, state)`.
- Completing at the giver writes the ordinary completion receipt, captured even without a prior lease and read through `McaQuestsApi.readCompletionReceipts`.
  Its `institutionalBinding` is `external:<consumer>|<binding>`. `adoptConsumer(player, from, to)` hands a renamed
  consumer's unacknowledged bound receipts over (migrating external ledger and outbox entries across `PlayerQuestData.copyFrom` and reloads).

The placeholder `data/mcaquests/mcaquests/quests/external/contract.json` (`"turn_in": { "mode": "original_giver" }`) must not be removed (`BuiltinPack` preserves it even when `enableDefaultQuestPack = false`). It is never offered.

---

## Emergent Narrative & 2.0.0 Extensions

MCA: Quests `2.0.0` extends the datapack surface with four reloadable content folders, optional `"narrative"` and branching `"graph"` blocks inside quests, lifestyle/world-history objectives, conditions, and rewards, and seven exported draft-2020-12 JSON schemas (`config/mcaquests/schemas/*.schema.json` via `/mcaquests export-schema`).

### Additional 2.0.0 Datapack Folders

```text
data/<namespace>/mcaquests/
├── circumstances/*.json          (CircumstanceTypeDefinition — emergent situation catalysts & escalation rules)
├── profession_categories/*.json  (ProfessionCategory — maps villager professions, item tags & skill groups)
├── story_archetypes/*.json       (StoryArchetypeDefinition — weights, participant roles, competing approaches & NPC autonomy)
└── narrative_dialogue/*.json     (DialogueTemplateDefinition — speaker-role & knowledge-scoped dialogue/rumor lines)
```

- **Override & disable support:** Packs can override any built-in `mcaquests:*` ID cleanly or ship `"enabled": false` on a `circumstance_type`, `story_archetype`, or `narrative_dialogue` file to turn off individual built-in content without touching code.
- **Validation & migration (`2.0.3`):** `NarrativeContentValidator` checks escalation progression (`to_stage > from_stage`), severity bounds (`min_severity <= max_severity`), non-negative `cooldown_ticks`, `128`-char UTF-16 graph node/choice ID bounds (`QuestWireLimits`), strict enum values (`execution_mode`, `objective_mode`, `terminal_outcome`, `trigger`), duplicate opportunity approaches, blank dialogue keys, iterative quest graph DAG acyclicity (`cycle detected` rejection), reachability of at least one terminal node, and objective/substitution index bounds. Reloads commit atomically across all five registries (`NarrativeReloadBatch`), rolling back cleanly in `strictJsonValidation = true` mode or non-destructively quarantining broken active graph progress (`ActiveQuest.graphRecovery`) in lenient mode. Existing active quest copies upgrade safely with optional `graphState` while preserving pre-`2.0.0` save progress.

### Quest `"narrative"` & Branching `"graph"` Fields

Any quest JSON may include an optional `"narrative"` object:

```json
"narrative": {
  "archetype": "artisan_commissions:guild_masterwork_commission",
  "circumstance_category": "profession",
  "lifestyle_tags": ["crafting", "trade"],
  "allow_random_direct_offer": false,
  "allow_emergent_opportunity": true,
  "ownership": "personal",
  "discovery_channel": "correspondence",
  "informal_invitation": false,
  "exploration_prompt_key": "",
  "graph": {
    "entry": "initial_inspection",
    "allow_dynamic_substitution": true,
    "nodes": [
      {
        "id": "initial_inspection",
        "title_key": "pack.quest.node.inspect",
        "execution_mode": "sequential",
        "objective_mode": "all",
        "objective_indices": [0],
        "choices": [
          {
            "id": "negotiate",
            "label_key": "pack.quest.choice.negotiate",
            "skill_check": { "skill": "diplomacy", "min_level": 5, "mode": "advantage" },
            "next_node": "settlement_accord",
            "outcome": "negotiated"
          }
        ],
        "transitions": [
          { "target": "settlement_accord", "trigger": "all_required_complete" }
        ]
      },
      {
        "id": "settlement_accord",
        "terminal_outcome": "success",
        "consequences": [
          {
            "delay_ticks": 2400,
            "outcome_tag": "supply_stabilized",
            "circumstance_progress_delta": 50,
            "circumstance_severity_delta": -30,
            "history_category": "economy",
            "reputation_delta": 5,
            "knowledge_flag": "pack:guild_charter_earned"
          }
        ]
      }
    ]
  }
}
```

Valid `"discovery_channel"` values (`DiscoveryChannel`): `direct_offer`, `conversation`, `noticeboard`, `correspondence`, `exploration`, `autonomous_rumor`.
Valid `"ownership"` values (`OpportunityOwnership`): `personal`, `shared_cooperative`, `settlement_exclusive`, `faction_exclusive`, `competitive`.
Valid `"execution_mode"` values (`NodeExecutionMode`): `sequential`, `parallel`, `optional_side`.
Valid `"objective_mode"` values (`ObjectiveMode`): `all`, `any`, `weighted`.
Valid `"trigger"` values (`TransitionTrigger`): `all_required_complete`, `any_objective_complete`, `objective_complete`, `player_choice`, `circumstance_changed`, `time_elapsed`, `condition_met`.
Valid `"terminal_outcome"` / `"outcome"` values (`OutcomeKind`): `none`, `success`, `partial_success`, `negotiated`, `failure`, `abandoned`. *(Terminal `failure` nodes or choices fail the active quest via `QuestFailedEvent.Reason.GRAPH_FAILED` in `2.0.3`.)*
Transitions also support `"trigger": "objective_complete"` with `"objective_index"` (integer index into `"objectives"`), and nodes support `"outcome_rewards"` (branch-specific rewards granted upon completing on that terminal node) and `"complete_dialogue_key"` (referencing a custom branch key inside top-level `"dialogue"`).

### JSON Schemas & Representative Sample Datapacks

- **Export schemas in-game:** `/mcaquests export-schema` writes `example_quest.json` plus all 7 draft-2020-12 JSON schemas (`quest.schema.json`, `situation.schema.json`, `circumstance_type.schema.json`, `profession_category.schema.json`, `story_archetype.schema.json`, `narrative_dialogue.schema.json`, `quest_graph.schema.json`) into `config/mcaquests/schemas/`.
- **Included `2.0.0` sample packs (`datapack_samples/`):**
  - `11_emergent_shortage_arc` — Multi-settlement emergency food-supply circumstance with three competing/cooperative approaches (`escort`, `merchant_delivery`, `artisan_repair`), dynamic objective substitution, interactive player decision card, and delayed settlement consequence.
  - `12_artisan_commissions` — Custom blacksmith `profession_category`, non-combat craftsmanship commission (`profession_commission` + `negotiate_agreement`), quality/condition checks with graceful standalone fallback, recognition & apprenticeship rewards.

### 2.0.0 Objectives

| Type ID | Purpose | Key fields |
|---|---|---|
| `mcaquests:profession_commission` | Crafted commission with condition, quality, and maker validation (degrades gracefully when specialized mods are absent) | `item`/`item_tag`/`tag`, `count`, `profession_category`, `consume`, `requirements` |
| `mcaquests:investigate_clue` | Question witnesses or inspect markings/sites for non-combat clues | `clue_tag`, `count`, `witness`, `location` |
| `mcaquests:social_activity` | Participate in community gatherings, celebrations, feasts, or family events | `activity_tag`, `count`, `host`, `location` |
| `mcaquests:negotiate_agreement` | Broker commercial, craft, or diplomatic terms with a counterparty villager | `topic_tag`, `count`, `counterparty`, `min_hearts`, `skill`, `min_skill_level` |

### 2.0.0 Conditions

| Type ID | Purpose | Key fields |
|---|---|---|
| `mcaquests:circumstance_active` | Requires a live world circumstance matching type/category/severity | `circumstance_type`, `category`, `min_severity`, `same_settlement` |
| `mcaquests:world_history` | Matches persisted historical records or settlement chronicles | `category`, `tag`, `by_player`, `same_settlement` |
| `mcaquests:knowledge_flag` | Requires a persistent discovery or lore flag unlocked on the player | `flag` |
| `mcaquests:profession_recognition` | Requires a minimum recognition score within a profession category | `category`, `min_score` |
| `mcaquests:apprenticeship` | Requires granted apprenticeship standing in a profession category | `category`, `rank` |
| `mcaquests:npc_motivation` | Matches the quest giver's derived personal/professional motivation category | `category` |

### 2.0.0 Rewards

| Type ID | Purpose | Key fields |
|---|---|---|
| `mcaquests:professional_recognition` | Grants persistent recognition in a profession category | `category`, `amount` |
| `mcaquests:narrative_consequence` | Pushes progress or resolution onto a matching active circumstance | `circumstance_type`, `progress_delta`, `severity_delta`, `outcome_tag` |
| `mcaquests:knowledge_unlock` | Unlocks a persistent player knowledge flag / insight | `flag`, `description_key` |
| `mcaquests:apprenticeship_grant` | Grants formal apprenticeship rank in a profession category | `category`, `rank` |
| `mcaquests:social_invitation` | Publishes an informal social invitation circumstance | `activity_type`, `message_key` |
| `mcaquests:trade_agreement` | Records a persistent trade agreement and notifies Commerce SPI providers | `agreement_id`, `partner_category` |
| `mcaquests:skill_training` | Grants skill experience via `ProfessionSkillProvider` (Runic Skills / fallback) | `skill`, `delta` |
| `mcaquests:divine_favor` | Grants divine standing via `ReligionFavorProvider` (Runic Gods) | `god`, `favor_delta` |
| `mcaquests:audience_standing` | Modifies one of the six independent audiences (`local_community`, `merchant_network`, `artisan_guild`, `nobility_crown`, `religious_institution`, `criminal_underworld`) | `audience`, `delta`, `scope` |

### Runecraft 2.0.0 Taxonomy, Commissions, Verbs & Fieldwork Types

Additive `schema_version: 2` quest/archetype fields (accepted either at quest top level or inside `"narrative"`): `work_form` (`guide`, `personal_story`, `world_opportunity`), `cause`, `ownership_mode`, `channels`, `economic_binding`, `receiver_policy` (`deputy_fallback` required on economic `world_opportunity` orders), `obligation_anchor` (`institution` vs `personal_skill`), `craft_specification`, `audiences`, `epistemic_output`, `chronicle`, `fallback_learning_path` (required when `mentor_taught: true`), and `mentor_taught`.

| Category | Type ID | Purpose & Key Fields |
|---|---|---|
| Objective | `mcaquests:craft_commission` | Full 4D artisan inspection (`spec`: quality, grade, finish, hide traits, binding tier, substitute reagents, maker's mark, inscription, reproduction rejection), upfront `upfront_quote`, non-destructive refusal (`Faulty`/`Failed`/`Shattered`), optional heirloom ledger tracking (`track_as_heirloom`). |
| Objective | `mcaquests:install_at_site` | Physical site-installation placement within `radius` of `location`, distinct from pocket part delivery; records `mitigates_cause_category` immunity against `settlement_id`. |
| Objective | `mcaquests:fieldwork_study` | Multi-method survey/study (`discovery_id`, `default_publication`: `public` / `carrier_license` / `patron_restricted` / `held_private`, `route_from`, `route_to`, `revised_travel_ticks`, `unique_world_discovery`); supports trained reading, reflection-safe spell illumination, or charcoal rubbing. |
| Condition | `mcaquests:audience_standing` | Gates eligibility on one of the six `audience` standings (`min_score`, `max_score`, optional `scope`). |
| Condition | `mcaquests:verb_unlocked` | Requires a named interaction `verb` from the 7-discipline registry (`parley`, `mediate`, `guarantee`, `appraise`, `underwrite`, `decipher`, `survey`, `diagnose`, `prescribe`, `deputize`, `muster`, `perform`, `commission_work`). |

## Resident travel in 2.0.3

A workplace visit can use this objective in the quest's `objectives` array.

```json
{"type":"mcaquests:reach_location","location":{"anchor":"workstation"},"radius":6,"min_journey":24}
```

This checks the giver's assignment. Use a villager selector for another resident. Leave the 24-block horizontal radius around the block center and enter the six-block radius. Starting outside already satisfies departure. Schedule queries measure activity independently.

Set `"local_route": true` on the quest to allow in-village escort offers and sequence escort objectives for the same selector in definition order. Each leg keeps its own minimum journey. Omit the field for ordinary parallel objectives and wilderness clearance. See `mcaquests:townstead_the_elders_old_route`.

For a villager proof use `mcaquests:deliver_to_villager` with `"consume": false` and omit the transfer destination. Show records acknowledgement. An inventory proof instead requires possession at turn-in.
