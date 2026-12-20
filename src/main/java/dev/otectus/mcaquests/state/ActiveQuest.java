package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.InstitutionalCommissionBridge;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.reputation.QuestReputation;
import dev.otectus.mcaquests.quest.template.PlaceholderResolver;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.quest.target.LocationSearch;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One accepted, in-flight quest stored on the player (spec section 16). Holds a snapshot of the
 * giver's identity so the quest survives the villager unloading, moving, or dying.
 */
public final class ActiveQuest {

    /** Sentinel issuer UUID used ONLY for demonstrably giverless, self-contained board opportunities (HIGH-04). */
    public static final UUID BOARD_ISSUER_UUID = new UUID(0L, 0L);

    private final ResourceLocation questId;
    private UUID villagerUuid;
    private Component villagerName;
    @Nullable
    private ResourceLocation villagerProfession;
    private final ResourceLocation dimension;
    private final long startGameTime;
    /**
     * The world clock ({@code level.getDayTime()}) this quest was accepted at, for the
     * {@code deadline_time} trigger, which is documented as a time of day and so has to be measured on
     * the clock the player can see -- sleeping and {@code /time set} move it, game time never does.
     *
     * <p>Empty on quests accepted before 1.5.1, which keep their game-time deadline rather than having
     * it silently retargeted underneath a player who is already holding them.
     */
    private final OptionalLong startDayTime;
    /**
     * The giver's village, frozen at accept time, so hearts, reputation and village-scoped titles can
     * still be granted when the giver's chunk is not loaded -- the normal case for a quest that
     * completes in the field. Empty on quests accepted before 1.5.1 and on a giver who belonged to no
     * resolvable village; the reward path then falls back to a resident scan.
     */
    private final OptionalInt villageId;
    @Nullable
    private KingdomBindingSnapshot kingdomBinding;
    @Nullable
    private CivicBuildingBinding civicBuildingBinding;
    private final List<ObjectiveProgress> progress;
    /** Frozen template values for a quest accepted from a template (spec: chosen values must not reroll). */
    @Nullable
    private final ResolvedTemplate template;
    /**
     * The open situation this quest was accepted from (0.8.0), or {@code null} for an ordinary quest.
     * Links the per-player quest back to the village-shared {@code SituationInstance} so completion can
     * resolve it. Additive and optional — absent on pre-0.8.0 saves.
     */
    @Nullable
    private final UUID situationInstance;
    /**
     * Reward amounts rolled once at accept time, keyed by index into the quest's reward list — currently
     * only {@code mcaquests:currency}. Persisted so re-opening the menu, reconnecting, or reloading the
     * world all show and pay the same number; there is deliberately no code path that rolls a second time.
     * Absent on pre-1.1.0 saves and on quests with no randomized reward, in which case nothing is written.
     */
    private final Map<Integer, Integer> frozenRewards = new HashMap<>();
    /**
     * Resolved currency item ids frozen alongside {@link #frozenRewards}, keyed by reward index:
     * absent on legacy saves, empty string when skipped via {@code DISABLE}, or canonical item id.
     */
    private final Map<Integer, String> frozenRewardItems = new HashMap<>();
    /** Node outcome rewards rolled once on first binding of a graph node, keyed by {@code nodeId + "#" + index}. */
    private final Map<String, Integer> frozenNodeRewards = new HashMap<>();
    private final Map<String, String> frozenNodeRewardItems = new HashMap<>();

    /**
     * Destinations this quest has committed to, keyed by {@link LocationAnchor#fingerprint()}.
     *
     * <p>Held on the quest rather than on each objective's progress for one reason: two objectives
     * that ask for the same thing must get the same answer. "Place six lanterns at the dock" and
     * "place twelve chains at the dock" are one instruction about one dock, and per-objective storage
     * would let them bind to different docks the moment a second one qualified.
     */
    private final CompoundTag residentSites = new CompoundTag();

    public CompoundTag residentSites() {
        return residentSites;
    }

    private final Map<String, FrozenLocation> frozenLocations = new HashMap<>();
    /**
     * Destination searches this copy started and has not finished, keyed like {@link #frozenLocations}
     * (1.8.1). Pinned to where and in which world they started, so a player walking off cannot restart
     * one from somewhere else. Absent on every copy that never needed one.
     */
    private final Map<String, LocationSearch> locationSearches = new HashMap<>();
    /**
     * Operator repairs applied to this copy, oldest first (1.8.1; {@code /mcaquests quest repair}): who,
     * when, what changed and why, one line each. Bounded to {@link #REPAIR_LOG_LIMIT}. Absent on every
     * copy nobody repaired.
     */
    private final List<String> repairLog = new ArrayList<>();
    /** How many repair lines a copy keeps; the oldest are dropped first. */
    public static final int REPAIR_LOG_LIMIT = 16;
    /**
     * This copy's own identity, distinct from {@code questId} and from the giver.
     *
     * <p>A player can hold, abandon and re-accept the same quest, and two copies of a repeatable quest
     * from two villagers are two obligations with two separate delivery ledgers. Nothing in the older
     * shape could tell them apart: {@code questId} plus giver UUID is the same pair for a re-accepted
     * copy, so a replayed delivery request could be applied to a quest the player has since restarted.
     *
     * <p>Minted lazily rather than at accept, and never in the constructor: a pre-1.6.5 save has no id,
     * and an id is only needed by something that is about to act on this copy. {@link #instance()} is
     * therefore the only way to get one, and the first caller that needs it persists it.
     */
    @Nullable
    private UUID instance;
    /** Emergent 2.0 opportunity link and optional branching graph state; null on legacy/static quests. */
    @Nullable
    private UUID opportunityId;
    @Nullable
    private dev.otectus.mcaquests.narrative.graph.ActiveGraphState graphState;
    /** Quarantine record retained when a graph's node or definition goes missing; preserves {@code graphState} (HIGH-13). */
    @Nullable
    private GraphRecovery graphRecovery;
    /** Opaque Kingdoms contract UUID; empty on every ordinary and legacy quest. */
    private boolean institutionalMarker;
    private String institutionalBinding = "";
    /** Canonical accepted definition, persisted so reloads cannot reinterpret institutional terms. */
    private String institutionalDefinitionJson = "";
    private String institutionalDefinitionFingerprint = "";
    /** An external contract's owner (consumer id) and its opaque binding (1.9.1); both empty otherwise. */
    private boolean externalMarker;
    private String externalConsumer = "";
    private String externalBinding = "";
    private boolean rewardClaimed;
    private boolean readyNotified;
    /**
     * Game ticks this quest has spent unplayable because an optional mod one of its objectives reads
     * was absent (Townstead spec 10.1). Subtracted from "now" when a deadline is checked, so a quest
     * suspended for three in-game days is not instantly failed the moment the mod comes back.
     *
     * <p>Deliberately <em>not</em> folded into {@code startGameTime}: a failure spec may set
     * {@code deadline_time_of_day}, which anchors on the time of day the quest was accepted, and moving
     * the start would retarget that deadline to a different hour of the day instead of merely
     * postponing it. Offsetting the comparison freezes the clock, which is what suspension means, and
     * is correct for both deadline kinds.
     *
     * <p>Absent on saves written before 1.4.0, and on every quest that was never suspended.
     */
    private long suspendedTicks;

    /**
     * The portion of {@link #suspendedTicks} credited by the shared situation clock. Kept separately
     * so an earlier local objective pause cannot consume credit for a later Capitals outage.
     */
    private long situationSuspendedTicks;

    /**
     * The game time up to which missing-definition outages have been credited from
     * {@code ContentOutageData} (1.7.0), or -1 before the first poll. Absent on older saves, which start
     * accounting from their first poll: the ledger cannot vouch for time before it existed.
     */
    private long outageAccountedUntil = -1L;

    /**
     * Fingerprints of the objectives this quest was accepted with, by position (1.7.0; see
     * {@code QuestDrift}). Empty on older saves until the first check records the current definition.
     */
    private List<String> objectiveFingerprints = List.of();

    /**
     * Lifecycle phases already announced to Townstead, one bit per
     * {@code TownsteadLifecycle.Phase} (Townstead spec 7.1). Persisted so a reconnect or a restart
     * cannot make a villager react a second time to something that happened days ago. Absent on saves
     * written before 1.4.0 and on every quest that never reached a phase.
     */
    private final java.util.BitSet dispatchedPhases = new java.util.BitSet();

    /**
     * The reviewed bundled-content upgrades already applied to this copy (1.8.0; see
     * {@code BundledObjectiveMigrations}), for example the 1.8.0 hand-in correction. Persisted so an
     * upgrade runs once and so {@code /mcaquests debug delivery} can say a copy was upgraded rather than
     * accepted as it now reads. Absent on every copy that never needed one.
     */
    private final Set<String> contentMigrations = new java.util.LinkedHashSet<>();

    /**
     * Why an item hand-over for this copy failed in a way that could not be verified undone (1.8.0), or
     * {@code null}. While set, nothing more is taken for this copy and it cannot be turned in: the
     * goods it may already have lost are not credited, and a retry could charge for them again. An
     * operator clears it with {@code /mcaquests quest release}. Absent on every copy that never failed.
     */
    @Nullable
    private String transactionFault;

    /** The {@link QuestRegistry#generation()} the bundled-content check last ran against; not persisted. */
    private transient int migrationCheckedGeneration = Integer.MIN_VALUE;

    /**
     * Quest ids already reported as having gained objectives since a player accepted them, so the
     * padding in {@link #reconcile(QuestDefinition)} logs once per id rather than once per tick.
     */
    private static final Set<ResourceLocation> RECONCILED_QUESTS = ConcurrentHashMap.newKeySet();

    /** Lazily-built concretized definition, derived from {@link #template}; not persisted. */
    @Nullable
    private transient QuestDefinition resolvedCache;
    /**
     * The {@link QuestRegistry#generation()} {@link #resolvedCache} was built against, so a
     * {@code /reload} reaches a template quest a player is already holding. Compared against the
     * generation rather than against {@code base}'s identity, because a situation offer builds a fresh
     * definition instance every time it is asked for and would never match.
     */
    private transient int resolvedGeneration = -1;

    public ActiveQuest(ResourceLocation questId, UUID villagerUuid, Component villagerName,
                       @Nullable ResourceLocation villagerProfession, ResourceLocation dimension,
                       long startGameTime, List<ObjectiveProgress> progress, @Nullable ResolvedTemplate template,
                       @Nullable UUID situationInstance) {
        this(questId, villagerUuid, villagerName, villagerProfession, dimension, startGameTime,
                OptionalLong.empty(), OptionalInt.empty(), progress, template, situationInstance);
    }

    /** The 1.5.1 shape, carrying the world-clock start time and the giver's frozen village. */
    public ActiveQuest(ResourceLocation questId, UUID villagerUuid, Component villagerName,
                       @Nullable ResourceLocation villagerProfession, ResourceLocation dimension,
                       long startGameTime, OptionalLong startDayTime, OptionalInt villageId,
                       List<ObjectiveProgress> progress, @Nullable ResolvedTemplate template,
                       @Nullable UUID situationInstance) {
        this.questId = questId;
        this.villagerUuid = villagerUuid;
        this.villagerName = villagerName;
        this.villagerProfession = villagerProfession;
        this.dimension = dimension;
        this.startGameTime = startGameTime;
        this.startDayTime = startDayTime;
        this.villageId = villageId;
        this.progress = progress;
        this.template = template;
        this.situationInstance = situationInstance;
    }

    /** Fresh acceptance with empty progress for each objective. */
    public static ActiveQuest create(ResourceLocation questId, UUID villagerUuid, Component villagerName,
                                     @Nullable ResourceLocation villagerProfession, ResourceLocation dimension,
                                     long startGameTime, int objectiveCount, @Nullable ResolvedTemplate template) {
        return create(questId, villagerUuid, villagerName, villagerProfession, dimension,
                startGameTime, objectiveCount, template, null);
    }

    /** Fresh acceptance linked to an open situation (0.8.0); {@code situationInstance} may be {@code null}. */
    public static ActiveQuest create(ResourceLocation questId, UUID villagerUuid, Component villagerName,
                                     @Nullable ResourceLocation villagerProfession, ResourceLocation dimension,
                                     long startGameTime, int objectiveCount, @Nullable ResolvedTemplate template,
                                     @Nullable UUID situationInstance) {
        return create(questId, villagerUuid, villagerName, villagerProfession, dimension, startGameTime,
                OptionalLong.empty(), OptionalInt.empty(), objectiveCount, template, situationInstance);
    }

    /** Fresh acceptance carrying the world-clock start time and the giver's village (1.5.1). */
    public static ActiveQuest create(ResourceLocation questId, UUID villagerUuid, Component villagerName,
                                     @Nullable ResourceLocation villagerProfession, ResourceLocation dimension,
                                     long startGameTime, OptionalLong startDayTime, OptionalInt villageId,
                                     int objectiveCount, @Nullable ResolvedTemplate template,
                                     @Nullable UUID situationInstance) {
        List<ObjectiveProgress> progress = new ArrayList<>();
        for (int i = 0; i < objectiveCount; i++) {
            progress.add(new ObjectiveProgress());
        }
        return new ActiveQuest(questId, villagerUuid, villagerName, villagerProfession, dimension,
                startGameTime, startDayTime, villageId, progress, template, situationInstance);
    }

    /**
     * The definition to use for this active quest: the concretized template (objectives/rewards filled
     * from the frozen {@link #template} values) when this came from a template, otherwise {@code base}
     * unchanged. Cached so the per-second progress tick does not re-parse JSON. Falls back to
     * {@code base} if the stored values can no longer be substituted (e.g. a datapack changed). The cache
     * follows the registry generation, so a {@code /reload} that reshapes the template is picked up
     * instead of being served from before the reload until the world restarts.
     *
     * <p>Also the point where a held quest is reconciled with a definition that has since gained
     * objectives -- see {@link #reconcile(QuestDefinition)}.
     */
    public QuestDefinition resolve(QuestDefinition base) {
        if (isExternal()) {
            // An external contract's terms are its own frozen definition, never the placeholder it is filed under.
            Optional<QuestDefinition> decoded = decodeExternalDefinition();
            if (decoded.isPresent()) {
                return decoded.get();
            }
            // Corrupt or missing snapshot: do not cache base as this quest's terms; execution gates fail closed.
            return base;
        }
        if (!institutionalBinding.isEmpty()) {
            if (resolvedCache == null) {
                resolvedCache = InstitutionalCommissionBridge.decodeSnapshot(
                        institutionalDefinitionJson, institutionalDefinitionFingerprint).orElse(base);
            }
            return resolvedCache;
        }
        reconcile(base);
        QuestDefinition resolved;
        if (template == null || base.template().isEmpty()) {
            resolved = base;
        } else {
            int generation = QuestRegistry.generation();
            if (resolvedCache == null || resolvedGeneration != generation) {
                resolvedCache = base.template()
                        .flatMap(spec -> spec.toConcrete(template))
                        .map(base::withConcrete)
                        .orElse(base);
                resolvedGeneration = generation;
            }
            resolved = resolvedCache;
        }
        // Every reader of a held quest comes through here first -- the drift check, completion, every
        // delivery route, the menu and the log -- so a reviewed bundled upgrade lands before anything can
        // pause this copy over it or read its progress against the new objectives (1.8.0). Once per
        // catalogue generation; a copy that needs nothing costs one map lookup.
        int generation = QuestRegistry.generation();
        if (migrationCheckedGeneration != generation) {
            migrationCheckedGeneration = generation;
            dev.otectus.mcaquests.quest.BundledObjectiveMigrations.reconcile(this, base, resolved);
            // 1.8.1: reviewed corrections a copy continues under with all of its progress.
            dev.otectus.mcaquests.quest.BundledCompatibleMigrations.reconcile(this, resolved);
        }
        return resolved;
    }

    /**
     * The placeholder resolver for dialogue/title, carrying the reserved {@code {player}} token. Built
     * fresh each call because {@code playerName} is per-recipient; it only wraps the value map (cheap).
     */
    public PlaceholderResolver textResolver(@Nullable String playerName) {
        return template == null
                ? PlaceholderResolver.forPlayerName(playerName)
                : new PlaceholderResolver(template, playerName);
    }

    /**
     * {@link #textResolver(String)} with the name read only if a text uses {@code {player}}
     * ({@link PlaceholderResolver#deferringPlayerName}).
     */
    public PlaceholderResolver textResolver(java.util.function.Supplier<String> playerName) {
        return PlaceholderResolver.deferringPlayerName(template == null ? new ResolvedTemplate(Map.of()) : template,
                playerName);
    }

    /**
     * {@link #textResolver(String)} using {@code player}'s MCA name (username fallback) for {@code {player}},
     * read only when a text uses it.
     */
    public PlaceholderResolver textResolver(ServerPlayer player) {
        return textResolver(() -> McaCompat.getPlayerName(player));
    }

    public ResourceLocation questId() {
        return questId;
    }

    public UUID villagerUuid() {
        return villagerUuid;
    }

    public Component villagerName() {
        return villagerName;
    }

    @Nullable
    public ResourceLocation villagerProfession() {
        return villagerProfession;
    }

    public ResourceLocation dimension() {
        return dimension;
    }

    public long startGameTime() {
        return startGameTime;
    }

    /** The world clock this quest was accepted at, or empty on a quest accepted before 1.5.1. */
    public OptionalLong startDayTime() {
        return startDayTime;
    }

    /** The giver's village id, frozen at accept time; empty when none resolved (or pre-1.5.1). */
    public OptionalInt villageId() {
        return villageId;
    }

    public Optional<KingdomBindingSnapshot> kingdomBinding() {
        return Optional.ofNullable(kingdomBinding);
    }

    /** Acceptance is the only writer; an existing snapshot always wins on replay. */
    public void bindKingdom(KingdomBindingSnapshot binding) {
        if (kingdomBinding == null) kingdomBinding = java.util.Objects.requireNonNull(binding, "binding");
    }

    public Optional<CivicBuildingBinding> civicBuildingBinding() {
        return Optional.ofNullable(civicBuildingBinding);
    }

    /** Recovery may replace the stable identifier with the deterministic same-family rebind. */
    public void bindCivicBuilding(CivicBuildingBinding binding) {
        civicBuildingBinding = java.util.Objects.requireNonNull(binding, "binding");
    }

    /** The giver's community, for the reward paths that must work without the giver entity. */
    public Optional<QuestReputation.Community> community() {
        return villageId.isPresent()
                ? Optional.of(new QuestReputation.Community(dimension, villageId.getAsInt()))
                : Optional.empty();
    }

    /** The open situation this quest was accepted from (0.8.0), or empty for an ordinary quest. */
    public java.util.Optional<UUID> situationInstance() {
        return java.util.Optional.ofNullable(situationInstance);
    }

    /**
     * Progress for objective {@code index}, growing the list if the definition has gained objectives
     * since this quest was accepted. Progress is stored positionally and every reader indexes it by
     * the live definition, so a datapack (or an update) that appends an objective to a quest a player
     * is already holding would otherwise throw on the next tick. The list is never trimmed: a
     * definition that loses an objective may leave a stale trailing entry, which nothing reads.
     */
    /**
     * This copy's identity, minting and persisting one if this quest predates the field.
     *
     * <p>Lazy migration rather than a save upgrade pass: an old quest gets its id the first time
     * something needs to name this copy — which is the first delivery, the first menu card carrying a
     * delivery action, or nothing at all for a quest that never delivers anything.
     */
    public UUID instance() {
        if (instance == null) {
            instance = UUID.randomUUID();
        }
        return instance;
    }

    /** This copy's identity if it already has one, without minting. */
    public java.util.Optional<UUID> instanceIfPresent() {
        return java.util.Optional.ofNullable(instance);
    }

    /** True when {@code candidate} names this copy. A copy with no id yet matches nothing. */
    public boolean isInstance(@Nullable UUID candidate) {
        return candidate != null && candidate.equals(instance);
    }

    /**
     * Freezes owner and terms before Kingdoms' accepted callback. The returned instance is already the
     * identity the callback must durably bind, although this quest has not yet entered player state.
     */
    public Optional<UUID> bindInstitutional(String binding, QuestDefinition acceptedDefinition) {
        if (!institutionalBinding.isEmpty() || !InstitutionalCommissionBridge.validBinding(binding)) {
            return Optional.empty();
        }
        Optional<InstitutionalCommissionBridge.Snapshot> snapshot =
                InstitutionalCommissionBridge.snapshot(acceptedDefinition);
        if (snapshot.isEmpty()) return Optional.empty();
        institutionalBinding = binding;
        institutionalMarker = true;
        institutionalDefinitionJson = snapshot.get().json();
        institutionalDefinitionFingerprint = snapshot.get().fingerprint();
        resolvedCache = acceptedDefinition;
        return Optional.of(instance());
    }

    public String institutionalBinding() {
        return institutionalBinding;
    }

    /**
     * Binds this copy to an external contract (1.9.1) with its own concrete definition, frozen as codec JSON so a
     * datapack can never reinterpret it. Returns the copy's instance id, or empty when the definition cannot be frozen.
     */
    public Optional<UUID> bindExternal(String consumer, String binding, QuestDefinition concrete) {
        if (isExternal() || institutionalMarker || consumer == null || binding == null
                || consumer.isEmpty() || binding.isEmpty() || consumer.length() > 48 || binding.length() > 64) {
            return Optional.empty();
        }
        Optional<InstitutionalCommissionBridge.Snapshot> snapshot = InstitutionalCommissionBridge.snapshot(concrete);
        if (snapshot.isEmpty()) return Optional.empty();
        externalMarker = true;
        externalConsumer = consumer;
        externalBinding = binding;
        institutionalDefinitionJson = snapshot.get().json();
        institutionalDefinitionFingerprint = snapshot.get().fingerprint();
        resolvedCache = concrete;
        return Optional.of(instance());
    }

    /** Re-freezes an external contract's definition (its reward states changed); false when it cannot be frozen. */
    public boolean replaceExternalDefinition(QuestDefinition concrete) {
        if (externalBinding.isEmpty()) return false;
        Optional<InstitutionalCommissionBridge.Snapshot> snapshot = InstitutionalCommissionBridge.snapshot(concrete);
        if (snapshot.isEmpty()) return false;
        institutionalDefinitionJson = snapshot.get().json();
        institutionalDefinitionFingerprint = snapshot.get().fingerprint();
        resolvedCache = concrete;
        return true;
    }

    /** Migrates an active external contract's consumer id during an ownership adoption. */
    public boolean adoptExternalConsumer(String from, String to) {
        if (!isExternal() || from == null || to == null || to.isEmpty() || !externalConsumer.equals(from)) {
            return false;
        }
        externalConsumer = to;
        return true;
    }

    public boolean isExternal() {
        return externalMarker || !externalBinding.isEmpty();
    }

    public Optional<QuestDefinition> decodeExternalDefinition() {
        if (!isExternal() || externalConsumer.isEmpty() || externalBinding.isEmpty()) {
            return Optional.empty();
        }
        if (resolvedCache != null) return Optional.of(resolvedCache);
        Optional<QuestDefinition> decoded = InstitutionalCommissionBridge.decodeSnapshot(
                institutionalDefinitionJson, institutionalDefinitionFingerprint);
        decoded.ifPresent(def -> resolvedCache = def);
        return decoded;
    }

    public String externalConsumer() {
        return externalConsumer;
    }

    public String externalBinding() {
        return externalBinding;
    }

    /** What a completion receipt carries as its binding: the external contract's, else the institutional one. */
    public String receiptBinding() {
        return isExternal() ? "external:" + externalConsumer + "|" + externalBinding : institutionalBinding;
    }

    public boolean isInstitutional() {
        return institutionalMarker;
    }

    /** True only while the currently loaded datapack definition is byte-for-byte equivalent in codec form. */
    public boolean institutionalDefinitionMatches(QuestDefinition current) {
        return !isInstitutional()
                || InstitutionalCommissionBridge.matches(current, institutionalDefinitionFingerprint);
    }

    /** Prevents either persisted kind of quest from being reinterpreted as the other after a reload. */
    public boolean institutionalShapeMatches(@Nullable QuestDefinition current) {
        if (isExternal()) {
            return current != null && !current.institutionalCommission()
                    && decodeExternalDefinition().isPresent();
        }
        return current != null && current.institutionalCommission() == isInstitutional()
                && institutionalDefinitionMatches(current);
    }

    /** True only when an external contract's frozen snapshot decodes cleanly. */
    public boolean externalShapeMatches(@Nullable QuestDefinition current) {
        return !isExternal() || (current != null && decodeExternalDefinition().isPresent());
    }

    public ObjectiveProgress progress(int index) {
        while (progress.size() <= index) {
            progress.add(new ObjectiveProgress());
        }
        return progress.get(index);
    }

    /** Every objective's progress, in order, as a read-only view. Never pads, unlike {@link #progress(int)}. */
    public List<ObjectiveProgress> allProgress() {
        return java.util.Collections.unmodifiableList(progress);
    }

    /**
     * Replaces objective {@code index}'s progress with a fresh, empty one and returns it (1.8.0).
     *
     * <p>For an objective position this copy was never accepted with: the list is never trimmed, so a
     * position a definition once had and lost can still hold that old objective's count or delivery
     * ledger, and an objective appended there later must not inherit it.
     */
    public ObjectiveProgress resetProgress(int index) {
        progress(index);
        ObjectiveProgress fresh = new ObjectiveProgress();
        progress.set(index, fresh);
        return fresh;
    }

    /**
     * Drops objective {@code index}'s progress and moves every later position up one place (1.8.0).
     *
     * <p>For a reviewed bundled upgrade that removes an objective from a quest a player may already be
     * holding ({@code BundledObjectiveMigrations}). Progress is stored by position, so without this each
     * objective after the removed one would read the progress of the objective before it. Does nothing
     * when this copy never stored that position.
     */
    public void removeProgress(int index) {
        if (index >= 0 && index < progress.size()) {
            progress.remove(index);
        }
    }

    /** The reviewed bundled-content upgrades applied to this copy, in the order they ran. */
    public Set<String> contentMigrations() {
        return java.util.Collections.unmodifiableSet(contentMigrations);
    }

    public boolean hasContentMigration(String id) {
        return contentMigrations.contains(id);
    }

    public void addContentMigration(String id) {
        contentMigrations.add(id);
    }

    /** Why a hand-over for this copy could not be verified undone, if one could not (1.8.0). */
    public Optional<String> transactionFault() {
        return Optional.ofNullable(transactionFault);
    }

    public void setTransactionFault(@Nullable String fault) {
        this.transactionFault = fault;
    }

    /**
     * Pads this quest's progress list up to {@code base}'s objective count, logging once per quest id.
     * The player is told nothing: the new objective simply shows up at 0, which is what it is.
     */
    private void reconcile(QuestDefinition base) {
        int wanted = base.objectives().size();
        if (progress.size() >= wanted) {
            return;
        }
        if (RECONCILED_QUESTS.add(questId)) {
            McaQuests.LOGGER.info("[MCA: Quests] Quest '{}' has more objectives ({}) than when it was "
                    + "accepted ({}); the new ones start at 0.", questId, wanted, progress.size());
        }
        while (progress.size() < wanted) {
            progress.add(new ObjectiveProgress());
        }
    }

    /**
     * Rolls and stores {@code amount} for reward {@code index} if nothing is stored yet, and returns the
     * stored value either way. Idempotent by construction: the first writer wins, so a duplicated accept
     * packet or a re-entrant call can never replace an amount the player has already been shown.
     */
    public int freezeReward(int index, int amount) {
        return frozenRewards.computeIfAbsent(index, i -> amount);
    }

    /** The amount frozen for reward {@code index}, or empty if that reward has no frozen value. */
    public OptionalInt frozenReward(int index) {
        Integer value = frozenRewards.get(index);
        return value == null ? OptionalInt.empty() : OptionalInt.of(value);
    }

    /**
     * Atomically freezes both the rolled currency amount and its resolved item id (or empty for a
     * skipped reward under {@code currencyFallback = DISABLE}). First writer wins.
     */
    public void freezeCurrencyReward(int index, int amount, Optional<String> resolvedItemId) {
        if (!frozenRewards.containsKey(index)) {
            frozenRewards.put(index, amount);
            frozenRewardItems.put(index, resolvedItemId == null ? "" : resolvedItemId.orElse(""));
        }
    }

    /**
     * The frozen item snapshot for reward {@code index}: {@code Optional.empty()} when absent (legacy
     * save or non-currency reward), {@code Optional.of("")} when frozen as skipped, or the canonical id.
     */
    public Optional<String> frozenRewardItem(int index) {
        return Optional.ofNullable(frozenRewardItems.get(index));
    }

    private static String nodeRewardKey(String nodeId, int index) {
        return (nodeId == null ? "" : nodeId) + "#" + index;
    }

    public int freezeNodeReward(String nodeId, int index, int amount) {
        return frozenNodeRewards.computeIfAbsent(nodeRewardKey(nodeId, index), k -> amount);
    }

    public OptionalInt frozenNodeReward(String nodeId, int index) {
        Integer value = frozenNodeRewards.get(nodeRewardKey(nodeId, index));
        return value == null ? OptionalInt.empty() : OptionalInt.of(value);
    }

    public void freezeNodeCurrencyReward(String nodeId, int index, int amount, Optional<String> resolvedItemId) {
        String key = nodeRewardKey(nodeId, index);
        if (!frozenNodeRewards.containsKey(key)) {
            frozenNodeRewards.put(key, amount);
            frozenNodeRewardItems.put(key, resolvedItemId == null ? "" : resolvedItemId.orElse(""));
        }
    }

    public record GraphRecovery(String originalNodeId, String reason, String oldFingerprint) {
        public GraphRecovery {
            originalNodeId = originalNodeId == null ? "" : originalNodeId;
            reason = reason == null ? "" : reason;
            oldFingerprint = oldFingerprint == null ? "" : oldFingerprint;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("node", originalNodeId);
            tag.putString("reason", reason);
            if (!oldFingerprint.isEmpty()) {
                tag.putString("fingerprint", oldFingerprint);
            }
            return tag;
        }

        @Nullable
        public static GraphRecovery load(CompoundTag tag) {
            if (!tag.contains("node", Tag.TAG_STRING) && !tag.contains("reason", Tag.TAG_STRING)) {
                return null;
            }
            return new GraphRecovery(tag.getString("node"), tag.getString("reason"), tag.getString("fingerprint"));
        }
    }

    public Optional<GraphRecovery> graphRecovery() {
        return Optional.ofNullable(graphRecovery);
    }

    public boolean isGraphQuarantined() {
        return graphRecovery != null;
    }

    public void setGraphRecovery(@Nullable GraphRecovery recovery) {
        this.graphRecovery = recovery;
    }

    public void clearGraphRecovery() {
        this.graphRecovery = null;
    }

    /**
     * Restores a quarantined graph copy automatically when a compatible definition and node return
     * after a reload, preserving all visited nodes, chosen branches, committed objectives, and entries.
     */
    public boolean tryRestoreGraphRecovery(@Nullable QuestDefinition def) {
        if (graphRecovery == null || graphState == null || def == null) {
            return false;
        }
        var graphOpt = def.narrativeMeta().flatMap(dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta::graph);
        if (graphOpt.isEmpty()) {
            return false;
        }
        String targetNode = !graphState.currentNodeId().isBlank()
                ? graphState.currentNodeId() : graphRecovery.originalNodeId();
        if (graphOpt.get().node(targetNode).isPresent()) {
            graphRecovery = null;
            recordRepair("restored_graph_node:" + targetNode);
            return true;
        }
        return false;
    }

    public record SettledRow(int index, int units, UUID receipt) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("index", index);
            tag.putInt("units", units);
            tag.putUUID("receipt", receipt);
            return tag;
        }

        @Nullable
        public static SettledRow load(CompoundTag tag) {
            if (!tag.contains("index", Tag.TAG_INT) || !tag.contains("units", Tag.TAG_INT) || !tag.hasUUID("receipt")) {
                return null;
            }
            int idx = tag.getInt("index");
            int units = tag.getInt("units");
            if (idx < 0 || units < 0) {
                return null;
            }
            return new SettledRow(idx, units, tag.getUUID("receipt"));
        }
    }

    private final Map<Integer, SettledRow> settledRows = new java.util.LinkedHashMap<>();

    public boolean isBoardGiverless() {
        return BOARD_ISSUER_UUID.equals(villagerUuid);
    }

    /** True for pre-2.0.3 board copies that mistakenly stored the accepting player's UUID as the MCA issuer. */
    public boolean hasLegacyPlaceholderIssuer(@Nullable UUID playerUuid) {
        return opportunityId != null && playerUuid != null && playerUuid.equals(villagerUuid);
    }

    /**
     * Controlled recovery rebind for pre-2.0.3 placeholder board copies once an authoritative NPC
     * issuer is resolved from the linked opportunity, preserving all deposits, frozen rolls, and timestamps.
     */
    public boolean rebindLegacyBoardIssuer(UUID resolvedIssuerUuid, @Nullable Component resolvedName,
                                           @Nullable ResourceLocation resolvedProfession) {
        if (resolvedIssuerUuid == null || resolvedIssuerUuid.equals(BOARD_ISSUER_UUID)) {
            return false;
        }
        this.villagerUuid = resolvedIssuerUuid;
        if (resolvedName != null) {
            this.villagerName = resolvedName;
        }
        if (resolvedProfession != null) {
            this.villagerProfession = resolvedProfession;
        }
        recordRepair("rebound_legacy_board_issuer:" + resolvedIssuerUuid);
        return true;
    }

    public int settledUnits(int index) {
        SettledRow row = settledRows.get(index);
        return row == null ? 0 : row.units();
    }

    public boolean hasSettledRow(int index) {
        return settledRows.containsKey(index);
    }

    public Optional<SettledRow> settledRow(int index) {
        return Optional.ofNullable(settledRows.get(index));
    }

    public Map<Integer, SettledRow> settledRows() {
        return java.util.Collections.unmodifiableMap(settledRows);
    }

    public void recordSettledRow(int index, int units, UUID receipt) {
        if (index < 0 || units < 0 || receipt == null) {
            return;
        }
        settledRows.put(index, new SettledRow(index, units, receipt));
    }

    public Optional<String> frozenNodeRewardItem(String nodeId, int index) {
        return Optional.ofNullable(frozenNodeRewardItems.get(nodeRewardKey(nodeId, index)));
    }

    public boolean rewardClaimed() {
        return rewardClaimed;
    }

    public void setRewardClaimed(boolean claimed) {
        this.rewardClaimed = claimed;
    }

    /** Whether the player has already been notified (toast) that this quest is ready to turn in. */
    /**
     * Records that a lifecycle phase has been announced, and reports whether this call is the one that
     * did it. The single guard behind "every phase fires at most once".
     */
    public boolean markPhaseDispatched(int phase) {
        if (dispatchedPhases.get(phase)) {
            return false;
        }
        dispatchedPhases.set(phase);
        return true;
    }

    /** Ticks spent suspended so far. See the field javadoc for why this is not folded into the start. */
    public long suspendedTicks() {
        return suspendedTicks;
    }

    /** Accrues suspended time. Called once per polling pass while an objective reports unavailable. */
    public void addSuspendedTicks(long delta) {
        if (delta > 0L) {
            this.suspendedTicks += delta;
        }
    }

    public long situationSuspendedTicks() {
        return situationSuspendedTicks;
    }

    /** Credits shared pause time once, recording both its source and the total deadline offset. */
    public void addSituationSuspendedTicks(long delta) {
        if (delta > 0L) {
            situationSuspendedTicks += delta;
            addSuspendedTicks(delta);
        }
    }

    public long outageAccountedUntil() {
        return outageAccountedUntil;
    }

    public List<String> objectiveFingerprints() {
        return objectiveFingerprints;
    }

    public void setObjectiveFingerprints(List<String> fingerprints) {
        this.objectiveFingerprints = List.copyOf(fingerprints);
    }

    public void setOutageAccountedUntil(long gameTime) {
        this.outageAccountedUntil = gameTime;
    }

    /**
     * "Now", with suspended time removed — the value every deadline comparison must use so a quest is
     * never failed for time that passed while it could not be played.
     */
    public long effectiveNow(long gameTime) {
        return gameTime - suspendedTicks;
    }

    /** The destination already chosen for this anchor fingerprint, or null if none has been. */
    @Nullable
    public FrozenLocation frozenLocation(String fingerprint) {
        return frozenLocations.get(fingerprint);
    }

    /**
     * Records a chosen destination, the first time only. Later calls are ignored rather than
     * overwriting: a frozen anchor that could be re-frozen would move the map marker under a player
     * mid-journey, which is the whole thing freezing exists to prevent.
     */
    public void freezeLocation(String fingerprint, FrozenLocation location) {
        frozenLocations.putIfAbsent(fingerprint, location);
        locationSearches.remove(fingerprint);
    }

    /**
     * Adds what is now known about a destination already chosen — the MCA village a vanilla-located
     * village turned out to be (1.8.1) — without moving it. Refused, returning false, unless the new
     * record names exactly the same position in the same world: enriching may never become retargeting.
     */
    public boolean enrichLocation(String fingerprint, FrozenLocation enriched) {
        FrozenLocation current = frozenLocations.get(fingerprint);
        if (current == null || !current.samePlace(enriched)) {
            return false;
        }
        frozenLocations.put(fingerprint, enriched);
        return true;
    }

    /**
     * Replaces a destination outright. Only {@code /mcaquests quest repair ... confirm} calls this, after
     * an operator has previewed the exact old and new binding; the change is recorded in the repair log
     * by the caller.
     */
    public void rebindLocation(String fingerprint, FrozenLocation location) {
        frozenLocations.put(fingerprint, location);
        locationSearches.remove(fingerprint);
    }

    /** Forgets a destination so it is chosen again; operator repair only. */
    public void unbindLocation(String fingerprint) {
        frozenLocations.remove(fingerprint);
        locationSearches.remove(fingerprint);
    }

    /** Every destination this copy has bound, for diagnostics; unmodifiable. */
    public Map<String, FrozenLocation> frozenLocations() {
        return java.util.Collections.unmodifiableMap(frozenLocations);
    }

    /** The unfinished search for a destination, or null (1.8.1). */
    @Nullable
    public LocationSearch locationSearch(String fingerprint) {
        return locationSearches.get(fingerprint);
    }

    /** Records (or replaces) the unfinished search for a destination that is not bound yet. */
    public void recordLocationSearch(String fingerprint, LocationSearch search) {
        if (!frozenLocations.containsKey(fingerprint)) {
            locationSearches.put(fingerprint, search);
        }
    }

    /** The operator repairs applied to this copy, oldest first; unmodifiable. */
    public List<String> repairLog() {
        return java.util.Collections.unmodifiableList(repairLog);
    }

    /** Appends one repair line, dropping the oldest beyond {@link #REPAIR_LOG_LIMIT}. */
    public void recordRepair(String line) {
        repairLog.add(line.length() <= 512 ? line : line.substring(0, 512));
        while (repairLog.size() > REPAIR_LOG_LIMIT) {
            repairLog.remove(0);
        }
    }

    /**
     * Any frozen destination that named a registered building, for the context line. Returns the first
     * because a single quest that froze two different building families is a shape no bundled content
     * uses and one the card has no room to show twice.
     */
    @Nullable
    public FrozenLocation anyFrozenBuilding() {
        for (FrozenLocation location : frozenLocations.values()) {
            if (location.family().isPresent()) {
                return location;
            }
        }
        return null;
    }

    public boolean readyNotified() {
        return readyNotified;
    }

    public void setReadyNotified(boolean notified) {
        this.readyNotified = notified;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (!residentSites.isEmpty()) tag.put("resident_sites", residentSites.copy());
        tag.putString("quest", questId.toString());
        tag.putUUID("villager", villagerUuid);
        tag.putString("villager_name", NbtComponents.toJsonString(villagerName));
        if (villagerProfession != null) {
            tag.putString("profession", villagerProfession.toString());
        }
        tag.putString("dimension", dimension.toString());
        tag.putLong("start", startGameTime);
        if (startDayTime.isPresent()) {
            tag.putLong("start_day", startDayTime.getAsLong());
        }
        if (villageId.isPresent()) {
            tag.putInt("village", villageId.getAsInt());
        }
        if (kingdomBinding != null) tag.put("kingdom_binding", kingdomBinding.save());
        if (civicBuildingBinding != null) tag.put("civic_building_binding", civicBuildingBinding.save());
        tag.putBoolean("claimed", rewardClaimed);
        tag.putBoolean("ready_notified", readyNotified);
        if (suspendedTicks != 0L) {
            tag.putLong("suspended_ticks", suspendedTicks);
        }
        if (outageAccountedUntil >= 0L) {
            tag.putLong("outage_accounted", outageAccountedUntil);
        }
        if (!objectiveFingerprints.isEmpty()) {
            net.minecraft.nbt.ListTag fingerprints = new net.minecraft.nbt.ListTag();
            objectiveFingerprints.forEach(fp -> fingerprints.add(net.minecraft.nbt.StringTag.valueOf(fp)));
            tag.put("objective_fp", fingerprints);
        }
        if (situationSuspendedTicks != 0L) {
            tag.putLong("situation_suspended_ticks", situationSuspendedTicks);
        }
        if (!dispatchedPhases.isEmpty()) {
            tag.putByteArray("townstead_phases", dispatchedPhases.toByteArray());
        }
        if (!contentMigrations.isEmpty()) {
            ListTag migrations = new ListTag();
            contentMigrations.forEach(id -> migrations.add(net.minecraft.nbt.StringTag.valueOf(id)));
            tag.put("content_migrations", migrations);
        }
        if (transactionFault != null) {
            tag.putString("transaction_fault", transactionFault);
        }
        ListTag list = new ListTag();
        for (ObjectiveProgress p : progress) {
            list.add(p.save());
        }
        tag.put("progress", list);
        if (template != null) {
            tag.put("template", template.save());
        }
        if (situationInstance != null) {
            tag.putUUID("situation", situationInstance);
        }
        if (opportunityId != null) {
            tag.putUUID("opportunity", opportunityId);
        }
        if (graphState != null) {
            tag.put("graph_state", graphState.save());
        }
        if (graphRecovery != null) {
            tag.put("graph_recovery", graphRecovery.save());
        }
        if (instance != null) {
            // Absent on every quest that never needed an identity, so an untouched save stays untouched.
            tag.putUUID("instance", instance);
        }
        if (externalMarker || !externalBinding.isEmpty()) {
            tag.putString("external_consumer", externalConsumer);
            tag.putString("external_binding", externalBinding);
            tag.putString("external_definition", institutionalDefinitionJson);
            tag.putString("external_definition_fingerprint", institutionalDefinitionFingerprint);
        }
        if (institutionalMarker) {
            tag.putString("institutional_binding", institutionalBinding);
            tag.putString("institutional_definition", institutionalDefinitionJson);
            tag.putString("institutional_definition_fingerprint", institutionalDefinitionFingerprint);
        }
        if (!frozenRewards.isEmpty()) {
            CompoundTag frozen = new CompoundTag();
            frozenRewards.forEach((index, amount) -> frozen.putInt(String.valueOf(index), amount));
            tag.put("frozen_rewards", frozen);
        }
        if (!frozenRewardItems.isEmpty()) {
            CompoundTag frozenItems = new CompoundTag();
            frozenRewardItems.forEach((index, itemId) -> frozenItems.putString(String.valueOf(index), itemId));
            tag.put("frozen_reward_items", frozenItems);
        }
        if (!frozenNodeRewards.isEmpty()) {
            CompoundTag frozenNode = new CompoundTag();
            frozenNodeRewards.forEach(frozenNode::putInt);
            tag.put("frozen_node_rewards", frozenNode);
        }
        if (!frozenNodeRewardItems.isEmpty()) {
            CompoundTag frozenNodeItems = new CompoundTag();
            frozenNodeRewardItems.forEach(frozenNodeItems::putString);
            tag.put("frozen_node_reward_items", frozenNodeItems);
        }
        if (!frozenLocations.isEmpty()) {
            CompoundTag locations = new CompoundTag();
            frozenLocations.forEach((fingerprint, location) -> locations.put(fingerprint, location.save()));
            tag.put("frozen_locations", locations);
        }
        if (!locationSearches.isEmpty()) {
            CompoundTag searches = new CompoundTag();
            locationSearches.forEach((fingerprint, search) -> searches.put(fingerprint, search.save()));
            tag.put("location_searches", searches);
        }
        if (!repairLog.isEmpty()) {
            ListTag repairs = new ListTag();
            repairLog.forEach(line -> repairs.add(net.minecraft.nbt.StringTag.valueOf(line)));
            tag.put("repair_log", repairs);
        }
        if (!settledRows.isEmpty()) {
            ListTag settled = new ListTag();
            settledRows.values().forEach(row -> settled.add(row.save()));
            tag.put("settled_rows", settled);
        }
        return tag;
    }

    public static ActiveQuest load(CompoundTag tag) {
        Component name;
        try {
            name = NbtComponents.fromJsonString(tag.getString("villager_name"));
        } catch (RuntimeException malformedName) {
            name = Component.literal(tag.getString("villager_name"));
        }
        ResourceLocation profession = tag.contains("profession")
                ? ResourceLocation.tryParse(tag.getString("profession")) : null;
        List<ObjectiveProgress> progress = new ArrayList<>();
        ListTag list = tag.getList("progress", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            progress.add(ObjectiveProgress.load(list.getCompound(i)));
        }
        ResolvedTemplate template = tag.contains("template")
                ? ResolvedTemplate.load(tag.getCompound("template")) : null;
        UUID situationInstance = tag.hasUUID("situation") ? tag.getUUID("situation") : null;
        ActiveQuest quest = new ActiveQuest(
                ResourceLocation.parse(tag.getString("quest")),
                tag.getUUID("villager"),
                name != null ? name : Component.empty(),
                profession,
                ResourceLocation.parse(tag.getString("dimension")),
                tag.getLong("start"),
                tag.contains("start_day") ? OptionalLong.of(tag.getLong("start_day")) : OptionalLong.empty(),
                tag.contains("village") ? OptionalInt.of(tag.getInt("village")) : OptionalInt.empty(),
                progress,
                template,
                situationInstance);
        quest.residentSites.merge(tag.getCompound("resident_sites"));
        if (tag.hasUUID("instance")) {
            quest.instance = tag.getUUID("instance");
        }
        if (tag.hasUUID("opportunity")) {
            quest.opportunityId = tag.getUUID("opportunity");
        }
        if (tag.contains("graph_state", Tag.TAG_COMPOUND)) {
            quest.graphState = dev.otectus.mcaquests.narrative.graph.ActiveGraphState.load(
                    tag.getCompound("graph_state"));
        }
        if (tag.contains("graph_recovery", Tag.TAG_COMPOUND)) {
            quest.graphRecovery = GraphRecovery.load(tag.getCompound("graph_recovery"));
        }
        // Raw key presence is the trust boundary. A corrupt wrong-type value must stay institutional
        // and fail its bounded typed reads below, never silently downgrade into an ordinary quest.
        boolean institutionalMarker = tag.contains("institutional_binding")
                || tag.contains("institutional_definition")
                || tag.contains("institutional_definition_fingerprint");
        if (institutionalMarker) {
            quest.institutionalMarker = true;
            String institutionalBinding = tag.getString("institutional_binding");
            String institutionalDefinition = tag.getString("institutional_definition");
            String institutionalFingerprint = tag.getString("institutional_definition_fingerprint");
            // Presence is the security boundary. Bound malformed content before retaining it so corrupted
            // data fails closed without carrying an unbounded string through every later save.
            quest.institutionalBinding = institutionalBinding.length() <= 128 ? institutionalBinding : "";
            quest.institutionalDefinitionJson = institutionalDefinition.length() <= 131_072
                    ? institutionalDefinition : "";
            quest.institutionalDefinitionFingerprint = institutionalFingerprint.length() <= 128
                    ? institutionalFingerprint : "";
        }
        boolean hasExternalMarker = tag.contains("external_binding") || tag.contains("external_consumer")
                || tag.contains("external_definition") || tag.contains("external_definition_fingerprint");
        if (hasExternalMarker) {
            quest.externalMarker = true;
            String consumer = tag.getString("external_consumer");
            String binding = tag.getString("external_binding");
            String definition = tag.getString("external_definition");
            String fingerprint = tag.getString("external_definition_fingerprint");
            if (consumer.length() <= 64 && binding.length() <= 64
                    && definition.length() <= 131_072 && fingerprint.length() <= 128) {
                quest.externalConsumer = consumer;
                quest.externalBinding = binding;
                quest.institutionalDefinitionJson = definition;
                quest.institutionalDefinitionFingerprint = fingerprint;
            }
        }
        if (tag.contains("kingdom_binding", Tag.TAG_COMPOUND)) {
            KingdomBindingSnapshot.load(tag.getCompound("kingdom_binding")).ifPresent(quest::bindKingdom);
        }
        if (tag.contains("civic_building_binding", Tag.TAG_COMPOUND)) {
            CivicBuildingBinding.load(tag.getCompound("civic_building_binding"))
                    .ifPresent(quest::bindCivicBuilding);
        }
        quest.rewardClaimed = tag.getBoolean("claimed");
        quest.readyNotified = tag.getBoolean("ready_notified");
        quest.suspendedTicks = Math.max(0L, tag.getLong("suspended_ticks")); // 0 when absent
        quest.situationSuspendedTicks = Math.max(0L,
                Math.min(quest.suspendedTicks, tag.getLong("situation_suspended_ticks")));
        quest.outageAccountedUntil = tag.contains("outage_accounted", net.minecraft.nbt.Tag.TAG_LONG)
                ? tag.getLong("outage_accounted") : -1L;
        net.minecraft.nbt.ListTag fingerprints = tag.getList("objective_fp", net.minecraft.nbt.Tag.TAG_STRING);
        List<String> loadedFingerprints = new ArrayList<>(fingerprints.size());
        for (int i = 0; i < fingerprints.size(); i++) {
            loadedFingerprints.add(fingerprints.getString(i));
        }
        quest.objectiveFingerprints = List.copyOf(loadedFingerprints);
        if (tag.contains("townstead_phases", Tag.TAG_BYTE_ARRAY)) {
            quest.dispatchedPhases.or(java.util.BitSet.valueOf(tag.getByteArray("townstead_phases")));
        }
        ListTag migrations = tag.getList("content_migrations", Tag.TAG_STRING);
        for (int i = 0; i < migrations.size(); i++) {
            quest.contentMigrations.add(migrations.getString(i));
        }
        if (tag.contains("transaction_fault", Tag.TAG_STRING)) {
            quest.transactionFault = tag.getString("transaction_fault");
        }
        if (tag.contains("frozen_locations", Tag.TAG_COMPOUND)) {
            CompoundTag locations = tag.getCompound("frozen_locations");
            for (String fingerprint : locations.getAllKeys()) {
                FrozenLocation location = FrozenLocation.load(locations.getCompound(fingerprint));
                if (location != null) {
                    quest.frozenLocations.put(fingerprint, location);
                }
            }
        }
        if (tag.contains("location_searches", Tag.TAG_COMPOUND)) {
            CompoundTag searches = tag.getCompound("location_searches");
            for (String fingerprint : searches.getAllKeys()) {
                LocationSearch search = LocationSearch.load(searches.getCompound(fingerprint));
                if (search != null && !quest.frozenLocations.containsKey(fingerprint)) {
                    quest.locationSearches.put(fingerprint, search);
                }
            }
        }
        ListTag repairs = tag.getList("repair_log", Tag.TAG_STRING);
        for (int i = 0; i < repairs.size() && i < REPAIR_LOG_LIMIT; i++) {
            quest.recordRepair(repairs.getString(i));
        }
        if (tag.contains("frozen_rewards", Tag.TAG_COMPOUND)) {
            CompoundTag frozen = tag.getCompound("frozen_rewards");
            for (String key : frozen.getAllKeys()) {
                try {
                    quest.frozenRewards.put(Integer.parseInt(key), frozen.getInt(key));
                } catch (NumberFormatException ignored) {
                    // Drop an unparseable index rather than failing the whole quest load.
                }
            }
        }
        if (tag.contains("frozen_reward_items", Tag.TAG_COMPOUND)) {
            CompoundTag frozenItems = tag.getCompound("frozen_reward_items");
            for (String key : frozenItems.getAllKeys()) {
                try {
                    quest.frozenRewardItems.put(Integer.parseInt(key), frozenItems.getString(key));
                } catch (NumberFormatException ignored) {
                    // Drop an unparseable index rather than failing the whole quest load.
                }
            }
        }
        if (tag.contains("frozen_node_rewards", Tag.TAG_COMPOUND)) {
            CompoundTag frozenNode = tag.getCompound("frozen_node_rewards");
            for (String key : frozenNode.getAllKeys()) {
                if (frozenNode.contains(key, Tag.TAG_INT)) {
                    quest.frozenNodeRewards.put(key, frozenNode.getInt(key));
                }
            }
        }
        if (tag.contains("frozen_node_reward_items", Tag.TAG_COMPOUND)) {
            CompoundTag frozenNodeItems = tag.getCompound("frozen_node_reward_items");
            for (String key : frozenNodeItems.getAllKeys()) {
                quest.frozenNodeRewardItems.put(key, frozenNodeItems.getString(key));
            }
        }
        if (tag.contains("settled_rows", Tag.TAG_LIST)) {
            ListTag settled = tag.getList("settled_rows", Tag.TAG_COMPOUND);
            for (int i = 0; i < settled.size(); i++) {
                SettledRow row = SettledRow.load(settled.getCompound(i));
                if (row != null) {
                    quest.settledRows.put(row.index(), row);
                }
            }
        }
        return quest;
    }

    @Nullable
    public UUID opportunityId() {
        return opportunityId;
    }

    public void setOpportunityId(@Nullable UUID opportunityId) {
        this.opportunityId = opportunityId;
    }

    @Nullable
    public dev.otectus.mcaquests.narrative.graph.ActiveGraphState graphState() {
        return graphState;
    }

    public void setGraphState(@Nullable dev.otectus.mcaquests.narrative.graph.ActiveGraphState graphState) {
        this.graphState = graphState;
    }
}
