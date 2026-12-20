# Public Integration & Extension API (`2.0.3`)

MCA: Quests exposes a strict compile-only API surface (`apiJar`, un-obfuscated Official/Mojmap signatures, zero mod resources) under `dev.otectus.mcaquests.api.**` alongside documented domain read-model types (including `RewardGrantLedger` and `QuestManager.OpportunityAcceptResult` in `2.0.3`) verified by `ApiJarClosureTest` and `verifyApiJar`.

> [!IMPORTANT]
> Companion mods must treat `mcaquests-<version>-api.jar` (`1.20.1` Forge) or `mcaquests-neoforge-<version>-api.jar` (`1.21.1` NeoForge) as `compileOnly`. Never shadow or shade `dev.otectus.mcaquests.*` classes into an add-on jar, and never statically link optional integration internals.

---

## 1. Narrative Server API (`dev.otectus.mcaquests.api.narrative.NarrativeApi`)

All write/publish methods validate `server.isSameThread()`. Query methods return immutable snapshots (`CircumstanceView`, `NarrativeEventView`, `OpportunityView`, `HistoricalRecordView`, `NpcProfileView`).

| Method | Thread Requirement | Purpose |
| :--- | :--- | :--- |
| `registerEventType(id, schemaVersion, category, defaultTtlTicks, dedupeWindowTicks, persistAcrossReload)` | Any setup thread | Registers a versioned external `NarrativeEventType`. |
| `publishEvent(server, typeId, sourceModId, authoritative, dimension, settlementId, pos, actorNpcs, subjectPlayers, payload, correlationId, causeEventId, dedupeKey)` | Server thread | Publishes a correlated, deduplicated event onto `NarrativeEventBus` (returns `PublishOutcome` string name). |
| `subscribeEvents(subscriberId, Consumer<NarrativeEventView>)` / `unsubscribeEvents(id)` | Any thread | Receives safely queued narrative events matching the subscription filter. |
| `recentEvents(limit)` | Any thread | Returns the newest bounded recent-event snapshots (up to `128`). |
| `openCircumstance(server, typeId, category, provenance, scope, dimension, settlementId, severity, urgency, durationTicks, sourceModId, externalKey, initialNpcUuid)` | Server thread | Opens or updates a world circumstance after checking contradiction rules & capacity caps. |
| `resolveCircumstance(server, circumstanceId, outcomeTag, resolverId)` | Server thread | Transitions an active circumstance to `RESOLVED`, retires linked opportunities, and records history. |
| `liveCircumstances(server)` / `liveCircumstancesForSettlement(server, dimension, settlementId)` | Any thread | Lists live persistent circumstances globally or per `(dimension, settlementId)`. |
| `availableOpportunities(server)` | Any thread | Lists live `AVAILABLE` and claimed emergent opportunities across settlements. |
| `recentHistory(server, limit)` | Any thread | Returns persisted `HistoricalRecordView` records (facts & rumors). |
| `npcProfile(server, npcUuid)` | Any thread | Queries lazy derived NPC motivations, recent episodic memories, and active endeavor summary. |
| `notifyConversationTopic(player, npcUuid, topicKey)` | Server thread | Signals conversation progress hooks cleanly from companion dialogue mods. |

---

## 2. Service Provider Contracts (`dev.otectus.mcaquests.api.integration.*`)

Companion mods register adapters idempotently across **16 SPI interfaces** (`IntegrationContracts`) through static methods on `IntegrationContracts` (replacing any earlier registration with matching provider ID):

| SPI Interface | Registration Method | Contract Summary & Consumers |
| :--- | :--- | :--- |
| `WorldCircumstanceContributor` | `registerCircumstanceContributor` | Vetoes contradicting generated circumstances (`contradictionReason(...)`) and exposes external circumstance snapshots. |
| `NarrativeEventPublisher` | `registerEventPublisher` | Receives filtered `NarrativeEventView` callbacks (`acceptsType`, `onEventDispatched`). |
| `NpcAutonomyDelegate` | `registerAutonomyDelegate` | Claims physical execution (`ownsNpc`, `advanceEndeavor`) for companion AI mods instead of abstract off-screen progression. |
| `ProfessionSkillProvider` | `registerSkillProvider` | Reads skill levels/active classes and grants skill XP (`RunicSkillsCompat`, `RunicClassesCompat`, custom RPG mods). |
| `CulturalIdentityProvider` | `registerCulturalProvider` | Provides player race/culture/family group & NPC heritage without flattening NPC individuality (`RunicRacesCompat`, `Townstead Roots`, future `Runic Roots`). |
| `EconomyAccountingProvider` | `registerEconomyProvider` | Provides authoritative player balance checks, debits, and transaction-safe credits (`RewardEconomyGuard`, future `MCA: Commerce`). |
| `SocialActivityProvider` | `registerSocialActivityProvider` | Lists active invitations and schedules informal social activities (`social_activity`, `social_invitation`, future `MCA: Activities`). |
| `CommerceContractProvider` | `registerCommerceProvider` | Exposes market shortage/price multipliers, player business roles, and registers `trade_agreement` contracts (future `MCA: Commerce`). |
| `GuildOrganizationProvider` | `registerGuildProvider` | Reads guild memberships/ranks and awards organization recognition (`Kingdoms OrganizationApi`, future `MCA: Guilds`). |
| `CulturalTraditionProvider` | `registerTraditionProvider` | Supplies regional customs, ceremonies, festivals, and seasonal obligations (future `MCA: Traditions`). |
| `WorldChronicleProvider` | `registerChronicleProvider` | Receives historically significant records from `WorldHistoryService` (Townstead Chronicles today; future `Runic Chronicles`). |
| `PackRulesProvider` | `registerPackRulesProvider` | Supplies dynamic archetype filters, weight multipliers, and reward scaling for modpack rules (future `Runecraft Core`). |
| `ItemQualityAdapter` | `registerItemQualityAdapter` | Inspects basic item craftsmanship quality score, grade, condition, and maker provenance. |
| `EconomyMarketContract` | `registerEconomyMarketContract` | Supplies live `MarketQuantities` (`usableStock`, `protectedReserve`, `incomingCommittedSupply`, `outgoingCommittedDemand`) for order sizing and scarcity checks. |
| `ItemProvenanceContract` | `registerProvenanceContract` | Full 4D item inspection (grade, `faulty`, finish, hide traits, cut style, binding tier, maker's mark, 3-line inscription, `artifactUuid`, `reproduction`). |
| `BlockPermissionContract` | `registerBlockPermissionContract` | Negotiates land-claim & structural block placement permissions (`BlockPermissionGuard`), degrading gracefully to virtual chronicle entries on protected land. |

---

## 3. Forge / NeoForge Bus Domain Events (`dev.otectus.mcaquests.api.event.*`)

All lifecycle events post on `MinecraftForge.EVENT_BUS` (`1.20.1` Forge) or `NeoForge.EVENT_BUS` (`1.21.1` NeoForge):

- **Quest Lifecycle:** `QuestAcceptedEvent`, `QuestDeclinedEvent`, `QuestReadyEvent`, `QuestCompletedEvent`, `QuestAbandonedEvent`, `QuestFailedEvent` (including `Reason.GRAPH_FAILED` in `2.0.3`), `QuestWithdrawnEvent`, `QuestCompletionReceiptReadyEvent`
- **2.0.0+ Branching & World Narrative:**
  - `CircumstanceEvent` (`Opened`, `Escalated`, `Resolved`, `Expired`) and `NarrativeEventTypes.CIRCUMSTANCE_PROGRESSED` (`2.0.3`)
  - `OpportunityEvent` (`Created`, `Claimed`, `Retired`)
  - `QuestChoiceSelectedEvent`
  - `StoryNodeTransitionEvent`
  - `NarrativeEventPublishedEvent`
- **Progression & Living Village:** `ProjectEvent`, `SituationResolvedEvent`, `ReputationTierReachedEvent`, `TitleGrantedEvent`

---

## 4. Client Read Model (`McaQuestsClientApi` & `api.client.*`)

All existing `1.8.2` / `1.9.0` methods (`revision()`, `revisionNumber()`, `activeQuests()`, `archive()`, `projects()`, `tracked()`, `quest(key)`, `track(key)`, `untrack()`, `openQuestLog(key)`) and `2.0.0` `ClientOpportunityView` / `ClientChronicleView` / `ClientChoiceView` record signatures remain backwards compatible (`VERSION = 1`). Under Protocol `"25"`, internal sync payloads also carry server-authoritative `canClaim` / `claimBlockedReasonKey` / `revision` metadata for opportunity UI controls and `expectedNodeId` bindings for branching choice packets.

- `McaQuestsClientApi.opportunities()` -> `List<ClientOpportunityView>` (available/claimed emergent opportunities with parent circumstance ID, settlement ID/name, ownership, discovery channel, informal invitation flag, claim counts)
- `McaQuestsClientApi.chronicle()` -> `List<ClientChronicleView>` (recent world chronicle summaries tagged by `reliability` `"verified_fact"` vs `"rumor"`, `significance`, category, game time)
- `McaQuestsClientApi.pendingChoices(String instanceKey)` -> `List<ClientChoiceView>` (available vs locked branching narrative choices for an active quest copy)

---

## 5. Registry, Dialogue & External Contract APIs

- `dev.otectus.mcaquests.api.McaQuestsApi` — Register custom `QuestObjectiveType`, `QuestRewardType`, `QuestConditionType`, read completion receipts, and inspect active quest status.
- `dev.otectus.mcaquests.api.ExternalContractApi` (`contractVersion = 1`) — File server-authoritative frozen delivery contracts (`start`, `deliveries`, `acknowledgeDelivery`, `status`, `cancel`, `failQuest`, `rewardProgress`, `adoptConsumer`). In `2.0.3`, `OrderSettlementLedger.pollReceiptsSince(cursor, limit)` returns a `ReceiptPage` tagged `Status.OK` or `Status.GAP` when pruning evicted older receipts so consumers can resync explicitly.
- `dev.otectus.mcaquests.api.QuestDialogueHooks` & `QuestDialogueResolver` — Supply voiced or context-aware villager quest lines with graceful datapack fallback.
- `dev.otectus.mcaquests.api.guide.*` — Custom `ObjectiveGuideProvider` support integrating into HUD tracker, 3D Wayfinder markers, map overlays, and Action Lens.
