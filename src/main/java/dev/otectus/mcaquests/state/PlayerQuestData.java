package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.api.QuestCompletionReceipt;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * All of a player's MCA quest state — active quests, history, titles, progression stats and the offers
 * each villager is currently showing them — held in a data attachment and serialised to the player's NBT
 * (spec section 15). Server-authoritative; never trust a client copy.
 */
public final class PlayerQuestData implements INBTSerializable<CompoundTag> {

    /** Top-level attachment save schema version (v1 legacy, v2 2.0.0, v3 2.0.3 recovery/versioned). */
    public static final int SCHEMA_VERSION = QuestStateMigration.CURRENT_SCHEMA_VERSION;

    private int loadedSchemaVersion = SCHEMA_VERSION;
    @javax.annotation.Nullable
    private CompoundTag preservedIncompatibleRoot;
    @javax.annotation.Nullable
    private String incompatibleRootReason;
    private boolean readOnlyWarningEmitted;

    private final List<ActiveQuest> active = new ArrayList<>();
    /** Unreadable entries survive a save for recovery without preventing the player from logging in. */
    private final List<CompoundTag> unreadableActive = new ArrayList<>();
    private final QuestHistory history = new QuestHistory();
    private final PlayerTitles titles = new PlayerTitles();
    private final ProgressionStats stats = new ProgressionStats();
    private final OfferSessions offers = new OfferSessions();
    private final PendingItemRewards pendingItems = new PendingItemRewards();
    private final CompletionReceiptOutbox completionReceipts = new CompletionReceiptOutbox();
    private final ExternalContractLedger externalContracts = new ExternalContractLedger();
    private final RewardGrantLedger rewardGrants = new RewardGrantLedger();
    /** Unreadable held-reward entries preserved verbatim for operator inspection (LOW-01). */
    private final List<CompoundTag> unreadableHeldRewards = new ArrayList<>();
    private final java.util.Set<String> knowledgeFlags = new java.util.LinkedHashSet<>();
    private final java.util.Map<String, Integer> professionRecognition = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, String> apprenticeships = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> tradeAgreements = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> grantedRewardTokens = new java.util.LinkedHashSet<>();
    private final java.util.Set<UUID> consequenceReceipts = new java.util.LinkedHashSet<>();
    private final java.util.Map<String, dev.otectus.mcaquests.narrative.opportunity.QuestOutcome> questOutcomes = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, Integer> audienceStanding = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> unlockedVerbs = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> mutedInvitationCategories = new java.util.LinkedHashSet<>();
    private long invitationQuietUntilDay = -1L;
    private boolean invitationCloseContactsOnly = false;
    private String cachedHeritage = "";
    private long lastSeenBusinessDay = -1L;

    private int activeIndexVersion;
    private int cachedEscortIndexVersion = -1;
    private int cachedEscortRegistryGen = -1;
    private boolean cachedHasEscortObjective;
    private int cachedPollingIndexVersion = -1;
    private int cachedPollingRegistryGen = -1;
    private boolean cachedHasPollingObjectives;

    /** Emergent narrative knowledge flags unlocked through choices, investigations, and dialogue. */
    public java.util.Set<String> knowledgeFlags() {
        return java.util.Collections.unmodifiableSet(knowledgeFlags);
    }

    public boolean hasKnowledgeFlag(String flag) {
        return flag != null && knowledgeFlags.contains(flag);
    }

    public boolean addKnowledgeFlag(String flag) {
        if (isReadOnlyPreserved()) {
            return false;
        }
        if (flag != null && !flag.isBlank() && knowledgeFlags.size() < 512) {
            String key = flag.trim();
            if (key.startsWith("verb:")) {
                dev.otectus.mcaquests.narrative.progression.DisciplineVerbRegistry.InteractionVerb
                        .byId(key.substring(5)).ifPresent(verb -> unlockVerb(verb.id()));
            }
            return knowledgeFlags.add(key);
        }
        return false;
    }

    /** Per-profession-category standing points earned via commissions and mentoring. */
    public java.util.Map<String, Integer> professionRecognition() {
        return java.util.Collections.unmodifiableMap(professionRecognition);
    }

    public int professionRecognitionScore(String categoryId) {
        return categoryId == null ? 0 : professionRecognition.getOrDefault(categoryId, 0);
    }

    public int addProfessionRecognition(String categoryId, int delta) {
        if (isReadOnlyPreserved()) {
            return professionRecognitionScore(categoryId);
        }
        if (categoryId == null || categoryId.isBlank() || delta == 0) {
            return professionRecognitionScore(categoryId);
        }
        if (professionRecognition.size() >= 128 && !professionRecognition.containsKey(categoryId)) {
            return 0;
        }
        int next = Math.max(0, Math.min(10000, professionRecognitionScore(categoryId) + delta));
        professionRecognition.put(categoryId, next);
        return next;
    }

    /** Granted apprenticeships keyed by category id -> rank/mentor descriptor. */
    public java.util.Map<String, String> apprenticeships() {
        return java.util.Collections.unmodifiableMap(apprenticeships);
    }

    public boolean hasApprenticeship(String categoryId) {
        return categoryId != null && apprenticeships.containsKey(categoryId);
    }

    public void grantApprenticeship(String categoryId, String rank) {
        if (isReadOnlyPreserved()) {
            return;
        }
        if (categoryId != null && !categoryId.isBlank() && apprenticeships.size() < 64) {
            apprenticeships.put(categoryId.trim(), rank == null ? "apprentice" : rank.trim());
        }
    }

    /** Established settlement or merchant trade agreement tokens. */
    public java.util.Set<String> tradeAgreements() {
        return java.util.Collections.unmodifiableSet(tradeAgreements);
    }

    public boolean hasTradeAgreement(String agreementId) {
        return agreementId != null && tradeAgreements.contains(agreementId);
    }

    public void addTradeAgreement(String agreementId) {
        if (isReadOnlyPreserved()) {
            return;
        }
        if (agreementId != null && !agreementId.isBlank() && tradeAgreements.size() < 128) {
            tradeAgreements.add(agreementId.trim());
        }
    }

    /** Read-only check against legacy reward idempotency tokens without mutating or evicting. */
    public boolean hasRewardTokenPaid(String token) {
        return token != null && !token.isBlank() && grantedRewardTokens.contains(token);
    }

    /** Idempotency ledger token preventing duplicate one-time reward payouts per quest copy. */
    public boolean markRewardTokenPaid(String token) {
        if (isReadOnlyPreserved()) {
            return false;
        }
        if (token == null || token.isBlank()) {
            return true;
        }
        // Check existing membership BEFORE any eviction so a boundary entry can never be evicted and re-admitted.
        if (grantedRewardTokens.contains(token)) {
            return false;
        }
        if (grantedRewardTokens.size() >= 512) {
            var it = grantedRewardTokens.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        return grantedRewardTokens.add(token);
    }

    /** Bounded per-player idempotent receipts for delivered delayed personal consequences (HIGH-10 / T1.6). */
    public static final int SOFT_MAX_CONSEQUENCE_RECEIPTS = 1024;

    public java.util.Set<UUID> consequenceReceipts() {
        return java.util.Collections.unmodifiableSet(consequenceReceipts);
    }

    public boolean hasConsequenceReceipt(UUID id) {
        return id != null && consequenceReceipts.contains(id);
    }

    public boolean recordConsequenceReceipt(UUID id) {
        if (isReadOnlyPreserved() || id == null) {
            return false;
        }
        return consequenceReceipts.add(id);
    }

    /** Prunes oldest receipts above the soft cap while keeping every live world-store UUID pinned. */
    public void pruneConsequenceReceipts(java.util.Set<UUID> pinnedLiveIds) {
        if (isReadOnlyPreserved() || consequenceReceipts.size() <= SOFT_MAX_CONSEQUENCE_RECEIPTS) {
            return;
        }
        java.util.Set<UUID> pinned = pinnedLiveIds == null ? java.util.Set.of() : pinnedLiveIds;
        var it = consequenceReceipts.iterator();
        while (it.hasNext() && consequenceReceipts.size() > SOFT_MAX_CONSEQUENCE_RECEIPTS) {
            UUID candidate = it.next();
            if (!pinned.contains(candidate)) {
                it.remove();
            }
        }
    }

    public RewardGrantLedger rewardGrants() {
        return rewardGrants;
    }

    /** Records one of the six explicit 2.0.0 terminal outcomes per quest/instance key. */
    public void recordQuestOutcome(String key, dev.otectus.mcaquests.narrative.opportunity.QuestOutcome outcome) {
        if (isReadOnlyPreserved()) {
            return;
        }
        if (key != null && !key.isBlank() && outcome != null) {
            if (questOutcomes.size() >= 512 && !questOutcomes.containsKey(key)) {
                var it = questOutcomes.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            questOutcomes.put(key, outcome);
        }
    }

    public java.util.Optional<dev.otectus.mcaquests.narrative.opportunity.QuestOutcome> questOutcome(String key) {
        return key == null ? java.util.Optional.empty() : java.util.Optional.ofNullable(questOutcomes.get(key));
    }

    public java.util.Map<String, dev.otectus.mcaquests.narrative.opportunity.QuestOutcome> questOutcomes() {
        return java.util.Collections.unmodifiableMap(questOutcomes);
    }

    /** Six-audience standing scores keyed by audience serialized id (or audience + ":" + scope). */
    public int audienceStanding(String audienceKey) {
        return audienceKey == null ? 0 : audienceStanding.getOrDefault(audienceKey, 0);
    }

    public int addAudienceStanding(String audienceKey, int delta) {
        if (isReadOnlyPreserved()) {
            return audienceStanding(audienceKey);
        }
        if (audienceKey == null || audienceKey.isBlank() || delta == 0) {
            return audienceStanding(audienceKey);
        }
        if (audienceStanding.size() >= 256 && !audienceStanding.containsKey(audienceKey)) {
            return 0;
        }
        int next = Math.max(-1000, Math.min(10000, audienceStanding(audienceKey) + delta));
        audienceStanding.put(audienceKey, next);
        return next;
    }

    public void setAudienceStanding(String audienceKey, int value) {
        if (isReadOnlyPreserved()) {
            return;
        }
        if (audienceKey != null && !audienceKey.isBlank() && (audienceStanding.size() < 256 || audienceStanding.containsKey(audienceKey))) {
            audienceStanding.put(audienceKey, Math.max(-1000, Math.min(10000, value)));
        }
    }

    public java.util.Map<String, Integer> allAudienceStanding() {
        return java.util.Collections.unmodifiableMap(audienceStanding);
    }

    /** Actionable interaction verbs unlocked across the 7 Runecraft disciplines. */
    public java.util.Set<String> unlockedVerbs() {
        return java.util.Collections.unmodifiableSet(unlockedVerbs);
    }

    public boolean hasUnlockedVerb(String verbId) {
        return verbId != null && unlockedVerbs.contains(verbId);
    }

    public boolean unlockVerb(String verbId) {
        if (isReadOnlyPreserved()) {
            return false;
        }
        if (verbId != null && !verbId.isBlank() && unlockedVerbs.size() < 128) {
            return unlockedVerbs.add(verbId.trim());
        }
        return false;
    }

    /** Social invitation filter preferences (Runecraft §06, T16: zero punishment). */
    public java.util.Set<String> mutedInvitationCategories() {
        return java.util.Collections.unmodifiableSet(mutedInvitationCategories);
    }

    public boolean muteInvitationCategory(String category, boolean muted) {
        if (isReadOnlyPreserved()) {
            return false;
        }
        if (category == null || category.isBlank()) {
            return false;
        }
        if (muted) {
            return mutedInvitationCategories.size() < 64 && mutedInvitationCategories.add(category.trim());
        }
        return mutedInvitationCategories.remove(category.trim());
    }

    public long invitationQuietUntilDay() {
        return invitationQuietUntilDay;
    }

    public void setInvitationQuietUntilDay(long day) {
        if (isReadOnlyPreserved()) {
            return;
        }
        this.invitationQuietUntilDay = Math.max(-1L, day);
    }

    public boolean invitationCloseContactsOnly() {
        return invitationCloseContactsOnly;
    }

    public void setInvitationCloseContactsOnly(boolean closeOnly) {
        if (isReadOnlyPreserved()) {
            return;
        }
        this.invitationCloseContactsOnly = closeOnly;
    }

    public String cachedHeritage() {
        return cachedHeritage;
    }

    public void setCachedHeritage(String heritage) {
        if (isReadOnlyPreserved()) {
            return;
        }
        this.cachedHeritage = heritage == null ? "" : heritage.trim();
    }

    public long lastSeenBusinessDay() {
        return lastSeenBusinessDay;
    }

    public void setLastSeenBusinessDay(long day) {
        if (isReadOnlyPreserved()) {
            return;
        }
        this.lastSeenBusinessDay = Math.max(-1L, day);
    }

    /** External contracts' delivery receipts and outcomes (1.9.1). */
    public ExternalContractLedger externalContracts() {
        return externalContracts;
    }

    /**
     * Adds {@code to} to the frozen cohort of every receipt still owed to {@code from} that carries an institutional or
     * external binding (1.9.1): the consumer rename {@code ExternalContractApi} documents. Returns how many it adopted.
     */
    public int adoptCompletionConsumer(ResourceLocation from, ResourceLocation to, long now) {
        if (isReadOnlyPreserved()) {
            return 0;
        }
        int count = completionReceipts.adoptConsumer(from.toString(), to.toString(), now);
        externalContracts.adoptConsumer(from.toString(), to.toString());
        for (ActiveQuest quest : active) {
            quest.adoptExternalConsumer(from.toString(), to.toString());
        }
        return count;
    }

    public PendingItemRewards pendingItems() { return pendingItems; }

    /** Internal completion pipeline hook. Add-ons read the immutable API through {@code McaQuestsApi}. */
    public boolean canCaptureCompletionReceipt(long now) {
        return completionReceipts.canAppend(now);
    }

    /** Variant that also checks capacity/validity for an active quest's external consumer. */
    public boolean canCaptureCompletionReceipt(ActiveQuest active, long now) {
        return completionReceipts.canAppendFor(active, now);
    }

    /** True only while at least one add-on is actively polling for future completion evidence. */
    public boolean shouldCaptureCompletionReceipt(long now) {
        return completionReceipts.shouldCapture(now);
    }

    /** True only while this exact consumer will be frozen into a newly appended receipt's cohort. */
    public boolean hasActiveCompletionReceiptConsumer(ResourceLocation consumer, long now) {
        return completionReceipts.hasActiveConsumer(consumer, now);
    }

    /** Internal completion pipeline hook; the returned receipt is hidden until marked durable. */
    public QuestCompletionReceipt captureCompletionReceipt(UUID playerId, ActiveQuest active, long now) {
        return completionReceipts.append(playerId, active, now);
    }

    public List<QuestCompletionReceipt> readCompletionReceipts(ResourceLocation consumer, int limit, long now) {
        return completionReceipts.read(consumer, limit, now);
    }

    public boolean acknowledgeCompletionReceipt(ResourceLocation consumer, UUID epoch, UUID receiptId) {
        return completionReceipts.acknowledge(consumer, epoch, receiptId);
    }

    public boolean completionReceiptWasAcknowledged(ResourceLocation consumer, UUID receiptId) {
        return completionReceipts.wasAcknowledged(consumer, receiptId);
    }

    public void rollbackCompletionReceiptAcknowledgement(ResourceLocation consumer, UUID receiptId,
                                                          boolean previouslyAcknowledged) {
        completionReceipts.rollbackAcknowledgement(consumer, receiptId, previouslyAcknowledged);
    }

    public boolean completionReceiptAcknowledged(ResourceLocation consumer, UUID epoch, UUID receiptId) {
        return completionReceipts.isAcknowledged(consumer, epoch, receiptId);
    }

    public void markCompletionReceiptDurable(UUID receiptId) {
        completionReceipts.markDurable(receiptId);
    }

    public Optional<QuestCompletionReceipt> completionReceipt(UUID receiptId) {
        return completionReceipts.receipt(receiptId);
    }

    public boolean completionReceiptDurable(UUID receiptId) {
        return completionReceipts.isDurable(receiptId);
    }

    public List<QuestCompletionReceipt> pendingCompletionReceiptDurability() {
        return completionReceipts.pendingDurability();
    }

    public String completionReceiptStatus() {
        return completionReceipts.status();
    }

    /**
     * What this player has chosen to be guided by (1.9.0): recommendations, one exact task, or nothing.
     *
     * <p>Replaces the single nullable {@code tracked} reference, whose null had to mean both "pick for
     * me" and "show nothing". A player with no saved data starts on recommendations.
     */
    private GuidanceSelection selection = GuidanceSelection.AUTO;
    /**
     * Whether finishing the followed task hands guidance back to recommendations (the default) or
     * leaves it off until the player picks again. The player's own preference, sent by their client.
     */
    private boolean autoAdvance = true;
    /**
     * Set when a pre-1.9.0 save was migrated to guidance off, until the player has been told once. Not
     * saved: it is consumed on the first guidance pass after the load that set it, seconds later.
     */
    private boolean guidanceNotice;
    private final KnownPlaces knownPlaces = new KnownPlaces();

    /** True once {@link ForgeCapsMigration} has pulled this player's 1.20.1 Forge capability data in. */
    private boolean migratedFromForge;

    public List<ActiveQuest> active() {
        return active;
    }

    public QuestHistory history() {
        return history;
    }

    public PlayerTitles titles() {
        return titles;
    }

    public ProgressionStats stats() {
        return stats;
    }

    public OfferSessions offers() {
        return offers;
    }

    /** The player's guidance choice. A focus on a quest that is no longer held reads as recommendations. */
    public GuidanceSelection selection() {
        if (selection.focusesQuest() && active.stream().noneMatch(selection::matches)) {
            return GuidanceSelection.AUTO;
        }
        return selection;
    }

    public void setSelection(GuidanceSelection chosen) {
        if (isReadOnlyPreserved()) {
            return;
        }
        selection = chosen == null ? GuidanceSelection.AUTO : chosen;
    }

    public boolean autoAdvance() {
        return autoAdvance;
    }

    public void setAutoAdvance(boolean value) {
        if (isReadOnlyPreserved()) {
            return;
        }
        autoAdvance = value;
    }

    /** True once, for a player whose pre-1.9.0 save was migrated to guidance off. */
    public boolean consumeGuidanceNotice() {
        boolean pending = guidanceNotice;
        guidanceNotice = false;
        return pending;
    }

    /** Where this player's quest people and portals were last read. */
    public KnownPlaces knownPlaces() {
        return knownPlaces;
    }

    /**
     * The quest the player is following, when they are focused on one and still hold it.
     *
     * <p>A focus carried over from a pre-1.9.0 save names a quest and its giver only; the first time it
     * is resolved it is bound to that copy's instance id, so it cannot later attach itself to another
     * acceptance of the same quest.
     */
    public Optional<ActiveQuest> trackedQuest() {
        if (!selection.focusesQuest()) {
            return Optional.empty();
        }
        Optional<ActiveQuest> found = active.stream().filter(selection::matches).findFirst();
        // Bound only to an instance id the copy already has. Reading the followed quest must never mint
        // one: that would write to a save nobody changed (the same rule logInstanceKey keeps).
        if (found.isPresent() && selection.instance() == null && found.get().instanceIfPresent().isPresent()) {
            selection = new GuidanceSelection(selection.mode(), selection.questId(), selection.villagerUuid(),
                    found.get().instanceIfPresent().get(), selection.objectiveKey(), selection.projectKey());
        }
        return found;
    }

    /** The followed quest as the pre-1.9.0 reference, for the callers and saves that still read one. */
    public Optional<TrackedQuest> tracked() {
        return trackedQuest().map(quest -> new TrackedQuest(quest.questId(), quest.villagerUuid()));
    }

    /** Follows {@code quest}, or returns to recommendations when it is {@code null}. */
    public void setTracked(ActiveQuest quest) {
        if (isReadOnlyPreserved()) {
            return;
        }
        selection = quest == null ? GuidanceSelection.AUTO : GuidanceSelection.quest(quest, "");
    }

    /**
     * Follows {@code quest} when the player is on recommendations and following nothing. Kept for add-ons
     * built against 1.8; since 1.9.0 acceptance itself no longer pins a quest, and a player who chose
     * guidance off stays off.
     *
     * @deprecated since 1.9.0; set a {@link GuidanceSelection} instead
     */
    @Deprecated
    public void trackIfNothingTracked(ActiveQuest quest) {
        if (selection.mode() == dev.otectus.mcaquests.quest.guidance.GuidanceMode.AUTO && quest != null) {
            setTracked(quest);
        }
    }

    /** True when {@code quest} is the one being followed. */
    public boolean isTracked(ActiveQuest quest) {
        return selection.matches(quest);
    }

    public int activeCount() {
        return active.size();
    }

    public Optional<ActiveQuest> find(ResourceLocation questId, UUID villager) {
        return active.stream()
                .filter(q -> q.questId().equals(questId) && q.villagerUuid().equals(villager))
                .findFirst();
    }

    public List<ActiveQuest> byVillager(UUID villager) {
        return active.stream().filter(q -> q.villagerUuid().equals(villager)).toList();
    }

    public boolean hasActive(ResourceLocation questId, UUID villager) {
        return find(questId, villager).isPresent();
    }

    /**
     * True when this quest is active with <em>any</em> villager. A quest with no chain is one job, and
     * holding it from two givers at once used to pay it twice: the kill/craft/break events credit every
     * active copy, so one set of kills completed both. Arcs stay per-villager (see
     * {@code OfferFilters.alreadyActive}), which is why this is a second question rather than a change
     * to the one above.
     */
    public boolean hasActive(ResourceLocation questId) {
        return active.stream().anyMatch(q -> q.questId().equals(questId));
    }

    public void add(ActiveQuest quest) {
        if (isReadOnlyPreserved()) {
            return;
        }
        active.add(quest);
        markActiveIndexDirty();
    }

    public void remove(ActiveQuest quest) {
        if (isReadOnlyPreserved()) {
            return;
        }
        active.remove(quest);
        markActiveIndexDirty();
        if (selection.matches(quest)) {
            // The followed task is over. Recommendations take over, or guidance goes quiet until the
            // player picks again, by their own preference; the focus is never moved to another quest.
            selection = autoAdvance ? GuidanceSelection.AUTO : GuidanceSelection.OFF;
        }
    }

    /** Marks the cached active-objective index dirty after direct structural changes. */
    public void markActiveIndexDirty() {
        activeIndexVersion++;
        cachedEscortIndexVersion = -1;
        cachedPollingIndexVersion = -1;
    }

    /** True when at least one active quest contains an {@code EscortEntityObjective}. */
    public boolean hasActiveEscortObjective() {
        if (active.isEmpty()) {
            return false;
        }
        int regGen = dev.otectus.mcaquests.data.QuestRegistry.generation();
        if (cachedEscortIndexVersion == activeIndexVersion && cachedEscortRegistryGen == regGen) {
            return cachedHasEscortObjective;
        }
        boolean found = false;
        for (ActiveQuest quest : active) {
            var baseOpt = dev.otectus.mcaquests.quest.situation.QuestDefinitions.resolve(quest.questId());
            if (baseOpt.isEmpty()) {
                continue;
            }
            var resolved = quest.resolve(baseOpt.get());
            for (var objective : resolved.objectives()) {
                if (objective instanceof dev.otectus.mcaquests.quest.objective.EscortEntityObjective) {
                    found = true;
                    break;
                }
            }
            if (found) {
                break;
            }
        }
        cachedHasEscortObjective = found;
        cachedEscortIndexVersion = activeIndexVersion;
        cachedEscortRegistryGen = regGen;
        return found;
    }

    /** True when at least one active quest contains a polling objective or Townstead objective. */
    public boolean hasPollingObjectives() {
        if (active.isEmpty()) {
            return false;
        }
        int regGen = dev.otectus.mcaquests.data.QuestRegistry.generation();
        if (cachedPollingIndexVersion == activeIndexVersion && cachedPollingRegistryGen == regGen) {
            return cachedHasPollingObjectives;
        }
        boolean found = false;
        for (ActiveQuest quest : active) {
            // Graph-bearing quests must evaluate on the 1 Hz pass even when they carry no polling objective classes (HIGH-06).
            if (quest.graphState() != null) {
                found = true;
                break;
            }
            var baseOpt = dev.otectus.mcaquests.quest.situation.QuestDefinitions.resolve(quest.questId());
            if (baseOpt.isEmpty()) {
                continue;
            }
            var resolved = quest.resolve(baseOpt.get());
            if (resolved.narrativeMeta().flatMap(dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta::graph).isPresent()) {
                found = true;
                break;
            }
            for (var objective : resolved.objectives()) {
                if (objective instanceof dev.otectus.mcaquests.api.PollingObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.VisitBiomeObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.VisitDimensionObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.EscortEntityObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.ProtectEntityObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.CureVillagerObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.EnterStructureObjective
                        || objective instanceof dev.otectus.mcaquests.quest.objective.ReachLocationObjective
                        || (objective instanceof dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective build
                                && build.location().type() == dev.otectus.mcaquests.quest.target.LocationAnchor.Type.TOWNSTEAD_BUILDING)
                        || (objective instanceof dev.otectus.mcaquests.quest.objective.InstallAtSiteObjective install
                                && install.location().type() == dev.otectus.mcaquests.quest.target.LocationAnchor.Type.TOWNSTEAD_BUILDING)) {
                    found = true;
                    break;
                }
            }
            if (found) {
                break;
            }
        }
        cachedHasPollingObjectives = found;
        cachedPollingIndexVersion = activeIndexVersion;
        cachedPollingRegistryGen = regGen;
        return found;
    }

    /** Lightweight structural digest used to skip unchanged 1 Hz quest-log syncs. */
    public long computeLogDigest(int inventoryTimesChanged, int compatReprobeCount, int registryGeneration) {
        long h = 17L;
        h = 31L * h + active.size();
        h = 31L * h + inventoryTimesChanged;
        h = 31L * h + compatReprobeCount;
        h = 31L * h + registryGeneration;
        h = 31L * h + heldRewards.size();
        h = 31L * h + selection.mode().ordinal();
        if (selection.questId() != null) {
            h = 31L * h + selection.questId().hashCode();
        }
        if (selection.villagerUuid() != null) {
            h = 31L * h + selection.villagerUuid().hashCode();
        }
        if (selection.instance() != null) {
            h = 31L * h + selection.instance().hashCode();
        }
        if (selection.objectiveKey() != null) {
            h = 31L * h + selection.objectiveKey().hashCode();
        }
        for (ActiveQuest quest : active) {
            h = 31L * h + quest.questId().hashCode();
            h = 31L * h + quest.villagerUuid().hashCode();
            h = 31L * h + (quest.rewardClaimed() ? 1L : 0L);
            h = 31L * h + (quest.readyNotified() ? 1L : 0L);
            h = 31L * h + quest.suspendedTicks();
            h = 31L * h + quest.situationSuspendedTicks();
            h = 31L * h + quest.transactionFault().map(String::hashCode).orElse(0);
            h = 31L * h + quest.frozenLocations().size();
            h = 31L * h + quest.residentSites().hashCode();
            if (quest.graphState() != null) {
                h = 31L * h + quest.graphState().currentNodeId().hashCode();
                h = 31L * h + quest.graphState().committedObjectiveIndices().hashCode();
            }
            for (var p : quest.allProgress()) {
                h = 31L * h + p.count();
                h = 31L * h + p.elapsedTicks();
                h = 31L * h + (p.extra().getBoolean("startedAway") ? 1 : 0);
                h = 31L * h + p.visitedCount();
                if (p.targetUuid() != null) {
                    h = 31L * h + p.targetUuid().hashCode();
                }
                h = 31L * h + p.extra().getString(
                        dev.otectus.mcaquests.quest.objective.TownsteadBuildingRegisteredObjective.K_LAST_STATUS).hashCode();
                h = 31L * h + p.extra().getLongArray("build_pending_at").length;
            }
        }
        return h;
    }

    /** Rewards that threw during a turn-in, held for an operator (1.7.0). Oldest first. */
    private final java.util.List<HeldQuestReward> heldRewards = new java.util.ArrayList<>();

    public java.util.List<HeldQuestReward> heldRewards() {
        return java.util.Collections.unmodifiableList(heldRewards);
    }

    /** Schema version that was last decoded (or attempted) for this player state. */
    public int loadedSchemaVersion() {
        return loadedSchemaVersion;
    }

    /** True when a future or invalid root was quarantined read-only to prevent silent data loss. */
    public boolean isReadOnlyPreserved() {
        return preservedIncompatibleRoot != null;
    }

    /** Diagnostic reason why this state was quarantined read-only, if any. */
    public Optional<String> incompatibleRootReason() {
        return Optional.ofNullable(incompatibleRootReason);
    }

    /** True once per load when this state is quarantined read-only, so login emits a single operator warning. */
    public boolean consumeReadOnlyWarning() {
        if (preservedIncompatibleRoot == null || readOnlyWarningEmitted) {
            return false;
        }
        readOnlyWarningEmitted = true;
        return true;
    }

    /** True when the player's held-reward ledger can accept {@code additionalNeeded} rows without evicting debt. */
    public boolean canHoldRewards(int additionalNeeded) {
        if (isReadOnlyPreserved()) {
            return false;
        }
        int needed = Math.max(0, additionalNeeded);
        return heldRewards.size() + unreadableHeldRewards.size() + needed <= HeldQuestReward.MAX_PER_PLAYER;
    }

    /** Records a held reward if within capacity; never silently evicts older outstanding debts (MED-16). */
    public boolean tryHoldReward(HeldQuestReward held) {
        if (isReadOnlyPreserved() || held == null) {
            return false;
        }
        if (heldRewards.size() + unreadableHeldRewards.size() >= HeldQuestReward.MAX_PER_PLAYER) {
            dev.otectus.mcaquests.McaQuests.LOGGER.warn(
                    "[MCA: Quests] Refusing to hold additional reward '{}' ({}): held-reward ledger is full ({}/{}); existing debts preserved.",
                    held.questId(), held.rewardType(), heldRewards.size(), HeldQuestReward.MAX_PER_PLAYER);
            return false;
        }
        heldRewards.add(held);
        return true;
    }

    public void holdReward(HeldQuestReward held) {
        tryHoldReward(held);
    }

    public java.util.List<CompoundTag> unreadableHeldRewards() {
        return java.util.Collections.unmodifiableList(unreadableHeldRewards);
    }

    public java.util.Optional<HeldQuestReward> removeHeldReward(int index) {
        if (isReadOnlyPreserved()) {
            return java.util.Optional.empty();
        }
        return index >= 0 && index < heldRewards.size()
                ? java.util.Optional.of(heldRewards.remove(index)) : java.util.Optional.empty();
    }

    public void copyFrom(PlayerQuestData other) {
        if (other.isReadOnlyPreserved()) {
            clearLiveState();
            this.preservedIncompatibleRoot = other.preservedIncompatibleRoot.copy();
            this.incompatibleRootReason = other.incompatibleRootReason;
            this.loadedSchemaVersion = other.loadedSchemaVersion;
            this.readOnlyWarningEmitted = other.readOnlyWarningEmitted;
            this.migratedFromForge = other.migratedFromForge;
            return;
        }
        // Player cloning must not share mutable objective/offer state with the dead entity,
        // and must preserve in-memory receipt durability flags rather than treating cloned saves as disk-flushed.
        HolderLookup.Provider lookup = ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY);
        load(lookup, other.save(lookup), false);
        migratedFromForge = other.migratedFromForge;
    }

    /**
     * True when nothing has ever been recorded for this player.
     *
     * <p>The attachment is created on first read, so "has no data" is a question about the value, not
     * about whether it exists. {@link ForgeCapsMigration} asks it to decide whether importing a legacy
     * Forge blob could overwrite anything.
     */
    public boolean isEmpty() {
        return preservedIncompatibleRoot == null
                && active.isEmpty()
                && unreadableActive.isEmpty()
                && pendingItems.isEmpty()
                && history.isEmpty()
                && titles.isEmpty()
                && stats.isEmpty()
                && offers.isEmpty()
                && !completionReceipts.shouldSave()
                && externalContracts.isEmpty()
                && heldRewards.isEmpty()
                && unreadableHeldRewards.isEmpty()
                && rewardGrants.isEmpty()
                && GuidanceSelection.AUTO.equals(selection)
                && knownPlaces.isEmpty()
                && knowledgeFlags.isEmpty()
                && professionRecognition.isEmpty()
                && apprenticeships.isEmpty()
                && tradeAgreements.isEmpty()
                && grantedRewardTokens.isEmpty()
                && consequenceReceipts.isEmpty()
                && questOutcomes.isEmpty()
                && audienceStanding.isEmpty()
                && unlockedVerbs.isEmpty()
                && mutedInvitationCategories.isEmpty()
                && invitationQuietUntilDay < 0L
                && !invitationCloseContactsOnly
                && cachedHeritage.isEmpty()
                && lastSeenBusinessDay < 0L;
    }

    /** True when this state came from a 1.20.1 Forge player file rather than being written natively. */
    public boolean migratedFromForge() {
        return migratedFromForge;
    }

    /** Records that the legacy import has run, so it never runs again for this player. */
    public void markMigratedFromForge() {
        this.migratedFromForge = true;
    }

    /**
     * The guidance choice of a save written before 1.9.0, which had one nullable followed quest.
     *
     * <ul>
     *   <li>A followed quest stays followed: FOCUS.</li>
     *   <li>No followed quest while holding quests means the player had cleared the pin, because
     *       accepting a quest with nothing followed pinned it automatically. That intent is kept: OFF,
     *       and the player is told once that Auto now exists.</li>
     *   <li>No followed quest and no quests is a player with nothing to have chosen about: AUTO, the
     *       same as a new player.</li>
     * </ul>
     */
    static GuidanceSelection migrateSelection(Optional<TrackedQuest> legacy, boolean holdsQuests) {
        if (legacy.isPresent()) {
            return GuidanceSelection.legacy(legacy.get());
        }
        return holdsQuests ? GuidanceSelection.OFF : GuidanceSelection.AUTO;
    }

    public CompoundTag save() {
        return save(ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY));
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        if (preservedIncompatibleRoot != null) {
            return preservedIncompatibleRoot.copy();
        }
        HolderLookup.Provider lookup = registries != null
                ? registries
                : ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY);
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (ActiveQuest quest : active) {
            list.add(quest.save());
        }
        unreadableActive.forEach(entry -> list.add(entry.copy()));
        tag.put("active", list);
        tag.put("history", history.save());
        tag.put("titles", titles.save());
        tag.put("stats", stats.save());
        tag.put("offers", offers.save());
        if (!pendingItems.isEmpty()) { tag.put("pending_items", pendingItems.save(lookup)); }
        if (completionReceipts.shouldSave()) { tag.put("completion_receipts", completionReceipts.save()); }
        if (!externalContracts.isEmpty()) { tag.put("external_contracts", externalContracts.save()); }
        if (!heldRewards.isEmpty() || !unreadableHeldRewards.isEmpty()) {
            ListTag held = new ListTag();
            heldRewards.forEach(entry -> held.add(entry.save()));
            unreadableHeldRewards.forEach(raw -> held.add(raw.copy()));
            tag.put("held_rewards", held);
        }
        if (!rewardGrants.isEmpty()) {
            tag.put("grant_rows", rewardGrants.save());
        }
        // Written only when something is tracked, so a save that never used the feature is byte-for-byte
        // what it was — the same discipline ActiveQuest applies to its own optional fields.
        tag.put("guidance", selection.save());
        if (!autoAdvance) {
            tag.putBoolean("guidance_no_auto_advance", true);
        }
        if (!knownPlaces.isEmpty()) {
            tag.put("known_places", knownPlaces.save());
        }
        if (!knowledgeFlags.isEmpty()) {
            ListTag flags = new ListTag();
            knowledgeFlags.forEach(f -> flags.add(net.minecraft.nbt.StringTag.valueOf(f)));
            tag.put("knowledge_flags", flags);
        }
        if (!professionRecognition.isEmpty()) {
            CompoundTag rec = new CompoundTag();
            professionRecognition.forEach(rec::putInt);
            tag.put("profession_recognition", rec);
        }
        if (!apprenticeships.isEmpty()) {
            CompoundTag app = new CompoundTag();
            apprenticeships.forEach(app::putString);
            tag.put("apprenticeships", app);
        }
        if (!tradeAgreements.isEmpty()) {
            ListTag ag = new ListTag();
            tradeAgreements.forEach(a -> ag.add(net.minecraft.nbt.StringTag.valueOf(a)));
            tag.put("trade_agreements", ag);
        }
        if (!grantedRewardTokens.isEmpty()) {
            ListTag tokens = new ListTag();
            grantedRewardTokens.forEach(t -> tokens.add(net.minecraft.nbt.StringTag.valueOf(t)));
            tag.put("reward_tokens", tokens);
        }
        if (!consequenceReceipts.isEmpty()) {
            ListTag receipts = new ListTag();
            consequenceReceipts.forEach(id -> receipts.add(net.minecraft.nbt.StringTag.valueOf(id.toString())));
            tag.put("consequence_receipts", receipts);
        }
        if (!questOutcomes.isEmpty()) {
            CompoundTag outcomesTag = new CompoundTag();
            questOutcomes.forEach((k, v) -> outcomesTag.putString(k, v.serializedName()));
            tag.put("quest_outcomes", outcomesTag);
        }
        if (!audienceStanding.isEmpty()) {
            CompoundTag aud = new CompoundTag();
            audienceStanding.forEach(aud::putInt);
            tag.put("audience_standing", aud);
        }
        if (!unlockedVerbs.isEmpty()) {
            ListTag verbs = new ListTag();
            unlockedVerbs.forEach(v -> verbs.add(net.minecraft.nbt.StringTag.valueOf(v)));
            tag.put("unlocked_verbs", verbs);
        }
        if (!mutedInvitationCategories.isEmpty()) {
            ListTag muted = new ListTag();
            mutedInvitationCategories.forEach(c -> muted.add(net.minecraft.nbt.StringTag.valueOf(c)));
            tag.put("muted_invitations", muted);
        }
        if (invitationQuietUntilDay >= 0L) {
            tag.putLong("invitation_quiet_until", invitationQuietUntilDay);
        }
        if (invitationCloseContactsOnly) {
            tag.putBoolean("invitation_close_only", true);
        }
        if (!cachedHeritage.isEmpty()) {
            tag.putString("cached_heritage", cachedHeritage);
        }
        if (lastSeenBusinessDay >= 0L) {
            tag.putLong("last_seen_business_day", lastSeenBusinessDay);
        }
        // The pre-1.9.0 reference is still written for a quest focus, so a world opened once on 1.9.0
        // and then on an older build keeps its followed quest.
        if (selection.focusesQuest()) {
            tag.put("tracked", new TrackedQuest(selection.questId(), selection.villagerUuid()).save());
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        load(ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY), tag, true);
    }

    public void load(CompoundTag tag, boolean fromDisk) {
        load(ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY), tag, fromDisk);
    }

    public void load(HolderLookup.Provider registries, CompoundTag tag, boolean fromDisk) {
        loadChecked(registries, tag, fromDisk, false, -1);
    }

    /**
     * Loads a legacy 1.20.1 Forge capability payload into scratch state using the player file's
     * {@code DataVersion} and {@code registries}. Returns false without mutating live fields if
     * the root is unsupported or throws during decoding.
     */
    boolean loadLegacyForgeChecked(HolderLookup.Provider registries, CompoundTag tag, int legacyDataVersion) {
        QuestStateMigration.Inspection inspection = QuestStateMigration.inspectRoot(tag);
        if (!inspection.isSupported()) {
            return false;
        }
        PlayerQuestData scratch = new PlayerQuestData();
        try {
            scratch.decodeSupported(inspection.status(), inspection.rawVersion(), registries, tag, true, true, legacyDataVersion);
        } catch (RuntimeException failure) {
            dev.otectus.mcaquests.McaQuests.LOGGER.error(
                    "[MCA: Quests] Legacy Forge quest data decode threw; refusing partial adoption.", failure);
            return false;
        }
        adoptFrom(scratch, true);
        return true;
    }

    /**
     * Validates and decodes {@code tag} into scratch state before replacing live fields.
     *
     * @return true when a supported v1/v2/v3 root was decoded and adopted; false when a future or
     *         malformed root was quarantined read-only for preservation.
     */
    public boolean loadChecked(HolderLookup.Provider registries, CompoundTag tag, boolean fromDisk) {
        return loadChecked(registries, tag, fromDisk, false, -1);
    }

    private boolean loadChecked(HolderLookup.Provider registries, CompoundTag tag, boolean fromDisk,
                                boolean legacyForge, int legacyDataVersion) {
        QuestStateMigration.Inspection inspection = QuestStateMigration.inspectRoot(tag);
        if (!inspection.isSupported()) {
            quarantineIncompatibleRoot(tag, inspection.rawVersion(), inspection.diagnostic());
            return false;
        }
        PlayerQuestData scratch = new PlayerQuestData();
        try {
            scratch.decodeSupported(inspection.status(), inspection.rawVersion(), registries, tag,
                    fromDisk, legacyForge, legacyDataVersion);
        } catch (RuntimeException failure) {
            quarantineIncompatibleRoot(tag, inspection.rawVersion(),
                    "decode_exception:" + failure.getClass().getSimpleName());
            return false;
        }
        adoptFrom(scratch, fromDisk);
        return true;
    }

    private void quarantineIncompatibleRoot(@javax.annotation.Nullable CompoundTag tag, int rawVersion, String reason) {
        clearLiveState();
        this.preservedIncompatibleRoot = tag == null ? new CompoundTag() : tag.copy();
        this.incompatibleRootReason = reason;
        this.loadedSchemaVersion = rawVersion;
        this.readOnlyWarningEmitted = false;
        dev.otectus.mcaquests.McaQuests.LOGGER.warn(
                "[MCA: Quests] Quarantining player quest data read-only ({}; loaded schema={}, supported=1..{}); "
                        + "original payload will be preserved unchanged on save and mutations are disabled.",
                reason, rawVersion, SCHEMA_VERSION);
    }

    private void clearLiveState() {
        active.clear();
        unreadableActive.clear();
        markActiveIndexDirty();
        history.load(new CompoundTag());
        titles.load(new CompoundTag());
        stats.load(new CompoundTag());
        offers.load(new CompoundTag());
        pendingItems.load(net.minecraft.core.RegistryAccess.EMPTY, new CompoundTag());
        completionReceipts.load(new CompoundTag(), false);
        externalContracts.load(new CompoundTag(), false);
        heldRewards.clear();
        unreadableHeldRewards.clear();
        rewardGrants.clear();
        selection = GuidanceSelection.AUTO;
        autoAdvance = true;
        guidanceNotice = false;
        knownPlaces.load(new CompoundTag());
        knowledgeFlags.clear();
        professionRecognition.clear();
        apprenticeships.clear();
        tradeAgreements.clear();
        grantedRewardTokens.clear();
        consequenceReceipts.clear();
        questOutcomes.clear();
        audienceStanding.clear();
        unlockedVerbs.clear();
        mutedInvitationCategories.clear();
        invitationQuietUntilDay = -1L;
        invitationCloseContactsOnly = false;
        cachedHeritage = "";
        lastSeenBusinessDay = -1L;
    }

    void adoptFrom(PlayerQuestData scratch, boolean fromDisk) {
        this.preservedIncompatibleRoot = null;
        this.incompatibleRootReason = null;
        this.readOnlyWarningEmitted = false;
        this.loadedSchemaVersion = scratch.loadedSchemaVersion;
        this.active.clear();
        this.active.addAll(scratch.active);
        this.unreadableActive.clear();
        scratch.unreadableActive.forEach(entry -> this.unreadableActive.add(entry.copy()));
        this.markActiveIndexDirty();
        this.history.copyFrom(scratch.history);
        this.titles.load(scratch.titles.save());
        this.stats.load(scratch.stats.save());
        this.offers.load(scratch.offers.save());
        this.pendingItems.copyFrom(scratch.pendingItems);
        this.completionReceipts.load(scratch.completionReceipts.save(), fromDisk);
        this.externalContracts.load(scratch.externalContracts.save(), fromDisk);
        this.heldRewards.clear();
        this.heldRewards.addAll(scratch.heldRewards);
        this.unreadableHeldRewards.clear();
        scratch.unreadableHeldRewards.forEach(raw -> this.unreadableHeldRewards.add(raw.copy()));
        this.rewardGrants.copyFrom(scratch.rewardGrants);
        this.selection = scratch.selection;
        this.autoAdvance = scratch.autoAdvance;
        this.guidanceNotice = scratch.guidanceNotice;
        this.knownPlaces.load(scratch.knownPlaces.save());
        this.knowledgeFlags.clear();
        this.knowledgeFlags.addAll(scratch.knowledgeFlags);
        this.professionRecognition.clear();
        this.professionRecognition.putAll(scratch.professionRecognition);
        this.apprenticeships.clear();
        this.apprenticeships.putAll(scratch.apprenticeships);
        this.tradeAgreements.clear();
        this.tradeAgreements.addAll(scratch.tradeAgreements);
        this.grantedRewardTokens.clear();
        this.grantedRewardTokens.addAll(scratch.grantedRewardTokens);
        this.consequenceReceipts.clear();
        this.consequenceReceipts.addAll(scratch.consequenceReceipts);
        this.questOutcomes.clear();
        this.questOutcomes.putAll(scratch.questOutcomes);
        this.audienceStanding.clear();
        this.audienceStanding.putAll(scratch.audienceStanding);
        this.unlockedVerbs.clear();
        this.unlockedVerbs.addAll(scratch.unlockedVerbs);
        this.mutedInvitationCategories.clear();
        this.mutedInvitationCategories.addAll(scratch.mutedInvitationCategories);
        this.invitationQuietUntilDay = scratch.invitationQuietUntilDay;
        this.invitationCloseContactsOnly = scratch.invitationCloseContactsOnly;
        this.cachedHeritage = scratch.cachedHeritage;
        this.lastSeenBusinessDay = scratch.lastSeenBusinessDay;
    }

    private void decodeSupported(QuestStateMigration.RootStatus status, int rawVersion,
                                 HolderLookup.Provider registries, CompoundTag tag,
                                 boolean fromDisk, boolean legacyForge, int legacyDataVersion) {
        this.loadedSchemaVersion = rawVersion;
        switch (status) {
            case VALID_V1 -> {
                decodeV1Fields(registries, tag, fromDisk, legacyForge, legacyDataVersion);
                decodeV2Fields(tag);
            }
            case VALID_V2 -> {
                decodeV1Fields(registries, tag, fromDisk, legacyForge, legacyDataVersion);
                decodeV2Fields(tag);
            }
            case VALID_V3 -> {
                decodeV1Fields(registries, tag, fromDisk, legacyForge, legacyDataVersion);
                decodeV2Fields(tag);
                decodeV3Fields(tag);
            }
            default -> throw new IllegalStateException("Unsupported schema status: " + status);
        }
    }

    private void decodeV1Fields(HolderLookup.Provider registries, CompoundTag tag, boolean fromDisk,
                                boolean legacyForge, int legacyDataVersion) {
        HolderLookup.Provider lookup = registries != null
                ? registries
                : ServerRegistries.provider().orElse(net.minecraft.core.RegistryAccess.EMPTY);
        active.clear();
        unreadableActive.clear();
        markActiveIndexDirty();
        ListTag list = tag.getList("active", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            try {
                active.add(ActiveQuest.load(entry));
            } catch (RuntimeException failure) {
                unreadableActive.add(entry.copy());
                dev.otectus.mcaquests.McaQuests.LOGGER.warn(
                        "[MCA: Quests] preserving unreadable active quest '{}' for recovery", entry.getString("quest"), failure);
            }
        }
        history.load(tag.getCompound("history"));
        titles.load(tag.getCompound("titles")); // absent on pre-0.7.0 saves -> empty
        stats.load(tag.getCompound("stats")); // absent on pre-1.0.0 saves -> empty
        offers.load(tag.getCompound("offers")); // absent on pre-1.4.3 saves -> empty, so offers redraw
        if (legacyForge) {
            pendingItems.loadLegacyForge(lookup, tag.getCompound("pending_items"), legacyDataVersion);
        } else {
            pendingItems.load(lookup, tag.getCompound("pending_items"));
        }
        completionReceipts.load(tag.getCompound("completion_receipts"), fromDisk);
        externalContracts.load(tag.getCompound("external_contracts"), fromDisk); // absent before 1.9.1 -> none
        heldRewards.clear();
        unreadableHeldRewards.clear();
        ListTag held = tag.getList("held_rewards", Tag.TAG_COMPOUND); // absent before 1.7.0 -> none held
        for (int i = 0; i < held.size(); i++) {
            CompoundTag rawHeld = held.getCompound(i);
            Optional<HeldQuestReward> parsed = HeldQuestReward.load(rawHeld);
            if (parsed.isPresent()) {
                heldRewards.add(parsed.get());
            } else if (!rawHeld.isEmpty()) {
                unreadableHeldRewards.add(rawHeld.copy());
            }
        }
        // Absent on pre-1.5.0 saves -> nothing tracked, and the next quest accepted picks itself up.
        autoAdvance = !tag.getBoolean("guidance_no_auto_advance");
        knownPlaces.load(tag.getCompound("known_places")); // absent before 1.9.0 -> nothing recorded yet
        Optional<GuidanceSelection> saved = tag.contains("guidance", Tag.TAG_COMPOUND)
                ? GuidanceSelection.load(tag.getCompound("guidance")) : Optional.empty();
        if (saved.isPresent()) {
            selection = saved.get();
        } else {
            selection = migrateSelection(TrackedQuest.load(tag.getCompound("tracked")), !active.isEmpty()
                    || !unreadableActive.isEmpty());
            guidanceNotice = selection.mode() == dev.otectus.mcaquests.quest.guidance.GuidanceMode.OFF;
        }
    }

    private void decodeV2Fields(CompoundTag tag) {
        unlockedVerbs.clear();
        knowledgeFlags.clear();
        if (tag.contains("knowledge_flags", Tag.TAG_LIST)) {
            ListTag flags = tag.getList("knowledge_flags", Tag.TAG_STRING);
            for (int i = 0; i < flags.size(); i++) {
                addKnowledgeFlag(flags.getString(i));
            }
        }
        professionRecognition.clear();
        if (tag.contains("profession_recognition", Tag.TAG_COMPOUND)) {
            CompoundTag rec = tag.getCompound("profession_recognition");
            for (String key : rec.getAllKeys()) {
                professionRecognition.put(key, rec.getInt(key));
            }
        }
        apprenticeships.clear();
        if (tag.contains("apprenticeships", Tag.TAG_COMPOUND)) {
            CompoundTag app = tag.getCompound("apprenticeships");
            for (String key : app.getAllKeys()) {
                apprenticeships.put(key, app.getString(key));
            }
        }
        tradeAgreements.clear();
        if (tag.contains("trade_agreements", Tag.TAG_LIST)) {
            ListTag ag = tag.getList("trade_agreements", Tag.TAG_STRING);
            for (int i = 0; i < ag.size(); i++) {
                addTradeAgreement(ag.getString(i));
            }
        }
        grantedRewardTokens.clear();
        consequenceReceipts.clear();
        if (tag.contains("reward_tokens", Tag.TAG_LIST)) {
            ListTag tokens = tag.getList("reward_tokens", Tag.TAG_STRING);
            for (int i = 0; i < tokens.size(); i++) {
                grantedRewardTokens.add(tokens.getString(i));
            }
        }
        questOutcomes.clear();
        if (tag.contains("quest_outcomes", Tag.TAG_COMPOUND)) {
            CompoundTag outcomesTag = tag.getCompound("quest_outcomes");
            for (String key : outcomesTag.getAllKeys()) {
                questOutcomes.put(key, dev.otectus.mcaquests.narrative.opportunity.QuestOutcome.byName(outcomesTag.getString(key)));
            }
        }
        audienceStanding.clear();
        if (tag.contains("audience_standing", Tag.TAG_COMPOUND)) {
            CompoundTag aud = tag.getCompound("audience_standing");
            for (String key : aud.getAllKeys()) {
                audienceStanding.put(key, aud.getInt(key));
            }
        }
        if (tag.contains("unlocked_verbs", Tag.TAG_LIST)) {
            ListTag verbs = tag.getList("unlocked_verbs", Tag.TAG_STRING);
            for (int i = 0; i < verbs.size(); i++) {
                unlockVerb(verbs.getString(i));
            }
        }
        mutedInvitationCategories.clear();
        if (tag.contains("muted_invitations", Tag.TAG_LIST)) {
            ListTag muted = tag.getList("muted_invitations", Tag.TAG_STRING);
            for (int i = 0; i < muted.size(); i++) {
                muteInvitationCategory(muted.getString(i), true);
            }
        }
        invitationQuietUntilDay = tag.contains("invitation_quiet_until", Tag.TAG_LONG)
                ? tag.getLong("invitation_quiet_until") : -1L;
        invitationCloseContactsOnly = tag.getBoolean("invitation_close_only");
        cachedHeritage = tag.contains("cached_heritage", Tag.TAG_STRING) ? tag.getString("cached_heritage") : "";
        lastSeenBusinessDay = tag.contains("last_seen_business_day", Tag.TAG_LONG)
                ? tag.getLong("last_seen_business_day") : -1L;
    }

    private void decodeV3Fields(CompoundTag tag) {
        rewardGrants.clear();
        if (tag.contains("grant_rows", Tag.TAG_LIST)) {
            rewardGrants.load(tag.getList("grant_rows", Tag.TAG_COMPOUND));
        }
        consequenceReceipts.clear();
        if (tag.contains("consequence_receipts", Tag.TAG_LIST)) {
            ListTag receipts = tag.getList("consequence_receipts", Tag.TAG_STRING);
            for (int i = 0; i < receipts.size(); i++) {
                try {
                    consequenceReceipts.add(UUID.fromString(receipts.getString(i)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    /**
     * PORT: the attachment serialiser threads {@code provider} through {@link #save(HolderLookup.Provider)}
     * so registry-bound stack components save cleanly while keeping {@link #save()} marker-free for
     * legacy Forge blob comparisons. Quarantined future/invalid roots are returned verbatim.
     */
    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        if (preservedIncompatibleRoot != null) {
            return preservedIncompatibleRoot.copy();
        }
        CompoundTag tag = save(provider);
        tag.putBoolean("migrated_from_forge", migratedFromForge);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        migratedFromForge = tag != null && tag.getBoolean("migrated_from_forge");
        load(provider, tag, true);
    }
}
