# Quests, Boards & Delivery

Every villager interaction in MCA: Quests goes through the integrated **Quests** menu inside MCA's villager screen, backed by server-side offer sessions and an atomic delivery ledger.

---

## How villagers generate and refresh offers

### Offer slots and deterministic stability

- When you open a villager's **Quests** menu, the server builds an **offer session** for that `(player, villager)` pair containing up to `offersPerVillager` offers (default `3`, configurable `1–10`).
- Offers are locked for `offerRefreshTicks` (default `24000` ticks = 1 real Minecraft day), measured on the **monotonic game clock** (`getGameTime()`), not `getDayTime()`. Sleeping through the night or running `/time set` does **not** reroll a village's offers.
- Reopening a villager's menu inside the refresh window shows the exact same cards, rolled quantities, currency amounts, and voiced dialogue.
- If a quest in one of the remembered slots stops being valid (for example, you accepted it from another villager or a required relative died), only that invalid slot is replaced on reopen.

### How quests are chosen (`priority`, `offer_group`, `weight`)

Eligible quests pass through server-side filters (profession matching, giver hearts, conditions, cooldowns, active caps, and live target availability checks such as whether an escortee is far enough from a village or whether a family target is reachable). The surviving pool is drawn using:

1. **Priority tiers (highest first):**
   - Living Village **situations** default to priority `5` (`situationDefaultPriority`) so urgent village needs fill slots first.
   - **Chain continuations** (stage `> 1`) default to priority `1` so ongoing stories stay visible.
   - Standard quests default to priority `0` (unless overridden by `priority` in JSON).
2. **Offer-group diversity (`offer_group`):** Within each priority tier, the picker draws **at most one quest per `offer_group`** (such as `townstead_need`, `core_adventure`, `core_relationship`) before allowing a second from the same group. Used groups carry down across lower tiers so a single theme never dominates all slots.
3. **Context-sensitive weights (`weight` + `weight_bonus`):** Within each tier/group pass, selection is weighted by `weight` plus any matching `weight_bonus` rules (e.g., higher hearts or completed earlier stages).
4. **One copy per standalone quest:** A quest with no `chain` block can only be active with **one villager at a time** per player, preventing two villagers from paying double for the same harvest. Chain stages are tracked per-villager instead.

### Declining, cooldowns, and caps

- **Declining is never punitive.** Clicking **Decline** costs zero hearts and zero reputation.
- By default (`declineCooldownTicks = 0`), a declined quest simply stays off that villager's menu until their next offer refresh. If `declineRefillsSlot` is `true` (default), a replacement offer is drawn immediately into that single slot without changing the other cards.
- **Caps:** By default a player can hold up to `10` active quests (`maxActiveQuestsPerPlayer`) and `1` active quest per individual villager (`maxActiveQuestsPerVillager`).
- **Cooldowns:** Completed repeatable quests default to `24000` ticks (`defaultQuestCooldownTicks`) unless the quest defines its own `repeat` rule (`cooldown`, `once`, `repeatable`, or Townstead calendar `period`).

### Quest templates and frozen payouts

Many repeatable quests are **templates** with randomized item/mob/biome/quantity pools. Template variables (`{count}`, `{crop}`, etc.), `mcaquests:currency` ranges, and `mcaquests:item_pool` choices are rolled **once**:

- **Template variables** are rolled deterministically per `(player, villager, refresh epoch)` when offered and frozen on **Accept**.
- **Currency amounts** and **Item Pool rewards** show their range/options on the offer card, then roll once on **Accept** and freeze onto your active quest so reopening the menu or logging out never rerolls your payout.

---

## Villager Quests screen & quest boards

Right-click an adult MCA villager → click **Quests** (`showQuestButtonInMcaMenu`).

- **Villager header:** Renders the villager live in a portrait frame (turning to follow your cursor), along with a personality/mood/condition-driven greeting line from the `dialogue/greeting` voice pool.
- **Difficulty pips:** Cards tagged `easy`, `medium`, or `hard` display difficulty pips in the corner.
- **Reward icons:** Item and currency rewards draw real item icons with full vanilla hover tooltips.
- **Card buttons by state:**
  - **Offer:** **Accept** and **Decline**.
  - **In Progress:** **Ask about this quest** (opens the 6-question [Ask screen](WAYFINDER_AND_MAPS.md#asking-a-villager-for-help)), per-objective **Deliver** / **Show items** buttons, **Deliver & complete** (when handing over the goods finishes the last requirement), and **Abandon**.
  - **Ready:** **Ask about this quest**, **Complete**, and **Abandon**.
  - **No Quests / Blocked:** Shows why the villager has nothing right now (`cooldown`, `locked`, or `no_quests` voice line, or an MCA: Crime **Wanted** refusal).
- **View Project footer button:** Appears whenever that villager is currently sponsoring a shared [Village Project](LIVING_VILLAGE_AND_PROGRESSION.md#village-projects).

### Other quest boards & contract sources

Depending on installed optional mods, quests also connect to specialized boards:

- **Bountiful Bounty Boards:** With **Bountiful** installed, MCA: Quests mounts quests for discovering a Bounty Board and completing bounties (`mcaquests:bountiful_bounties` with optional `min_rarity`), plus optional Ice & Fire hunt/material bounty pools and the `mcaquests_dragons` decree.
- **External contracts & MCA: Kingdoms boards:**
  - **Institutional commissions (`1.20.1` Forge & `1.21.1` NeoForge):** Marked with `institutional_commission: true`, these are excluded from ordinary villager offers and only surfaced through MCA: Kingdoms' institution menus, paying one fixed unenchanted reward in emeralds or the configured quest currency with durable completion receipts.
  - **External contracts (`1.9.1+` — `1.20.1` Forge & `1.21.1` NeoForge):** Through `ExternalContractApi`, third-party mods (such as MCA: Kingdoms `0.4.0+` realm jobs) appear directly in your Quest Log and delivery flow while the issuing mod tracks treasury-backed payout states (`reserved`, `payable`, `paid`, `waiting`, `failed`), backed by durable delivery and completion receipts (`external:<consumer>|<binding>`).

---

## Handing items over: Deliver, Show items, and MCA Gift

MCA: Quests separates **bringing goods**, **showing goods**, **crafting/catching goods**, and **transferring goods into a villager's inventory**:

| Objective Intent | How it works | What happens to your items |
|---|---|---|
| **Deliver goods** (`item_delivery` with `consume: true`, or `deliver_to_villager`) | Hand in via the card's **Deliver** / **Deliver & complete** button, or use MCA's **Gift** button | **Consumed** (or moved to the villager's inventory if `destination` is set). Partial deposits are saved (`Delivered: x / y`), surplus stays with you, and **handed-over items are not returned if you abandon** |
| **Show goods** (`obtain_item`, or `item_delivery` / `deliver_to_villager` with `consume: false` and no `destination`) | Carry the items, or click **Show items** on a proof-only delivery card | **Never taken.** You keep every item |
| **Activity + delivery** (`craft_item` / `fish_item` paired with a delivery) | Craft or fish the items yourself, then hand them over | The activity tracks crafting/fishing; the paired delivery line takes what is owed |
| **Villager inventory transfer** (`destination: townstead_villager_inventory`) | Hand in via **Deliver** or **Gift** | Moved **all-at-once** into the villager's real MCA inventory (so Townstead villagers can eat/use the food). If their inventory lacks space, the transfer is refused cleanly and nothing is taken |

### Important rules for deliveries

1. **Main inventory & hotbar only (plus Numismatic Overhaul purse coins):** Every delivery and turn-in draws **only from your main inventory and hotbar** — worn armor, your offhand slot, and modded backpacks/pouches are never searched or consumed silently. As of `1.9.2`, when **Numismatic Overhaul** is installed and a quest asks for its coins (`bronze_coin`, `silver_coin`, `gold_coin`), `NumismaticPurseBridge` also counts and debits coins stored in your player purse seamlessly alongside physical coin stacks.
2. **Atomic multi-objective turn-in (`2.0.3`):** `ObjectiveSettlementPlan` validates all objective proofs and item costs up front before removing any item from your inventory, and Protocol `"25"` turn-in packets target the exact active quest instance (`instanceKey` / `giverUuid`) so sibling copies with the same quest ID can never be turned in by accident.
3. **Plain stacks first:** Delivery selection prefers plain, unenchanted, unnamed stacks over named or enchanted gear.
4. **Using MCA's native Gift button (`enableMcaGiftDelivery`):**
   - While holding the requested item, open MCA's interaction menu and choose **Gift**.
   - One item is paid per Gift to the named recipient.
   - An item paid toward a quest delivery does **not** also count as an ordinary MCA gift (preventing double rewards from one item). Gifts that no active quest asks for keep MCA's normal behavior.
   - If you hold **multiple active quests asking the same villager for the same item**, MCA's Gift action refuses to guess which quest you meant; open the **Quests** menu and use the **delivery chooser** buttons at the top of the screen to pick the exact quest.
5. **Legacy right-click delivery (`legacyInteractDelivery`):** Off by default since 1.6.5 so a normal click to talk doesn't accidentally hand over goods. When enabled in config, right-clicking the recipient transfers the payload through the same validated transaction.

---

## Turn-in modes, chains, and deadlines

- **Turn-in modes (`turn_in.mode`):**
  - `original_giver` (default unless `requireOriginalVillagerForTurnIn = false`): Hand back to the villager who gave the quest. If `allowTurnInToSameProfessionIfOriginalMissing = true` and the original giver is dead or unloaded, any villager of the same profession can accept it.
  - `same_profession`: Any villager of the giver's profession.
  - `specified_profession`: Any villager matching the quest's `professions` list.
  - `any_villager`: Any adult MCA villager.
  - `self_complete`: Completes automatically the moment all objectives are met.
- **Relationship chains (`chain`):** Stages unlock per villager (e.g., `"Part 2 of 4"`), letting you live out an arc with one specific villager and branching if you complete, fail, or abandon an earlier stage.
- **Failure & deadlines (`failure`):** Quests with a `failure` block can fail on elapsed ticks (`deadline_ticks`), world time-of-day (`deadline_time`), changing weather (`require_weather`), giver death (`fail_on_giver_death`), or lost bound target (`fail_on_target_lost`).
  - **Grace window:** Once all objectives are already satisfied ("ready to turn in"), deadlines and weather triggers will **not** fail the quest (though giver death still can).
  - **Paused quests freeze clocks:** If a quest is paused because an optional mod was removed or you are jailed in MCA: Crime, its deadline clock stops counting down.

---

## Player guide to objective types

- **Talk (`talk_to_profession`):** Right-click an MCA villager to open their dialogue screen (sneak-click opens trading and does **not** count). Each villager counts once per objective. If the quest says *where* to talk (linked via `at_location_of`), only villagers living in or near that destination count.
- **Work areas (`build_near_location`, `defend_location`, `breed_animals`/`tame_animal` `near`):**
  - Anchored to a **village** (`home_village`, `nearest_village`, `nearest_other_village`): counts in a **horizontal circle** at **any Y height** so hillside and multi-level villages always count.
  - Anchored to a **specific spot** (`bed`, `workstation`, `villager`, `giver_pos`, `coords`, `townstead_building`): counts in a **3D sphere** around that point.
  - Click **Show area** in the Quest Log or Task Details to draw the exact boundary in-world. Blocks placed in `place_block`/`build_near_location` count once per coordinate (and `break_block` ignores blocks you placed while the quest was open).
- **Escorts (`escort_entity`):**
  - **Follow mode (default):** You lead and the villager follows you to the destination.
  - **Lead mode (`lead: true`):** The villager walks toward the destination themselves and pauses if you stray beyond `wait_distance`. If the escortee is someone other than the giver, it starts **staged** (motionless and invulnerable until you walk near them).
- **Healing & Curing (`heal_entity`, `cure_villager`):**
  - `heal_entity` counts right-clicking a hurt villager (never at full health) with the specified remedy item.
  - `cure_villager` watches a zombie-infected MCA villager until cured.
- **Missing relatives (`find_missing_relative`):** Searches for kin who are alive in the family tree with no entity anywhere in the world or on any village roll. When you enter the target biome/structure at the required distance, the missing villager materializes nearby with their real name, UUID, and family links intact—walk close (`discover_radius`) to complete the search.
- **2.0.0 Non-combat & narrative objectives:**
  - `profession_commission`: Craft or supply commissioned goods meeting optional item quality/condition criteria for an artisan or merchant.
  - `investigate_clue`: Inspect clues, landmarks, or witnesses tagged by `clue_tag`.
  - `social_activity`: Participate in shared gatherings or informal outings (`activity_tag`, integrates with `SocialActivityProvider` when present).
  - `negotiate_agreement`: Settle disputes or trade terms with a counterparty (`topic_tag`, integrating skill checks or dialogue negotiation).

---

## Dynamic Opportunities & Branching Quest Graphs (`2.0.0`)

On `1.20.1` Forge (`2.0.0`) and `1.21.1` NeoForge (`2.0.0`), quests also spawn from persistent **world circumstances** and support multi-path branching choices. See [Circumstances & Narrative](CIRCUMSTANCES_AND_NARRATIVE.md) for the full director specification.

### Dynamic opportunities (`World & Opportunities` tab)

Open the **World & Opportunities** tab (`OpportunitiesScreen`) in your Quest Book to browse active settlement affairs and available opportunities across five ownership models and six discovery channels:

- **5 ownership modes (`OpportunityOwnership`):**
  1. `personal` — Claimed privately by one player.
  2. `shared_cooperative` — Multiple players can join together (up to `maxParticipants`, default `maxCooperativeParticipants = 4`); in `2.0.3`, additional eligible players can click **Join** while the opportunity is already `IN_PROGRESS`.
  3. `settlement_exclusive` — First qualified player in the settlement claims the sole slot.
  4. `faction_exclusive` — Reserved for one player or aligned faction member.
  5. `competitive` — Multiple players compete to resolve the opportunity; completing or claiming an exclusive `competing_group` retires rival sibling opportunities atomically.
- **Server-authoritative claim state (`2.0.3`):** The **World & Opportunities** screen renders disabled button reasons directly from server-computed `canClaim` / `claimBlockedReasonKey` metadata and sends the seen `revision` on claim so stale clicks fail gracefully instead of colliding.
- **6 discovery channels (`DiscoveryChannel`):** `direct_offer` (villager menu), `conversation` (dialogue prompts), `noticeboard` (Opportunities tab), `correspondence` (mail/commissions), `exploration` (field/ruin discoveries withheld until explored), and `autonomous_rumor`.

### Branching quest graphs (`QuestGraphEngine`)

Quests with an optional `narrative.graph` (`QuestGraphDefinition`) advance across a validated Directed Acyclic Graph:
- **Interactive decisions (`NarrativeChoice`):** When an active node offers choices, **Quest Details** (`QuestDetailScreen`) renders interactive decision buttons (`C2SSelectQuestChoicePacket`, bound to `expectedNodeId` in Protocol `"25"`), optionally gated by `QuestCondition`s or `SkillCheckSpec` (`require` or `advantage` modes). Reaching a terminal `failure` node or choice fails the quest via `QuestFailedEvent.Reason.GRAPH_FAILED` instead of granting completion rewards (`2.0.3`).
- **Dynamic substitutions (`ObjectiveSubstitutionRule`):** If a linked circumstance shifts state mid-quest (for example a crisis resolves before you arrive), `ObjectiveSubstitutionRule` automatically swaps objectives to match the new world situation.
- **Delayed consequences (`DelayedConsequenceSavedData`):** Choices and transitions can schedule persisted delayed consequences (`delay_ticks > 0`) that fire across server restarts and dimension changes, splitting world execution from personal login delivery (`consequence_receipts`) so offline participants still receive their reputation, knowledge flags, and notifications on reconnect (`2.0.3`).
