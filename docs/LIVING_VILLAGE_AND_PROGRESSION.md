# Villages, Projects & Progression

Beyond individual villager errands, MCA: Quests models shared multi-player village projects, dynamic world-driven village emergencies, a per-village reputation ladder, earnable titles, and an economy tuned around MCA's relationship progression.

---

## Village Projects

A **Village Project** is a shared, multi-stage community goal persisted in the world save (`mcaquests_projects.dat`). Anyone eligible can contribute, and all donations, kills, block placements, and villager conversations pool together.

- **Shipped content:** `22` built-in projects (`10` core projects such as repairing the village well, stockpiling the guardhouse, and restoring the library, plus `12` Townstead projects when Townstead is installed).
- **Finding a project:** Eligible sponsor villagers show a **View Project** button in their Quests menu. By default (`oneSponsorPerProjectPerDay = true`), only one villager per village surfaces a given project per day to avoid menu spam.
- **Participating:** Open **View Project** to view each phase's shared progress bars (showing both total village progress and your personal contribution share), click **Contribute** to donate items, click **Details** to read phase instructions, or click **Show build area** to outline the exact MCA village border + `border_margin` where kills and placements count.
- **Scopes:** Projects can be shared across a `village`, a `profession` in that village, a `family` lineage, a single `villager`, or a single `player`.
- **Shared rewards:** Completing a phase pays out once based on each reward's target:
  - `contributors` (everyone who helped that phase)
  - `all_participants` (everyone who contributed in any phase)
  - `top_contributor` (highest contributor of that phase)
  - `sponsor_village` (village reputation)
- **Offline safety:** Non-heart rewards for offline participants are queued and delivered on next login (or recovered via `/mcaquests project pending <player> retry`).

---

## Living Village Situations

**Situations** (`enableSituations = true`) are transient, time-limited emergencies opened automatically when something happens around a village. While open, eligible nearby villagers surface urgent, high-priority quest offers (`situationDefaultPriority = 5`) with live deadlines.

- **Shipped content:** `25` built-in situations (`11` core + `14` Townstead), plus `2` Capitals court situations when **MCA Capitals** is installed (`27` total with Townstead and MCA Capitals).
- **Core triggers (`11` situations):**
  - `raid` — Active raid at the village.
  - `villager_death` — A resident dies (optionally restricted to grieving relatives).
  - `infection` — A resident is turning into a zombie villager.
  - `missing_kin` — A resident has a missing relative in their family tree.
  - `low_food` — Food in the village's MCA storage chests drops to the threshold or below, seen on two consecutive complete scans.
  - `night` — Nightfall (with optional full-moon requirement).
  - `villager_stranded` — A resident is far outside the village after dark.
  - `hostiles_near_home` — Hostile mobs gather near a resident's bed.
- **Resolution outcomes:**
  - **Success** (a player completes the offer): applies success reputation/hearts and closes the situation.
  - **Failure** (deadline expires): applies failure penalties and fails active copies.
  - **Cleared** (the underlying trigger lifts on its own, e.g. raid ends or food recovers): applies neutral/cleared outcome.
- **Anti-spam limits:** Controlled by `maxConcurrentSituationsPerVillage` (`2`), `situationGlobalCooldownTicks` (`6000`), and `maxSituationOffersPerMenu` (`2`).

---

## Reputation, Tiers, Titles & the Journal

Every village tracks an independent **village reputation** score (managed by MCA: Quests' built-in store, or delegated to **MCA: Reputation** when installed).

![MCA Quests Journal tab archiving completed, abandoned, and declined villager storylines](/screenshots/docs/mca-quests/progression-journal-tab.webp "Review past contract outcomes, titles, and community reputation milestones inside the Journal tab.")

### Default reputation tier ladder

| Tier ID | Display Name | Minimum Reputation | Auto-Granted Title |
|---|---|---|---|
| `infamous` | **Infamous** | `-100` | — |
| `distrusted` | **Distrusted** | `-25` | — |
| `stranger` | **Stranger** | `0` | — |
| `acquaintance` | **Acquaintance** | `25` | — |
| `friend` | **Friend** | `75` | — |
| `honored` | **Honored** | `150` | `mcaquests:honored_of_village` (*Honored of the Village*) |
| `revered` | **Revered** | `300` | `mcaquests:revered_of_village` (*Revered of the Village*) |

- **Automatic quest reputation:** Any quest that does not explicitly define its own `reputation` outcome or `mcaquests:village_reputation` reward grants default standing based on its `difficulty`: **`2`** for `easy`, **`4`** for `medium` (or unspecified difficulty), and **`7`** for `hard`.
- **Titles:** `9` titles ship built-in (`honored_of_village`, `revered_of_village`, `bellwarden`, `harborhand`, `keeper_of_seasons`, `mender_of_kin`, `roadwarden`, `trusted_hand`, `village_chronicler`). Titles can be village-scoped or global.
- **The Journal screen:** Open via your **Open Journal** keybind or the **Journal** tab in the Quest Log. It displays:
  1. **Village Standing** — Each village's name, current reputation, current tier, progress bar to the next tier, and a **`[View Deeds]`** button (when **MCA: Reputation** is installed) that opens Reputation's standing screen.
  2. **Titles** — Global and village titles earned.
  3. **Completed Quests** — Archive of completed quests and repeat counts.

---

## Hearts & relationship pacing

MCA Reborn uses per-villager **hearts** for friendship and marriage milestones:

| MCA Milestone | Hearts Required |
|---|---|
| Gift a bouquet / begin courting | `10` |
| Considered a friend | `40` |
| Engagement | `50` |
| Greeting threshold | `75` |
| **Marriage** | **`100`** |

Built-in quest heart rewards are balanced by difficulty (**4 / 8 / 14** hearts for easy / medium / hard quests) with multi-day cooldowns on high-payout repeatables, pacing marriage over roughly 12–25 in-game days of sustained quests with one villager. Adjust `heartsRewardMultiplier` in `mcaquests-common.toml` (`0.5` doubles quests needed; `2.0` doubles progression speed), bounded by `minHeartsReward` and `maxHeartsReward`.

---

## Semantic currency & overflow payouts

- **Semantic Currency (`mcaquests:currency`):** Quests request money rather than hardcoding emeralds. By default, payouts use `minecraft:emerald` (`easy` = 1–2, `medium` = 2–4, `hard` = 4–8). Server owners can switch `currencyProvider` to:
  - `VANILLA` — Emeralds (`minecraft:emerald`)
  - `NUMISMATICS` — Create: Numismatics coins (`numismatics:spur` by default)
  - `NUMISMATIC_OVERHAUL` — Numismatic Overhaul Reforged / Reforged Again coins (`numismaticoverhaul:silver_coin` by default)
  - `CUSTOM` — Any item ID in `customCurrencyItem`, optionally overridden per difficulty via `easyCurrencyItem`, `mediumCurrencyItem`, and `hardCurrencyItem` (blank tiers inherit `customCurrencyItem`)
- **Large reward queue:** Immediate item/currency payouts insert up to `16` stacks per tick; any remainder is safely queued on the player and inserted automatically as inventory space opens (surviving logout, respawn, and temporarily missing modded item IDs).

---

## Emergent World Affairs & Living Storytelling (`2.0.0`)

Beyond discrete villager favors and transient Situations, `2.0.0` tracks long-running **world circumstances** (`24` built-in definitions covering harvests, shortages, infrastructure, injuries, disease, crime, disputes, refugees, celebrations, exploration, and politics).

- **4-Tab Quest Book UI:** Open your Quest Book to switch between **Log**, **World & Opportunities**, **Journal**, and **World Chronicle** (`McaQuestsScreen.BookTab`).
  - **World & Opportunities (`OpportunitiesScreen`):** Shows active settlement/regional affairs alongside available & claimed opportunities, filterable by **All**, **Commissions**, **Settlement**, **Personal**, and **Invitations**, with **Accept** / **Join** actions for `personal`, `shared_cooperative`, and `competitive` offerings.
  - **World Chronicle (`ChronicleScreen`):** Displays bounded historical records split between **Confirmed Facts** (`VERIFIED_FACT`) and **Rumors & Hearsay** (`RUMOR` / unconfirmed reports).
- **Non-Combat Lifestyles & Commissions:** Artisans, merchants, scholars, healers, farmers, architects, bards, and diplomats issue non-combat work (`profession_commission`, `investigate_clue`, `social_activity`, `negotiate_agreement`) alongside combat patrols, with `NarrativeWeights.MINIMUM_DISCOVERY_FLOOR = 0.25` ensuring players continue discovering new roles rather than being pigeonholed.
- **Branching Choices:** Active quests carrying a `QuestGraphDefinition` display interactive **Narrative Decisions** inside **Quest Details**, allowing skill checks or negotiated compromises instead of single-track completion.
- **Notification Controls:** Set `[client] narrativeNotificationsMode` (`ALL`, `IMPORTANT_ONLY`, `OFF`) in `mcaquests-client.toml` to tune emergent narrative toasts.
