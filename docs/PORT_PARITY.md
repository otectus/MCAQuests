# Port parity ledger — MCA: Quests, NeoForge 1.21.1

Every difference between this port and the Forge 1.20.1 tree at `../../MCAQuests`, and its status. The
family rule is that this tree mirrors every change made there; anything that does not is listed here as
**pending** (owed, not yet ported), **not ported** (a recorded decision), or a **loader adaptation** (the
same behaviour, built the way 1.21.1 and NeoForge require). Compiled from a file-level comparison of
both working trees through `2.0.6` (updated 2026-12-23).

## Numbers

| | Forge 1.20.1 | This port |
|---|---|---|
| `mod_version` | `2.0.6` | `2.0.6` |
| Network protocol (`QuestNetwork.PROTOCOL_VERSION`) | `"26"` (channel with `40` packet registrations) | `"26"` (`40` `CustomPacketPayload` codecs: `18` C2S, `22` S2C) |
| Player save schema (`PlayerQuestData.SCHEMA_VERSION`) | `3` (idempotent `QuestStateMigration`, read-only quarantine for `> 3`) | `3` (idempotent `QuestStateMigration`, read-only quarantine for `> 3`, 16-state `ForgeCapsMigration`) |
| Townstead API pin (`townstead_api_commit`) | `c0c1634` (`0.8.0+1.20.1` `api.v1`) | `32499d7` (`0.8.1` `api.v1`, verified on `0.8.1+1.21.1`) |
| MCA range | `[7.6,8)` (verified through `7.7.6+1.20.1`, 10-version probe fleet) | `[7.7,8)` (verified through `7.8.5+1.21.1`, 7-version probe fleet) |
| FTB Quests pin / range | `2001.4.22` (`[2001.4,)`) | `2101.1.41` (`[2101.1.37,)`, boolean `Reward#claim`) |
| Vendored sibling APIs | `mcareputation 0.7.3`, `mcacrime 1.0.6` | `mcareputation 0.7.3`, `mcacrime 1.0.6` (`libs/api/`, checksum-verified) |
| Bundled quests (`quests/` excl. `external/contract.json`) | `282` | `282` |
| Shipped locales | 4 (`5,545` keys each) | 4 (`5,545` keys each — 100% key and value parity with Forge) |

## Features the port does not have

**None.** As of the `2.0.3` full-audit & parity update, every Forge `1.20.1` gameplay system, Protocol `"25"` networking contract (`40` packets), Schema `v3` save/migration contract (`QuestStateMigration`, read-only future-schema quarantine, `RewardGrantLedger`, `unresolved_stacks`), Runecraft Living Economy & Civic module, Notice Board block/screen, Return Summary, audio cue, MCA: Kingdoms integration (`compat/KingdomIntegration`, `quest/kingdom/*`, `InstitutionalCommissionBridge`, `FactionStandingReward`, `ExternalMapPoint` / `ExternalMapPointsS2CPacket`), Townstead building/situation/lifecycle hardening (`TownsteadEvaluation`, `LegacySyntheticBuildingVerifier`, `TriStateCondition`, `TownsteadBuildingAssessment`), datapack definition (`282` quests), and translation key (`5,545` keys across 4 locales) is implemented using native NeoForge `1.21.1` mechanisms. Only loader-specific implementation classes differ (`QuestAttachments` vs capabilities, `BountyStackCashInMixin` vs `BountyDataCashInMixin`, `CustomPacketPayload` vs `SimpleChannel`, singular datapack directories).

## Loader adaptations (same behaviour, different mechanism)

| Area | Forge | This port |
|---|---|---|
| Player quest data | `state/PlayerQuestDataProvider`, `state/QuestCapabilityEvents` (capability) | `state/QuestAttachments`, `state/NbtComponents`, `state/ServerRegistries`, and `state/ForgeCapsMigration`, a one-shot import of the Forge build's `ForgeCaps` player data on world upgrade |
| Networking | `SimpleChannel`; sent through `CHANNEL.send` / `sendToServer`; C2S handlers go through `PacketRequests.enqueue`, which applies the per-player request budget and queues the work on the main thread | `CustomPacketPayload` (string payload ids) with `network/NetComponents` and `network/ClientPayloadHandlers`; sent through `PacketDistributor.sendToPlayer` / `sendToServer`; C2S handlers already run on the main thread and check the same budget with `PacketRequests.allow` |
| Identifiers | `new ResourceLocation(namespace, path)` | `ResourceLocation.fromNamespaceAndPath`, `withDefaultNamespace` and `parse` (1.21 made the constructors private) |
| Events | `@Mod.EventBusSubscriber`, `MinecraftForge.EVENT_BUS`, `TickEvent.*` filtered on `phase`; `isCanceled()` exists on every event | `@EventBusSubscriber`, `NeoForge.EVENT_BUS`, `ServerTickEvent.Post` / `PlayerTickEvent.Post`; cancellation is read through `ICancellableEvent`, which `PlayerInteractEvent`'s base does not implement |
| Tests | Run from the project directory; packet tests on a plain `FriendlyByteBuf` | The unit-test runner starts in `build/minecraft-junit`, so repository paths go through `support/TestPaths`; packet tests use `support/TestRegistries.buffer()` (a `RegistryFriendlyByteBuf`); `PayloadRegistryTest` checks this port's payload table |
| Bountiful cash-in hook | `mixin/compat/BountyDataCashInMixin` on `io.ejekta.bountiful.bounty.BountyData` | `mixin/compat/BountyStackCashInMixin` on `io.ejekta.bountiful.components.BountyStack`, where Bountiful keeps a bounty on 1.21.1 |
| Data directories | 1.20.1 names (`tags/items`, `tags/entity_types`) | 1.21 names (`tags/item`, `tags/entity_type`); `DataDirectoryLayoutTest` rejects the old ones |

## Corrected on 2026-09-28

Four tags (`mcaquests:harbor_catch`, `mcaquests:pottery_sherds`, `mcaquests:common_undead` and the
Ice and Fire pack's `mcaquests:iceandfire_dread`) were still under the 1.20.1 directory names, which
1.21 never reads. The tags were empty on this port, so the quests "Deep Water Days" (`townstead/deep_water_days`), "The
Relic beneath the Well" (`adventurer/relic_beneath_the_well`) and the Ice and Fire pack's "The Dread
Tide" (`compat/iceandfire/dread_purge`), and the situation "Something below the Floor"
(`monster_in_the_cellar`), named a tag nothing was in: their objectives could never advance. The four
files now sit under `tags/item` and `tags/entity_type`.

## Changes from the 2026-09-28 remediation pass

| Change | Here |
|---|---|
| Stale `mcarealtalk` objective and reward keys removed from `en_us` and `pt_br` | Mirrored |
| Institutional commission rule documented as "exactly one reward", with a test | Not applicable (no commissions on this port) |
| Tags moved to the 1.21 directories, plus `DataDirectoryLayoutTest` | This port only |

## Changes from the 2026-09-30 quest audit

| Change | Here |
|---|---|
| A quest's standing falls back to the village frozen at accept when the giver resolves to none | Mirrored |
| `record_incident` and `resolve_incident` fall back to the frozen village | Mirrored |
| Held rewards keep the giver's context, and `/mcaquests rewards retry` grants through it | Mirrored (giver name saved through `NbtComponents`) |
| A copy whose definition drifted is not complete, takes no goods and takes no add-on signals | Mirrored |
| `failure_hearts` banked in the pending-hearts ledger when the giver is unloaded | Mirrored |
| The journal is pushed when standing, a title or the completion archive changes | Mirrored (flushed from `ServerTickEvent.Post`) |
| Load warning for a project-only reward in a quest; `/mcaquests validate` checks an untitled quest's fallback key | Mirrored |
| Deliver & complete keeps a commission board's restriction | Not applicable (no commissions on this port) |
| Reliability fixture `delivery` and `client` phases | Translated and compiled here; run on Forge only |

## Changes from the 1.8.0 item hand-in update (2026-10-26)

This port is the update's primary target; every change below was made here first and then on Forge.

| Change | Here |
| --- | --- |
| Bundled content: 32 quest files corrected (16 possession requests become hand-ins, the flower tag becomes a `deliver_to_villager`, craft and fishing pairs, the fisherman template, the two Ice and Fire armour orders, Embers and Wart, Honey for the Healer, Ink and Index) | Same files, byte-identical in both trees |
| Dialogue for the reviewed quests and the `obtain_item` line, plus the new `TRANSFER_*`, held-quest and debug keys | Mirrored (Forge also carries `es_es` and `zh_cn`) |
| `BundledObjectiveMigrations`: held 1.7.1 copies upgraded in place | Mirrored |
| Echoes Below and The Relic beneath the Well lose the possession line that asked for their crafting materials a second time (2026-10-29); `BundledObjectiveMigrations` removals and `ActiveQuest#removeProgress` move a held copy's later progress up one place | Mirrored; the two quest files are byte-identical in both trees |
| `QuestRegistry.sourceOf` and `BuiltinPack.isBundledSource` | Mirrored. **Loader adaptation:** this port names the jar's resources `mod/mcaquests`, Forge 1.20.1 names them after the jar file (`mcaquests-1.8.0.jar`); the predicate looks the file name up through the mod list and accepts every spelling |
| `QuestDrift`: an adopted append starts from fresh progress | Mirrored |
| `InventoryTransfer.Plan` verifies its writes; `RESTORED` / `AMBIGUOUS` outcomes; held copies and `/mcaquests quest release` | Mirrored. **Loader adaptation:** a stack's data is compared as data components here and as NBT on Forge (`ItemStack.matches` on both) |
| Deliver & complete completes the copy it paid | Mirrored (Forge keeps its commission-board menu refresh) |
| Faction standing granted only after the hand-over commits | Not applicable (no MCA: Kingdoms on this port) |
| `/mcaquests debug delivery` names policy, ledger, kept goods and copy state | Mirrored |
| Reliability fixture: `ItemTurnInRows`, `Repro171Rows`, `kindling-override` | Mirrored (the override's `pack_format` is 48 here, 15 on Forge) |
| `enableDefaultQuestPack = false` removes the built-in content (`BuiltinPack.isBundled` now uses `isBundledSource`; it tested a `mod:` prefix neither loader reports) | Mirrored. **Loader adaptation:** the same jar-name difference as `isBundledSource` above |

## Changes from the 1.8.1 quest-completion reliability hotfix (2026-10-30)

The work was written on the Forge tree, where the report came from, and mirrored here; everything not listed
as an adaptation is the same source. Checked file by file against the Forge tree on 2026-10-30: each touched
file's Forge-against-port differences before the hotfix were compared with those after it, line by line, and
every patch hunk applied with fuzz was re-checked for where it landed.

| Change | Here |
| --- | --- |
| `ObjectiveArea`: village anchors measured horizontally for `build_near_location`, `defend_location` and `near`; `findNearestVillageIdExcluding` and `giver_distance_from_village` on X/Z | Mirrored |
| `home_village` / `nearest_village` bound at acceptance; pinned, radius-bounded vanilla fallback search (`LocationSearch`); MCA enrichment; evidence-only legacy recovery; `LocationAnchor#binding`, `#bindAtAccept`; dimension-safe `resolveTarget` | Mirrored. **Loader adaptation:** the vanilla village tag is built with `ResourceLocation.withDefaultNamespace` |
| `QuestManager.accept` calls `bindDestinations` right after `bindVillagerTargets`, binding every anchored destination and reading cure targets' infection at acceptance | Mirrored. **Corrected during the 2026-10-30 parity audit:** the port's patch had placed the call inside a javadoc, where it compiled and did nothing, so destinations here were only ever bound lazily. `AcceptBindsDestinationsTest` now guards the call in both trees |
| `FrozenLocation` provenance and approximate flag; `ActiveQuest` location searches and repair log | Mirrored (plain NBT, no components) |
| Dimension-qualified positions (`visited_dim`) and self-placed memory; legacy tombstones; count never recomputed from the set | Mirrored |
| `mcaquests:ordinary_torches` and Torch the Dark; `BundledCompatibleMigrations` | Mirrored; the quest file and the tag's contents (`minecraft:torch`, `minecraft:wall_torch`) are byte-identical. **Loader adaptation:** the tag lives in `data/mcaquests/tags/block/` (1.21 name), `tags/blocks/` on Forge; the reviewed quest id is spelled with `ResourceLocation.fromNamespaceAndPath` |
| `PlacementEvidence`: multi-placement as logical objects, credit deferred to tick end and verified, no fake players, projects through the same path | Mirrored. **Loader adaptation:** NeoForge's `BlockSnapshot#getState()` is the replaced state (Forge: `getReplacedBlock()`), the commit runs on `ServerTickEvent.Post`, and `FakePlayer` is NeoForge's |
| Heal and cure through both interaction routes, deduplicated, settled at tick end; consume once from the used hand; cure latch at acceptance | Mirrored. **Loader adaptation:** cancellation is read through `ICancellableEvent`, since NeoForge's `PlayerInteractEvent` base is not cancellable, and the click queue settles on `ServerTickEvent.Post` |
| `trade_with_villager` through `ProfessionMatcher` and the locked binding | Mirrored |
| Empty-tag availability (`TagAvailability`), `enter_structure` active availability, the escort relative gate | Mirrored. **Loader adaptation:** NeoForge's `TagsUpdatedEvent` |
| Rule lines and `hasArea` on `QuestLogEntry`, Show area, `GuidanceTarget.horizontal`, X/Z-only coordinates, terrain-standing marker, action-bar refusals (`QuestWorkFeedback`) | Mirrored. **Loader adaptation:** `QuestAreaRequestC2SPacket` is a `CustomPacketPayload` (`quest_area_request`) on the versioned registrar; components travel through `NetComponents` |
| `/mcaquests debug active` and `/mcaquests quest repair` (`QuestRepair`) | Mirrored |
| Protocol 19 | Mirrored; `PayloadRegistryTest` now expects 26 payloads, 12 of them to the server |
| New translation keys | Mirrored in `en_us` and `pt_br` (Forge also carries `es_es` and `zh_cn`); all 31 keys and their text are identical. Apart from those two locales, the shared `en_us` and `pt_br` differ only by the 18 Forge-only MCA: Kingdoms keys (commissions, kingdom standing, faction standing, kingdom context) |
| Tests: `ObjectiveAreaTest`, `BuildNearPlacementTest`, `DimensionContributionHistoryTest`, `PlacementEvidenceTest`, `BundledCompatibleMigrationsTest`, `DestinationBindingPersistenceTest`, `ReliabilityWireShapeTest`, `GiverDistanceHorizontalTest`, `VillagerTargetedAvailabilityChainTest`, `AcceptBindsDestinationsTest` | Mirrored, with the test adaptations above (`TestPaths`, `TestRegistries.buffer()`, identifier spellings); the wire test calls this port's instance `encode` |
| Reliability fixture: `Reliability181Rows` (phase `reliability181`, also part of `single`), `RtPlayer`, the placement and farm rows moved onto `RtPlayer` and `PlacementEvidence.commitPending`, `rt_place_bed` | Mirrored, and run here on NeoForge 21.1.250 with MCA NeoForge 7.7.36-beta.3: the eight 1.8.1 rows pass on both 1.8.1 builds, and so did the rest of `single`, apart from one over-threshold `GUIDANCE` timing sample (2.36 ms against 2 ms) on the second build, taken while another process held about seven cores. **Loader adaptation:** `RtPlayer` is built with `ClientInformation.createDefault()` and a `CommonListenerCookie`, on a serverbound dummy connection with its handshake listener stubbed, as NeoForge's own `FakePlayer` is |
| CHANGELOG `[1.8.1]` entry | Same text, except: the report's origin and this port's framing in the opening paragraphs, the loader named in three places, the locale list, the protocol bullet's payload wording (string payload ids here), the Forge-only MCA 7.7.1-beta.5 probe sentence, this port's `PayloadRegistryTest` line, and the documentation line |
| Generated `MODMAP.md` | Regenerated in both. **Tooling note:** `modmap.py` counts only the 1.20.1 directory names (`tags/blocks`, `tags/items`), so this port's generated table reads 0 block and 0 item tags although it ships one and two; the generated block is left as the tool writes it |
| MCA binding manifest replayed against MCA 7.7.1-beta.5+1.20.1 | Not applicable: a Forge 1.20.1 build; this port's probe fleet is the 1.21.1 MCA line |

## Changes from the 1.8.2 Townstead 0.8.0 update (2026-11-01)

Written on the Forge tree and mirrored here; everything not listed as an adaptation is the same source. Checked
file by file on 2026-11-01: for every touched file, each tree's changes since its own `HEAD` were compared line
by line after the mechanical identifier rewrite, and every line only one tree changed was read. Townstead 0.8.0
was released for Forge 1.20.1 only, so nothing on this port has run against it.

| Change | Here |
| --- | --- |
| Pin `c0c1634` (0.8.0 release, API version 1 revision 2); `ApiCapabilityProbe` binds each capability from the installed API's methods; ten new capabilities; status measured against what the binding path offers | Mirrored; compiled against the same fetched `api.v1` sources |
| `TownsteadFeatureAvailability` (world settings), offer gate, suspension, project and situation gates | Mirrored. **Loader adaptation:** refreshed from NeoForge's `ServerStartedEvent` and `LevelEvent.Load`, reconciled on `ServerTickEvent.Post`, and open views refreshed with `PacketDistributor.sendToPlayer` |
| Career binding and migration (`TownsteadCareers`, `townstead_profession_progress`), player careers, workforce modes, accepted-village buildings | Mirrored |
| New objective, project-objective, condition and reward types (twelve dispatched codecs) | Mirrored. **Loader adaptation:** each is a `MapCodec` (`RecordCodecBuilder.mapCodec`, validated on the `MapCodec` without `.codec()`), as every dispatched type here is |
| Event credit (`TownsteadEventCredit`), Chronicles (`TownsteadChronicles`, policy loader, bundled templates and policies) | Mirrored. **Loader adaptation:** the Chronicle receipt poll runs on `ServerTickEvent.Post`; the policy loader registers on NeoForge's `AddReloadListenerEvent` |
| `QuestLogEntry` instance key, description, rewards and pause reason; `JournalArchiveEntry` quest id; `ClientRevision`; `api.client.McaQuestsClientApi`; `QuestLogScreen(Screen, String)` | Mirrored. **Loader adaptation:** the new components travel through `NetComponents` on a `RegistryFriendlyByteBuf`; `track`/`untrack` send through `PacketDistributor.sendToServer`; `TownsteadJournalContractTest` pins this port's send path (`PacketDistributor.sendToServer(CustomPacketPayload, CustomPacketPayload...)` and `QuestTrackC2SPacket` as a payload) in place of Forge's `CHANNEL.sendToServer` |
| Protocol 20 | Mirrored; `PayloadRegistryTest` now expects 20 (no payload added) |
| Reward outcomes and held transient failures | Mirrored |
| Content: five quests, one project, two thirst gates | Mirrored; every data file byte-identical |
| New translation keys | Mirrored in `en_us` and `pt_br` (Forge also carries `es_es` and `zh_cn`); all 136 keys and the three rewordings are identical. Apart from those two locales, the shared `en_us` and `pt_br` still differ only by the 18 Forge-only MCA: Kingdoms keys |
| Tests: `ApiCapabilityProbeTest`, `TownsteadFeatureAvailabilityTest`, `TownsteadCareersTest`, `TownsteadCareerBindingTest`, `TownsteadEventObjectivesTest`, `TownsteadChroniclePolicyTest`, `JournalReadModelTest`, `TownsteadJournalContractTest`, `TownsteadRewardOutcomeTest`, and the updated Townstead API tests | Mirrored, with the test adaptations above (`MapCodec` helpers parse through `.codec()`, `TestRegistries.buffer()`) |
| `TOWNSTEAD.md`, `CONFIG.md`, `DATAPACK.md`, `docs/TOWNSTEAD_API_REQUESTS.md`, `CLAUDE.md` | Mirrored, with this port's install text (Townstead 0.7.6 on NeoForge), its journal send path and its verification paragraph |
| CHANGELOG `[1.8.2]` entry | Same text, except: the opening paragraph's last sentence, the locale count, `PayloadRegistryTest` in the tests list, and the verified rows |
| Townstead runtime fixture: the 1.8.2 rows (settings, a live switchboard toggle, careers, need bands, an MCA village, Chronicles, player career experience, the probe run as a player) | Mirrored and run here against Townstead 0.7.6 and without Townstead. **Loader adaptation:** NeoForge's `FakePlayerFactory`, `BuiltInRegistries`, and 1.21's `performPrefixedCommand`, which returns nothing, so the fixture reports a command as run rather than its result |
| Runtime against Townstead 0.8.0 | Not possible here: no NeoForge 0.8.0 exists. The rows this port ran are in the changelog |

**Corrected during the 2026-11-01 parity audit, before anything was compiled:** the hunk-by-hunk port had carried
Forge-only code across in seven files, because those hunks contained no loader-specific identifier: MCA: Kingdoms
gating into `IntegrationRequirements`, `OfferFilters`, `ConditionTypes` and `RewardTypes`; Forge 1.20.1's
`render` structure into `QuestLogScreen`, replacing this port's `renderBackground` pattern; Forge's
`defineList` and comment placement into `McaQuestsConfig`; and duplicated workforce keys. Each was restored from
this port's own source and only the 1.8.2 change kept.

### Pending, found during the 2026-10-30 audit (outside the hotfix)

Three `DATAPACK.md` objective rows that 1.8.1 did not touch still carry the separate wording each tree's 1.6.3
release gave them: `escort_entity` and `find_missing_relative` say the same thing in different words, and
`sleep_or_rest` here lacks Forge's sentence on where its guidance points, although the code is identical. The
rows 1.8.1 touched, including `heal_entity`'s older wording difference, now match Forge exactly.

## Changes from the 1.9.0 Wayfinder update (2026-11-16)

Written on the Forge tree and mirrored here; everything not listed as an adaptation is the same source. Ported
file by file from each tree's pre-1.9.0 snapshot (`refs/snapshots/pre-1.9.0-wayfinder` in both repositories): the
22 files whose copy here matched Forge's exactly, after the mechanical identifier rewrite, took the new Forge file
rewritten the same way; 19 took the Forge hunks with no fuzz; the rest were merged three ways (`git merge-file`
against the rewritten Forge snapshot) and every conflict resolved by hand. Checked file by file on 2026-11-16: each
tree's change since its own snapshot was compared line by line after the rewrite. 102 of the 143 files carry
identical changes, and every line only one tree changed was read: each is one of the adaptations below, the
Kingdoms exclusion, or a test only one tree has.

| Change | Here |
| --- | --- |
| The common guide model (`api/guide/`), the planner, providers for all 43 personal and 10 project objective types, Auto, Follow and Off, a guide for every task, typed searches, routes and remembered places, the Action Lens, villager directions, the detail page, tracker presets and progress feedback | Mirrored |
| `QuestManager.executionGate` | Mirrored without the MCA: Kingdoms lifecycle check, which is Forge-only: a quest here is paused by a changed definition, a held transfer or a missing capital. Forge's `mcaquests.guide.paused.kingdom` key is not ported |
| `QuestDefinition.guidance` | Mirrored. **Adaptation:** this port's definition has no `kingdom_lifecycle` or `institutional_commission`, so `guidance` follows `reputation` in the paired codec tail, and the delegating constructor keeps this port's previous shape |
| Six new payloads, the reshaped `QuestTrackC2SPacket`, protocol 21 | Mirrored. **Loader adaptation:** each is a `CustomPacketPayload` with a `STREAM_CODEC` on a `RegistryFriendlyByteBuf`, components through `NetComponents`, registered on the `PayloadRegistrar`; S2C handlers go through `ClientPayloadHandlers`, C2S handlers check `PacketRequests.allow`, and every send uses `PacketDistributor`. The track payload keeps its id `quest_track` |
| Guide, task and detail codecs | **Adaptation:** a `RegistryFriendlyByteBuf` throughout, because `GuidanceTarget` already took one here; an optional target goes through an adapter lambda |
| The Action Lens overlay, the detail and Ask screens, the two key mappings, item tooltips, build-area outlines | **Loader adaptation:** a `LayeredDraw.Layer` registered on `RegisterGuiLayersEvent`; the screens draw their panels in `renderBackground(GuiGraphics, int, int, float)`, as this port's other screens do, since 1.21 runs one background pass a frame; `ClientTickEvent.Post`; NeoForge's `ItemTooltipEvent`; outline lines through 1.21's `addVertex`/`setColor`/`setNormal` |
| `RecipeHelp` | **Adaptation:** 1.21 hands recipes over in `RecipeHolder`s |
| Portal memory (`GuidanceEvents`) | **Loader adaptation:** NeoForge's `EntityTravelToDimensionEvent` and `PlayerChangedDimensionEvent` |
| `#mcaquests:route_portals` | **Adaptation:** under `tags/block/`, the 1.21 directory name |
| Content: guidance blocks and the eight showcase quests | Mirrored; every data file byte-identical |
| Translation keys | 565 added in `en_us` and `pt_br`, identical to Forge's; Forge's 566th is the Kingdoms pause |
| `PlayerQuestData.isEmpty` (this port only; `ForgeCapsMigration` asks it) | Counts the guidance selection and remembered places as data. A Forge save imported through `ForgeCapsMigration` is read by `PlayerQuestData.load` and migrated like any other |
| Tests | Mirrored. **Adaptation:** `BuiltinGuidanceTest` reaches files through `TestPaths` and checks this port's two locales; `PayloadRegistryTest` expects 32 payloads and protocol 21; `PayloadRoundTripTest` round-trips every new payload, where Forge has `WayfinderPacketCodecTest` |
| Reliability fixture: the Wayfinder rows and the guidance profiling aids | Mirrored. **Adaptation:** 1.21's `finalizeSpawn`. Both fixtures now load the rows' corner of the world at tick 20, since 1.21 keeps only two chunks around spawn loaded by default and a villager spawned farther out was never found |
| Runtime | NeoForge 21.1.250 with MCA 7.7.36: every functional row of the single run passes, the seven Wayfinder rows among them. The guidance timing row failed its 2 ms ceiling in the single run, where its worst walk follows the row's `/reload` and the machine was loaded, and passed in the guidance phase on both jars (see the changelog's `[1.9.0]` Verified section) |

## 1.9.1 & 1.9.2 Parity

All non-Kingdoms `1.9.1` and `1.9.2` features, durability hardening, modpack bridges, content updates, and four-locale translations are mirrored in full:

| Change | Here |
| --- | --- |
| External Contracts (`1.9.1` + `1.9.2` durability): `ExternalContractApi`, `ExternalContractLedger`, `ExternalReward` (`mcaquests:external_reward`), `ExternalContracts`, `CompletionReceiptOutbox`, `CompletionReceiptDurability`, `DeliveryService`, `McaQuestsApi.readCompletionReceipts`, `adoptConsumer`, `quests/external/contract.json` (`BuiltinPack` & `OfferFilters`) | Mirrored without Forge-only `InstitutionalCommissionBridge` / MCA: Kingdoms hooks. `PlayerQuestData.copyFrom` and persistence preserve external contract ledgers and receipts across player respawn/reload |
| Modpack & Runecraft RPG compatibility (`1.9.2`): `NumismaticPurseBridge` (Numismatic Overhaul player purse read/debit for `item_delivery`, `deliver_to_villager`, `obtain_item`, `donate_item`), `HarvestAndChopCompat` (`RightClickHarvest` `AfterHarvest` + `TreeChop` `BeforeFellEvent` reflective listeners), optional tag additions (`tags/block/ordinary_torches.json`, `tags/item/harbor_catch.json`, `tags/worldgen/structure/villages.json`), `CrimeBridge` / `neoforge.mods.toml` `mcacrime` metadata sync, `BountifulMixinPlugin` obfuscated/`$` `tryCashIn` target support, `xaero_version_range=[26.0.0,)` | Mirrored using `NeoForge.EVENT_BUS`, NeoForge `FakePlayer`, `1.21.1` stack-size lookups (`new ItemStack(item).getMaxStackSize()`), and singular `1.21` tag directories (`tags/block/`, `tags/item/`) |
| Engine, Situations, Projects, Objectives, Guidance, UI & Commands hardening (`1.9.2`) | Mirrored across `PendingItemRewards`, `ItemRewardDelivery`, `InventoryTransfer`, `DonateItemObjective`, `ObtainItemObjective`, `ItemDeliveryObjective`, `EscortEntityObjective`, `SituationInstance`/`SituationSavedData`/`SituationManager`/`SituationFocus`, `DynamicOfferSource`, `TownsteadSpiritTrigger`, `ProjectManager`/`ProjectValidator`/`ProjectDataLoader`, `ReputationTierLoader`, `TitleLoader`, `TownsteadLifecycle`, `ResolveIncidentReward`, `GuidancePlanner`/`ActionLens`/`BuiltinGuides`/`TurnInCandidates`/`ProgressLog`/`GuidanceService`, `McaQuestsClientApi`/`McaScreenButtons`/`PanelGeometry`/screens/markers, and `McaQuestsCommand` |
| Data & 4-locale parity (`en_us`, `es_es`, `pt_br`, `zh_cn`) | All non-Kingdoms `data/mcaquests/mcaquests/**` files are byte-identical to Forge `1.9.2`; all four locales ship complete at `4,172` keys (`LocaleParityTest` enforces zero missing keys), and `datapack_samples/02_market_day_templates/` ships all four locales (`es_es`, `pt_br`, `zh_cn`, `README.md`) |
| Unit tests & `1.21.1` live companion probes | Added `CompanionContractsTest`, `NumismaticPurseBridgeTest`, `DonateItemProtectionTest`, and `ExternalContractLedgerTest`; `verifyNeoQuestArchive`, `verifyApiJar`, `jarSmokeCheck`, and live `1.21.1` companion probes pass against `townstead-0.7.7+1.21.1.jar`, `townstead-0.8.1+1.21.1.jar` (typed `api.v1`), `journeymap-neoforge-1.21.1-6.0.9.jar`, and `mcacapitals-1.3.5.jar` |

## 1.9.3 Parity

Villager profession-change quest and offer reconciliation is mirrored in full without Forge-only `InstitutionalCommissionBridge` cancellation hooks:

| Change | Here |
| --- | --- |
| Shared eligibility, offer pruning & active quest withdrawal (`ProfessionEligibility`, `VillagerProfessionsData`, `OfferSession`, `OfferSessionService`, `QuestManager`, `DeliveryService`, `QuestProgressEvents`) | Mirrored identically using NeoForge `SavedData.Factory` + `HolderLookup.Provider` on `VillagerProfessionsData` (`"mcaquests_villager_professions"`) |
| Live transition & save-load hooks (`VillagerProfessionMixin`, `VillagerProfessionEvents`), localization (`mcaquests.message.giver_profession_changed`), and regression tests (`ProfessionEligibilityTest`, `OfferSessionProfessionChangeTest`, `ProfessionChangeReconcileTest`) | Mirrored using NeoForge `EventBusSubscriber` / `EntityJoinLevelEvent` and `PacketDistributor.sendToPlayer(..., QuestMenusStaleS2CPacket.INSTANCE)` |

## 2.0.0 Parity

All non-Kingdoms `2.0.0` emergent storytelling systems, datapack formats, Runecraft RPG / Immersive bridges, API contracts, UI tabs, and dependency compatibility upgrades are mirrored in full:

| Change | Here |
| --- | --- |
| Toolchain & dependency upgrades | NeoForge `21.1.268` (`@SuppressWarnings("removal")` on `MOD`-bus subscribers), ModDevGradle `2.0.150`, MCA Reborn `7.8.2+1.21.1` (`McaHandles#genderName` Genetics lookup + 5-version probe fleet), FTB Quests `2101.1.41` (`[2101.1.37,)`, boolean `Reward#claim` in `McaRewardBase`), Map Atlases `1.21-6.7.3` & `1.21-7.0.1` dual-variant mixins/bindings (`AtlasDisplayV7Mixin`, `AtlasHookManifest`, `AtlasNativeBinding`, `Moonlight 3.9.6`), Numismatic Overhaul `4.0.0` + `2.0.1` + legacy layouts in `NumismaticPurseBridge`, and vendored `mcareputation-0.6.6-api.jar` / `mcacrime-0.9.7-api.jar` verified by `verifySiblingApis` |
| Emergent narrative core (`narrative/**`, `api/narrative/*`, `api/integration/*`, `api/event/*`) | Mirrored cleanly: 7 `*SavedData` stores use `SavedData.Factory` + `HolderLookup.Provider`; `NarrativeDirector` uses `ServerTickEvent.Post` & NeoForge `ServerLifecycleHooks`; `WorldAffairsSync` sends via `PacketDistributor.sendToPlayer`; `NarrativeApi`, `IntegrationContracts` (13 SPIs), and `apiReadModel` closure match Forge |
| `ItemQualityRegistry` & craft provenance | Adapted to `1.21.1` `DataComponents`: reads `DataComponents.CUSTOM_NAME`, `DataComponents.CUSTOM_DATA` (`CustomData#copyTag` for `runicskills.*`, `rpg_lore`, and legacy `immersive_*`), plus reflective `BuiltInRegistries.DATA_COMPONENT_TYPE` lookup for `immersive_smithing:quality` & `immersive_smithing:makers_mark` |
| Objectives, Conditions, Rewards & Core Engine | Ported all 18 new dispatched codecs as `MapCodec`s (`RecordCodecBuilder.mapCodec`): 4 objectives (`profession_commission`, `investigate_clue`, `social_activity`, `negotiate_agreement` + `BuiltinGuides`), 6 conditions, 8 rewards; merged `PlayerQuestData` (`SCHEMA_VERSION = 2`, `isEmpty()`, `copyFrom()`, `computeLogDigest`), `ActiveQuest`, `PendingHeartsData`, `PendingItemRewards`, `QuestHistory`, `QuestDefinition.narrativeMeta` (appended after `guidance`), `JournalService` cross-dimension aggregation, `ProjectManager.syncRelevantProjects`, `QuestManager` (`acceptOpportunity`, `syncLogIfDirty`, `QuestWithdrawnEvent`), `QuestProgressEvents`, and `[narrative]` config section (`ModConfigSpec`, root `[narrative]`) |
| Ecosystem & sibling event bridges | Ported `ReflectiveEvents` (`NeoForge.EVENT_BUS.addListener`), `FutureIntegrationContracts`, `MobCompatBridge`, `ImmersiveCraftingCompat`, `RunicSkillsCompat`, `RunicClassesCompat`, `RunicRacesCompat`, `RunicGodsCompat`, `RpgLoreCompat`; initially omitted Forge-only Kingdoms classes (later added in 2.0.2 full parity); bridged `MCAReputation 0.6.6` & `MCACrime 0.9.7` events and Townstead Roots SPI |
| Protocol `"22"` & 4-Tab Client UI | Upgraded `QuestNetwork.PROTOCOL_VERSION` to `"22"` (`37` `CustomPacketPayload` channels initially; later bumped to `"23"` / `40` channels in 2.0.2 full parity); ported `OpportunitiesScreen`, `ChronicleScreen` (1.21.1 `renderBackground` panel/content pattern), `NarrativeToast`, `ClientWorldAffairsData`, `McaQuestsClientApi` 2.0 views, and choice UI in `QuestDetailScreen`/`QuestLogScreen` |
| Content, Schemas, Locales & Docs | Mirrored `circumstances/` (`24`), `narrative_dialogue/` (`6`), `profession_categories/` (`16`), `story_archetypes/` (`24`), `schemas/` (`7`), `datapack_samples/11..12` (`pack_format: 48`), all `5,469` translation keys across 4 locales (`282` quests in `2.0.2`) |

## 2.0.2 Full Parity Update

Achieved 100% feature, API, content, localization, UI, and test parity between Forge `1.20.1` and NeoForge `1.21.1`:

- **Runecraft Living Economy, Civic Modules & Notice Board**: Ported `block/NoticeBoardBlock`, `NoticeBoardBlockEntity`, `client/NoticeBoardScreen`, `client/ReturnSummaryScreen`, `narrative/economy/*`, `narrative/civic/*`, `narrative/epistemic/*`, `narrative/justice/*`, `narrative/fieldwork/*`, `narrative/simulation/*`, `narrative/succession/*`, `narrative/traditions/*`, `narrative/guild/*`, `narrative/commerce/*`, `sounds.json`, `ModSounds`, `QuestAudio`, Notice Board blockstate/models/texture, and singular `1.21.1` `recipe/notice_board.json` & `loot_table/blocks/notice_board.json`.
- **MCA: Kingdoms & External Map Points**: Ported `compat/KingdomIntegration`, `compat/KingdomCompatProvider`, `compat/KingdomNarrativeBridge`, `quest/kingdom/*`, `quest/InstitutionalCommissionBridge`, `quest/condition/KingdomStandingCondition`, `quest/condition/InstitutionalServiceAvailableCondition`, `quest/reward/FactionStandingReward`, `state/KingdomBindingSnapshot`, `state/CivicBuildingBinding`, `api/ExternalMapPoint`, `network/ExternalMapPointsS2CPacket`, `kingdom_lifecycle.schema.json`, and `build.gradle` `apiReadModel` closure.
- **Networking (`PROTOCOL_VERSION = "23"`)**: Added `ExternalMapPointsS2CPacket`, `S2COpenNoticeBoardPacket`, and `S2CReturnSummaryPacket` (`CustomPacketPayload` + `StreamCodec<RegistryFriendlyByteBuf, ...>` using `NetComponents`) to `QuestNetwork` (`40` payloads total: `18` C2S + `22` S2C) and `ClientPayloadHandlers`.
- **Data, Locales & Tests**: Mirrored all `282` bundled quests, `5,513` identical locale keys across all 4 languages, `mobcompat_quests` updates, updated cinematic textures, Townstead building/situation/lifecycle hardening (`LegacySyntheticBuildingVerifier`, `TriStateCondition`, `TownsteadBuildingAssessment`, 4 new Townstead regression test suites, and `/mcaquests compat townstead buildings` + `/mcaquests repair ... accept-building`), and all 18 remaining Forge audit tests (`LivelihoodsVerbsAndFieldworkTest` adapted to immutable `DataComponents.CUSTOM_DATA` / `CustomData.update`).

## 2.0.3 Full Audit & Cross-Loader Parity Update

Resolved all 39 audit findings (`HIGH-01`..`HIGH-13`, `MED-01`..`MED-20`, `LOW-01`..`LOW-06`) and all 4 High-Value Improvements (`HV-01`..`HV-04`) identically across Forge `1.20.1` and NeoForge `1.21.1`, verified by `LoaderContractParityTest` and `52/52` live dedicated-server reliability fixture assertions on both loaders:

- **Persistence & Migration (`PlayerQuestData.SCHEMA_VERSION = 3`)**: Added `QuestStateMigration`, read-only future-schema quarantine, `PendingItemRewards.unresolved_stacks` (with DataFixer conversion on NeoForge), and NeoForge's 16-combination `IMPORTED > FAILED > ABSENT` `ForgeCapsMigration` matrix.
- **Scheduling, Ownership & Settlement**: Fixed `QuestProgressEvents.due` overflow on `Long.MIN_VALUE`, `QuestHistory` cooldown pruning, and Townstead wake cleanup; removed NeoForge's erroneous `onQuestFailedOrAbandoned` call on solo completion (`HIGH-02`) and unified `OpportunityManager.onQuestTerminal`; added `OpportunityEligibility`, `ObjectiveSettlementPlan` (exact bipartite allocation + heirloom uniqueness), `RewardGrantLedger` + `RewardEconomyGuard.runGuarded` (`UNPAID` vs `UNCERTAIN_EXTERNAL` `REVIEW`), and non-evicting split `DelayedConsequenceSavedData` + `consequence_receipts`.
- **Lifecycle, Validation & Server Bounds**: Added `TargetDeathReconciler` + `DeadGiversData.target_watches`, `QuestFailedEvent.Reason.GRAPH_FAILED`, `ActiveQuest.GraphRecovery` quarantine, `CompatRegistry.HookHealth` + `/mcaquests debug hooks`, atomic 5-registry `NarrativeReloadBatch` + `NarrativeValidationResult`, `QuestWireLimits`, independent `1200`-tick maintenance intervals, live-only opportunity caps + persisted `archetype_cooldowns`, distinct `offscreenTimeMode` accrual + `CIRCUMSTANCE_PROGRESSED`, bounded 16-stack `ItemRewardDelivery.flush`, and `OrderSettlementLedger.ReceiptPage` (`OK`/`GAP`).
- **Protocol `"25"`, Coalesced UI Sync & Telemetry**: Coordinated protocol bump to `"25"` (`QuestTurnInC2SPacket` exact `instance`, `C2SAcceptOpportunityPacket` `expectedRevision`, `C2SSelectQuestChoicePacket` bounded `expectedNodeId`, `OpportunitySummary` `revision`/`canClaim`/`reasonKey`), shared `PacketRequests` rate budget on all C2S narrative handlers, coalesced `WorldAffairsSync` (<= 1 snapshot/player/tick), `ClientWorldAffairsData.samePendingChoices`, `JournalLayoutKey` O(1) cache with `ScrollAnchor` & action-ID focus recovery, `RecoveryReasons` across all `5,545` keys in 4 locales, and opt-in `enablePerfTelemetry` + `/mcaquests debug perf`.

## 2.0.4 Village Food Measurement & Low-Food Situation Fix

Mirrored the `2.0.4` fix identically across Forge `1.20.1` and NeoForge `1.21.1` (using `stack.has(DataComponents.FOOD)` on 1.21.1 vs `stack.isEdible()` on 1.20.1):

- **`McaBinding.MANIFEST` & `McaHandles.villageStorageOpt`**: Added the optional building members (`BUILDING_GET_POS0`, `BUILDING_GET_POS1`, `BUILDING_GET_BLOCK_COUNT`, `BUILDING_GET_BLOCKS`) to `McaBinding.MANIFEST` and distinguished unbound `storageBuffer` reads via `Optional<List<ItemStack>>`.
- **`McaCompat.getVillageFoodCount` & `VillageEconomy.observe`**: Counted edible items across loaded MCA `storage` building containers (with chunk-load safety and double-chest deduplication) plus any edible items in `Village.storageBuffer`, returning empty when no observable food storage exists or any storage block is unloaded; kept Notice Board pantry orders working via `McaCompat.villageExists` + `.orElse(0)`.
- **Edge-triggered `low_food` detection (`SituationDetectors`, `TriggerSignal`, `LowFoodTrigger`)**: Seeded a persisted per-village food baseline in `TownsteadSignalStateSavedData` and fired `low_food` only on downward threshold crossings, eliminating spurious "Empty Granaries" toasts on world entry and empty tax vaults.
