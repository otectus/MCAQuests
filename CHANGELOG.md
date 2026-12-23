# Changelog

All notable changes to **MCA: Quests** are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.0.6] - 2026-12-23

Upgrade the server and all clients together when updating from 2.0.4 or earlier (protocol 26, introduced in 2.0.5).

### Changed
- **Adaptive Quest UI & localized label sizing:** Reworked Cinematic and Classic layout geometry across the Quest Book, Quest Menu, Project Menu, Notice Board, Detail, Ask, Map Action, and Map Atlases screens so buttons, toolbars, offer tabs, and footers size to their full localized text, wrap onto multiple rows when needed, and collapse the cross-mod Social Journal rail button to an icon on narrow viewports instead of clipping labels with `...` (with concise tab labels synced across all 4 locales).
- **Clean `mcaquests-common.toml` section layout & automatic migration:** Fixed nested TOML section prefixes (such as `[rewards.rewards.*]` and `[rewards.rewards.compat.compat.*]`) so every section writes at its canonical top-level path. Existing legacy `mcaquests-common.toml` files migrate automatically on startup while preserving a backup at `mcaquests-common.toml.bak`.
- **Companion API updates:** Synced compile-only sibling APIs to MCA: Reputation `0.7.3` (logging and reporting when `enableQuestsIntegration = false` disables quest reputation writes in MCA: Reputation) and MCA: Crime `1.0.6` (verifying MCA: Crime API `v1..v2` (`0.7.x`–`1.0.x`) at startup).

### Fixed
- **MCA Reborn `7.7.5`–`7.7.6` compatibility:**
  - Added support for MCA's registry-backed `Personality` class alongside legacy enum builds, normalized legacy personality aliases (`grumpy`↔`crabby`, `shy`↔`introverted`, `lazy`↔`relaxed`, `witty`↔`upbeat`), allowed namespaced add-on personality IDs in `mcaquests:personality` conditions, and updated bundled villager dialogue and NPC motivations for modern personalities.
  - Added support for MCA multi-room building inheritance and merged village IDs (`absorbedVillageIds`) so subsidiary rooms are not double-counted and merged villages stay resolvable.
  - Preserved the family-tree name and profession of materialized missing relatives before MCA's spawn initialization can overwrite them.
  - Made `hasHome` check that a villager's home bed is in its current dimension, extended missing-relative home lookups across all server dimensions, and cached village resident lookups per scan pass.
- **Revived villager givers:** Clearing a villager's death record when they re-enter the world alive, accept a new quest, or are found alive on login reconciliation prevents false "giver died" quest failures after resurrection or zombie curing.
- **Cross-mod escort, death, gift, and right-click arbitration:**
  - Quest escorts now publish the `mcaquests:escort` marker and automatically yield and pause when MCA: Crime sets `mcacrime:detained`, clearing stale escort markers on rejoin or death.
  - Guarded all `LivingDeathEvent` handlers at `LOWEST` priority with `!event.isCanceled()` so deaths canceled by totems or revival mods do not count as kills or trigger giver/sponsor/villager death failures.
  - Lowered MCA Gift handler mixins to priority `950` so quest delivery gifts run cleanly ahead of default-priority (`1000`) listeners.
  - Deduplicated right-click handling across `EntityInteractSpecific` and `EntityInteract` within the same tick for `legacyInteractDelivery` and Mob Compatibility Illager Parley / Witch's Bargain.
- **Server reliability & compatibility fixes:**
  - Periodic situation scans now advance a round-robin cursor across online players when capped by `townsteadMaxVillagesPerPass`, preventing village starvation on busy servers.
  - Isolated per-pass Townstead spirit and building caches by dimension so matching village IDs or coordinates across dimensions cannot collide.
  - Project donations using Numismatic Overhaul purse coins now debit the purse before shrinking inventory stacks and only advance progress by the actual consumed amount.
  - Guarded remaining `PlayerQuestData` mutators under read-only future-schema quarantine, and avoided marking `LIVE_LOCAL` Notice Boards dirty until the business day actually changes.
  - Accepted compatible `1.20-6.0.x` Map Atlases point releases (still bytecode-verified by ASM) instead of pinning exclusively to `1.20-6.0.20`, and switched pending-loot chest detection to a zero-allocation accessor mixin (`RandomizableContainerAccessor`).

## [2.0.5] - 2026-12-22

Upgrade the server and all clients together. Protocol 26 adds the situation instance and definition ids to the situation toast packet.

### Fixed
- **Recurring false "The village needs help! / Empty Granaries" alerts (`mcaquests:famine_relief`, `mcaquests:low_food`):** 2.0.4 still had several ways to see a drop in food that never happened. All of them are fixed:
  - A storage read that skipped a container (missing block entity, a replaced block, a double chest whose other half was missing or mismatched) was still reported as a complete total. A read is now `COMPLETE`, `ABSENT` (no storage building, or a storage building with no chests), `PARTIAL` (with a reason) or `UNAVAILABLE`, and only a complete read is a food count.
  - Food waiting in MCA's tax queue (`Village.storageBuffer`) was added to the granary total. It is reported separately and no longer affects the alert.
  - Only chests that MCA's storage building records are counted. Lecterns, furnaces, barrels and other containers inside the building are ignored. A double chest is counted once, and both halves must be loaded and match.
  - Reading a chest that still had an unopened loot table generated its loot. Such chests are now skipped without being touched.
  - The saved food baseline had no record of which chests it came from. The baseline now carries a storage fingerprint. When the storage changes, after a long gap, or for a baseline saved by 2.0.4, it is reseeded rather than compared.
  - A single low reading opened the situation. The drop must now be seen on two consecutive complete scans, so a chest that is being reorganised no longer triggers it. Incomplete scans never arm, trigger or clear the alert.
  - `LowFoodTrigger.matches` accepted a bare food count with no earlier reading. A signal without a prior above-threshold reading no longer matches.
  - A situation whose dimension could not be found was announced to players in the Overworld. It is now not announced.
  - Notice Board pantry orders treated an unreadable granary as empty. They now skip that reading. A village with no storage building still counts as empty, so pantry orders work as before.
- **Repair of saves affected by 2.0.4:** an open Empty Granaries situation without 2.0.5 evidence in a village that has no storage building is closed quietly once, without failure or reputation penalty. Situations opened by 2.0.5 are left alone.

### Added
- `situationTrace` (common config, default `false`) and `/mcaquests situation trace on|off|config`. They log each food reading, decision, opening and toast recipient, rate-limited, prefixed `[MCA: Quests][trace]`.
- `/mcaquests situation food` shows the nearest village's storage reading, the saved baseline and its open situations.
- Items donated to a village project also count toward that village's open Notice Board orders for the same goods, up to each order's unreserved remainder.

### Changed
- The `low_food` trigger needs two consecutive complete storage scans below the threshold, so alerts can arrive one scan interval later than before.

## [2.0.4] - 2026-12-21

### Fixed
- **Spurious "The village needs help! / Empty Granaries" situation toast on world entry (`McaCompat`, `McaHandles`, `McaBinding`, `SituationDetectors`, `LowFoodTrigger`, `TriggerSignal`, `VillageEconomy`):**
  - `McaCompat.getVillageFoodCount` previously inspected only MCA's `Village.storageBuffer` (the transient pending-tax delivery queue, which defaults to emeralds only and drains immediately into `storage` chests) and returned `0` even when a village had no `storage` building or when the storage field failed to bind — causing `mcaquests:famine_relief` to trigger immediately whenever a player entered a world near a village and repeat every 3 in-game days.
  - Updated `McaCompat.getVillageFoodCount` to count edible items across loaded containers in the village's MCA `storage` buildings (handling double chests without double-counting and returning empty whenever any storage block is in an unloaded chunk or no observable food storage exists) plus any edible items queued in `Village.storageBuffer`, and added `BUILDING_GET_POS0`, `BUILDING_GET_POS1`, `BUILDING_GET_BLOCK_COUNT`, and `BUILDING_GET_BLOCKS` to `McaBinding.MANIFEST` so MCA building block maps bind reliably.
  - Made `SituationDetectors` track a persisted per-village food baseline in `TownsteadSignalStateSavedData` and emit a transition-aware `low_food` signal only when stocked food actually drops from above a `LowFoodTrigger`'s threshold to at or below it, so first sightings, empty emerald-tax storage buildings, flat low stock, and world reloads never cry wolf, while genuine shortages fire once, self-clear when restocked above threshold, and re-arm on recovery.
  - Updated `VillageEconomy.observe` to check `McaCompat.villageExists` and fall back to `0` when no MCA `storage` building exists, preserving Notice Board pantry orders in villages without a storage building while respecting stocked granaries when present.

## [2.0.3] - 2026-12-20

Upgrade the server and all clients together. Protocol 25 carries exact active quest instance turn-ins, optimistic opportunity revisions with server-authoritative claimability, node-bound branching choices, and objective semantics.

### Changed
- First Workday tracks the resident's assigned station separately from cumulative scheduled work. Travel records departure at activation and can recover old saves without resetting deposits.
- Local escorts can visit destinations in sequence. The surveyor and elder use this policy. Wilderness escort settings still apply elsewhere.
- Classic and Cinematic have new icon sets, clearer rewards, cached journal layouts, scroll/focus preservation on live updates, and localized recovery explanations across all shipped locales.
- Player save schema updated to version `3` with automatic non-destructive migration, preserved raw unknown stacks, and read-only protection for newer save schemas.

### Added
- `exclude_entity_tags` on `mcaquests:kill_entity`. A target carrying one of these `/tag` tags does not count. Quests without the field behave as before.
- `mcaquests:workstation_craft`, an objective for work finished at an Immersive workstation.
- `/mcaquests debug hooks` reporting optional mixin/integration probe status and active fallbacks.
- Opt-in `enablePerfTelemetry` config toggle (default `false`) and `/mcaquests debug perf [reset]` for inspecting server snapshot/flush timings and client journal layout cache stats.
- Preview/confirm safety on `/mcaquests repair claims` (`preview` and `confirm`) and pack-grouped deterministic diagnostics in `/mcaquests validate` and `/mcaquests reload`.

### Fixed
- **Scheduling, cooldowns, and maintenance:** Fixed the first periodic situation scan never triggering on new worlds, fixed large quest histories pruning live cooldowns early, cleared Townstead wake flags cleanly on logout/stop, and decoupled archive maintenance from exact tick multiples.
- **Opportunities and multiplayer ownership:** Fixed World Affairs board acceptance to honor full quest eligibility, settlement scope, live recipient binding, and optimistic revisions; kept shared cooperative work joinable after the first claim until full or closed; unified terminal claim release across completion, failure, abandonment, and withdrawal; enforced live-only capacity caps and archetype cooldowns.
- **Exact turn-in, overlapping commissions, and rewards:** Bound ordinary quest turn-ins to the exact selected active copy; solved overlapping delivery/commission demands and unique heirloom items in one validated allocation; frozen base and branch node rewards now share idempotent recovery with non-evicting held queues, operator review for uncertain external payouts, and accurate command return codes on retry/dismissal.
- **Branching graphs, offline consequences, and death reconciliation:** Graph quests now advance without requiring unrelated polling objectives, dispatch terminal `FAILURE`/`ABANDONED` outcomes cleanly, bind choices to the displayed node, preserve branch state in quarantine instead of discarding it during repair, deliver delayed personal consequences on login without evicting queued world consequences, and reconcile online/offline target deaths and notice-board receiver succession accurately.
- **Datapack validation, NPC autonomy, payouts, and UI sync:** Reloads now validate and swap all narrative registries atomically with bounded UTF-16 identifier limits; `offscreenTimeMode` (`pause_unloaded`, `elapsed_capped`, `full_realtime`) applies distinct chunk-safe time accrual and emits resolution events only on real resolution; pending item reward delivery bounds per-tick queue work fairly; receipt consumers receive explicit `GAP` notices when cursors age past retention; Forge narrative packets share the request rate budget; World Affairs sync coalesces to at most one update per dirty player per tick and keeps open journals, detail pages, and boards in sync without per-tick card re-measurement.
- Carried goods can be ready for delivery while still owed. Show remains available until the intended recipient acknowledges a proof.
- Townstead holds count observed intervals and round partial seconds up for the goal. Missing data and offline gaps grant no time.
- **Quest tracker over the boss bars on small or heavily scaled screens (`client/QuestHudOverlay`):** The tracker now wraps to the lane beside the boss bars and hotbar. Screens at least 600 GUI pixels wide are unchanged.
- Institutional commissions could only pay emeralds. One that pays in the server's configured quest currency (`rewards.currency`) was refused without a message. Both are now accepted.

## [2.0.2] - 2026-12-15

### Added
- In `mcaquests:missing_half_of_the_sky`, use a book, charcoal or a magic catalyst on a cartography table. Choose access beforehand with `/mcaquests publication`. The first publication sets access and other players can still verify the discovery.
- Loaded `mcaquests:notice_board` blocks check village food once a minute and on use. Below 18 food, the pantry can request six bread. Reserve a share with `/mcaquests board reserve` and deliver by MCA Gift or `/mcaquests board deliver` at the board.
- Use `/mcaquests board survey` at one village and `publish` at another to link them. Use `deposit` for plain bread, `withdraw` for unsold stock, and `collect` for proceeds. Use `propose` and `vote` for road improvements. Operators can `approve`, `investigate` or `retire` a receiver.

- **MCA: Mob Compatibility `0.4.0+` deep integration (`MobCompatBridge`, `mobcompat_quests`):**
  - Integrated all 14 MobCompat character families (`pillager`, `illager_*`, `witch`, `wandering_trader`, `wandering_winemaker`, `irons_wizard`, `ribbit`, `guard_ribbit`, `kobold`, `dwarf`, `goblin`, `sea_dweller`, `guard_villager`, `recruit`, `worker`) with `76` thematic quests (`mobcompat_quests`), `mcaquests:surrender_mob` & `mcaquests:redeem_character` objectives, `mcaquests:mobcompat_character` condition, non-lethal surrender resolution, and Illager Parley / Witch's Bargain.
- **Illustrated Cinematic Quest UI Theme & Conversations Handoff (`client/gui/cinematic/*`, `ConversationsUiBridge`):**
  - Added the Cinematic parchment theme across the 4-tab Quest Book, HUD tracker, Action Lens, Build Area banner, and toasts (with Classic toggle), plus conversation presence & return-to-talk handoff with MCA: Conversations `2.0.2`.
- **Runecraft Living Economy, Civic Modules & Notice Board (`NoticeBoardBlock`, `NoticeBoardScreen`, `ReturnSummaryScreen`, `narrative/economy/*`, `narrative/civic/*`, `narrative/epistemic/*`, `narrative/justice/*`, `narrative/fieldwork/*`, `narrative/simulation/*`):**
  - Added craftable village **Notice Board** (`mcaquests:notice_board`), `S2COpenNoticeBoardPacket` / `S2CReturnSummaryPacket` (`QuestNetwork.PROTOCOL_VERSION` `"23"` packets `38..39`), `BusinessClockSavedData`, `RegionalSimulationEngine`, `OrderSettlementLedger`, `EpistemicLedgerSavedData`, `EconomyMarketContract` / `ItemProvenanceContract` / `BlockPermissionContract` SPIs, and `/mcaquests repair claims` + `/mcaquests debug economy|simulation`.

### Fixed
- **Stuck Townstead building, construction-order, situation, and village-scoped quests (`TownsteadEvaluation`, `LegacySyntheticBuildingVerifier`, `TownsteadBuildingRegisteredObjective`, `OfferFilters`, `QuestManager`, `QuestRepair`, `TownsteadGuides`, `TownsteadContextLines`, `LocationAnchor`, `BuildNearLocationObjective`, `TownsteadSituationDetector`):**
  - Unified dimension-and-village-scoped building evaluation across offers, acceptance, polling, project census, anchors, and guidance, preserving negative synthetic IDs, distinct `COMPLETE`/`VERIFIED_LEGACY_SYNTHETIC`/`INCOMPLETE`/`UNKNOWN` states, unreadable-vs-empty reports, missing centers, canonical aliases (`butcher`/`butcher_shop`), and explicit tier selectors (`dock_l1` vs `dock_l2`).
  - Added read-only `LegacySyntheticBuildingVerifier` for Townstead `0.7.x` synthetic enclosures/docks whose `blocks2` compound coordinates fail MCA `BlockPos.CODEC` decoding or hit the 8-per-block-id cap, validating loaded live structures (with bounded 2D loaded-chunk closure precheck, suppression/geometry/tier verification, and 20-tick cache) without chunk loading or save mutation.
  - Added three-valued `TriStateCondition` evaluation so unknown/unreadable villages never pass negated `townstead_building`/`townstead_spirit` conditions, required a readable baseline at acceptance (`K_BASELINE_SCHEMA = 2`), excluded pre-existing unchanged entries while allowing incomplete/undersized structures to qualify once finished, and preserved backward compatibility with pre-2.0.2 copies.
  - Replaced generic guidance boilerplate with specific blocker reasons across dialogue, HUD, journal, map markers, and project cards; refreshed client dirty digests on reason transitions even at `0/1`; added `/mcaquests compat townstead buildings`, extended `/mcaquests debug active`, and added confirmation-gated operator recovery via `/mcaquests repair ... accept-building`.
  - Deferred `build_near_location` placements anchored to unbound `townstead_building` sites (`townstead_a_real_workshop`, `townstead_rooms_for_the_road`), replaced order-dependent building situation signatures with sorted per-village snapshots + event/poll deduplication, and fixed bound-village / unreadable-pause / named-spirit semantics in `TownsteadSpiritProgressObjective`, `TownsteadHealthyResidentsObjective`, `TownsteadResidentWellbeingProjectObjective`, and `TownsteadScheduleStreakObjective`.
- **Untranslated Decline button & localization audit (`QuestMenuScreen`, `bog_reckoning.json`, `CapitalsQuestRequirements`, `FtbqCompleteQuestObjective`, `NarrativeDialogueComposer`, `EpistemicFact`, `en_us`/`es_es`/`pt_br`/`zh_cn`):**
  - Added `mcaquests.gui.cinematic.decline` (`Decline` / `Rechazar` / `Recusar` / `拒绝`) and localized remaining literal fallbacks across all 4 shipped locales (`5,469` keys each), with regression coverage in `LocaleParityTest` and `CinematicPaletteContrastTest`.
- **Cinematic quest icon sizing (`icons.png`, `ConversationsUiBridge`):**
  - Aligned `icons.png` (`256x256` / `ICON_SIZE = 32`) and bound MCA: Conversations `2.0.2`'s 11-argument `CinematicHeaderActionSpec` constructor (`iconWidth`/`iconHeight`) so Quests icons render undistorted in Conversations' Cinematic header.

## [2.0.1] - 2026-12-14

### Added
- **Custom currency by quest difficulty (`McaQuestsConfig`, `CurrencyProvider`, `CurrencyReward`):**
  - Added optional `[rewards.currency]` keys `easyCurrencyItem`, `mediumCurrencyItem`, and `hardCurrencyItem` (defaulting to `""`) applied exclusively when `currencyProvider = "CUSTOM"`.
  - Blank or whitespace-only overrides inherit `customCurrencyItem` for partial-override configs without migration; nonblank values are trimmed and validated against the item registry, applying `currencyFallback` (`EMERALDS` or `DISABLE`) directly on malformed, missing, or `minecraft:air` IDs and logging each distinct offending key and ID once per session (cleared on config and datapack reloads).
  - Preserved per-reward difficulty precedence (`reward.difficulty` → `quest.difficulty` → `medium`), all six band min/max bounds, and single `currencyRewardMultiplier` scaling, with explicit datapack `min`/`max` controlling quantity only.
  - Added `CurrencyReward` preview icons on quest offers and accepted quest cards, and persisted resolved currency item snapshots (including skipped `DISABLE` outcomes) alongside rolled amounts on `ActiveQuest`, `ProjectState`, `PendingReward`, and `HeldQuestReward` so accepted quests and offline/delayed project claims never reroll or switch currencies on config changes or reloads, while pre-2.0.1 saves retain stored amounts under global `CUSTOM` rules.

### Fixed
- **Missing sound file for `mcaquests:notice_amended` (`assets/mcaquests/sounds.json`):** Replaced the nonexistent `minecraft:item/book/page_turn1` entry with valid vanilla page-flip sounds (`minecraft:item/book/open_flip1`..`open_flip3`), eliminating resource reload warnings.
- **Duplicate Mob Compatibility bind log (`compat/mobcompat/MobCompatBridge`):** Deduplicated `[MCA: Quests] Bound MCA: Mob Compatibility API` INFO logging so repeated reprobes with unchanged binding state log only once per state transition.
- **Config enum canonicalization (`McaQuestsConfig`, `McaQuests`):** Normalizes enum config values in live `COMMON` and `CLIENT` `CommentedConfig` data to their exact constant names on load and reload for Jupiter config-editor compatibility.

## [2.0.0] - 2026-12-13

### Added
- **World Circumstance System (`narrative/circumstance/`)**:
  - Added persistent, reload-safe `CircumstanceSavedData` (`mcaquests_circumstances`), `CircumstanceTypeRegistry`, and `CircumstanceManager` tracking world situations (`EMERGING`, `ACTIVE`, `ESCALATING`, `RESOLVING`, `RESOLVED`, `EXPIRED`, `RETIRED`) with explicit provenance (`OBSERVED_WORLD`, `EXTERNAL_SIMULATION`, `GENERATED_NARRATIVE`) and authoritative world-state contradiction checks.
  - Added `24` built-in circumstance definitions covering food/resource shortages, damaged infrastructure, missing/injured villagers, unemployment, population growth, refugees, merchant disputes, crime, celebrations, disease outbreaks, political instability, conflict, failed harvests, wildlife, disrupted trade routes, ruins, family difficulty, ambition, construction, rivalries, and academic discoveries.
- **Event-Driven Storytelling Architecture (`narrative/event/`)**:
  - Added `NarrativeEventBus` (bounded `512`-event queue with authoritative preemption, `1,024`-entry dedupe ring, `MAX_RECURSION_DEPTH = 4`, `MAX_CORRELATION_HOPS = 12` cycle breaker, and durable reload persistence in `mcaquests_narrative_events`).
  - Registered `28` versioned built-in `NarrativeEventTypes`.
- **Emergent Narrative Director (`narrative/director/`)**:
  - Added staggered, budget-governed `NarrativeDirector` (`DirectorBudget`, `NarrativeWeights`, `OpportunityTrace`, `StoryArchetypeRegistry`) scoring multi-factor weights across need, NPC motivations, settlement state, player interests, skills, hearts, reputation, history callbacks, proximity, and repetition avoidance while preserving `MINIMUM_DISCOVERY_FLOOR = 0.25`.
  - Shipped `24` built-in emergent `story_archetypes/*.json` and `16` `profession_categories/*.json`.
- **Dynamic Opportunities & Branching Quest Graphs (`narrative/opportunity/`, `narrative/graph/`)**:
  - Added `OpportunitySavedData` (`mcaquests_opportunities`) and `OpportunityManager` separating opportunities from circumstances and accepted quests across `OpportunityOwnership` (`personal`, `shared_cooperative`, `settlement_exclusive`, `faction_exclusive`, `competitive`) and `DiscoveryChannel` (`direct_offer`, `conversation`, `noticeboard`, `correspondence`, `exploration`, `autonomous_rumor`), retiring stale or losing sibling offers atomically.
  - Added DAG branching quests via `QuestGraphDefinition`, `QuestGraphEngine`, `ActiveGraphState`, interactive `NarrativeChoice`, `SkillCheckSpec`, dynamic `ObjectiveSubstitutionRule`, and persistent `DelayedConsequenceSavedData` (`mcaquests_delayed_consequences`).
- **Bounded NPC Agency, Motivations, Professions, World History & Knowledge Dialogue (`narrative/npc/`, `profession/`, `history/`, `dialogue/`, `reward/`)**:
  - Added lazy derived `NpcMotivationEngine` & `NpcProfileSavedData` (`mcaquests_npc_profiles`) plus bounded `NpcAutonomyEngine` & `NpcAutonomySavedData` (`mcaquests_npc_autonomy`) supporting physical delegate handoff and chunk-safe off-screen endeavor progression (`pause_unloaded`, `elapsed_capped`, `full_realtime`).
  - Added `NarrativeDialogueComposer` (`KnowledgeScope` epistemic filtering & `rumor_frame` hearsay framing) and `6` built-in `narrative_dialogue/*.json` pools.
  - Added `WorldHistoryService` & `WorldHistorySavedData` (`mcaquests_world_history`) with verified fact vs rumor provenance, configurable significance filtering, settlement era compaction, and `WorldChronicleProvider` integration.
  - Added `ItemQualityRegistry`, `RewardEconomyGuard`, `4` new objectives (`profession_commission`, `investigate_clue`, `social_activity`, `negotiate_agreement`), `6` new conditions (`circumstance_active`, `world_history`, `knowledge_flag`, `profession_recognition`, `apprenticeship`, `npc_motivation`), and `8` new rewards (`professional_recognition`, `narrative_consequence`, `knowledge_unlock`, `apprenticeship_grant`, `social_invitation`, `trade_agreement`, `skill_training`, `divine_favor`).
- **Ecosystem Integrations, SPI Contracts & Protocol `"22"` UI**:
  - Added public `NarrativeApi`, `IntegrationContracts` (`13` SPIs), `McaQuestsClientApi` 2.0 views (`ClientOpportunityView`, `ClientChronicleView`, `ClientChoiceView`), and zero-static-link optional adapters (`MobCompatBridge`, `RunicSkillsCompat`, `RunicClassesCompat`, `RunicRacesCompat`, `RunicGodsCompat`, `RpgLoreCompat`, `ImmersiveCraftingCompat`, `KingdomNarrativeBridge`) plus `FutureIntegrationContracts` honest `contract_only` providers.
  - Upgraded MCA binding to include optional genetics/family-tree gender lookup (`McaHandles#genderName`).
  - Bumped `QuestNetwork.PROTOCOL_VERSION` to `"22"` (`S2CSyncWorldAffairsPacket`, `C2SRequestWorldAffairsPacket`, `C2SAcceptOpportunityPacket`, `C2SSelectQuestChoicePacket`, `S2CNarrativeNotificationPacket`).
  - Expanded Quest Book (`McaQuestsScreen`) to `4` tabs adding `OpportunitiesScreen`, `ChronicleScreen`, `NarrativeToast`, interactive choice buttons in `QuestDetailScreen`, and `[client] narrativeNotificationsMode`.
  - Added `/mcaquests narrative|circumstance|event|opportunity|graph|npc|history|repair narrative` commands, `7` draft-2020-12 JSON schemas exported by `/mcaquests export-schema`, `NarrativeContentValidator`, sample packs `11_emergent_shortage_arc` & `12_artisan_commissions`, `[narrative]` config section (`23` keys), and `156` new translated strings across `en_us`, `es_es`, `pt_br`, and `zh_cn`.
  - Added full deterministic multi-day & multiplayer simulation (`EmergentWorldSimulationTest`) and performance benchmark suite (`NarrativePerformanceBenchmarkTest`).

### Changed
- Bumped `mod_version` to `2.0.0` (`gradle.properties`) and extended `PlayerQuestData` save schema to `2` with backward-compatible optional fields.
- Fixed `JournalService` to aggregate village reputation across all loaded dimensions plus unloaded composite village entries.
- Fixed `ProjectManager` (`syncRelevantProjects`) to scope project sync updates to participants, active menu viewers, and players within `256` blocks rather than broadcasting globally.
- Expanded `build.gradle` `apiReadModel` closure with the new `2.0.0` quest narrative graph and `ActiveGraphState` API types.

### Documentation
- Authored [Architecture Overview](docs/ARCHITECTURE_2_0.md), [Circumstances & Narrative Director](docs/CIRCUMSTANCES_AND_NARRATIVE.md), [Public & Integration API](docs/INTEGRATION_API.md), [Event & Consequence Contracts](docs/EVENT_AND_CONSEQUENCE_CONTRACTS.md), [Save & Datapack Migration (2.0.0)](docs/MIGRATION_2_0.md), [Manual Testing Procedures](docs/MANUAL_TESTING_2_0.md), [Performance Report](docs/PERFORMANCE_REPORT_2_0.md), and [Final Implementation Report](docs/IMPLEMENTATION_REPORT_2_0.md), and updated `README.md`, `DATAPACK.md`, `CONFIG.md`, and `docs/*` guides.

## [1.9.3] - 2026-12-09

### Fixed
- **Villager profession-change quest & offer reconciliation**:
  - Unified giver and condition profession eligibility via `ProfessionEligibility` (`GiverSpec.professions()` plus Kleene three-valued evaluation of `ProfessionCondition` inside `AllOf`/`AnyOf`/`Not`, ignoring unrelated offer-time conditions such as hearts or weather) and wired both `OfferFilters` and `QuestManager.givenBy` to it.
  - Added persisted overworld `SavedData` ledger (`VillagerProfessionsData`, `"mcaquests_villager_professions"`) recording each villager's latest profession and bounded recent transitions (`MAX_ENTRIES = 8192`, `MAX_TRANSITIONS_PER_VILLAGER = 8`) so offline players, relogs, and world restarts reconcile `A -> B`, profession loss, and `A -> B -> A` cycles even when chunks are unloaded.
  - Extended `OfferSession` (`pruneForProfession`, optional `"profession_reconciled"` watermark) and `OfferSessionService` (`reconcileProfession`, `reconcileSessionProfession`) to drop ineligible unaccepted slots and set-scoped `UNTIL_REFRESH` declines while preserving shared/generic slots (with frozen templates and voiced dialogue) and timed `declineCooldownTicks` cooldowns.
  - Added `QuestManager.withdrawForProfessionChange` and server-side guards across `QuestManager` (`sendMenu`, `accept`, `decline`, `turnIn`, `completeQuest`, `selfComplete`, `canTurnInAt`, `notifyExternalObjective`), `DeliveryService` (`viewsFor`, `recipientActives`, `commitOnce`), and `QuestProgressEvents` (login, 1 Hz tick, objective credit): invalidated active quests leave without granting rewards, recording completion/failure/abandonment, setting cooldowns, or consuming `ONCE` allowances, while immediately syncing `ClientQuestData` and rejecting stale accepts, deliveries, and turn-ins.
  - Added vanilla-only `VillagerProfessionMixin` (`Villager#setVillagerData`) and `VillagerProfessionEvents` to reconcile live transitions immediately, refresh `ProjectMenuSessions`, notify open screens via `QuestMenusStaleS2CPacket`, and reconcile pre-1.9.3 saves by issuer UUID on `EntityJoinLevelEvent` while failing safe for unloaded villagers, missing definitions, backdated situation quests, and external contracts (`active.isExternal()`).
  - Added localization key `"mcaquests.message.giver_profession_changed"` across `en_us`, `es_es`, `pt_br`, and `zh_cn`.

### Changed
- Bumped mod version to `1.9.3` (`gradle.properties`).
- Added focused regression test suites `ProfessionEligibilityTest`, `OfferSessionProfessionChangeTest`, and `ProfessionChangeReconcileTest`.

## [1.9.2] - 2026-12-05

### Fixed
- **External contract durability & receipt capture**:
  - Added explicit `DeliverySource` tracking (`DELIVERY_BUTTON`, `DELIVERY_GIFT`, `TURN_IN_DELIVERY`) and transactional delivery receipt recording alongside inventory consumption.
  - Captured completion receipts for `external:<consumer>|<binding>` contracts even when the consumer has no prior receipt lease (`CompletionReceiptOutbox`).
  - Migrated `PlayerQuestData.copyFrom` and persistence to preserve external contract ledgers, pending completion receipts, and `adoptConsumer` consumer-rename mappings across death/dimension transitions.
  - Updated `ExternalContractApi.adoptConsumer` to transfer unacknowledged external receipts cleanly alongside institutional commission receipts and retire legacy consumer entries safely.
  - Set `mcaquests:external/contract` (`contract.json`) `turn_in.mode` to `original_giver`, fixed `ExternalContracts` `failQuest` status reporting (`FAILED`), and preserved `BuiltinPack` `enableDefaultQuestPack = false` exclusion state cleanly.
- **Runecraft RPG compatibility & optional mod safety**:
  - Updated `BountifulMixinPlugin` to match obfuscated/Kotlin `$`-suffixed Mixin handler names (`tryCashIn`), preserving Bountiful completion hooking across packaged jars.
  - Added `NumismaticPurseBridge` (reflection-only, zero hard dependency) supporting Numismatic Overhaul player purse balances (`bronze_coin`, `silver_coin`, `gold_coin`) across `InventoryTransfer.Plan`, `DeliveryService`, `ObtainItemObjective`, `ItemDeliveryObjective`, `ObjectiveSupport`, `DonateItemObjective`, and `QuestManager`, including partial physical + purse reservation and rollback safety.
  - Added `HarvestAndChopCompat` listeners for `RightClickHarvest` (`AfterHarvest`) and `TreeChop` (`BeforeFellEvent`) so harvested crops and chopped trees credit `break_block` objectives cleanly without vanilla `BlockEvent.BreakEvent`.
  - Expanded bundled tags for Runecraft RPG compatibility (`ordinary_torches.json` for Hardcore Torches, `harbor_catch.json` for Tide fish, `villages.json` for modpack village structures).
  - Registered `KingdomCompatProvider` (`mcakingdoms` / legacy `ultima_kingdoms`) in `CompatRegistry` with locale keys across `en_us`, `es_es`, `pt_br`, and `zh_cn`, wired `IntegrationRequirements` capability checks, and reduced duplicate load-time warnings via `QuestDataLoader` (respecting `logMissingOptionalContent` and `debugLogging`).
- **Quest engine, situations, projects, Wayfinder & UI**:
  - Split oversized and unstackable stacks (`PendingItemRewards.splitStacks`) in `PendingItemRewards` and `ItemRewardDelivery` so full-stack/unstackable payouts never exceed item max stack limits.
  - Fixed escort hold lifecycle in `EscortEntityObjective` and `QuestManager` (`isHoldingUnengaged`, `releaseUnboundHolds`, cleanup before state removal in `completeQuest`/`abandon`/`failQuest`).
  - Paused hold-duration timers without resetting elapsed progress when entities/villages unload (`TownsteadHealthyResidentsObjective`, `TownsteadStateObjective`, `TownsteadResidentWellbeingProjectObjective`).
  - Keyed `SituationInstance`, `SituationSavedData` (`dimension|villageId`), `SituationManager`, `SituationFocus`, and `DynamicOfferSource` by dimension so settlements across dimensions with matching IDs never collide on cooldowns or state (migrating legacy Overworld saves safely).
  - Hardened `TownsteadSpiritProjectObjective` validation (`points_delta` vs `target_tier`, `targetTier` + `spirit` matching), project phase `guidance` validation (`ProjectValidator`, `ProjectPhase`, `ProjectDefinition`), scope profession checks (`ScopeResolver`, `ProjectManager.isEligibleSponsor`), duplicate loader error logging removal, and `DonateItemObjective`/`ProjectPlaceBlockObjective`/`ProjectKillObjective`/`TownsteadWorkforceProjectObjective` availability checks.
  - Fixed lazy baseline freezing (`TownsteadHangoutVisitObjective`, `TownsteadVillagerConversationObjective`), animal breeding/taming proximity and unresolved target filters (`BreedAnimalsObjective`, `TameAnimalObjective`), `TradeWithVillagerObjective` profession matching, `VillagerTarget` `ProfessionMatcher`, `TownsteadSpiritTrigger` guards, dynamic authored situation trigger minimums/holds, cross-dimension `ServerLevel` resolution in `TitleService`/`TownsteadLifecycle`/`TownsteadReward`/`TownsteadReactionReward`, `RegistryVariable.candidatePool` filtering, `ReputationTierCondition` unknown-tier safety, composite condition error preservation (`ConditionTypes`), strict optional codecs on `CrimeStatusCondition`, `TownsteadProfessionTrackCondition` (`TownsteadCareers`), and `READ_POLITICS`/`READ_PROFESSION_SPEC` requirement gates.
  - Refined Wayfinder reveal enforcement (`STANDARD`/`REGION`/`WITHHELD`), `ActionLens`, `QuestWorkFeedback`, `BuiltinGuides`, `QuestMenuScreen` button spacing and askability checks, `QuestAskScreen` scrolling, `McaScreenButtons` overlap avoidance & column wrapping, `PanelGeometry` top inset, `QuestProgressEvents` dirty-marking, `QuestMarkerRenderer` logout cleanup, `MarkerOcclusionSampler` pending bypass, `TurnInCandidates` nearest alive matching, `QuestDetailScreen`/`QuestLogScreen` `"project/"` support and layout refresh, `McaQuestsClientApi` (`available()`, `focus()`), `QuestMarkerHud` alpha propagation, `McaQuestsCommand` (`title clear`, `debugGuidance` projects), `ResolveIncidentReward` fallback, and complete 4-locale key parity across `en_us`, `es_es`, `pt_br`, and `zh_cn` (plus `pt_br.json` for `02_market_day_templates`).

### Changed
- Bumped mod version to `1.9.2` (`gradle.properties`).
- Tightened `.gitignore` (tracking `libs/api/*.jar` vendored compile-only sibling APIs while ignoring other `libs/` and scratch handoff documents), updated `build.gradle`, `mods.toml`, and `gradle/verify-artifact.gradle`, and updated `TownsteadBindingProbeTest` compatibility verification (`townstead-0.8.1-1.20.1.jar`).

### Documentation
- Updated `CHANGELOG.md`, `README.md`, `CURSEFORGE.md`, `CONFIG.md`, `DATAPACK.md`, `TOWNSTEAD.md`, `CLAUDE.md`, `MODMAP.md`, and the `docs/*.md` guide suite to reflect `1.9.2` counts, registered types, Runecraft RPG compatibility, TOML section paths, command syntax, and repaired internal links.

## [1.9.1] - 2026-12-01

### Added
- **External contracts** (`api/ExternalContractApi`, contract version 1): another mod (MCA: Kingdoms 0.4.0 realm jobs)
  can file a quest in the player's journal for its own work. The contract is bound to the mod's id for the work, has its
  own title, item deliveries and reward lines frozen at start, and is given by a loaded MCA villager near the player.
  One contract exists per binding. The placeholder `mcaquests:external/contract` is never offered.
- Each hand-over to an external contract (Deliver, MCA's Gift, the final turn-in) writes a **delivery receipt** in the
  same player file as the inventory change. `deliveries` returns only receipts that a save has been read back holding;
  the owner credits them and calls `acknowledgeDelivery`.
- Reward type **`mcaquests:external_reward`**: a line the owning mod pays from its own funds. MCA: Quests grants
  nothing; the journal shows the state the owner reports with `rewardProgress` (`reserved`, `payable`, `paid`,
  `waiting`, `failed`).
- Completion receipts of external contracts carry `institutionalBinding = "external:<consumer>|<binding>"`.
  `adoptConsumer` hands a legacy consumer's unacknowledged institutional and external receipts to its new name.
- Lang keys in English, Spanish, Portuguese and Chinese.
- **Numismatic Overhaul currency provider.** `currencyProvider = NUMISMATIC_OVERHAUL` pays `mcaquests:currency` rewards
  in Numismatic Overhaul Reforged / Reforged Again coins, by registry id like `NUMISMATICS` (no link to its classes; an
  absent mod takes the `currencyFallback` path). `numismaticOverhaulCurrencyItem` picks the coin and defaults to
  `numismaticoverhaul:silver_coin`: Numismatic Overhaul prices an emerald at 125 bronze, so a silver coin (100 bronze)
  is about one emerald and the default bands keep their meaning.

### Changed
- `ContentTotalsTest` does not count the external-contract placeholder as content.
- `McaBindingProbeTest` also replays MCA 7.7.1-beta.6 and 7.7.2 (latest, 2026-12-01); the manifest binds unchanged.

## [1.9.0] - 2026-11-16

**The Wayfinder Update.** Every active objective now says what to do next, what will count, and how to
recover when the next step cannot be taken — a truthful next step even when it is learning why the world
cannot satisfy the request yet. One server-built guide per task feeds the tracker, the quest log, a new
detail page, the world marker, the map, a villager's directions and a new Action Lens, so none of them can
disagree about who counts, which item is accepted or whether progress is possible. Accepted quests keep
their meaning: guidance metadata sits beside the objectives and never moves a drift fingerprint, and no
credit rule changed.

### Fixed — guidance that said the wrong thing

- **Guidance off is off (W01).** The Follow Next Quest key described its last step as turning the beacon
  off, and the server answered "following nothing" by marking the first quest that could name a place.
  Guidance now has three explicit modes — **Auto** (recommend a task), **Following** (one exact quest or
  project, optionally one objective) and **Off** (no marker, outline or exported map point; the quest log
  still answers) — and Off sends no coordinates at all rather than hiding them.
- **A followed quest is never swapped for another (W02).** A followed quest with nowhere to point used to
  hand the marker to a different quest. It now keeps the marker slot and shows its own explanation; the
  old selection tests that held the substitution policy were rewritten to the new rule.
- **Every hand-in mode is guided (W03).** Guidance searched for a recipient only for `any_villager`; every
  other mode asked whether the loaded original giver qualified. Candidates now come from
  `QuestManager.canTurnInAt` — the hand-in's own predicate — for every mode, then the giver's last
  recorded position (labelled as last seen), then a sentence naming who can take it.
- **"Go to the End" is never silent (W04).** `visit_dimension` returned nothing when no route was known,
  while a dimension-qualified `source` at least printed an instruction. Both now use one typed route answer
  (found, searching, waiting its turn, no known way, unsupported) and say it.
- **A paused quest advertises no work (W05).** Guidance now applies the whole-quest gates progress
  dispatch already applied — a changed definition, a held transfer, a commission whose terms or issuer
  changed, a capital the quest needs, a kingdom or civic condition — before pointing anywhere
  (`QuestManager.executionGate`). One objective waiting on an optional mod still does not stop the others.
- **Rows that share one stack say so (W21).** Two delivery rows needing eight bread each both read "done"
  with eight bread carried, and the quest had no hand-in and no reason. The tracker and the detail page now
  show *"These deliveries need 16 Bread together; you can hand over 8"*, from the same reservation the
  hand-in uses (`QuestManager.aggregateDeficits`).
- A search refused because the server's queue was full, or one that threw, was recorded as "nothing here"
  and not retried for ten seconds (W16). Searches now report searching, deferred, failed and missed
  separately (`LocateCache.State`); only a real miss starts the retry interval, and a deferred search is
  asked again on the next pass. A full structure, biome or block queue signals deferral instead of an
  empty answer; `StructureTarget.locate` and the village-binding search treat it as "pending".
- The world marker's label said *"about"* for an approximate place but never *"last seen"* for a person's
  last known home (W18); it now uses the same three certainties as the tracker.
- Map points were keyed by quest and giver, so a delayed result could attach itself to a later acceptance
  of the same quest from the same giver (W20). They are now keyed by the accepted copy's instance, and
  project points by project instance.
- A followed quest's instance id is no longer minted merely by reading which quest is followed, so an
  untouched save is never written to by guidance.
- A text-only guidance instruction could in principle be drawn by the world marker at 0, 0, 0; the marker
  now skips instruction targets explicitly.
- A family target that could not be resolved to anyone wrote a line to the debug log each time its quest's
  text was drawn. It is now logged once per quest per run.
- A step whose place the pack withholds or shows only as an area was still outlined through walls, which
  showed exactly who and where. Neither highlight path outlines it now, and `highlightAllActiveQuests`
  also outlines nothing while the player's guidance is Off and nothing for a paused quest, the same limits
  the default outline keeps.
- A project phase's guidance block was read for its hints only: a `reveal` was accepted and not applied,
  so a withheld work area or sponsor was still sent, and a `navigation_order` was ignored. Both now apply
  as they do for a quest. A phase's `sources` are not used, and a phase that lists them is warned about
  at load.

### Added — a next action for every task

- `GuidanceSnapshot` now carries a `TaskGuide` for **every** active quest and every village project the
  player takes part in, spatial or not (W06): the verb, the action in a sentence, one more line when
  something is in the way, what comes after, progress with its unit and kind, the place and what that place
  is to the task (where to act, the next leg of the way, a suggested source, an area to search, the area
  that counts), and — under Auto — why it was recommended. Capped at 96 tasks per snapshot, with a count of
  any left out; the primary task is never the one dropped.
- **Recommendations (Auto)** prefer a danger already under way nearby, then the task just advanced (or just
  accepted), then a hand-in ready close by, then nearby work, then work with a place, then anything that can
  be done; quest-log order breaks ties. A pick stands for at least five seconds against a better tier unless
  that tier is urgent, and distance alone never moves it (`AutoFocus`).
- **Preparation before delivery (W08).** While goods are missing, an item objective's next action is
  *Gather 4 more Bread*, pointed at its `source` when it has one, with *Afterward: deliver them to Rowan*;
  once they are carried it becomes *Deliver 6 Bread to Rowan*, pointed at somebody who will accept them.
- **Objective selection (W09).** The journal can follow one objective of a quest or project. Otherwise the
  pack's `navigation_order` is followed, then the first unfinished objective that can name a place, then the
  first unfinished objective with its explanation. Choosing what to recommend never changes credit, which
  stays parallel.
- **A common explanation model (W07).** `api.guide.ObjectiveGuide` answers, for every objective, what to do,
  what counts and what does not, what is in the way, supplies, people and places, the pack's hints and what
  comes next, with execution, location and observation kept as three separate statuses. Every one of the 43
  personal objective types has a provider stating the rule its own code applies (which event earns credit,
  what does not, whether the number can fall); every one of the 10 project objective types is guided by
  `ProjectGuides` from its own `status`/`explain`, the instance's real geometry, and for conversations the
  residency test the credit path applies.
- **Arrival hands over to the action (W11).** A visit-biome or enter-structure objective says *step into it*
  at its marker, a structure's marker says it is a search result rather than an entrance, a work area says
  *You are at the work area. Place 12 Lanterns inside the outline*, and the direction line reads
  *you are here* rather than *0 blocks ahead*.
- **Heights (W10).** Within 48 blocks the direction line adds *about 18 blocks below you* — only for a height
  that is a real reading (a loaded person, a bed, a workstation, an authored point or a verified portal),
  never for a search result's, a horizontal area's or a last-known position's.
- **Conversation rosters (W12).** A `talk_to_profession` or project conversation objective names the people
  nearby who have not counted yet, the count so far, and, when nobody eligible is loaded, says so — without
  promising somebody just out of sight and without ever pointing at somebody already counted.
- **Escort stages, protection clocks and tending (§6.3).** An escort says whether the escortee needs
  finding, approaching, has stopped to wait, or the journey rule is not met yet; a protection says whether
  its clock is running, paused because the subject is not loaded, or paused because the player is too far
  away; tending says when the villager is not hurt enough to count or no remedy is carried. All of it is
  read from what the objective's own poll recorded; guidance never engages, freezes or moves anything.
- **Routes (W22).** `Portals.route` returns typed legs: a lit Nether portal indexed nearby, a portal this
  player has walked through before (revalidated against its blocks whenever loaded, forgotten when broken),
  a stronghold labelled as a place to search for the End portal (never as a verified portal), the End's exit
  portal when its blocks are loaded and lit, and two-leg routes such as the End from the Nether by way of the
  Overworld. A modded dimension is routed only through a portal the player has used whose block is in the
  new `#mcaquests:route_portals` block tag. No scaled coordinate is ever presented as a portal.
- **Last-known whereabouts.** The server remembers where a player's own quest givers were last read while
  loaded (and where they stood at acceptance), and the portals that player walked through (`KnownPlaces`,
  saved in the player's quest data, at most 64 people and 16 portals, expiring after
  `guidanceWhereaboutsMaxAgeDays`). Nothing is searched for or force-loaded, and a sighting is never
  evidence that somebody is alive, dead or still there.
- **Acknowledgements.** When an earned count goes up, a short line appears under the tracker
  (*"The Fevered Word: 2 / 3 people"*), coalesced per quest, with an optional quiet sound and narration
  (`ProgressAckS2CPacket`). What a player carries and held conditions are never announced.
- **Refusals that explain themselves.** A conversation with the right trade that did not count — somebody
  already counted, or not from the quest's village — is explained on screen for the followed quest
  (*"You already spoke with Mira for this quest"*), and every refusal is kept, with build and defence
  refusals, in a 32-entry per-player history the detail page shows.
- **Reward pending.** A reward that could not be paid when its quest finished was held for operators and
  never shown to the player. The tracker now says a reward is waiting, and the top of the quest log lists
  each one with how it is paid (`/mcaquests rewards retry <player> <n>`).

### Added — the detail page, the Action Lens and villager directions

- **Task Details** (a scroll button on every quest card and project in the quest log, or the new **Open Task
  Details** key for the followed task): the next action and why it was recommended, every objective with its
  progress, unit and kind (counted for good, carried now, held, shared), instruction, blockers, supplies,
  people and places, what counts and the pack's hints; whole-quest notes such as a pause or a shared-stock
  shortfall; recent progress; and **Why is there no marker?**, which tells apart guidance off, another task
  followed or recommended, the marker or tracker hidden, a missing map mod, a step done anywhere, an unknown
  place and a paused quest. Buttons: Follow / Stop following, Follow this step, Show area, Copy
  coordinates, Map…, and Inspect in the world. The page is built on the server's ordinary guidance pass for
  a task the player holds; the client's request does no work of its own and lapses after five seconds
  unless the open page renews it. It never transfers goods or claims rewards.
- **Action Lens** (the new **Inspect Quest Task** key, unbound by default, hold or toggle per
  `actionLensMode`; or *Inspect in the world* on the detail page): what the villager, creature or block under
  the crosshair is to the player's tasks — *Talk to Mira: counts toward Library Restoration*, *You already
  spoke with Mira*, *Mira is not from the village this quest is about*, *Rowan can receive this · You still
  need 4 Bread*, *Cobblestone Wall here is expected to count · Inside the area · a new position*, *Outside
  the area by 4 blocks*, *This position already counted*. Every answer comes from the test the credit path
  applies (`BuildNearLocationObjective.preview` and `DefendLocationObjective.preview` were split out of
  their credit methods for this; `SharedObjectiveProgress.hasPlaced` is new) and changes nothing; a
  placement not yet made is only ever *expected* to count. The client asks once when what it looks at
  changes (and every two seconds while unchanged), never per frame; the server checks the target is loaded,
  in the player's dimension and within `guidanceInspectDistance`, and answers "not part of any task" for
  anything else, so it cannot locate villagers remotely. Projected placements use the replaceable-block rule
  the real placement uses.
- **Ask about this quest** on a villager's quest screen, with six questions: *Where should I go? What
  exactly do you need? How do I do that? Why did that not count? Who can help me? What should I do next?*
  The answer is assembled from the quest's own guide and spoken in the villager's name; it cannot name a
  person not known to be eligible. For an objective whose place is withheld, *Where should I go?* gives the
  pack's hints one more at a time instead of the place. Add-ons can reword answers in a villager's own voice
  through `QuestDialogueHooks.addHintResolver` / `McaQuestsApi.registerHintResolver`; the facts are fixed.

### Added — the tracker and the world

- The tracker's heading says the mode (*Quests · Auto*, *Quests · Guidance off*), and each task's card shows
  the action with a shape for waiting, paused and lost states, progress with its unit, the direction line
  with what the place is to the task (*Suggested:*, *On the way:*, *Search around:*, *Work area:*), the
  recommendation reason and one line when something is in the way. **Helpful** (default), **Quiet** and
  **Detailed** presets; the tracker's own text scale; a paused quest's countdown says *paused* instead of
  ticking. Projects are cards too and can be followed.
- The world marker's label leads with the verb (*Talk · Mira — 12 blocks*).
- Work areas are drawn as what counts (W14): a sphere as its slice at the player's height plus its two
  upright great circles, a horizontal area as a ring with posts showing it is a column; the in-area check
  uses the replaceable-block placement rule.
- *Needed for: Bread for the apprentice · 4 remaining* on the tooltip of an item an active quest still
  needs handed over (at most two quests named).
- Map points carry their role in the label, and suggested sources and search areas can be left off the map.
- The quest log has a guidance mode button, and each quest card's next action line.

### Added — config

- Common: `guidanceMostExplicitReveal`, `guidanceRememberWhereabouts`, `guidanceWhereaboutsMaxAgeDays`,
  `guidanceProgressFeedback`, `guidanceInspectDistance`. `autoTrackNewQuests` now means "recommendations
  put a just-accepted quest first"; acceptance no longer pins a quest.
- Client, in new `[client.tracking]`, `[client.directions]`, `[client.maps]`, `[client.inspection]` and
  `[client.accessibility]` sections: `trackerPreset`, `questTrackerScale`, `guidanceAutoAdvance`,
  `showVerticalDirections`, `questMarkerVerbLabels`, `mapWaypointsSuggestedSources`, `actionLensMode`,
  `actionLensShowUnrelated`, `showQuestItemTooltips`, `showProgressFeedback`, `progressFeedbackSeconds`,
  `progressFeedbackSound`, `narrateGuidance`. See [CONFIG.md](CONFIG.md).

### Added — datapack guidance metadata

- An optional top-level `guidance` block on a quest and on a project phase: stable objective `key`s,
  `hints`, `sources` (role `suggested_source`, provider `mcaquests:source_hint`), `reveal`
  (`standard`/`region`/`withheld`, capped by the server) and `navigation_order`. It sits beside the
  objectives, so it never changes a drift fingerprint, and it never changes what counts. A block that does not
  parse is dropped with one log line; one that would bind to the wrong objective is dropped with a warning in
  `/mcaquests validate`; nothing in it can refuse a quest. A vanilla Nether or End structure named by a
  `source` without its dimension is warned about unless the guidance block names the dimension. See
  [DATAPACK.md](DATAPACK.md#guidance--keys-hints-suggested-sources-and-order-190).

### Added — content

- Guidance blocks for **The Nether Relay**, **Trial by Fire** and **Embers and Wart** — whose fortress
  sources never said the fortress is in the Nether — naming the Nether as the source's dimension, with hints;
  and for every phase of **Library Restoration** and **Walls Before Winter** (donations, the distinct-librarian
  rule and what to do when the village has too few, the build area's 32-block allowance and that there is
  no set wall line, where defence kills count).
- The six showcase arcs, eight quests, each teaching one part of the new guidance through play:
  - **A Light on the Road** (a cartographer: reach the next village, then light its approach inside a marked
    work area).
  - **The Master's Measure** (a smith: crafting an item and handing it over are two steps, and owning one
    does not count).
  - **The Archive's Missing Page** (a librarian: two witnesses, then a lectern whose place is withheld and
    found through hints that escalate each time a villager is asked).
  - **The Last Door Before Dark** (offered at dusk only to a villager caught out beyond their village: find
    them, walk them home with the escort's lead, stay close or they stop, and it counts the moment they are
    inside the village border; five minutes on the clock, which the tracker counts down).
  - **A Place at the Table** (with Townstead, in a village that has no inn: bread for the giver's parent,
    stores for a kitchen, then an inn registered by Townstead, each step saying what counts and why).
  - **A Village Ready for Winter**, a three-stage chain: the stores (coal, with a suggested coal seam to
    mine, and bread), light and shelter around the village centre (pointing at the village's own projects
    for the rest), and the hearth (a cleric, blankets and warm food).
  275 quests ship in the base pack (196 on a plain install, 278 with Townstead and MCA Capitals).
- No new objective type was needed: the showcase quests and the retrofit are built from existing
  primitives, so `visit_checkpoints`, `inspect_target` and `discover_clue` were not added.

### Changed — the cost of a guidance pass

- The planner reads every objective once per pass (its count, whether it is done and whether it can be
  read), and each guide is built from that reading. A delivery row answers the first two by counting the
  player's inventory.
- The per-second pass uses each objective's plain description as its summary. The resolved one, which can
  walk a villager's family tree to name a relative, is built only for the detail page and the Ask screen,
  the two places that show it.
- Each giver's relatives of one kind are looked up once per pass (`McaCompat.beginLookupPass` /
  `endLookupPass`), however often the pass asks about them: to read an objective, place it, name the person
  and outline them.
  Relatives are only ever materialised by progress polling, so nothing in a pass changes the answer.
- The player's MCA name is read only when a text contains `{player}`. Most quest titles do not, and asking
  MCA for the name of a player it has not met yet makes it build and register that player's save data,
  which costs several times as much as the rest of a pass.
- An item delivery still being prepared names who will take the goods without looking for them; the
  search starts once there is something to hand over. The full roster of people a talk objective will count is built for the
  detail page; the per-second pass names the next eligible person its own guidance already found.
- Objective profiles are built once per objective and dropped on a datapack reload or when a provider is
  registered (`ObjectiveGuideProvider.profile` now documents that it must depend on the objective alone),
  and the inventory slot set a count reads is sized for every slot instead of rehashing as it fills.
- Measured on a production Forge 1.20.1 server with MCA Reborn 7.6.26, one player holding ten bundled
  quests, in three runs alternating with 1.8.2 on the same machine. The fixture's GUIDANCE row (every warm
  pass under 2 ms) passes in every run: the settled group's worst pass is 0.88–1.37 ms (1.8.2:
  0.68–1.07 ms). 5,000 further passes average 84–95 µs (1.8.2: 47–53 µs), and 20,000 average 49 µs once
  the larger path is fully compiled. A new player's first pass averages 169–223 µs (1.8.2: 117–130 µs).
  The pass costs more than 1.8.2's because it now builds a guide for every task rather than stopping at
  the first quest that could name a place. With 1, 8 and 32 players holding ten quests each around one
  spot, a round of one pass per player costs a median of 94 µs, 0.72 ms and 2.49 ms (95th percentile
  0.13, 0.82 and 7.84 ms). Each player's pass runs once a second on that player's own tick, so a server
  spreads a round over twenty ticks.

### Network

- Protocol **21**. `QuestGuidanceS2CPacket` carries task guides, the mode, the primary task and player
  notices; `ActiveGuidance` names its accepted copy, objective, verb and role; `QuestTrackC2SPacket`
  says Auto, a focus (quest, objective or project) or Off. New: `GuideDetailRequestC2SPacket`,
  `GuideDetailS2CPacket`, `ProgressAckS2CPacket`, `InspectTargetC2SPacket`, `InspectResultS2CPacket`,
  `QuestHintC2SPacket`. Every list is bounded on decode. Client and server must match.

### API

- New package `dev.otectus.mcaquests.api.guide`: `ObjectiveGuide`, `GuideProfile`, `GuideContext`,
  `ObjectiveGuideProvider`, `GuideVerb`, `ExecutionStatus`, `LocationState`, `ObservationQuality`,
  `ProgressUnit`, `ProgressKind`, `TargetRole`, `HintQuestion`, `QuestHintContext`; and
  `api.QuestHintResolver`. `McaQuestsApi.registerObjectiveGuide` explains an add-on objective type;
  without one, the legacy adapter shows its description and its `guidance` place and claims nothing about
  what counts. `QuestObjective.guidance(...)` is unchanged and still used.
- `QuestDefinition` and `ProjectPhase` gained a `guidance` component; their previous constructors are kept.
  `QuestManager.select`, `executionGate`, `aggregateDeficits` (and `ItemDeficit`), `askHint`;
  `PlayerQuestData.selection`, `setSelection`, `knownPlaces`, `autoAdvance`; `GuidanceSelection`,
  `KnownPlaces`, `GuidanceMeta` and `GuidanceMode` join the API jar's read model.
  `PlayerQuestData.trackIfNothingTracked` is deprecated and now only focuses a quest for a player on Auto.
  `QuestTrackC2SPacket.none()` and `of(UUID, ResourceLocation)` keep their names and meaning for other
  mods' journals (`none()` returns to Auto; it never meant Off to them).
- `/mcaquests debug guidance` prints the mode and, per task, the objective key, verb, execution, location,
  action, place and detail, plus pending rewards and remembered places.
- `PlaceholderResolver.deferringPlayerName(ResolvedTemplate, Supplier<String>)` and
  `ActiveQuest.textResolver(Supplier<String>)` read the player's name only when a text uses `{player}`, at
  most once per resolver. `ActiveQuest.textResolver(ServerPlayer)` now defers the same way; what it renders is unchanged.

### Compatibility and saves

- A save from before 1.9.0 keeps its followed quest as **Following**. A save with quests and nothing
  followed — which meant the player had cleared the pin, since acceptance pinned automatically — becomes
  **Off**, and the player is told once that Auto exists. A save with no quests, and a new player, start on
  **Auto**. The old `tracked` reference is still written while a quest is followed, so a world opened on
  1.9.0 and then on an older build keeps its followed quest. New persisted state (`guidance`,
  `known_places`, `guidance_no_auto_advance`) is versioned; a newer shape is left unread rather than
  misread.
- Guidance resolution keeps the side effects it already had before 1.9.0 (binding a family member the
  first time they are resolved, remembering a relative's name and home for the last-known line); every
  new 1.9.0 read path is read-only.

### Verified

On production dedicated servers, through the reliability runtime fixture, extended for 1.9.0 with the Wayfinder
rows, which run against real MCA villagers and the hand-in's own predicates.

- **Forge 1.20.1-47.4.23, MCA 7.6.26:** all 40 rows of the single run pass, the seven Wayfinder rows among them.
  With guidance off no task carries a place and nobody is outlined, while every task still says what to do. A
  followed quest with nowhere to point keeps the marker slot while the quest beside it could point at a
  cartographer. For each of the four hand-in modes, with the giver loaded and missing, guidance points at the
  villager `canTurnInAt` takes (the giver first, then a colleague of the same trade, or the farmer a
  `specified_profession` quest names) and at nobody when nobody can take it. The Nether, the End and a
  dimension nothing routes to each say what to do (find or build a portal; looking for a stronghold; nothing
  knows how it is entered). A copy paused by a changed definition points nowhere and outlines nobody. Two
  delivery rows rolled to the same bread ask for sixteen. A withheld place is neither sent nor outlined. The
  Override row needs a datapack of its own and is run on its own. 213 quests load (196 shipped, 17 of the
  fixture's), with 0 errors.
- **Forge, MCA 7.7.1-beta.5, Townstead 0.8.0** (`api-v1`, `FULL` with 25 capabilities): 292 quests load, the 79
  Townstead quests with them, A Place at the Table among them; the guidance timing row passes.
- **NeoForge 21.1.250, MCA 7.7.36:** every functional row of the single run passes, the seven Wayfinder rows
  among them. The guidance timing row failed its 2 ms ceiling in each of three single runs (settled group 2.74,
  2.92 and 4.06 ms, with the machine at load 7 to 11 while another project's test suite ran on it); its worst
  walk is each run's first pass after the row's `/reload`, which rebuilds the per-definition caches the drift
  gate (W05) reads. Run on its own, the guidance phase, which has no reload, passes on both jars on the same
  machine: settled 0.80 and 1.14 ms on 1.8.2, 1.15 and 1.22 ms on 1.9.0. The Forge single run passed it at
  1.83 ms and missed it by 56 µs once, at load 6.
- **Found by these rows and fixed:** 1.21 keeps only two chunks around spawn loaded by default, so a villager the
  rows spawned farther out was never found and every Wayfinder row that needed one failed on NeoForge; the
  fixture now loads the rows' own corner of the world first. And the loader refuses two delivery rows for one
  item in a datapack quest, so the shared-stock case is reached the way a world reaches it, through a template.
- **Not run:** anything that needs a game client (the tracker and its presets, the detail page, the Ask screen,
  the Action Lens, item tooltips, narration, keyboard-only use, GUI scales, the world marker, map waypoints on
  JourneyMap, Xaero's and Map Atlases), several players on real clients, the restart rows, the binding probe tasks
  (no binding changed), Capitals, Bountiful, Ice & Fire and FTB Quests at runtime (their guides are checked by
  unit tests only), and the playtest with a new player that the handoff asks for.

### Not done

- The handoff's optional parts: local path assistance around obstacles, recipe-viewer adapters (the detail page
  reads the loaded crafting and smelting recipes itself) and in-world flourishes.
- The three objective primitives (`visit_checkpoints`, `inspect_target`, `discover_clue`): every showcase arc was
  built from existing types, which the handoff makes the condition for adding them.

### Translations

- 566 new keys in each of `en_us`, `es_es`, `pt_br` and `zh_cn`: `mcaquests.guide.*` (verbs, statuses,
  units, the per-type instructions and what-counts lines, blockers, supplies, people, routes, recipes,
  recommendations, acknowledgements, Townstead and project lines, the content hints), `mcaquests.detail.*`,
  `mcaquests.lens.*`, `mcaquests.hint.*`, new `mcaquests.hud.*`, `mcaquests.marker.*`, `mcaquests.map.role.*`,
  `mcaquests.work.talk.*`, `mcaquests.guidance.route.*`, two key bindings and the showcase quests' dialogue.

### Documentation

- CONFIG.md documents every new key, the new meaning of `autoTrackNewQuests`, and corrects the claim that
  a destination in another dimension never gets a map waypoint (W19): JourneyMap and Map Atlases keep each
  waypoint in its own dimension; only Xaero's third-party waypoints are limited to the current dimension.
- DATAPACK.md documents the `guidance` block, the new preparation-before-delivery behaviour, typed search
  outcomes, route legs and the `#mcaquests:route_portals` tag, and the detail page's troubleshooting.
- `docs/audit/WAYFINDER_1.9.0.md` records the implementation against the handoff, finding by finding, and
  `docs/audit/WAYFINDER_1.9.0_CONTENT_MANIFEST.md` is the per-objective content manifest, regenerated by
  `BuiltinGuidanceTest`.

### Tests

- New: `GuidanceSelectionTest` (rewritten to the new policy: no substitution, off sends no places,
  placeless tasks are carried, the cap keeps the primary), `AutoFocusTest`, `GuidanceSelectionStateTest`
  (migration of old saves, round trip, instance-bound focus, auto-advance), `KnownPlacesTest`,
  `SearchOutcomeTest`, `GuidanceMetaTest` (codec strictness, lenient field, validation, navigation order,
  fingerprints unchanged, region reveal), `AggregateDeficitTest`, `BuiltinGuidanceTest` (every registered
  type has a provider; every shipped objective — base, compatibility packs, every template variant and both
  ends of every count range, situation offers — has an instruction and what-counts lines whose keys exist in
  all four locales; the shipped guidance blocks raise no warning; writes the content manifest).
  `GuidanceCodecTest`, `GuidanceDirtyDispatchTest`, `SaveFixtureRoundTripTest`, `ReliabilityWireShapeTest`
  and `ContentTotalsTest` updated for the new shapes, protocol and counts.
- `WayfinderPacketCodecTest`: every packet 1.9.0 added or reshaped round-trips byte for byte (the track
  request in each of its seven forms, the detail request and page, acknowledgements, the Action Lens
  request and answer, villager directions), and the lens answer and acknowledgement lists are bounded.
- `TemplateResolutionTest.deferredPlayerNameIsReadOnlyWhenUsedAndOnlyOnce`: a text without `{player}` never
  asks for the name, and a text that uses it twice asks once.
- The production-server fixture's single run gained the Wayfinder rows (`WayfinderRows`), run against real
  MCA villagers and the hand-in's own predicates: `WAYFINDER-OFF` (W01: no place for any task and no
  outline, every task still answered), `WAYFINDER-FOCUS` (W02: a followed quest with nowhere to point
  keeps the marker slot), `WAYFINDER-TURNIN` (W03: all four hand-in modes with the giver loaded and
  missing, compared with `canTurnInAt`), `WAYFINDER-ROUTE` (W04: the Nether, the End and a dimension
  nothing routes to), `WAYFINDER-PAUSED` (W05), `WAYFINDER-SHARED-STOCK` (W21, reached the way a world
  reaches it: a template whose two item variables were both rolled to bread, since the loader refuses
  two rows for one item) and `WAYFINDER-WITHHELD` (G42), with eleven `mcaqrt:rt_wf_*` fixture quests.
- The fixture's guidance row gained three profiling aids that it reports but never judges:
  `-Dmcaquests.rt.guidanceSoak=N` runs N more passes for the first player, so a sampling profiler attached
  to the server sees enough of them; `-Dmcaquests.rt.guidanceNewPlayers=N` times the first pass of N more
  players; and `-Dmcaquests.rt.guidanceCrowd=1,8,32` times rounds of one pass for every player of a crowd
  gathered around one spot.

## [1.8.2] - 2026-11-01

**Townstead 0.8.0, the release.** Townstead 0.8.0 shipped on 2026-10-31 (Forge 1.20.1) with the public
`api.v1` MCA: Quests had been built against in prerelease form. 1.8.2 builds against the released API, reports
honestly what the installed Townstead can do, respects what each world has switched off, and fixes the career,
building and journal behaviour a source review against the release found. It adds objectives for what 0.8.0
can prove -- work done, an order set up, stock kept, a need held in its band, hangout visits, villagers talking
-- records outcomes in Townstead's Chronicles, reads politics, and ships a small set of content on them.
Accepted quests and projects keep their meaning: every changed rule applies to copies accepted from 1.8.2 on,
or migrates an older copy once and only from evidence. Townstead 0.8.0 for NeoForge 1.21.1 has not been
released; the NeoForge port carries the same changes, compiled against the same released API.

### Changed — built against the released Townstead 0.8.0 API

- The Townstead API pin moves from the prerelease `aaa558a` to the 0.8.0 release, `c0c1634`. The release
  reports API **version 1 revision 2**; the prerelease reported revision 4. Revision numbers are not compared
  anywhere -- features are probed -- so neither build is refused for its number. The release adds the settings
  API, world-settings events, reworked politics (factions, governance, seats, bonds), `VillagersApi.setRoot`,
  `VillagesApi.within` and a culture registry, and removes the prerelease's organisation/polity politics types,
  none of which MCA: Quests had used. Nothing from the API is shipped; Townstead supplies it at runtime.

### Fixed — a capability that breaks stops being reported bound

- The typed bridge used to report every capability bound whenever the API generation was 1, and a call that
  later raised a `LinkageError` was logged while its capability -- and `FULL` -- stayed. Each capability now
  names the `api.v1` methods it stands on (`ApiCapabilityProbe`): they are probed against the installed
  Townstead at startup, a method whose only body is the API's permissive default does not count, a drifted
  method takes down exactly its own capabilities (and turns `FULL` into `PARTIAL`, withholds new offers that
  need them and pauses accepted quests that read them), and a drifted method is not called again.
- New offers are refused for a capability lost mid-session (`INTEGRATION_UNAVAILABLE` in `/mcaquests debug
  quest`); the loader only judged definitions against what was bound when they were parsed.
- Ten capabilities are new, for Townstead 0.8's API only: `READ_SETTINGS`, `READ_CAREERS`, `READ_NEED_LEVELS`,
  `READ_WORK`, `OBSERVE_WORK`, `READ_STOCK`, `READ_HANGOUTS`, `OBSERVE_CONVERSATIONS`, `RECORD_CHRONICLES` and
  `READ_POLITICS`. Status is now measured against what the binding path can offer: the reflective 0.7.x binding
  offers the fifteen legacy capabilities and is still `FULL` with all fifteen. Townstead events added in 1.8.2 are
  subscribed one by one; one that cannot be subscribed costs only its own capability.

### Added — world settings are respected

- Townstead 0.8 lets a world switch systems off (`careers`, `work`, `shifts`, `hangouts`, `spirit`, `calendar`,
  `reactions`, `roots`, `chronicles`, `politics` and more) and gives each need its own switch.
  `TownsteadFeatureAvailability` reads them when the server starts, when the Overworld loads, on Townstead's
  `WorldSettingsChangedEvent` (which is not posted at load), and every ten seconds in case a report was missed.
- Every Townstead objective, project objective, situation trigger and reward declares the systems and needs it
  runs on. A new offer that needs a switched-off one is withheld (`TOWNSTEAD_SYSTEM_OFF`), a project is not
  sponsored, a situation does not open; accepted content pauses through the ordinary suspension path with the
  reason, its progress kept and its deadline stopped, and resumes untouched when the system is switched back on.
  A reward whose system is off does not withhold its quest; its card says it will not be given. Open views are
  refreshed when a switch changes. Townstead's own `quests` switch (its quest ledger) is never consulted.
- An objective reading a need Townstead is not simulating for its villager -- thirst without a thirst mod,
  temperature without a temperature mod -- pauses with that reason instead of waiting forever.

### Fixed — profession goals are about the career they were accepted for

- `townstead_profession_progress` read the career a villager practised *at each poll*: a named farmer goal with
  `require_current_profession: false` could be met with butcher experience, an absolute tier or XP goal naming
  no career followed the villager into any new trade, and even a named XP delta measured from the current
  career's XP. It now binds the subject, the canonical career and -- for an XP delta -- that career's own
  starting experience at acceptance, for every goal form, and reads the bound career's own stored progress
  (Townstead 0.8's career profiles). `require_current_profession: true` pauses while another career is practised
  and never moves the goal; `false` keeps counting the bound career (on 0.7.x, which can only read the career
  practised now, it pauses with the reason). A villager with no trade -- Townstead 0.8 reports them as
  `minecraft:none` -- practises no career, so they never bind one and a workforce count passes them by.
- Careers are resolved through Townstead's own registry: an alias binds the career it aliases, namespaces are
  kept (`othermod:farmer` is never merged into `minecraft:farmer`), a bare name shared by two careers is refused
  as ambiguous, and a career a datapack removes pauses the objective, naming it. Offer checks now use the
  subject the objective will be about, so a quest about a related villager no longer tests the giver's track.
- **Migration of quests accepted before 1.8.2**, once and by evidence: a named career is the career; the career
  the old code froze for an XP delta is kept; an absolute goal that recorded nothing binds the career its
  villager practises the first time 1.8.2 reads them, logs it, and never moves again. No historical XP baseline
  is invented. Recorded in the objective's progress as `townstead_career`, `townstead_career_binding` (2) and
  `townstead_career_source`.
- Rank names are each career's own where Townstead defines them, always with the number beside them (Townstead
  0.8 publishes them already in the server's language); the profession objectives no longer assume five
  universal Novice-to-Master ranks.

### Added — player careers

- `mcaquests:townstead_player_career` objective: the player's own career progress (`career`, one of
  `xp_delta`/`target_xp`/`target_tier`, `require_acquired`). Its own type, so no villager selector changes.
- `mcaquests:townstead_player_career_xp` reward: career experience for the player. The only Townstead write made
  to a player; needs, skills and reactions stay villager-only.

### Changed — workforce projects say what they count

- `townstead_workforce_project` gains `career_scope` (`current`, the default, or `any_acquired`: any career a
  resident has acquired, each read from its own progress, a resident counted once), `count_mode` (`high_water`,
  the default and the only behaviour before 1.8.2; `current_roster`, residents qualified now by per-resident UUID
  evidence, dropping one who dies or leaves; `distinct_trained`, residents trained during the project, kept once
  achieved) and `last_known_max_age_days` (the resident register under the wellbeing objectives' rule). Every
  existing pack keeps its behaviour. The card names who was counted and who is below the rank, how many residents
  could not be observed, and which rule the count follows. The village is read in the project's own world only.
- A `listed` profession now matches by canonical career, so a pack listing `farmer` matches `minecraft:farmer`
  (before 1.8.2 the bare name never matched anything).

### Fixed — building quests read the village they were accepted for

- `townstead_building_registered` read the giver's *current* home through a giver loaded in the player's current
  world, so an unloaded giver or a trip to another dimension stopped all progress, and a giver who moved towns
  took the quest along. It now reads the giver's village frozen at acceptance -- world and id together --
  regardless; a copy accepted before villages were recorded (1.5.1) binds the giver's home once when the giver is
  next loaded in the acceptance world, logs it, and pauses with that reason until then.
- On Townstead 0.8 buildings are read from Townstead's own view of the village (`villages().buildings`), with the
  type Townstead recognises and MCA's completeness flag; the building project's census reads the same way.
- A copy accepted on 1.8.2 or later counts only **complete** buildings, the rule Townstead's spirit and the
  building project already use (progress key `townstead_building_rule` = 2); older copies keep counting every
  registered building, as they were accepted.
- A building leaving a village's register re-seeds the situation baseline silently (`BuildingRemovedEvent`), so a
  later scan no longer reads the removal as a new building.

### Added — the quest journal outside this mod

- `QuestLogEntry` carries a stable `instanceKey` for each accepted copy (its instance id when it has one, else
  quest, giver and acceptance time -- taken without minting an id, so building the log writes nothing), the
  giver's request as `description`, the `rewards` lines, and the `suspensionReason`. Townstead 0.8.0's own journal
  already asks for `description()`, so its MCA: Quests page shows descriptions with no Townstead update.
- `JournalArchiveEntry` carries the `questId` it counts: the archive's durable identity.
- An unchanged log resend no longer replaces the client's active list, and an archive-only change re-issues it,
  so a journal comparing that list by identity (Townstead's does) refreshes exactly when something changed.
- New client-only API, `dev.otectus.mcaquests.api.client.McaQuestsClientApi`: immutable `ClientQuestView`,
  `ClientObjectiveView` (held, delivered, proof-only and actionable hand-overs kept apart), `ClientArchiveView`
  and `ClientProjectView`; `revision()`, one token that stays the same object until something changes; and
  `track`, `untrack` and `openQuestLog(instanceKey)`, which opens the log on that quest and returns to the calling
  screen on close (`QuestLogScreen(Screen, String)`; the no-argument constructor is kept). Every name Townstead
  0.8.0's page reaches by reflection is unchanged and pinned by `TownsteadJournalContractTest`.

### Changed — Townstead rewards say what happened

- A Townstead reward that does not land in full tells the player why -- a daily cap ("could only take 40 of
  120 today"), the career at its ceiling, a system switched off in this world, the server refusing MCA: Quests'
  writes, unmet skill prerequisites, a need not simulated -- instead of a DEBUG line. A failure a later attempt
  could fix (the villager could not be found, Townstead's call failed) is also held for `/mcaquests rewards
  retry`; nothing of it was applied, so paying it again cannot pay twice. A daily cap is reported, never held.
  Reactions stay silent. The default policy is unchanged: a failed Townstead reward still does not block the
  turn-in unless `rewardFailureBlocksCompletion` says so. `canApply` now also checks the world's settings.
- Mutation results are finer: `POLICY_DENIED` (writes refused for this source; a retraining lock),
  `PREREQUISITES_UNMET`, `SYSTEM_DISABLED` and `AT_LIMIT` are new reasons; Townstead's `DISABLED` and `LOCKED` were
  `FEATURE_GATED` and `AT_MAX` was `INVALID_VALUE`.
- `TownsteadReward` grants through one shared path: implementations supply `apply(player, subject)`.

### Added — production and storage (Townstead 0.8)

- `mcaquests:townstead_work_completed`: units of work Townstead reports, after acceptance, by a bound worker or
  any resident of the accepted village, optionally of one career, `verb` or `object`. Counted in work events --
  `unit` must be `work_events`, because Townstead's `magnitude` is no item count -- through one subscription,
  never deduplicated by likeness, never from a player's own work, and counted at the daily XP cap too.
- `mcaquests:townstead_order_configured`: a worksite of the accepted village has an order saying what the quest
  asks (item, mode, target, unpaused, career). Re-read every poll; order positions are never remembered. Proves
  configuration, not production; an offer to a village with no worksite says so.
- `mcaquests:townstead_stock`: the accepted village's recognised storage holds enough of an item or tag for a
  stretch. Observed, never taken; a zero or a reading from an unloaded village pauses rather than resets; counted
  in the village's own world.
- Project twins `mcaquests:townstead_work_project` and `mcaquests:townstead_stock_project`. A project receives
  each work report once, however many players are online.
- "Exactly this order produced this much" stays unavailable: Townstead's API publishes no order id or production
  record (see `docs/TOWNSTEAD_API_REQUESTS.md`).

### Added — needs on their own scales (Townstead 0.8)

- `TownsteadNeedsView` keeps every need's structured level -- value, range, neutral point, band, crisis flag,
  whether it is simulated -- and body temperature. New query paths `needs.levels.<need>.band` (and `.value`,
  `.min`, `.max`, `.neutral`, `.fraction`, `.crisis`, `.enabled`) and `needs.temperature` (°C). A missing body
  temperature is *missing*, never Townstead's sentinel number. The existing numeric paths and the fatigue
  inversion are unchanged.
- `mcaquests:townstead_need_band`: a villager's need held in one of Townstead's named bands for a stretch;
  two-sided, so comfort sits in the middle of the temperature scale. Needs and bands are validated at load
  against 0.8.0's; a need not simulated pauses it and never satisfies it.
- When a villager eats or drinks, the objectives watching their needs are polled at once (at most every five
  ticks) rather than at their next interval. That says nothing about who supplied the food.

### Added — village social life (Townstead 0.8)

- `mcaquests:townstead_hangout_visit`: hangout visits Townstead reports as *successful*, each visit once by its
  id, optionally at one `venue`; village residents placed by MCA residency or, unloaded, by Townstead's register,
  never by loading a chunk.
- `mcaquests:townstead_villager_conversation`: conversations villagers hold with each other. Never a player's
  conversation, which stays `talk_to_profession`'s through the existing conversation service.
- Query source `hangout`: the visit the target is on (`phase`, `venue`, `exitReason`).

### Added — Chronicles

- Selected outcomes -- Townstead quests completed, projects finished, situations resolved -- are recorded as
  stories in Townstead's Chronicles under `mcaquests:` trigger keys, with templates bundled in Townstead's own
  format (`data/mcaquests/chronicle_event/`). Which outcomes is data: `data/<ns>/mcaquests/townstead_chronicles/`.
  Quest completions are read from MCA: Quests' public completion receipts as the consumer
  `mcaquests:townstead_chronicles`, after the turn-in, from subscription onward. Best effort, said plainly: each
  receipt is offered once and acknowledged whatever the answer, nothing is retried, nothing is paid from a story.
  Switch: `compat.townstead.recordChronicles`; the world's `chronicles` switch also stops it.

### Added — politics, read-only

- `mcaquests:townstead_faction` condition: the giver's settlement is held by a Townstead faction of a kind, with a
  minimum legitimacy or band. `mcaquests:townstead_authority` condition: Townstead's own answer to whether the
  player may use a capability for that faction; its reason goes to the debug log. Nothing equates a Townstead
  faction with an MCA: Kingdoms settlement or an MCA: Reputation community, and MCA: Quests writes no politics.
- `VillagersApi.setRoot` is never called: it re-rolls a villager's identity.

### Added — content

- Five Townstead quests and one project, each gated on the capabilities it reads: **The First Order Sheet** (set
  up any order, then six units of village work), **An Apprentice's Rank** (a villager's own career to rank 2, any
  career with a track that reaches it, datapack careers included, named in its own rank words), **Warmth for a Cold
  Worker** (offered when Townstead simulates a cold villager's temperature; complete when they have been
  comfortable for 30 seconds), **A Place to Gather** (four successful hangout visits and three conversations among
  residents), **A Charge from the Council** (offered where a village council holds the settlement), and the
  project **The Village Larder** (stock the larder, then keep 24 bread in the village's stores for two minutes).
  Bundled totals: 267 quests (78 Townstead), 22 projects.

### Fixed — content audit

- The 73 Townstead quests, 11 projects and 14 situations were audited against 0.8.0. **Heat over the Fields** and
  **A Week Kept Well** read thirst without checking that Townstead simulates it, so without a thirst mod they could
  be offered and never finished; both now gate on `needs.gated` being false, as **Water for the Weary** did.
  Conditions are not part of the definition-drift fingerprint, so copies already accepted carry on. Every other
  Townstead definition gains its system dependencies from its types, with no edit. No id changed.

### Added — validation and diagnostics

- `/mcaquests validate` and the post-reload report name a career that is not registered under that id or a genuine
  alias (or a bare name two careers share), a hangout venue Townstead does not register, and definitions withheld
  because their system is switched off -- each with the definition id and field.
- `/mcaquests compat townstead status` reports capabilities against what the binding path can offer, lists what
  this Townstead does not offer at all, names absent or drifted API members, and prints the world's switched-off
  systems and needs, or that this Townstead does not report them. `probe` covers the new reads and stays read-only:
  the work and conversation events and Chronicle recording are only shown bound, because proving them would write,
  and the work, stock and politics reads say so when the villager beside you has no village.

### Compatibility

- **Network protocol 20** (was 19): `QuestLogEntry` gains `instanceKey`, `description`, `rewards` and
  `suspensionReason`, and `JournalArchiveEntry` gains `questId`. Client and server must both be 1.8.2.
- **Saves: additive keys only.** Objective progress may carry `townstead_career`, `townstead_career_binding`,
  `townstead_career_source`, `townstead_building_rule`, `townstead_building_village`,
  `townstead_building_village_dimension`, `townstead_order_worksite`, `townstead_stock_last`,
  `townstead_hangout_visits`; workforce progress `workforce_evidence`, `workforce_unobserved`, `workforce_baseline`.
  Every 1.8.1 save loads unchanged; migrations are the ones described above.
- **Config:** one new key, `compat.townstead.recordChronicles` (default `true`). See `CONFIG.md`.
- **Datapack types:** new objectives `townstead_player_career`, `townstead_work_completed`,
  `townstead_order_configured`, `townstead_stock`, `townstead_need_band`, `townstead_hangout_visit`,
  `townstead_villager_conversation`; project objectives `townstead_work_project`, `townstead_stock_project`; reward
  `townstead_player_career_xp`; conditions `townstead_faction`, `townstead_authority`; query source `hangout`;
  data directory `mcaquests/townstead_chronicles`. Capability ids for `townstead_available` and
  `compat_capability` gain the ten listed above. Nothing existing was renamed.
- **API (source-compatible):** new package `dev.otectus.mcaquests.api.client` (client-only). `TownsteadNeedsView`,
  `TownsteadVillageBuilding`, `QuestLogEntry` and `JournalArchiveEntry` gain record components, each with its
  previous constructor kept; `TownsteadNeedLevelView` joins the API jar's read model. `TownsteadMutationResult.Reason`
  gains four constants -- a `switch` over it needs a `default`. An add-on implementing `TownsteadReward` itself
  (not in the API jar) must now implement `apply` instead of `grant`.
- **Translations:** 136 keys added in all four locales (objective, reward-outcome, pause, diagnostic, band, rank and
  Chronicle-headline text, and the new content); `mcaquests.objective.townstead_profession_tier`,
  `..._tier_any` and `mcaquests.project.help.workforce.not_vanilla` reworded for career ranks.
- No mixins changed. The Townstead range stays `[0.7.5,0.9)`; Townstead 0.7.x still binds reflectively, exactly as
  before. The MCA range and the probe fleet are unchanged.

### Verified

On production dedicated servers, through the Townstead runtime fixture, extended for 1.8.2 to read world settings,
careers, need bands, a real MCA village, hangout venues, Chronicles and player careers, and to switch a Townstead
system off and on again. Each companion jar was checked against Modrinth's published hash first.

- **Forge 1.20.1-47.4.23, MCA 7.7.1-beta.5, Townstead 0.8.0** (Modrinth `b8VnGFDu`): bound through `api-v1`, variant
  `api-v1-r2`, `FULL` with 25 of 25 capabilities, no unresolved member, all 17 event subscriptions wired. Settings:
  20 systems, three need switches. `/townstead switchboard set systems.careers false` reached MCA: Quests through
  `WorldSettingsChangedEvent` and withheld An Apprentice's Rank (`SYSTEM_OFF: careers`); the reset released it. 17
  careers, the farmer's with its own rank names; a villager's career progress read from its own profile, and a
  player awarded 10 career experience. Need levels with their bands, thirst and temperature reported as not
  simulated. Seven hangout venues. In an MCA village the fixture built: one complete house in Townstead's building
  view, no worksites, the 24 bread in the house's chest counted, no faction. Each of the three bundled Chronicle
  templates recorded a story. All five new quests and the Larder loaded; the probe reported each read working where
  the world had data for it.
- **Forge, MCA 7.6.26, Townstead 0.7.6** (reflective): `FULL` with 15 of 15, the ten 0.8-only capabilities listed as
  not offered, world settings reported as unknown; the four new quests that need 0.8 and the Larder withheld, naming
  what is missing; Chronicles and player career experience unavailable.
- **Forge without Townstead; NeoForge 21.1.250 with MCA 7.7.36 and Townstead 0.7.6; NeoForge without Townstead:**
  each as above for its binding. Without Townstead, its 78 quests, 12 projects and 14 situations are withheld and 189
  quests load; nothing else changes.
- **Found by these rows and fixed:** a jobless villager read as practising `minecraft:none` (above, under careers),
  and the probe leaving out the village-scoped reads when it had no village to read.
- **Observed, not changed:** Townstead 0.8.0's daily career-experience cap is soft. Past the cap, the track's
  `over_cap_percent` (25 unless a datapack says otherwise) still lands, so an award of 100,000, after 25 earlier
  that day, landed 25,161 and the next award was not refused; on 0.7.6 the same award landed 215 and the next one
  was refused. Rewards report what landed either way.
- **Not run:** anything that needs a game client (the journal page, the log's new constructor, keyboard and screen
  checks, MCA: Conversations beside it), credit from live work, hangouts and conversations (Townstead posts those
  only from villagers' own behaviour), a 100-villager performance check, and Townstead 0.8.0 on NeoForge, which has
  no release.

### Not done (outside MCA: Quests)

- Townstead's own MCA: Quests journal page, the exact-order and product counts, idempotent Chronicle emission, a
  building-tracker entry point and snapshots for clothing, aspects, personas and rebirth all need Townstead to
  publish something it does not yet; each is written up in `docs/TOWNSTEAD_API_REQUESTS.md`, and the features
  that need them stay unavailable rather than built on Townstead internals.

### Tests

- New: `ApiCapabilityProbeTest`, `TownsteadFeatureAvailabilityTest`, `TownsteadCareersTest`,
  `TownsteadCareerBindingTest`, `TownsteadEventObjectivesTest`, `TownsteadChroniclePolicyTest`,
  `JournalReadModelTest`, `TownsteadJournalContractTest`, `TownsteadRewardOutcomeTest`. Updated:
  `ApiTownsteadBridgeTest` (drift now unbinds its dependents; finer reasons), `ApiTownsteadEventsTest` (seventeen
  subscriptions; an optional one failing costs only its capability), `ReliabilityWireShapeTest` (protocol 20),
  `ContentTotalsTest`; `FakeTownsteadApi` implements the settings and politics facades; `FakeTownstead` takes
  scripted answers. `TownsteadCareersTest` covers the jobless villager. The disposable Townstead runtime fixture
  (`tools/townstead-runtime-test`, never shipped) gains the 1.8.2 rows listed under Verified.

### Documentation

- `TOWNSTEAD.md`: install (0.8.0 released for Forge only), capability health, the ten new capabilities, world
  settings, career binding and migration, player careers, building scope, the new objectives, conditions,
  reward outcomes, workforce modes, Chronicles, the journal and client API, and what 0.8.0's API does not allow.
  `DATAPACK.md`: the new project objectives, workforce fields and capability ids. `CONFIG.md`: `recordChronicles`.
  New: `docs/TOWNSTEAD_API_REQUESTS.md`. `CLAUDE.md`: the client-only `api/client` package.

## [1.8.1] - 2026-10-30

**Quest work counts where the quest says it does.** A player on 1.7.1 reported Mend the Village Well stuck
at 0/8, stone bricks placed a few blocks from a marker the tracker showed at (-272, 0, 48) while they stood at
about Y 146. The well asks for 8 stone bricks within 12 blocks of the nearest village, and
`build_near_location` measured that 12 in three dimensions from the anchor's own Y. A village anchor's Y is
not a place anyone builds — and this one was very probably the vanilla structure locator's answer, a chunk
corner always at Y 0, which `nearest_village` falls back to when MCA knows no village near the giver. Every
brick at Y 146 was outside a 12-block sphere centred at Y 0, so nothing counted, while the tracker, which
measures across the ground, said the player was there. `defend_location` had the same flaw. The reporter's
world was not available: the vanilla provider is inferred from the chunk-aligned X/Z and the Y of 0, not
observed.

1.8.1 fixes that and the adjacent ways accepted work could fail to count: destinations that moved or lost
their world, positions that collided across worlds, wall torches, multi-block and vetoed placements, the
interaction route MCA actually uses, trade matching, and objectives that could never advance. The well's JSON
is not touched — its count and radius are the same — so copies already accepted carry on without a
definition-change pause, and the reported quest advances on its next valid brick. The NeoForge 1.21.1 port
carries the same changes.

### Fixed — building and defending a village at the height it stands

- **Village areas are measured across the ground.** `build_near_location` and `defend_location` measure
  their `radius` horizontally around a village anchor (`home_village`, `nearest_village`,
  `nearest_other_village`), at any height, whether MCA or the vanilla locator placed the centre. Around a
  `bed`, `workstation`, `villager`, `giver_pos`, `coords` or `townstead_building` the radius stays a sphere,
  so a target that is a real point keeps its height. The rule follows the anchor's type, never a coordinate's
  value — a village whose centre really is at Y 0 behaves exactly the same — and the authored radius is never
  widened (the well is still 12). The boundary is inclusive, measured block-centre to block-centre (a kill
  from where the foe fell), in `long` arithmetic so world-border coordinates cannot overflow. One shared
  evaluator, `quest.target.ObjectiveArea`, replaces the two copies of the distance check.
- The `near` of `breed_animals` and `tame_animal` uses the same area.
- `talk_to_profession`'s `at_location_of` measures a vanilla-located village destination horizontally too.
- `nearest_other_village` selection (`McaCompat.findNearestVillageIdExcluding`) and the
  `mcaquests:giver_distance_from_village` condition compare village centres on X and Z. A village on the hill
  behind the giver no longer loses to one further down the road, and a giver standing in their own square
  below a hill-top centre is no longer "far from home". `require_outside_border` is unchanged.

### Fixed — a job's place is decided when it is accepted, and kept

- **`home_village` and `nearest_village` are bound at acceptance**, from the giver the player is talking to
  and the world they are both in, as `townstead_building` and `nearest_other_village` already were. They used
  to be resolved again on every poll through the giver, so an unloaded giver emptied a home-village job, and
  `nearest_village` then measured from the *player*: walking to another town changed which village the job
  meant. The binding records the world, who placed it (MCA, the vanilla locator, a building) and whether its
  position is only an estimate.
- **The vanilla-village fallback is pinned and bounded.** It searches from the giver's position at acceptance,
  in the acceptance world — recorded on the quest, so walking off or a restart cannot restart it from
  elsewhere — and accepts a village start only within the anchor's own `radius`, horizontally. It used to
  search from the player, bounded only by the search's budget of up to 100 placement regions, so a "nearest"
  village could be thousands of blocks away; the budget now scales with the radius. While it runs, the quest
  says it is finding the destination; when nothing lies within the radius it says so, keeps the progress and
  retries every five minutes.
- **MCA can enrich a binding, never move it.** A vanilla-located village that MCA later takes over (MCA's
  border, with its own 32-block margin, contains the bound position) gains the MCA village id, so arrival and
  village-resident checks use the border; the bound position stays where it was.
- **Quests accepted before 1.8.1 recover only from evidence.** A `home_village` job binds to the village
  recorded for the giver at acceptance; a `nearest_village` job adopts the vanilla fallback 1.7.x recorded for
  it (the reported well very probably has one), or is chosen from the giver the next time the giver is loaded.
  It is never chosen from where the player happens to be; until then the log says so, and an operator can
  bind it.
- Live anchors (the giver, a villager, a bed, a workstation) are read in the acceptance world first, then the
  player's; `coords` mean the acceptance world. An unloaded giver is not treated as dead or gone.

### Fixed — destinations in another world

- **A bound destination keeps its world.** The frozen dimension was dropped on the way from the saved
  binding to the objectives, so the Overworld's coordinates could be evaluated, and drawn, in the Nether.
  `LocationAnchor#resolveTarget(player, active, level)` now answers only in the destination's own world,
  which covers `reach_location`, `escort_entity`'s freezing, `talk_to_profession`'s `at_location_of`, source
  hints and the build and defence areas. Guidance carries the destination's world, so a player elsewhere is
  told which world the job is in instead of being given nothing or a marker through bedrock. Work in another
  world is refused before any coordinate is compared. Progress outside the quest's own world is otherwise
  untouched: dimension, biome, gathering and exploration objectives still work anywhere.

### Fixed — the same coordinates in another world

- **Counted positions carry their world.** `place_block` and `build_near_location` remembered a position as
  three coordinates, so a brick counted at (10, 64, 10) in the Overworld blocked a legitimate one at
  (10, 64, 10) in the Nether. They are now kept per dimension. `break_block`'s memory of blocks the player
  placed is per dimension too, so a block placed in one world no longer stops a natural block at the same
  coordinates in another from counting; the 512-position cap is unchanged.
- **Older history is kept, not guessed.** Positions saved before 1.8.1 have no world. They stay as
  tombstones that refuse those coordinates in every world — they can never let a position count twice — and
  an operator who knows the world can assign it (`legacy-dimension`, below). Nothing is transformed on load,
  so relogs, restarts and `/reload` cannot apply anything twice.
- **A count is never recomputed from the position set.** `build_near_location` used to set its count to the
  number of positions it remembered, so a copy saved with a count and no positions dropped to 1 on its next
  brick. Each new position now adds one.

### Fixed — Torch the Dark accepts torches on walls

- A torch on a wall is `minecraft:wall_torch`, which "exactly `minecraft:torch`" refused — in a quest about
  lighting the wall. A new block tag, `mcaquests:ordinary_torches`, is exactly the standing and the wall torch
  (soul and redstone torches are not in it), named "Torches (standing or on a wall)", and Torch the Dark uses
  it. The block matcher itself is unchanged: nothing else starts treating two blocks as one item.
- Copies already accepted are upgraded in place with every counted torch kept, by a reviewed correction
  (`quest.BundledCompatibleMigrations`, the progress-keeping sibling of 1.8.0's upgrade): only for the
  definition this mod ships, only from the exact old objective, once (`1.8.1/ordinary-torches`). A datapack's
  own Torch the Dark keeps the ordinary drift protection.

### Fixed — placements that make more than one block, and placements another mod vetoed

- **One placement path for quests and projects** (`event.PlacementEvidence`). Forge's multi-block placement
  event (`EntityMultiPlaceEvent`) describes only its first block; every other block the same action placed was
  invisible to both the personal and the project handlers. Every snapshot is now read and grouped into logical
  objects: a bed's head belongs to its foot and the upper half of a door or tall flower to its lower half, so
  four beds count as four, while independent blocks placed together each count. A position reported twice
  counts once, and air is not an object.
- **Credit waits for every veto.** The handlers ran at `LOWEST`, but another listener at the same priority
  can still cancel after them and Forge then puts the old blocks back. Credit is now committed at the end of
  the tick, only for a position that still holds what was placed (the exact state when the action replaced
  the same block, so a doubled slab that was rolled back is not mistaken for a placement), and only to the
  quest copies the player held when they placed it — never to one accepted since, or to anyone after they
  left. A vetoed placement leaves nothing in any position memory. **Projects previously ignored cancellation
  altogether**; a claim-protected placement could count for one.
- **Automation is nobody's work.** A fake player earns no quest or project credit for placing or breaking
  blocks, and nothing is ever attributed to a nearby real player.
- A bulk placement settles each player's quests once, not once per block, and a refusal is not shown when
  something in the same batch counted.

### Fixed — tending and curing through MCA's own right-click

- `heal_entity` and `cure_villager` listened only to `EntityInteract`. MCA answers a right-click from
  `interactAt`, which Forge reports as `EntityInteractSpecific`, and when that succeeds the client never sends
  the packet `EntityInteract` is fired for — so a remedy used on an MCA villager could reach neither
  objective. Both routes are now read, the second report of one click is dropped, and the click is settled at
  the end of the tick once its final cancellation is known: a cancelled click neither counts nor costs a
  remedy. The villager's health and infection are read as the click found them, before MCA's handling of the
  same click could change either.
- With `consume`, the remedy is charged once, from the hand that was used and only if it is still there, and
  one remedy pays for one tending however many quests the click satisfied; a creative player is not charged.
  Main hand only, as before. `heal_entity` remains a tending objective: it does not heal anybody or measure
  health restored. `legacyInteractDelivery` is unchanged and still an explicit opt-in.
- A cure given in the first second after accepting is no longer lost: the infection is read at acceptance.

### Fixed — trading with the merchant the quest names

- `trade_with_villager`'s `profession` is matched under `professionMatchingMode`, for the marker and for
  credit, exactly as `talk_to_profession` matches it; it compared ids exactly, so a profession that counted for
  talking could fail for trading. A named or family `villager` is bound at acceptance and matched through that
  binding, so the merchant the log names is the one whose trades count. A `profession` alone stays open: any
  such merchant will do. Completed trades count; opening the trade screen does not.

### Fixed — objectives that could never advance

- **Empty tags.** An objective whose block, item or entity tag is bound and empty can never advance, and was
  only an operator warning: the quest was offered and an accepted copy sat at 0 in silence. It is now not
  offered, and an accepted copy shows "Paused: nothing on this server is in …" in place of its counter, keeps
  its progress, has its deadline frozen as for a missing optional mod, and resumes on its own when the tag
  fills (`quest.target.TagAvailability`). Nothing is concluded before tags are bound. Covers `obtain_item`,
  `craft_item`, `fish_item`, `heal_entity`, `cure_villager`, `deliver_to_villager`, `break_block`,
  `place_block`, `build_near_location`, `kill_entity`, `defend_villager`, `defend_location`, `breed_animals`,
  `tame_animal` and `interact_block` (whose empty tag was deliberately not "missing", and still could not be
  completed). The villager offer gate and the lost-target pause of the villager objectives are kept.
- **`enter_structure`** checked that its structure exists only when offering. A copy whose structure stops
  existing (a datapack or mod removed) now pauses with that said, and resumes if it returns.
- **`escort_entity`** replaced the relative offer gate every other villager objective has, so an escort of a
  relative who does not exist could still be offered and then sit at 0. It now adds its destination check to
  that gate rather than replacing it.

### Added — the rule, the area and the reason where the player can see them

- **The quest log states the rule** under each unfinished area objective: "Place 8× Stone Bricks within 12
  blocks horizontally of the marked village centre, at any height. Each new position counts once. Place them
  after accepting this quest." — or, around a point, within so many blocks of it; that a vanilla-located
  centre is approximate while the outlined area is exact; which world the job is in when the player is
  elsewhere; and the destination's state while it is being found or waits for its giver. A quest with a
  possession or hand-in objective says which slots count — backpacks and other storage are never searched.
- **Show area** on the log (the village button) outlines exactly the area the server credits, with the line
  above the hotbar saying whether the looked-at block is inside, as a project's build area does; a second
  click hides it.
- **A horizontal area's coordinates are written without a height** ("-272, ~, 48"; copied as `-272 ~ 48`), and
  the marker stands on the terrain the client has loaded, so a locator's Y 0 is never shown as a place to dig
  toward.
- **Work of the right kind that did not count is explained** on the action bar: outside the marked area by so
  many blocks, this position already counted, the job is in another world, the destination is still being
  found or is unavailable, or the quest is paused. Only for the material or foe an active objective asks for;
  the followed quest first; at most one line every two seconds; never when the same action counted.

### Added — inspecting and repairing an accepted quest

- `/mcaquests debug active <player> [instance]` (op level 2) lists a player's quests with their instance ids,
  or inspects one accepted copy — which `debug quest`, an offer explanation, never could: giver and whether
  it is loaded, accepted and current objective fingerprints, reviewed upgrades, why it is paused and its
  suspended time, each objective's progress and counted positions per world (and any legacy ones), the
  self-placed memory, the bound villager, delivered units, each destination's binding status, world,
  provenance, approximation, selection and work radius and how it is measured, a running or finished search,
  the last refusal, the definition's source pack, the protocol, and the copy's repair log.
- `/mcaquests quest repair <player> <instance> <operation>` (op level 3) previews one repair to one objective
  of one copy and changes nothing; the same command with `confirm` (and an optional reason) within five
  minutes applies exactly that, and is refused if the copy changed in between. `rebind <objective>
  giver|here` re-chooses a village or building destination from the giver's current state or binds it where
  the operator stands; `legacy-dimension <objective> <dimension>` gives positions recorded before 1.8.1 their
  world; `credit <objective> <amount>` adds explicit, bounded compensation to counted work (never possession,
  deliveries, time or arrival) and never completes or rewards a quest by itself. Deliveries, rewards, history
  and projects are never touched, nothing is scanned from the world and awarded, and every repair is written
  to the copy's repair log (kept to 16 lines) and the server log with operator, time, change and reason.
  `<instance>` is an instance id, an unambiguous prefix of one, or a quest id the player holds exactly once;
  anything ambiguous is refused. `... preview` shows the same inspection as `debug active`.

### Compatibility

- **Network protocol 19** (was 18): `GuidanceTarget` carries whether it is a horizontal area,
  `QuestLogEntry` carries its rule lines and whether it has an area, `ScopeGeometry.Shape` gains
  `HORIZONTAL_RADIUS`, and `QuestAreaRequestC2SPacket` is new (appended, so no existing id moved). Client and
  server must both be 1.8.1.
- **Saves: additive keys only.** A frozen destination may carry `provenance` and `approximate` (still schema
  1); an active quest `location_searches` and `repair_log`; an objective's progress `visited_dim`, and
  `break_block`'s memory `placed_at`, `placed_in` and `placed_dims`. Every 1.8.0 save loads unchanged. A 1.8.0
  build ignores the new keys, so downgrading is not seamless: it would not see positions counted under 1.8.1
  or the new self-placed memory, and would resolve village destinations live again.
- No config keys and no mixins changed. The MCA range is unchanged; the MCA binding manifest was also
  replayed against MCA 7.7.1-beta.5 (the reporter's build) and resolves.
- **API.** New: `quest.target.ObjectiveArea`, `LocationSearch` and `TagAvailability`;
  `quest.objective.AreaObjective` and `WorkOutcome`; `quest.BundledCompatibleMigrations`;
  `quest.QuestRepair`; `event.PlacementEvidence` and `event.QuestWorkFeedback`;
  `network.QuestAreaRequestC2SPacket`. `LocationAnchor#binding`, `#bindAtAccept`, `#area`,
  `#effectiveNearestRadius` and `LocationAnchor.Binding`; `FrozenLocation` components `provenance` and
  `approximate` (the six-argument constructor is kept), `FrozenLocation.Provenance`, `vanillaVillage`, `live`,
  `effectiveProvenance`, `withVillage`, `samePlace`; `ActiveQuest#enrichLocation`, `#rebindLocation`,
  `#unbindLocation`, `#frozenLocations`, `#locationSearch`, `#recordLocationSearch`, `#repairLog`,
  `#recordRepair`; `ObjectiveProgress#hasVisited(ResourceLocation, BlockPos)`,
  `#addVisited(ResourceLocation, BlockPos)`, `#legacyVisitedCount`, `#visitedCountsByDimension`,
  `#assignLegacyVisited`; `BreakBlockObjective.rememberPlaced` / `consumePlaced` with a dimension,
  `legacyPlacedCount`, `placedCount`, `assignLegacyPlaced`; `BuildNearLocationObjective#credit`,
  `DefendLocationObjective#credit`, `HealEntityObjective#tend`, `CureVillagerObjective#onInteract(…,
  infectedAtClick, …)` and `#prime`, `TradeWithVillagerObjective#matchesProfession`; `GuidanceTarget`
  component `horizontal` (the nine-argument constructor is kept) and `#asHorizontal`; `QuestLogEntry`
  components `notes` and `hasArea` (the eleven-argument constructor is kept); `ScopeGeometry.horizontalRadius`;
  `McaCompat.horizontalDistanceSqr`; `QuestNetwork.protocolVersion`; `QuestManager.sendQuestArea`;
  `ProjectManager.onProjectPlacements`. Deprecated and kept: `ObjectiveProgress#hasVisited(BlockPos)` and
  `#addVisited(BlockPos)`, `BreakBlockObjective.rememberPlaced` / `consumePlaced` without a dimension — they
  record world-less legacy entries. Removed: `QuestProgressEvents.onBlockPlaced` and
  `ProjectProgressEvents.onBlockPlaced` (event listeners, replaced by `PlacementEvidence`). Changed meaning:
  `LocationAnchor#resolveTarget(player, active, level)` and `#resolve` answer empty when the destination is in
  another world, and `#frozen` answers for the four bound anchors. The compile-only API jar's read model gains
  `LocationSearch` and `ObjectiveArea`.
- **Datapack-visible behaviour**: everything above under "Fixed" — village areas measured horizontally;
  `home_village` and `nearest_village` bound at acceptance; a vanilla fallback bounded by the anchor's radius
  (a giver with no village within it now gets "no village found" rather than a distant one); empty tags
  refuse offers and pause accepted copies; `trade_with_villager` professions normalised; the escort relative
  gate; placements counted as logical objects, after vetoes, never for automation; `mcaquests:ordinary_torches`.
- Translation keys (en_us, pt_br, es_es and zh_cn), all new:
  `mcaquests.guidance.destination.{searching, unbound, not_found}`,
  `mcaquests.rule.work.{place, defeat}`, `mcaquests.rule.destination.{searching, unbound, not_found,
  unavailable}`, `mcaquests.rule.area.{horizontal.place, horizontal.defend, sphere.place, sphere.defend,
  approximate, dimension}`, `mcaquests.rule.{possession, hand_in}`,
  `mcaquests.work.{place.outside, defend.outside, place.already_counted, dimension, pending, unavailable,
  paused}`, `mcaquests.tag.mcaquests.ordinary_torches`, `mcaquests.unofferable.empty_tag`,
  `mcaquests.objective.unavailable.{empty_tag, unknown_place}`, `mcaquests.hud.coords_xz` and
  `mcaquests.tooltip.{show_area, hide_area}`. No existing text changed.

### Content audit (recorded, not changed)

Every built-in, conditional-pack and situation objective that counts placements, kills or breaks was
inventoried against its text: 29 files with 33 `build_near_location` and 15 `defend_location` objectives; no
bundled `breed_animals` or `tame_animal` uses `near`.

- **Quests named after a physical feature count a circle around the village centre.** Mend the Village Well
  (12), Rebuild the Wall (24), Torch the Dark ("ring the village edge", 24), Hold the Gate and The Last Stand
  (20), and the gate situations (24) find no well, wall or gate: their area is the radius around the bound
  village centre, which in a large village may not reach its edge. Their radii and dialogue are unchanged — a
  changed radius is a changed objective, and every held copy would pause — and the quest log's rule line now
  says what actually counts. Whether any of these should get a larger radius or different wording is a
  content decision left open.
- Floor and hanging lanterns are one block and both count; so are chains in any axis. `minecraft:candle` is
  the undyed candle only, and adding candles to a counted position does not count it again.
  `minecraft:white_bed` is white beds only (the objective line names the colour). Stone-brick slabs and
  stairs are not stone bricks. `minecraft:flowers` includes tall flowers, which count once per plant.

### Known issues (recorded, not changed)

- A cure that replaces the villager with a new entity is not followed: `cure_villager` tracks the bound
  villager's UUID. Whether MCA 7.7.1's cure keeps the UUID was not verified.
- Positions saved before 1.8.1 refuse their coordinates in every world until an operator assigns them; this
  can cost a player one position per old entry and can never award one twice.
- The last refusal `debug active` shows is kept in memory only, and is lost on restart.

### Tests

- New: `ObjectiveAreaTest` (the reported placement, every height, the inclusive boundary, point anchors
  staying spheres, the metric following the anchor type, another world refused first, world-border
  coordinates, the outline agreeing with the predicate block for block, the bounded fallback candidate and
  search budget), `BuildNearPlacementTest` (eight bricks at Y 146 take the well to 8, re-placing counts once,
  slabs and stairs refused, every refusal reason with nothing remembered, a count-only legacy copy going up
  rather than down, a legacy position as a tombstone, a coordinate target far above its radius),
  `DimensionContributionHistoryTest` (same coordinates in two worlds, idempotent round trips, legacy
  tombstones, assigning a world once, malformed entries, the per-world self-placed memory, its 512 cap and
  legacy-first eviction), `PlacementEvidenceTest` (beds, doors and tall flowers as one object, bulk placement,
  four beds, a vetoed placement, a rolled-back doubled slab), `BundledCompatibleMigrationsTest` (the shipped
  tag and quest, a held copy continuing with its torches, a datapack override and an unknown shape keeping the
  drift pause), `DestinationBindingPersistenceTest` (provenance round trips, a 1.8.0 record, an unknown
  provenance, enrichment that never retargets, a running search across a save, the legacy fallback record
  surviving an upgrade, the bounded repair log), `ReliabilityWireShapeTest` (protocol 19, the horizontal
  target, bounded rule lines, the horizontal outline, the area request), `GiverDistanceHorizontalTest`,
  `VillagerTargetedAvailabilityChainTest` (a villager objective that overrides availability keeps the villager
  rules — which caught the escort gate above) and `AcceptBindsDestinationsTest` (acceptance binds every
  anchored destination right after the copy's villagers; read from the source, because `accept` needs a live
  server and offer session).
- `TradeWithVillagerCapitalRoleTest` still holds: ordinary trades keep their offer and suspension rules.

### Documentation

- README: where building and defending count, the Show area button, eligible inventory, and the two new
  operator commands. DATAPACK.md: bound destinations, the area rule ("Where area work counts"), the
  `place_block`, `break_block`, `build_near_location`, `defend_location`, `heal_entity`, `cure_villager` and
  `trade_with_villager` rows, empty tags and `mcaquests:ordinary_torches`. CLAUDE.md's protocol line
  reference. MODMAP regenerated (one block tag).

## [1.8.0] - 2026-10-29

**Correct item hand-ins.** A player on 1.7.1 with NeoForge 21.1.252 reported completed quests keeping the
items they asked for. Several requests shipped with this mod asked for goods but were written so that they
only checked the goods were there (`obtain_item`), or only counted making or catching them (`craft_item`,
`fish_item`). Those objectives take nothing by design, so turning such a quest in paid the rewards and left
the goods with the player. Egg Hunt with ten eggs completed and kept all ten; Ink and Quill kept its four
ink sacs. Both were reproduced on the published 1.7.1 jars, NeoForge (21.1.252 and 21.1.248) and Forge
(1.20.1-47.4.23), while a request that was always a real delivery was charged normally beside them. The
content was identical on both loaders. This explains the report without any other mod involved. Whether
the reporter met these particular quests is not known.

1.8.0 corrects the content rather than the meaning of the objectives: possession and activity objectives
still take nothing, and the corrected requests now use the delivery objectives that do. Quests a player is
already holding are upgraded in place instead of being paused, and the inventory transaction now
confirms that a hand-over really happened before paying for it. The NeoForge 1.21.1 port was the primary
target; this Forge line carries the same content and logic changes, ported separately.

It also makes `enableDefaultQuestPack = false` actually remove the built-in content, which it never had on
either loader, and stops two adventure quests, Echoes Below and The Relic beneath the Well, from asking for
their crafting materials twice.

### Fixed — requests that kept the goods they asked for

- **Sixteen requests now take what they ask for**, with an explicit `"consume": true` and the same item,
  quantity and source hint: Coal for Winter (24 coal), Fresh Cuts (12 raw beef), An Unlikely Friend's errand
  (6 apples) and its berry stage (4 sweet berries), The Chronicle's ink (4 ink sacs) and lost-book stages
  (3 books), Sow Before the Rain (16 wheat seeds), A Taste of the Sea (2 pufferfish), Rabbit Run (6 rabbit
  hide), Ink and Quill (4 ink sacs), Clay Works (16 clay balls), An Honored Envoy (8 paper), Spin a Yarn
  (16 string), Berry Picking (12 sweet berries), Egg Hunt (6 eggs) and Kindling (16 sticks). Each was an
  `obtain_item` and is now an `item_delivery`.
- **A Splash of Color takes eight flowers.** It asks for any eight of `minecraft:small_flowers`, and
  `item_delivery` names a single item, so it is now a `deliver_to_villager` to the giver (`"mode": "self"`)
  that keeps the tag. Any mixture of small flowers counts and exactly eight are taken. It is handed over
  with **Deliver** (or **Deliver & complete**) on the card, or one flower at a time with MCA's **Gift**;
  carrying the flowers alone no longer completes it.
- **Crafting commissions want the goods as well as the work.** Forge Ahead (2 shields), A Fine Bow (1 bow),
  Cobbler's Apprentice (leather boots), Warm Blankets (6 white carpet), A Proper Kit (iron pickaxe) and Sharp
  and Ready (iron axe) keep their `craft_item` objective and gain an `item_delivery` of the same goods after
  it. A bought bow does not count as crafted, crafting credit stays earned if the bow is lost before the
  hand-in, and the turn-in takes one bow, once.
- **Fishing requests want the catch.** While the Rain Lasts (5 salmon), The Salmon Run (5 salmon) and Storm
  Catch (4 cod) keep their `fish_item` objective, weather and failure rules, and gain the matching hand-in.
  The fisherman template (A Good Haul) appends a hand-in of the same frozen `{catch}` and `{count}`, so the
  goods asked for are always the ones the quest drew and nothing is re-rolled.
- **The Ice and Fire armour orders hand the armour over** (optional Ice and Fire pack). Plates for the
  Hippogryph's netherite hippogryph armour, and all four pieces of Barding for a Dragon, are now consuming
  deliveries to the villager who fits them. The barding's ready line says the pieces are handed over
  rather than laid out to be looked at. The pack still mounts only when Ice and Fire is installed.
- **Three village requests reviewed as donations.** Embers and Wart's six nether wart are now handed over at
  that stage (nothing later in the Ashen Remedy uses them), and its closing line no longer thanks the player
  for blaze rods the quest never asked for. Honey for the Healer now takes the four honey blocks it says it
  receives ("bottles and blocks both") as well as the eight bottles, which are not charged twice. Ink and
  Index now takes the twelve books for its "shelf of blanks"; its paper transfer and placed lecterns are
  unchanged.
- Throughout, only the amount still owed is taken: goods handed over earlier with **Deliver** or **Gift** are
  never charged again, surplus stays with the player, and worn armour and the offhand are left alone.

### Changed — requests reviewed and kept as they were

These requests ask the player to *have* or *make* something rather than hand it over, and they still take
nothing. Their dialogue now says so, so a player is not left expecting a hand-in.

- The Drowned Ledger asks to see the prismarine crystals and hear what was found, then says to keep them.
  Echoes Below says the recovery compass, and everything carried out, is the player's. Trial by Fire says the
  diamond blade stays the player's; its four blaze rods are still the payment. The Relic beneath the Well
  now asks to see the finished pot and tells the player to keep it, instead of claiming it is on the
  villager's shelf. Gold against Ash tells the player to keep the golden apple, fermented spider eyes and
  gunpowder, because the cure in the next stage uses them. When Iron Sings says the anvil the player makes is
  theirs. Salt and Lanterns, Deep Water Days and Working Tide say the catch is the player's to keep.
  Echoes Below and The Relic beneath the Well also lose a possession line (next section).
- The Accolade's iron sword (MCA Capitals pack) is still a show-only proof and is never taken.
- **An `obtain_item` line now reads "Obtain N× item (yours to keep)"**, in every quest that uses it, custom
  packs included. The objective's behaviour is unchanged.

### Fixed — two requests that asked for their crafting materials twice

A possession objective (`obtain_item`) is checked against what the player is carrying at turn-in. In these
two quests the item the player had to craft is made from the goods that line asked to see, so crafting it
used them up.

- **Echoes Below** asked for four echo shards to be carried at turn-in *and* a crafted recovery compass,
  whose recipe uses eight. A player who crafted the compass first needed twelve shards in all. It now asks
  the player to enter the ancient city and craft the compass. The shards still have to come from the city:
  its chests are the only place they drop, and the compass needs eight.
- **The Relic beneath the Well** asked for two pottery sherds to be carried at turn-in *and* a crafted
  decorated pot. A pot made from those two sherds, which is what the quest asks for ("make something whole
  out of them"), used them up, so the player needed two more or had to make the pot from bricks. It now asks
  the player to enter the trail ruins and craft the pot. The craft line cannot tell what a pot was made from,
  so a pot made only from bricks also counts, as it always did for that line.
- Only the possession line between the visit and the craft was removed. The givers, conditions, rewards and
  dialogue are unchanged, and neither quest takes anything at turn-in. The removed line's marker, which
  pointed to the ancient city or the trail ruins until the goods were carried, went with it: the visit
  objective still points there until the player has been inside, and after that no marker is shown until
  the item is crafted and the giver can take the quest.
- **Copies already held are upgraded, not paused.** A shorter definition is one the drift protection pauses
  as "definition changed". Progress is stored by position, so a rebase would also have read the craft's
  credit against the wrong objective. Each removal is listed in `quest/BundledObjectiveMigrations` with the
  exact 1.7.1 objective, checked against 1.7.1 builds of both loaders, and applies under the
  same rules as the upgrades below. A copy accepted with the 1.7.1 shape drops that position and the craft
  moves up one place with its progress: a compass or pot already crafted stays crafted, and the visit stays
  made. A copy saved before 1.7.0 is realigned the same way when anything is stored from the removed
  position on. A datapack override, or a copy in any other shape, keeps the ordinary drift protection.
- The `mcaquests:pottery_sherds` item tag still ships, although no bundled quest uses it now.

### Fixed — quests already accepted are upgraded, not paused

A corrected objective changes the definition a held quest was accepted with, which 1.7.0's drift
protection pauses as "definition changed". For the corrections above that would have stranded every
affected quest a player was holding, so each one is now listed with the exact 1.7.1 objective it replaces
(`quest/BundledObjectiveMigrations`). Fingerprints are derived through the real codec and checked against
the published 1.7.1 jar.

- A held copy is upgraded in place only when the quest's definition comes from MCA: Quests itself, the
  loaded definition is the one 1.8.0 ships, and the copy was accepted with exactly the 1.7.1 shape. A
  replaced position starts again with a clean, current-schema delivery ledger and nothing paid: carrying
  the eggs made the old objective true, but it was never a payment. For A Splash of Color this matters
  twice, because a `deliver_to_villager` reads an old count of 1 as a finished hand-in, and the clean ledger
  ensures no historical observation becomes a donation. Appended hand-ins start unpaid. A removed position
  (the two quests above) is dropped, and every objective after it keeps its progress one place up.
  Everything else the copy holds is kept: its identity, giver, bindings, accepted time and deadline, frozen
  template values and reward rolls, crafting and fishing counts, pause accounting, and every genuine earlier
  deposit.
- A datapack that overrides one of these quests under the same id keeps its own meaning and is never
  upgraded. Which pack a quest's file came from is now recorded at every reload (`QuestRegistry.sourceOf`).
  Forge 1.20.1 names this mod's resources after the jar file (`mcaquests-1.8.0.jar` on the test server),
  so that name is looked up through the mod list rather than guessed, and a renamed jar is still
  recognised. A copy matching nothing reviewed keeps the ordinary
  drift protection, with one log line saying why. A copy saved before 1.7.0, with no fingerprints, follows
  the established adoption rule, but a changed position that still holds something from before is reset
  first. An institutional commission copy (MCA: Kingdoms) reads its own frozen snapshot and is never
  upgraded.
- The upgrade runs the first time each copy is read after a load or `/reload`, before anything can pause it,
  pay it or show it. It happens once: the copy is marked (`content_migrations`) and `/mcaquests debug
  delivery` names it. Completed quests are never reopened, re-billed or refunded, and nothing is taken from
  an inventory on login.
- **Any appended objective starts from fresh progress.** Progress is stored by position and never trimmed,
  so a position a definition once had and lost — through an operator rebase, say — could still hold that
  old objective's count or ledger, and an objective appended there later would inherit it. The drift check
  now gives each newly adopted position fresh progress (`QuestDrift.drifted`).

### Fixed — a hand-over is paid only once it is verified

- **`InventoryTransfer.Plan#commit()` checks what it wrote.** It used to return success whenever no write
  threw. A container that accepts `setItem` and keeps its old contents, a destination that drops an insert,
  or a listener that puts back the stack it was told to remove all counted as a payment. After every write
  and synchronous `setChanged` callback, each inventory involved must now hold exactly what was planned,
  slot for slot: item, count and data components, and every slot, not only the written ones. On a mismatch
  the plan restores its snapshot and verifies the restore. The new `Plan#outcome()` reports `COMMITTED`,
  `REFUSED` (stale, reused or reentrant; nothing written), `RESTORED` or `AMBIGUOUS`, and `Plan#failureDetail()`
  names the first slot that disagreed (item and count only).
- **A hand-over that could not be undone holds the quest instead of retrying it.** Nothing is credited for
  an `AMBIGUOUS` commit. The quest copy is held (`transaction_fault`, saved with it): it takes no more goods,
  cannot be turned in, its deadline is frozen, and the player is told an operator has to check it. At turn-in
  the provisional claim stays set rather than being reset into a retry that could charge the player twice.
  `/mcaquests quest release <player> <id> [confirm]` releases it after an operator has looked. Nothing is
  refunded or charged by guesswork. A `RESTORED` failure releases the claim as before and tells the player
  the hand-over was undone (`TRANSFER_FAILED`) instead of telling them to try again.
- **Deliver & complete completes the copy it paid.** With two copies of one quest held at once (two givers of
  the same repeatable request, say), completion picked the first complete copy of that quest id, so paying
  one copy could complete the other and leave the paid one open. The request already names its copy, and
  `QuestManager.turnIn` now takes it. The packet is unchanged, and the commission-board menu refresh is
  kept.
- **MCA: Kingdoms faction standing is granted only after the hand-over has committed.** It was granted
  between claiming the turn-in and moving the goods, so a hand-over that then failed left standing awarded
  for a turn-in that never happened, and the retry awarded it again. It is now granted after the goods have
  moved, been verified and been credited. It is still all-or-nothing and can still refuse the completion,
  but a refusal now leaves the goods paid in the ledger, so the retry does not charge for them twice.

### Fixed — `enableDefaultQuestPack`

- **Turning `enableDefaultQuestPack` off now removes the built-in content.** It never did, on either loader.
  The filter recognised this mod's own files by a `mod:mcaquests` pack id, but Forge 1.20.1 names a mod's
  resources after its jar file (`mcaquests-1.8.0.jar`) and NeoForge 1.21.1 names them `mod/mcaquests`.
  Nothing ever matched, so every built-in definition loaded whatever the switch said. `BuiltinPack` now uses
  the recognition the 1.8.0 upgrade uses, which knows each loader's spelling and looks the jar's file name up
  through the mod list rather than guessing it.
- **It covers what the documentation always said:** every quest, project, situation, title, tier ladder and
  voice pool this mod ships, including the quests and situations in its optional-mod packs (Ice and Fire,
  Bountiful, MCA Capitals). Those packs' own `enableBuiltinContent` switches still decide whether a pack is
  mounted at all. The Bountiful pools and decree and the Ice and Fire entity tag in those packs are other
  loaders' data and are not touched. A world datapack's override of a built-in file is kept, because the
  switch looks at which pack won the merge, not at the namespace. The check matches this mod's id exactly,
  so a mod whose id merely contains `mcaquests` (such as `mcaquests_rt`) is not mistaken for it.
- The switch is read at every datapack load (server start and `/reload`). While it is off, each of the six
  loaders logs one line saying how many built-in definitions it skipped and how many datapack overrides of
  built-in files it kept, so an owner can see it took effect.
- **A quest a player holds when the switch goes off says why it stopped.** Its definition is gone, so like any
  quest whose definition is missing it stays in the log, paused (the outage ledger stops its clock), and can be
  abandoned. Its line now reads "Quest paused: this server has turned off MCA: Quests' built-in quests." A
  quest from an optional-mod pack would otherwise have blamed its mod ("required content from MCA Capitals is
  unavailable") with that mod installed. The quest loader records which ids the switch skipped
  (`QuestRegistry.isSwitchedOff`).

### Added — diagnostics

- **`/mcaquests debug delivery` explains item quests that take nothing.** For every active quest with an
  item-related objective it now names the pack the definition came from and whether the copy is in progress,
  paused by a definition change, upgraded in place, held after a failed hand-over, or claimed without
  finishing. For each delivery it gives the policy (taken and consumed, taken and transferred, or shown
  only), the item or tag and count, `consume`, the destination, ledger units, units outstanding and the units
  carried in the slots a hand-over may take from, and says when an objective is fully paid. Possession,
  crafting and fishing objectives are listed as "no hand-in, the player keeps the goods". Before this, an
  "item quest" built on them was reported as having no deliveries at all. The Gift bridge summary is
  unchanged.
- `/mcaquests quest release <player> <id>` (op level 3): preview, then `confirm`, for a copy held after a
  hand-over that could not be verified undone.

### Compatibility

- **Network protocol unchanged (18)**; no packet or serialized enum changed shape. The delivery ledger stays
  at schema 1. No config keys or mixins changed; the description of `enableDefaultQuestPack` in the generated
  config file now says what it covers.
- **A server that already had `enableDefaultQuestPack = false`** now gets what it asked for: after updating,
  the built-in content is gone. Quests players already hold from it stay in their quest log, paused, and
  can be abandoned. Set it to `true` to keep the built-in content.
- Save: an active quest may carry two new, optional keys, `content_migrations` (a list of upgrade ids) and
  `transaction_fault` (text). Both are absent on every copy that never needed them. A 1.7.1 build ignores
  them, but it would read an upgraded copy's 1.8.0 fingerprints against the 1.7.1 definition and pause it,
  so downgrading after the upgrade is not seamless.
- `InventoryTransfer.Plan#commit()` no longer throws `IllegalStateException` when a rollback cannot be
  verified. It returns `false`, and `outcome()` reports `AMBIGUOUS`. New: `InventoryTransfer.Outcome`,
  `Plan#outcome()`, `Plan#failureDetail()`; `DeliveryResult.TRANSFER_FAILED` and `TRANSFER_UNRESOLVED`;
  `DeliveryService.failedCommit`, `DeliveryService.holdForReview`, `TurnInPlan#outcome()` and
  `#failureDetail()`; `DeliveryLedger.initializeClean`; `ObjectiveProgress#isEmpty()`;
  `ActiveQuest#resetProgress`, `#removeProgress`, `#contentMigrations`, `#hasContentMigration`,
  `#addContentMigration`, `#transactionFault` and `#setTransactionFault`; `QuestRegistry.sourceOf`, `QuestRegistry.isSwitchedOff`
  (and the test seam `replaceAllForTest`); `BuiltinPack.isBundledSource`; the `quest.BundledObjectiveMigrations` class;
  `QuestManager.turnIn(player, villager, questId, instance)`; `QuestManager.previewRelease` and
  `applyRelease`. Every existing signature and objective meaning is unchanged.
- Datapack-visible: `mcaquests:item_delivery` takes one `item`, never a `tag`. That was always true, and
  DATAPACK.md wrongly listed an "item target"; it now says so and points to `deliver_to_villager` for tags.
  A newly appended objective no longer inherits stale progress left at its position.
- Translation keys (en_us, pt_br, es_es and zh_cn): new `mcaquests.delivery.result.transfer_failed`,
  `mcaquests.delivery.result.transfer_unresolved`, `mcaquests.quest.suspended.transfer_held`,
  `mcaquests.quest.suspended.builtin_off` and
  `mcaquests.command.debug.delivery.{copy, state.active, state.paused, state.migrated, state.held,
  state.claimed, policy, policy.consume, policy.transfer, policy.proof, paid, kept, kept.possession,
  kept.craft, kept.fish}`. Changed text: `mcaquests.objective.obtain_item`,
  `mcaquests.command.debug.delivery.none`, and the dialogue lines of the reviewed quests above
  (`drowned_ledger` accept/ready, `echoes_below` ready, `trial_by_fire` accept,
  `relic_beneath_the_well` offer/complete, `remedy_embers_and_wart` accept/complete,
  `remedy_gold_against_ash` accept/ready, `townstead_commission_iron_sings` accept,
  `townstead_commission_salt_and_lanterns` accept, `townstead_deep_water_days` accept,
  `townstead_harbor_working_tide` accept, `iceandfire_netherite_dragon_armor` offer/ready). Placeholders are
  unchanged.

### Tests

- `BundledItemTurnInContentTest` (new): the reviewed hand-in table against the shipped files, decoded
  through the real codec: every corrected request, the flower tag, the craft and fishing pairs, the fisherman
  template, the Ice and Fire orders (with the verified item ids), every deliberate possession and milestone
  exception, the two quests that no longer ask to see their crafting materials (exactly their 1.7.1
  objectives without that line, and the reviewed removal), The Accolade's proof, and each reviewed upgrade
  against the shape that now ships. Also checks pack-source recognition for both loaders' spellings.
- `ItemTurnInCompletionTest` (new): the turn-in hand-over on the shipped definitions. Egg Hunt takes six of
  ten, empties an exact stack, takes nothing from five, pays split stacks once, charges four after two early
  and nothing after six. The 1.7.1 Egg Hunt keeps all ten eggs, reproducing the defect. Also covered: Ink and
  Quill, an always-correct template delivery as the control, craft and fishing pairs including two frozen
  template combinations, possession and milestone goods kept, The Accolade's sword shown but never taken,
  offhand goods left alone, named stock kept, two overlapping obligations unable to spend one egg twice, and
  an explicit destination taking the goods exactly once even with `consume:false`.
- `BundledObjectiveMigrationsTest` (new): replacement, idempotence across reads, `/reload`, saves and
  restarts, the flower conversion, appends, the template append from frozen values, a datapack override, an
  unreviewed shape, a reworked definition, a copy saved without fingerprints, a genuine earlier deposit, an
  already completed quest, a middle replacement, any adopted append starting fresh, and the new state's
  round trip. For the two removals: the craft moving up with its credit and nothing of the removed line
  inherited, idempotence across reads, `/reload` and a save, a copy accepted with the shortened quest, a
  copy saved without fingerprints (realigned only when something is stored from the removed position on),
  a hand-edited 1.7.1 shape, a reworked definition and a datapack override.
- `BuiltinPackFilterTest` (new): the filter against real packs carrying the ids a Forge 1.20.1 server
  reports: the jar's file name on Forge's own `PathPackResources`, an embedded compat pack (`mcaquests/<id>`),
  another mod's jar, an old-style `mod:mcaquests_rt` id the previous check matched, and a world datapack
  that overrides one built-in file and adds its own. Built-in and compat files are skipped; the override,
  the datapack's own file, the other mods' files and a file whose source cannot be determined are kept;
  the quest loader itself records what it skipped, by file id and declared id, and loads the rest; a
  jar name the mod list cannot give is not guessed; with the switch on the map is handed back untouched.
- `TurnInCopySelectionTest` (new): a named copy is the one completed and is never swapped for another.
- `InventoryTransferTest`: a source that ignores the debit, a destination that drops the insert, a listener
  that puts the old stack back, an unverifiable rollback reported as `AMBIGUOUS` without throwing, the outcome
  of each refusal, and a named, damaged stack surviving a transfer and a rollback.
- `DeliveryLedgerMigrationTest`: a clean ledger outranks every legacy marker. `DeliveryAllocationTest`: a
  mixture of matching stacks pays exactly the count and leaves the rest.
- `LocaleParityTest`'s script check now covers only Latin-script locales, as its own documentation said it
  should once a CJK locale arrived: `zh_cn` is written in Han on purpose and was failing it. Key and
  placeholder parity still cover every locale.
- Reliability fixture (never shipped): `ItemTurnInRows` (phase `turnin`, also part of the single run),
  `Repro171Rows` (phases `repro171` and `upgrade171`), `BuiltinPackRows` (phase `builtin`: the switch read
  from the config file at start and flipped at a datapack reload) and a `guidance`-only phase for timing two
  jars against each other, with a `kindling-override` world datapack
  (`pack_format` 15). See `docs/audit/ITEM_TURNIN_1.7.2.md` for every row's result.

## [1.7.1] - unreleased

The **family integration pass**: MCA: Quests now knows MCA: Crime, builds against the siblings the way
MCA: Conversations does, and closes the last gaps in its Reputation seam.

### Added

- **MCA: Crime integration** (`compat/CrimeBridge`, `compat/crime/`, compiled against Crime's vendored
  compile-only API jar and loaded by name after the presence check). Guards and archers refuse quest
  business — offers, acceptance and turn-ins — with a player Crime records as **wanted**, and say so on
  the card (`[compat.crime] responderRefusesWanted`; `allGiversRefuseWanted` extends it to every giver).
  Nothing is failed or taken away. Active quests **pause while the player is jailed**
  (`pauseWhileJailed`), the way they pause for a missing optional mod. `/mcaquests compat` lists
  `mcacrime`. `NoCrimeStaticLinkTest` keeps every Crime reference inside `compat/crime/`.
- **`mcaquests:crime_status` condition**: `wanted`, `band` (`lawful`/`neutral`/`outlaw`), `jailed`,
  `min_heat` — never met without MCA: Crime.
- **Several dialogue resolvers.** `QuestDialogueHooks.addResolver(id, resolver)` and
  `removeResolver(id)`: an ordered chain, first non-null line wins, so a second voice provider no longer
  displaces MCA: Conversations. `setResolver` stays as the legacy slot, asked last.
- **Capability-string drift check.** `CanonicalReputationBackend` now compares its
  `ReputationFeatures` literals with Reputation's `ReputationCapabilities` constants at startup and
  logs one ERROR on drift, as MCA: Crime and MCA: Conversations already did.
- **A load warning for a project reward in a quest.** `mcaquests:unlock` and
  `mcaquests:hearts_with_participants` are paid by the project reward distributor, which a quest turn-in
  never reaches; both parse in a quest and paid nothing there, silently. The quest loader now names the
  quest and the reward (`QuestDataLoader.warnOnProjectOnlyRewards`). No built-in quest uses either.
- **`/mcaquests validate` reports an untitled quest or situation whose fallback title key is undefined.**
  A quest with no `title` uses `mcaquests.quest.<path>.title` (`DATAPACK.md`), and when no language file
  defines it the player reads the raw key ("Quest complete: mcaquests.quest.rt_deliver.title").
  `TranslationKeyValidator` only checked keys written in the file, so this, the commonest way to reach a
  raw key, went unreported. The key's format now lives in `QuestDefinition.titleKeyOf`. The three
  built-in quests without a `title` all have their fallback key in both locales.

### Changed

- **Builds against a vendored, hash-pinned MCA: Reputation API jar** (`libs/api/`,
  `gradle/sibling-apis.properties`, `verifySiblingApis`; `-PmcaReputationApiPath` or the older
  `-PmcaReputationClasses` overrides it) instead of `../MCAReputation/build/classes`. A clean clone
  and CI now build the same integration a release does, and only Reputation's published surface can be
  named — which is what let Reputation 0.6.1 export the tier and title types this mod had been
  reaching for as internals. The `apiJar` task is reproducible (no entry timestamps, fixed entry order), so a rebuild from unchanged sources yields the same hash and consumers' pins survive it.
- **Architectury is optional**, as in every sibling add-on: this mod names no Architectury type, and
  the mandatory edge refused to load MCA: Quests for an MCA 7.7 user who had removed it.
- `mcacrime` joins the optional-mod namespaces, so Crime-authored quest content on an install
  without Crime is excluded with one INFO line rather than reported as an error.
- The MCA probe fleet gains `7.6.26`, the family-wide list every MCA add-on now replays.


### Fixed — family audit remediation (2026-09-28)

- The `mcarealtalk` objective and reward texts are gone from `en_us` and `pt_br`. Nothing has asked for
  them since MCA: Conversations was renamed from MCA: Real Talk in its 0.4.0, and MCA: Conversations now
  carries the text for its `talk_about` objective and `unlock_topic` reward itself, under its own keys;
  the old keys here never reached a player.
- Institutional commissions stay limited to exactly one reward, the fixed emerald payment:
  `InstitutionalCommissionBridge.supportedDefinition` required that already, but its documentation said
  "one or more". The turn-in depends on it, because it preflights and pays that one payment and records
  nothing about any other reward, so a second reward could be paid twice on a retry after a failed
  exact grant. A test now refuses a commission with any other reward before it is offered.

### Fixed — standing, rewards and pauses that did not land (2026-09-30 quest audit)

- **A finished quest's standing was lost when its giver lived in no village at turn-in.** The award
  resolved the village from the villager in hand and used the village frozen at accept only when that
  villager was absent, so a homeless giver who had wandered out of `defaultScopeFallbackRadius` cost the
  quest its standing although the quest knew exactly which village it came from. Reproduced on a
  production dedicated server (standing 0 → 0 where +4 was due). The order is now: the villager's current
  village, then the frozen one, then the resident scan for quests from before 1.5.1
  (`QuestManager.reputationCommunity`). Completion, failure and abandonment outcomes all use it.
  Datapack-visible: authored and default standing now lands in that case.
- **`record_incident` and `resolve_incident` rewards fall back to the frozen village too.** Both
  resolved only from the giver entity, so a self-completed quest or a homeless giver dropped the deed or
  the atonement while the quest's own standing and a village-scoped title from the same turn-in landed.
  A recorded deed with no giver entity now names the giver from the quest. Datapack-visible: these
  rewards now land in that case.
- **`/mcaquests rewards retry` paid nothing for a reward that pays through the giver, and said "Paid".**
  It called the reward with no giver, which is a no-op for `hearts`, a village-scoped `grant_title` and
  the Capitals rewards, then removed the held entry. A held reward now records the giver's UUID, name,
  dimension and frozen village, and the retry grants with that context and the giver if loaded. Entries
  held before 1.7.1 have no context and retry as they did.
- **A quest paused because its definition changed could still be completed.** Every progress path
  skipped a drifted copy, and the log showed it as paused, but `QuestManager.isComplete` did not ask:
  old counts could be read against the edited objectives, the ready toast fired, and the turn-in paid
  out. A drifted copy is now not complete until `/mcaquests quest rebase … confirm`, takes no goods from
  the Deliver button or Gift (`OBJECTIVE_PAUSED`), and takes no progress from an add-on's
  `notifyExternalObjective`.
- **`failure_hearts` was skipped whenever the giver was unloaded**, which is when a deadline usually runs
  out. The penalty now goes through the pending-hearts ledger a `hearts` reward uses and is applied when
  the giver next loads; a giver recorded as dead is owed nothing. Datapack-visible: the authored penalty
  now applies in that case, as `DATAPACK.md` already said it did.
- **Deliver & complete on a commission board refreshed into the villager's ordinary offers.** The
  Deliver handler re-sent the menu without the session's restriction; it now uses the same refresh as the
  board's other buttons.
- **The journal showed the standing it opened with.** It was sent only when its screen asked, so a
  journal left open did not see a project pay out, a quest complete itself, a title arrive or MCA:
  Reputation move a score. A change to standing, a title or the completion archive now marks the player,
  and the end of the tick sends one snapshot per marked player (`JournalService.markDirty`/`flushDirty`;
  marked from the built-in standing store, the MCA: Reputation mirror, `TitleService` and completion).
  The packet is unchanged, so the network protocol stays at 18.

### Fixed — MCA: Kingdoms rename (2026-10-01 review)

- **Kingdom content worked again with the renamed mod.** Ultima Kingdoms became MCA: Kingdoms (mod id
  `mcakingdoms`, API package `dev.otectus.mcakingdoms.api`, facades `KingdomsFactionsApi`,
  `KingdomsFactionsService`, `KingdomsTownsteadApi`), and `KingdomIntegration` still looked for the old
  names, so every kingdom gate, faction reward, civic-building binding and institutional commission failed
  closed. It now resolves every class against the installed generation, the current one first and, for one
  release, the old `ultima_kingdoms` jar (`KingdomIntegrationNamesTest` pins both name tables). The
  `IntegrationRequirements` integration is `KINGDOMS`, shown as "MCA: Kingdoms"; a `compat_capability`
  provider may still name `ultima_kingdoms`.
- **`mcakingdoms:standing` and `mcakingdoms:faction_standing`.** The condition and reward live in the
  renamed namespace; `ultima_kingdoms:standing` and `ultima_kingdoms:faction_standing` are still read as the
  same types for one release and written back under the new ids.
- **The institutional receipt consumer cannot split again.** Quests renewed and required
  `ultima_kingdoms:regional_civic_network` while Kingdoms polled as `mcakingdoms:regional_civic_network`, so
  each institutional completion left a receipt nobody acknowledged until the outbox filled and every
  completion was refused. `McaQuestsApi.INSTITUTIONAL_COMPLETION_CONSUMER` is now public
  (`mcakingdoms:regional_civic_network`), and `institutionalCompletionConsumer()` names the consumer for the
  installed Kingdoms (the old id while the old jar is installed); Kingdoms reads it instead of spelling it.
- **Completion-receipt outbox schema 4.** Loading an older outbox moves `ultima_kingdoms:*` consumer ids to
  `mcakingdoms:*` in every cohort field: registrations and leases, intended consumers, acknowledgements and
  tombstones. An id present under both names becomes one, with the later lease and the union of
  acknowledgements, so an outbox the split had filled drains on the next load. It is left alone while the
  old jar is installed. A build before 1.7.1 reads schema 4 as a future schema and fails closed, as it already
  did for unknown schemas.
- **Optional-mod namespaces.** `mcakingdoms` is a known optional namespace beside `ultima_kingdoms`, and each
  counts as installed when the mod is there under the other, so a stale id next to the new jar is an error to
  fix rather than silently excluded content.

### Compatibility

- `HeldQuestReward` (in `state`, not the add-on API) gained a `context` component, saved under a new
  `context` compound on each held entry. The 1.7.0 constructor remains, and a save without the compound
  loads as before.
- `RecordIncidentReward` and `ResolveIncidentReward` now override the context-aware
  `grant(player, villager, context)`. New public helper `QuestDefinition.titleKeyOf(ResourceLocation)`.
- No config keys, translation keys, mixins or packet shapes changed. The text of
  `mcaquests.condition.institutional_service_available` names MCA: Kingdoms.
- New public API: `McaQuestsApi.INSTITUTIONAL_COMPLETION_CONSUMER` (now public) and
  `McaQuestsApi.institutionalCompletionConsumer()`.
- `mods.toml` declares `mcakingdoms` (ordering `NONE`) and keeps the `ultima_kingdoms` entry for one release.

### Tests

- `KingdomIntegrationNamesTest` (new) pins the current and pre-rename Kingdoms class names.
  `NoUltimaStaticLinkTest` is `NoKingdomsStaticLinkTest` and refuses links to either package.
  `CompletionReceiptOutboxTest` covers the schema-4 consumer rename, the split-cohort merge that drains a full
  outbox, and the old jar keeping its ids; `IntegrationRequirementsTest` and `OptionalModNamespacesTest` cover
  the aliases. Kingdoms fixtures use the `mcakingdoms` namespace.
- `QuestOutcomeRoutingTest`: the standing's village order, and a drifted copy that is not complete
  until rebased.
- `IncidentRewardVillageFallbackTest`: both incident rewards with no giver entity, with and without a
  frozen village.
- `HeldQuestRewardTest`: the giver context round-trips (village 0 included), and an older entry loads
  with none.
- `ProjectOnlyRewardWarningTest` and `MissingTitleKeyWarningTest` for the two new warnings.
- The reliability runtime fixture gained a `delivery` phase (`-Dmcaquests.rt.phase=delivery`): both
  delivery objectives through MCA's own `VillagerCommandHandler` Gift and the Deliver button, the
  turn-in's standing on the frozen village, and on a village MCA builds from a house the fixture places.
  It passed on production Forge servers with MCA 7.6.26, MCA 7.7.1-beta.2, and MCA 7.6.26 with MCA:
  Reputation 0.6.1 canonical. Its `client` phase passed on a production Forge 47.4.23 client: the
  journal cache received the turn-in's standing 9 ms after the server completed the quest, without the
  journal screen asking. The fixture's quests now carry titles.

## [1.7.0] - 2026-09-22

Adoption of **MCA: Reputation 0.6.0**. Standing was already delegated to that mod when it is
installed; what is new is that a village can now say *what you are known for*, and a quest can ask.
Alongside that, three defects in the 1.6.5 translation layer are fixed — one of them silently made
every unpriced deed worth nothing.

It is also the **community-feedback reliability update**. Talking to villagers did not count on a plain
MCA install; Townstead projects were offered on installations without Townstead; a wall built around a
village counted for nothing; an inn built for *Known Far and Wide* was asked for twice; and nothing in
the game said what "train three villagers to level 2" meant — which, on some server starts, could not be
done at all — or how to recover one stuck project without touching every other village's. Each cause is fixed where it starts, every project objective now explains
itself from the same rules that grant its credit, and one instance can be repaired on its own.

1.6.6 was never released; everything it contained is part of this entry, and protocol and save changes
are stated against **1.6.5**, the last shipped build. On top of it, 1.7.0 finishes what an audit of the
documentation against the code found incomplete. On Forge, MCA: Quests is now a full provider for
**Ultima Kingdoms** — kingdom-aware quests, faction standing, institutional commissions, completion
receipts and map points — under the same optional-mod contract as Townstead and MCA Capitals. Townstead
0.8's public API is bound through a typed bridge (#1). Escort holds, time paused by a missing mod,
positional progress and rewards that failed to pay now survive restarts, outages and datapack edits, and
the compile-only API jar compiles on its own.

### Fixed — the reputation translation layer

- **An omitted delta is no longer an explicit zero.** `ReputationAward` carried a plain `int`, so
  "the author priced nothing" and "the author wrote 0" were the same value, and Quests always sent an
  explicit override. An incident definition's own `default_delta` was therefore unreachable through
  Quests: a `mcareputation:record_incident` reward naming only a deed recorded it as worth nothing.
  The award now carries an `OptionalInt`, the reward passes its optional straight through, and an
  authored zero still means "record the deed, move no standing" — which is how a deed carries profile
  evidence without a number attached.
- **`tier_high_water` honours the ladder it was asked about.** The canonical backend ignored the
  `ladder` argument and answered from the snapshot's own high-water field, which is the mark on
  Reputation's *default* ladder. A pack asking about a custom ladder got a tier id that ladder does
  not name, which a tier gate reads as "never ranked". It now calls Reputation's per-ladder lookup,
  falling back to the old field only against a build that has none.
- **A `known_to_giver` selector is now answered from the giver's knowledge.** Quests set the flag and
  supplied no speaker, and MCA: Reputation (correctly, since 0.4.1) answers such a query with nothing —
  so `mcareputation:has_incident` with `known_to_giver: true` could never be met, and a restitution
  quest gated on "they know what you did" never offered itself. The giver is now passed through, and a
  giver who cannot be resolved still answers "nothing is known" rather than falling back to the
  village-wide record, which would be a different and far more permissive question.
- **`mcareputation:resolve_incident` binds the deed it resolves.** The reward's dedupe key reached the
  backend and was dropped. The selector now *discovers* an incident and Reputation's bound resolution
  *settles that one incident* under a key naming this copy of the quest, so a retry after a crash
  cannot atone for a different deed than the reward was granted for, and a replay answers from the
  receipt instead of ratcheting the same record twice. A repeatable quest accepted again is a new copy,
  so it may still atone for the next deed.

### Fixed — conversations with MCA villagers (talk objectives)

- **A conversation with an MCA villager now counts on a plain MCA install.** Talk objectives were
  credited from Forge's `EntityInteract` event. MCA 7.6.x on Forge and MCA 7.7.36 on NeoForge open their
  dialogue from `interactAt` and answer `SUCCESS`, and a client that gets a consuming answer there never
  sends the second packet `EntityInteract` is fired for — so an ordinary conversation never reached the
  hook, and nothing else reported one: no MCA: Conversations build calls
  `McaQuestsApi.notifyVillagerConversation`. This is why *The Missing Mile* did not
  count the cartographer and *Library Restoration* did not count its librarians. MCA 7.7.0/7.7.1 on Forge
  moved the dialogue into `mobInteract`, so the symptom depended on the MCA build.
- The hook fired on **sneak**-clicks instead — which open MCA's trading screen — so a trade counted as a
  conversation. It no longer does.
- Credit now comes from MCA itself: a new observe-only mixin reports when MCA's
  `EntityCommandHandler.interactAt` opens its dialogue for a player on the server, whichever of MCA's entry
  points called it. A held item no longer disqualifies a real conversation — MCA decides which items open
  one — while trading, the editor book and inventory access are not conversations. When no variant of the
  hook can apply to an MCA build, Forge's interaction events are the fallback, now listening to both
  `EntityInteractSpecific` and `EntityInteract` and counting only an empty-handed, non-sneaking, main-hand,
  non-cancelled click.
- Every route — the dialogue hook, `McaQuestsApi.notifyVillagerConversation` and the fallback — goes
  through one service (`ConversationCredit`) that re-checks the villager is a live MCA villager in the
  player's level and reach, and drops the same player and villager reported again within a tick.
  Distinct-villager counting is unchanged, so a villager counts once per objective however many routes
  report them.
- **Project talk counts residents of the project's village wherever you meet them**, and anyone else
  within MCA's villager margin (48 blocks) of it. Before, the villager had to be standing inside the box of
  the village's registered buildings at that moment, so a librarian out in the fields did not count.

### Fixed — optional-mod content on installations without the mod

- **A Townstead project was offered on an installation without Townstead.** Personal Townstead quests
  were gated by their `townstead_available` conditions, but projects only by the config toggles, so a
  project whose first phase is an ordinary donation — *A Working Village*, *Known Far and Wide* and nine
  others — appeared on a base install and then stalled on its Townstead phase. Every definition that needs
  Townstead or MCA Capitals is now **left out of the registries** when the mod is absent, or installed
  without the capability the definition reads; see *Added — the optional-dependency contract*. On a base
  install that is 73 quests, 11 projects and 14 situations, none of which is offered, assigned, seeded or
  opened.
- A **pending project reward** whose project was not loaded failed its delivery on each login and was
  **held for an operator after three**, even when the project was missing only because its mod had been
  removed. It now waits instead, without spending its retries, and pays once when the mod returns.
- A finished project's **follow-up** whose own mod was missing was silently dropped. It is now kept on
  the finished instance and seeded on a later sweep once it loads.
- A situation whose definition was left out for a missing mod ran out its deadline and failed. It is
  paused, as a Capitals situation already was.
- A quest the loader left out shows in the log under its own title, paused and naming the mod it needs,
  instead of as an unknown quest, and its clock is stopped.

### Fixed — Townstead project objectives

- **Spirit baselines were taken on the first sweep after a phase opened, not when it opened.** Spirit
  earned in between became part of the starting value and was asked for a second time. The reading is now
  taken as the phase opens — for a new instance, a phase advance, a seeded follow-up and an operator repair
  alike (`ProjectPhases`). A reading that cannot be taken is recorded as pending and the phase pauses,
  deadline included, until it can; missing data is never read as zero. Baseline, current reading,
  required growth and credited progress are kept apart, and credited progress still never goes backwards.
- **`townstead_building_project` counted incomplete buildings, read a failed lookup as zero, and re-synced
  every player on every sweep** once a village had more of a building than asked for (it compared the raw
  count with the stored, clamped one). It now counts only buildings MCA considers complete — the rule
  Townstead's spirit uses, so the building and spirit objectives of one phase agree about one inn — leaves
  progress alone when the village cannot be read, and reports a change only when the clamped count
  changes.
- **`townstead_workforce_project`'s documentation promised that any trade with a real progression track
  would count; the code counted only the listed trades.** The two are now separate, explicit choices
  (`profession_policy`, below). No existing list was broadened.
- Spirit points are named by **Townstead's own terms** — *Tourism*, *Commercial* — in objective text.
  "Earn the village 2 welcoming points" named nothing a player could find in Townstead's screens; the
  descriptive words ("welcoming", "mercantile") remain in flavour text and appear in the help as a gloss.

### Fixed — Townstead profession tracks and skills (binding)

- **On some server starts every Townstead profession track read as "no progression"**, so *A Working
  Village*, *The Apprentices' Guild* and *Pastures and Wool* could never count a resident toward their
  workforce phases, and the profession-advance quests *The Long Harvest*, *The Winter Cure* and *The Whole
  Flock* were withheld as unfinishable. Townstead declares `ProfessionProgressions.spec` twice with one
  argument — a profession id, or its own enum — and the reflective binding matched Townstead methods by
  name and arity alone, taking whichever overload `getMethods()` listed first. That order is not fixed:
  the Forge 1.20.1 test server bound the enum overload on every start the runtime fixture recorded, and
  the NeoForge 1.21.1 one bound the enum overload on one start and the id overload on the next. Bound to
  the enum, every lookup failed its cast and read as an empty track. With the fix
  the farmer, butcher, shepherd and cook read Townstead's real five-tier tracks on every start, and the
  fisherman, which Townstead gives no progression, still reads none.
- The same coin flip decided Townstead's skill methods — `has`, `learn`, `forceLearn`, `forget` and
  `learned`, each overloaded on a villager entity or a UUID — so skill objectives, conditions and rewards
  could fail on the same starts, and profession XP awarded to a data-driven Townstead trade read its cap
  and ceiling from the empty track.
- Each overloaded member now names its first parameter's JDK or Minecraft type, compared by name so no
  Townstead or MCA type is linked, and a member that still matches more than one method is left unbound
  rather than guessed, so the probe test and `/mcaquests compat townstead status` name it. The MCA and
  Bountiful bindings refuse an ambiguous match the same way (Capitals already did); neither has one
  today.

### Fixed — building and fighting at the edge of a village

- **A wall around a village counted for nothing.** Project placement and kill credit asked MCA whether a
  position was inside the village with a margin of **zero** — the box spanned by the village's registered
  buildings — and a defensive wall lies outside that box by construction, while nothing told a player
  where the box was. The new `border_margin` field widens it for one objective, the bundled wall, road and
  defence projects use `32` (MCA's own player-in-village margin), and **Show build area** draws it.
- A village-less (anchor) project was created with its definition's `fallback_radius`, but every credit
  check used the global `defaultScopeFallbackRadius`. The radius is now frozen on the instance when it
  starts; an instance from before 1.7.0 keeps the global value it was actually tested against.
- **Village ids are numbered per dimension, but project keys were not**, so a Nether village 3 and an
  Overworld village 3 shared one key, and a Nether sponsor's donations landed in the Overworld village's
  project. Non-Overworld village and profession identities are now dimension-qualified
  (`v:3@minecraft:the_nether`); Overworld keys are unchanged. Existing instances are re-keyed on load with
  the rewards they owe; nothing is merged.

### Fixed — other

- The MCA mixin plugin's after-apply check recognised only an undecorated `mcaquests$` callback, but Mixin
  merges injector handlers as `handler$<id>$mcaquests$…`, so a hook that had applied, and was firing,
  could be reported as broken. It now accepts both shapes, for the Gift hook and the new dialogue hook
  alike.
- `mcaquests:record_incident` rewards (MCA: Reputation) showed their raw translation key on reward lines:
  `mcaquests.reward.record_incident` was missing from both locales.

### Fixed — escort holds across restarts

- **A villager held for a staged escort no longer stays frozen after a restart.** A hold sets `NoAI` and
  invulnerability on the escortee, and both persist with the entity, but the record of who held it lived
  only in memory: a restart mid-escort left the villager motionless and invulnerable for good, and a
  release set both flags to `false` whatever they had been before. Holds are now leases saved with the
  world (`data/mcaquests_escort_holds.dat`), and the flags a hold overwrote are written on the villager
  itself (`mcaquests_escort_hold` in its persistent data) and restored on release, so a villager another
  mod had frozen stays frozen.
- A held villager with no lease, or whose owner is online with no active quest still bound to it, is
  released the next time it loads; an owner who is offline keeps the hold until they return. Leases are
  loaded before the first entity joins a level — villagers in the spawn chunks can join before the server
  reports it has started — and written after the world's final save.
- A villager frozen by a hold from before 1.7.0 carries neither marker nor lease: `/mcaquests escort
  release <targets>` (level 2) frees it. When a still-active quest re-asserts a hold on a villager that is
  already both motionless and invulnerable, that is taken to be the old hold, and releasing it unfreezes it.

### Fixed — time lost while a mod was missing

- **A quest, project or situation paused because its mod was removed no longer runs out its deadline
  while nobody is online.** Paused time was banked only while the owner — for a project, any participant —
  was online to be polled, so removing Townstead overnight expired the work at the next login, contrary to
  the optional-dependency contract. A world-level ledger (`data/mcaquests_content_outages.dat`) now records
  when each definition this world has loaded was missing. It is sampled at server start and on every
  `/reload`, the only times mods and datapacks change, and quest, project and situation clocks credit their
  overlap with it the next time they run. The per-poll accrual remains for other kinds of pause and for a
  definition the ledger has never seen.
- A record from before 1.7.0 starts accounting at the upgrade; outages before it cannot be reconstructed.
  The ledger keeps at most 16 closed intervals per definition and merges the oldest two when it has to,
  which can over-credit an old outage slightly and never under-credits one.

### Fixed — progress that could be farmed, or lost

- **`place_block` credits each position once, and `break_block` does not count blocks the player placed
  while the objective was open.** One block placed and broken over and over used to advance both. Projects
  already worked this way. The placed-block memory is kept in the objective's progress and bounded (512
  positions).
- **A quest reward that throws at turn-in is held instead of lost.** The quest still completes and the
  other rewards still pay. The failed one is recorded on the player (`held_rewards`, at most 64) with the
  quest, instance, reward index, its frozen amount, a fingerprint of the reward as authored and the error.
  `/mcaquests rewards held <player>` (level 2) lists them; `/mcaquests rewards retry <player> <n>` and
  `... dismiss <player> <n>` (level 3) pay or drop one, and a retry is refused when the reward's definition
  has changed since. `mcaquests.reward.failed` now tells the player an admin can restore it.

### Fixed — records that outlive their village or their definition

- **A project whose MCA village was deleted or merged no longer stalls without a word.** The sweep asks MCA
  whether the village still exists — three-valued, so an MCA that cannot be read is never taken for a
  deleted village — and pauses an instance whose village is gone, clock included. Its objectives show as
  blocked, and the log, the tracker, Details and `project instance … info` give the reason.
  `/mcaquests project instance <id> <n> rebind anchor|village` (level 3, preview and confirm) moves it to its
  anchor, or to the MCA village now at the anchor, with its progress and owed rewards; it never merges into
  another instance.
- **A datapack edit no longer reinterprets saved progress.** Progress is saved by position, so inserting,
  removing or reordering objectives handed one objective's count to another. Accepted quests and open
  project phases now remember a fingerprint of each objective as it was accepted or opened (SHA-256 of
  canonical, key-sorted JSON). An edit that is not a pure append pauses the record with the reason
  *definition changed* — clock frozen, progress untouched — until the edit is reverted or an operator
  accepts it with `/mcaquests quest rebase <player> <id> [confirm]` or
  `/mcaquests project instance <id> <n> rebase` (both level 3). Appending objectives is still not drift.
  A record from before 1.7.0 takes its fingerprints from the first definition it meets.
- An owed project reward whose reward row was edited after it was earned is held for an operator —
  `/mcaquests project pending <player>` lists it — instead of paying the new row.

### Fixed — views that went stale

- **The quest you follow is always on the HUD.** The tracker drew the first `questTrackerMaxEntries` quests
  in acceptance order, so the followed one could be left off; it is now always drawn, with a "+N more" line
  (`mcaquests.hud.more`) for the rest.
- **The whereabouts clue survives the giver's chunk unloading.** The last-known name and home shown for a
  bound target were read live from the giver and vanished when its chunk unloaded; they are now remembered
  on the objective.
- **`/reload` refreshes what is open.** Logs and trackers are re-synced, open project menus refreshed, and a
  client with a villager's Quests menu open asks for a fresh one (new `QuestMenusStaleS2CPacket`), so offers
  naming quests the reload removed are not left on screen.
- The quest log rebuilt itself on every heartbeat sync, because it compared list identity; it now rebuilds
  only when its content changes.

### Fixed — shared situations for offline participants

- A participant who was offline when a shared situation failed now has their copy failed at their next
  login — the outcome the online participants got. Failed situations are remembered for 20 in-game days
  for this (`failed` in the situation save).

### Fixed — guidance hitches

- **Quest guidance no longer runs a whole biome or block search inside one player's pass.** A biome
  search (`visit_biome`, a missing relative's biome, a biome `source` hint) sampled vanilla's `/locate
  biome` spiral in one call, and a block `source` hint scanned up to a quarter of a million blocks the
  same way; measured on a real world that was 140–170 ms and 10–20 ms, respectively, on the server
  thread, once per player and objective. Both now run on the server-wide search queue that structure
  guidance already used: a biome search 256 noise samples per step, a block search 4,096 positions (loaded
  blocks only) per step, each with its own 1 ms-per-tick budget. They visit the same points in the same order, so the
  marker lands where it did before, a few ticks later. Measured again, a player's guidance pass stays
  under 2 ms once warm.
- `guidanceSearchesPerPass` therefore no longer limits the built-in searches; it now caps only an add-on
  objective's own synchronous search through `LocateCache.resolve`. See CONFIG.md.

### Added — Ultima Kingdoms provider (Forge)

These are Forge-only: Ultima Kingdoms has no NeoForge build. Everything is resolved by reflection behind
`KingdomIntegration`, so no Ultima type is linked.

- **Kingdom-aware quests.** A quest may declare `kingdom_lifecycle`: a `gate` (an Ultima gate by name, or
  inline — `subject`, `include`/`exclude` kingdoms, `when_unknown`, a `standing` range), a `mode`
  (`offer_only`, the default, `bound_at_accept`, `live` or `fail_on_change`, the last with a required
  `failure_reason`), an optional `civic_building` binding (`target` giver or player; `recovery` `wait`,
  `rebind_same_family` or `fail_with_reason`) and a `binding_subject`. The accepted binding is kept on the
  quest. `assets/mcaquests/schemas/kingdom_lifecycle.schema.json` describes the field. See DATAPACK.md.
- **Faction standing.** The condition `ultima_kingdoms:standing` and the reward
  `ultima_kingdoms:faction_standing` are registered here. Faction rewards are written through Ultima's
  durability fence with a stable receipt id per reward before objective items are consumed, and turn-in
  waits rather than completing without them.
- **Institutional commissions.** `institutional_commission: true` marks a definition only Ultima's
  institution service may issue. It is left out of ordinary menus, opened through
  `McaQuestsApi.openInstitutionalCommissionMenu(player, giver, questIds, binding)` with an opaque contract
  UUID, requires the `mcaquests:institutional_service_available` condition, and reaches its contract
  through a completion receipt. Refusals and pauses are translated (`mcaquests.commission.*`).
- **Scoped commission menus.** `McaQuestsApi.openCommissionMenu(player, giver, questIds)` opens the native
  offer screen drawing only from up to 32 listed quests. It bypasses no gate, cooldown or capacity.
- **External map points.** `McaQuestsApi.publishExternalMapPoints(player, owner, points)` and
  `api.ExternalMapPoint` let a server-side service publish up to 128 points per player and owner, drawn on
  Map Atlases beside quest markers (`ExternalMapPointsS2CPacket`). An empty list clears them.
- **Two failure reasons:** `QuestFailedEvent.Reason.KINGDOM_CHANGED` (`fail_on_change`) and
  `CIVIC_BUILDING_LOST` (a civic building lost under `fail_with_reason`), with
  `mcaquests.message.kingdom_context_changed`.
- **Kingdom content follows the optional-dependency contract.** Without Ultima, or without the capability a
  definition reads, the loader leaves out a definition with a faction-standing reward, a `kingdom_lifecycle`
  other than an offer-only inline gate that allows unknown players and asks nothing about standing, a
  kingdom-standing or institutional condition that is not negated, or `institutional_commission`. Before, a
  faction reward refused turn-in for ever and gates were re-checked on every offer. `KingdomIntegration`
  resolves Ultima's service methods once per server rather than on every call.

### Added — completion receipts for add-ons

- `McaQuestsApi.readCompletionReceipts(player, consumerId, limit)`,
  `acknowledgeCompletionReceipt(player, consumerId, providerEpoch, receiptId)` and
  `completionReceiptStatus(player)`, with the `api.QuestCompletionReceipt` record and the optional
  `QuestCompletionReceiptReadyEvent`, give an add-on durable, replayable evidence that one accepted quest
  instance completed. Reading subscribes the consumer on a lease that polling renews. A receipt is captured
  only while a consumer is subscribed, freezes the consumers subscribed at that moment, and becomes visible
  only after the player's own file has been saved and read back containing it, through a new accessor mixin
  on `PlayerList#save`. An acknowledgement is confirmed the same way.
- A subscribed outbox that cannot take another receipt refuses the completion with a message
  (`mcaquests.message.completion_receipts_unavailable`) instead of dropping evidence a consumer has not
  acknowledged. It is bounded: 256 receipts, 512 acknowledgement tombstones, 32 consumers; a fully
  acknowledged receipt can retire after seven days. With no subscriber nothing is captured, so a plain
  install never accumulates an outbox.
- On both loaders. On NeoForge a receipt's kingdom, civic-building and institutional components are always
  empty, since they come from Ultima Kingdoms.

### Added — Townstead API v1 (#1)

A typed binding for Townstead's public API alongside the existing reflective one, with the events and
fields it makes possible. Contributed by AetherianArtificer (#1); reviewed and repaired before merge.

- **A typed bridge over Townstead's frozen `com.aetherianartificer.townstead.api.v1`**
  (`compat/townstead/v1/ApiTownsteadBridge`), used automatically when Townstead ships that package and
  this build carries the compiled-in adapter. It names no MCA type. `TownsteadCompat` chooses the binding
  at startup: no `api.v1` binds reflectively as before; `api.v1` with the adapter binds the typed bridge;
  `api.v1` without the adapter (a `reflective-only` build) or a typed start-up failure binds a
  `DisabledTownsteadBridge` with its reason — never falling back to reflection, which was written against
  0.7.x internals and would bypass the API's write policy. A typed bridge whose start-up throws has its
  partly registered subscriptions closed first. An unsupported API generation keeps the typed bridge
  installed, reporting `DISABLED`, no capabilities and a `"disabled: …"` binding path.
- **Ten Townstead events are subscribed** (`compat/townstead/v1/ApiTownsteadEvents`): villager collapse,
  recovery and death, profession tier changes, life-stage crossings, village spirit changes, buildings
  established or upgraded, calendar rollovers, and dialogue opened. Seven become a situation signal the
  moment they happen (`quest/situation/TownsteadEventSignals`): collapse, tier change, life-stage crossing,
  spirit change, building established, building upgraded and calendar rollover. Recovery only lowers the
  collapse edge; death only forgets the dead villager's baselines. Each signal is deduplicated against the
  baselines the polling scan already keeps (`TownsteadSignalStateSavedData`), so an event and a scan seeing
  the same moment, in either order, produce one signal. Events honour the scan's gates, are filed under the
  villager's MCA home village, and a day rollover reaches only the villages a scan would have visited
  (`maxVillagesPerPass`). `townstead_need` and schedule disruption have no matching event and stay
  scan-driven; the scans keep running as the safety net.
- **Townstead's own dialogue credits talk objectives.** `DialogueOpenedEvent` goes through
  `ConversationCredit` like MCA's dialogue hook, with the same validation and de-duplication.
- **`last_known_max_age_days`** (non-negative, default `0`, off) on `mcaquests:townstead_healthy_residents`
  and `mcaquests:townstead_resident_wellbeing_project`. When set, Townstead 0.8's resident register lets a
  last-known record of an *unloaded* resident count toward `minimum_observed`/`minimum_fraction` — alive,
  filed under the village being judged, and no older than that many world days. Live readings take
  precedence, `minimum_loaded_fraction` still counts loaded residents only, and at most 256 records are
  consulted per poll. On 0.7.x the field changes nothing.
- **Village-scoped Townstead signal baselines carry the dimension** for a non-Overworld village
  (`TownsteadSignalKeys`), so village 3 of the Overworld and village 3 of the Nether no longer share one.
  Overworld keys are unchanged, so nothing is re-announced on upgrade.
- `/mcaquests compat townstead status` gained a "Bound through: …" line
  (`mcaquests.command.townstead.status.binding`): `reflective`, `api-v1`, `disabled: <reason>`, or `none`
  when Townstead is installed but switched off in config. `mcaquests.command.townstead.status.detected`
  now names the bridge's variant (`api-v1-r<revision>` on the typed path) instead of an MCA package layout.

### Added — typed delivery and capability negotiation

- Awards go through MCA: Reputation's **`deliver(IncidentDelivery)`** rather than `record(...)`, so an
  outcome is now typed: applied, already-settled duplicate, accepted-but-no-public-incident, refused
  and retryable, or refused for good. Previously all but the first were one `false`. Quests' dedupe
  keys double as the operation identity, which is what makes a replay after a crash idempotent.
  `ReputationBackend.deliver(ReputationAward)` exposes it; `award(...)` and `recordIncident(...)` are
  unchanged shorthands over it.
- **Features are negotiated, not reflected upon.** The `getMethod("getVillagerOpinion", ...)` probe is
  gone. Quests reads `capabilities(server).features()` once per world and gates each optional path on
  the published capability string, including the five 0.6.0 profile strings. That answers a better
  question than reflection could: a method exists in a binary whether or not the feature behind it can
  answer, and Reputation advertises the profile rows *only while profiles are live*. The snapshot is
  dropped on server stop and on every datapack reload, since a reload can publish or withdraw the
  profile content those rows depend on.
- A per-villager opinion is now gated on Reputation's own `opinionEnabled`, so an installation with
  opinions switched off reports "no opinion" instead of a neutral zero an opinion gate would read as a
  real, low opinion.

### Added — profiles for quests

- **New condition `mcareputation:profile`** — how widely the player is known in this village
  (`recognition`, `min_recognition_tier`) and what they are known for (`facets`), with
  `"scope": "community"` or `"giver"`. Recognition is not liking: an infamous murderer can be as
  recognised as a revered hero, so a commission gated on `recognition.min` asks "have they heard of
  you", not "do they like you". `"scope": "giver"` with `"recognition": {"min": 1}` is the
  "does this villager know me" gate, answered from that villager's own knowledge — including the delay
  before rumour reaches them — and it never widens to the village view.
- The condition is **three-valued**, and the third value is authored. No Reputation, profiles switched
  off, a migrating save, a clause needing a complete history on a save that lacks one, an unresolvable
  giver: none of those is a fact about the player, so none is silently "not met". `on_unavailable`
  says what the pack wants then — `deny` (the default) or `allow`. A *typo* in a facet or tier id, by
  contrast, really is "not met": Reputation fails unknown ids closed so a misspelling cannot open a
  gate.
- **New `incident_profile` field** on the quest-level `reputation` block's outcomes and on the
  `mcareputation:record_incident` reward, naming which authored social profile the deed is evidence
  for. Quest completion stays **one** social outcome however the goods arrived — several deposits, the
  Deliver button, MCA's Gift gesture, final turn-in or the legacy right-click all end in the single
  award that carries the profile.
- **Two shipped profiles** under `data/mcaquests/mcareputation/incident_profiles/`, because
  Reputation's own do not cover a Quests deed: `mcaquests:quest_commission` (a completed quest is
  evidence of reliability, in Reputation's `commission_work` repeat-credit group so a farmed commission
  pays diminishing social credit) and `mcaquests:quest_commitment_broken` (a failed or abandoned quest
  is evidence against it, adverse and never discounted). Reputation's `donation_project` and
  `spared_outcome` already cover projects and situations, and are named the same way.
- Sample pack **08 — The Ledger of Standing** gains the vertical slice: `a_first_commission`, an
  ordinary job a total stranger can take, and `the_careful_commission`, which the giver offers only to
  someone whose finished work *they themselves* have seen twice.

### Added — the optional-dependency contract

- **`IntegrationRequirements`** works out what a quest, project or situation cannot be played without,
  from its typed content: objectives that read Townstead (in **any** project phase), locations anchored on
  a Townstead building, `capital_role` targets, Capitals rewards, and conditions — top-level, phase
  `unlock`, `all_of` — that ask either mod something. An `any_of` needs only what every branch needs, `not`
  of a Townstead gate is an absent-mod gate rather than a requirement, and Townstead rewards are optional
  side effects that never make a core quest unavailable. Integrations combine with AND. The Capitals rules
  are the ones `CapitalsQuestRequirements` shipped in 1.6.0, moved rather than rewritten; that class now
  delegates to them.
- The quest, project and situation loaders apply it after parsing and before validation. Exclusion is a
  supported outcome, not an error, under `strictJsonValidation` too; malformed content still fails. Chain
  `unlocks`/`prerequisites` and project `follow_up`/`unlock` links into excluded content are not reported
  as dangling. Datapack precedence is unchanged: the file that wins the merge is the one judged, so a
  core-only override of a Townstead file loads and one that still uses Townstead is still gated.
- **`UnavailableContent`** keeps an inert descriptor — id, kind, missing mod and capabilities, source pack,
  title — for each excluded definition, used only by paused records and diagnostics. One INFO line per
  kind summarises the exclusions per mod at load, `/mcaquests validate` repeats it, and
  `/mcaquests project debug` says why an excluded project is not loaded.
- The project sponsor gate asks the same question, so a project cannot be offered after a `/reload`
  withdraws what it needs (Capitals' `enabled` switch, for instance).

### Added — every project objective explains itself

- Each project objective row carries a **state** — done, in progress, blocked, paused, not observed yet —
  shown as a glyph and a word, never by colour alone, in the project screen and the quest log.
- A **Details** button on each project card expands help built from the same rules that grant credit:
  what counts, where, the next useful action, and why it is stuck. For a workforce objective: the village,
  the Townstead profession tier and its name, the eligible trades, how many residents were loaded,
  qualified and below the tier, and how Townstead awards profession XP. For a spirit objective: the
  metric, the rule, the starting value, the current value and the growth so far, and which buildings raise
  it, read from Townstead's own building data. For a building objective: complete and incomplete counts,
  what MCA requires in a building of that type, from MCA's own building data, and how to register one. For
  place, kill and talk objectives: what counts and where.
- **Show build area** on a card whose phase has positional work outlines in the world the exact area the
  server credits — the village's building box plus the objective's margin, or an anchor radius — for
  `client.showBuildAreaSeconds`, and prints the village, dimension, allowance and what counts there. While
  it is shown a HUD line says whether the block you are looking at is inside, and how far outside. On an
  MCA build that does not expose the box the outline is labelled approximate; credit is still exact. No
  map mod is needed.
- A placement that **could** have counted but did not says why on the action bar, at most once every two
  seconds: outside the build area (and by how much), already counted, your share reached, it belongs to
  another phase, or the project is in another dimension. Unrelated placements say nothing.
- **Open project menus refresh** when progress is made elsewhere — another player's blocks, a building
  registered, a phase advanced by the sweep, an operator repair — instead of showing the old numbers until
  reopened. Refreshes are coalesced to one per ten ticks, and the client keeps a newer card over an older
  one for the same instance.
- Projects a player is part of whose definition is not loaded stay in the quest log and HUD tracker,
  paused, with the reason.

### Added — instance-targeted diagnostics and recovery

- `/mcaquests project instances <id>` (level 2) lists every instance of a project, numbered, with its
  village, dimension, phase and revision.
- `/mcaquests project instance <id> <n> info` (level 2) diagnoses one instance: key, dimension, anchor,
  frozen radius, build area, dependencies, project-start spirit reading, and per objective its type,
  progress, target, evidence, baseline and where it came from, and state. Read-only; it names no player.
- `/mcaquests project instance <id> <n> recheck` (level 2) runs exactly the periodic sweep for that one
  instance and refreshes open menus. It settles a phase only if it is genuinely satisfied, and resets,
  moves or pays nothing else.
- `/mcaquests project instance <id> <n> skip [normal_rewards]`, `... reset` and
  `... rebaseline <objective> <value>` (level 3) **preview** a repair — the exact instance, phase, revision
  and effects — and issue a token; `/mcaquests project confirm <token>` (level 3) applies it. A token is
  single-use, belongs to the operator who previewed it, expires after a minute and is refused if the
  instance has changed since, and every applied repair is logged with the actor, the instance and its
  before and after state. A skip without `normal_rewards` settles the phase without payout — a skip is not
  proof the work happened — and with it pays the phase's rewards once through the normal, idempotent
  settlement; earned and queued rewards are never touched. The next phase takes its baselines as usual,
  and a finished project's follow-up is seeded.
- `/mcaquests debug mca` reports which conversation route is live — MCA's dialogue hook or the fallback —
  and what became of each hook variant.

### Added — datapack fields

- `talk_to_profession`: optional **`at_location_of`** (objective index). Only villagers at that sibling
  objective's frozen destination count, and the guidance marker uses the same test. An index that does
  not name a `reach_location`, `escort_entity`, `build_near_location` or `defend_location` objective is a
  load error under `strictJsonValidation`, and otherwise skips the quest at load with a warning. See
  DATAPACK.md.
- `project_place_block` and `project_kill_entity`: optional **`border_margin`** (0–64, default `0`).
- `townstead_spirit_project`: optional **`baseline`**, `"phase"` (default, the pre-1.7.0 rule with its
  timing fixed) or `"project"` — growth since the project began, from a reading every new instance takes
  when it starts.
- `townstead_workforce_project`: optional **`profession_policy`**, `"listed"` (default, the pre-1.7.0 rule)
  or `"any_progressive"`.
- `townstead_healthy_residents` and `townstead_resident_wellbeing_project`: optional
  **`last_known_max_age_days`** (see *Added — Townstead API v1*).
- Quests (Forge, Ultima Kingdoms): optional **`kingdom_lifecycle`** and **`institutional_commission`** (see
  *Added — Ultima Kingdoms provider*).

### Changed — datapack loading

- **A family target without a gate is now an error.** A quest whose target needs a findable relative and
  that has no `related_villager_status` gate on that relation was a warning outside `strictJsonValidation`
  from 1.4.3 to 1.6.5, as DATAPACK.md said it would not stay. Under strict validation it still fails the
  reload; otherwise the definition is now **skipped at load** with an error naming the objective, the
  relation and the gate to add. The bundled pack already passes.
- **A file that names another mod's content is excluded, not reported, when that mod is absent.** A
  definition using a type, item or entity from `townstead`, `mcacapitals`, `ultima_kingdoms`,
  `mcareputation`, `mcaconversations`, `ftbquests`, `iceandfire` or `bountiful` — `ultima_kingdoms:kingdom`,
  say — cannot even be parsed without that mod. It is now left out like any other optional-mod content,
  strict mode included, with one INFO line per kind at load naming the absent mods. Every id in the parse error is checked, not
  only the first. Any other unknown namespace still fails, since a typo and an absent mod look the same.
- **`format_version` is read.** It was documented from the first release and read by nothing. Every quest,
  project and situation file is checked before parsing: absent or `1` loads as always; a newer version is
  refused with an error saying the file was written for a newer MCA: Quests, and the definition is not
  loaded.
- A quest that pays nothing on completion — no rewards, no template rewards, no reputation outcome — gets a
  load warning.

### Changed — bundled content (1.7.0 audit)

- *Witch Hunt* guides toward a swamp hut, and *Last Banner Home* toward a pillager outpost (pillagers) and a
  woodland mansion (vindicators) — `source` hints on their kill objectives, as the other structure-bound
  quests already had.

### Added — config

- `client.showBuildAreaSeconds` (default `60`, 0–600): how long Show build area outlines a project's build
  area; `0` describes it in chat without the outline. See CONFIG.md.

### Added — translation keys (en_us and pt_br)

- Objectives: `mcaquests.objective.talk_to_profession_there`,
  `mcaquests.project.objective.townstead_spirit_points_since_phase` / `_since_start` and
  `mcaquests.project.objective.townstead_workforce_tier` (the last takes Townstead's own tier name,
  `townstead.profession.level.<n>`). The older `townstead_spirit_points` and `townstead_workforce` project
  keys are no longer used by the bundled objectives.
- Objective states: `mcaquests.project.status.{satisfied,in_progress,blocked,unavailable,unobserved}`.
- Help: `mcaquests.project.help.*` — `this_village`, `area.{village,anchor}`, `place.{counts,rule}`,
  `kill.counts`, `talk.{counts,where,how}`, `building.{rule,seen,incomplete,unreadable,requires,requirement,register}`,
  `spirit.{metric,metric_total,tier,rule_phase,rule_project,values,pending,unreadable,legacy,sources,source,sources_unknown}`
  and `workforce.{rule,not_vanilla,listed,any,observed,trades_seen,no_track,not_observed,how,assign}`.
- Build area: `mcaquests.project.buildarea.{summary,summary_approximate,summary_anchor,counts,place,kill,inside,inside_approximate,outside,look}`
  and placement feedback `mcaquests.project.place.{outside,already_counted,limit,dimension,not_this_phase,phase_later,phase_done}`.
- Buttons and tooltips: `mcaquests.button.project.{details,hide_details,build_area}`,
  `mcaquests.tooltip.project.{details,build_area}`.
- `mcaquests.reward.record_incident`, which 1.7.0's MCA: Reputation work referenced without defining.
- Reliability: `mcaquests.hud.more`, `mcaquests.quest.suspended.definition_changed`,
  `mcaquests.project.paused.{village_gone,definition_changed}` and
  `mcaquests.project.help.{village_gone,definition_changed}`.
- Receipts: `mcaquests.message.completion_receipts_unavailable`.
- Townstead: `mcaquests.command.townstead.status.binding`.
- Ultima Kingdoms (Forge): `mcaquests.condition.kingdom_standing`,
  `mcaquests.condition.institutional_service_available`, `mcaquests.reward.faction_standing`,
  `mcaquests.reward.faction_standing_unavailable`, `mcaquests.message.kingdom_context_changed`, and the
  commission messages `mcaquests.commission.{accept_failed,unverified_save,terms_unavailable,
  issuer_unavailable,make_room,receipts_unavailable,payment_failed,cancel_failed,not_authorized,
  service_unavailable}` and `mcaquests.commission.suspended.{terms_changed,issuer,ownership}`. These are
  in both locales on Forge only.
- Reworded: `mcaquests.reward.failed` (an admin can now restore the reward) and
  `mcaquests.command.townstead.status.detected` (names the bridge variant).

### Changed — bundled content

- **The Missing Mile** talks to the cartographer **of the village you travel to** (`at_location_of: 0`),
  as its dialogue always said; the giver's own cartographer no longer satisfies it.
- **Known Far and Wide** measures spirit from the project's start: phase 2 wants an inn and Tourism +2
  since the project began, phase 3 a music store and Commercial **+10** since it began (the inn's 5 and the
  music store's 5; it was +5 within the phase). An inn built during the welcome fund now counts for both
  phases. An instance already under way keeps its phase rule and its old numbers.
- **A Working Village** and **The Apprentices' Guild** count any trade whose Townstead progression reaches
  the tier (`profession_policy: "any_progressive"`); the listed trades become examples.
- **Walls before Winter**, **Rebuild the Walls**, **Roads and Lanterns**, **Muster the Militia** and
  **After-Raid Recovery** give their placement and kill objectives a 32-block `border_margin`.
- Objective wording: the workforce objective reads "Have 3 residents reach Townstead profession tier 2
  (Apprentice)", spirit objectives name Townstead's metric and whether growth is measured from the phase or
  the project, and a destination-bound talk objective says "there".

### Added — recovery commands

- `/mcaquests escort release <targets>` (level 2): frees escortees a quest left frozen.
- `/mcaquests rewards held <player>` (level 2), `/mcaquests rewards retry <player> <n>` and
  `/mcaquests rewards dismiss <player> <n>` (level 3): quest rewards that threw at turn-in.
- `/mcaquests quest rebase <player> <id>` (level 3) previews, and `... <id> confirm` accepts, a quest
  definition edited after acceptance.
- `/mcaquests project instance <id> <n> rebase` and `... rebind anchor|village` (level 3) preview a repair
  and issue a token for `/mcaquests project confirm <token>`, like the other instance repairs.

### Changed — commands

- `/mcaquests project advance <id>` and `reset <id>` act only when **exactly one** instance matches; with
  more, they refuse and list the instances. `advance <id> all` and `reset <id> all` preview the bulk
  operation and need a confirmation token. `advance` now goes through the same path as a repair: no
  rewards, the next phase's baselines taken, and a finished project marked complete without payout.

### Migration

- **Saved project instances:** a pre-1.7.0 instance outside the Overworld is re-keyed with its dimension
  on load, and every owed reward naming its old key follows it, instance snapshot included. Nothing is
  merged; a key already taken leaves the instance as it was, with a warning. An instance without a frozen
  anchor radius gets the global radius it was being tested against on its first sweep.
- **Spirit objectives in instances from before 1.7.0** have no project-start reading, so a `"project"`
  objective in one measures from its phase, as it did when the instance was started, and keeps its old
  number where 1.7.0 changed it (Known Far and Wide phase 3: +5), recorded in `BundledProjectMigrations`.
  No starting value is invented; `instance ... rebaseline` sets one explicitly. A phase entered by an
  older version that had not yet taken its reading takes it on its first sweep, labelled as such.
- **Records whose definition is now excluded** keep every field; nothing is deleted to empty a registry.
- **Escort holds from before 1.7.0** were never saved, so a villager frozen by one has no lease and no
  marker. It is not released automatically — nothing records whether it was frozen on purpose — and
  `/mcaquests escort release` frees it.
- **The outage ledger** starts empty and records from the first 1.7.0 start; time a definition was missing
  before that is not credited.
- **Objective fingerprints** are taken the first time an existing quest or open phase is checked, from the
  definition loaded then.
- **New saved data**, every field optional and written only when used: `mcaquests_escort_holds` and
  `mcaquests_content_outages` (world); `held_rewards` and `completion_receipts` (player); `objective_fp`,
  `outage_accounted` and the whereabouts memory (quest); `phase_fp` (project instance); `failed` (situations);
  `mcaquests_escort_hold` (entity). A 1.6.5 jar reading a 1.7.0 world ignores all of them.

### Compatibility

- The `mods.toml` dependency on MCA: Reputation is unchanged — still `mandatory=false`, still
  `versionRange="[0.2,)"`, still ordered `AFTER`. Its API version
  is still 1, so this build runs against 0.5.0 and earlier too: each 0.6.0 path is behind its
  capability string and falls back to what 1.6.5 did. A Quests-only install is unaffected, and the
  `mcareputation:profile` condition parses there exactly as it does everywhere else.
- **Add-ons: two records gained appended components.** `ReputationAward`'s `delta` is now an
  `OptionalInt` and it has a trailing `incidentProfile`; `ReputationOutcome` has a trailing
  `incidentProfile` and keeps its five-argument constructor. `QuestReward.RewardContext` gained a
  trailing `instance` and keeps its five-argument constructor, so an add-on reward that reads the
  context compiles unchanged. `ReputationAward.Builder` is unchanged apart from two new methods, so
  every existing construction site keeps working.
- New for add-ons: `ReputationBackend.deliver(...)`, `supportsFeature(...)`, `matchesProfile(...)` and
  the giver-aware `hasIncident(...)` / `resolveIncident(...)` overloads (all defaulted, so an add-on's
  own backend implementation still compiles); `ReputationDeliveryResult`, `ReputationProfileQuery`,
  `ReputationProfileMatch` and `ReputationFeatures`; `QuestReputation.deliver(...)`,
  `matchesProfile(...)` and `supportsFeature(...)`; `ReputationDedupe.incidentResolution(...)`;
  `ReputationAward.deltaOrZero()` and `isNoOp()`.
- **Network protocol 16 → 18** (NeoForge 17 → 18). `ProjectObjectiveLine` carries a state and expanded
  help, `ProjectCard` names its live instance, revision and whether it has a build area, `ProjectLogEntry`
  names its instance and why it is paused, and `ProjectScopeRequestC2SPacket`, `ProjectScopeS2CPacket` and
  `QuestMenusStaleS2CPacket` are new, as is `ExternalMapPointsS2CPacket` on Forge. A 1.6.5 client would
  decode each of these as the old shape, so client and server must match. 17 is skipped on Forge because two
  unreleased builds used it for different packets — the 1.6.6 test builds and Ultima Kingdoms' private R3
  provider — and a mismatched pair would pass the handshake and then fail to decode.
- **A new common vanilla mixin: `PlayerListAccessor`**, an `@Invoker` for `PlayerList#save`, used only to
  save the one player whose completion receipt is being confirmed. It is the first common class in
  `mcaquests.mixins.json`, which now has a `mixins` section beside `client`. It adds a method and injects
  nothing, so it cannot conflict with another mod's injection into `save`.
- **Add-ons (Forge): `QuestFailedEvent.Reason` gained `KINGDOM_CHANGED` and `CIVIC_BUILDING_LOST`.** An
  exhaustive `switch` over it no longer compiles; add a `default` branch. NeoForge's enum is unchanged.
- **New API:** the completion-receipt methods, `QuestCompletionReceipt` and
  `QuestCompletionReceiptReadyEvent` (both loaders); `openCommissionMenu`,
  `openInstitutionalCommissionMenu`, `renewInstitutionalCompletionConsumer`, `publishExternalMapPoints` and
  `ExternalMapPoint` (Forge). `QuestDefinition` gained trailing `kingdomLifecycle` and
  `institutionalCommission` components and keeps its previous constructors. `TownsteadBridge` gained four
  default methods — `lastKnownResident`, `bindingPath`, `onBound` and `onUnbound` — so an implementation
  compiles unchanged. The two Townstead healthy-resident objective records gained a trailing
  `lastKnownMaxAgeDays` and keep their previous constructors.
- **Additive:** `BiomeTarget.locateAsync` and `BlockTarget.locateAsync` (the queued forms of `locate`,
  which still answers in one call), `StructureSearches.requestBiome` / `requestBlock`, and the
  `BlockRingScan` class.
- **The API jar now compiles on its own.** It shipped `QuestCondition` without the `QuestContext` its only
  method takes, among other types its public signatures name, so an add-on implementing a condition could
  not compile against it. It now carries every type an exported signature reaches, transitively — 95 more
  read-model classes on Forge, 89 on NeoForge — and `ApiJarClosureTest` fails the build when one is
  missing. They are still a read model, not a stability promise, and must never be shipped by a consumer.
- **`mods.toml`:** Townstead's range is `[0.7.5,0.9)` (was `[0.7.5,0.8)`), stating what was verified; 0.9
  has not been seen. On Forge, Ultima Kingdoms is a new **optional** dependency, `[0.1,)`, ordering `NONE`,
  because Ultima loads after Quests to register its own condition and `AFTER` would be a cycle. Ultima
  Kingdoms' own range for MCA: Quests must include 1.7.0 (`[1.6.5,1.8)` in its current source).
- **New mixins: four variants of an observe-only hook on MCA's `EntityCommandHandler.interactAt`**, one per
  MCA package root, in `mcaquests.mca.mixins.json` (`required: false`, plugin-gated like the Gift hook,
  which picks the variant whose root is present and verifies the exact descriptor). It injects at `RETURN`,
  never cancels and never changes the return value, so MCA and any other mod hooking the same method behave
  exactly as without it; it passes `this` as `Object` and links no MCA type. It was needed because MCA's
  dialogue does not reliably produce the Forge event talk objectives used to rely on (see *Fixed —
  conversations*).
- **Behaviour visible to datapack authors:** a definition that needs Townstead or MCA Capitals — however
  it is named and wherever it lives, including one that needs it only in a later project phase or for a
  Capitals reward — is not loaded without the mod; `talk_to_profession` now counts conversations held with
  an item in hand and no longer counts sneak-clicks; `townstead_building_project` counts only complete
  buildings; spirit readings are taken when a phase opens rather than on its first sweep, which can make a
  `points_delta` objective easier than before, never harder; `project_talk_to_profession` counts a
  resident of the project's village wherever they are, which matches more often; the default
  `border_margin` of `0` keeps every existing placement and kill objective exactly as strict as it was.
  From the 1.7.0 audit: a family target without its `related_villager_status` gate now skips the quest at
  load; a file naming content from an absent optional mod is excluded instead of reported; a
  `format_version` above `1` is refused; `place_block` no longer counts a re-placed position and
  `break_block` no longer counts the player's own blocks; and an objective edit that is not a pure append
  pauses work already accepted until it is rebased (see *Changed — datapack loading* and *Fixed — records
  that outlive their village or their definition*).
- **Add-ons: source-compatible additions.** `ProjectObjective` gained defaulted `requiredFor`, `explain`
  and `status`; `PollingProjectObjective` gained defaulted `onPhaseEntered`, `isPending` and
  `resolvePending`; `TownsteadBridge` gained a defaulted `spiritContributions`. New: the
  `TownsteadProjectObjective` interface, `ProjectObjectiveContext`, `ProjectObjectiveStatus`,
  `IntegrationRequirements`, `UnavailableContent`, `ScopeGeometry`, `ProjectPhases`, `ProjectRecovery` and
  `ConversationCredit`. Records that gained trailing components keep their previous constructors:
  `TalkToProfessionObjective`, `ProjectPlaceBlockObjective`, `ProjectKillObjective`,
  `TownsteadSpiritProjectObjective`, `TownsteadWorkforceProjectObjective`, `ProjectObjectiveLine`,
  `ProjectCard` and `ProjectLogEntry`. `QuestChainValidator.validate` and `ProjectValidator.validate` /
  `validateLink` gained overloads taking the excluded definitions; the old signatures remain.
  `McaQuestsApi.notifyVillagerConversation` is unchanged and now shares the dialogue hook's validation and
  de-duplication.
- **Saves:** `ProjectState` gained `anchor_radius`, `revision`, `extra` and `deferred_follow_ups`, all
  written only when set, so an untouched pre-1.7.0 instance keeps its shape until something changes it;
  see *Migration*.
- **MCA binding:** new optional members `Village.getBox`, `Building.isComplete`,
  `BuildingTypes.getInstance` / `getBuildingType` / `getBuildingTypes` and `BuildingType.getGroups`,
  present in every build `mca_probe_versions` lists; an MCA without them degrades to approximate outlines,
  counting every registered building, and generic help. **Townstead binding:** a new optional member,
  `BuildingSpiritIndex.contributionsFor`, under `READ_SPIRIT`, used only to name which buildings raise a
  spirit. The overloaded Townstead members bind by their first parameter's type, and a member of any
  reflective binding that matches two methods is now unbound rather than guessed (see *Fixed — Townstead
  profession tracks and skills*).
- Neither Townstead nor MCA Capitals became a dependency; both stay optional in `mods.toml`.

### Build

- **Townstead's `api.v1` is compiled from source at a pinned commit** (`townstead_api_repo` and
  `townstead_api_commit` in `gradle.properties`), since no Maven publishes it. The pin is Townstead's
  `0.8-alpha-2` head `aaa558a0`, whose 108 `api.v1` classes are signature-identical to a Townstead 0.8.0
  jar built from it. `-PtownsteadApiJar=<jar>`, `-PtownsteadApiSources=<checkout>` and
  `-PtownsteadApi=reflective-only` (a jar without the typed adapter, named `-reflective-only`) override it.
- `verifyReobfJar` also runs `verifyTownsteadAdapter`: a `typed` jar must carry the adapter and declare
  `MCAQuests-Townstead-Api: typed:<commit>` in its manifest; a `reflective-only` jar must do neither.
- The API jar's contents are `apiReadModel` in `build.gradle`: the classes add-ons name directly, then
  every class their signatures reach.
- `mca_probe_versions` adds MCA 7.7.1-beta.1 and 7.7.1-beta.2; both resolve to `forge.net.conczin.mca`.

### Documentation

- DATAPACK.md: a section on content that needs an optional mod and is not loaded without it (now also
  Ultima Kingdoms, and files naming an absent mod's own content), what counts as talking to a villager,
  `at_location_of`, `border_margin`, the spirit `baseline`, `profession_policy`, the project commands
  including `rebase` and `rebind`; `format_version`, the `place_block`/`break_block` rules, the family-gate
  promotion; a new *Editing content that is in use* section with the recovery commands; and a new *Ultima
  Kingdoms (Forge)* section (`kingdom_lifecycle`, standing, faction rewards, commissions). The old claim
  that Townstead projects "sit at zero" without Townstead is gone.
- TOWNSTEAD.md: Townstead profession tiers and how residents earn them, spirit baselines and Tourism, the
  inn's registration and completeness, Known Far and Wide's rules, removal behaviour for projects, FAQ
  entries for *A Working Village* and the "welcoming points"; the API v1 binding (#1), 0.7.7's two builds,
  and what 1.7.0 verified.
- CONFIG.md: `client.showBuildAreaSeconds`; a `[projects]` section and the two project tracker keys, until
  now documented only in DATAPACK.md; the followed quest past `questTrackerMaxEntries`; what
  `guidanceSearchesPerPass` limits now, and how biome and block searches run on the queue.
- README.md: bundled counts corrected to what a plain install loads (189 quests, 10 projects, 11
  situations) and what Townstead and Capitals add; requirement rows for MCA: Reputation, Ultima Kingdoms,
  JourneyMap, Xaero's Minimap and Map Atlases; the MCA: Conversations wording (it never credited talk
  objectives); the Townstead row.
- MAPATLASES.md: the verified build (`1.20-6.0.20`) and points published by other mods. CURSEFORGE.md:
  counts, the Townstead range, MCA: Conversations, MCA: Reputation and Ultima Kingdoms. FTBQUESTS.md: a stale
  protocol number. CAPITALS.md.
- CLAUDE.md: the mixin configs (a common accessor in `mcaquests.mixins.json`), Ultima Kingdoms and the
  Townstead v1 adapter, current line references, the fixtures. MODMAP.md regenerated.
- `docs/audit/STABILIZATION.md`: the 1.7.0 verification record — commands, probes, runtime rows, client
  runs, Ultima acceptance, findings and what is still manual.
- Removed `docs/DATAPACK.md`, `docs/TOWNSTEAD.md`, `docs/BOUNTIFUL.md`, `docs/FTBQUESTS.md` and
  `docs/ICEANDFIRE.md`: stale or identical copies of the root files, which are the only ones kept current.

### Tests

- New: `IntegrationRequirementsTest` (the installation matrix, a later-phase and a reward-only dependency,
  capability-level exclusion, `not`/`any_of`, Townstead rewards as optional),
  `BuiltinIntegrationRequirementsTest` (every shipped definition's derived dependencies match its location;
  the reported projects are excluded on a base install; no duplicate ids), `TownsteadSpiritBaselineTest`
  (phase-entry timing, project baseline, pre-existing spirit, pending readings, save/load, high-water,
  legacy migration, operator baseline), `TownsteadBuildingAndWorkforceTest` (clamped comparison, unknown
  is not zero, incomplete buildings, trade policy, bundled opt-in), `ProjectRecoveryAndScopeTest`
  (margin geometry, geometry round trip, dimension-qualified identities, legacy re-key with owed rewards,
  new state fields, deferred rewards, repair-token rules), `ConversationCreditTest` (one click through two
  routes, Missing Mile's destination link, `at_location_of` validation, excluded chain targets),
  `LibraryRestorationUpgradeTest` (a partly counted 1.6.5 `catalogue` completes on the third librarian;
  residents count anywhere), `TownsteadOverloadSelectionTest` (an overload named by its first parameter
  binds in either listing order; an unhinted overload binds nothing); `NoMcaMixinLinkTest` asserts the
  dialogue hook ships for all four package roots and `McaGiftMixinPluginTest` the decorated handler name.
- `TownsteadBindingProbeTest` now also invokes the bound `spec` against the real jar and requires the
  farmer's track to have a ceiling and at least two tiers.
- A disposable production-server fixture (`tools/reliability-runtime-test/`, never shipped) drives real
  MCA villagers with a fake player through the same calls the network handler makes, and checks content
  exclusion, placement area, instance-targeted repair and the profession tracks Townstead reports. It is
  what found the binding defect above. For 1.7.0 it also checks place/break farming, a reward that throws
  during a real turn-in, a project whose village does not exist, a completion receipt through the real
  player-file save, `/reload`, and the time one player's guidance pass takes (the measurement behind
  *Fixed — guidance hitches*); its restart row carries escort holds, a reordered project phase and a
  Townstead outage across three boots of one world. That row found that escort leases were written empty
  at shutdown (the registry was cleared on `ServerStoppingEvent`, before the final save), fixed before
  release. `tools/townstead-runtime-test/` (#1) exercises whichever Townstead bridge binds. The rows and
  their results are recorded in `docs/audit/STABILIZATION.md`.
- New for 1.7.0: `OptionalModNamespacesTest`, `FormatVersionTest`, `EscortHoldLeaseTest`,
  `ContentOutageLedgerTest`, `PersonalPlacementMemoryTest`, `HeldQuestRewardTest`,
  `DefinitionFingerprintTest`, `VillageGoneRecoveryTest`, `HudTrackedRowTest`, `SituationFailureRecordTest`,
  `ApiJarClosureTest`, `ConfigDocumentedTest` (every config key has a CONFIG.md row), `BiomeSpiralTest` and
  `BlockRingScanTest` (the queued searches visit vanilla's and the old scan's points in the same order),
  `CompletionReceiptOutboxTest`, `CompletionReceiptDurabilitySourceTest` and
  `ReputationProfileAdoptionTest`; the
  Townstead API v1 tests `ApiTownsteadBridgeTest`, `ApiTownsteadEventsTest`, `TownsteadCompatSelectionTest`,
  `TownsteadEventSignalsTest` and `TownsteadResidentEvidenceTest` with `FakeTownstead`/`FakeTownsteadApi`;
  and on Forge the Ultima tests `KingdomLifecycleCodecTest`, `KingdomLifecyclePolicyTest`,
  `KingdomBindingPersistenceTest`, `FactionRewardBatchTest`, `FactionStandingRewardIdentityTest`,
  `InstitutionalCommissionBridgeTest`, `InstitutionalCommissionPersistenceTest`,
  `PublicServiceReflectionTest`, `NoUltimaStaticLinkTest`, `ExternalAtlasPointsTest` and
  `ExternalMapPointsPacketTest`. `IntegrationRequirementsTest` gained the Ultima rows and
  `TargetGateValidatorTest` the promotion; `QuestLogicTest` no longer depends on test order.

## [1.6.5] - 2026-09-15

Item deliveries stop being an all-or-nothing guess. A quest that asks for six blaze rods now counts
rods as you hand them over, tells you what happened every time, and can be paid either from the
villager's Quests menu or with MCA's own **Gift** gesture.

### Added — item delivery service

- A **delivery ledger** persisted with each objective's progress, under the new `mcaquests_delivery`
  key in `extra()` (`schema`, `delivered_units`, `proof_acknowledged`, `definition_fingerprint`).
  It stores counts only, never item stacks, and it is the one place that answers "how much of this
  obligation is already paid". Possession is no longer read as a deposit, which is what let a player
  carrying everything a quest asked for still be told the delivery was incomplete.
- **Saves from 1.6.4 and earlier migrate on first read**, per objective: a `deliver_to_villager` with
  a legacy `count >= 1` or `delivered_to_inventory = true`, and an `item_delivery` with
  `delivered = true`, are read as **fully** delivered rather than as one unit of many; anything that
  had not committed migrates to zero (a proof objective migrates as acknowledged, never as units).
  Nothing is rewritten until something reads the objective, so an
  untouched save stays untouched. Deposits recorded against a different obligation than the one now at
  that objective index (a pack that changed the item or the objective type) are refused rather than
  guessed at; changing only the *quantity* keeps the deposits.
- New `quest/delivery/` package: `DeliveryService` is the single commit path shared by the Deliver
  button, MCA Gift, the legacy right-click and final turn-in, so no route can take goods a different
  way from another. `DeliveryRequest`, `DeliveryResult`, `DeliveryLedger`, `DeliveryView` and
  `DeliveryRecipientResolver` round it out.
- **Final turn-in plans through the same service.** `DeliveryService.planTurnIn(player, def, active,
  giver)` returns a `TurnInPlan` — one shared reservation across every outstanding
  `mcaquests:item_delivery` obligation of the quest, a single `commit()`, and `creditLedger(active)` afterwards — built from one
  `DeliveryRequest.turnIn(...)` per obligation, so `Method.TURN_IN` is a real route rather than a name.
  `QuestManager.prepareDeliveries` is now a thin wrapper around it, `completeQuest` keeps its single
  commit and then credits the ledger, and `isComplete` asks whether the outstanding units are
  affordable under the same slot policy the hand-over will use.
- **Partial deposits are the default.** Bring one crossbow of two and it is counted and kept; the
  quest reads 1/2 until the second arrives.
- **Surplus is never taken.** A hand-in commits at most what is still outstanding, and the ledger is
  clamped to the requirement, so extra stock stays with the player.
- **Slot-exact reservation** in `InventoryTransfer`, applied on **every** route — the Deliver button,
  MCA Gift, the legacy right-click, the add-on transfer path and final turn-in alike. A delivery spends
  the hotbar and main inventory only — never worn armour, never the offhand — unless a slot is named
  explicitly, which is what the Gift gesture does with the main hand; and it prefers a plain stack over
  a named or enchanted one, falling back to the latter only when nothing plain will do. A nested commit
  (a container listener reaching back into quest state mid-transfer) is refused rather than allowed to
  debit the same stack twice.
- **Non-consuming proof objectives are now "Show items"**: the villager is shown the goods, the
  objective records `proof_acknowledged`, and **nothing is taken**.
- `ActiveQuest` mints and persists an `instance` UUID for each copy of a quest, lazily and only when
  something needs to name that copy. Two copies of a repeatable quest, or a re-accepted one, are now
  distinguishable, so a replayed delivery cannot be applied to a quest the player has since restarted.
- The villager Quests menu now shows **one card per relevant active quest**, including a quest whose
  delivery recipient is the villager being spoken to even when somebody else gave it.

### Added — delivery in the quest menu

- Per-card **Deliver N ×**, **Show items** and **Deliver & complete** buttons. Only the Deliver/Show
  items button is ever drawn disabled, and then it carries a tooltip explaining why ("Visit %s to
  deliver these items.", "You are not carrying anything this delivery can take."); **Deliver & complete** is simply absent when it
  does not apply rather than shown greyed out. Objective rows read
  `Delivered: x / y    Available: z`.
- An inline **chooser** when more than one quest wants the same item, so the player picks which
  obligation is paid instead of the server guessing.
- A **Gift hint** on a deliverable card, shown only when the Gift bridge is actually available on this
  installation.
- The refreshed screen carries a **notice line** with the result of what was just done ("Delivered 1 of
  2", "They have no room to take these"). A silently refused delivery is the failure this work exists
  to remove: every refusal now names itself.

### Added — native MCA Gift hand-in

- Holding a quest item and choosing **Gift** in MCA's own menu pays that delivery, one item per gift,
  to the villager the quest actually named. A gift no quest asked for keeps MCA's ordinary behaviour
  untouched.
- New common mixin config `mcaquests.mca.mixins.json` (`required: false`, plugin-gated by
  `compat/mca/McaGiftMixinPlugin`), carrying four variants — one per MCA package root, since MCA has
  repackaged twice along two independent axes. Each HEAD-injects, cancellable, into
  `VillagerCommandHandler#handle(ServerPlayer, String)`; the plugin applies the single variant whose
  class this installation ships and skips the other three, which is the healthy outcome, not a
  failure. `handle` was chosen over `giveGift` because its descriptor carries nothing but vanilla
  types, so the hook exists without MCA ever entering this mod's constant pool.
- **Only the `gift` command is examined**; every other command passes through before anything is
  resolved. When a quest takes the gift the return value is set to `true` and MCA's gift branch is
  cancelled, so **no hearts, mood or saturation** are awarded for that unit.
- **Coexistence:** another mod's HEAD injector into the same method still runs; its later or RETURN
  injectors do not run for the one invocation this cancels. A mod that **overwrites or replaces `handle` in the
  target class** stops the hook applying, and the bridge then reports itself **unavailable**
  (`BRIDGE_UNAVAILABLE`, visible in the new debug command and in a log line) instead of failing
  silently — the quest menu remains the working route. The probe reports only what it can verify: it
  knows whether its own injection went in, so a redirect at some other call site is not something it
  can detect.
- `McaBinding`'s manifest gains two required members, `EntityCommandHandler.entity` and
  `getInteractingPlayer()`, reached by the reflective layer only; field binding now walks superclasses
  so a `protected final` field can be read. Both are verified against every build listed in
  `mca_probe_versions` by `McaBindingProbeTest`.

### Added — commands

- `/mcaquests debug delivery`, under the `debug` literal at permission level 2. Read-only apart from
  minting the lazy per-copy quest instance id, which the quest menu would mint anyway; nothing is
  transferred, credited or refused by running it. Lists every active quest with an item delivery, its
  recipient, delivered/remaining/available counts, whether it can be paid at the villager you are
  standing next to and why not, and the state of the Gift bridge, hook and MCA binding.
- `/mcaquests debug mca` now appends the gift-hook probe state to its binding report, so the applied
  variant (or the reason none applied) shows up next to the package root that was matched.

### Changed — deliver_to_villager progress (datapack-visible)

- `DeliverToVillagerObjective.required()` now returns the **item count** instead of `1`, and progress
  counts items. "Deliver two crossbows" reads 0/2, 1/2, 2/2 where it previously read 0/1 and jumped.
  Anything that displayed `current/required` for this objective — cards, HUD tracker, journal, add-ons
  — now shows items. See [DATAPACK.md](DATAPACK.md).
- Goods are credited by an explicit hand-in (Deliver, Gift, or the opt-in legacy right-click) rather
  than by the interaction alone, and a committed unit is never charged again.
- The recipient highlight now clears only once the objective is **fully** satisfied, so a partly paid
  delivery keeps pointing at the villager the rest is owed to instead of going dark after the first
  item.
- `mcaquests:item_delivery` completion is now deposits **plus** carried goods, so a player who handed
  over four of six rods and carries two has satisfied it. Turn-in takes only what is still
  outstanding. A pure proof objective (`consume: false`, no destination) is unchanged: it still asks
  whether all of the goods are carried right now.
- **Deliveries draw only from the pack (datapack-visible).** A turn-in, the Deliver button, MCA Gift
  and the add-on transfer path all take goods from the hotbar and main inventory only, never worn
  armour or an offhand stack, and prefer plain stacks over named or enchanted ones. An
  `mcaquests:item_delivery` likewise counts only the hotbar and main inventory towards progress, so an
  item that is worn or held in the offhand reads as *short* until it is moved into the pack rather than
  being taken silently. A pure proof objective (`consume: false`, no destination) takes nothing and so
  still counts the whole inventory. See [DATAPACK.md](DATAPACK.md).
- **Committed goods are not refunded when a quest is abandoned.** The abandon tooltip and a server
  message both say so, naming how many items stay with the recipient.

### Changed — configuration

Two new `[turn_in]` keys, documented in [CONFIG.md](CONFIG.md):

- `enableMcaGiftDelivery` (default `true`) — let MCA's Gift action pay a quest delivery. Turn it off
  to diagnose a compatibility problem; the Deliver button is unaffected either way.
- `legacyInteractDelivery` (default `false`) — restore the pre-1.6.5 behaviour where right-clicking
  the recipient handed over a whole payload. Off by default deliberately: that click is also the click
  that opens a conversation. When on it uses the same transaction as the Deliver button and now
  explains a refusal instead of returning silently.

### Changed — network protocol

- `QuestNetwork.PROTOCOL_VERSION` **15 → 16**; client and server must match. `QuestDeliverC2SPacket`
  is new (the Deliver action, registered last so no existing packet id moves); `CardObjective` gained
  `delivered`, `available`, a `Delivery` capability enum (`NONE`, `DELIVER_HERE`, `DELIVER_BLOCKED`,
  `SHOW_HERE`, `SHOW_BLOCKED`, `SETTLED`, `SHOWN`), `giftCapable` and `reason`; `QuestCard` gained
  `instance`, its own per-card `state` and `deliverCompletes`; and the menu packet gained the notice
  line. A 1.6.4 client would read the new fields as the start of the next objective and draw nonsense,
  which is why the handshake has to refuse it. Save data is unaffected.

### Changed — bundled quest dialogue (translators)

Thirteen lines were reworded across six bundled quests so the villager names the recipient and both
hand-in routes. **No quest ids, item counts or rewards changed.**

- `adventurer/last_banner_home` — `offer`, `accept`, `in_progress`
- `adventurer/nether_relay` — `offer`, `accept`, `in_progress`
- `compat/capitals/a_lords_due` (the `capitals_court` compat pack) — `accept`, `in_progress`
- `chains/bell_shields_for_neighbors` — `accept`, `in_progress`
- `chains/remedy_the_fevered_word` — `accept`
- `relations/monument_of_names` — `accept`, `in_progress`

### Added — translation keys

Forty-eight new keys in `en_us` and `pt_br` (full locale parity is enforced by `LocaleParityTest`):

- **Delivery results (13)** — `mcaquests.delivery.result.` + `delivered_partial`,
  `delivery_satisfied`, `proof_acknowledged`, `already_delivered`, `wrong_recipient`,
  `no_matching_items`, `destination_full`, `recipient_unavailable`, `objective_paused`,
  `ambiguous_delivery`, `stale_request`, `invalid_request`, `bridge_unavailable`.
- **Menu buttons, tooltips and lines (12)** — `mcaquests.button.deliver`,
  `mcaquests.button.deliver_complete`, `mcaquests.button.show_items`, `mcaquests.tooltip.deliver`,
  `mcaquests.tooltip.deliver.nothing`, `mcaquests.tooltip.deliver_complete`,
  `mcaquests.tooltip.show_items`, `mcaquests.tooltip.delivery_choose`, `mcaquests.delivery.line`,
  `mcaquests.delivery.gift_hint`, `mcaquests.delivery.visit_recipient`, `mcaquests.delivery.choose`.
- **Abandon warning (2)** — `mcaquests.tooltip.abandon.deposited`,
  `mcaquests.message.abandon_deposits_kept`.
- **Debug command (21)** — `mcaquests.command.debug.delivery.` + `no_data`, `no_level`, `header`,
  `here`, `here.none`, `none`, `quest`, `objective`, `recipient`, `recipient.unresolved`, `routes`,
  `reason`, `reason.none`, `bridge`, `bridge.available`, `bridge.off`, `bridge.refused`, `hook`,
  `binding`, `yes`, `no`.

### Fixed

- `BountifulMixinPlugin`'s post-apply check reported a **working** Bountiful hook as FAILED. It looked
  only for an inlined static call to the handler, while Mixin 0.8.5 ordinarily emits a call to the
  callback it merged into the target class. Both shapes are now accepted, so the probe that exists to
  catch a silent no-op stops manufacturing a false alarm about one.
- A refused `deliver_to_villager` hand-off used to return silently for the wrong recipient, too few
  items and a full inventory alike. Every outcome now has a named result and a sentence — with two
  deliberate exceptions on the opt-in legacy right-click route (`DeliveryService.legacyInteract`),
  where a click on the wrong villager and a click on an already-finished delivery stay quiet, because
  neither is a question the player asked.
- The quest menu drove every card from a single global status, so a villager holding one finished and
  one unfinished quest drew **Complete** on both. Each card now carries its own state.

### Compatibility

- **Add-ons: three records gained appended components** — `CardObjective` (5 → 10), `QuestCard`
  (8 → 11) and `QuestMenuDataS2CPacket` (7 → 8, the new `notice`). All three break only code that
  calls the **full canonical** component list: `CardObjective` keeps its pre-1.6.5 five-argument
  constructor, `QuestCard` its eight-argument one, and the `QuestMenuDataS2CPacket.cards(...)`
  factories are unchanged, so anything using those compiles as it did. `DeliveryRequest` is entirely
  new and cannot break an existing add-on. Nothing under `api/` changed.
- **`DeliverToVillagerObjective.required()` changed meaning** (see above). An add-on that assumed `1`
  now reads the item count.
- New public methods for add-ons: `DeliverToVillagerObjective.transfers()` and `deliveredUnits()`,
  `ItemDeliveryObjective.deliveredUnits()`, `outstandingUnits()` and a progress-aware `canDeliver()`,
  `ActiveQuest.instance()`, `instanceIfPresent()` and `isInstance()`, `QuestManager.deliver()` and a
  notice-carrying `sendMenu()`, `McaBinding.COMMAND_HANDLER_ENTITY`,
  `COMMAND_HANDLER_INTERACTING_PLAYER` and `logGiftHookOnce()`, and
  `McaHandles.commandHandlerEntity()` / `commandHandlerInteractingPlayer()`.
- Also new for add-ons: `DeliveryService.planTurnIn(...)` with its `TurnInPlan` (`commit()`,
  `creditLedger(...)`, `charges()`) and `DeliveryRequest.turnIn(...)`; `McaButton.Builder.active(boolean)`;
  and a public slot-aware `InventoryTransfer` surface — `defaultSourceSlots`, `sourceSlots`,
  `singleSlot`, `isDefaultSourceSlot`, `countIn`, `isPlain`, `isCommitting` and
  `Plan.reserve(IntSet, Predicate, int, Container)`.
- `ItemDeliveryObjective.deliver(ServerPlayer, Entity, ObjectiveProgress)` is retained for add-ons but
  now delegates to `DeliveryService.transferOutstanding`, so an add-on cannot charge a player twice for
  a delivery they have partly paid.

## [1.6.4] - 2026-09-10

A versioned API artifact for sibling add-ons, and an escort-from-village gate that stops a
villager standing in the middle of town from asking to be walked home.

### Added — API jar

- **`apiJar` Gradle task** produces `build/libs/mcaquests-<version>-api.jar`, a compile-only
  artifact containing the `api` package plus a named read-model slice of quest classes (quest
  definition, manager, situation and template classes, the objective, reward and condition types,
  and the player quest state types) intended for sibling add-ons such as MCA: Conversations. It is
  for sibling add-ons to compile against and must never be shipped inside another mod — MCA:
  Quests is the only thing that supplies these classes at runtime, and a bundled copy is a
  duplicate-class error, not a fallback. Classes outside `api/` are a read model of the current
  shape of these types, not a stability promise. The new `verifyApiJar` check, wired into `build`,
  fails if an exported class goes missing or a resource leaks into the jar.

### Added — escort-from-village gate

- Every `escort_entity` quest — built-in pack included — is now refused at offer time, and again at
  accept time, when the giver villager is within `minEscortDistanceFromVillage` blocks (measured
  horizontally) of a village, or while that answer is still pending. This applies on top of the
  existing `min_journey` distance check. Debug reasons are `NEAR_VILLAGE` and
  `VILLAGE_CHECK_PENDING`, shown by `/mcaquests debug quest`.
- Three new `[behavior]` config keys, documented in [CONFIG.md](CONFIG.md):
  - `minEscortDistanceFromVillage` (default `500`, range `0`–`2048`, `0` disables) — how far the
    giver must be from the nearest village before any escort quest is offered.
  - `villagePoiDetectionRadius` (default `64`, range `0`–`128`, `0` disables) — radius of the cheap
    village-bell check that backs the gate above.
  - `extraVillageStructures` (default empty) — extra structure ids or `#tag` ids counted as
    villages, for village mods that do not join `#minecraft:village`.
- New leaf condition `mcaquests:giver_distance_from_any_village` (`min_distance`, default `0`),
  documented in [DATAPACK.md](DATAPACK.md) — met only once the giver is proven to be that far from
  any village; a still-pending check counts as *not met*. Distinct from the existing
  `mcaquests:giver_distance_from_village`, which measures only the giver's own MCA home village and
  so still passes for a villager standing in somebody else's town.

### Added — village detection

- New `VillageProximity` service answers whether a position is near a village, checking cheapest
  first: the MCA Reborn village registry (which also covers MCA Capitals capitals, since a capital
  is an MCA village), a village bell (`minecraft:meeting` point of interest) within the smaller of
  `villagePoiDetectionRadius` and the gate distance, then a bounded off-thread scan of structure
  starts. The structure scan is cached per 128-block region, capped at 512 entries with
  least-recently-used eviction, until world unload, server stop, or `/reload`; while a scan is
  pending the answer is UNKNOWN rather than guessed.
- New structure tag `#mcaquests:villages` (containing `#minecraft:village`) is the extension point
  for village mods: one that already joins `#minecraft:village` needs nothing further, and one that
  does not can be added to `#mcaquests:villages` by a datapack, or listed by id in
  `extraVillageStructures`.
- `StructureSearches` gained an exhaustive area-scan mode (`requestAllWithin`), on its own bounded
  queue but sharing the one-outstanding-chunk-request budget with the single-target guidance search
  it already ran for quest markers.

### Added — profession item rewards

- `mcaquests:item` accepts an optional `enchantments` map (enchantment id → level). Values are
  enchantment **levels**, not enchanting-table power (Sharpness I is `1`), applied exactly and then
  clamped by the new `maxRewardEnchantmentLevel` config key (default `1`, range `0`–`5`; `0` strips
  enchantments from every reward), documented in [CONFIG.md](CONFIG.md). `minecraft:enchanted_book`
  stores the enchantment rather than wearing it.
- New reward type `mcaquests:item_pool`: one item chosen from a weighted list of entries (`item`,
  `count`, `weight`, `enchantments`), documented in [DATAPACK.md](DATAPACK.md#item-pools). The choice
  is rolled once when the quest is accepted and frozen with it, the same rule `mcaquests:currency`
  already followed, so the offer card before acceptance and the accepted card and payout afterwards
  always agree, including across a reconnect or a reload. The offer card shows every entry the pool
  could give; the accepted card shows only the one chosen. An entry naming an item this install cannot resolve is
  skipped and logged once per id, so a pool may safely name items from an optional mod; a pool with no
  resolvable entry grants nothing.
- `/mcaquests validate` gained two warnings, neither of which fails the load: an `item_pool` reward
  with no resolvable entry on this install, and an enchantment that either does not normally belong on
  the item it is applied to (an enchanted book is exempt) or asks for a level above that enchantment's
  own maximum.
- New translation keys `mcaquests.reward.item_enchanted` and `mcaquests.reward.item_pool`, added to
  both shipped locales (`en_us`, `pt_br`).
- The bundled pack's own item rewards now follow a gear policy, partly enforced by a unit test and
  documented under [Item pools](DATAPACK.md#item-pools): an `easy` quest never carries an enchantment
  and never a tiered tool, a piece of armour, or a shield (consumables, materials and simple tools
  such as shears are fine); a `medium` quest sticks to unenchanted items — materials, food, or an
  unenchanted tool, armour piece or shield; `hard` is the only tier that may carry an enchanted item,
  and only when the quest is `once` or on a cooldown of at least 48000 ticks, though a hard quest may
  just as well give an unenchanted item; no enchantment level ever goes above 1; a freely `repeatable`
  quest carries no item reward at all.

### Added — tracker opacity

- New client-only config key `questTrackerOpacity` (default `100`, range `0`–`100`) scales the quest
  tracker's background — `PANEL` or `SHADED` alike — without fading the text, icons or progress bars
  drawn on top of it. Documented in [CONFIG.md](CONFIG.md).

### Fixed — tracker background styles

- `questTrackerStyle = SHADED` looked like it did nothing: before 1.6.4 `SHADED` was a flat
  half-transparent black box that sat inside the same footprint as `PANEL` and read as the same dark
  slab in most scenes, so switching styles looked like nothing happened, even though the setting was
  being read and branched on correctly every frame. `SHADED` is now a genuinely lighter treatment — a
  soft, borderless gradient wash that fades in from the top.
  Both tracker keys, like every `questTrackerStyle`/`questTrackerOpacity`/`questTrackerBackground`
  key, live in `config/mcaquests-client.toml` and are read fresh every frame, so an edit takes effect
  as soon as the file is saved — no restart, no world reload.

### Fixed — tracker text wrapping

- Every quest tracker row — title, objective, guidance, deadline, and project rows — now wraps to
  stay within a block about `200` scaled pixels wide, or half the screen width on small windows, and
  honours line breaks embedded in the text. Before 1.6.4 an objective component containing newlines, such as
  the multi-line bounty poster supplied by the MCA: Crime add-on, rendered as a single row of
  missing-glyph boxes running off the screen. A wrapped row keeps its glyph on the first line and its
  progress bar under the last. No config key changed and no network shape changed; add-on authors who
  hand the tracker multi-line objective text now get it wrapped instead of mangled.

### Fixed — reward overflow

- `mcaquests:loot_table` rolls now go through the same pending-reward ledger as other item rewards
  when the inventory is full, instead of dropping the excess on the ground at the player's feet where
  it could be lost or picked up by someone else. Enchanted stacks from the new `enchantments`/
  `mcaquests:item_pool` rewards use that same ledger. Either way, a retained reward is delivered on a
  later tick once space frees up.
- Reward preview icons now clamp their displayed count to `64`, because the network packet that carries
  a `QuestCard` writes an item count as a single byte and a preview above `127` would wrap on the wire.
  The reward's text line still shows the true amount, and `grant` still pays the full count, split into
  proper stacks.

### Changed — bundled quests (datapack-visible)

With the default `minEscortDistanceFromVillage` of 500, every bundled `escort_entity` quest and
situation is now offered only by a villager already far from any village:
`mcaquests:relations_escort_me_home`, `mcaquests:relations_escort_to_market`,
`mcaquests:relations_lead_me_home`, `mcaquests:long_way_home`,
`mcaquests:relations_reunite_with_spouse`, `mcaquests:relations_see_my_child_home`,
`mcaquests:relations_stranded_at_dusk`, `mcaquests:relations_long_road_back`,
`mcaquests:relations_walk_me_to_bed`, `mcaquests:cartographer_guide_the_surveyor`,
`mcaquests:cleric_night_pilgrimage`,
`mcaquests:townstead_the_elders_old_route`, the chain stages
`mcaquests:aging_parent_3_last_walk`, `mcaquests:courting_2_walk_together`,
`mcaquests:lost_child_2_deeper` and `mcaquests:road_caravan_through`, the situations
`mcaquests:caravan_stranded_at_night` and
`mcaquests:townstead_retirement_feast`, and (with MCA Capitals installed)
`mcaquests:compat/capitals/royal_escort`.

22 built-in quests gained a themed item reward, following the tier policy above:

- **Enchanted (hard, `once` or long cooldown)**: `mcaquests:archer_marksman` (crossbow with Quick Charge I),
  `mcaquests:mercenary_bounty` (shield with Unbreaking I), `mcaquests:weaponsmith_bone_collector`
  (iron sword with Sharpness I, or iron axe, pool), and the chain stages
  `mcaquests:guard_safety_3_militia` (iron chestplate with Protection I) and
  `mcaquests:road_raise_the_waystation` (iron pickaxe with Efficiency I, or iron shovel with
  Unbreaking I, pool).
- **Hard, unenchanted**: `mcaquests:adventurer_relic_hunt` (torches, iron ingots or golden carrot,
  pool), `mcaquests:cartographer_edge_of_the_world` (map, compass or spyglass, pool),
  `mcaquests:cleric_brave_the_nether` (glowstone, ender pearls or golden apple, pool),
  `mcaquests:guard_night_watch` (shield or cooked beef, pool), and the chain stages
  `mcaquests:courting_4_the_proposal` (golden apple) and `mcaquests:lost_child_3_homecoming`
  (lanterns or torches, pool).
- **Medium**: `mcaquests:armorer_forge_ahead` (shield or iron leggings, pool),
  `mcaquests:farmer_root_cellar` (iron hoe or bread, pool), `mcaquests:fisherman_salmon_run`
  (fishing rod or cooked salmon, pool), `mcaquests:leatherworker_the_tannery` (leather chestplate or
  leather, pool), `mcaquests:librarian_well_read` (bookshelves or lanterns, pool),
  `mcaquests:mason_rebuild_the_wall` (stone bricks or terracotta, pool), `mcaquests:toolsmith_a_proper_kit`
  (iron pickaxe or shovel, pool), `mcaquests:unemployed_lend_a_blade` (torches or iron ingots, pool).
- **Easy**: `mcaquests:butcher_smoked_supply` (cooked porkchop), `mcaquests:fletcher_a_fine_bow`
  (arrows), `mcaquests:shepherd_warm_blankets` (shears or wool, pool).

### Compatibility

- No network protocol bump: `QuestNetwork.PROTOCOL_VERSION` stays `"15"`.
- No new mixin, and no new persisted save data — `VillageProximity`'s cache is in-memory only and
  clears on world unload, server stop, and `/reload`.
- The API jar's export list is unchanged by the item reward and tracker work in this release.
- `PendingItemRewards`' saved NBT gains a reserved `stacks` key (for enchanted and loot-table
  rewards that overflowed a full inventory); older builds ignore an unrecognized key, and a save
  written before this change loads unchanged.
- `LootTableReward` deliberately keeps rolling against the `advancement_reward` loot parameter set —
  unchanged by moving its delivery onto the pending-reward ledger.
- `Palette.Hud.FILL_SHADED` was removed. It was a client-internal constant, not part of the `api`
  package, so this is not an add-on-facing break.

## [1.6.3] - 2026-09-07

A hand-in, escort, guidance and objective-crediting bugfix pass: several objectives and turn-in
fallbacks credited earlier or more permissively than their own documentation promised, and a banked
reward that failed to deliver could be lost outright. No new content.

### Fixed — Rewards

- `deliverPending` now drains the owed-reward queue on every pass instead of returning immediately
  when `enableVillageProjects` is off; banked FTB-claim rewards (reputation, hearts, titles) are paid
  even while projects are disabled, and phase rewards are re-added to the queue unchanged.
- Reward delivery now reports an outcome instead of a boolean. A pre-flight failure (a phase/reward
  index a datapack edit removed, an ambiguous or unavailable project instance, a missing anchor
  dimension) is retried for up to three delivery passes; a grant whose own callback threw is held at
  once, because it may already have paid part of itself, and is never retried automatically. A banked
  reward with no village or villager in range yet is retried indefinitely, as before, and is never
  counted as a failed attempt.
- A held reward stays visible and recoverable through two new operator commands:
  `/mcaquests project pending <player>` lists what a player is still owed, including anything held;
  `/mcaquests project pending <player> retry` clears the attempt counts and runs an immediate delivery
  pass if the player is online, or queues it for next login otherwise.
- A player is told when a reward has newly been held for an admin, rather than only ever seeing the
  reward that succeeded.

### Fixed — Hand-in and guidance

- `allowTurnInToSameProfessionIfOriginalMissing`'s same-profession fallback now applies only when the
  original giver is not present. A giver standing right there always takes their own quest back,
  flag or no flag — reading the config flag alone used to be enough to redirect the hand-in even with
  the giver in the room.
- An unloaded giver cannot be told apart from a dead one (no last-known position is recorded for a
  quest giver), so an unloaded giver still counts as absent and still permits the fallback.
- Guidance for an `any_villager` hand-in now focuses the nearest eligible loaded villager within 48
  blocks instead of pointing at nobody once the quest is otherwise complete.
- A ready quest whose giver is in no loaded chunk now shows a "not nearby" line in both the HUD and
  the quest log, instead of leaving the destination row blank.

### Fixed — Escort quests

- A locked escortee that is not currently loaded now resolves to nobody instead of falling back to the
  unbound villager selector, which could hand cleanup a completely different villager to release,
  un-lead and take out of follow while the real escortee stayed frozen exactly as the quest had left
  them.
- Abandoning a quest now releases every escort hold the player owns, even when the quest's own
  definition has since been removed by a datapack reload. A hold on a villager that cannot be reached
  right now is queued and released the moment that villager next joins a level.
- `EscortHoldRegistry` documents its own limits: holds are session-only and unpersisted, so a server
  restart while a villager is held leaves it frozen; and a release always clears `noAi`/`invulnerable`
  to false rather than restoring whatever values another mod had set beforehand.

### Fixed — Guidance

- A source hint naming another dimension, with no portal found in the player's current world, no
  longer falls through to search the anchor, block, structure and biome in the *wrong* world for a
  substitute. It now answers with a text-only instruction naming the destination's dimension.
- An `escort_entity` destination now records the dimension it was resolved in, and arrival requires
  the escortee to actually be in that dimension — not merely standing on the same three coordinates in
  whichever level happens to be evaluating the objective. A destination in another dimension than the
  player's own shows the same cross-dimension instruction as a source hint, rather than a marker
  pointing through the world.
- A text-only cross-dimension instruction has no position, so the quest log hides its
  copy-coordinates and pin buttons for it, and no automatic map waypoint is created for it on
  JourneyMap, Xaero, or Map Atlases.

### Fixed — Objectives

- `heal_entity` now rejects a target at full health outright, whatever `below_health_fraction` is set
  to; an unreadable health fraction also stops crediting instead of defaulting to "credit it."
- `use_item`'s `require_success` now credits both a bow and a crossbow through a new arrow-loose
  handler, since neither weapon's use ever fires `Finish`: a drawn bow ends on `Stop` when released,
  and a crossbow declares `useOnRelease`, so its loading ends on `Stop` and the shot itself happens
  outside any use. A bow is credited once there is ammunition and the draw reached vanilla's own
  firing threshold; a crossbow, already charged, is credited on ammunition alone. Before this fix
  `require_success` on a crossbow could never credit at all.
- `sleep_or_rest`'s `require_morning` now actually decides which event credits the objective: `true`
  credits when the night is skipped for everyone, `false` credits when the player gets up after
  sleeping long enough, and a bounce-out (disconnect, dimension change, a bed made unusable underneath
  the player) never credits either way.
- Guidance to "your bed" now only calls it a bed when a loaded, unforced bed block is actually there;
  otherwise it gives a plain "sleep in a bed" instruction instead of pointing at a mined-out bed, a
  respawn anchor, or a forced `/spawnpoint` location.
- `find_missing_relative` now credits a relative it materializes only once the player is later found
  near them, not the instant they are spawned — the same discovery rule a relative who was already in
  the world has always been held to.

### Fixed — Quest marker

- The world marker's arrival fade now folds in vertical separation past a three-block tolerance, so a
  target on another floor — straight up or down from the player — no longer fades out as "arrived."
  The far fade, the label, and the displayed distance are unchanged and stay horizontal.

### Fixed — Server stability

- The per-player/per-instance project contribution throttle cache now prunes expired and future-dated
  entries once it grows past a threshold, and is cleared entirely when the server stops, so a
  single-player client no longer carries one world's game-time baselines into the next. The server
  stop handler also releases every held escort, since the entities they name are about to stop
  existing.

### Changed — Datapack semantics

- `heal_entity`: a villager at full health is never a valid tending target, whatever
  `below_health_fraction` is set to. The previous default of `1.0` credited healing a villager who was
  never hurt, since "at or below full health" is every villager.
- `use_item` `require_success` on a bow or a crossbow now credits the shot when it is actually fired,
  not on a `Finish` event neither weapon ever fires. A bow needs ammunition and a draw that reached
  vanilla's own firing threshold; a crossbow, already charged, needs only ammunition. Before this
  release `require_success` on a crossbow could never credit.
- `sleep_or_rest`'s `require_morning: false` previously behaved exactly like `true` (any night passing
  credited it regardless); it now credits on waking after sleeping long enough, and never on a
  forced bounce-out.
- `find_missing_relative`: discovering a relative this objective spawned now requires the player to be
  within `discover_radius` of them, exactly as for a relative who was already in the world — it is no
  longer credited automatically at the moment of spawning.
- A new load-time validator warning fires when `spawn_distance` exceeds `discover_radius`, since only
  comparing the two reveals that the player must walk toward the relative before the objective can
  complete.
- `turn_in` mode `original_giver`: the `allowTurnInToSameProfessionIfOriginalMissing` fallback is now
  rejected while the original giver is present, even with the config flag enabled; only an absent
  (dead, or unloaded) giver permits a same-profession stand-in.

### Changed — Save data

- An escort destination now saves a `destDim` dimension key alongside its coordinates. A destination
  frozen in a world saved before this release has none; it is backfilled once, on first read, with the
  dimension the objective happens to be evaluated in, and the key is written back so later reads are
  stable. An older jar reading a save from this release ignores the new key and is otherwise
  unaffected.
- `PendingReward` gained an `attempts` count, written to NBT only when greater than zero, so an
  untouched or never-retried entry stays byte-identical to earlier save shapes and an older jar
  reading a save from this release is unaffected.

Both are additive and read-compatible in both directions between saves from this release and from
before it.

### Compatibility

- **Network protocol bumped 14 → 15.** `GuidanceKind` gained a new `INSTRUCTION` entry, and its
  ordinal travels on the wire inside `GuidanceTarget`; an older client would decode the new entry as
  `LOCATION` and draw a marker at a meaningless position in the wrong world. Client and server must be
  on the same protocol.
- `ProjectRewardDistributor.grantPending` (public) now returns a `DeliveryOutcome` enum instead of
  `void`.
- `McaCompat.holdVillagerInPlace` gained a second overload taking an escort owner's UUID; the original
  single-argument overload is preserved and behaves as before.
- `PendingReward` gained an `attempts` component; its existing five-argument and seven-argument public
  constructors are both preserved and default `attempts` to `0`.
- New public members backing the two `pending` commands: `ProjectSavedData.pendingOf(UUID)`,
  `ProjectManager.isHeld(PendingReward)`, `ProjectManager.resetPendingAttempts(MinecraftServer, UUID)`,
  and `ProjectManager.clearSessionState()`. All are additive.
- `UseItemObjective.loosedArrow` (public) now takes the released `ItemStack` as its first argument, to
  tell a crossbow from a bow.
- Nothing under `api/` changed in this release.
- New translation keys, in both `en_us.json` and `pt_br.json`: `mcaquests.guidance.giver.unloaded`,
  `mcaquests.guidance.turnin.any_villager`, `mcaquests.reward.pending.held`,
  `mcaquests.command.project.pending.none`, `mcaquests.command.project.pending.header`,
  `mcaquests.command.project.pending.phase`, `mcaquests.command.project.pending.banked`,
  `mcaquests.command.project.pending.held`, `mcaquests.command.project.pending.retried`,
  `mcaquests.command.project.pending.retry_queued`, `mcaquests.guidance.dimension.no_route`,
  `mcaquests.guidance.dimension.no_route.nether`, `mcaquests.guidance.dimension.no_route.the_end`,
  `mcaquests.guidance.bed.unknown`.
- See `CONFIG.md` for `allowTurnInToSameProfessionIfOriginalMissing`'s updated documentation, and
  `DATAPACK.md`'s project config table for `enableVillageProjects`'s.

## [1.6.2] - 2026-09-07

Stabilization and compatibility refinement for the Forge 1.20.1 and NeoForge 1.21.1 releases.

### Fixed — Stabilization and refinement

- Aligned guidance readiness with aggregate payment and hand-in eligibility; protected search
  queue completion callbacks that clear or repopulate work during reload.
- Bounded large item/currency payouts and saved the exact remainder for later inventory delivery,
  including logout, death/respawn and missing-item recovery. Clamped reward arithmetic and respected
  the project command-reward opt-in and configured hearts ceiling.
- Made nested text, dialogue, trigger and reward fields reject malformed present values; unknown
  concrete item/block registry IDs no longer turn into air.
- Restricted Forge packets to their intended direction and bounded collection decoding and client
  request processing. Valid large quest collections retain their existing wire format and protocol.
- Made built-in item handovers reserve all source items and destination capacity before committing,
  retain stack metadata, support tag-selected payloads, and avoid partial consumption on failure.
- Restored target-loss failure rules and preserved them on situation offers. Canceled gameplay
  events no longer count as successful actions or premature quest failures.
- Enforced project offer limits, sponsor selection, unlock conditions and contribution limits on
  the server. Implemented documented project deadlines, weather and sponsor-loss failures, retry
  rules, paused timing, failure outcomes and localized notifications.
- Bound offline project rewards to the original instance and frozen payout. Missing definitions,
  malformed records and unknown future entries are retained for recovery; one broken entry cannot
  discard the rest of a player's rewards. Clone/save copies no longer alias mutable quest state.
- Prevented overflow in progress, offer weights, template ranges and scaling, and pending hearts.
- Rejected partial datapack definitions and malformed optional rules instead of silently removing
  objectives or gates. Omitted fields keep their defaults. Quarantine diagnostics retain declared
  ids even when they differ from filenames; failed strict reloads retain the previous catalogue.
- Corrected negated composite validation and made long dependency-chain validation stack-safe.
- Tightened MCA radius checks, spouse selection and cross-dimension relative recovery to prevent
  duplicate villagers. Hardened optional integration initialization, bounty deduplication, cached
  Townstead data and failed minimap cleanup/retries.
- Gave newly inserted compatibility packs low default priority so owner datapacks can override them.
  Explicit pack ordering already saved in a world remains authoritative.
- Fixed wrapped journal rows, small scrollbar geometry, stale quest-log coordinate actions, delayed
  menu replies, repeated menu scroll resets and quest keybinds outside gameplay.
- Strengthened the Forge artifact verifier to inspect actual Minecraft member references and prove
  it rejects dev-mapped output. Corrected Minecraft/Forge dependency ranges, build prerequisites,
  compatibility documentation and current feature descriptions. Added regression and resource
  integrity coverage; see `docs/audit/STABILIZATION.md` for results and runtime checks.

### Added — Sample datapacks

- Added a top-level `datapack_samples/` folder: ten complete, installable sample datapacks plus an
  index `README.md`. Together they exercise quests, quest chains, templates, failure and deadlines,
  village projects, situations, voice pools, reputation ladders, titles, MCA: Reputation incidents,
  and optional-mod gating for Townstead, Ice & Fire, Bountiful, FTB Quests and MCA Capitals.
  `09_trim_and_retune` demonstrates disabling and overriding the mod's own bundled content by
  shadowing its resource paths.
- Added `SampleDatapacksParseTest`, which parses each sample quest, project, situation, reputation
  ladder, title and voice pool through the real codecs. Objectives, conditions and rewards are also
  parsed individually, since an optional codec can otherwise empty a list silently without failing
  the enclosing definition. It then runs the same reload-time validators a live reload runs —
  chain, template, failure, objective, target-gate, age-eligibility and project — giving the
  samples the same treatment `BuiltinPackParsesTest` and `BuiltinPackValidatesTest` already give
  the bundled pack.
- The samples are documentation and example content only: they ship in the repository, not in the
  built jar, and change no runtime behaviour.

### Added — Map Atlases integration

- Added **Map Atlases** as a third automatic map-waypoint backend (`compat/mapatlases/`), alongside
  JourneyMap and Xaero's Minimap — see **[MAPATLASES.md](MAPATLASES.md)**. Quest destinations are
  drawn as temporary overlays on the atlas fullscreen, its native minimap, and a held atlas's own
  map, through the existing guidance lifecycle and backend reconciler; nothing is written into a map
  item, vanilla map data or a persistent waypoint file. A "Quest destinations" button injected into
  the atlas screen lists every currently eligible target and can focus the followed quest; clicking a
  drawn marker opens the same contextual action menu as the quest log's own map button.
- Added explicit **Show in atlas** and **Save pin** actions per destination and per installed backend
  (JourneyMap, Xaero, Map Atlases), replacing the single click that used to fan out to every backend
  sharing the same durability — see "Changed" below.
- Added 14 new client config keys under `[client]`: `mapAtlasesWaypoints`, `mapAtlasesWorldMap`,
  `mapAtlasesMinimap`, `mapAtlasesInHand`, `mapAtlasesPrimaryEdgeArrow`, `mapAtlasesNavigation`,
  `mapAtlasesPins`, `mapAtlasesCoverage`, `mapAtlasesSlicePolicy`, `mapAtlasesSliceTolerance`,
  `mapAtlasesMarkerScale`, `mapAtlasesLabels`, `mapAtlasesWorldMapBudget`, `mapAtlasesMinimapBudget`.
  See **[CONFIG.md](CONFIG.md#map-atlases)**.
- Added a dedicated, optional, client-only mixin configuration, `mcaquests.mapatlases.mixins.json`
  (`required: false`, `injectors.defaultRequire: 0`, gated by the new `MapAtlasesMixinPlugin`), with
  two mixins: `AtlasDisplayMixin` on Map Atlases' shared fullscreen/minimap renderer
  (`pepjebs.mapatlases.client.AbstractAtlasWidget`) and `AtlasInHandMixin` on its held-item renderer
  (`pepjebs.mapatlases.client.AtlasInHandRenderer`). The plugin verifies an exact, version-pinned
  Forge `1.20-6.0.20` bytecode shape before applying either one, and both only inject additional
  drawing — neither cancels nor overwrites a return value — so they can coexist with any other mod
  hooking the same two Map Atlases methods.
- Added an optional, client-side `map_atlases` dependency entry to `mods.toml`
  (`mandatory=false`, `versionRange="*"`, `side="CLIENT"`). Map Atlases is never required and never
  bundled; like the existing Xaero binding, MCA: Quests resolves its classes reflectively at runtime
  and adds no compile-time dependency on it or on its optional Moonlight dependency.
- Added Gradle support in `build.gradle`: `mapAtlasesProbeTest` replays the exact render and
  native-action contract against real `-PmapAtlasesJar=`/`-PmoonlightJar=` release jars (wired into
  `check` only behind `-PrequireMapAtlasesJars=true`); `-PenableMapAtlasesInDev=true` (with the same
  two jar properties) adds them as `runtimeOnly` for dev runs, mirroring `enableFtbqInDev` and
  `enableCapitalsInDev`; and `-PatlasRuntimeFixture=true` applies `tools/atlas-runtime-test/forge.gradle`,
  a disposable test-mod source set for manual runtime verification, separate from every published
  artifact.
- Added `NoMapAtlasesStaticLinkTest` (Map Atlases and Moonlight types stay confined to
  `compat/mapatlases/` and `mixin/mapatlases/`), `AtlasBackendTest`, `AtlasProjectionTest`,
  `MapAtlasesJarProbeTest`, and `MapPinRoutingTest` covering the new multi-destination pin routing.
- Added 56 translation keys under `mcaquests.atlas.*` to both `en_us.json` and `pt_br.json`, covering
  the new actions, unavailability reasons, status lines and marker kinds.
- Added `assets/mcaquests/textures/gui/atlas_ink.png`, the texture the held-atlas overlay renders its
  markers with.
- No network protocol change; `QuestNetwork.PROTOCOL_VERSION` unchanged.

### Changed — Quest log and map-pin routing

- Replaced the quest log's single pin button — which used to fan one click out to every backend
  sharing the same pin durability (persistent or session) — with a contextual action screen
  (`MapActionScreen`) that lists each eligible *backend* separately and reports each outcome on its
  own; when there is exactly one eligible backend and none of the installed backends support
  navigation, saving still commits in one click, as before. The old `mcaquests.tooltip.add_waypoint` /
  `add_session_waypoint` and `mcaquests.message.waypoint_added` / `session_waypoint_added` /
  `waypoint_failed` translation keys are no longer used by this flow, which now uses
  `mcaquests.atlas.save` / `save_session` / `saved` / `saved_session` / `save_failed` instead; see
  "Removed" below.
- The quest log's side "add to map" button now appears whenever any installed backend is usable at
  all, or supports explicit navigation — including a backend that is usable but offers neither pin
  support nor navigation — not only when one supports a persistent or session pin.
- `QuestWaypointSync` now attaches a `WaypointPresentation` (approximate/last-known flags, arrival
  radius, primary/followed flag, a reliable-height flag, the quest's title and its ready-to-turn-in
  state) to every waypoint it builds, sourced from `GuidanceTarget` and the client's own quest data.
- `ClientQuestData.update` now also sets `MapSyncDirtyFlag`, so a quest-log sync (title, ready-to-
  turn-in state) reconciles map waypoints on the next tick instead of waiting for the next guidance
  packet or setting change.

### Removed

- The `mcaquests.tooltip.add_waypoint`, `mcaquests.tooltip.add_session_waypoint`,
  `mcaquests.message.waypoint_added`, `mcaquests.message.session_waypoint_added` and
  `mcaquests.message.waypoint_failed` translation keys, from both `en_us.json` and `pt_br.json`. They
  belonged to the old quest-log pin flow that `MapActionScreen` replaced (see "Changed" above) and are
  no longer referenced anywhere.

### Changed — Map waypoint model (source-compatible)

- `WaypointSpec` gained a `presentation` component (`WaypointPresentation`). The previous six-argument
  constructor is preserved and defaults the new component to `WaypointPresentation.DEFAULT`, so
  existing callers compile and behave unchanged.
- `MapWaypointBackend` gained six new `default` methods (`pinAvailability`, `supportsNavigation`,
  `navigationAvailability`, `navigate`, `clientTick`, `details`) supporting the new contextual-action
  and diagnostics flow. Existing backend implementations do not need to override any of them.

## [1.6.1] - 2026-09-06

### Fixed — MCA Capitals integration

- Capitals capabilities required by quest conditions, role targets and rewards now gate offers and
  pause accepted quests, including ordinary objectives in quests with title-only dependencies. Missing
  court packs and their situation offers are correctly identified as waiting on MCA Capitals.
- Accepted court situations preserve their shared deadline through missing capabilities or removed
  content, including save/reload and players returning after a pause. Disabling built-in content hides
  new court offers and situations without disabling custom datapacks.
- Failed reflection calls disable their dependent capabilities until a successful re-probe. Missing
  save hooks disable record mutations while leaving registry reads available; unsuccessful persistence
  is no longer reported as a successful bridge mutation. Installed but unloadable Capitals classes
  report partial compatibility with diagnostics.
- Negative capital conditions fail closed when their data cannot be read. `capital_relation` now
  honors its documented `present` field. Invalid feminine titles, villager reward targets and succession
  filters are rejected instead of silently ignored.
- Quest and situation offer codecs reject malformed objective, reward and condition fields instead of
  replacing them with empty defaults. Missing optional fields retain their existing defaults.
- Villager title rewards retain the original giver and capital through unloaded entities and substitute
  turn-ins. Role targets, including trades, bind deterministically and retain the same UUID through
  unloading, save/reload and succession. Court membership targets include household and former members
  recognized by membership conditions.
- Chronicle rewards use bundled English text on dedicated servers instead of writing translation keys.
  Custom packs can provide optional `fallback` text with player and capital name placeholders.
- Succession polling preserves the last successful snapshot through read failures and recognizes
  distinct deceased sovereigns between polls. Saved baselines tolerate legacy and malformed entries;
  diplomatic state casing cannot replay war signals.
- Corrected the Capitals guide and datapack reference, and marked the original integration spec as a
  historical proposal. The envoy targets the giver's ambassador; coronation gifts check an occupied
  throne rather than a coronation event. Existing constructor signatures remain available; no network
  packet changes or required save migration.

### Fixed — Structure guidance stalls

- Structure markers, including fortress guidance after entering the Nether and stronghold portal
  routes, now use a bounded search queue and asynchronous chunk requests instead of running vanilla
  `/locate` inside a quest update. World-state reads and saved quest progress remain on the server
  thread. Pending searches do not count as failed attempts or delay quest progress updates.
- Nearby quests and players share structure searches. Only one chunk request is outstanding across
  the server, with a temporary ticket for structure-start data released when the request completes.
  Queue entries expire when no longer polled and are cleared on reload, unload, and shutdown.
- Added `behavior.guidanceStructureSearchRadius` (default 8 placement regions, range 0–100) to bound
  exploration. Markers identify verified nearby structures; they need not match `/locate`'s exact
  nearest result. Biome searches still use the existing synchronous per-pass budget.

## [1.6.0] - 2026-09-05

A second major optional-mod integration, with **MCA Capitals** — making quests that depend on court politics. Sovereigns, courts, noble titles, diplomatic relations and succession conflicts now play a role in what a player is offered and what they can achieve. The integration follows the binding pattern introduced in 1.5.4 and runs a poller to watch for throne changes and wars, raising situations when they occur. Twenty malformed built-in objectives across sixteen files (fifteen quests, one situation) that silently decoded to nothing are fixed and a new test guards against their return — ten flat `defend_location` threats among them. No network protocol change; `QuestNetwork.PROTOCOL_VERSION` unchanged at `14`.

### Added — MCA Capitals integration

MCA: Quests detects **MCA Capitals** 1.3.5+ at runtime and exposes nine capabilities (registry, roles, player titles, title grants, allegiance, diplomacy, interregnum, chronicle, and villager titles), exactly like Ice & Fire and Bountiful in 1.5.4. A `compat/capitals/` bridge reaches capitals through reflection, never by static import. Config keys (true by default):
- `compat.capitals.enabled` — turn off the integration entirely
- `compat.capitals.enableBuiltinContent` — load the built-in quest pack (`capitals_court`, eight quests and two situations)
- `compat.capitals.pollIntervalTicks` (default 200, range 20–6000) — how often the situation poller samples throne and diplomatic state (the ceiling on how long an interregnum or war can go unnoticed before a situation fires)

Status and probe diagnostics via `/mcaquests compat capitals status` and `probe`.

### Added — Conditions

Five new condition types gate quests on capital state:
- `mcaquests:capital_present` — the giver's village has an active capital (or the player's nearest village, with `subject=player_village`)
- `mcaquests:capital_role` — the giver or player holds a specific office (sovereign, hand, knight, etc.) in a capital
- `mcaquests:capital_allegiance` — the player has declared allegiance to the giver's capital (or any capital, with `match=any`)
- `mcaquests:capital_relation` — a diplomatic relation between capitals matches a state (`peace`, `war`, `alliance`, etc.)
- `mcaquests:capital_interregnum` — the giver's capital's throne is currently vacant

### Added — Villager targeting

`VillagerTarget` gained a `capital_role` mode: `{ "mode": "capital_role", "role": "sovereign" }` names the villager holding a specific court office in the giver's capital, bound at accept like `family` targets. Invalid role names fail validation at load. A player-held throne never resolves (the player is not a quest target), so a quest for that office is unofferable.

**For add-ons:** `VillagerTarget.Mode` gained a `CAPITAL_ROLE` constant. Old code building targets with the original four-argument (mode, profession, relation, uuid) and five-argument (adding require) constructors still compiles; they delegate to the new six-argument canonical form that adds role. Code with an exhaustive `switch` over `Mode` needs a new case.

### Added — Rewards

Three new reward types work with Capitals:
- `mcaquests:capital_title` — grant the player a noble title (knight, lord, duke, archduke) in the giver's capital; gendered by player gender
- `mcaquests:capital_chronicle` — write a line to the capital's chronicle (with or without the herald announcing it)
- `mcaquests:capital_villager_title` — raise a villager to knight, lord, or duke in the giver's capital

### Added — Situations

Two new signal types (appended to `SituationSignalType`; never insert):
- `CAPITAL_INTERREGNUM` — fires when a capital's throne becomes vacant
- `CAPITAL_WAR` — fires when a capital declares war on another

Two new triggers gate situation offers on these:
- `mcaquests:capital_interregnum` with optional `sovereign` filter (`any`/`villager`/`player`) — which kind held the throne that is now empty
- `mcaquests:capital_war` — fires once per pair of capitals per cycle

A new poller samples throne and diplomatic state at `pollIntervalTicks` intervals and raises signals into a persisted `mcaquests_capitals_signals` saved data store.

### Added — Content

The `capitals_court` pack ships eight quests (royal escort, petitions, accolade, heir guard, coronation gift, herald's request, alliance envoy, lord's due) and two situations (empty throne, drums of war). Offered only when Capitals is installed and `enableBuiltinContent` is true.

### Added — Translations

New keys for all five conditions, three rewards, the `capital_role` villager target mode (with all villager role names), the nine capabilities, status command output, the eight quests (titles and dialogue), and two situations (titles and dialogue). English and Brazilian Portuguese, locale parity enforced by `LocaleParityTest`.

### Fixed

Twenty built-in objectives across sixteen files (fifteen quests and one situation) were written with malformed JSON shapes that `QuestDefinition`'s `optionalFieldOf` codec could not parse. Decoding errors inside the objective list were silently converted to the empty default with no logged warning; a quest malformed this way still loaded and was offered, but had nothing for a player to do and turned in instantly. Four distinct shapes were corrected:

- **`defend_location` threat field written flat** (ten objectives across seven files): `entity`/`tag` at the objective level instead of nested under `"threat"`. Quests: `mcaquests:bell_watch_before_dawn` (2), `mcaquests:bell_when_the_horns_answer` (1), `mcaquests:road_clear_the_cut` (2), `mcaquests:townstead_commission_bells_for_old_names` (2), `mcaquests:townstead_commission_watch_at_the_gate` (1), `mcaquests:townstead_lanterns_for_the_departed` (1), and situation `mcaquests:monster_in_the_cellar` (1).
- **`breed_animals` / `tame_animal` entity as bare string** (four objectives): `animal` field written as a bare entity id instead of `{ "entity": "..." }`. Quests: `mcaquests:honey_for_the_healer` (breed_animals, bee), `mcaquests:horse_for_the_courier` (tame_animal, horse), `mcaquests:townstead_commission_breadth_of_the_fields` (breed_animals, sheep), `mcaquests:townstead_pasture_lambing_day` (breed_animals, sheep).
- **`townstead_change` missing operator and value** (four objectives): omitted required `operator` and `value` fields. Fixed by adding inert defaults `"operator": "gte", "value": 0`; the quest intent (`direction`, `amount`, `minimum_final`) is unchanged. Quests: `mcaquests:townstead_breakfast_before_bells`, `mcaquests:townstead_heat_over_the_fields`, `mcaquests:townstead_rest_after_the_alarm`, `mcaquests:townstead_day_off_means_day_off`.
- **`townstead_state` invalid operator name** (two objectives): used operator `neq` instead of `ne`. Quests: `mcaquests:townstead_day_off_means_day_off`, `mcaquests:townstead_character_choose_our_name`.

A datapack author who copied any of these shapes from the built-in files must nest or rename them the same way. A new loader test, `declaredObjectivesSurviveParsing`, decodes every objective of every built-in quest, situation offer, and conditional compat pack individually and fails if any silently disappears.

### Compatibility

- **Network protocol:** No change; `QuestNetwork.PROTOCOL_VERSION` stays `"14"`. Clients and servers must match, but need not match an existing 1.5.4 installation (version skew from 1.5.4 is not a blocker). Capital state and title grants are rendered in components sent by the server.
- **MCA Capitals requirement:** MCA: Quests declares `mcacapitals` as an optional dependency with version range `[1.3.5,)`. MCA Capitals' own mods.toml requires MCA Reborn 7.7.1-alpha.2+, so a world that installs Capitals must be on that MCA Reborn version.
- **`VillagerTarget` public API:** The original four-argument and five-argument constructors are preserved for add-on source compatibility. Calling code is unaffected. Datapack JSON gains an optional `role` field on villager targets.

### Build

- New `capitalsProbeTest` task: verify the binding manifest against a supplied Capitals jar (`./gradlew capitalsProbeTest -PcapitalsJar=<path>`).
- New `-PenableCapitalsInDev=true` flag: run the dev environment with Capitals installed (`./gradlew runClient -PmcaDevVersion=7.7.1-alpha.2+1.20.1 -PenableCapitalsInDev=true`).

---

## [1.5.4] - 2026-09-05

A compatibility framework for third-party mod integrations — **Ice & Fire** (original and Community Edition) and **Bountiful** — each with conditional built-in content, new objective and condition types to bind them, and a registry-probed capability system so quests suspend rather than fail when optional content is missing. The marker gains frame-rate-independent direction smoothing, behind-camera bearing in a screen-edge indicator, an occluded mode with rate-limited sampling, and `/mcaquestsclient debug marker`. Quest suspensions show why ("quest paused: missing Bountiful"), and an unregistered entity type in a target no longer fails to load. No network protocol change; `QuestNetwork.PROTOCOL_VERSION` unchanged.

### Added — compatibility framework

A new `compat/CompatProvider` system and `compat/CompatRegistry` let the mod detect and probe optional mods at startup and again at reload. Each mod has a `CompatProvider` that can be `absent`, `partial` (some features work), or `full` (all expected capabilities present). Probes run on `AddReloadListenerEvent` and `ServerAboutToStartEvent`, and dispatch to `CompatLifecycleEvents`. Conditional embedded datapacks are mounted via `AddPackFindersEvent` from resources under `src/main/resources/compatpacks/`, gated by `compat/pack/ConditionalCompatPack.isEnabled(registry)` evaluated by `compat/pack/CompatPackFinder.java` inside the event handler.

### Added — Ice & Fire: Community Edition

MCA: Quests detects which build of Ice & Fire is installed (original or Community Edition, they share mod id `iceandfire`) by probing the class path. The original has Myrmex hives; Community Edition dropped them for Seekers and netherite armors. A `compat/iceandfire/` bridge detects flavor by class presence and resolves registry capabilities (dragons, hippogryphes, Myrmex — the latter absent in Community Edition). Config keys (true by default):
- `compat.iceandfire.enabled` — turn off Ice & Fire integration entirely
- `compat.iceandfire.enableBuiltinContent` — load the built-in quest pack (`iafce_quests`, eight quests)

A Myrmex-dependent quest objective is gated by a registry capability so a World using the mod can freely upgrade to Community Edition and back, the affected quests suspending through the absence. Godly Dragon Seeker titles are never required. Diagnostics and status available via `/mcaquests compat iceandfire status`.

### Added — Bountiful

A `compat/bountiful/` bridge reaches Bountiful through reflection, selecting one of three modes:
- `AUTO` (default): hook the completion callback and observe cash-ins, or degrade if the method is unavailable or reshaped
- `DATA_ONLY`: mount bounty pools and read rarity; bounty-completion objectives disabled
- `OFF`: as if Bountiful were not installed

Config keys (true by default):
- `compat.bountiful.mode` — `AUTO`, `DATA_ONLY`, or `OFF`
- `compat.bountiful.enableBuiltinContent` — load the built-in quest pack (`bountiful_core`, three quests)
- `compat.bountiful.enableIceAndFirePools` — extend built-in pools with `bountiful_iafce` (two bounty pools and one decree, with placeholder `unitWorth` balance values)

The second common (non-client) mixin, `mcaquests.compat.mixins.json`, holds `mixin/compat/BountyDataCashInMixin.java` targeting `io.ejekta.bountiful.bounty.BountyData.tryCashIn` — observes the return value only, never cancels or mutates, and is `required: false` with plugin-gating via `compat/bountiful/BountifulMixinPlugin`. It can only interact with other mods that also inject into `tryCashIn`. Diagnostics via `/mcaquests compat bountiful status`.

### Added — objectives and conditions

Three new objective types:
- `mcaquests:use_item` — use a held item; gated internally so it works without Bountiful but can represent actions Bountiful defines
- `mcaquests:interact_block` — right-click a block; likewise gated internally
- `mcaquests:bountiful_bounties` — cash in Bountiful bounties with rarity filtering; evaluates to unavailable if Bountiful is absent

One new condition type:
- `mcaquests:compat_capability` — gate a quest on a registry capability being present, with optional negation; allows a pack to require a certain Myrmex or board implementation without naming the mod

New Forge event handlers in `QuestProgressEvents`: `RightClickItem`, `LivingEntityUseItemEvent.Finish`, and `RightClickBlock` (LOWEST priority, never cancelling). A new public static method `creditObjectives` lets add-ons credit progress toward objectives.

### Added — MCA: Reputation

- **`mcareputation:villager_opinion` condition:** queries what an individual giver personally makes of the player, as opposed to their village's public standing, with optional filtering by tier and knowledge basis (involved, witnessed, hearsay, or none).

### Changed — quests

- **Unknown entity targets no longer fail to load.** A quest targeting an entity from an uninstalled mod now keeps the target id as unresolved, loads successfully, keeps its progress intact, and shows "objective unavailable" for that step. The quest suspends cleanly and resumes when the mod is installed again. A round-trip through the codec on such a world symmetrically encodes the id back, so datapack edits do not lose data.
- **Quests with missing optional content quarantine and suspend.** A quest that names a provider (Ice & Fire, Bountiful) not currently installed is quarantined; the definition loads with placeholder entities/blocks, and the quest suspends with `mcaquests.quest.suspended.compat` saying which mod is missing. Installing the mod brings it back. Files that fail to parse are separately quarantined; validity warnings/errors no longer block a load.
- **Objective validation**: `data/ObjectiveValidator.java` applies a warn-vs-error rule: an entity id in an optional mod's namespace yields a warning (the mod is likely not installed), while an id in `minecraft` or a loaded mod's namespace yields an error (a misspelling). This allows a quest pack to name content from missing optional mods without failing validation.
- **Quarantine logging**: `compat.validation.logMissingOptionalContent` (true by default) gates warnings about quests that cannot load because they name missing optional content. Useful during development; turn off on a server that deliberately ships packs for uninstalled mods.
- **Quest suspension accrual**: time a quest spends suspended (due to missing optional content) accrues separately in `suspendedTicks`, recorded per-objective; the quest log shows total *active* time, excluding suspensions.
- **Giver UI reports suspension reason**: a quest that cannot be offered shows `mcaquests.quest.suspended.compat` naming the missing mod instead of "unknown quest".

No breaking changes to `EntityTarget`: a third record component `unresolved` was added, but the original two-arg constructor is preserved for add-ons. The legacy constructor calls the canonical with `Optional.empty()` for unresolved.

### Changed — marker

Frame-rate-independent direction smoothing via a new `EdgeIndicatorSmoother`. Targets behind the camera now report bearing to the screen edge, not bearing to the camera, so a target behind-right points to the right edge of the screen. New classes: `EdgeSafeRect`, `EdgeIndicatorState`, `MarkerOcclusionSampler` (rate-limited raycast for visibility in occluded mode), and `EdgeIndicatorDebug`. `MarkerProjection.clamp` and `EdgePoint` removed in favour of `projectInto`. `MarkerFrameState.publish` adds an edge side parameter. Marker updates are rendered frame-per-frame without jumping.

### Added — marker configuration

A new client config section `[client.marker.edge]` (documented in `CONFIG.md`) with eight keys:
- `mode` (enum: AUTO / DISABLED / OFFSCREEN_ONLY / OFFSCREEN_OR_OCCLUDED, default AUTO) — when the edge arrow appears. AUTO follows the deprecated `questMarkerEdgeIndicator` for compatibility.
- `inset` (pixels, default 18, range 0–128) — how far inside the screen the arrow stays
- `smoothingMs` (milliseconds, default 80, range 0–500) — time constant of the arrow's direction smoothing filter
- `enterHysteresisPx` (pixels, default 4, range 0–32) — how far outside the screen the target must be before switching to the edge arrow
- `exitHysteresisPx` (pixels, default 2, range 0–32) — how far back inside the screen it must come before switching back
- `transitionFrames` (frames, default 2, range 1–10) — consecutive frames either threshold must hold before changing
- `showDistance` (boolean, default true) — write the distance next to the arrow
- `occlusionSampleMs` (milliseconds, default 50, range 25–1000) — shortest gap between terrain raycasts in OFFSCREEN_OR_OCCLUDED mode

The deprecated `questMarkerEdgeIndicator` is honored only when `mode = AUTO`.

### Added — client command

New `/mcaquestsclient debug marker` shows raycast sampling state, target positions, and edge indicator smoothing state when `client.marker.edge.debugMode = true`.

### Fixed — journal

- **Journal screen looped requests:** `JournalScreen.init()` ran on every `rebuildWidgets()`, and `tick()` calls rebuild whenever the cached journal list references change — which every server reply does. This created a loop: request → reply → rebuild (which runs `init()` again) → request. Each pass recreated the tab buttons and reset their tooltip timers, making the "Journal" tab tooltip flicker and spamming the server with requests. A new `snapshotRequested` flag now makes `init()` request the snapshot only once per screen open.
- **Tab inset for visual clarity:** `addBookTabs` placed the first tab button flush against the inside of the window frame, causing its bevel to merge with the frame's corner bevel and read as a tab clipped by the panel. A new `TAB_INSET` constant (value 4 pixels) offsets the tab strip inward, fixing the issue on both screens that use `addBookTabs` — the Journal and the Quest Log.

### Compatibility

- **Third-party mod integration:** Ice & Fire and Bountiful are reached by registry probing and reflection, never by static import. `NoIceAndFireStaticLinkTest` and `NoBountifulStaticLinkTest` enforce the ban.
- **`EntityTarget` third component:** add-ons building a target in code use the two-arg constructor (`Optional<EntityType<?>>, Optional<TagKey<EntityType<?>>`), which is kept. The three-arg canonical is `(entity, tag, unresolved)`. Calling code is unaffected; wire-format changed only in padding — the id is always encoded/decoded.
- **Bountiful completion hook:** A new functional interface `BountifulCompletionListener` with method `onBountyCompleted(ServerPlayer player, BountyCompletion completion)` lets add-ons observe bounty cash-ins. Listeners are registered via `BountifulCompat.addCompletionListener()` and persist across re-probes because `BountifulCompat` owns the listener list, not the bridge. `BountyCompletion` is a record carrying `(playerId, serverGameTime, rarity, objectiveCount, dedupeKey)`.
- **Mixin configs:** `mcaquests.compat.mixins.json` is `required: false` and plugin-gated. No other mods can conflict (Bountiful's internals are unique to it).
- **No network protocol change:** `QuestNetwork.PROTOCOL_VERSION` unchanged; clients and servers need not match on 1.5.4 exactly, but must be 1.5.4 or later and same Minecraft/Forge version.

### Translations

New translation keys (both `en_us.json` and `pt_br.json`):
- Compat status and diagnostics: `mcaquests.command.compat.status.*`, `mcaquests.command.compat.iceandfire.*`, `mcaquests.command.compat.bountiful.*`, `mcaquests.compat.{iceandfire, bountiful, mca, townstead, ftbquests}.name`, `mcaquests.compat.iceandfire.{ce, original}`
- Objective availability and details: `mcaquests.objective.{use_item, interact_block, bountiful_bounties}.{count, min_rarity}`, `mcaquests.objective.unavailable.{compat, bountiful_hook, bountiful_rarity}`, `mcaquests.objective.{use_item, interact_block, bountiful_bounties}`, `mcaquests.bountiful.rarity.{common, uncommon, rare, epic, legendary, unknown}`, `mcaquests.target.unavailable`
- Quests: `mcaquests.quest.{bountiful_board_discovery, bountiful_contractor, bountiful_specialist, iceandfire_*}.dialogue.{offer, accept, decline, in_progress, ready, complete}`, `mcaquests.quest.suspended.compat`, `mcaquests.tag.mcaquests.iceandfire_dread`
- Marker debug: `mcaquests.marker.debug.{off, on, state}`
- Compatibility packs: `mcaquests.compatpack.{iafce_quests, bountiful_core, bountiful_iafce}`

### Build

- **New probe tests:** `iceAndFireProbeTest` (accepts `-PiceandfireCeJar=` and/or `-PiceandfireOriginalJar=`) and `bountifulProbeTest` (accepts `-PbountifulJar=`) verify the optional-mod bindings against supplied jars. Bytes-only parsing via class constant pools avoids load-time issues.
- **Second mixin config:** `mixin { config }` now lists both `mcaquests.mixins.json` (client) and `mcaquests.compat.mixins.json` (common, Bountiful).
- **Mixin annotation processor flag:** `-AMSG_MIXIN_SOFT_TARGET_NOT_FOUND=note` suppresses warnings about unreachable mixin targets in opt-mod jars.
- **Second `[[mixins]]` entry:** `src/main/resources/META-INF/mods.toml` lists both configs.
- **New tests:** `NoIceAndFireStaticLinkTest`, `NoBountifulStaticLinkTest`, `ClassConstantPoolTest`, and a save-fixture round-trip suite `SaveFixtureRoundTripTest` with five SNBT fixtures under `src/test/resources/migration/`.
- **Regenerated:** `MODMAP.md`.

## [1.5.3] - 2026-09-03

A comprehensive marker and map-layer rework: the in-world marker is redesigned as a compact diamond, its position corrected, its appearance made configurable and colorblind-safe; JourneyMap now integrates through its documented plugin API instead of reflection; Xaero pins are now explicitly labelled as session-only on Xaero-alone installs; waypoint reconciliation is event-driven and recoverable from failures; the marker's per-quest destinations are shown in the quest log and HUD. Network protocol 14 required (EntityHeight added to `GuidanceTarget`).

### Fixed — marker

- **Icon float-away bug:** the glyph was drawn 25–27 blocks above the target entity because its translation included `MarkerGeometry.labelHeight()` (the sky beam's apex). The beam is gone; only the glyph and ground ring remain. Fixed targets sit just above their block's collision/visual shape. Unloaded entities now use a last-known height sent by the server instead of being pushed 25 blocks up the y-axis.
- **Marker twitch:** `Entity#getY(double)` was called as though its argument were a render partial tick, sweeping a full entity-height per frame. X and Z were not interpolated at all. All three axes now use the partial tick from `RenderLevelStageEvent.getRenderTick()`. Glyph sits at 72% of the entity's bounding-box height.

### Fixed — map waypoints

- **Dimension changes left stale waypoints:** JourneyMap stores each waypoint's true dimension; Xaero only shows current-dimension waypoints. Changing dimensions now explicitly clears automatic points and recreates them on arrival instead of leaving the old ones stranded.
- **Automatic cleanup deleted pinned waypoints:** `/mcaquests clear()` called JourneyMap's `removeAllWaypoints(modId)` unconditionally. Only automatic points are now removed; player pins stay. Xaero's session store is cleared and rebuilt per dimension.
- **Backend failures were never retried:** a failed write was recorded as success and never attempted again. Failures now carry backoff (1,2,4,8,16,32,60 s) and are logged with their fingerprint, once per unique failure.
- **Colour and icon changes didn't update:** a target that changed kind at the same position kept the old colours and icon. Points are now removed and recreated on kind change. Colourblind-safe palette applied to both map waypoints and in-world glyphs.
- **Reconciliation ran every tick:** the waypoint sync checked the desired state every client tick even when nothing changed. Changes now trigger on guidance updates, config changes, world/dimension transitions, and login/logout/clone.

### Changed — marker

- **New compact style:** 24 px diamond frame with a 20 px kind glyph, ground ring, and label within 48 blocks (default). The old 24-block sky beam is gone. Behind terrain only a faint hollow outline shows (default). Depth-tested. Opacity fades on acquire/clear/retarget (reduced-motion option).
- **Palette change:** colorblind-safe Deuteranopia-compatible colours. This also changes JourneyMap waypoint and Xaero waypoint colours.
- **HIGH_VISIBILITY style:** a depth-tested 6-block solid column instead of the old beam. Glyph never moves. Configurable in `questMarkerStyle`.
- **Screen-edge indicator:** marked quests that are off-screen or behind the camera show an 18 px diamond + 8 px chevron in an 18 px safe inset on the HUD, with distance and angle. Toggled via `questMarkerEdgeIndicator`.

### Added — marker configuration

Eight new client config keys in `mcaquests-client.toml`, all documented in `CONFIG.md`:

| Option | Default | What it does |
|---|---|---|
| `questMarkerStyle` | `COMPACT` | Marker appearance: `COMPACT` (new default), `ICON_ONLY`, `HIGH_VISIBILITY`. |
| `questMarkerOcclusion` | `DIM_OUTLINE` | When behind terrain: `DIM_OUTLINE` (faint outline), `HIDDEN` (vanish), `FULL` (see through). |
| `questMarkerEdgeIndicator` | `true` | Show HUD indicator when the quest is off-screen or behind the camera. |
| `questMarkerLabels` | `NEARBY` | When to show labels: `NEARBY` (within 48 blocks), `ALWAYS`, `NEVER`. |
| `questMarkerHighContrast` | `false` | Apply extra contrast to marker shapes for visibility in bright environments. |
| `questMarkerReducedMotion` | `false` | Disable opacity fades and retain instant cutover (accessibility). |

Existing `showQuestMarker`, `questMarkerMaxDistance` and `mapWaypoints` / `mapWaypointsFollowedOnly` remain. `mapWaypoints=false` now overrides both `journeyMapWaypoints` and `xaeroWaypoints`.

### Added — map configuration

Two new client config keys for per-backend toggling:

| Option | Default | What it does |
|---|---|---|
| `journeyMapWaypoints` | `true` | Put quest destinations on **JourneyMap** (if installed). |
| `xaeroWaypoints` | `true` | Put quest destinations on **Xaero's Minimap** (if installed). |

`mapWaypoints=false` disables both regardless of these values.

### Added — client command

New `/mcaquestsclient waypoints [status|probe]` command, fully localized:
- `status` renders the last reconciliation report, showing each backend's state, capability, and version.
- `probe` runs every backend's self-test and reports what bound and what failed.

### Changed — JourneyMap

- **Plugin API 2.0:** JourneyMap's documented entry point (`@JourneyMapPlugin(apiVersion = "2.0.0")`, `IClientPlugin`) is now used instead of reflection against the internal `ClientAPI.INSTANCE` singleton. The plugin is discovered and initialized by JourneyMap's own classloader before or after MCA: Quests' client setup (no ordering guarantee).
- **In-world icon/beacon suppressed:** automatic quest waypoints are created with `showOnMap=true`, `showInWorld=false`, `showBeacon=false`, so MCA: Quests' own marker is the only in-world visual. JourneyMap no longer draws a duplicate.
- **Pinned waypoints are persistent:** the quest log's **add waypoint** button now uses `persistent=true`, and waypoints are read back after creation to confirm their id. They live in JourneyMap's player data and survive mod uninstall like any other player waypoint.

### Changed — Xaero

- **Session waypoint labelled:** on Xaero-only installs (no JourneyMap), the quest log's star button now explicitly offers a **session waypoint** that exists only while the instance is running, with distinct tooltip and success message. With JourneyMap installed, pins go there instead (persistent). This fixes the previous false claim of permanence while keeping the button visible.
- **Named palette and origin:** waypoint colour/purpose are resolved by enum name (`WaypointColor`, `WaypointPurpose`) instead of hard-coded ordinals. Automatic points use origin `mcaquests:quests`, pinned waypoints use `mcaquests:pins`. Pin keys now include the dimension.
- **Store identity tracking:** the backend now tracks Xaero's session identity via `WeakReference` and catches when the session changes (e.g., `/reload`) by comparing references, resetting applied state and rebuilding on next sync. `getCurrentSession()==null` → `RETRY_LATER`.

### Changed — guidance updates

Guidance (the marker and map waypoints) is now recomputed immediately when a quest changes: when a quest is accepted, turned in, abandoned, failed, followed (pinned), or progresses (`GuidanceService.markDirty` from `QuestManager.syncLog`). The recompute happens at the end of the server tick, coalescing multiple mutations to one player into one pass. On respawn and dimension change, guidance is reset and resent, so the first snapshot after death is not suppressed by the equality check that would normally drop an unchanged state. The once-per-second pass remains as a safety net for objectives no event can mark (like a passive timer objective reaching its deadline). This removes most of the one-second latency between a quest action and the marker/waypoint updating.

### Compatibility

- **Network protocol 14:** `GuidanceTarget` gained a trailing `float entityHeight` (clamped 0–64) used when the target entity is unloaded. Strict channel version requires exact match; old clients and servers cannot communicate.
- **`MapWaypointBridge` and `Holder` removed:** add-ons that referenced `compat.MapWaypointBridge` must migrate to the new `compat.MapWaypointBackend` + `client.map.ClientMapWaypointRegistry` contract. See README.md for the extension API.
- **`/mcaquests debug waypoints` redirect:** use the new `/mcaquestsclient waypoints` command instead.
- **JourneyMap API 2.0 required:** `mods.toml` declares JourneyMap `[1.20.1-6.0.0,)`. JourneyMap 6.0.0+ is the minimum for API 2.0 support. Older 5.x builds will not load the plugin and will fall back to the no-op backend (waypoints disabled, no warning).

### Translations

New translation keys for marker, map configuration, and diagnostics (both `en_us.json` and `pt_br.json`):
- `mcaquests.marker.edge_distance`
- `mcaquests.tooltip.add_session_waypoint`
- `mcaquests.message.session_waypoint_added`
- `mcaquests.message.waypoint_failed`
- `mcaquests.command.debug.waypoints.redirect`
- `mcaquests.command.waypoints.{header, none_installed, backend, version_unknown, state.usable, state.not_bound, state.retry_pending, disabled, capabilities, yes, no, pins.none, pins.session, pins.persistent, last_sync, last_sync.never, pending_retry, last_failure, probe.step, probe.step_detail, probe.passed, probe.failed}`

### Build

- **JourneyMap API compiled against:** `build.gradle` declares `compileOnly 'info.journeymap:journeymap-api-forge:1.20.1-2.0.0'` (from `gradle.properties`), sourced from modmaven.dev (the reachable mirror of the artifact JourneyMap 1.20.1-6.0.x embeds; byte-for-byte identical, verified by new `journeyMapEmbeddedApiMatchesCompiledApi` probe). The API jar is never shipped; it is used at compile time only for type checking. Runtime plugin discovery is handled by JourneyMap's own plugin loader.
- **Fallback:** if the official API jar is unavailable, pass `-PjourneymapApiJar=<path>` to use a git-ignored `libs/` copy instead.
- **Map probe test hardened:** `mapProbeTest` accepts `-PrequireMapJars=true` to fail the build if a jar is missing instead of skipping silently.
- **Static link test:** `NoMinimapStaticLinkTest` restricts `journeymap/` type references to the dedicated `compat/journeymap/` package (typed against the compile-only API, loaded only via plugin discovery). XaeroMinimap type references remain banned everywhere.

## [1.5.2] - 2026-09-03

A patch release from a static audit of the bundled quest pack (`docs/audit/QUEST_AUDIT.md`): eight
logic fixes, a pack the audit found offering one quest that could never be finished, and three new
validator checks so the next one is caught before a player meets it. No network protocol change, and
no save migration in either direction.

### Fixed — a cure quest offered about a healthy relative

`relations_cure_infected_kin` gated on "a relative in the same village" and then asked the player to
cure them. Nothing required the relative to be infected, so the quest was offered about a perfectly
well brother and its objective could not advance until he happened to be zombified — the pack's only
uncompletable quest. There was no vocabulary to say what it meant, so there is one now: `infected`
joins the seven statuses `related_villager_status` and a villager target's `require` share, meaning
"alive and part-way through MCA's infection right now". The quest gates on it and targets it.
(`DATAPACK.md`)

### Fixed — a plain quest could be held from two villagers and paid twice

"Already active" was asked per villager. A quest offered by several professions could be accepted from
two givers at once, and because the progress events credit every active copy, one set of kills
completed both and paid both. A definition with no `chain` is now active for the **player**: 115
bundled quests were exposed to this. Chain stages keep the per-villager question, because an arc is
per-villager by design. `/mcaquests debug quest` reports the new case as
`ALREADY_ACTIVE (with another villager)`.

### Fixed — a giver who died while you were offline was never reconciled

`onGiverDeath` only walked players who were online. Anyone else kept an active quest pointing at a
villager who no longer existed, and `fail_on_giver_death` never fired for them — in a chain, the
failure branch never opened. Deaths of MCA villagers are now written to a small world store
(`mcaquests_dead_givers`, pruned after twenty in-game days) and applied on login, using the same rule
as the live handler. Only a **recorded death** counts: a giver whose chunk is merely unloaded is left
strictly alone, since "not loaded" and "does not exist" are the same answer from the level.

### Fixed — kills that vanished on their way to the objective

`kill_entity` credited only `getSource().getEntity()`, so a kill by a tamed wolf, by TNT, by lava or
by a fall after the player landed the first hit counted for nothing while the quest text said "kill".
Credit now falls back to a pet's owner and then to vanilla's own kill credit — the rule the death
message uses. `defend_villager`, `defend_location` and the project kill objectives share the one
helper, so a project and a quest counting the same mob can never disagree. (`DATAPACK.md`)

### Fixed — a defended villager who blinked out of a chunk lost you the kill

`defend_villager` credited a kill only if the villager resolved at that instant, so a village-edge
render-distance flicker dropped kills in silence. A kill now also counts within 200 ticks of where the
villager was last seen, inside the objective's own radius. Outside that window the old rule stands.

### Fixed — one project contribution locked you out of every other project

The anti-spam gate was keyed by player alone, so contributing to the mill blocked the bridge and the
granary for `projectContributeMinIntervalTicks`. It is now keyed by player **and** project instance;
the interval config is unchanged.

### Fixed — a project reward that quietly disappeared with its sponsor

`hearts_with_sponsor` no-ops on a null villager, and a phase completing after the sponsor died passed
exactly that. The reward now falls back to every sponsor recorded for the instance, banking hearts for
the unloaded ones the way `hearts` already does, and logs the fallback at debug. No bundled project
uses the reward; this closes it for packs that do.

### Fixed — a reward that failed said nothing to the player

`grantSafely` kept turn-in atomic by swallowing an add-on's exception, but the player saw a completed
quest that had quietly paid less. The failure is still contained; it now also names the reward in
chat (`mcaquests.reward.failed`).

### Added — three new checks in `/mcaquests validate`

- **Empty or unknown item/block/entity tags** on an objective, as a warning. Template pools have been
  checked since 1.2.0; plain objectives now are too.
- **Biome, dimension and structure ids this world does not have**, as warnings, including tags that
  resolve to nothing. They live in dynamic registries, so a running world is the earliest anything can
  check them (new `data/RegistryIdValidator`).
- **A `cure_villager` objective about a relative with no infection gate**, an error under
  `strictJsonValidation` and a warning otherwise, alongside the existing family-gate rules.

### Changed — quests

- `mcaquests:relations_cure_infected_kin` — gate is now `all_of(same_village, infected)` and the
  objective requires `infected`.
- `mcaquests:fisherman_rain_catch` — the `failure` block is gone. `require_weather` failed the quest
  the moment the rain stopped, which is pure weather luck; rain remains an **offer** condition.
- `mcaquests:bell_when_the_horns_answer`, `mcaquests:remedy_the_returning_voice`,
  `mcaquests:road_caravan_through` — chain finales with `fail_on_giver_death` gain
  `"retry_after": 24000`, so losing the giver no longer means restarting a four-stage arc.
- `mcaquests:townstead_commission_bells_for_old_names` — `defend_location` counts 8→4 (zombie) and
  4→2 (skeleton), radius 32→40.
- `mcaquests:townstead_commission_watch_at_the_gate` — pillager count 8→4, radius 32→40.
- `mcaquests:townstead_lanterns_for_the_departed` — zombie count 6→3, radius 24→32.
- `mcaquests:townstead_heat_over_the_fields` — the delivery is three **honey bottles** rather than
  three potions; item targets are NBT-blind, so three water bottles satisfied it.
- `mcaquests:townstead_pasture_first_fence`, `mcaquests:townstead_pasture_wool_under_roof` — gain the
  `not(townstead_building ...)` offer guard their sibling registration quests already use.
- `mcaquests:last_banner_home`, `mcaquests:mercenary_witch_hunt`, `mcaquests:drowned_ledger` —
  dialogue now hints where the quarry actually is (woodland mansion or raid; swamp hut; the ruin's own
  sea lanterns), instead of leaving three hard finds unsignposted.

### Translations

New key `mcaquests.reward.failed`, and reworded `offer` / `in_progress` dialogue for
`last_banner_home`, `mercenary_witch_hunt` and `drowned_ledger`. All present in `en_us` and `pt_br`.

### Compatibility

- `RelativeCandidate` gains an `infected` component. The previous 13-argument constructor is kept, so
  code that builds a candidate without reading infection still compiles.
- `data/ObjectiveValidator.validate` takes a third argument, the warnings list. Datapacks are
  unaffected; only a mod calling the validator directly needs the extra list.
- No network protocol bump: no packet's shape changed.

## [1.5.1] - 2026-09-02

A patch release from a full audit of the quest lifecycle, rewards, persistence, multiplayer sync and
the 1.5.0 interface. Nothing here changes the network protocol or breaks a save in either direction.

### Fixed — refusing everything a villager had brought it all back

Decline all of a villager's offers and the next menu showed the same quests. With nothing left to
draw, the empty menu counted as stale, the redraw threw away the refusals, and the one after that
drew from the full pool — the 1.4.3 decline fix, undone in the one case where a player most means it.
An exhausted menu now stays exhausted until `offerRefreshTicks` elapses, refilling as quests become
eligible, and the villager says so (`mcaquests.status.all_declined`). Refusals given an explicit
`declineCooldownTicks` longer than eight refresh windows are no longer cut short by session pruning.

### Fixed — "before sunrise" was measured on the wrong clock

`deadline_time` is documented as a world time-of-day and was computed in game time, which sleeping
and `/time set` do not advance. After one night's sleep `guard/dawn_defense`, `guard/last_stand`,
`mapmaker_expedition_2_expedition` and `relations/escort_me_home` expired at arbitrary hours, with a
countdown that agreed with the wrong answer. An accepted quest now remembers the world clock at
acceptance (`start_day`), and the deadline is derived from it on every check and every sync, so the
tracker corrects itself within a second of a sleep or a `/time set`. `deadline_ticks` is unchanged.
Quests accepted before this version carry no world-clock stamp and keep their game-time deadline
until re-accepted. (`DATAPACK.md`)

### Fixed — rewards that needed the villager in the room

Hearts, village reputation and village-scoped titles were dropped when the giver's chunk was not
loaded — the normal case for a quest that completes in the field, and the only case for
`SELF_COMPLETE`. The quest completed, its cooldown armed, and the reward vanished without a line in
the log. Every quest accepted from now on freezes its giver's village at acceptance (`village`);
quests accepted earlier fall back to a reflective scan of MCA's villages for the giver's UUID. With
that in hand, hearts bank into the same pending store a delivery already uses, and reputation and
village titles resolve the village without the entity. `HeartsWithParticipantsReward` is unchanged;
its grant was already a deliberate no-op.

A reward that throws no longer strands the quest with `rewardClaimed` set and no way to hand it in
again: each grant runs on its own, a failure is logged with the reward index and quest id, and the
remaining rewards are still granted.

### Fixed — a situation that had closed was still on the menu

Since 1.4.3 a villager's offers are drawn once and kept. A situation offer kept that way outlived its
situation for up to `offerRefreshTicks`, and Accept did nothing at all. Offers are now re-checked for
a live situation every time the menu is drawn, a dead one is dropped and its slot refilled like a
declined one, and an offer that is gone by the time Accept arrives says so
(`mcaquests.message.offer_gone`, under `questChatMessages`).

Accept is also validated against the offers the villager actually showed — the drawn set, refusals
included — rather than the whole eligible pool, which is what Decline already did.

### Fixed — the last quest to fail never left the log

Failure did not resync the client, and the per-tick resync skips an empty list. A deadline, a dead
giver or a lost protect target on a player's only quest left it on the tracker until relog.

### Fixed — `/reload` did not reach a template quest already accepted

The concretised definition of a template quest was cached on first use and never invalidated; it now
follows the quest registry's generation, so a pack author's fix applies to quests already held.

### Fixed — Townstead hold timers counted polls, not time

`hold_ticks` objectives credited twenty ticks per poll while polls run every
`townsteadPollIntervalTicks` (10–1200); at the top of that range a thirty-second hold took thirty
minutes, and `reset_on_false` made it unfinishable. Elapsed time between polls is now measured and
credited, capped at four intervals so a lag spike is not a free hold — the rule `schedule_streak`
already used.

### Fixed — the world save grew with every turn-in

On an install without MCA: Reputation, every quest award, situation resolution, project phase, FTB
claim and banked delivery wrote a permanent dedupe marker into `mcaquests_projects.dat`, and nothing
ever removed one. Dedupe is now a bounded per-player ring of the last 128 award keys (`dedupe`), and
the accumulated markers are stripped the first time the world loads; every other migration marker is
kept.

### Fixed — titles were invisible across the MCA: Reputation seam

With MCA: Reputation installed, a title granted by a quest went only into this mod's own store and
the canonical backend never saw it, while global titles were read from whichever community snapshot
came first. `hasTitle`, `globalTitles` and `villageTitles` now union MCA: Reputation's answer with
the online player's local titles, so quest-granted titles satisfy conditions and tier titles appear
in the journal. Writing quest titles *into* MCA: Reputation is deferred to 1.6.

### Fixed — smaller things
- Two per-player maps in the progress tick (`lastTownsteadPoll`, `lastBankedRetryDay`) are cleared on
  logout, alongside the highlight and guidance services that already were.
- Block-break, block-place and talk handlers return on a cancelled event before crediting progress.
- A datapack with two possession objectives for one item, or a `specified_profession` turn-in with
  no professions, is rejected at load — logged, and skipped in lenient mode — instead of shipping a
  quest that completes on one stack or can never be handed in. No bundled quest is affected.
  (`DATAPACK.md`)

### Changed — interface
- Every screen scrolls from the keyboard: arrows, PageUp/PageDown, Home/End. Tab reaches widgets
  below the fold — they are made visible for the focus walk, the focused one is scrolled into view,
  and the rest are hidden again. Arrow keys scroll rather than move focus on these screens.
- A complete quest shown to a villager who cannot take it says where it goes
  (`mcaquests.hint.turn_in.*`) instead of offering only Abandon. A full quest log says it is full
  (`mcaquests.status.at_cap`) instead of the villager's "nothing today".
- The tracker shows a quest's first unfinished objective, not its first objective, and a ready quest
  says so in words (`mcaquests.hud.ready_suffix`) as well as colour.
- The tracker's rows are no longer packed onto a 10-pixel rhythm: every line gets a little more
  leading, section headings a little more room, and each quest or project after the first opens with
  a blank gap, so a title and its objective, destination and deadline read as one block instead of
  as a wall of text. A row carrying a progress bar now reserves the bar's height as well as the
  text's, so the bar no longer overlaps the line beneath it.
- Titles no longer run under the difficulty pips on the offer menu, nor under the pin, copy-coordinates
  and waypoint buttons in the log; project titles wrap inside their card on both screens.
- Icon buttons scale their glyph to fit, so the 12-pixel pin and waypoint buttons no longer overhang.
- The quest log rebuilds its widgets only when a quest's destination or the map integration actually
  changes, and restores focus to the same control afterwards — a guidance update for a walking villager
  no longer drops focus every second.
- A villager's menu only replaces an empty screen, one of this mod's own, or MCA's interact screen;
  it no longer pulls a player out of a chest or their inventory.
- Back from a village project returns to the villager's menu rather than the world.
- Every client cache — active quests, projects and their per-villager menus, the journal, and known
  ids — is cleared on logout, so nothing from the previous world is shown before the first sync.
- `key.mcaquests.toggle_hud` is labelled "Show/Hide Quest Tracker", which is what it does. The quest
  log and journal keys stay unbound by design; the only route is the button on MCA's villager screen.

### Compatibility — add-on API
- `QuestReward` gains `RewardContext` (giver UUID and name, dimension, frozen village id, quest id)
  and a default `grant(player, villager, context)` that delegates to the existing two-argument
  method. Existing rewards compile and behave unchanged; override the three-argument form to grant
  when the villager is absent. (`README.md`)

### Added — translation keys
`mcaquests.status.all_declined`, `mcaquests.status.at_cap`, `mcaquests.message.offer_gone`,
`mcaquests.hint.turn_in.original_giver`, `mcaquests.hint.turn_in.same_profession`,
`mcaquests.hint.turn_in.specified_profession`, `mcaquests.hud.ready_suffix`; `key.mcaquests.toggle_hud`
relabelled. Both locales.

### Changed — protocol
Unchanged at 13. Deadlines are still sent as an absolute game time; the server re-derives it from
the world clock at every sync.

### Save compatibility
**Old saves load unchanged, and a save written by this version loads on 1.5.0.** Three keys are new,
each written only when it holds something and absent-tolerant on read:
- `start_day` and `village` on an active quest — the world clock and the giver's village at
  acceptance. A quest accepted before this version has neither: its `deadline_time` stays on game time
  until re-accepted, and its offline rewards resolve the village by scanning for the giver.
- `dedupe` on a player's village standing — the bounded award ring. The old `dedupe:` migration
  markers are removed on first load and the save shrinks; nothing else in `standingV2` moves.
Downgrading to 1.5.0 leaves the three as unread tags and brings back the behaviour they fix.

### Tests
- `FailureSpecDeadlineTest` — `deadline_time` on the world clock, sleep jumps fire, `deadline_ticks`
  untouched, and a quest with no stamp reproduces the old value.
- `ActiveQuestResolveCacheTest` — a template quest's cached definition changes with the registry
  generation and is stable within one.
- `RewardContextDefaultTest` — a two-argument reward is reached through the three-argument default;
  `RewardContext.community()` resolves from dimension and village id.
- `VillageStandingDedupeTest` — the ring caps at 128 and evicts oldest, round-trips, and loading strips
  `dedupe:` markers while keeping other migrations.
- `OfferSessionTest` — declining everything is not stale, becomes stale after the refresh window, is
  cleared by a redraw, and a timed refusal survives pruning.
- `TownsteadHoldElapsedTest` — elapsed credit per poll, first-poll and clamp rules.
- `ObjectiveValidatorTest` — duplicate possession objectives and an empty `specified_profession` list
  are rejected; the bundled pack still validates clean.
- `ScrollViewTest` — `scrollIntoView` moves the least distance in both directions, pins an oversized
  band to its top, and always clamps.
- `CardTextWrappingTest` — now also fails on a raw `drawString` of a card title.

### Documentation
`DATAPACK.md` (`deadline_time` is on the world clock; validator rejections), `README.md`
(`RewardContext`), `CHANGELOG.md`.

## [1.5.0] - 2026-09-02

The mod shipped a complete quest system behind a placeholder interface. Every screen drew rows of
text onto vanilla's dimmed world with no window, no frame and no panel; `assets/mcaquests/` contained
nothing but `lang/`. This release gives the mod an interface, gives the villagers inside it
something to say when they have nothing to offer, and — the part players will notice first — stops the
quest system answering *what* without ever answering *where*. It also makes finishing a quest worth
something to the village that asked for it, which 252 of the 262 bundled quests were not.

### Added — a texture-based, vanilla-style interface

**The mod's first textures.** `assets/mcaquests/textures/gui/panel.png` and `icons.png` — 28 panel
sprites and 48 glyphs, both 256×256. They are generated by `tools/gen_gui_textures.py` from a palette
table, so the art is reviewable as source and regenerable; the committed PNGs are what ships and the
build never runs the script. The generator also writes `tools/gui_layout.json` — deliberately outside
the shipped assets, because the game never reads it — which `GuiTexturesExistTest` compares against
every sprite constant in `GuiTextures`, so a moved UV cannot silently leave the code that blits it
behind.

**The register is vanilla's own container grey** — the `#C6C6C6` face, `#FFFFFF`/`#555555` bevel and
`#8B8B8B` inset that every chest, furnace and inventory in the game is drawn from, with vanilla's dark
widgets sitting on it and its white shadowed labels.

The sheets were first cut in dark oak and leather, on the argument that every text colour the mod
already used was light and a grey panel would have made all of it unreadable. That argument was
backwards: it kept a palette and retinted the game. All nineteen text colours are now derived *from*
the panel instead — dark inks chosen against `#C6C6C6`, each clearing roughly 4.5:1 — and text on a
panel is drawn **without a shadow**, because vanilla's shadow is a dark offset copy that reads as a
smear on a light ground rather than as depth.

One surface stays dark and keeps its shadows: the HUD tracker. It is a translucent plate over the live
world, where a light grey slab is unreadable against snow and sky, so it has its own light-on-dark
palette in `Palette.Hud`. That is the only exception, and it is documented as one.

**Vanilla where vanilla already draws it.** The toast frame stays `textures/gui/toasts.png`, and the
**Quests** button injected into MCA's interaction screen stays a plain vanilla `Button` — it has to
match the buttons around it, not the ones in here. `McaScreenButtons` is untouched.

**All four screens** rewritten onto a shared `McaQuestsScreen`: nine-sliced window, header and footer
bands, an inset content well, framed cards with resting / ready / hovered states, and hover tooltips
throughout. The mod previously had **no tooltips at all**.

- **Offer menu** — the villager now stands in the header, rendered live and turning to follow the
  cursor, beside their name, profession and real heart icons. Cards carry a **difficulty badge**,
  **per-objective progress bars**, and **reward item icons in vanilla slots with vanilla's own
  tooltips**.
- **Quest log** and **journal** are now two tabs of one window, ending the Back-then-Journal round
  trip.
- **Project menu** — the mod's only progress bars were two flat rectangles two pixels tall; they are
  now textured and show two quantities, the village's shared progress with your own share over it.
- **HUD tracker** — nine-sliced background, section glyphs, and a progress bar under the project
  objective it was already printing the numbers for.

**The scrollbar is draggable.** It was wheel-only, and its drawing was a byte-identical private copy
in three separate screens; it is now one `Scrollbar` with a grabbable thumb, hover and drag states,
and click-to-jump on the track.

**The panel adapts.** Because every sprite is nine-sliced there is no fixed window size: the frame is
sized to the screen and clamped into a readable range, which is what lets it meet the
320×240-equivalent-through-4K bar at GUI scales 1 to 4. `PanelGeometry` holds that arithmetic as pure
integers with no Minecraft types — the same shape as `ScrollView` — and `PanelGeometryTest` sweeps it
across every screen size and screen variant the mod can produce.

### Added — the quest tells you where to go

The mod could always answer *who* and *what*. It had no way at all to answer **where**: `QuestObjective`
had no notion of a place, and the only navigation aid in the game was one line of tracker text. So
"enter an ancient city" was an instruction a player could not act on, and "fetch six nether wart" left
them to work out unaided that this meant building a portal.

**One marker, for the objective you are actually on.** A beam of light with an icon and a label, drawn
through walls at the place the quest you are **following** is currently sending you, fading out as you
arrive so it never stands in your face once you are there. Never more than one: the server decides which
quest and which objective, and sends a single target.

**It walks the quest by itself.** The focused objective is the first one, in the order the pack declared
them, that is neither satisfied nor suspended and can say where to go. Declaration order is not an
arbitrary rule — it is how the log already lists objectives and how the bundled quests are written.
`nether_relay` is *reach the Nether, then kill blazes, then bring back the rods*, which is the route: the
marker is a **portal** until you are through, a **fortress** once you are in the Nether, and the giver
once there is nothing left to do. Nothing is left behind pointing at the overworld, because a target in
another dimension produces a route to the way in rather than an arrow through bedrock.

**Following a quest is a choice.** A pin on each row of the quest log picks it; clicking the one you are
already following clears it; `Follow Next Quest` cycles (unbound by default). Accepting a quest follows
it when you are not already following something (`autoTrackNewQuests`). The choice is persisted with the
player, so it survives a relog, and a reference to a quest that has ended simply stops being an answer
rather than needing to be tidied up.

**What can be marked, and what deliberately cannot.** Escorts point at their frozen destination — the
same position the villager is being walked to, so the marker and the villager can never disagree about
where home is. Location, defend, build, breed and tame objectives point at their anchor. `enter_structure`
and `visit_biome` run vanilla's own `/locate` search **once**, cache the answer on the objective (it
survives a restart), and retry a failed search no more often than `guidanceSearchIntervalTicks`.
`talk_to_profession` points at the nearest villager of that profession you have **not** already spoken to,
so the marker steps along as you work through them. `find_missing_relative` points at the place to search
until somebody is out there, then at them.

Everything else needs the new optional `source` field, and **nothing is inferred**. There is no index of
where eight prismarine crystals are, and a guess would send the player somewhere confidently wrong, which
is worse than sending them nowhere because they would go. An objective with no `source` draws no marker
and its text carries the whole instruction, exactly as before.

### Added — and it tells you the coordinates

The mod could say **how far** and **which way** and never **where**. "Anna's home — 84 blocks
ahead-right" is a fine sentence to act on while you are looking at it and useless the moment you want
to write the place down, type it into a minimap, or send it to somebody else. The server had the
number the whole time — it is the position the marker is drawn at — and dropped it at the client
boundary.

**Every destination line now carries its coordinates**: *"Nether Fortress — 412 blocks ahead-left
(1024, 68, -330)"*. `showQuestTargetCoordinates` turns them off.

**A destination in another dimension carries them too.** That line used to read only "Nether Fortress
— in the Nether", on the sound argument that a bearing across dimensions would be a lie. A
*coordinate* across dimensions is not a lie; it is exactly what a player wants written down before
they go looking for a portal.

**The quest log gained a destination at all.** It listed objectives and never said where any of them
were, so the HUD was the only surface that answered *where*. Each row now shows the same line, with a
button to copy the coordinates to the clipboard and — where a supported minimap is installed — one
to drop a waypoint you keep. Real widgets, not drawn rectangles hit-tested by hand: that mistake was
already made once, by the journal's **View Deeds** link, and it made it invisible to the keyboard and
to the narrator.

The line is built in one place, `client/GuidanceText`, and the HUD, the quest log and the world
marker's floating label all draw it from there. The mod has been bitten twice by the alternative —
the scrollbar was a byte-identical copy in three screens, and the objective counter is *still*
formatted two different ways in three files.

### Added — a destination for every quest, not just the marked one

Guidance resolved **one** place per player. That was right for the marker — a beam per quest is five
beacons for five quests, which is the mistake highlighting used to make — and quietly wrong for the
tracker, which lists every active quest and could therefore only tell the player where **one** of
them was going. A player holding *Echoes Below* (an ancient city) and *Nether Relay* (a fortress) was
told where one was and left to guess at the other. Both answers existed on the server; only one was
ever sent.

The two are now separated. The server resolves a destination **per quest** and marks one of them as
the marker's; the tracker prints them all, the map gets one waypoint each, and **there is still
exactly one beam**.

**Asking every quest costs more, so it is budgeted.** A `LocateCache` miss can fire a real `/locate`,
and five quests whose structures are all out of range would have fired five at once.
`guidanceSearchesPerPass` (default `1`) caps them, and a quest that does not get a turn records
nothing and is asked again next pass — being skipped for a lack of budget is not the same fact as
finding nothing, and recording it as one would have silenced that objective for the whole retry
interval.

### Fixed — one quest could switch the marker off for all the others

The same failure the fall-through above was introduced to fix, reproduced one level down, between
objectives instead of between quests.

Guidance counted an objective as *the answer* when it produced **either** a place **or** a villager to
outline — and then sent the place. So an objective that knew a person but not where to find one sent
an **empty** payload, which is how a marker is taken away, and returned without asking anything else.

An unstaged `escort_entity` is exactly that combination: it outlines the escortee and points at the
destination, and the destination does not exist until the first poll freezes it — permanently, when
the anchor cannot resolve at all, which an unloaded giver or an unsurveyed Townstead building is
enough to cause. **17 bundled quests carry an escort.** One of them with an unresolved destination
switched the marker off for every other quest the player held.

Two changes, because it was two problems:

- **A quest answers with a place, or it does not answer.** The walk carries on past an objective that
  knows a person but no place, and a quest that never finds one is skipped rather than being treated
  as having spoken. The villager to outline still comes from the objective that named the place, which
  is the invariant the whole class is built around.
- **An escort with no frozen destination points at the escortee.** "Nothing" was not merely unhelpful
  there — the person you are walking is a true answer to "where next" even before the mod knows where
  you are walking them.

The selection rule now lives on `GuidanceSnapshot` as a pure function over per-quest answers, which is
what lets `GuidanceSelectionTest` exercise it without a running server. That was not possible before,
and is why this shipped.

### Fixed — sixty-one objectives that named a place and pointed nowhere

`QuestObjective.guidance` defaults to empty. That is the right default for an add-on and a silent one
for a built-in, and **eight shipped types took it**:

| Type | Bundled uses | Now points at |
|---|---|---|
| `townstead_state` / `townstead_change` | 16 | the resident the query names, else the village |
| `townstead_schedule_streak` | 12 | the resident whose working day it is about |
| `townstead_building_registered` | 11 | the nearest building of the family it asks for |
| `townstead_spirit_progress` | 9 | the village centre |
| `townstead_profession_progress` | 8 | the resident whose profession track it is about |
| `townstead_healthy_residents` | 5 | the village centre |
| `trade_with_villager` | 2 | the merchant it names, or the nearest one of the profession |
| `sleep_or_rest` | 0 | the player's own bed |

The Townstead family is the sharp case: those are the quests where the village **is** the subject —
"a week kept well", "the whole flock", "first shift" — and the mod already knew exactly where the
village was. `townstead_building_registered` is sharper still: it asks for a dock or a shed, and MCA
registers every building with a centre, which the objective was already reading to take its acceptance
snapshot.

`sleep_or_rest` points at the **player's** bed and deliberately not the giver's. It is the player who
has to sleep; sending them to somebody else's house would be a marker on a place the quest is not
about.

`ObjectiveGuidanceCoverageTest` fails the build if a registered type goes back to inheriting the empty
default. It found `trade_with_villager`, which nobody had noticed.

### Added — your quests on your map

**JourneyMap and Xaero's Minimap.** Both optional, both client-side, both bound by name at runtime.

The in-world marker is a beam with a maximum draw distance measured in hundreds of blocks, so for a
fortress eighteen hundred blocks away — the destination that most needs help — the mod's own marker
is precisely the one that cannot appear. A minimap can, and in a 1.20.1 MCA pack the player almost
certainly has one.

One waypoint per active quest that has somewhere to send you, created when it resolves, moved when the
quest advances to its next objective, and taken away when the quest ends. Coloured by what is waiting
there, using the same table the beam is coloured from. `mapWaypoints` turns them off;
`mapWaypointsFollowedOnly` reduces them to one, matching the beam.

**They belong to the quest, not to you.** Neither backend writes into the player's own saved waypoint
list — JourneyMap's are non-persistent and Xaero's go to its third-party store, the same one its own
Waystones support uses. Uninstalling this mod leaves nothing behind to tidy up. The quest log's
**add waypoint** button is the deliberate exception: that one is yours and nothing takes it away.

**A destination in another dimension gets no waypoint**, for the reason the beam is not drawn there:
the Nether's coordinates are the overworld's divided by eight, so the raw number would sit somewhere
the player has no reason to go. The tracker still names the place, the dimension and the coordinates.

**Nothing is compiled against either mod.** Neither is redistributable and neither publishes to a
maven this build can reach — the jars live in a gitignored `libs/` on one machine — so a compile
dependency would have meant the mod could only be built by somebody who had separately downloaded two
files, and the resulting classes would be unloadable for every player without both mods installed.
`compat/map/MapBinding` is `McaBinding`'s design applied to two more mods: members matched by name,
arity and parameter type hints, every handle adapted to an all-`Object` shape, never throwing and
never returning null. `NoMinimapStaticLinkTest` fails the build if any compiled class so much as
mentions a `journeymap.*` or `xaero.*` type.

Two things had to be true for that to work at all, and both were verified against the shipped jars
rather than assumed:

- **JourneyMap needs no plugin class.** Its documented entry point is a class carrying an annotation
  and implementing an interface, neither of which can be produced reflectively. But
  `journeymap.api.client.impl.ClientAPI` is an enum with an `INSTANCE` constant implementing
  `IClientAPI`, and its `addWaypoint(modId, waypoint)` resolves the mod id through a lookup that
  **creates and caches a wrapper for an id it has never seen** rather than rejecting it. An
  unregistered mod id is a first-class caller.
- **Xaero has no API package at all.** The integration goes through
  `xaero.hud.minimap.waypoint.thirdparty`, which exists for exactly this and is what its own Waystones
  support uses. The store hangs off the session's *current* world container and is replaced when the
  player changes world, so it is walked fresh on every publish — caching it would have looked like
  "the integration stopped working after I went to the Nether".

**Positional parameter hints** are new to the binding layer, and load-bearing. JourneyMap's
`WaypointFactory.createWaypoint` has four overloads: two take five arguments and differ only at index
three (a `String` dimension id against a `ResourceKey`), and a four-argument one takes the dimension
where the five-argument one takes the **name** — bind the wrong one and every waypoint is called after
the dimension it is in. Xaero's `Waypoint` constructor has a nine-argument all-primitive form and a
nine-argument form taking two of its own enums, and only the first can be called without naming a
Xaero type. Every hint is a JDK or Minecraft class; hinting a mod type would be the linkage the whole
arrangement exists to avoid.

**`/mcaquests debug waypoints`** reports which backends bound, which members did not, and the result of
a round-trip probe — add a waypoint, read it back, remove it. Both mods can decline one without
throwing and neither says so, which from inside the game is indistinguishable from having no minimap
installed. That silence is how the world marker shipped looking broken the first time.

`mods.toml` gains both as optional `CLIENT`-side dependencies: `journeymap` `[1.20.1-6.0.0,)` (where
the API moved to v2 and the `Waypoint` constructor became a factory) and `xaerominimap` `[26.0.0,)`.

### Fixed — "the nearest village" had one source and no fallback

`nearest_village` read MCA's own village roll, which is the right first answer: an MCA village has
residents, a name, a border and a standing, and that is what a quest about a village means. But a
settlement MCA has not taken over is not on that roll, so in a world where the nearest one is an
untouched vanilla village the anchor resolved to **nothing at all** and every objective built on it
silently pointed nowhere — 4 bundled objectives use it directly, and `escort_entity`,
`reach_location`, `defend_location` and `build_near_location` can all be written on it.

It now falls back to the nearest vanilla village (`#minecraft:village`, through the same structure
search `enter_structure` uses) when MCA knows of none. **MCA always wins**: the roll is re-read every
pass, so a village that becomes an MCA one takes over immediately. The fallback answer carries no
village id, so arrival uses the radius test rather than the border test — correct rather than a
compromise, since a vanilla village has no MCA border to be inside of. It is a real `/locate`, so it is
frozen onto the quest under its own fingerprint and paid for once.

**Visible to datapack authors**, which is why it is here: a `nearest_village` anchor now resolves in
worlds where it used to resolve to nothing.

### Fixed — the marker that was usually absent

The first cut of the guidance work asked exactly one quest where to send the player: the one they had
pinned. A pinned quest can legitimately have nothing to point at — *"deliver 24 wheat"*, with no
authored source, is a real objective with no place attached — and since accepting a quest pins it when
nothing else is pinned, the pinned quest was routinely the one that could not answer. A player holding a
wheat errand and an escort saw **no marker at all**: the quest that could not help was asked, and the
escort standing beside it with a perfectly good destination was not. The feature read as broken when it
was merely silent.

Three changes, because it was three problems wearing one coat:

- **Guidance falls through.** When the pinned quest has nothing to say, the next active quest that does
  answers instead. The pin still means "prefer this one"; it no longer means "and show nothing if it
  cannot help". The marker carries the quest it turned out to be about, so the tracker draws its
  direction line under that row rather than under the pinned one.
- **A delivery points at its recipient.** `item_delivery` was treated as having no location, and
  deliveries are most of what this mod asks for. It does not claim to know where wheat is — nothing
  can — but the person waiting for it is a real place and a true answer to "where next". This is a
  marker, not an outline: the giver still does not glow until the quest is ready to hand in, because a
  glowing villager means "go and interact with this person now" and that is not yet true.
- **A `source` can now name a block.** `{"block": "minecraft:wheat"}`, `{"block_tag":
  "minecraft:iron_ores"}` — searched outward from the player, only in loaded chunks, stopping at the
  first hit. This is the one search result that expires, so the cached position is re-checked against
  the world each pass and dropped the moment it stops matching: a berry bush gets picked, and a marker
  standing on the empty ground where one used to be is worse than no marker. Fourteen bundled
  objectives take one — the crops, the berries, the quarry stone and the iron.

**`/mcaquests debug guidance`** lists every active quest, what each would point at, and which one the
marker chose. "This objective has no place attached", "a search found nothing in range" and "the
feature is off" are indistinguishable from inside the game, which is how the first version shipped
looking broken; now they are one command apart.

### Changed — a villager glows because you are going to them, not because you met them

Highlighting used to outline a villager for **every** incomplete villager-targeted objective of **every**
active quest — and, for a quest that named no villager at all, to outline the **giver for the quest's
entire lifetime**. A player holding five errands had five permanently glowing villagers, four of them
glowing only because they had once handed out a quest. The outline meant "I have spoken to this person",
which is not worth a colour.

Now the outline is on the villager the quest you are following actually wants you to reach, and on the
villager you hand the quest back to **once it is ready** — decided by the same walk of the same quest that
places the marker, so the two cannot end up on different quests. `highlightAllActiveQuests` restores the
old every-quest behaviour for anyone who preferred it; the giver fallback is deliberately not restored.

### Fixed — an escort that walked the wrong person to the wrong house

`bed` and `workstation` anchors resolved the **giver's** home, always. That is right for "walk me home",
where the giver is the person being walked, and silently wrong the moment the escortee is anyone else.
The bundled *One Last Walk* told the player to see an ageing parent "safely back to their bed" and sent
them to the parent's **child's** house. Nothing failed — the escort completed, at the wrong building — so
the only way to notice was to know both villagers' addresses.

Both anchors now read the `villager` field the record already carried and only the `villager` anchor
ever used, defaulting to the giver so every pack written before this keeps its behaviour. An
`escort_entity` whose escortee is not the giver and whose destination is an unowned `bed` or
`workstation` is now a **load error**, because there is no reading of that shape anybody wants. And the
anchors name their owner: "Anna's home", not "their home", which was ambiguous in exactly the case the
field exists to express.

### Fixed — the arc called "Bring Them Home" never brought anyone home

`find_missing_relative` keeps highlighting its target after completion, and says why: *"the whole point
is that the player can find their way back to the villager they just found, and later stages of the arc
lead them home."* No bundled quest ever did. The lost-child chain materialised a frightened child in a
mineshaft, and its next stage was a cake delivery.

`lost_child_2_deeper` now escorts the child home after finding them, binding the same relative the find
bound. Its deadline goes from 12,000 ticks to 24,000, because twice the work under the same clock would
have made the quest unfinishable, and its dialogue says what it now asks for.

### Fixed — a quest that told you the villager's gender before MCA had picked one

`relations_letter_to_brother` bound a `sibling` — a relation MCA resolves to a villager of any gender —
and then called them "my brother", "he" and "him" throughout. Its twin, *Mend the Quarrel*, was already
written the neutral way. Rewritten to match, including the title (*The Letter I Won't Carry*); the quest
id and file name are unchanged, because they are in save data and in players' histories. The Portuguese
for both quests now follows the convention the locale's own systemic keys already set
("o irmão ou a irmã"), which *Mend the Quarrel* had not.

### Added — villagers who explain themselves

**`data/<ns>/mcaquests/dialogue/*.json`**, a new datapack type: shared lines a villager can say when
no quest of theirs has anything more specific, for the states `greeting`, `cooldown`, `locked` and
`no_quests`. Every line may be gated by **the existing condition language** — personality, mood, time
of day, weather, hearts, reputation tier, relationship state, age group, and anything added later —
so dialogue gained all of it without the mod gaining a second mini-language to document or teach.

Selection is deterministic per player, villager, day and state. Reopening a menu does not re-voice a
villager: the same guarantee 1.4.3 gave offers, applied one layer down.

Four pools ship, covering all thirteen MCA personalities in five manners of speech, plus an
unconditioned line each. A quest's own `cooldown`/`locked` line always wins where it has one; this is
the floor, not the ceiling.

### Fixed — the villager who had nothing to say, and never could

`QuestManager.whyNothingIsOffered` is a fully implemented feature: when a villager has no offers, it
finds the quest coming off cooldown soonest — or a locked one — and shows that quest's own `cooldown`
or `locked` line instead of a flat refusal. Its own comment said "every quest already authors a
`cooldown` and a `locked` line for exactly this".

**None did.** Not one of the 262 bundled quests, and neither key existed in either locale. So the
method searched, found candidates, rejected every one of them for having nothing to say, and returned
empty every single time it ran. Every busy villager in the game said "I do not need anything right
now."

The search no longer requires the quest to have authored a line, and falls through to the shared
voice pools when it has not. A villager who is genuinely out of work gets a `no_quests` line rather
than the flat one.

Two bugs behind one player report: *"no matter what I do I have '25 more to acquaintance' and my rank is
'stranger', additionally delivery quests don't seem to be registering."* The full trace is in
MCA: Reputation's `DIAGNOSIS.md`; both causes turned out to live here.

### Fixed — quests that were worth nothing to the village that asked for them

**252 of the 262 bundled quests granted no village standing.** Ten carried an
`mcaquests:village_reputation` reward worth 8–12 points; **not one** used the `reputation` block that
DATAPACK.md documents for exactly this, so that field had no shipped users at all. Meanwhile seven
quests are *gated* on standing — and six of those seven are themselves among the paying ten, so the
pack largely gated on a threshold it asked the player to reach some other way. Against a ladder that
puts Acquaintance at 25, Friend at 75, Honored at 150 and Revered at 300, an ordinary village
playthrough had about four quests and roughly 42 points to work with.

`QuestManager.grantQuestReputation` returned in silence every time, with no log line and no warning,
which is why this survived to a player report rather than being caught here.

- **A quest that authors no reputation outcome now grants the configured default for its difficulty
  band** — `easyQuestReputation` 2, `mediumQuestReputation` 4, `hardQuestReputation` 7, in a new
  `[rewards.reputation]` block beside the currency bands they mirror. A quest that authors its own
  outcome still wins outright, and the default fills in a *reward* only: failing or abandoning still
  costs nothing unless the pack says so. Set all three to `0` for the old behaviour.
- **Every path that declines to record standing now says so** under `debugLogging`, naming the quest
  and the reason — no giver, no resolvable village, nothing authored, or an authored outcome that
  resolves to no change. Each of those was a bare `return`.
- `BundledQuestReputationTest` fails the build if a bundled quest is worth no standing, or if the pack
  gates on standing it cannot produce.

### Fixed — a delivery to a family member that could not be handed over

`deliver_to_villager` with `"mode": "family"` credited the hand-over by **re-running the target's
`require` filter at the moment the goods changed hands**. Four bundled quests use
`"require": "nearby"` — bring mother a meal, bring the child a toy — and `nearby` means *loaded and
within twelve blocks of the quest giver*. The player's own next move after accepting is to walk away
from the giver to find the recipient, so by the time they arrived the predicate was false by
construction and the hand-over was refused. Nothing was logged, nothing was consumed, and the
objective sat at 0/1 for the rest of the quest.

`require` answers a **selection** question — who may this quest be about — and every other target mode
answers the **credit** question by identity instead: `self` compares the giver's UUID, `uuid` the
declared one, `situation_focus` the focal one. `family` alone re-ran a query. It no longer does.

- **`ObjectiveSupport.matchesLocked` binds the target before comparing**, so the credit check is a UUID
  comparison in every mode and goes through the same `resolveLocked` the quest log and the highlight
  already used. The log naming one person while the hand-over refused them is no longer expressible.
- **`RelativeCandidate.matchesIdentity`** is the identity half of a status: it drops `nearby`'s
  distance test and changes nothing else. The dead, MCA's fabricated ancestors, players and the
  genuinely missing are all still refused, so the 1.4.x fix that stopped quests naming dead relatives
  is untouched.
- **Binding at accept no longer depends on the moment the offer described.** 1.4.3 made offers
  persist rather than be recomputed, so a `nearby` relative has usually stopped being nearby by the
  time the player accepts; the bind then found nobody and wrote nothing, silently. It now falls back
  to the same person under `matchesIdentity`, and a bind that still fails is a WARN naming the quest,
  the relation and the `require`.
- Which quests are **offered** is unchanged: the offer gate still uses the full `require`.

### Fixed — a vanilla tag reported as empty on every load

`template_fisherman_catch` draws its catch from `#minecraft:fishes`, a vanilla tag with six items in
it, and every single world load answered *"template variable 'catch' uses item tag 'minecraft:fishes'
which is empty or unknown"* — logged at ERROR and counted in the load line, so the pack reported
`262 quest(s) with 1 error(s)` forever. Under `strictJsonValidation` it was worse than noise: a
`QuestValidationException` on a tag that is not in fact empty, refusing the whole quest pack.

Tag members are datapack content, bound to the registry only once a reload finishes, and the
existing guard for that — `RegistryKind.tagsBound()` — asked whether the registry knew any tag
*names*. It does, far too early: a registry gains an empty `HolderSet.Named` the moment anything
merely *asks* for a tag, and in a large modpack plenty of things ask long before the first datapack
reload applies. The guard read "bound" while nothing was bound, and every tag looked empty.

- **`tagsBound()` now asks whether any tag actually holds a member**, which only a real bind can
  produce. Empty holder sets left behind by early lookups no longer count as a bind.
- Behaviour for datapack authors is unchanged in kind: a genuinely empty or misspelled tag is still
  reported, on any reload where tags are bound (`/reload`, and every load after the first in a
  session). What is gone is the report against tags that were merely not bound yet.

### Fixed — the journal drew outside its own screen

`JournalScreen` had **no `ScrollView` and no scissor at all**. It measured its own height *while
drawing*, so scrolled content painted straight over the title and around the Back button. It now lays
the page out before drawing it, which is what makes both the measurement and the clipping possible.

Its **View Deeds** link was a hand-rolled rectangle rebuilt every frame and hit-tested by hand in
`mouseClicked` — clickable and nothing else: no keyboard, no focus, and invisible to the narrator. It
is a real widget now, which the UI acceptance bar requires.

### Fixed — smaller things the rewrite surfaced

- **The quest log's Abandon button was drawn squashed.** At 60×12 it was nine-slicing vanilla's
  200×20 sprite with 4px vertical borders, so two thirds of the button was border. There is now a
  compact button family drawn to work at that height.
- **Every toast had an empty icon slot.** All four drew their text at `x = 18`, which is vanilla's
  *icon gutter*; they now fill it, and start their text at 30 like vanilla's own.
- **Toasts ignored the notification-time accessibility setting.** All four hardcoded five seconds
  where vanilla multiplies by `ToastComponent.getNotificationDisplayTimeMultiplier()`.
- **A long toast title ran off the frame.** They now split and cross-fade at 125px, as vanilla does.
- **`ProjectToast.phaseLabel` was captured, stored, sent over the wire and never drawn**, so the
  toast for every phase of every project read identically. It is rendered.
- **The project menu threw away your scroll position** every time you contributed: the server pushes
  the whole menu again and the handler answered with a full `setScreen`. It refreshes in place.
- **The HUD's right-anchored corners lost their indent.** Every line was flushed to the right edge, so
  heading, quest and objective started in the same column and the hierarchy the indents exist to show
  was visible in two corners out of four.
- **`0xFFD24C` and `0xFFD24D`** were the same idea one blue-channel unit apart, in two different
  files. All ~24 raw ARGB literals are now named constants in `Palette`, and those two are one colour.
- **An objective's state was a colour and nothing else.** Green for done, grey for everything else —
  so "done", "waiting on a mod that is not installed" and "the villager this was about has died" were
  indistinguishable to anyone who cannot rely on colour, and the last two were indistinguishable to
  everybody. The sheets have carried a tick, a cross, a dash and an empty box since these textures
  existed and only two were ever drawn; all four are now blitted in the gutter each objective line was
  already indented by, so the states differ in shape as well as colour at no cost in layout.
- **`CardObjective.icon` was computed on the server, sent over the wire and never drawn.** An offer's
  objectives now show the item they are about, which answers "what is this asking for" before the
  sentence is read; the state glyph takes over once the quest is in progress.
- **Four `Palette` constants had no call sites at all** — `LORE`, `FILL_PORTRAIT`, `FILL_ROW_HOVER` and
  `FILL_SCRIM`, the last three superseded by `Panel.well`, `Panel.CardStyle.HOVERED` and vanilla's own
  `renderBackground`. Removed, and the last raw literal in the HUD (`0x80000000`) is named.
- **A structure marker was a skull.** `MarkerIcons` mapped `STRUCTURE` to the danger glyph, which is a
  guess about a fortress and simply false about trail ruins or a village — and either way it answers a
  question the player did not ask. The glyph is meant to say *what* the marker stands on; it is now the
  construction one, which is what every structure this can point at has in common. `BIOME` keeps the
  distance glyph: it reads as a dashed trail running off to an arrowhead, and a located biome is
  precisely a long walk in one direction.
- **A button label brightened on hover while the button behind it also changed.** Two signals for one
  event, and a coloured label on a dark button is not something Minecraft does; labels are vanilla's
  white, or vanilla's `#A0A0A0` when the control is disabled.

### Fixed — dying forgot everything

Every death, and every trip back from the End, silently reset a player's quest data: active quests,
completion history and cooldowns, titles, progression counters, the tracked quest and the villager
offers they had been shown. This has been true since 1.0.0, and the 1.4.3 note that a refusal
"survives dying" was wrong.

The cause was one line in `QuestCapabilityEvents`: the capability's optional was invalidated when
Forge removed the dying player, and `reviveCaps()` — which the clone handler correctly called — only
revives the provider, not the optional it hands out. `copyFrom` was correct and unit-tested, and was
never reached. `PlayerQuestDataProvider` now hands out a fresh optional after invalidation, and the
clone handler logs a warning if it ever finds nothing to copy again.

### Fixed — a quest stage that gained an objective crashed anyone still on it

`lost_child_2_deeper` gains an escort objective in this release. A player holding it from 1.4.x would
have crashed on login and on every tick after, because an active quest's progress list is sized once
when it is accepted and every reader indexes it by the live definition. Progress now pads itself to
the definition — the new objective simply appears at 0/1 — with one log line per quest id. The same
fix covers a pack author who adds an objective to a held quest under `/reload`.

Progress is positional: append new objectives to a live stage; do not insert one in the middle.
(`DATAPACK.md`)

### Changed — protocol

**Protocol 10 → 13. Client and server must both be updated.**

- `QuestCard.objectives` is now a list of the new `CardObjective` rather than pre-formatted
  sentences. The counts used to be baked into the text as a literal `"  (3/24)"`, which left the
  client with a string it had no business parsing; they are numbers now, which is what lets the
  progress bars and done/pending states exist.
- `QuestCard` gains `rewardIcons` and `difficulty`. Difficulty has been declared by quests since
  difficulty existed, set the currency payout, and was shown to nobody.
- `QuestLogEntry.objectives` changes the same way.
- `QuestMenuDataS2CPacket` gains `greeting`.

Then 11 → 12, for the guidance work:

- **`QuestGuidanceS2CPacket`** (new, S2C, one player) — the single place that player is being sent and
  which of their quests is sending them, or nothing. The quest is on the wire because the marker is not
  always about the quest the player pinned. An empty payload is a real message and not the absence of
  one: it is how a marker is taken away. The server only sends when the answer changes, so the steady
  state costs nothing.
- **`QuestTrackC2SPacket`** (new, C2S) — follow this quest, or stop following anything. Carries
  identifiers only; the server re-resolves against its own state and ignores a quest the player does not
  hold.
- `CardObjective.unavailable` becomes `CardObjective.state`, a four-valued enum. A boolean could say
  "on hold" but had no way to say "the villager this was about has died", so the two looked identical on
  screen. They are now drawn with different glyphs, which needs the wire to carry the difference.
- `QuestLogEntry` gains `tracked`, so the log can draw the pin on the right row.

Both new packets are **appended**. Ids in `QuestNetwork` are positional, so inserting anywhere above
renumbers every packet after it, and a client one build behind would decode a project contribution as a
toast.

Then 12 → 13, for the per-quest destinations:

- **`QuestGuidanceS2CPacket` carries a `GuidanceSnapshot`** — one `ActiveGuidance` per quest, plus the
  index of the one the marker stands on — where it carried a single optional target. The marker's
  identity travels as an **index into the list** rather than as a second copy of the record, so the
  beam and the row it belongs to can never disagree, and the wire does not carry a target twice. An
  index past the end decodes as "nothing marked" rather than throwing: it arrives over a network.
- **`GuidanceTarget` gains `lastKnown`**, appended. It is a different claim from `approximate` —
  "about 400 blocks" is about precision, "last seen 400 blocks away" is about age — and the tracker has
  worded them differently since before guidance existed. It arrived here when `TargetHint` was folded
  in, and `lastKnown` wins when a position is honestly both.
- **`QuestLogEntry.TargetHint` is gone**, and `QuestLogEntry` loses a component. It was a name and a
  `BlockPos` with **no dimension** — "an arrow across dimensions would be a lie" — and it could only
  ever name a *villager*, so a quest about an ancient city had nothing to put in it. `GuidanceTarget`
  answers the same question for places as well as people, with the dimension attached and now one per
  quest. Two answers to one question is how they drift apart.

The villager portrait deliberately did **not** cost a protocol field: the villager you are talking to
is by definition standing in front of you, so the client already has the entity and looks them up by
UUID.

### Compatibility — add-on API

Two additions, both `default` methods, so **add-ons keep compiling unchanged**:

- `QuestReward.previewIcons()` — item stacks the card may draw beside the reward text. Cosmetic only;
  `grant` remains the only thing that delivers a reward. Defaults to empty, which is the right answer
  for hearts, reputation and titles.
- `QuestObjective.icon()` — an item to draw beside an objective's line. Defaults to empty.

Then a third, also `default`:

- `QuestObjective.guidance(player, active, progress, level)` — where this objective wants the player to
  go right now, as an `Optional<GuidanceTarget>`. Defaults to empty, so an add-on's objective simply
  draws no marker until it chooses to answer. Three rules implementations must keep, documented on the
  method: answer empty once satisfied, answer empty rather than guess, and never search the world from
  it (it runs about once a second per player — anything as costly as `/locate` goes through
  `LocateCache`, which searches once and remembers across restarts).

This follows the pattern these interfaces already use for `isTriviallySatisfied` and
`unofferableReason`. Implemented for `ItemReward`, and for the item-naming objectives via a new
`ItemTarget.icon()` that represents a tag by its first member.

**One source-breaking change, on a record that has never shipped.** `CardObjective`'s `boolean
unavailable` is now a `CardObjective.State`. It is a network DTO introduced in this same unreleased
version, so nothing outside the mod can be holding it; an add-on that somehow constructs one replaces
`false` with `CardObjective.State.PENDING` and `true` with `State.UNAVAILABLE`.

**Six objective records gain a component**, each with a compatibility constructor in the shape the
record had before, so an add-on that builds one in code still compiles: `obtain_item`, `craft_item`,
`fish_item`, `kill_entity`, `break_block`, `place_block` and `item_delivery` all take
`Optional<SourceHint> source`. This is the same courtesy `ItemDeliveryObjective` was already given when
destinations were added.

**Two more source-breaking changes, both on records introduced in this same unreleased version**, so
nothing outside the mod can be holding either:

- `GuidanceTarget` gains a `boolean lastKnown` component. Every factory on it — `ofEntity`, both
  `ofPos` overloads, `withLabel` — keeps its signature and passes `false`, so only code that calls the
  canonical constructor is affected; `asLastKnown()` is the way to set it.
- `QuestLogEntry` loses its `Optional<TargetHint> target` component, and the nested `TargetHint` record
  is deleted. An add-on reading a quest's destination should read `GuidanceTarget` instead, which
  carries the dimension it never did.

**`TownsteadObjective` gains two `default` methods**, so add-on Townstead objectives keep compiling:
`guidance` (the village-or-resident answer described above) and `townsteadSubject`, which is how an
objective that is about a particular resident says so. An objective about the settlement as a whole
overrides neither.

### Added — config

- **`questTrackerStyle`** (`PANEL` / `SHADED`, default `PANEL`) — which background the HUD tracker
  draws. `questTrackerBackground` still decides whether there is one at all, so every existing config
  keeps exactly the meaning it had.
- **`highlightAllActiveQuests`** (default `false`) — restore the pre-1.5.0 outline-everything behaviour.
- **`guidanceSearchIntervalTicks`** (default `200`, range `20`–`24000`) — how long before the marker
  retries a world search that found nothing. A search that succeeds is remembered permanently on the
  objective, so this governs only the failed case.
- **`autoTrackNewQuests`** (default `true`) — accepting a quest follows it when nothing else is being
  followed. A **server** setting, because the server decides what to point you at.
- **`showQuestMarker`** (client, default `true`) — draw the world marker at all.
- **`questMarkerMaxDistance`** (client, default `256`, range `16`–`4096`) — how far away it is still
  drawn, so a beam does not stand on the horizon for a destination two thousand blocks away.
- **`easyQuestReputation`** / **`mediumQuestReputation`** / **`hardQuestReputation`** (defaults `2` /
  `4` / `7`, range `0`–`1000`) — what finishing a quest is worth to the village when the quest itself
  says nothing, in a new `[rewards.reputation]` block beside the currency bands they mirror. A quest
  that authors its own outcome still wins outright. Set all three to `0` for the behaviour they
  replace, where 252 of the 262 bundled quests were worth no standing at all.

- **`guidanceSearchesPerPass`** (default `1`, range `1`–`8`) — how many world searches one player's
  guidance pass may run. Needed because every quest now gets its own destination rather than only the
  marked one; a quest that does not get a turn is asked again next pass rather than recording a miss it
  never made.
- **`showQuestTargetCoordinates`** (client, default `true`) — append the destination's coordinates to
  the tracker line and the quest log's.
- **`showQuestLogDestination`** (client, default `true`) — show each quest's destination in the log at
  all. It never showed one.
- **`mapWaypoints`** (client, default `true`) — put quest destinations on JourneyMap and Xaero's
  Minimap, where either is installed.
- **`mapWaypointsFollowedOnly`** (client, default `false`) — reduce those to one, matching the beam.

All fourteen are documented in [CONFIG.md](CONFIG.md), along with a correction: `questTrackerMaxEntries`
was documented as defaulting to `3` and has defaulted to `5` since it existed.

### Added — translation keys

**57 new keys**, in both `en_us` and `pt_br` (2,834 → 2,891):

- `mcaquests.voice.<state>.<manner>` — 24 keys, the shipped villager voice.
- `mcaquests.tooltip.*` — 10 keys: accept, decline, complete, abandon, hearts, the two project buttons,
  and one per difficulty band.
- `mcaquests.toast.project_phase` — the project toast's title-and-phase line.
- `mcaquests.anchor.home_of` / `.workstation_of` — "Anna's home", where a destination used to be
  described as "their home" regardless of whose it was.
- `mcaquests.guidance.route_to`, `mcaquests.hud.target_approx`, `mcaquests.hud.other_dimension`,
  `mcaquests.marker.label`, `mcaquests.marker.label_approx` — the marker's own text, including the
  "about N blocks" form for a position that is a search result rather than a live reading, and the
  "in the Nether" form for a target that is not in this world.
- `mcaquests.button.track` / `.untrack`, `mcaquests.tooltip.track` / `.untrack`,
  `key.mcaquests.cycle_tracked` — following a quest.
- `mcaquests.hud.coords` — the single place X, Y and Z are formatted. Localisable, because not every
  language separates numbers with a comma.
- `mcaquests.hud.target_coords`, `.target_approx_coords`, `.target_last_known_coords`,
  `.other_dimension_coords` — the four destination lines with their coordinates appended. The
  four without them stay, for when `showQuestTargetCoordinates` is off.
- `mcaquests.guidance.your_bed` — what `sleep_or_rest` points at.
- `mcaquests.tooltip.copy_coords` / `.add_waypoint` and `mcaquests.message.coords_copied` /
  `.waypoint_added` — the quest log's two new buttons and what they say when pressed.

### Changed — dialogue

**Eight lines rewritten**, in both locales, because the quests behind them changed:

- `lost_child_2_deeper` — `offer`, `in_progress` and `ready` now say that the child is to be walked
  home, which the quest now asks for.
- `relations_letter_to_brother` — `title`, `offer`, `accept`, `in_progress` and `ready` no longer assert
  the gender of a villager MCA picks at random. The Portuguese for `relations_mend_the_quarrel` was
  corrected the same way, so the two sibling quests read alike in both locales.

Translators: these are eight existing keys whose English changed, not new keys, so they will not show up
as missing.

### Changed — bundled content

Seven quest files, no change to the totals (262 quests, 21 projects, 25 situations):

- `chains/aging_parent/3_last_walk` — the destination now names the parent, so the escort ends at their
  bed rather than the giver's.
- `chains/lost_child/2_deeper` — gains the escort home, and a deadline long enough for it.
- `adventurer/nether_relay`, `adventurer/trial_by_fire`, `chains/remedy_embers_and_wart` — blazes and
  nether wart carry `"source": {"structure": "minecraft:fortress"}`.
- `adventurer/drowned_ledger`, `adventurer/relic_beneath_the_well` — drowned, prismarine crystals and
  pottery sherds carry the ocean-ruin and trail-ruin structure tags.
- Eleven more files gain a `block` source for the fourteen objectives whose thing genuinely is a block:
  wheat, carrots, potatoes, sweet berries, quarry stone and iron ore, across the farmer, mason,
  toolsmith, cleric, unemployed, Townstead and chain content.

`adventurer/echoes_below` needs no hint: it already leads with an `enter_structure` objective, and
guidance follows the objectives in the order the pack declared them.

### Build — a jar that was never reobfuscated could be installed

A 1.5.0 development jar reached a mods folder having never been reobfuscated and died on the loading
screen: `NoSuchFieldError: UNKNOWN` from `QuestClientSetup`'s static keybinds, because
`InputConstants.UNKNOWN` is a name only a dev runtime knows. ForgeGradle reobfuscates *in place*, so
between `jar` and `reobfJar` the archive at `build/libs/mcaquests-<version>.jar` really is the
dev-mapped one; copying it by hand in that window produces a jar that looks entirely normal and then
fails the instant one of our classes touches Minecraft. An earlier copy out of the same window was
short a class outright, and hard-crashed the game at mixin-apply time on `ClientHighlightData`.

- **`gradlew installMod -PmodsDir=<mods folder>`** (or `$MCAQUESTS_MODS_DIR`) copies the finished jar,
  after reobfuscation and after the check below, so nobody has to copy `build/libs` by hand and race
  `reobfJar` for it. It warns, without deleting anything, if an older `mcaquests-*.jar` is still in
  the folder, since two of them is a duplicate-mod error rather than an upgrade.
- **`gradlew verifyReobfJar`** fails the build if the artifact names no Minecraft member by its SRG
  name, i.e. if it was never reobfuscated. `build` now depends on it, so a jar in that state cannot
  leave a completed build again.

### Documentation

- [DATAPACK.md](DATAPACK.md) — the Dialogue section said "Six states" where the code has had nine for
  some time; it now documents all nine and says when each is spoken. New **Shared voice pools** section
  for the `dialogue/` type. New **`source`** section: every field, what each one locates, why nothing is
  inferred, and what it costs. The location-anchor table gains `villager`, with the "whose bed?" rule
  and the load error that now enforces it.
- [CONFIG.md](CONFIG.md) — `questTrackerStyle` and `questTrackerBackground`, which was undocumented; the
  nine new keys above, including the new `[rewards.reputation]` block; a rewritten
  `highlightQuestTargets` row, since it no longer describes what the mod does; and
  `questTrackerMaxEntries`, documented as `3` while the code has always used `5`.
- [README.md](README.md) — the new interface, the villager voice, the marker, and
  `QuestObjective.guidance` in the extension-points bullet. "Building from source" told you to adjust an
  `org.gradle.java.home` pin that `gradle.properties` has not carried for some time; it now says to
  point `JAVA_HOME` at JDK 17, and documents `installMod` and why hand-copying `build/libs` mid-build is
  how you get a jar that dies on the loading screen.
- `RelativeCandidate`'s class javadoc claimed the gate, the binder, `matches` and the display name "all
  filter the same candidate list with the same predicate, so they cannot disagree". They filter the same
  list, but two of the seven statuses are positional and re-asking a positional predicate at a different
  instant is a different question. Corrected to say what the code does.
- `RegistryKind.tagsBound()`'s javadoc records why "the registry knows a tag name" is not the same
  question as "tags are bound", so the guard is not simplified back into the version that failed.
- [DATAPACK.md](DATAPACK.md) also gains the `nearest_village` vanilla fallback on the anchor example,
  a note on the `source` table's `anchor` row that it is how you point at a village (and why there is no
  separate `village` field), the eight objective types that moved onto the "already know where they are
  sending the player" list, and `/mcaquests debug waypoints` beside `/mcaquests debug guidance`.
- [README.md](README.md) and [CURSEFORGE.md](CURSEFORGE.md) — JourneyMap and Xaero's Minimap as
  optional integrations, with the version ranges, why neither is a compile dependency, and what happens
  to the waypoints when you uninstall this mod.
- Both docs carried **stale key counts** (README said 2,824, DATAPACK said 1,582, against an actual
  2,891). Corrected.

### Save compatibility

**Old saves load unchanged, and a save written by this version loads on 1.4.3.** Two things are new in
player data, both written only when they hold something and both absent-tolerant on read:

- `tracked` on the player's quest data — which quest they are following, as a quest id and a giver
  UUID. A player upgrading mid-quest simply follows nothing until the next quest they accept. A
  reference to a quest that is no longer active is ignored and never has to be tidied up, so nothing
  needs to run at the moment a quest completes, fails, is abandoned or vanishes in a datapack reload.
- Cached world-search results in an objective's own `progress.extra()` — the fortress a `source` or an
  `enter_structure` objective located, alongside the dimension it was found in, so a restart does not
  re-run `/locate` and a marker cannot survive a dimension change as a coordinate that means nothing.
  Downgrading leaves them as unread tags.
- Held quests whose definition gained objectives are padded on first read; nothing is written until
  the quest next saves.

### Tests

- `PanelGeometryTest` — the panel fits, stays centred and never inverts an edge, swept across every
  screen size and variant.
- `GuiTexturesExistTest` — every sprite constant matches the generator's manifest, nothing overlaps,
  and no nine-sliced sprite has an inset too large to leave a middle band.
- `VoicePoolsTest` — conditioned lines beat fallbacks, shadowing does not average, selection is
  deterministic, and no weight can make a line unreachable.
- `BuiltinVoicePoolsTest` — the shipped pools parse, cover every declared state, name only keys that
  exist in both locales, and each end in an unconditioned line.
- `QuestCardCodecTest` — round-trips the widened card, including the suspended, lost and iconless cases.
- `GuidanceCodecTest` — round-trips both guidance packets and both shapes of `GuidanceTarget`, draining
  the buffer each time. Covers entity id `0`, which a naive "0 means absent" encoding gets wrong, and an
  unknown `GuidanceKind` ordinal, which must decode as a generic place rather than drop the marker.
- `MarkerGeometryTest` — the fade is nothing inside the arrival radius and nothing past the draw
  distance, ramps at both ends rather than snapping, and never leaves `0..1` for any configured
  distance, including one set below the fade bands.
- `EscortDestinationOwnerTest` — the new load error fires on an escort sent to somebody else's bed, and
  stays quiet on the three shapes that are fine.
- `GuidanceCodecTest` also covers the quest identity now travelling with the marker, including that the
  same quest id from a different giver is a different quest.
- `BundledQuestReputationTest` — no bundled quest is worth no standing, and the pack never gates on
  standing it cannot produce.
- `RelativeCandidateIdentityTest` — the truth table for `matchesIdentity`: only `nearby` may differ from
  `matches`, and only by no longer asking where the person is standing.
- `GuidanceSelectionTest` — which quest takes the marker, and above all that a quest with nothing to
  say does not silence the ones that can. That regression could not be written as a test before,
  because the rule was tangled up in a walk over live server objects; moving it onto `GuidanceSnapshot`
  as a pure function over per-quest answers is what made it expressible.
- `ObjectiveGuidanceCoverageTest` — every registered objective type can say where it is sending the
  player, by reflection on the resolved method's declaring class rather than by scanning source. Its
  exceptions list holds one entry, `ftbq_complete_quest`, and a second test fails if that list ever
  names a type that no longer registers.
- `GuidanceTextTest` — the clipboard form, the last-known-beats-approximate rule, that every key the
  formatter can produce exists in `en_us`, and that each takes exactly the number of placeholders it is
  handed. Minecraft renders an unknown key as the key itself, so a typo would put a raw identifier on
  the HUD and nothing would throw.
- `NoMinimapStaticLinkTest` — no compiled class names a `journeymap.*` or `xaero.*` type, and nothing
  outside `compat/map/` reaches into it. Same byte-scan as the MCA and Townstead tripwires, and with no
  exemption list for the first half.
- `MapBindingProbeTest`, run by the new **`mapProbeTest`** Gradle task, replays both binding manifests
  against real jars in their own class loader:
  `./gradlew mapProbeTest -PjourneymapJar=... -PxaeroJar=...`. Either may be given alone. It unpacks
  JourneyMap's jar-in-jar API for itself — the outer jar carries none of `IClientAPI`, `Waypoint` or
  `WaypointFactory`, so probing it alone would pass while proving nothing.
- **`TestBootstrap` stopped depending on luck.** `Registries` and `BuiltInRegistries` each reach the
  other during class init, and only one entry order survives: from `BuiltInRegistries` it works, from
  `Registries` every field is still null and it dies with a bare `NullPointerException`. Whichever test
  class happened to touch a registry first therefore decided whether the whole worker ran — so several
  suites, including `GuidanceCodecTest`, passed in the full run and failed when run on their own. The
  bootstrap helper now enters from the side that survives.
- `PlayerQuestDataProviderTest` — an invalidated provider hands out a live optional over the same data.
- `ActiveQuestReconcileTest` — a one-entry progress list survives a two-objective definition, including
  the bundled `lost_child_2_deeper`.

## [1.4.3] - 2026-09-01

Two reports, one cause: the quest offer menu was recomputed from scratch every time it opened, never
remembered, and never checked against the world it described.

### Fixed — declining a quest now declines it

**"When you hit decline, it changes the context/story of every quest of that villager, but the three
quests remain the same, so it doesn't actually decline the quest."**

Both halves of that were true, and both came from the same gap. The client sent a real decision; the
server dropped it and re-rendered a menu recomputed from a seed that nothing about the refusal had
changed, so the same three quests came straight back. And because offer dialogue was resolved through
`QuestDialogueHooks` once per card per *render*, reopening the menu made a villager re-voice all three
offers — with MCA: Conversations installed, that is a whole new conversation about quests you had already
read.

A villager's offers are now **drawn once and remembered**, saved with the player's quest data:

- Reopening the menu inside the refresh window shows the same quests, the same numbers and the same
  words. Offer dialogue is voiced once, on the server thread, when the set is drawn.
- Declining removes one card and refills one card. The others do not move — not their identity, not their
  template values, not their dialogue. (`WeightedPicker` draws sequentially from a shrinking pool, so
  re-running selection with the declined quest filtered out would have replaced the entire menu.)
- The refusal survives closing the menu, relogging, dying, changing dimension and restarting the server.
- Declining is **free**: no hearts, no reputation, no failure, no effect on completion counts. Declining a
  situation offer refuses it for you alone and never resolves, fails or cancels it for anyone else.
- The villager finally says the quest's own `decline` line, which every shipped quest has always written
  and which the mod had never once displayed.
- A declined quest becomes offerable again when the villager's offers next refresh, or after
  `declineCooldownTicks` if a server owner sets one.

Declining records its own `DECLINED` outcome, so a pack can branch on it with the new
`mcaquests:quest_declined` condition — "if they turned this down, offer the softer version instead" — and
add-ons can react to the new `QuestDeclinedEvent`.

### Fixed — no more letters to siblings who do not exist

**"Sometimes there are family quests (I got the *1 paper to a sibling*) when the villager doesn't have
family (or at least a sibling in this case)."**

`relations_letter_to_brother` *was* gated: `related_villager_status sibling same_village`. The gate passed
anyway, because it asked one question and the objective asked another.

- The gate asked "is there a sibling on this village's resident roll?" — and **MCA never takes the dead
  off that roll**. `Village.residentNames` is only pruned when a villager changes village or an admin
  command removes them, never on death.
- The objective then called for "the first sibling in list order, preferring a loaded one", with no status
  filter, no deceased filter and no existence filter at all. A different sibling entirely.

`McaCompat`'s own javadoc claimed the two could never disagree. They could: only `any` and `grandparent`
shared the relation walk, and the other four relations re-derived their own list inline, skipping even the
self/nil/duplicate cleaning.

There is now **one predicate**. `McaCompat.relativeCandidates` walks the family tree once and reads the
village rolls once for the whole list, and the condition gate, the offer-time check, the accept-time
binder, `matches` and the display name are all filters over it. The statuses were tightened with it:

- **`same_village`** now requires the relative to be alive, not merely on the roll. This is the reported
  bug, and it is a behaviour change datapack authors should know about: the condition matches less often
  than it used to, and correctly so.
- **`dead`** excludes the two deceased ancestors MCA invents for every villager it spawns. A villager the
  game made up to pad a family tree was never alive, so mourning them is not a thing.
- **`alive`** and **`nearby`** exclude those invented ancestors and player nodes too.
- **`reachable`** is new: a real person a quest can send you to.
- **`any_known`** is new: the old unfiltered behaviour, for a pack that deliberately wants it.

A villager target now declares which of those it will accept, with `require`, defaulting to `reachable` —
so a pack that has never heard of the field gets the fix for free, and one that deliberately targets the
dead or the missing has to say so. Nothing is offered unless somebody satisfies it, and **accept asks
again**, because a relative can die between the menu opening and the button being clicked.

### Fixed — content that named people it had not established existed

- **`mcaquests:cure_the_infected`** asked the giver to cure "a relative of whoever is talking" while the
  situation instance already knew exactly who was infected. It uses the new `situation_focus` target.
- **`lost_child/2_deeper`** and **`lost_survey_party`** had a `mode: family` objective and **no conditions
  at all**. Both now gate on the relation they select.
- **`relations_widow_memorial`** could deliver its memorial poppies to the dead spouse it commemorates.
  Its target requires a reachable relative.
- **`townstead_names_in_the_family_book`** gated only on `is_family_member`, which asks how the *player*
  is related to the giver and says nothing about whether the giver has a findable relative.
- Every remaining `mode: family` target in the bundled pack now states its `require` outright, so the
  content is readable without knowing what the code defaults to.

### Fixed — situation offers skipped the entire eligibility chain

Situation offers were appended to the offer pool *after* the static filter chain had run, so they never
passed cooldowns, repeat rules, period completion, the Townstead content gate or the already-satisfied
check. That is how two shipped situations carried an ungated family objective for several releases. There
is now one chain, `OfferFilters`, used by the menu, by situation offers, and by `/mcaquests debug quest` —
which had kept its own copy of the chain and had already drifted out of step with the menu it described.

Situation JSON also had **no cross-reference validation of any kind** until now.

### Fixed — other gates that were not gating

- **A quest whose bound villager died sat in the log forever at 0/1.** It now says so, through the same
  suspension channel Townstead objectives use: a reason line instead of a counter, the deadline stopped,
  the quest still abandonable, and it resumes if they come back.
- **A situation's `failure` and `cleared` outcomes were parsed and discarded.** Both resolution paths
  passed a literal `null` player and both branches required one, so every `"failure": {"reputation": -10}`
  in the shipped pack was dead JSON. They reach the recorded participants now.
- **`find_missing_child` opened when a spouse went missing.** Its trigger says `"relation": "child"`;
  `MissingKinTrigger` read that field out of the JSON and ignored it.
- **`VillagerDeathTrigger.relation`** was likewise parsed and ignored, its javadoc claiming a filter "at
  offer eligibility" that had no call site anywhere. It has one now.
- **`is_family_member` rejected `spouse`** — not by design, but because `McaCompat.isFamilyOfPlayer` had
  no branch for it, so one condition hard-errored on a value its sibling accepted silently.
- **A project's `conditions` and the `maxConcurrentProjectsPerScope` cap** were not consulted when
  deciding whether to offer a *new* project. Both are now. A project already under way is deliberately
  exempt from both: hiding it would strand contributions players had already made.

### Added — controls that used to do nothing

Six config keys were declared, written into every server's TOML, documented in `CONFIG.md` with a
description of what they did, and read by nothing at all. All six are live. See
[CONFIG.md](CONFIG.md).

- **`offerRefreshTicks`** controls how long a villager keeps the same offers. The cadence had been
  hardcoded to one Minecraft day. It is now counted on the monotonic game clock rather than the world
  clock, so sleeping through a night no longer rerolls every villager in the village.
- **`enableDefaultQuestPack`** skips this mod's own bundled quests, projects, situations, titles and tier
  ladders. A datapack that *overrides* a bundled file keeps its override.
- **`defaultQuestCooldownTicks`** applies to a quest that states no `cooldown_ticks`. The effective
  default came from a hardcoded `24000`, so a server owner who set a week got a day.
- **`requireOriginalVillagerForTurnIn`** decides what a quest that states no `turn_in.mode` means — which
  is what `CONFIG.md` always said it did. At its default of `true` nothing changes.
- **`maxConcurrentProjectsPerScope`** caps how many projects one village can have running.
- **`compat.townstead.pollIntervalTicks`** gates the Townstead objective pass it had always claimed to
  share. At its default of 20 that pass is unchanged.

Two keys are new: **`declineCooldownTicks`** (default `0` — the refusal lasts until the villager's offers
next refresh) and **`declineRefillsSlot`** (default `true`).

Three dialogue states were parsed and never spoken:

- **`decline`** now is, on declining.
- **`cooldown`** and **`locked`** are shown when a villager has nothing to offer, so "I do not need
  anything right now" can become "you did that yesterday" or "not until you have done something else
  first". Rendered as an informational card under the existing no-quests state, so no protocol change was
  needed.

And **`sponsor.required_count`**, which described itself as "informational/UX" and was shown to nobody, is
on the project card when a project wants more than one sponsor.

### Added — the loader tells pack authors what the runtime is withholding

`TargetGateValidator` refuses a `mode: family` target whose `require` asserts the villager can be found
while nothing in the definition's conditions establishes that one does. The message names the file, the
objective index, the relation, and the exact block to add.

It is careful about what it will *not* claim. A leaf inside `any_of` establishes nothing, because it may
not be the branch taken. A narrower gate covers a broader target — proving a sibling exists proves a
member of `any` exists — but never the reverse, and `grandparent` covers neither. An `is_family_member`
gate does not count. And a contradiction between gate and target is only reported for a relation a
villager can have one of, because a giver may perfectly well have one dead sibling and another alive next
door.

`StructureTarget` and `BiomeTarget` can now be asked whether a running level knows what they name. A
mistyped id parses cleanly — both live in datapack-driven dynamic registries that do not exist at load
time — and then matches nothing for the rest of the save; such a quest is no longer offered. `BiomeTarget`
also gained its first `validate()`, so `{"biome": {}}` is reported rather than parsed into a target that
can never match. `LocationAnchor` refuses a `home_village` destination on a giver who has no home village.
`ProjectObjective` gained a `validate()` hook, which it had never had despite the stakes being higher than
on the quest side: an unfinishable quest strands one player, an unfinishable project phase strands a
village. And `/mcaquests validate` now reports `mcaquests`-namespaced translation keys with nothing behind
them.

### Added — observability

`/mcaquests debug offers` prints the offer set a villager is holding for you: what was drawn, when, how
long until it rerolls, and what you have already turned down. `/mcaquests debug offers reroll` discards it.
This is the observability that would have made the decline report a five-minute diagnosis.

### Changed — breaking for third-party datapacks

**A quest with a `mode: family` objective and no matching gate is now reported at load.** For this release
it is a **warning**, and a hard error only under `strictJsonValidation`; a future release will promote it.
The bundled pack is held to the strict standard at build time, because a player cannot fix a broken
built-in.

If your pack is affected, the message tells you exactly what to add — for a target selecting the giver's
sibling:

```json
"conditions": { "type": "mcaquests:related_villager_status", "relation": "sibling", "status": "same_village" }
```

Alternatively, state the intent on the target instead: `"require": "missing"`, `"require": "dead"` or
`"require": "any_known"` all assert nothing that needs establishing.

**`related_villager_status status: same_village` matches less often**, because it no longer counts
relatives who have died. That is the fix, but it will make some quests appear less than they used to.

### Compatibility

Source-breaking changes for add-ons that build these types in code. Datapacks are unaffected — every new
field is optional with a safe default.

- **`VillagerTarget`** gained a fifth component, `Optional<String> require`. The four-argument constructor
  is kept, so `new VillagerTarget(mode, profession, relation, uuid)` still compiles and means "the safe
  default".
- **`VillagerTargeted` now extends `QuestObjective`.** Every implementor in the mod already implemented
  both; an add-on that implemented `VillagerTargeted` alone must add `QuestObjective`, which it needed to
  be registered anyway. This is what lets all seven villager-targeted objectives inherit the offer-time
  and target-lost checks rather than copying them.
- **`RepeatRule`**'s `int cooldownTicks` component became `Optional<Integer> declaredCooldownTicks`, and
  **`TurnInSpec`**'s `TurnInMode mode` became `Optional<TurnInMode> declaredMode`. Both keep a
  convenience constructor taking the old shape, and both keep the old accessor name as a derived method —
  `repeat.cooldownTicks()` and `turnIn.mode()` are unchanged for readers. The Optional exists only to tell
  "the author wrote nothing" from "the author wrote the default", which is what makes the two config keys
  above possible.
- **`FailureSpec`** gained `fail_on_target_lost` (default `false`), with the old constructor kept.
- **`QuestObjective`** gained `unofferableReason(QuestContext)`, defaulting to empty, so existing objective
  types are unaffected.
- **`QuestFailedEvent.Reason`** gained `TARGET_LOST`.
- **`QuestHistory.Outcome`** gained `DECLINED`. It flows through the existing `outcomes` /
  `outcomes_by_giver` NBT, whose keys already carry the outcome name, so **the save format does not
  change**.
- **New API:** `QuestDeclinedEvent`, `RelativeCandidate`, `McaCompat.relativeCandidates`,
  `McaCompat.describeVillager`, and a `findGiverRelative` overload taking a required status.

### Save compatibility

`PlayerQuestData` gains an `offers` compound. An absent one loads as an empty store, so a pre-1.4.3 save
simply draws fresh offers on the next villager interaction. Active quests, history, titles, standing,
projects and situations are untouched. The network protocol is unchanged at version `10`.

### Localization

New keys in both shipped locales: the decline confirmation, the two target-lost suspension reasons, the
three unofferable reasons, the accept-refused line, the situation-focus target name, and the sponsor count
label.

## [1.4.2] - 2026-08-28

Three ways a quest could go quiet without saying why.

### Fixed

- **Ten periodic Townstead quests declared no `READ_CALENDAR` gate.** Every `townstead_commission_*`
  quest plus `townstead_day_off_means_day_off` and `townstead_lanterns_for_the_departed` repeats on a
  Townstead calendar period, but their `townstead_available` conditions never asked for the
  capability that reads the calendar. On any install without it they fell back to a raw tick cooldown
  — a silently different quest, which is the exact case `checkPeriodRepeat` was written to catch and
  had been reporting on every load. The capability is now declared where it is used.

- **A profession track that read as non-progressive was cached for the rest of the run.** Townstead
  resolves a profession against its data-driven registry *before* its built-in enum, so a query that
  lands before that registry is populated reports "no progression" for a trade that has one.
  `TownsteadHandles.TRACKS` had no eviction and no invalidation, so one unlucky lookup became
  permanent and the quests gated on it stayed hidden with nothing further in the log. Only
  progressive tracks are cached now; a negative answer is re-derived, which costs a single reflective
  call because the threshold bisection only ever runs on the progressive path.

- **Template tag validation could not tell an unknown tag from an unbound one.** `RegistryKind`
  treated `BuiltInRegistries` as fully known at datapack-load time, which is true of ids and false of
  tags — tags are datapack content and are bound only when a reload finishes. Until then every tag
  reads empty, which is how `minecraft:fishes`, a vanilla tag with six items in it, was reported as
  "empty or unknown" on `template_fisherman_catch`. `RegistryKind.tagsBound()` now gates the check,
  so it reports only when it can actually tell.

## [1.4.1] - 2026-08-27

### Fixed — three Townstead quests could never be finished

**MCA: Quests 1.4.0 shipped quests that were impossible.** Townstead answers a progression query for
*every* profession, handing back a zero/default track for the ones it has no progression for. This mod
could not tell that apart from a real track, so it offered a fisherman 120 profession XP that no
Townstead 0.7.6 work task ever awards. The quest parsed, validated, was offered, was accepted — and
then waited forever. Nothing in the JSON was wrong; only the running world could have said so.

Three quests were affected, and four more paid a reward that silently did nothing:

- **`townstead_deep_water_days`** now asks for a real day's fishing — 12 cod or salmon, two observed
  work shifts, and a level-2 dock — instead of fisherman XP. Title and hard reward band unchanged.
- **`townstead_the_master_tanner`** now asks for three completed work shifts, 32 leather delivered into
  the giver's inventory, and a registered leatherworker workplace. It is still a once-only capstone, but
  it no longer calls a numerical Townstead tier "master".
- **`townstead_master_of_the_trade`** is gated on the new progression-track condition and offered only
  by farmers, shepherds and butchers — the three trades Townstead 0.7.6 actually has progression for.
  A datapack that supplies a real fisherman track makes fisherman content eligible again with no code
  change here.
- **`dockside_catch`, `mend_the_nets`, `leatherworkers_order`, `tanned_and_ready`** no longer pay
  profession XP that could not be awarded. They pay +6 ordinary XP and a Townstead reaction instead.
- **`townstead_master_artisan`** (situation) requires a provably reachable tier-3 track and is offered
  only by those same three trades.
- **`townstead_a_working_village`** (project) lists the three supported trades as its guaranteed
  workforce baseline. The objective itself now counts *any* resident whose loaded track can really reach
  the tier, so a pack that adds one gets it counted without editing the JSON.

The dialogue for the three rebuilt quests was rewritten to match what they now ask for. Their titles are
unchanged, so a quest already in a journal is still recognisable.

### Fixed — other gates that were not gating

- **A situation's `conditions` block did nothing.** `SituationOffer` accepted one in the JSON and threw
  it away, so every `townstead_available` gate written into a shipped situation read like a gate and was
  not one. Offer conditions are now parsed, carried onto the derived quest, and tested against the
  candidate giver. A situation still *opens* on its signal; conditions decide who is allowed to ask.
- **`compat.townstead.contentEnabled` only ever hid situations**, despite promising to hide the quests
  and projects too. It now does what it says.
- **A datapack-defined title was pinned to English.** `Titles.displayName` returned the definition's
  `name` as a literal, so the Portuguese entry for every bundled title was unreachable. It now resolves
  the translation with the definition's name as the fallback, which leaves a pack that ships a name and
  no lang file working exactly as before.
- **Dispatched codecs built with `RecordCodecBuilder.create(...).flatXmap(...)`** are not
  `MapCodecCodec`s, so DataFixerUpper looked for their fields under a nested `value` key instead of
  inline beside `type` — and `optionalFieldOf` swallowed the mismatch without a word. `mood`,
  `townstead_value`, `townstead_profession_progress`, `townstead_spirit_progress`,
  `giver_distance_from_village`, `health_below`, `infected` and `is_family_member` were all affected.
- **Validator findings were counted but never printed.** Everything `QuestDataLoader` reported before the
  cross-reference validators logged as it went; the validators appended straight to the list, so their
  errors were summarised as "with 1 error(s)" and never shown.

### Fixed — quest cards showed internal ids instead of sentences

**A quest asking a villager to stay at work read "Keep villager.schedule.currentActivity eq work for
30 seconds".** A query path, an operator id and an enum constant, in a line meant for someone playing
the game — and because the result was long it also overflowed the offer card and was cut off mid-word,
so the objective was not merely ugly but partly unreadable.

Every Townstead description had the same shape. The rest of the mod had used a display-name helper for
this since 0.5.0; the Townstead surface simply never did. All of them now go through one vocabulary:

- **Objectives** — `townstead_state`, `townstead_change`, `townstead_schedule_streak`,
  `townstead_building_registered`, `townstead_spirit_progress`, `townstead_profession_progress`.
- **Conditions** — `townstead_value`, `townstead_building`, `townstead_spirit`, `townstead_skill`,
  `townstead_profession_track`.
- **Rewards** — `townstead_needs`, `townstead_profession_xp`, `townstead_skill`.
- **Project objectives** — building and spirit goals.
- **Context lines** — trade, schedule, village character, shifts and the anchored building.
- **Suspension reasons** — the trade a paused profession objective names.

"Keep them working for 30 seconds". "End with their hunger at least 55". "Get 1 dock built (tier 2 or
better)". "Requires: the season is winter".

An id nobody has curated — a spirit from a third-party pack, a building family this mod has never heard
of — falls back to a humanised form of its own name rather than the raw id, so nothing is ever shown
raw even where nobody has written a translation.

Three sentences were also wrong independently of the ids: a spirit goal with no named spirit rendered a
trailing space where the spirit should have been, a one-second hold read "for 1 seconds", and a boolean
comparison read "whether they are on schedule at yes" — now "Keep them on schedule".

### Fixed — long lines were cut off on every card screen

The quest menu, the quest log and the project menu all wrapped their **dialogue** and drew their
**objective and reward lines unwrapped**, straight into a scissor rectangle exactly one card wide.
Anything longer than the card was silently cut off mid-word. It surfaced through the raw-id bug above,
but the length was the trigger and not the cause: any datapack whose objective ran a little long had
always been unreadable, with no ellipsis and no way to see the rest.

All three now wrap, with continuation lines indented under the bullet so a wrapped objective still
reads as one item. The two scrolling screens **count the wrapped rows** when sizing a card, because
they position their buttons from that height and a line counted as one row while drawn as three would
have put the Accept button on top of the text.

### Added — the display vocabulary

The display vocabulary above: needs, shift activities, seasons, life stages, village spirits and
classifications, building families, comparison words, and — for the first time — **profession names**.
Those had never had curated entries at all, so `talk to a farmer` fell back to the humanised English
path on every locale; a fully translated Portuguese quest still said "Farmer".

### Added — Life of the Town: 90 new definitions

**The town is now the protagonist.** With Townstead installed, a quest observes or affects a real need,
shift, season, workplace, life stage, profession track or village character rather than hiding an
ordinary fetch quest behind a condition. Without it, the release is still substantial on its own.

- **72 new personal quests** — 262 total, of which 73 are Townstead. Nine four-stage arcs and 36
  standalones.
- **8 new village projects** — 21 total.
- **10 new living-village situations** — 25 total.
- **7 new titles**, granted by the major arc finales.

**Six Townstead arcs.** *Seasons of the Soil* is a year with one farmer, gated on the loaded calendar's
own seasons. *Harbor of Hands* takes a dock from wet stones to deep water. *Wool and Winter* runs a
pasture from its first fence to a shepherd who has earned the word. *Smokehouse Legacy* builds a
workplace and a trade in it. *The Apprenticeship Pact* names no profession at all — it binds whichever
supported trade the giver actually practises. *A Village with a Name* grows an anonymous settlement into
a civic identity.

**Three core arcs, with no Townstead anywhere.** *The Broken Road* surveys, clears, builds and finally
walks a route between two real MCA villages. *The Ashen Remedy* turns curing into an expedition and a
relationship. *The Bell at Dawn* prepares a village for a raid nobody can promise will come.

**Eight identity commissions**, one per Townstead spirit with a demonstrable building contributor in
0.7.6. Nothing bundled asks for `magical`, `spiritual`, `mining` or `natural`, because no loaded building
contributes to them and a goal nothing can reach is a quest that waits forever.

### Added — new mechanics

- **`mcaquests:townstead_schedule_streak`** counts *whole shifts a villager completed*, across days,
  logouts and restarts. This is what "help them through a week at the forge" should mean; a long
  `hold_ticks` could only fake it by asking the player to stand and watch. A finished shift ends
  **credited, missed, or unknown** — unknown being the one that makes it honest, because a villager who
  was unloaded for most of a shift is evidence of nothing either way.
- **`mcaquests:townstead_profession_track`** proves a profession goal is reachable in the *loaded*
  registry before the quest is offered. Deliberately not a whitelist: Townstead supports datapack-provided
  progression, so a pack that supplies a real fisherman track makes fisherman content eligible.
- **Two new location anchors.** `townstead_building` anchors at a registered building of a named family
  and tier; `nearest_other_village` finds the next MCA village along, never the giver's own. Both are
  **frozen at acceptance** — they are choices among several valid answers, and a choice re-made every
  second is not a destination. Two objectives in one quest that ask for the same thing are guaranteed the
  same building.
- **`deliver_to_villager` takes a `destination`.** Set it to `townstead_villager_inventory` and the goods
  go into the recipient's own inventory instead of vanishing. All-or-nothing: capacity is simulated before
  a single item leaves the player, a full recipient refuses rather than swallowing half a stack, and a
  replayed packet cannot pay twice.
- **Calendar-relative repeats.** `"repeat": {"type": "period", "period": "season"}` means once a season
  *on this server*: a fixed tick cooldown cannot, because a Townstead season may be three days or thirty.
  Custom calendar profiles are authoritative — nothing assumes four seasons, seven-day weeks or a fixed
  year length. When the calendar cannot be read, `fallback_cooldown_ticks` holds the quest instead.
- **Resident wellbeing gained `thirst_min` and `minimum_loaded_fraction`**, on both the personal objective
  and the project one. An unloaded population is no longer counted as a healthy one.
- **Offer groups.** `offer_group` on a quest names a *kind* — a need, a shift, a season, an adventure —
  and the offer menu takes at most one from each group before allowing seconds. With three slots and a
  catalogue this size, plain weighted selection regularly filled all three with variations of "someone is
  hungry". Priority still wins, and an ungrouped quest behaves exactly as it always did.

### Added — five new situation triggers

- **`townstead_calendar_transition`** (`week` / `season` / `year`) and **`townstead_life_transition`**
  (`canonical_stage` / `life_stage` / `senior`) fire on a crossing rather than a state. Prefer
  `canonical_stage`: it resolves the stage through the root's own `presentsAs` value, so a custom root
  whose adult stage is called "butterfly" still produces a coming-of-age signal.
- **`townstead_schedule_disruption`** fires when enough of a village has been off its own routine for
  long enough, with a recovery threshold well below the one that opened it so a village on the boundary
  cannot flicker a situation in and out.
- **`villager_stranded`** and **`hostiles_near_home`** contain no Townstead at all and work on a plain
  MCA install. Both search a small box around a bed or village centre rather than sweeping the world.
- **`townstead_spirit`** gained `from_classification`, `to_classification` and `transition_only`, so a
  definition can ask "has this village become a **blend**" rather than only "which spirit went up".
  Without those fields it behaves exactly as before.

**A first sighting never fires.** Baselines are seeded silently, so installing this update on an existing
world does not greet the player with a backlog of seasons that already happened, and neither a restart,
a chunk reload nor a `/reload` replays one.

### Added — two new Townstead capabilities

`READ_PROFESSION_SPEC` reads the progression *track* behind a profession — how many tiers exist, what the
XP ceiling is, whether it advances at all. `READ_SKILL_REGISTRY` proves a skill id exists before a
condition tests it or a reward tries to teach it. Both degrade independently of everything else: a
Townstead that can no longer be written to still answers "can this trade advance?", which is what decides
whether content is *offered*.

Bundled content declares **zero** skill ids — Townstead 0.7.6 has a skill registry and bundles no skill
definitions. The validation exists so a third-party pack's typo fails loudly instead of silently mutating
nothing.

### Added — achievability validation

`/mcaquests validate` now reports what the *running* Townstead cannot deliver: profession tiers and XP the
loaded track cannot reach, spirit ids the registry does not know, skill ids that do not exist, objectives
that read a capability their quest never declared, calendar-period repeats with no calendar gate, hard
quests whose every objective is carrying something, and objectives within one quest that read identically.
Findings are warnings, because a registry can change under a running server. They are also logged once at
server start and after a reload, so an operator hears about it without running a command.

Bundled content is held to a stricter standard at build time: a player cannot fix a broken built-in, so it
must never ship.

### Added — four content tags

`mcaquests:trail_ruins` and `mcaquests:ocean_ruins` (structures), `mcaquests:pottery_sherds` (items, all
twenty vanilla sherds), and `mcaquests:common_undead` (entity types — the zombie- and skeleton-family
enemies that actually spawn around a village, with no Nether-only mobs and no bosses).

### Changed

- **Config: `compat.townstead.content` sub-toggles.** `needsAndSchedules`, `professions`,
  `calendarAndLife`, `spiritAndBuildings`, `projects` and `situations`, all default `true` and all
  subordinate to `contentEnabled`. "Townstead content" is not one thing, and a server that wants the needs
  quests but not the civic identity ones previously had to take all of it or none. See **[CONFIG.md](CONFIG.md)**.
- **Quest cards say more, and only about what the quest reads.** New context lines cover the season and
  day, shifts worked out of shifts required, the frozen building a quest is anchored at, and how far a
  trade can actually go next to where the villager is in it. The needs line gained thirst — a Townstead
  villager can be perfectly fed and still going down from it.
- **`TownsteadTarget` gained `recipient`**, which resolves exactly as `bound` does. It exists because
  writing `"target": "bound"` on a delivery destination reads like an implementation detail while
  `"recipient"` says what the author means.
- **Building family names are normalised in one place.** MCA: Quests has shipped `butcher_shop` since
  1.4.0 while Townstead 0.7.6 contributes spirit under `butcher`; a condition normalising one way and an
  anchor the other would disagree about the same building, and the symptom — a quest insisting the village
  has no butcher while you stand in front of one — would be almost impossible to diagnose.
- **914 new translation keys** in each of English and Brazilian Portuguese (2,824 per locale in total),
  plus 34 reworded, covering every new quest, project phase, situation, title, objective description,
  context line, unavailable reason and display name.

### Compatibility

- **No save migration.** Every new NBT key is optional on read, frozen building anchors carry a schema
  version so a later release can add fields, and a period-history entry sits alongside the existing
  completion counters rather than replacing them.
- **No `format_version` bump.** Every new datapack field has a default, old repeat rules decode
  unchanged, old `deliver_to_villager` definitions keep consuming on hand-over, and a quest without an
  `offer_group` selects exactly as it always did.
- **Source-breaking for add-ons that implement `TownsteadBridge` directly.** The interface gained
  `professionTrack(String)`, `isKnownSkill(ResourceLocation)` and `knownSkillIds()`. An implementation
  can return `TownsteadProfessionTrackView.none(id)`, `false` and `Set.of()` to keep compiling.
  `SignalContext`, `LocationAnchor`, `OfferShaping`, `RepeatRule`, `SituationOffer`,
  `DeliverToVillagerObjective`, `TownsteadHealthyResidentsObjective` and
  `TownsteadResidentWellbeingProjectObjective` all gained record components; each keeps a constructor at
  its previous arity, so calling code compiles unchanged.
- **`townstead_healthy_residents` and `townstead_resident_wellbeing_project` complete less often than
  before** in one specific case: a village whose residents are mostly unloaded no longer counts as
  healthy. That is the bug being fixed, but it is a behaviour change for a datapack that relied on the
  old reading.
- **`townstead_profession_progress` now needs `READ_PROFESSION_SPEC`** and suspends without it. On a
  Townstead too old to expose the progression spec, these objectives pause with their progress intact
  rather than waiting on a goal nothing can verify.
- **No network protocol bump.** `offer_group` is server-only and the new context lines travel as the
  existing component list.

## [1.4.0] - 2026-08-25

### Added — Townstead integration (optional)

**[Townstead](https://www.curseforge.com/minecraft/mc-mods/townstead) gives MCA villagers needs, shifts,
professions, skills and ancestry, and gives villages a character of their own. With it installed, all of
that becomes something a quest can be about.** Feed a farmer who has not eaten since the fields flooded
and watch Townstead's own simulation register the meal. Hold someone to their rest through the night.
Take an apprentice to master of their trade. Raise a dock. Keep a whole village fed through winter.
Twenty-five quests, five village projects and seven situations ship with it, and the whole surface is
open to datapacks: **five conditions, six objectives, four project objectives, four rewards, five
situation triggers and a delivery destination**. Entirely optional — see
**[TOWNSTEAD.md](TOWNSTEAD.md)**.

- **Bread you hand over actually arrives.** `mcaquests:item_delivery` takes a new `destination`; set it
  to `townstead_villager_inventory` and the goods go **into that villager's inventory**, where Townstead
  lets them be eaten and used, instead of being destroyed on hand-over. The transfer is
  all-or-nothing — a turn-in that will not fit is refused with a message rather than half-completing,
  and the goods are never taken twice. The default, `consume`, is what every existing pack already does.
- **Conditions** — `mcaquests:townstead_available`, `townstead_value`, `townstead_building`,
  `townstead_spirit`, `townstead_skill`.
- **Objectives** — `mcaquests:townstead_state`, `townstead_change`, `townstead_profession_progress`,
  `townstead_building_registered`, `townstead_spirit_progress`, `townstead_healthy_residents`.
- **Project objectives** — `mcaquests:townstead_building_project`, `townstead_spirit_project`,
  `townstead_workforce_project`, `townstead_resident_wellbeing_project`. These are the first **polled**
  project objectives: they read village state on a sweep rather than banking a donation, so they
  progress — and regress — with the village itself.
- **Rewards** — `mcaquests:townstead_needs`, `townstead_profession_xp`, `townstead_skill`,
  `townstead_reaction`.
- **Situation triggers** — `mcaquests:townstead_need`, `townstead_collapse`,
  `townstead_profession_tier`, `townstead_spirit`, `townstead_building`.
- **One query language across all of it.** A `source` (`villager`, `calendar`, `building`, `spirit`,
  `root`, `gene`), a dot `path`, an `operator` and a `value`, with a `missing` answer that defaults to
  **false** so an unreadable value makes content *ineligible* rather than accidentally satisfied.
  Regexes are compiled at load, so a broken one fails the reload rather than a quest.
- **Baselines are frozen when the quest is accepted**, not read fresh on every check, so "raise their
  hunger by 40" means forty from where they were when you took the job. Stored with the quest, which is
  what lets one survive Townstead being absent without silently re-basing itself.
- **New commands.** `/mcaquests compat townstead status` reports the detected version and which of the
  thirteen capabilities bound; `probe` exercises each one for real; `snapshot` prints a nearby
  villager's state **using the exact paths a condition takes**, so its output pastes straight into a
  datapack.
- Network protocol bumped to `10`.

### Added — quests suspend instead of failing

**Removing a mod should not destroy the work you have already done.** A quest whose objectives need
Townstead now *suspends* when Townstead is absent, disabled or unbound, rather than failing:

- It keeps its progress and its frozen baselines, and resumes exactly where it was if Townstead comes
  back.
- **It stops counting down.** Suspended time is accumulated on the quest and subtracted at the
  comparison, so a deadline is not eaten by an absence. Applied at the comparison rather than by
  shifting the accept time, because `deadline_time_of_day` anchors on the hour you accepted.
- **It can still be abandoned.** Suspension is derived rather than stored as a new menu status,
  precisely so the existing card buttons keep working — a new status would have silently made suspended
  quests unabandonable.
- The quest log says **why**, from the objective itself, rather than showing a stalled bar with no
  explanation.

### Added — the bundled Townstead content

- **Twenty-five quests** across five professions, from a pantry run to *The Master Tanner*, including
  *A Proper Night's Rest*, *Water for the Weary*, *Deep Water Days*, *The Long Harvest* and
  *Master of the Trade*.
- **Five village projects** — *A Working Village*, *Well-Fed Townstead*, *Raise the Docks*,
  *Pastures and Wool*, *Find Our Character*.
- **Seven situations** — hunger crisis, dehydrated worker, exhausted workforce, collapsed villager,
  master artisan, new civic building, community identity.
- All of it is behind `contentEnabled`, so a server can keep the mechanics for its own datapacks
  without the built-in content competing for menu slots.

### Added — the quest log shows the state a quest is about

- A Townstead quest's card carries a short read-only summary: the villager's trade and tier, the need or
  schedule the quest turns on, the village's spirit. **Only what that quest actually reads is shown**,
  and a quest that is not about Townstead state shows nothing. New client option
  `showTownsteadQuestContext` (default `true`) hides it for you alone.

### Changed

- **Fourteen new common config options under `[compat.townstead]`** — `enabled`, `contentEnabled`,
  `reactionsEnabled`, `needRewardsEnabled`, `professionXpRewardsEnabled`, `skillRewardsEnabled`,
  `allowUncappedProfessionXp`, `rewardFailureBlocksCompletion`, `pollIntervalTicks`,
  `projectPollIntervalTicks`, `maxVillagersPerPass`, `maxVillagesPerPass`, `needCrisisHysteresis`,
  `debugBindingLogs` — plus the client option `showTownsteadQuestContext`. See
  [CONFIG.md](CONFIG.md).
- **Bypassing Townstead's own pacing takes two keys, not one.** An XP reward that asks to skip the daily
  cap, or a skill reward that asks to skip prerequisites, is honoured only when the server has also set
  `allowUncappedProfessionXp`. A datapack alone should not be able to undo the progression pacing
  Townstead deliberately sets on somebody else's server.
- **A Townstead reward that cannot be applied is skipped and the quest still completes.** The player has
  already done the work, and trapping them with a finished quest they can never hand in is worse than
  quietly missing the villager-facing half of the reward. `rewardFailureBlocksCompletion` reverses this.
- **Villager and village sweeps are bounded and round-robin.** At most `maxVillagersPerPass` residents
  and `maxVillagesPerPass` villages are inspected per pass, continuing where the last pass stopped, so
  nobody is skipped and no single tick is unbounded on a large server.
- **Need crises are banded.** A crisis opens at its threshold and closes only once the village recovers
  past `needCrisisHysteresis` percentage points, so a village sitting exactly on the line does not flap
  the same famine on and off every scan.
- **The Quests button in MCA's villager menu now avoids every widget, not only buttons.** It looked for
  `Button` instances at a similar height; Townstead adds its own controls to that screen (Pose among
  them), which the old check could not see, and it compared top edges rather than testing whether the
  rows actually overlap. Both are fixed, so the button places itself correctly beneath whatever is
  there.
- **Reactions are cosmetic, always.** Quest, project and situation lifecycle transitions play Townstead
  reactions automatically; a reaction that fails never blocks a completion, and `mcaquests:townstead_reaction`
  is an extra flourish rather than a mechanism.
- Six members were added to the MCA binding manifest — `Village#getBuildings`, `#getBuildingsOfType`, and
  `Building`'s `getId`/`getType`/`getSize`/`getCenter`. **Village-wide building reads belong to MCA, not
  Townstead**, which only adds type ids to buildings MCA already owns; routing them through MCA means the
  same code serves a vanilla-MCA library and a Townstead dock.
- **314 new translation keys**, shipped complete in both `en_us` and `pt_br` as always. No existing key
  was reworded or removed.

### Fixed

- **Loading a younger single-player world stopped situation detection permanently.** The "is a
  server-wide pass due" guards are static and survive a world change, so after loading a world whose
  game time was *lower* than the last one's, `now - lastScan` stayed negative for as long as it took to
  catch up — which for a fresh world after a long-lived one is effectively forever. Both that guard and
  the new project sweep now tolerate time going backwards. This bug predates 1.4.0.

### Compatibility

- **Townstead `[0.7.5,0.8)`, verified against 0.7.6**, declared in `mods.toml` as a soft optional
  dependency (`mandatory=false`, `ordering="AFTER"`). MCA: Quests loads and plays exactly as before
  without it.
- **Nothing is bound by parameter type, and the jar contains zero Townstead code.** Townstead is itself
  built against MCA, so its own method signatures name MCA classes — binding any of them directly would
  tie this mod to one MCA package layout and undo the runtime resolution added in 1.3.0. Members are
  therefore matched by **name and arity** and invoked through handles whose arguments are all `Object`.
  A build-time tripwire scans every compiled class's constant pool and fails the build if one so much as
  mentions a Townstead type.
- **Binding reports capabilities, not a yes or no.** Thirteen of them, resolved independently, so a
  Townstead point release that moves one internal method disables exactly the feature that needed it and
  leaves the rest working. An unresolved member becomes an inert stub; nothing can throw.
- **Removing Townstead from an existing world is safe.** Active Townstead quests suspend with their
  progress and baselines intact and stay abandonable; datapack types stay registered either way, so a
  pack always parses. See [TOWNSTEAD.md](TOWNSTEAD.md) for the full removal contract.
- **Protocol `9` → `10`.** `QuestLogEntry` gained a `suspended` flag and a list of context lines, so the
  client and server must be on matching versions — as always for a protocol bump.
- **Save format — additive only.** `ActiveQuest` gained `suspended_ticks` (read as `0` when absent) and
  `SharedObjectiveProgress` gained an `extra` compound that is **written only when non-empty**, so a
  project that never polled serialises byte-for-byte as it did in 1.3.0. No migration is needed in
  either direction.
- **Add-on API — `SituationSignalType` gained five constants.** They are **appended**, never inserted:
  the ordinal is one term of the per-village situation draw seed, so inserting above would silently
  reshuffle which situation an existing village opens on an existing day. An exhaustive `switch` over
  this enum without a `default` will no longer compile; add one.
- **Add-on API — `QuestObjective` gained a defaulted `unavailableReason(...)`.** It is what a suspended
  quest shows in the log instead of a stalled bar. Defaulted, so nothing breaks.
- **Add-on API — `ItemDeliveryObjective` gained a `destination` component.** Its three-argument
  constructor is kept as a convenience that defaults to `CONSUMED`, so existing add-on code compiles
  unchanged; `TriggerSignal` likewise keeps its previous-arity constructor beside the widened one.
- `mcaquests.mixins.json` is unchanged and still targets only vanilla classes — the Townstead
  integration adds no mixins at all.

### Notes for maintainers

- `./gradlew townsteadProbeTest -PtownsteadLegacyJar=<path to townstead jar>` binds against a real
  Townstead jar and reports every capability, catching a signature change before players do. It is not
  part of `check`, because it needs a jar the repository does not ship.
- **The MCA binding probe now replays the manifest against every known package root on every run**, not
  only whichever build the dev runtime happened to pin. `mca_probe_versions` lists one MCA version per
  root — `7.6.20` and `7.7.0-beta.2` are `forge.net.mca`, `7.7.1-alpha.2` is
  `forge.net.conczin.mca` — each resolved through its own configuration, because two versions of one
  module in a shared configuration would be collapsed to the newer by Gradle's conflict resolution and
  the older root would go untested. That is exactly how the missing `forge.net.conczin.mca` root reached
  players in the first place. Add a version there whenever MCA moves again.
- With `debugBindingLogs` on, `/mcaquests compat townstead status` adds a counters line — reads, cache
  hits, villages and residents observed, signals fired, capability misses, mutation failures, and
  average and maximum scan time — for checking the performance budget on a large server.
- **The end-to-end scenarios and the installation matrix are a checklist in
  [TOWNSTEAD.md](TOWNSTEAD.md), not an automated suite.** MCA cannot load in a dev run (its Forge mixins
  ship refmap-less with hard-coded SRG names), so a GameTest cannot reach an MCA villager at all. The
  arithmetic that those tests would otherwise have been the only cover for — the XP award algorithm, the
  per-need clamps, the crisis hysteresis band — is extracted into pure functions and unit-tested
  directly instead.

## [1.3.0] - 2026-08-25

### Added — Journal link into MCA: Reputation

- **The Journal links to MCA: Reputation's standing screen (§29.7).** With Reputation installed, each
  village row in the Journal carries a **[View Deeds]** link that opens Reputation's screen for that
  exact village — the same screen everyone else uses, so the two can never disagree. The server
  validates that the player actually knows the named village before opening anything, and Reputation
  sends a fresh snapshot ahead of the push. Without Reputation the link simply is not offered.
- Journal village entries now carry the village's **dimension and id** on the wire, so the client can
  name a community without guessing. Network protocol bumped to `8`.

### Added — family quests bind a real villager, and you can find them

**Quests whose text is about the giver's family used to reference nobody**: the relative existed only in
the dialogue, so there was no one to look for and nothing to highlight. Every one of them now names an
actual MCA villager, and the mod shows you where that villager is.

- **Per-player quest-target highlighting.** The villager a quest wants you to find is **outlined through
  walls** while it is loaded — for you and nobody else. A quest whose objectives target no one in particular
  (the many errands written in the first person: "bring *me* six loaves") outlines the **giver** instead, so
  every active quest points at a real person. Toggle with `highlightQuestTargets`.
- **A direction cue on the quest tracker.** A new HUD line names the target with a live distance and an
  eight-point compass bearing — "Hans — 84 blocks to your right" — updating as you turn. When the target is
  too far away to be loaded it falls back to their last known home ("last seen 310 blocks ahead-left"), and
  it hides once the quest is ready to hand in. Toggle with the new client option
  `showQuestTargetDirection`.
- **New objective `mcaquests:find_missing_relative`, and missing kin you can actually find.** MCA defines a
  *missing* relative as one who exists in the family tree with **no entity anywhere in the world** — so "my
  child wandered off" quests could never involve the child. Searching the named biome or structure, far
  enough from the giver, now **materialises them**: same UUID, name, gender, profession and every family
  link intact, held safe until you reach them, and highlighted the moment they appear. Never spawns twice,
  and never spawns a relative who is merely unloaded. *A Parent's Plea*, *Search the Old Tunnels* and stage
  two of the *Bring Them Home* arc are rebuilt around it. **Finding someone is permanent** — abandoning or
  failing the quest drops the quest, never the villager.
- Five family quests now hand their goods to the relative they talk about instead of to thin air:
  *A Family Feast*, *In Loving Memory*, *Mind the Apprentice*, *Guest of Honour* and *Meeting the Family*.
  Their offer and in-progress dialogue is reworded to match ("hand it to them yourself"), as are the
  completion lines of the two search quests, which now describe finding the relative rather than merely
  looking.
- *The Sickness Among Us* and *While They Gather Flowers* carried **no conditions at all** and could be
  offered by a villager with no such relative to cure or protect. Both are now gated on
  `related_villager_status`.
- `"mode": "family"` targets and `related_villager_status` both accept **`grandparent`** (a two-hop walk
  through the family tree, deliberately not part of `any`), and `related_villager_status` also accepts
  **`any`** — so a quest can gate on exactly the relation it then targets.
- New config: `highlightUsesGlowingEffect` (common, default `false`) and `showQuestTargetDirection`
  (client, default `true`). See [CONFIG.md](CONFIG.md).
- Brazilian Portuguese ships complete as always: 12 new keys (the HUD target line, the eight compass
  bearings, the new objective's two forms, and the `grandparent` relation label) plus every reworded line,
  in both locales.
- Network protocol bumped to `9` for the highlight packet and the tracker's target hint.

### Fixed — MCA: Quests crashed a server on MCA 7.7

**Right-clicking any entity killed a dedicated server** running MCA Reborn 7.7.1-alpha.2:

```
java.lang.NoClassDefFoundError: forge/net/mca/entity/VillagerEntityMCA
    at dev.otectus.mcaquests.event.QuestProgressEvents.onTalkToVillager(QuestProgressEvents.java:652)
    at net.minecraftforge.common.ForgeHooks.onInteractEntity(ForgeHooks.java:765)
```

MCA repackaged mid-7.7-line. Through 7.6.20 it shipped a Forgix-merged jar whose Forge classes live at
`forge.net.mca.*`; a later 7.7 build dropped the merge and renamed the base package. `McaCompat`
imported the old root directly, so on a renamed build the very first MCA reference failed to link — and
it failed inside an `EntityInteract` handler, which is why a right-click was enough to take the server
down. `mods.toml` accepts `[7.6,8)`, so Forge admitted the combination rather than refusing it.

- **MCA is now resolved by name at runtime, and one jar serves every layout.** New
  `compat.mca.McaBinding` probes `forge.net.mca.` → `net.conczin.mca.` → `net.mca.` for MCA's villager
  class and binds a manifest of ~60 classes and members against whichever root matched. **The root is
  never inferred from the version number** — 7.7.0-beta.2 still ships `forge.net.mca` while later 7.7
  builds do not, so only a class probe can tell.
- **No MCA type is named anywhere in the mod any more.** `compat.mca.McaHandles` presents MCA entirely
  in vanilla and JDK types, MCA enums included (reads return the lowercase `name()`).
- **Nothing can crash.** An unresolved member becomes a constant stub returning that type's default, so
  there are no null handles and no NPE path; the resolver never throws, and all ~60 `McaCompat` methods
  now carry a `try`/`catch` — ten of them, `isMcaVillager` among them, previously had none at all.
  Fully unbound, the mod is inert but installed: no quest is offered, no villager menu opens, no hearts
  move, and the server stays up.
- **New `/mcaquests debug mca`** reports the matched root and anything in the manifest that did not
  resolve. Ask for this first on any MCA-shaped bug report.
- Startup logs the binding outcome exactly **once** — never per call, which a partially-bound MCA would
  otherwise turn into a flood during an eligibility pass.

### Fixed — escort quests could be turned in without doing them

**Some quests were free emeralds.** Nothing asked whether a quest's objectives were *already* satisfied
before offering it. `escort_entity` freezes its destination on the first poll, about a second after
accept, and evaluates arrival in the same call — so a villager standing at the destination completed the
quest before the player moved. Accept it, hand it straight back to the giver standing right there,
collect currency, XP and hearts, and repeat every cooldown. *Walk Me to Bed*, offered at night by a
villager already at their bed, was the worst case; seven shipped quests were affected.

- **Such a quest is no longer offered.** `QuestManager.eligibleOffers` now drops any quest whose
  objectives report themselves already satisfied for this player and giver.
- **And it cannot be credited even if it is granted another way.** `escort_entity` and `reach_location`
  refuse to credit arrival until the subject has genuinely been away from the destination. This is what
  covers a quest that never passed the offer gate — a chain stage, or one granted by command.
- **New objective field `min_journey`** on `escort_entity` and `reach_location`: how far the subject must
  *start* from the destination for the trip to count. Defaults to the new `minEscortJourney` config
  (24 blocks), so third-party datapacks that never added a distance guard are fixed too. See
  [DATAPACK.md](DATAPACK.md) and [CONFIG.md](CONFIG.md).
- Six shipped quests gained an explicit `min_journey`: *Walk Me to Bed*, *Night Pilgrimage* and
  *Guide the Surveyor* (32), *A Last Walk* and *Reunite with Spouse* (24), and *Walk Together* (64) —
  the last of which had **no conditions at all**.
- *Escort to Market* was only half-guarded: its `giver_distance_from_village` measured 64 blocks from the
  village **centre**, so a giver that far out but still inside the border resolved `nearest_village` to
  the village it was already standing in. It now also sets `require_outside_border`.
- *Reunite with Spouse* required the spouse to be `nearby` — within about 12 blocks — while asking you to
  escort the giver *to* them, so it was a free reward by construction regardless of any distance floor.
  It now gates on `same_village`, which keeps the spouse findable while letting the walk be a walk.

### Changed

- **A family delivery must now go to the villager the quest named.** Family targets are bound to one
  specific relative when the quest is accepted and never re-resolve. MCA's family lookup prefers whichever
  relative happens to be *loaded*, so without that binding a giver with two children could have the quest
  log naming one, the highlight following another, and the hand-off crediting either. The trade-off is that
  handing the parcel to a *different* sibling no longer counts. Only `family` targets bind — `profession`
  stays live so a quest cannot dead-end when the smith it picked wanders off, and `escort_entity` continues
  to pin its escortee in every mode. A quest already in flight from an older save binds on its next tick;
  no save migration is needed.
- Quest-target highlighting is now drawn per-player instead of applying a real Glowing **status effect** to
  the villager. That effect was world state, so one player's quest markers were visible to everyone on the
  server and could surface in minimaps and shader outlines. Set `highlightUsesGlowingEffect = true` to
  restore the old behaviour.
- Datapacks gating on `related_villager_status <relation> missing` will see those quests offered **less
  often**, because `missing` no longer counts a villager who is merely unloaded (see Fixed).
- **The Quests button is no longer added to MCA's menu by a mixin.** Two client mixins used to target
  MCA's `AbstractDynamicScreen#setLayout` and `InteractScreen`'s private `villager` field; both named MCA
  classes at compile time, and a Mixin `@Accessor`'s descriptor is validated against the target field's
  declared type, so the accessor *could not* be made agnostic of MCA's package root. Both are replaced by
  ordinary Forge `ScreenEvent` handlers (`client.McaScreenButtons`) that identify MCA's screen by class
  name and read the villager reflectively. `mcaquests.mixins.json` now targets **only vanilla classes**,
  which both narrows the conflict surface with other MCA add-ons and makes its `"required": true` safe —
  nothing it targets can be absent. The button behaves as before, including re-appearing after you leave
  and re-enter MCA's main menu.
- **Hearts owed to an unloaded villager are now MCA: Quests' own ledger, and are per-player.** MCA deleted
  `Village#pushHearts(UUID,int)` and the entire "unspent hearts" queue behind it in the 7.7 line, so there
  is nothing left to hand off to. A new saved-data store (`<world>/data/mcaquests_pending_hearts.dat`)
  records what is owed and pays it when the villager next loads or the player next logs in. This also
  fixes a long-standing inconsistency: MCA's queue was village-wide and player-agnostic while the
  loaded-villager path beside it has always been per-player, so the same community-project payout meant
  two different things depending on whether a chunk happened to be loaded. It now means the same thing
  either way, on every MCA version.
- **A situation that pays hearts now needs a player to credit**, exactly as its reputation award already
  did — MCA hearts are a relationship between one villager and one player, so with nobody to credit there
  is nothing to award. Situations resolved with no attributable player no longer move hearts.
- Dev runs pick their MCA build from `mca_dev_version`, overridable per invocation with
  `-PmcaDevVersion=…`, so both MCA package layouts can be exercised without editing a file. MCA is a
  `runtimeOnly` dependency now — nothing compiles against it — and is excluded from the unit-test runtime
  so "MCA is absent" is the genuine, exercised state there.

### Fixed

- `related_villager_status` with `"relation": "any"` was **silently discarded**, because `any` was missing
  from the accepted value set and a malformed condition parses as an absent one. The built-in
  *A Kindness for Kin* template was therefore offered ungated.
- A relative who was alive but simply **outside render distance counted as missing**, since the check only
  looked at loaded entities. They are now recognised by their village's resident roll, and filler ancestors
  MCA generates to pad a family tree are excluded — without which the new search quests would have spawned
  a duplicate of a living villager.
- `protect_entity` failed if **any** relative of the target relation died anywhere in the world, rather than
  the one the quest was actually about.
- The quest log and HUD could name a different relative than the one being highlighted, because the
  objective line and the highlight resolved the target independently.
- **Player titles are now keyed by dimension.** Quests' own per-player title store (the fallback used
  by the Journal, the FTB title task, and the legacy import) keyed villages by bare integer id, so a
  Nether village sharing a numeric id with an overworld one shared its titles too. Titles are now
  keyed `<dimension>|<id>`; a bare-integer key from an older save is read as the overworld — the same
  assumption the §32.2 score migration has always made.
- Legacy-import registration now goes through `McaReputationApi.registerImportProvider` instead of an
  internal Reputation package.

### Compatibility

- **MCA 7.7 is supported, and 7.6 still is.** `mods.toml` continues to accept `[7.6,8)`; the difference is
  that the mod now binds to whichever package layout is actually installed instead of assuming one. On an
  MCA build whose layout is unknown to this version, MCA-backed features disable themselves with a single
  `ERROR` naming the roots that were tried — the server does not crash.
- **Add-on API — `QuestObjective` gained a defaulted `isTriviallySatisfied(QuestContext)`.** It answers
  "would this objective already be satisfied if the quest were offered right now?", and returning `true`
  withholds the offer. It **defaults to `false`**, so it is purely additive: existing objective types,
  add-ons included, need no change and keep compiling. (Contrast `VillagerTargeted#targetSelector()` above,
  which is source-breaking.)
- **Add-on API — `McaCompat.asMcaVillager` was removed.** It returned `Optional<VillagerEntityMCA>`, and a
  typed MCA reference cannot survive MCA's package rename. It had no callers anywhere in the mod. Anything
  that used it should call `McaCompat.isMcaVillager(entity)` and keep the plain `Entity`; every other
  `McaCompat` signature is now vanilla-typed, as its documentation always claimed.
- **Add-on API — `McaCompat.pushVillageHearts` was replaced.** Use `awardHearts(level, villagerUuid,
  player, amount)`, which applies hearts immediately when the villager is loaded and ledgers them
  otherwise; `queueHeartsForLater` is the ledger-only half. The village id parameter is gone (the ledger is
  keyed by villager) and a `ServerPlayer` is now required, because MCA's own hearts API needs one.
- **Datapack/add-on — `EscortEntityObjective` and `ReachLocationObjective` gained a record component**
  (`Optional<Integer> minJourney`). Datapack JSON is unaffected — `min_journey` is optional — but code
  constructing either record directly needs the extra argument.
- **`LocationAnchor.resolveTarget` and `VillagerTarget.resolveFrom` gained giver-based overloads** that
  take the giver `Entity` instead of an `ActiveQuest`, which is all the `ActiveQuest` was ever used for.
  Purely additive; the existing methods delegate to them and behave identically.
- The optional MCA: Reputation dependency floor is now `0.2` — this version calls API surface that
  first exists there. With an older (never-published) build the integration disables itself with one
  log line, exactly as with the mod absent.
- **Add-on API — `VillagerTargeted` gained a required method.** Any add-on objective implementing
  `dev.otectus.mcaquests.quest.objective.VillagerTargeted` must now also implement
  `VillagerTarget targetSelector()`, returning whatever the objective exposes as its `villager` /
  `recipient` field. This is what lets the accept-time binder and the HUD reach a selector without an
  `instanceof` chain over every objective type. Source-breaking, one line per implementation; no other
  add-on surface changed.
- `QuestObjective` gained a **defaulted** `describe(player, active, progress, level)` overload alongside the
  existing three-argument form, so a villager-targeted objective can name the villager it actually bound.
  Purely additive — existing objective types need no change.
- **New client mixin into a vanilla class.** `MinecraftGlowMixin` HEAD-injects
  `Minecraft#shouldEntityAppearGlowing` and only ever forces `true`, so it never suppresses vanilla's own
  glow (spectator creeper outlines, the Glowing effect) and should coexist with other outline mods. It is
  needed because `Entity#setGlowingTag` cannot drive the outline from the client in 1.20.1: it ends with
  `setSharedFlag(6, isCurrentlyGlowing())`, and on the client `isCurrentlyGlowing()` *reads* flag 6, so the
  call writes the flag back to its own value and does nothing. Client-only — dedicated servers never load
  it.
- **Protocol `8` → `9`.** `HighlightTargetsS2CPacket` is new and `QuestLogEntry` carries an optional target
  hint, so client and server must both be on 1.3.0; the channel handshake enforces it. World saves are
  unaffected.
- Materialising a missing relative goes through MCA's `initialize(MobSpawnType)` rather than
  `finalizeSpawn`, because MCA's `finalizeSpawn` invents two random deceased parents whenever a family node
  has no valid father/mother — which would rewrite real genealogy for a relative being restored. This is
  the first thing to re-check on an MCA version bump.

## [1.1.0] - 2026-08-13

### Added — MCA: Reputation integration (optional)

**MCA: Quests now speaks to [MCA: Reputation](https://github.com/otectus/MCAReputation) when it is
installed, and is completely unchanged when it is not.** Reputation becomes the canonical owner of
village standing; Quests supplies the deeds and keeps a mirrored fallback copy so removing it later
does not reset anybody.

- **Village standing is now per player.** This is the headline fix, and it applies *whether or not*
  Reputation is installed. Quests' own store was keyed by village and shared by the entire world, so on
  a server every player read the same number even though the Journal calls it "your standing" — one
  group's quest work silently moved everyone's reputation. The new store (`standingV2`) is keyed by
  player UUID first.
- **Village standing is now dimension-aware.** MCA allocates village ids per level, so village 3 in the
  Nether and village 3 in the overworld shared one entry. They no longer do.
- **The v1 tags are retained, read-only.** `reputation` and `repTierHW` are still written on every save
  so a pre-1.1.0 world stays hand-recoverable and the one-time import can read them. A build-time
  assertion fails the build if a gameplay call site starts using them again.
- **A top-level `reputation` block on quest definitions**, with optional `complete`, `fail`, and
  `abandon` outcomes. Failure and abandonment default to **nothing**: abandoning has always been free
  from the villager menu, and attaching a penalty by default would change every existing pack.
- **Project and situation reputation now names its recipients.** Each field still accepts the legacy
  bare integer and means what it always did, but the delta is applied per eligible contributor instead
  of once anonymously to a shared village total. `sponsor_village` is read as "every participant", with
  a one-time warning recommending explicit `recipients`.
- **New conditions and rewards**, registered unconditionally so a suite-authored pack still loads on a
  Quests-only install (where they simply never match): `mcareputation:has_incident`,
  `mcareputation:resolve_incident`, `mcareputation:record_incident`. Together they make a restitution
  quest possible — the villager offers amends only for something you actually did, and finishing the
  work softens the original deed without erasing it.
- **Every reputation path is deduplicated.** Quest, project, situation, and FTB outcomes each carry a
  stable key, so a duplicated turn-in packet, a doubled event, or a relog mid-claim cannot pay twice.
- **The Journal, the commands, and the FTB tasks and rewards all delegate** through one bridge, so the
  numbers they show can never disagree with each other or with Reputation's own screen.
- **A one-time legacy import.** With Reputation installed, an eligible player's pre-Reputation village
  scores, tier high-water marks, and titles are copied once into their canonical record — as a
  non-decaying baseline rather than as invented deeds, because the old data cannot say who earned what.
  See MCA: Reputation's `MIGRATION.md`.
- **Legacy events are translated exactly once.** Reputation's first-time upward tier change becomes
  `ReputationTierReachedEvent`, and a new title becomes `TitleGrantedEvent`, so existing consumers and
  title-chain quests keep working.

### Changed

- `ReputationService` is now a thin, deprecated shim over the new `QuestReputation` facade. It still
  works for outside callers, but its signatures cannot express a player or a dimension, so it has to
  assume both. New code should use `QuestReputation` with an explicit community.
- `gradle.properties` no longer hardcodes an absolute Linux JDK path, which made the build fail on any
  other machine. Set `JAVA_HOME` to a JDK 17 instead.
- Optional datapack fields in the new reputation blocks report a malformed value rather than silently
  substituting the default — a misspelled `recipients` used to mean "pay nobody", with no diagnostic.

### Compatibility

- **MCA: Reputation is entirely optional.** Without it Quests uses its own store and every reputation
  surface behaves as before; the bridge is reached by name after a `ModList` check and every failure is
  contained to one ERROR.
- Existing quest, project, and situation JSON needs no edits. `mcaquests:default`,
  `mcaquests:honored_of_village`, and `mcaquests:revered_of_village` all still resolve.
- 306 automated tests pass, including all 285 that existed before this work.

### Earlier in 1.1.0


A compatibility, clarity, balance, and localization pass driven by player feedback. The headline fix
removes a leftover debug shortcut that had been quietly breaking MCA's own villager interactions and
other mods; alongside it, the "talk to three cartographers" project now actually completes, babies no
longer offer adult errands, family objectives say *whose* relative they mean, relationship progression
is no longer trivially farmable into marriage, and the whole built-in pack is finally translatable —
with Brazilian Portuguese shipping alongside English.

### Removed

- **The sneak-right-click quest shortcut is gone.** A Phase 0 debug behaviour opened the quest menu on
  sneak-right-click and then cancelled *every* such interaction with an MCA villager, whatever the player
  was holding. That swallowed MCA's own sneak actions (the villager editor book, inventory, trading) and
  any other mod bound to sneak-right-click — and, because Forge does not deliver a cancelled event to
  later listeners, it could also starve MCA: Quests' own progress handlers, which is one reason project
  contributions went missing. **MCA: Quests now never cancels an entity interaction.** The injected
  **Quests** button is the only entry point.

### Fixed

- **"Talk to N villagers of a profession" objectives now work as advertised.** Two defects fed the
  "cartographer project stuck at 0/3" report:
  - Both the quest and project talk objectives compared profession ids with `equals`, ignoring the
    configured `professionMatchingMode` — so a datapack asking for `minecraft:cartographer` never matched
    a villager whose profession id carried a different namespace. Both now use `ProfessionMatcher`, so
    `STRICT` / `NORMALIZED` / `LOOSE` behave identically for quests and projects.
  - The quest-side objective counted *interactions* rather than *distinct villagers*. It now dedupes by
    villager UUID, matching the project side (and the objective text now says "different villagers").
- **`mcaquests:missing_villager_search` is village-scoped**, not family-scoped. Family scope resolves to a
  fixed radius around wherever the sponsor happened to be standing, so cartographers elsewhere in the
  village silently didn't count. Its objective and dialogue now state plainly that you must talk to three
  *different* cartographers *in this village*, and the ambiguous verb "Rally" is gone.
- **Saved project instances are quarantined when a pack changes a project's scope.** Every lookup keys on
  the current scope, so an instance created under the old one becomes unreachable — but was still being
  credited and still paying out phase rewards in parallel with its replacement, a double payout. Such an
  instance now stops accruing and stops paying, while its data stays in the save (reverting the pack
  restores it).
- **Babies and toddlers no longer offer written quests.** `relations/child_treat` was the only built-in
  quest with `adult_only: false`, which opted out of the *only* age gate and let any age offer it. It is
  now gated to `child` and `teen` via `age_group`, combined with its existing family requirement through
  `all_of`. A new loader warning flags any datapack quest that sets `adult_only: false` without saying
  which ages it means, and `BuiltinAgeEligibilityTest` holds the shipped pack to the stricter rule.
- **Family objectives say whose relative they mean.** `VillagerTarget` resolves `family` relations
  relative to the *quest giver*, but the labels read "your sibling", sending players to look for their own
  relative. They now read "the quest giver's sibling", and so on for spouse, parent, child, and family.
  Resolved targets still show the actual name and village, and target glow is unchanged.
- **A conversation is counted once.** Quest and project talk credit now share a single gate and both
  dedupe by villager UUID, so a conversation reported by both the interaction hook and MCA: Conversations
  advances progress once. Talk progress is also synced immediately rather than on the next per-second tick.

### Added

- **`mcaquests:currency` reward** — semantic money. A datapack asks for *currency*; the server chooses what
  currency is via `currencyProvider`: vanilla emeralds (default), **Create: Numismatics** coins, or any
  custom item. Numismatics is resolved by **registry id** and never linked against, so MCA: Quests cannot
  classload it and an absent Numismatics is just an unresolvable id — handled by `currencyFallback`
  (`EMERALDS` or `DISABLE`), logged once per id rather than once per turn-in.
  - The amount is **rolled exactly once, at accept time**, and persisted with the quest (or, for a project
    phase, with the project). Reopening the menu, reconnecting, reloading, or a retried turn-in packet all
    read the same stored number, so a payout can never be rerolled. Offers show an honest range; accepted
    quests show the frozen amount, which is what is paid.
  - Built-in emerald payouts are migrated to it; explicit `mcaquests:item` rewards are untouched.
- **Optional `difficulty` metadata** (`easy` / `medium` / `hard`) on a quest, supplying default reward
  ranges per band. Backward compatible: a quest without it keeps its explicit rewards exactly as written.
- **`currencyRewardMultiplier` and `xpRewardMultiplier`** server-side scaling levers, applied *before* the
  amount is displayed so a card never shows a number different from what is granted.
- **Brazilian Portuguese (`pt_br`) — the complete pack**, all 1,582 strings: interface, objectives,
  rewards, quest titles and dialogue, relationship arcs, village projects, and situations. This required
  first making the pack translatable at all: the 1,283 hard-coded English strings in the built-in quests,
  situations, and projects are now translation keys (literal `text` remains fully supported for
  third-party packs), and template placeholders became positional `with` arguments so a translation can
  reorder them where Portuguese word order differs.
- **Locale parity tests** — every locale must cover all of `en_us` and define nothing `en_us` lacks,
  placeholders must agree with the source, no value may be blank or a leftover `TODO`, no value may mix
  in a non-Latin writing system, and no built-in data file may go back to hard-coding English.
- **Debug tracing for unrewarded contributions.** With `debugLogging` on, a rejected villager interaction
  now says *why*: inactive project, wrong phase, out of scope, profession mismatch, duplicate villager,
  cancelled event, held item, or invalid player.
- **`McaQuestsApi.notifyVillagerConversation(player, villager)`** so MCA: Conversations can credit a real
  conversation the interaction hook cannot see. Safe to double-report — credit is deduped by villager.

### Changed

- **Relationship progression is materially harder to farm.** MCA needs **100** hearts to marry (50 to
  engage, 40 for friendship); the pack previously granted up to **35** hearts for a repeatable quest on a
  one-day cooldown, putting marriage about **three in-game days** away via a single trivial errand.
  Built-in hearts rewards are now banded by difficulty — **4 / 8 / 14** — situations (which are throttled
  and time-limited) sit one band higher, and hard repeatables carry at least a two-day cooldown. Marriage
  now takes roughly **12–25 in-game days** of sustained attention to one villager. `heartsRewardMultiplier`
  remains the lever for servers that want it faster or slower, and is now documented prominently in
  [CONFIG.md](CONFIG.md#relationship-pacing).
- **Talk objectives count only a real conversation**: a main-hand, empty-handed, non-cancelled interaction
  with an MCA villager, or an explicit MCA: Conversations signal. Holding the MCA editor book or another
  mod's interaction item is no longer "talking". Item-driven objectives (deliver, heal, cure) are
  unaffected and still work with something in hand.

### Compatibility

- **Fully save-compatible** — existing worlds and datapacks load unchanged; no migration needed.
- Two new NBT fields are additive and simply **absent** on saves from 1.0.0 or earlier: `talked_to` on a
  quest objective's progress (the distinct-villager set) and `frozen_rewards` on an active quest and on a
  project instance (the rolled currency amounts). Both load as empty and start accumulating from first
  load; an objective or quest that uses neither serialises to exactly the tag it always did.
- **Third-party datapacks are unaffected.** `difficulty` and `mcaquests:currency` are both optional and
  purely additive, literal `"text"` remains fully supported, and a quest that declares no difficulty keeps
  its explicit reward amounts exactly as written.
- **A project instance whose definition changed `scope` is quarantined, not deleted** — it stops accruing
  and stops paying out, but its data stays in the save and reverting the pack's `scope` restores it. This
  affects the built-in `mcaquests:missing_villager_search`, which moved from family to village scope.
- **Clients running 1.0.0 or earlier are rejected by the network handshake** (protocol `"6"` vs `"7"`) —
  this is intentional; update client and server together. The packet shapes did not change, but the whole
  built-in pack now travels as translation keys, and a pre-1.1.0 client has none of them in its lang file:
  connecting anyway would render raw ids like `mcaquests.quest.farmer_wheat_request.dialogue.offer` in
  place of every quest title and line.

### Notes

- **The Portuguese translation should be reviewed by a fluent speaker before release.** It is complete
  and the automated checks pass, but tone and idiom across ~14,000 words of flavour prose are worth a
  human read.
- **The FTB Quests "hidden functions/images" report is not addressed here.** It could not be reproduced
  from the description. Reporting it usefully needs: the other mod's name and version, which screen
  (FTB editor / quest-book page / HUD / MCA's interaction screen), the GUI scale, and a screenshot.

## [1.0.0] - 2026-07-16

The headline release: an optional, two-way **FTB Quests** integration (see the new
**[FTBQUESTS.md](FTBQUESTS.md)**) — ten FTB-side task types, three FTB-side reward types, and three
MCA-side conditions plus an objective and a reward that read/write FTB Quests book progress. Fully
optional in both directions: nothing here requires FTB Quests to be installed, and MCA: Quests' own
datapack format is unaffected either way. Also folds in the follow-up fixes to 0.9.1's `{player}` /
MCA-name feature (template quests, custom dialogue, username fallback) that had been sitting unreleased,
a conversation-UI fix for villagers offering more than one quest, and a way to abandon a quest from the
Quest Log so a stuck one can always be cleared.

### Added

- **FTB Quests integration** (optional; see [FTBQUESTS.md](FTBQUESTS.md)):
  - Ten `mcaquests:` FTB Quests **task** types reading real MCA: Quests progress: `quest_completed`,
    `chain_completed`, `reputation`, `reputation_tier`, `title`, `project_completed`,
    `project_contribution`, `situation_resolved`, `hearts`, `married`.
  - Three `mcaquests:` FTB Quests **reward** types granting MCA: Quests effects from the book:
    `village_reputation`, `hearts`, `grant_title` — with automatic banking and retry (on login, and once
    per in-game day while online) when no target village/villager can be found at claim time.
  - Three MCA: Quests **conditions** (`mcaquests:ftbq_quest_completed`, `mcaquests:ftbq_chapter_completed`,
    `mcaquests:ftbq_task_completed`), one **objective** (`mcaquests:ftbq_complete_quest`), and one
    **reward** (`mcaquests:ftbq_progress`) that read and write FTB book progress from a datapack quest.
  - A synced editor experience: FTB editor id fields (quest/chain/tier/title/project/situation ids) offer
    a dropdown built from the server's known ids, alongside the usual free-text entry.
  - `/mcaquests ftbq status|validate|recheck` commands.
  - New `[compat.ftbquests]` config block — see [CONFIG.md](CONFIG.md#compatftbquests).
- **Abandon a quest from the Quest Log** — each active quest in the log now has an **Abandon** button,
  with a confirmation prompt naming the quest. Abandoning from the log behaves exactly like abandoning
  from a villager's menu (records a `quest_abandoned` outcome; no cooldown or penalty), but does **not**
  require the giver, so a quest can always be dropped.
- **Core API additions** powering the integration (also usable by other add-ons):
  - Four new Forge events: `SituationResolvedEvent`, `ReputationTierReachedEvent`, `TitleGrantedEvent`,
    and `ProjectEvent.Contributed`.
  - `ProgressionStats` — a per-player snapshot of quest/project/situation completion counts, persisted
    alongside the player's existing quest data.
  - `PollingObjective` — a new objective interface for objectives that need a periodic server-side check
    rather than pure event-driven progress.
  - New `ReputationService` read accessors: `tierIndex`, `villageReputation`, `allVillageReputations`,
    `currentTier`.
  - New `McaCompat` helpers: `isPlayerMarried`, `maxHeartsWithin`, `bestHeartsVillagerWithin`,
    `nearestVillagerWithin`, `nearestAdultVillagerWithin`.

### Changed

- **Network protocol bumped `"4"` → `"6"`**, to carry the new FTB-editor known-ids packet, the
  abandon-from-log packet, and the giver id on quest-log entries. Client and server must run **matching
  versions** — the existing strict handshake already rejects a mismatch, so this is an enforced lockstep
  update, not a soft one. Save data is unaffected.
- **Admin title-command feedback identifies the account** — `/mcaquests title grant|list|clear` feedback
  now shows the MCA character name **and** the Minecraft username (which is unique) when they differ, so a
  mistargeted command is no longer indistinguishable in the output.
- **A template variable named `player` is now rejected at load time** — it would resolve in objective/reward
  JSON but be shadowed by the reserved token in dialogue, silently disagreeing. `/mcaquests validate` now
  reports it (rename the variable).
- Internal cleanup with no behavior change: consolidated the player-name → placeholder-resolver plumbing,
  removed a per-tick MCA save-data lookup on the quest-progress path, and dropped now-unreachable code
  branches.

### Fixed

- **Quest cards overflowed the villager's Quests screen.** With more than one offer (the default
  `offersPerVillager` is 3), cards ran past the bottom of the screen and drew over the "View Project"
  and "Back" buttons — and because card buttons were registered first, an Accept/Decline sitting on top
  of the footer would swallow its clicks. Cards now sit in a clipped, mouse-wheel scrollable area
  between the header and the footer, with a scrollbar when they overflow. The same fix is applied to the
  **village project** screen and the **Quest Log**, which shared the bug.
- **A quest whose giver was gone could not be abandoned.** Abandon existed only inside the villager
  conversation menu, which silently did nothing when the giver was dead, despawned, in an unloaded
  chunk, or in another dimension — leaving the quest stuck in an active slot forever with no command to
  clear it. It can now be abandoned from the Quest Log.
- **A quest whose definition was removed from a datapack no longer disappears from the Quest Log.** It
  is now listed under its raw id, so it can be abandoned instead of silently occupying an active slot.
- **Template quests using `{player}` no longer fail to load** — the reserved `{player}` token was flagged as
  an undeclared variable, so any template quest using it in `dialogue`/`title` failed validation and, under
  `strictJsonValidation`, refused to load. The reserved token is now exempt from the check.
- **Custom `accept` / `complete` dialogue now shows in chat** — a quest's own `accept`/`complete` dialogue
  line (and any `{player}` in it) was ignored on accept and turn-in unless the MCA: Conversations add-on was
  installed; only the generic "Quest accepted/completed" message appeared. Both now render the datapack's
  line, matching the `failed` state.
- **Players without an MCA character name are named by their username again** — MCA auto-creates a family
  node named "Unnamed Adventurer" for unresolved/offline players, which suppressed the Minecraft-username
  fallback. That placeholder is now treated as "no name set", so cards, messages, toasts, and command
  feedback no longer address players as "Unnamed Adventurer".

### Compatibility

- **Fully save-compatible** — existing worlds and datapacks load unchanged; no migration needed.
- `ProgressionStats` is new per-player save state: on a save from before 1.0.0 it loads **empty**, not
  absent or an error, and simply starts accumulating from first load onward.
- Banked FTB-reward pending entries are new kinds within the existing per-player pending-rewards list;
  they are simply **absent** on saves that predate this release, same as any other save that never
  queued one.
- **Clients running 0.9.x or earlier are rejected by the network handshake** (protocol `"4"` vs `"6"`) —
  this is intentional; update client and server together.

## [0.9.1] - 2026-07-11

Address the player by their **MCA character name** (the name set in MCA's character-creation screen)
instead of their Minecraft username wherever the mod names them. The new `{player}` token is optional, and
every name lookup falls back to the Minecraft username when MCA is absent or no character name was set.
Note that hand-authored (non-template) `text` dialogue now goes through the placeholder pass so `{player}`
works there too: this means `{{`/`}}` escapes now resolve in that text (a literal `{{` renders as `{`), and a
`"with"` list on a hand-authored `"translate"` line is now applied instead of ignored.

### Added

- **`{player}` dialogue token** — quest authors can now write the player's MCA character name into any
  quest's `dialogue`, `title`, and chain arc/chapter text (e.g. `"Well met, {player}!"`), not just
  template quests. It is a reserved token that cannot be shadowed by a template variable named `player`,
  falls back to the Minecraft username when MCA is absent or no name is set, and is dialogue-only (never
  substituted into objective/reward JSON). Resolved server-side per recipient, so situation broadcasts
  name each nearby player correctly. Documented in `DATAPACK.md`.

### Changed

- **Admin command feedback uses the MCA name** — the chat messages from `/mcaquests title grant|list|clear`
  now show the target player's MCA character name instead of their Minecraft username (with the username
  as a safe fallback). Debug logs continue to use the username for account-level troubleshooting.

## [0.9.0] - 2026-07-07

An **MCA: Conversations** add-on bridge, lead-style escorts, and a substantial quest-pack expansion.
Existing saves and datapacks are unaffected — the new `escort_entity` fields are optional and default
to the previous behavior, and the conversation hooks do nothing unless the add-on registers them.

### Added

- **MCA: Conversations — voiced quest dialogue** — a new add-on API (`QuestDialogueHooks` /
  `QuestDialogueResolver`) lets **MCA: Conversations** speak a quest's lifecycle line (offer /
  in-progress / ready / complete / failed) in the villager's own personality instead of the static
  datapack `dialogue` text. Resolved server-side at Component-build time; **degrades safely to the
  static line** when no resolver is registered, the resolver returns `null`, or it throws — so the
  base mod is unchanged without the add-on.
- **MCA: Conversations — conversation-driven objectives** — objectives implementing
  `ExternalSignalObjective` advance when the add-on pushes a signal via
  `QuestManager.notifyExternalObjective(player, signalId, villagerUuid)` — e.g. "the player talked to
  this villager about topic Y" — letting talk-based quests progress from an actual conversation
  rather than a built-in detector.
- **NPC-led escorts** — `escort_entity` gains a `lead` flag (default `false`). With `lead: true` the
  villager walks to the destination **itself** and **pauses whenever the player is farther than
  `wait_distance` blocks** (default 6), so the player must stay close to keep it safe — the inverse of
  the old player-leads / villager-follows behavior. Driven server-side through MCA's brain
  (`MoveState.MOVE` + the vanilla `WALK_TARGET` memory), isolated behind `McaCompat`; the lead pace is
  configurable via the new `leadVillagerSpeed` option. Lead/follow movement is now also released cleanly
  on quest complete/abandon/fail. Pairs with `failure.fail_on_giver_death`.
- **Staged relative-escorts** — when a `lead` escort's target is someone *other than the giver* (a
  relative or other villager), the escortee now **waits invulnerable and motionless at its spot** until the
  player comes within `wait_distance`; the escort then "truly begins" — the escortee becomes mortal, starts
  being led, and from that point its **death fails the quest** (new `ESCORT_TARGET_DIED` reason, heart
  penalty applied to the giver). Auto-detected for `lead` + non-`self` villager, overridable with the new
  `stage_until_near` field. The escortee is locked by UUID (so a re-resolving `family` target can't swap
  relatives) and the hold is released on engage/cleanup so a held villager is never left frozen.
- **Findable quest targets** — for an active quest, objectives that target a specific villager
  (`deliver_to_villager`, `heal_entity`, `cure_villager`, `escort_entity`, `protect_entity`,
  `defend_villager`) now resolve the target's **real name** and home village in the objective line — e.g.
  "Deliver 1× Paper to **Hans (your brother) — Oakvale**" (the name comes from MCA's persistent family tree,
  so it shows even when the relative is unloaded) — and the target villager **glows** through walls while it
  is loaded, so it can be found. New `highlightQuestTargets` config (default on) toggles the glow. Objective
  lines are resolved server-side, so no protocol change. Family-relative quests are also gated on
  `related_villager_status <relation> same_village` so they are only offered when a findable relative exists
  — fixing `relations/letter_to_brother`, which could previously be offered to a villager with no sibling at
  all (an impossible quest).
- **`mcaquests:giver_distance_from_village` condition** — gates a quest on the giver being at least
  `min_distance` blocks from its home-village center (optionally also outside the village border). Fails
  safe to *not met* when the giver has no village. Combine with `mcaquests:time` `NIGHT` via `any_of` to
  reserve escort / "out after dark" quests for villagers genuinely far from home or caught out at night.
- **`mcaquests:reach_location` objective** — the player travels to a location anchor; arrival sticks
  complete (distinct from `enter_structure`, which keys off a named structure).
- **`mcaquests:defend_location` objective** — defeat hostile threats near a fixed place anchor (the
  place-anchored sibling of `defend_villager`).
- **~54 new built-in quests plus 3 chains, 2 projects, 2 situations, and 2 templates**, emphasizing
  combat/defense, relationship & family arcs, and village/emergent events: lead-escort and
  night/distance-gated quests, gate defenses and night watches (showcasing `defend_location`), spouse /
  child / parent storylines, the multi-stage **courting**, **lost_child** (branching), and
  **aging_parent** relationship arcs, the **muster_the_militia** and **rebuild_the_walls** community
  projects, and the **defend_the_gate** / **raiders_at_the_gate** situations.

### Changed

- The built-in `relations/escort_me_home` quest now uses `lead: true` and is gated to a villager a short
  way from home during the day (keeping its "before nightfall" deadline). A new night/far variant,
  `relations/lead_me_home`, covers being caught out after dark with no time limit.

### Fixed

- **Escort/lead quests now actually work.** Three compounding bugs are resolved:
  - **Erratic, stuttering movement.** A led villager's walk target was only re-issued once per second, so
    MCA's per-tick brain behaviors overwrote it for the other 19 ticks — the villager drifted/stuttered
    instead of walking to its destination. Lead actuation now runs **every tick** so the walk target sticks,
    and the `wait_distance` leash gained hysteresis so it no longer thrashes start/stop at the boundary.
  - **"Escort to the village" while already in it / never completing.** Arrival at a village anchor
    (`home_village`/`nearest_village`) now triggers when the villager is **inside the village border**, not
    within a small radius of the single center point, and the check is horizontal (the village center's `Y`
    no longer blocks completion). Home-village lead quests are also gated with `require_outside_border` so a
    villager already inside the village isn't offered an "escort me home".
  - **Drifting destination.** The escort destination is now **resolved once and frozen when the quest is
    accepted**, so a `nearest_village` (previously recomputed against the *player's* position every tick) or a
    moving relative target no longer snaps around. `nearest_village` also resolves relative to the
    escortee/giver rather than the player.
- `reach_location` uses the same border-aware, horizontal arrival as escorts.

### Compatibility

- The **MCA: Conversations** integration is **optional**. MCA: Quests only ships the hooks and their
  safe fallbacks; the consumer lives in the separate MCA: Conversations add-on. With the add-on
  absent, dialogue stays the static datapack text and `ExternalSignalObjective` quests progress
  through their normal detectors — nothing else changes.

## [0.8.0] - 2026-06-22

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**. The
**Living Village** phase: villages now react to what actually happens in the world and ask for help.
Instead of only standing, author-authored offers, gameplay events open transient **Situations** that
surface dynamic, time-limited quest offers on nearby villagers and resolve into reputation outcomes.
Saves remain forward/backward compatible (new data loads as empty when absent). **Network protocol
bumped to v4** — client and server must run matching versions.

### Added

- **Situations** — a new, fully datapack-driven system of emergent, world-driven quests loaded from
  `data/<ns>/mcaquests/situations/**.json`. A situation pairs a **trigger** (what world event opens it)
  with lifetime/throttle metadata, a **scope**, resolution **outcomes**, and the dynamic **offer**
  surfaced while it is open. Open situations are stored in the world save (`mcaquests_situations.dat`),
  so they survive logout, chunk/villager unload, and restart; everything is server-authoritative.
  - **Six trigger types**, registry-driven like objectives/conditions/rewards: `mcaquests:raid`,
    `villager_death`, `infection` (`min_progress`), `missing_kin` (`relation`), `low_food`
    (`threshold`, read from MCA village storage), and `night` (`require_full_moon`). Detection is
    player-proximity-driven (a periodic sweep of villages near players) plus event-driven on villager
    death; all MCA access stays behind `McaCompat`.
  - **Three scopes** decide who surfaces the offer and where the outcome lands: `village`, `villager`
    (the focal one), and `family` (an MCA lineage).
  - **Dynamic offers** reuse the entire existing quest lifecycle. A situation's `offer` block is the
    body of a quest (objectives, rewards, dialogue, turn-in, templates, offer shaping) and is surfaced
    through the same selection/shaping pipeline as static quests, defaulting to a higher priority so the
    village's needs stand out (`situationDefaultPriority`). The offer is time-limited: its deadline is
    anchored to the situation's open time, so the existing HUD countdown and failure machinery apply.
  - **Resolution & outcomes** — the first participant to complete the offer resolves the situation as a
    **success** (village reputation, routed through the single `ReputationService`, plus optional hearts
    to the focal villager); its deadline expiring resolves a **failure** (a reputation penalty, and any
    still-active copies fail with the new `SITUATION_CLOSED` reason); a condition lifting on its own
    (the raid ends, food recovers) closes it **cleared**, usually neutral.
  - **Throttling** — a per-village concurrency cap, a per-definition cooldown, and a global anti-spam
    cooldown gate how often situations open; every suppression is logged (caps are never silent).
  - **"Village needs help" toast** to nearby players when a situation opens (client `showSituationToast`)
    and a card tag marking situation offers in the menu.
  - **Six built-in example situations**: `after_raid_recovery`, `cure_the_infected`, `find_missing_child`,
    `avenge_the_fallen`, `famine_relief`, and `night_watch`.
  - **New commands** — `/mcaquests situation list|info <id>|validate|debug` (list/info/debug at op level
    2, validate at op level 3).
  - **Config** — a new `situations` block: `enableSituations` (master switch),
    `maxConcurrentSituationsPerVillage`, `situationGlobalCooldownTicks`, `situationDetectionIntervalTicks`,
    `maxSituationOffersPerMenu`, `situationDefaultPriority`, and client `showSituationToast`.

### Changed

- **Network protocol bumped v3 → v4** for the situation toast packet. The handshake rejects mismatched
  client/server; save data is unaffected.
- All active-quest definition lookups now route through a single resolver so dynamic situation offers
  reuse the quest lifecycle (accept, track, turn in, fail) unchanged alongside static quests.

### Compatibility

- Fully save backward/forward compatible: open situations and the new optional `ActiveQuest` situation
  link load as empty/absent on pre-0.8.0 saves, and existing quests, projects, conditions, and rewards
  are unchanged. When `enableSituations` is off, nothing is detected, opened, or surfaced.

## [0.7.0] - 2026-06-21

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**. Turns the
quest loop into a long-term **progression** system: village reputation now has named tiers, players earn
titles, and a new journal screen makes it all visible. Saves are forward/backward compatible (new data
loads as empty when absent). **Network protocol bumped to v3** — client and server must run matching
versions.

### Added

- **Reputation tiers** — a datapack-defined, ordered ladder of named thresholds over the existing
  per-village reputation (default: Stranger → Acquaintance → Friend → Honored → Revered). Loaded from
  `data/<ns>/mcaquests/reputation_tiers/**.json`; the shipped `mcaquests:default` ladder can be overridden.
  A built-in fallback ladder is used if none is defined.
- **`mcaquests:reputation_tier` condition** — gate a quest's eligibility on a minimum (and optional maximum)
  tier with the giver's village; supports an optional named `ladder`. Fails safe when no village resolves
  or tiers are disabled.
- **Player titles** — earned per-village or globally and persisted on the player. New
  **`mcaquests:grant_title` reward** (scope `village` or `global`), and tiers may auto-grant a title via
  `grants_title` when first reached. Optional title definitions load from `data/<ns>/mcaquests/titles/**.json`.
- **Tier-up toast** — shown when the player pushes a village into a new reputation tier.
- **Journal screen** — opened via the new (unbound by default) **Open Journal** keybind or a button in the
  Quest Log. Shows each village's reputation and tier, earned titles, and a completed-quest archive.
- **New admin/test commands** — `/mcaquests reputation get|set|add|tiers` and
  `/mcaquests title grant|list|clear`. `/mcaquests validate` now also reports progression cross-references
  (undefined granted titles, unknown tier ids).
- **Config** — `enableReputationTiers` (default on) gates the loaders, condition, UI, toasts, and titles.
- Example quest `mcaquests:honored_envoy` exercising the new condition and reward.

### Changed

- **Network protocol bumped v2 → v3** for the tier-up toast and journal request/sync packets. The
  handshake rejects mismatched client/server; save data is unaffected.
- All village-reputation writes (quests and projects) now route through a single `ReputationService` so
  tier crossings and title grants fire consistently.

### Compatibility

- Fully save backward/forward compatible: new player NBT (`titles`) and the per-village tier high-water
  mark load as empty when absent. Existing `village_reputation` rewards keep working and now additionally
  drive tier-ups. A 0.7.0 save opened by 0.6.0 ignores the new keys (losing titles/high-water on a
  round-trip through the older version).

## [0.6.0] - 2026-06-21

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**. Turns
MCA: Quests into a living-village RPG system: quests can now involve people, homes, families, and places
rather than only inventory checks. No network protocol change; fully backward compatible — every existing
quest, condition, and objective works unchanged.

### Added

- **Twelve NPC- and village-centered objective types**, all registry-driven (no hardcoded quest cases),
  server-authoritative, and persisted through the existing quest state (they survive logout, death,
  dimension change, villager/chunk unload, and dedicated-server restart):
  - `mcaquests:escort_entity` — lead a villager to a home, village, workstation, another villager, or coords.
  - `mcaquests:protect_entity` — keep a villager alive for a duration (optionally only while near you).
  - `mcaquests:defend_villager` — kill hostile threats near a villager.
  - `mcaquests:trade_with_villager` — complete trades with a villager or profession.
  - `mcaquests:heal_entity` — use a remedy item on a hurt villager.
  - `mcaquests:cure_villager` — cure an infected (zombifying) MCA villager.
  - `mcaquests:breed_animals` / `mcaquests:tame_animal` — breed/tame animals, optionally near a place.
  - `mcaquests:sleep_or_rest` — sleep through to morning.
  - `mcaquests:build_near_location` — place blocks near a place (each position counts once — no farming).
  - `mcaquests:enter_structure` — enter a configured structure (id or tag).
  - `mcaquests:deliver_to_villager` — hand an item to a specific villager (family member, profession, UUID).
- **Villager targets** (`self` / `profession` / `family` relation / `uuid`) and **location anchors**
  (`home_village` / `nearest_village` / `giver_pos` / `villager` / `workstation` / `bed` / `coords`),
  resolved relative to the quest giver — unloaded targets pause the objective rather than failing it.
- **Per-objective datapack validation** (`ObjectiveValidator`) reporting bad targets/anchors/structures by
  quest id, objective index, and field, honouring `strictJsonValidation`.
- **Seven example quests** demonstrating the new system (escort home, protect a child, deliver a letter,
  cure infected kin, repair the village well, trade with the blacksmith, defend the guard captain).
- **`McaCompat`** gains `getHomePos`, `getWorkstationPos`, `isInfected`, `findGiverRelative`, and
  `giverRelativeUuids` — all safe-fail, with MCA internals kept inside that one class.
- **`ObjectiveProgress`** extended (elapsed ticks, locked target UUID, deduped placed positions, scratch
  tag) — backward compatible: old count-only progress loads unchanged.

### Known limitations

- `cure_villager` and `enter_structure` depend on MCA/dynamic-registry state and ship with documented
  fallbacks (see DATAPACK.md). The "villager uses their bed" variant of `sleep_or_rest` is not implemented.

## [0.5.0] - 2026-06-19

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**. Hardens the
relationship-quest-chain system (0.2.0) into a production-grade tool for long-term, author-built villager
stories. No network protocol change. **Behaviour change:** relationship arcs are now **per-villager** — see
*Changed* and the migration note below.

### Added

- **Per-villager relationship arcs** — chain progress is tracked against the individual villager you deal
  with, so the same arc can be lived out independently with different villagers. Chain `prerequisites` compile
  to `quest_completed` with `scope: giver`, and the four quest-state conditions (`quest_completed`,
  `quest_not_completed`, `quest_failed`, `quest_abandoned`) gain an optional `scope` field (`global` default,
  or `giver`). `QuestHistory` persists per-giver completion/outcome counts alongside the global ones, so arc
  progress survives logout, death, dimension change, villager unload/reload, and dedicated-server restart. No
  client-side state is trusted.
- **Offer priority & weighted bonuses** — two optional top-level fields shape *which* eligible quest a villager
  offers. `priority` (int) tiers offers (higher fills slots first; a chain continuation defaults above
  standalone). `weight_bonus` is a list of `{ "when": <condition>, "amount": <int> }` that adds to a quest's
  selection weight when its condition holds — e.g. likelier as MCA hearts rise or as earlier stages are
  completed (`quest_completed` `scope: giver`). Selection stays deterministic and server-authoritative.
- **Chain-aware debug commands** — `/mcaquests debug villager` now lists every chain stage the nearest villager
  could give and why each is offered / eligible / locked / hidden-superseded / completed / on cooldown;
  `/mcaquests debug quest <id>` prints the full per-quest gate checklist, per-villager chain progress, history
  counts, and effective weight/priority — built for datapack authors diagnosing stuck arcs.
- **Expanded chain validation** — `/mcaquests validate` splits **errors** (blank chain id, `stage` above
  `stage_total`, self-references, circular `prerequisites` or `unlocks`, unknown/disabled condition targets,
  impossible "completed and not-completed" gates) from non-fatal **warnings** (inconsistent `stage_total`, two
  non-branching quests sharing a stage, dangling `unlocks`, a branch gated on a quest that can never fail).
  Only errors honour `strictJsonValidation`. Every message names the quest, chain, field, and referenced id.
- **New worked arc** — `chains/mapmaker_expedition` (cartographer), a 3-stage branching arc demonstrating
  prerequisites, a `failure` deadline with `retry_after`, a `quest_failed` `scope: giver` recovery branch,
  `priority`, and hearts-based `weight_bonus`.

### Changed

- Relationship arcs are **per-villager** rather than global (see *Added*). Standalone (non-chain) quests are
  unchanged and keep global completion/cooldown semantics. The bundled `guard_safety` and `jobless_friendship`
  branch conditions now carry `scope: giver` so each arc is coherently per-villager.
- Offer selection is organised into datapack-controllable priority tiers with context-sensitive effective
  weights, generalising the previous hardcoded "chain continuations first" rule (which remains the default
  when no `priority` is set).

### Migration

- Save-data compatible with 0.1.0–0.4.0 worlds; the per-villager history maps are additive and load empty on
  older saves. **One caveat:** an arc that was *in progress* before this update restarts under per-villager
  tracking (an earlier stage completed globally no longer counts toward the new per-villager gate). Standalone
  quests, cooldowns, and already-finished arcs are unaffected.

## [0.4.0] - 2026-06-19

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**.
Save-data compatible with 0.1.0–0.3.0 worlds; the new **village projects** are additive and pre-0.4.0
worlds load cleanly. **Datapack breaking change:** `chain.time_limit_ticks` has been replaced by the
new `failure` block (see *Changed*/*Removed*). **Network protocol bumped to v2** — client and server
must run matching versions (the project packets are rejected at handshake otherwise).

### Added

- **Quest failure states & deadlines** — a new optional `failure` block makes a quest *expire* while
  it's active, with author-controlled triggers and outcomes. Failure is server-authoritative,
  persisted (the deadline is anchored to acceptance time, so it survives logout/restart), grants no
  rewards, and records a `FAILED` outcome that follow-up quests branch on via the existing
  `mcaquests:quest_failed` condition.
  - **Triggers** (combine freely; first to fire wins): `deadline_ticks` (relative deadline),
    `deadline_time` (fail at a Minecraft time-of-day, e.g. "before sunrise"), `require_weather`
    (fail when the weather stops matching, e.g. "while it's raining"), and `fail_on_giver_death`
    (per-quest, independent of the global `failQuestIfGiverDies` config).
  - **Outcomes**: `failure_hearts` (relationship penalty, or `0` for non-punitive), `retry_after`
    (cooldown before the quest can be offered again), and `block_retry` (permanent lock). The giver's
    `dialogue.failed` line is shown on failure; recovery quests are expressed with `quest_failed`.
  - A quest already complete ("ready to turn in") is **not** failed by a time/weather trigger — a
    grace window to hand it in. All failure paths route through one idempotent handler, so no quest
    ever double-fails or duplicates a completion.
- **HUD deadline countdown** — the quest tracker shows a live `m:ss` countdown for quests with a time
  deadline, turning red in the final minute. Weather/giver-death failures show no countdown.
- **3 built-in failure examples** — `guard/dawn_defense` (kill zombies before sunrise),
  `cleric/urgent_medicine` (+ `cleric/urgent_medicine_recovery`, a recovery quest gated on
  `quest_failed`), and `fisherman/rain_catch` (fish while it's raining).
- **Failure validation** — `/mcaquests validate` reports a `failure` block with no trigger, a
  `failure_hearts` magnitude past the hearts clamp, and `block_retry` combined with `retry_after`.
- **Village projects** — a new, separate system of **shared, multi-stage community goals** loaded from
  `data/<namespace>/mcaquests/projects/**.json`. A project's progress is **shared** (stored in the
  world save, not per-player), so multiple players contribute toward one common objective. Fully
  additive and backward compatible — existing quests are unchanged and pre-0.4.0 worlds load cleanly.
  - **5 scopes** decide who shares the progress: `player`, `villager`, `family`, `profession`, and
    `village`. The MCA-backed scopes (`family`/`profession`/`village`) resolve via MCA's village/
    relationship data and **fail safe** (the project never appears) when that data is missing.
  - **Phases** run in order — a phase is entered only after every earlier phase completes — each with
    its own dialogue, objectives, rewards, and an optional `unlock` gate.
  - **4 project objective types** that track shared progress: `donate_item` (items consumed and banked
    into the pool, with an optional `per_player_cap`), `project_kill_entity`, `project_place_block`,
    and `project_talk_to_profession`.
  - **Shared rewards** wrap any existing quest reward with a `target` (`contributors`,
    `all_participants`, `sponsor_village`, `top_contributor`) and add new reward types
    (`hearts_with_sponsor`, `hearts_with_participants`, `village_reputation`, `unlock`). Projects also
    carry independent **mod-side village reputation** deltas (`on_phase_complete` /
    `on_project_complete` / `on_fail`), and a new `mcaquests:village_reputation` condition tests a
    giver's reputation in any quest **or** project condition tree.
  - **Sponsors** (by profession) surface a project via a **View Project** button in the MCA villager
    menu; with `oneSponsorPerProjectPerDay` only one deterministically chosen villager per village
    offers a given project per day. Contributions are atomic and server-authoritative (items validated
    and consumed server-side, then banked, then synced); per-phase rewards distribute exactly once,
    with offline players' non-hearts rewards queued for next login and villager hearts queued via MCA.
  - **6 built-in example projects**: `guardhouse_stockpile`, `library_restoration`,
    `festival_preparation`, `well_repair`, `after_raid_recovery`, and `missing_villager_search`.
  - **Project commands** — `/mcaquests project list`, `info <id>`, `validate`, `reset <id>`,
    `advance <id>` (test-only force-advance), and `debug <id>` (explains availability from the nearest
    villager); list/info/debug at op level 2, validate/reset/advance at op level 3.
  - **Project validation** flags unknown scope/objective/reward type ids, missing phases, and
    unknown/disabled or circular `follow_up` chains as errors, with warnings for empty non-final
    phases, MCA-dependent scopes while MCA is absent, disabled command rewards, and mismatched reward
    targets. Hard errors abort the load under `strictJsonValidation`.
  - A **project menu, quest-log section, and HUD tracker** (`showProjectTrackerHud` /
    `projectTrackerMaxEntries`) surface active projects and their shared progress.
  - **Network protocol bumped to v2.** Project sync/contribution packets require a **matching client
    and server**; mismatched versions are rejected at handshake.

### Changed

- The `chain.time_limit_ticks` deadline is now `failure.deadline_ticks` — it works on **any** quest,
  not just chains, and gains the richer triggers/outcomes above. The two built-in chain quests that
  used it (`farmer_family/3_apprentice`, `guard_safety/2_patrol`) were migrated.

### Removed

- `chain.time_limit_ticks` (replaced by the `failure` block). Datapacks still using it will fail
  validation; move the value to `failure.deadline_ticks`.

## [0.3.0] - 2026-06-19

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**.
Fully backward compatible with 0.1.0–0.2.0 worlds and datapacks.

### Added

- **MCA-aware quest conditions** — 11 new optional, datapack-driven condition types that gate a quest's availability on the giver's MCA Reborn state. Each is usable standalone and composes inside the existing `all_of`/`any_of`/`not` composites and with every existing gate (hearts, profession, biome, time, weather, advancement, level, random chance, quest history):
  - `mcaquests:is_player_spouse` — the giver is married to the player.
  - `mcaquests:relationship_state` — the giver's relationship state (single/promised/engaged/married/widow).
  - `mcaquests:is_family_member` — the giver is the player's parent/child/sibling/grandparent (or any).
  - `mcaquests:age_group` — the giver's MCA age (baby/toddler/child/teen/adult).
  - `mcaquests:personality` — the giver's MCA personality (13 values).
  - `mcaquests:mood` — the giver's mood value range and/or named mood.
  - `mcaquests:village_member` / `mcaquests:has_home` — the giver's village/home status.
  - `mcaquests:health_below` — the giver's health fraction is below a threshold.
  - `mcaquests:infected` — the giver is zombie-infected past a threshold.
  - `mcaquests:related_villager_status` — a relative of the giver is alive/nearby/missing/dead/same-village.
- **6 built-in sample quests** in `relations/` exercising every category: a spouse errand (composed with a hearts gate), a child's request, a sick-villager remedy, a guard village patrol, a missing-child search, and a widower's memorial.
- **Quest templates** — an optional `template` block turns one quest file into many concrete quests. Authors declare variable pools (`item`/`block`/`entity`/`biome`/`dimension` drawn from ids or tags, `int` ranges, and `text` phrase pools) and reference them from objectives, rewards, and dialogue with `{placeholder}` tokens. Values are resolved **server-side at offer time**, deterministic per villager per day, then **frozen onto the accepted quest** and persisted — they never reroll until the quest is completed, failed, or abandoned, surviving logout/death/restart. `int` variables can scale by player level (`per_player_level`) or giver hearts (`per_heart`) with a `limit` clamp. Placeholders fill objective/reward JSON (whole-token `"{var}"`) and dialogue/titles (`{var}` value, `{var_name}` translated display name), preserving translation keys via `translate` + `with`.
- **5 built-in template examples** in `templates/`: farmer crop request, guard mob cull, fisherman catch, librarian knowledge, and cartographer survey.

### Notes

- All MCA access is isolated behind the mod's compatibility layer; conditions **fail safe** to *not met* with debug logging (never crashing the server) when MCA data is missing or the giver is not an MCA villager. Field values are validated on load (lenient skip-with-log, or hard error under `strictJsonValidation`).
- Evaluation stays server-authoritative and runs only at quest-menu time (not per tick); each villager's MCA state is snapshotted once per eligibility pass.
- `age_group` does not support `elder` — MCA Reborn has no elder age state.
- Quest templates resolve server-side only (no client randomization); empty pools fail safe (the offer is skipped with a debug log) and template definitions are validated on load like conditions.
- Fully backward compatible: every new condition and the `template` block are optional and additive; existing quests, datapacks, and save data load unchanged.

## [0.2.0] - 2026-06-18

Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x** and **Architectury API**.
Fully backward compatible with 0.1.0 worlds and datapacks.

### Added

- **Relationship quest chains** — an optional `chain` block on any quest turns a set of standalone quests into a multi-stage relationship arc, with no Java required:
  - `prerequisites` gate later stages on completing earlier ones (compiled into the existing condition system, so it composes with hearts/profession/time gates).
  - **Branching** on outcomes via two new conditions, `mcaquests:quest_failed` and `mcaquests:quest_abandoned`, alongside the existing `quest_completed`.
  - **Per-quest time limits** (`time_limit_ticks`) that fail a quest when they expire; the deadline survives logout/restart.
  - Offer selection prioritizes arc continuations and only ever shows the **furthest unlocked** stage of a chain at a villager.
  - UI shows the arc name and "Part 2 of 4" in the conversation menu and quest log; standalone quests are unchanged.
  - `/mcaquests validate` now reports chain problems (unknown/disabled references, bad stages, circular `unlocks`, unreachable stages), each naming the quest and field.
- **4 built-in sample chains** demonstrating the system: a farmer family arc, a guard community-safety arc (with a failure-redemption branch), a librarian chronicle arc, and a jobless friendship arc (with an abandonment branch).

### Notes

- Fully backward compatible: every chain field is optional, the 69 existing quests and any existing datapacks load unchanged, and new player save data is additive.

## [0.1.0] - 2026-06-18

First public release. Built for **Minecraft 1.20.1 / Forge**, requiring **MCA Reborn 7.6.x**
and **Architectury API**. Prod-tested against MCA Reborn 7.6.20.

### Added

- **In-menu Quests button** injected into MCA Reborn's villager interaction screen (client mixin), gated by config.
- **Conversation UI** — multi-offer cards showing each quest's title, dialogue, objectives, and reward summary, with inline Accept / Decline / Complete / Abandon.
- **Quest engine** (server-authoritative, datapack-driven):
  - 10 objective types: item delivery, obtain, craft, fish, kill entity, break block, place block, visit biome, visit dimension, talk to profession.
  - 7 reward types: item, XP, XP levels, status effect, loot table, command (disabled by default), and **MCA hearts**.
  - 12 condition types + `all_of` / `any_of` / `not` composites for gating offers.
  - Profession matching (strict / normalized / loose), 5 turn-in modes, cooldown/once repeat rules, and weighted, per-day-deterministic offer selection.
- **69 built-in quests** across every vanilla profession (4 each), jobless villagers and nitwits (6, shared), the MCA guard (5), and bonus quests for MCA archers, adventurers, and mercenaries.
- **Quest tracking** — keybind-toggled Quest Log, a fully repositionable HUD tracker (anchor + X/Y offset) that names the quest giver, and a toast + sound when a quest is ready to turn in.
- **Persistence** — quest state lives on the player (Forge capability), surviving death, dimension changes, villager unload, and restarts.
- **Java API + Forge events** — `McaQuestsApi` for add-ons to register custom objective/reward/condition types; `QuestAccepted/Ready/Completed/Abandoned/Failed` events on the Forge bus.
- **Commands** — `/mcaquests list`, `validate`, `reload`, `export-schema`, and `debug villager`.
- **Configuration** — common (gameplay) and client (visual) config, including a villager **auto-follow** toggle (off by default), chat confirmations, hearts-reward scaling/clamps, offer/cooldown tuning, and HUD placement.
- **Documentation** — `README.md`, `CONFIG.md` (every option), and `DATAPACK.md` (full quest schema + a datapack-authoring walkthrough).

### Notes

- MCA Reborn exposes no public API, so this release links against MCA's internal classes and is pinned to the **7.6.x** line; all access is isolated behind a single `McaCompat` adapter.
- Turn-in is atomic and idempotent — rewards cannot be duplicated by packet spam.

[1.3.0]: https://github.com/otectus/MCAQuests/releases/tag/v1.3.0
[1.1.0]: https://github.com/otectus/MCAQuests/releases/tag/v1.1.0
[0.9.0]: https://github.com/otectus/MCAQuests/releases/tag/v0.9.0
[0.2.0]: https://github.com/otectus/MCAQuests/releases/tag/v0.2.0
[0.1.0]: https://github.com/otectus/MCAQuests/releases/tag/v0.1.0
