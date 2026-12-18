package dev.otectus.mcaquests.compat.townstead.v1;

import com.aetherianartificer.townstead.api.v1.TownsteadApiV1;
import com.aetherianartificer.townstead.api.v1.model.BuildingSnapshot;
import com.aetherianartificer.townstead.api.v1.model.CalendarSnapshot;
import com.aetherianartificer.townstead.api.v1.model.GeneSnapshot;
import com.aetherianartificer.townstead.api.v1.model.NeedLevel;
import com.aetherianartificer.townstead.api.v1.model.NeedsSnapshot;
import com.aetherianartificer.townstead.api.v1.model.ProgressionTrackSnapshot;
import com.aetherianartificer.townstead.api.v1.model.RootSnapshot;
import com.aetherianartificer.townstead.api.v1.model.ScheduleSnapshot;
import com.aetherianartificer.townstead.api.v1.model.SpiritSnapshot;
import com.aetherianartificer.townstead.api.v1.model.VillageId;
import com.aetherianartificer.townstead.api.v1.model.VillagerRecord;
import com.aetherianartificer.townstead.api.v1.model.VillagerSnapshot;
import com.aetherianartificer.townstead.api.v1.result.NeedResult;
import com.aetherianartificer.townstead.api.v1.result.SkillResult;
import com.aetherianartificer.townstead.api.v1.result.XpResult;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.NeedMutation;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadBuildingView;
import dev.otectus.mcaquests.compat.TownsteadCalendarView;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadCounters;
import dev.otectus.mcaquests.compat.TownsteadGeneVariantView;
import dev.otectus.mcaquests.compat.TownsteadGeneView;
import dev.otectus.mcaquests.compat.TownsteadLifeStageView;
import dev.otectus.mcaquests.compat.TownsteadMutationResult;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.compat.TownsteadProfessionTrackView;
import dev.otectus.mcaquests.compat.TownsteadResidentRecordView;
import dev.otectus.mcaquests.compat.TownsteadRootView;
import dev.otectus.mcaquests.compat.TownsteadScheduleView;
import dev.otectus.mcaquests.compat.TownsteadSpiritView;
import dev.otectus.mcaquests.compat.TownsteadStatus;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.compat.TownsteadAuthorityView;
import dev.otectus.mcaquests.compat.TownsteadCareerProgressView;
import dev.otectus.mcaquests.compat.TownsteadCareerView;
import dev.otectus.mcaquests.compat.TownsteadChronicleOutcome;
import dev.otectus.mcaquests.compat.TownsteadFactionView;
import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import dev.otectus.mcaquests.compat.TownsteadOrderView;
import dev.otectus.mcaquests.compat.TownsteadProfessionDefView;
import dev.otectus.mcaquests.compat.TownsteadSettingsView;
import dev.otectus.mcaquests.compat.TownsteadVillageBuilding;
import dev.otectus.mcaquests.compat.TownsteadWorksiteView;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The typed Townstead bridge, for Townstead builds that ship {@code api.v1}. Every method is a
 * direct call into a frozen, versioned surface that names no MCA type, so nothing here can be
 * linked to an MCA package layout. Chosen by {@code TownsteadCompat} when the API class is
 * present; older Townstead builds keep the reflective bridge, and a Townstead that ships the API
 * is never bound any other way.
 *
 * <p>Only ever loaded after the mod-present check, which is why it may import Townstead types
 * freely. {@code NoTownsteadStaticLinkTest} exempts this package for the same reason it exempts
 * the Reputation adapter, and asserts that it names nothing of Townstead's outside {@code api/v1}.
 *
 * <h2>Capabilities</h2>
 *
 * <p>Since 1.8.2 a capability is bound only when every {@code api.v1} member it stands on is present in
 * the <em>installed</em> Townstead ({@link ApiCapabilityProbe}): the members are probed once when the
 * bridge is built, a default method that only returns a permissive fallback does not count, and a member
 * that later raises a {@link LinkageError} takes down the capabilities that need it -- and turns
 * {@code FULL} into {@code PARTIAL} -- instead of being logged and forgotten. A Townstead event this build
 * cannot subscribe to removes the capability that needs it the same way. Before 1.8.2 every capability
 * was reported bound whenever the API generation was 1, whatever actually linked.
 *
 * <p>What the contract does <em>not</em> promise is that a write will be accepted: a server can refuse
 * writes from this mod's source id in Townstead's config, and Townstead gates thirst and temperature behind
 * other mods. Those come back per call -- {@link TownsteadMutationResult.Reason#POLICY_DENIED} and
 * {@link TownsteadMutationResult.Reason#FEATURE_GATED} -- never as a missing capability, because they are
 * policy rather than breakage and can change without a restart.
 *
 * <h2>Result semantics</h2>
 *
 * <p>Results carry the same numbers the reflective bridge reports, so nothing downstream can tell
 * the two apart: {@code requested} is the distance the caller asked the value to move,
 * {@code applied} the distance it moved, and {@code before}/{@code after} are on the axis the
 * caller spoke in -- fatigue when the mutation said fatigue, although Townstead's API only speaks
 * energy.
 *
 * <h2>Drift</h2>
 *
 * <p>The API promises to be frozen once shipped, and this adapter was written against a pinned
 * revision of it. Should a Townstead build nevertheless change a signature this adapter calls, the
 * JVM raises a {@link LinkageError} at that call site -- inside a quest tick, a reward grant or an
 * event -- so every entry point catches it: the read answers empty, the mutation fails as
 * {@link TownsteadMutationResult.Reason#INTERNAL_ERROR}, the member is named once in the log and
 * in {@link #unresolvedMembers()}, and nothing else is affected. That is the same unit of failure
 * the reflective bridge has always had, one capability at a time.
 */
public final class ApiTownsteadBridge implements TownsteadBridge {

    /** Members that raised a {@link LinkageError}, for the log and the status command. */
    private static final Set<String> DRIFTED = ConcurrentHashMap.newKeySet();

    /** Members that raised a {@link RuntimeException}; logged once without permanent capability drift. */
    private static final Set<String> RUNTIME_WARNED = ConcurrentHashMap.newKeySet();

    /** Every write this mod makes is attributed to this source, so a server can refuse it in Townstead's config. */
    public static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath("mcaquests", "quests");

    /** The API generation this adapter was written against. Anything else is refused, not guessed at. */
    static final int SUPPORTED_API_VERSION = 1;

    private final TownsteadApiV1 api;
    private final String version;
    private final boolean supported;
    /** What {@link ApiCapabilityProbe} found in the installed API when this bridge was built. */
    private final ApiCapabilityProbe.Result probe;
    /** Capabilities whose Townstead event could not be subscribed to. */
    private final Set<TownsteadCapability> eventFailures = ConcurrentHashMap.newKeySet();

    /** Production: resolves the live API. Throws when Townstead's implementation is missing, which the caller reports. */
    public ApiTownsteadBridge() {
        this(TownsteadApiV1.get());
    }

    /** Test seam: any {@link TownsteadApiV1}. */
    ApiTownsteadBridge(TownsteadApiV1 api) {
        this.api = api;
        this.version = api.getModVersion();
        this.supported = api.getApiVersion() == SUPPORTED_API_VERSION;
        this.probe = supported ? ApiCapabilityProbe.probe(api)
                : new ApiCapabilityProbe.Result(Set.of(), List.of());
    }

    TownsteadApiV1 api() {
        return api;
    }

    @Override
    public void onBound() {
        if (supported) {
            eventFailures.addAll(ApiTownsteadEvents.start(api, this::has));
        }
    }

    @Override
    public void onUnbound() {
        ApiTownsteadEvents.stop();
    }

    @Override
    public TownsteadStatus status() {
        if (!supported) {
            return TownsteadStatus.DISABLED;
        }
        return capabilities().containsAll(offeredCapabilities()) ? TownsteadStatus.FULL : TownsteadStatus.PARTIAL;
    }

    /**
     * What the probe bound, less whatever has drifted since and whatever event could not be subscribed to.
     * Recomputed on every call, so a drift reported from inside a quest tick is visible to the next gate.
     */
    @Override
    public Set<TownsteadCapability> capabilities() {
        if (!supported) {
            return Set.of();
        }
        EnumSet<TownsteadCapability> bound = probe.bound().isEmpty()
                ? EnumSet.noneOf(TownsteadCapability.class) : EnumSet.copyOf(probe.bound());
        for (String member : DRIFTED) {
            bound.removeAll(ApiCapabilityProbe.dependents(member));
        }
        bound.removeAll(eventFailures);
        return bound;
    }

    /** The typed path can offer every capability there is. */
    @Override
    public Set<TownsteadCapability> offeredCapabilities() {
        return EnumSet.allOf(TownsteadCapability.class);
    }

    @Override
    public String detectedVersion() {
        return version;
    }

    @Override
    public Optional<String> variant() {
        return Optional.of("api-v" + api.getApiVersion() + "-r" + api.getApiRevision());
    }

    @Override
    public String bindingPath() {
        return supported ? "api-v1"
                : "disabled: Townstead api generation " + api.getApiVersion() + " is not the generation " + SUPPORTED_API_VERSION
                + " this build supports";
    }

    @Override
    public List<String> unresolvedMembers() {
        List<String> out = new ArrayList<>();
        if (!supported) {
            out.add("api generation " + api.getApiVersion());
        }
        for (String member : probe.missing()) {
            out.add(member + " (absent)");
        }
        out.addAll(DRIFTED);
        for (TownsteadCapability capability : eventFailures) {
            out.add("event for " + capability.name() + " (not subscribed)");
        }
        return List.copyOf(out);
    }

    /**
     * Runs one API call, turning API drift into the fallback rather than an exception up the tick. A member
     * that has already drifted is not called again: it would only raise the same error, and its
     * capabilities are already gone.
     */
    private static <T> T guarded(String member, Supplier<T> body, T fallback) {
        if (DRIFTED.contains(member)) {
            return fallback;
        }
        try {
            return body.get();
        } catch (LinkageError drift) {
            reportDrift(member, drift);
            return fallback;
        } catch (RuntimeException runtimeError) {
            if (RUNTIME_WARNED.add(member)) {
                McaQuests.LOGGER.warn("[MCA: Quests] Townstead's api.v1 raised {} at {}; returning fallback without marking drift.",
                        runtimeError.toString(), member, runtimeError);
            }
            return fallback;
        }
    }

    /** Test seam: forget recorded drift so one test's fault does not show in another's status. */
    static void resetDriftForTest() {
        DRIFTED.clear();
        RUNTIME_WARNED.clear();
    }

    static void reportDrift(String member, LinkageError drift) {
        if (DRIFTED.add(member)) {
            Set<TownsteadCapability> lost = ApiCapabilityProbe.dependents(member);
            McaQuests.LOGGER.warn("[MCA: Quests] Townstead's api.v1 no longer matches the revision this build was "
                    + "compiled against at {} ({}); {} until the mod is rebuilt against the installed Townstead, and "
                    + "the content needing it pauses. Please report this with your Townstead version.", member,
                    drift.toString(), lost.isEmpty() ? "that feature is disabled" : "capabilities " + lost + " are unbound");
        }
    }

    private boolean live(TownsteadCapability capability) {
        return supported && has(capability);
    }

    // --- reads -----------------------------------------------------------------------------------

    @Override
    public Optional<TownsteadVillagerView> villager(Entity entity) {
        if (!supported || entity == null) {
            return Optional.empty();
        }
        TownsteadCounters.villagerRead();
        return guarded("villagers.snapshot", () -> api.villagers().snapshot(entity).map(ApiTownsteadBridge::villagerView),
                Optional.empty());
    }

    @Override
    public Optional<TownsteadCalendarView> calendar(MinecraftServer server) {
        if (!supported || server == null) {
            return Optional.empty();
        }
        return guarded("calendar.today", () -> {
            CalendarSnapshot c = api.calendar().today(server);
            // The API answers a zeroed snapshot rather than empty when the calendar cannot be read.
            if (c == null || (c.profileId().isEmpty() && c.worldDay() == 0L && c.daysInYear() == 0)) {
                return Optional.<TownsteadCalendarView>empty();
            }
            return Optional.of(calendarView(c));
        }, Optional.empty());
    }

    @Override
    public Optional<TownsteadBuildingView> buildingAt(ServerLevel level, BlockPos pos) {
        if (!supported || level == null || pos == null) {
            return Optional.empty();
        }
        return guarded("villages.buildingAt", () -> api.villages().buildingAt(level, pos).map(ApiTownsteadBridge::buildingView),
                Optional.empty());
    }

    @Override
    public Optional<TownsteadRootView> root(ResourceLocation id) {
        if (!supported || id == null) {
            return Optional.empty();
        }
        return guarded("social.root", () -> api.social().root(id).map(ApiTownsteadBridge::rootView), Optional.empty());
    }

    @Override
    public Optional<TownsteadGeneView> gene(ResourceLocation id) {
        if (!supported || id == null) {
            return Optional.empty();
        }
        return guarded("social.gene", () -> api.social().gene(id).map(ApiTownsteadBridge::geneView), Optional.empty());
    }

    @Override
    public Optional<TownsteadSpiritView> spiritForVillage(ServerLevel level, int villageId) {
        if (!supported || level == null || level.getServer() == null) {
            return Optional.empty();
        }
        VillageId id = new VillageId(level.dimension().location(), villageId);
        return guarded("villages.spirit", () -> api.villages().spirit(level.getServer(), id).map(s -> spiritView(villageId, s)),
                Optional.empty());
    }

    @Override
    public Optional<TownsteadResidentRecordView> lastKnownResident(MinecraftServer server, UUID villager) {
        if (!supported || server == null || villager == null) {
            return Optional.empty();
        }
        return guarded("villagers.record", () -> api.villagers().record(server, villager).map(ApiTownsteadBridge::recordView),
                Optional.empty());
    }

    @Override
    public Set<ResourceLocation> learnedSkills(Entity villager) {
        if (!supported || villager == null) {
            return Set.of();
        }
        return guarded("professions.learnedSkills", () -> api.professions().learnedSkills(villager), Set.of());
    }

    @Override
    public boolean hasSkill(Entity villager, ResourceLocation skillId) {
        return supported && villager != null && skillId != null
                && guarded("professions.hasSkill", () -> api.professions().hasSkill(villager, skillId), false);
    }

    @Override
    public boolean isKnownSpirit(String spiritId) {
        return supported && spiritId != null && guarded("villages.isKnownSpirit", () -> api.villages().isKnownSpirit(spiritId), false);
    }

    @Override
    public TownsteadProfessionTrackView professionTrack(String professionId) {
        String requested = professionId == null ? "" : professionId;
        if (!supported || requested.isEmpty()) {
            return TownsteadProfessionTrackView.none(requested);
        }
        // The API answers empty for a profession with no progression at all, which is precisely the
        // zero/default-spec case the reflective bridge had to reverse-engineer. Reported under the id
        // the caller asked with, as the reflective bridge does, so callers' own caches stay keyed.
        Optional<ProgressionTrackSnapshot> track = guarded("professions.track", () -> api.professions().track(requested),
                Optional.empty());
        if (track.isEmpty()) {
            return TownsteadProfessionTrackView.none(requested);
        }
        ProgressionTrackSnapshot t = track.get();
        if (t.maxTier() <= 0 || t.maxXp() <= 0) {
            return TownsteadProfessionTrackView.none(requested);
        }
        // One entry per tier, tier one first: the same shape the reflective bridge recovers by
        // bisecting Townstead's tier arithmetic. Every profession the API knows is in Townstead's
        // data-driven registry, built in or from a pack, so the registry-known flag is true.
        return new TownsteadProfessionTrackView(requested, t.tierThresholds(), t.maxTier(), t.maxXp(),
                Math.max(0, t.dailyXpCap()), true);
    }

    @Override
    public boolean isKnownSkill(ResourceLocation skillId) {
        return supported && skillId != null && guarded("professions.isKnownSkill", () -> api.professions().isKnownSkill(skillId), false);
    }

    @Override
    public Set<ResourceLocation> knownSkillIds() {
        return supported ? guarded("professions.skillIds", () -> api.professions().skillIds(), Set.of()) : Set.of();
    }

    // --- Townstead 0.8 reads (1.8.2) ---------------------------------------------------------------

    @Override
    public Optional<TownsteadSettingsView> settings(MinecraftServer server) {
        if (!live(TownsteadCapability.READ_SETTINGS)) {
            return Optional.empty();
        }
        return guarded("settings.systems", () -> ApiReads.settings(api), Optional.empty());
    }

    @Override
    public boolean contentEnabled(ResourceLocation blockOrItem) {
        if (!live(TownsteadCapability.READ_SETTINGS) || blockOrItem == null) {
            return true;
        }
        return guarded("settings.contentEnabled", () -> ApiReads.contentEnabled(api, blockOrItem), true);
    }

    /**
     * Career definitions only change on a datapack reload, so they are kept until {@link #invalidateDataCaches}
     * -- the reload generation -- rather than rebuilt, rank names and all, on every poll that names a career.
     */
    private final Map<String, Optional<TownsteadProfessionDefView>> professionDefs = new ConcurrentHashMap<>();
    private volatile List<String> professionIds;

    @Override
    public void invalidateDataCaches() {
        professionDefs.clear();
        professionIds = null;
    }

    @Override
    public Optional<TownsteadProfessionDefView> professionDefinition(String careerId) {
        if (!live(TownsteadCapability.READ_CAREERS) || careerId == null || careerId.isBlank()) {
            return Optional.empty();
        }
        Optional<TownsteadProfessionDefView> cached = professionDefs.get(careerId);
        if (cached != null) {
            return cached;
        }
        Optional<TownsteadProfessionDefView> read = guarded("professions.profession",
                () -> ApiReads.profession(api, careerId), Optional.empty());
        if (professionDefs.size() < 512) {
            professionDefs.put(careerId, read);
        }
        return read;
    }

    @Override
    public List<String> professionIds() {
        if (!live(TownsteadCapability.READ_CAREERS)) {
            return List.of();
        }
        List<String> cached = professionIds;
        if (cached == null) {
            cached = guarded("professions.professionIds", () -> ApiReads.professionIds(api), List.of());
            professionIds = cached;
        }
        return cached;
    }

    @Override
    public Optional<TownsteadCareerProgressView> careerProgress(Entity entity, String careerId) {
        if (!live(TownsteadCapability.READ_CAREERS) || entity == null || careerId == null || careerId.isBlank()) {
            return Optional.empty();
        }
        return guarded("professions.progress", () -> ApiReads.progress(api, entity, careerId), Optional.empty());
    }

    @Override
    public Optional<TownsteadCareerView> career(Entity entity) {
        if (!live(TownsteadCapability.READ_CAREERS) || entity == null) {
            return Optional.empty();
        }
        return guarded("professions.career", () -> ApiReads.career(api, entity), Optional.empty());
    }

    @Override
    public Optional<TownsteadNeedsView> needs(Entity entity) {
        if (!live(TownsteadCapability.READ_NEED_LEVELS) || entity == null) {
            return Optional.empty();
        }
        return guarded("villagers.needs", () -> api.villagers().needs(entity).map(ApiTownsteadBridge::needsView),
                Optional.empty());
    }

    @Override
    public Optional<List<TownsteadVillageBuilding>> villageBuildings(MinecraftServer server, ResourceLocation dimension,
                                                                     int villageId) {
        if (!live(TownsteadCapability.READ_BUILDING) || server == null || dimension == null || villageId < 0) {
            return Optional.empty();
        }
        VillageId id = new VillageId(dimension, villageId);
        return guarded("villages.buildings", () -> ApiReads.buildings(api, server, id), Optional.empty());
    }

    @Override
    public List<TownsteadWorksiteView> worksites(MinecraftServer server, ResourceLocation dimension, int villageId) {
        if (!live(TownsteadCapability.READ_WORK) || server == null || dimension == null || villageId < 0) {
            return List.of();
        }
        VillageId id = new VillageId(dimension, villageId);
        return guarded("work.worksites", () -> ApiReads.worksites(api, server, id), List.of());
    }

    @Override
    public Optional<TownsteadWorksiteView> worksite(MinecraftServer server, long worksiteId) {
        if (!live(TownsteadCapability.READ_WORK) || server == null) {
            return Optional.empty();
        }
        return guarded("work.worksite", () -> ApiReads.worksite(api, server, worksiteId), Optional.empty());
    }

    @Override
    public List<TownsteadOrderView> orders(MinecraftServer server, long worksiteId) {
        if (!live(TownsteadCapability.READ_WORK) || server == null) {
            return List.of();
        }
        return guarded("work.orders", () -> ApiReads.orders(api, server, worksiteId), List.of());
    }

    /**
     * Townstead's count resolves the village by its integer id within whatever level it is handed, so the
     * {@link VillageId} is built from that very level's dimension: a count can never be taken for village 3
     * of the Nether inside the Overworld's storage.
     */
    @Override
    public OptionalInt stockCount(ServerLevel level, int villageId, ResourceLocation id, boolean tag) {
        if (!live(TownsteadCapability.READ_STOCK) || level == null || villageId < 0 || id == null) {
            return OptionalInt.empty();
        }
        VillageId village = new VillageId(level.dimension().location(), villageId);
        Integer count = tag
                ? guarded("work.countTag", () -> api.work().countTag(level, village, id), null)
                : guarded("work.countItem", () -> api.work().countItem(level, village, id), null);
        return count == null ? OptionalInt.empty() : OptionalInt.of(Math.max(0, count));
    }

    @Override
    public Optional<TownsteadHangoutVisitView> hangoutVisit(Entity villager) {
        if (!live(TownsteadCapability.READ_HANGOUTS) || villager == null) {
            return Optional.empty();
        }
        return guarded("hangouts.visit", () -> api.hangouts().visit(villager).map(ApiReads::visitView), Optional.empty());
    }

    @Override
    public List<ResourceLocation> hangoutVenueIds() {
        if (!live(TownsteadCapability.READ_HANGOUTS)) {
            return List.of();
        }
        return guarded("hangouts.venueIds", () -> List.copyOf(api.hangouts().venueIds()), List.of());
    }

    @Override
    public TownsteadChronicleOutcome recordChronicle(ServerLevel level, LivingEntity actor, LivingEntity other,
                                                     String triggerKey, float magnitude, Map<String, String> params) {
        if (!live(TownsteadCapability.RECORD_CHRONICLES) || level == null || actor == null || triggerKey == null) {
            return TownsteadChronicleOutcome.UNAVAILABLE;
        }
        java.util.OptionalLong story = guarded("chronicles.emit", () -> api.chronicles().emit(level, actor, other,
                triggerKey, magnitude, params == null ? Map.of() : params), null);
        if (story == null) {
            return TownsteadChronicleOutcome.UNAVAILABLE;
        }
        return story.isPresent() ? TownsteadChronicleOutcome.RECORDED : TownsteadChronicleOutcome.NO_STORY;
    }

    @Override
    public Optional<TownsteadFactionView> settlementFaction(MinecraftServer server, ResourceLocation dimension,
                                                            int villageId) {
        if (!live(TownsteadCapability.READ_POLITICS) || server == null || dimension == null || villageId < 0) {
            return Optional.empty();
        }
        VillageId id = new VillageId(dimension, villageId);
        return guarded("politics.faction", () -> ApiReads.faction(api, server, id), Optional.empty());
    }

    @Override
    public Optional<TownsteadAuthorityView> mayAct(MinecraftServer server, UUID person, ResourceLocation faction,
                                                   ResourceLocation capability) {
        if (!live(TownsteadCapability.READ_POLITICS) || server == null || person == null || faction == null
                || capability == null) {
            return Optional.empty();
        }
        return guarded("politics.mayAct",
                () -> Optional.of(ApiReads.authority(api.politics().mayAct(server, person, faction, capability))),
                Optional.empty());
    }

    // --- mutations -------------------------------------------------------------------------------

    @Override
    public TownsteadMutationResult changeNeeds(Entity villager, NeedMutation mutation) {
        if (mutation == null || mutation.need() == null || mutation.mode() == null
                || !Double.isFinite(mutation.amount())) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
        }
        if (!supported) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (villager == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        String needId = switch (mutation.need()) {
            case HUNGER -> NeedsSnapshot.HUNGER;
            case SATURATION -> NeedsSnapshot.SATURATION;
            case THIRST -> NeedsSnapshot.THIRST;
            case QUENCHED -> NeedsSnapshot.QUENCHED;
            case FATIGUE, ENERGY -> NeedsSnapshot.ENERGY;
        };
        // Fatigue is energy the other way up; Townstead's API only speaks energy. Converted on the way
        // in and converted back on the way out, so the caller's numbers stay on the caller's axis.
        boolean inverted = mutation.need() == NeedMutation.Need.FATIGUE;
        double amount = mutation.amount();
        if (inverted) {
            amount = mutation.mode() == NeedMutation.Mode.DELTA ? -amount : TownsteadNeedsView.FATIGUE_MAX - amount;
        }
        int value = (int) Math.round(amount);
        boolean delta = mutation.mode() == NeedMutation.Mode.DELTA;
        NeedResult result = guarded(delta ? "villagers.adjustNeed" : "villagers.setNeed", () -> delta
                ? api.villagers().adjustNeed(villager, needId, value, SOURCE)
                : api.villagers().setNeed(villager, needId, value, SOURCE), null);
        if (result == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        }
        double before = inverted ? TownsteadNeedsView.FATIGUE_MAX - result.before() : result.before();
        double after = inverted ? TownsteadNeedsView.FATIGUE_MAX - result.after() : result.after();
        return switch (result.status()) {
            case APPLIED -> {
                // "Requested" is how far the caller asked the value to move, which for a target is the
                // distance from where it was -- the reflective bridge's definition, kept on purpose.
                int requested = mutation.mode() == NeedMutation.Mode.DELTA
                        ? Math.abs(value)
                        : (int) Math.round(Math.abs(mutation.amount() - before));
                int applied = Math.abs(result.after() - result.before());
                yield TownsteadMutationResult.success(requested, applied, before, after);
            }
            case NO_CHANGE -> TownsteadMutationResult.noChange(before);
            // Not simulated for this villager (thirst without a thirst mod) is a gate; a refused source is policy.
            case GATED -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.FEATURE_GATED);
            case DISABLED -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.POLICY_DENIED);
            case UNKNOWN_NEED -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
            case NOT_A_VILLAGER -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
            default -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        };
    }

    @Override
    public TownsteadMutationResult awardProfessionXp(Entity villager, String professionId, int requestedXp,
                                                     boolean respectDailyCap) {
        if (!supported) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (requestedXp <= 0 || professionId == null || professionId.isBlank()) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
        }
        if (villager == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        XpResult result = guarded("professions.awardXp",
                () -> api.professions().awardXp(villager, professionId, requestedXp, respectDailyCap, SOURCE), null);
        return xpResult(result, requestedXp);
    }

    /**
     * Career experience for a player (1.8.2). Townstead keeps one career profile shape for villagers and
     * players and its {@code awardXp} accepts either; this is the only mutation MCA: Quests extends to a
     * player.
     */
    @Override
    public TownsteadMutationResult awardPlayerCareerXp(net.minecraft.server.level.ServerPlayer player, String careerId,
                                                       int requestedXp, boolean respectDailyCap) {
        if (!live(TownsteadCapability.READ_CAREERS) || !live(TownsteadCapability.AWARD_PROFESSION_XP)) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (requestedXp <= 0 || careerId == null || careerId.isBlank()) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
        }
        if (player == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        XpResult result = guarded("professions.awardXp",
                () -> api.professions().awardXp(player, careerId, requestedXp, respectDailyCap, SOURCE), null);
        return xpResult(result, requestedXp);
    }

    private static TownsteadMutationResult xpResult(XpResult result, int requestedXp) {
        if (result == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        }
        return switch (result.status()) {
            // A partial award is a success with applied < requested, exactly as the reflective path reports it.
            case APPLIED -> TownsteadMutationResult.xp(requestedXp, result.applied(), result.xpBefore(),
                    result.xpAfter(), result.tierBefore(), result.tierAfter());
            case DAILY_CAP -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.DAILY_CAP);
            case AT_MAX -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.AT_LIMIT);
            case INVALID, NO_PROGRESSION -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
            case NOT_A_VILLAGER -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
            case DISABLED -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.POLICY_DENIED);
            default -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        };
    }

    @Override
    public TownsteadMutationResult learnSkill(Entity villager, ResourceLocation skillId, boolean force) {
        if (!supported) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (villager == null || skillId == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        return skill(guarded("professions.learnSkill", () -> api.professions().learnSkill(villager, skillId, force, SOURCE), null), 0, 1);
    }

    @Override
    public TownsteadMutationResult forgetSkill(Entity villager, ResourceLocation skillId) {
        if (!supported) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (villager == null || skillId == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        // Never forced: a profession's retraining lock is Townstead's policy, and the reflective
        // bridge never overrode it either. It comes back as a gate.
        return skill(guarded("professions.forgetSkill", () -> api.professions().forgetSkill(villager, skillId, false, SOURCE), null), 1, 0);
    }

    @Override
    public TownsteadMutationResult dispatchTransition(ServerLevel level, LivingEntity villager,
                                                      ResourceLocation taskId, String phase) {
        if (!supported) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
        }
        if (level == null || villager == null || taskId == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
        }
        Integer played = guarded("social.dispatchTaskTransition",
                () -> api.social().dispatchTaskTransition(level, villager, taskId, phase == null ? "" : phase), null);
        if (played == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        }
        return played > 0 ? TownsteadMutationResult.success(1, played, 0, played) : TownsteadMutationResult.noChange(0);
    }

    private static TownsteadMutationResult skill(SkillResult result, int before, int after) {
        if (result == null) {
            return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        }
        return switch (result.status()) {
            case APPLIED -> TownsteadMutationResult.success(1, 1, before, after);
            case ALREADY -> TownsteadMutationResult.noChange(after);
            case UNKNOWN_SKILL -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INVALID_VALUE);
            case PREREQUISITES_UNMET -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.PREREQUISITES_UNMET);
            // A retraining lock and a refused source are both Townstead's policy, not something a retry fixes.
            case LOCKED, DISABLED -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.POLICY_DENIED);
            case NOT_A_VILLAGER -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.TARGET_MISSING);
            default -> TownsteadMutationResult.failed(TownsteadMutationResult.Reason.INTERNAL_ERROR);
        };
    }

    // --- conversions -----------------------------------------------------------------------------

    /** {@code dock_l3} to {@code dock}: the same parse Townstead publishes as {@code BuildingSnapshot.family}. */
    static String family(String type) {
        return TownsteadBuildingView.familyOf(type);
    }

    static TownsteadVillagerView villagerView(VillagerSnapshot v) {
        return new TownsteadVillagerView(v.uuid(), v.name(), v.entityType(), v.rootId(), v.lifeStage(),
                v.biologicalAgeDays(), v.apparentAgeYears(), v.immortal(), v.ageless(), v.senior(), v.personalityId(),
                v.professionId(), v.professionTier(), v.professionXp(), v.fertility(), scheduleView(v.schedule()),
                needsView(v.needs()), v.carriedVariants(), v.expressedAlleles(), v.heritage());
    }

    static TownsteadNeedsView needsView(NeedsSnapshot n) {
        if (n == null) {
            return new TownsteadNeedsView(0, 0f, 0f, 0, 0, 0f, TownsteadNeedsView.FATIGUE_MAX, false, true);
        }
        // The structured levels and the temperature readings are 0.8's; guarded on their own so a Townstead
        // whose NeedsSnapshot predates them still yields the classic needs.
        Map<String, dev.otectus.mcaquests.compat.TownsteadNeedLevelView> levels = guarded("needs.levels",
                () -> ApiReads.levels(n), Map.of());
        int body = guarded("needs.bodyTemperatureTenths", n::bodyTemperatureTenths, TownsteadNeedsView.NO_TEMPERATURE);
        int ambient = guarded("needs.ambientTemperatureTenths", n::ambientTemperatureTenths,
                TownsteadNeedsView.NO_TEMPERATURE);
        return new TownsteadNeedsView(n.hunger(), n.saturation(), n.hungerExhaustion(), n.thirst(), n.quenched(),
                n.thirstExhaustion(), fatigueOf(n.energy()), n.collapsed(), !n.thirstSimulated(), levels, body, ambient);
    }

    /**
     * The register keeps only what it stores: hunger, thirst, energy, collapse. Saturation, quenched
     * and the exhaustion counters read as zero, which is why record-based judgements compare only
     * the four. Thirst reads as gated when the register says the need is not simulated.
     */
    static TownsteadResidentRecordView recordView(VillagerRecord r) {
        Map<String, NeedLevel> levels = r.levels();
        NeedLevel hunger = levels.get(NeedsSnapshot.HUNGER);
        NeedLevel thirst = levels.get(NeedsSnapshot.THIRST);
        NeedLevel energy = levels.get(NeedsSnapshot.ENERGY);
        boolean thirstSimulated = thirst != null && thirst.enabled();
        Map<String, dev.otectus.mcaquests.compat.TownsteadNeedLevelView> structured = new java.util.LinkedHashMap<>();
        levels.forEach((id, level) -> structured.put(id, new dev.otectus.mcaquests.compat.TownsteadNeedLevelView(
                level.needId(), level.value(), level.min(), level.max(), level.neutral(), level.band(),
                level.crisis(), level.enabled())));
        NeedLevel temperature = levels.get(NeedsSnapshot.TEMPERATURE);
        int body = temperature != null && temperature.enabled() ? temperature.value() : TownsteadNeedsView.NO_TEMPERATURE;
        TownsteadNeedsView needs = new TownsteadNeedsView(
                hunger == null ? 0 : hunger.value(), 0f, 0f,
                thirst == null ? 0 : thirst.value(), 0, 0f,
                energy == null ? TownsteadNeedsView.FATIGUE_MAX : fatigueOf(energy.value()),
                r.collapsed(), !thirstSimulated, structured, body, TownsteadNeedsView.NO_TEMPERATURE);
        return new TownsteadResidentRecordView(r.uuid(), r.name(),
                r.village().map(VillageId::dimension).orElse(null),
                r.village().map(VillageId::villageId).orElse(-1),
                r.professionId(), r.professionTier(), needs, r.loaded(), r.alive(),
                r.lastSeenGameTime(), r.lastSeenWorldDay());
    }

    /** Energy on Townstead's rising scale back to fatigue on the falling one this mod's views keep. */
    static int fatigueOf(int energy) {
        return TownsteadNeedsView.FATIGUE_MAX - Math.max(0, Math.min(TownsteadNeedsView.FATIGUE_MAX, energy));
    }

    static TownsteadScheduleView scheduleView(ScheduleSnapshot s) {
        if (s == null) {
            return new TownsteadScheduleView("", "", false, false, 0, 0, 0, "", "", "", List.of(), List.of());
        }
        return new TownsteadScheduleView(s.mode(), s.templateId(), s.customShifts(), s.nonDefaultCustomShifts(),
                s.currentTickHour(), s.currentDisplayHour(), s.currentShiftOrdinal(), s.currentActivity(),
                s.plannedActivity(), s.currentTemplateId(), s.shifts(), s.weekDayTemplates());
    }

    static TownsteadBuildingView buildingView(BuildingSnapshot b) {
        return new TownsteadBuildingView(b.id(), b.village().villageId(), b.type(), b.size(),
                b.center().getX(), b.center().getY(), b.center().getZ(),
                b.min().getX(), b.min().getY(), b.min().getZ(),
                b.max().getX(), b.max().getY(), b.max().getZ());
    }

    static TownsteadSpiritView spiritView(int villageId, SpiritSnapshot s) {
        return new TownsteadSpiritView(villageId, s.perSpirit(), s.total(), s.contributingBuildings(), s.tierIndex(),
                s.classification(), s.primarySpiritId().orElse(""), s.secondarySpiritId().orElse(""));
    }

    static TownsteadCalendarView calendarView(CalendarSnapshot c) {
        return new TownsteadCalendarView(c.profileId(), c.worldDay(), c.epochYearOffset(), c.timeMode(), c.year(),
                c.month(), c.day(), c.dayOfYear(), c.dayOfWeek(), c.season());
    }

    static TownsteadRootView rootView(RootSnapshot r) {
        List<TownsteadLifeStageView> stages = new ArrayList<>();
        for (RootSnapshot.LifeStageInfo stage : r.lifeStages()) {
            stages.add(new TownsteadLifeStageView(stage.id(), stage.label(), stage.days(), stage.scale(),
                    stage.presentsAs(), stage.narrativeStart(), stage.narrativeEnd()));
        }
        return new TownsteadRootView(r.id(), r.displayName(), r.species(), r.ancestry(), r.lineage(),
                r.effectiveSpecies(), r.defaultGenes(), stages);
    }

    static TownsteadGeneView geneView(GeneSnapshot g) {
        List<TownsteadGeneVariantView> variants = new ArrayList<>();
        for (GeneSnapshot.VariantInfo v : g.variants()) {
            variants.add(new TownsteadGeneVariantView(v.id(), v.displayName(), v.weight(), v.type()));
        }
        return new TownsteadGeneView(g.id(), g.displayName(), g.description(), g.category(), g.dominance(), g.locus(),
                g.weight(), g.displayMode(), variants);
    }
}
