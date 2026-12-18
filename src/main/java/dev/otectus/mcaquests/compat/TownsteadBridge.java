package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The seam to the optional Townstead integration (Townstead spec §3.4), built to the same discipline
 * as {@link FtbqBridge} and {@link ReputationBridge}.
 *
 * <p><b>Only {@code java.*} and {@code net.minecraft.*} types, plus MCA: Quests' own
 * {@code Townstead*View} records, may appear in this interface.</b> The real implementation lives
 * under {@code compat.townstead} and is reached by name from {@link TownsteadCompat} only after
 * {@code ModList} confirms Townstead is present. Nothing here — nor anything reachable from here
 * without that check — may name a {@code com.aetherianartificer.townstead} type;
 * {@code NoTownsteadStaticLinkTest} enforces it.
 *
 * <p><b>Every method is total.</b> Reads return empty and mutations return a failure
 * {@link TownsteadMutationResult} rather than throwing, because these are called from eligibility
 * passes, polling objectives and reward grants where an exception would take a quest — or a tick —
 * with it. A capability that fails to bind disables its own features and nothing else.
 */
public interface TownsteadBridge {

    /** How much of Townstead bound. {@link TownsteadStatus#ABSENT} when the mod is not installed. */
    TownsteadStatus status();

    /** Outcome of verifying a legacy 0.7.x synthetic MCA building against live world/overlay evidence. */
    record LegacyVerification(Status status, String reason) {
        public enum Status {
            NOT_APPLICABLE,
            VERIFIED,
            REJECTED,
            UNLOADED_CHUNKS,
            UNAVAILABLE
        }

        public static LegacyVerification notApplicable() {
            return new LegacyVerification(Status.NOT_APPLICABLE, "");
        }

        public static LegacyVerification verified(String reason) {
            return new LegacyVerification(Status.VERIFIED, reason);
        }

        public static LegacyVerification rejected(String reason) {
            return new LegacyVerification(Status.REJECTED, reason);
        }

        public static LegacyVerification unloaded(String reason) {
            return new LegacyVerification(Status.UNLOADED_CHUNKS, reason);
        }

        public static LegacyVerification unavailable(String reason) {
            return new LegacyVerification(Status.UNAVAILABLE, reason);
        }

        public boolean isVerified() {
            return status == Status.VERIFIED;
        }
    }

    /** The capabilities that bound. Empty when Townstead is absent. */
    Set<TownsteadCapability> capabilities();

    /** Townstead's declared mod version, or an empty string when it is not installed. */
    String detectedVersion();

    /**
     * Which MCA package root the installed Townstead was compiled against, when that could be
     * determined — the "modern"/"legacy" distinction, reported for diagnostics only. Empty when
     * Townstead is absent or the root could not be identified; never used to pick a code path.
     */
    Optional<String> variant();

    /** Discards data-derived views on reload/world changes; reflection bindings remain valid. */
    default void invalidateDataCaches() {
    }

    /**
     * Narrow, read-only legacy 0.7.x synthetic building verifier for cases where MCA's {@code blocks2}
     * could not decode compound coordinates or hit the 8-positions-per-block-id cap. Never loads chunks.
     */
    default LegacyVerification verifyLegacySyntheticBuilding(
            ServerLevel level, int villageId, Object mcaVillage, Object mcaBuilding,
            int buildingId, String rawType,
            Optional<net.minecraft.world.level.levelgen.structure.BoundingBox> mcaBounds,
            Optional<BlockPos> mcaCenter, OptionalInt mcaBlockCount, boolean hasPerBlockCap) {
        return LegacyVerification.notApplicable();
    }

    /**
     * Called once by {@link TownsteadCompat#init()} after this bridge has been chosen, for work that
     * must not run in a constructor -- the typed bridge subscribes to Townstead's events here. A
     * throw is caught by the caller, which then calls {@link #onUnbound()} and installs a disabled
     * bridge in this one's place, so an implementation must leave nothing registered on failure.
     */
    default void onBound() {
    }

    /** Releases whatever {@link #onBound()} registered. Idempotent; safe to call after a partial failure. */
    default void onUnbound() {
    }

    // ---------------------------------------------------------------- reads

    Optional<TownsteadVillagerView> villager(Entity entity);

    Optional<TownsteadCalendarView> calendar(MinecraftServer server);

    Optional<TownsteadBuildingView> buildingAt(ServerLevel level, BlockPos pos);

    Optional<TownsteadRootView> root(ResourceLocation id);

    Optional<TownsteadGeneView> gene(ResourceLocation id);

    /**
     * Spirit for one MCA village. Keyed by village id rather than by a resident entity (spec §3.4
     * says {@code spiritForHomeVillage(Entity)}) because MCA: Quests already resolves villages by id
     * through {@code McaCompat}, and situation scans need the spirit of a village whose residents may
     * all be unloaded.
     */
    Optional<TownsteadSpiritView> spiritForVillage(ServerLevel level, int villageId);

    /** The skills this villager has learned. Empty when unavailable — never {@code null}. */
    Set<ResourceLocation> learnedSkills(Entity villager);

    boolean hasSkill(Entity villager, ResourceLocation skillId);

    /**
     * True when Townstead recognises this spirit id. Used to validate bundled and datapack content
     * against the running Townstead rather than against a hardcoded list that could drift.
     */
    boolean isKnownSpirit(String spiritId);

    /**
     * The spirit points one completed building of {@code buildingType} adds to its village, by spirit id,
     * as the running Townstead's data defines them (1.7.0). Best-effort and empty when unknown; only used
     * to tell a player which buildings raise a spirit, never to decide progress.
     */
    default java.util.Map<String, Integer> spiritContributions(String buildingType) {
        return java.util.Map.of();
    }

    /**
     * What this profession's progression can actually reach (spec §5.1). Never null: a profession
     * Townstead has no track for answers with a
     * {@link TownsteadProfessionTrackView#progressive() non-progressive} view, which is the whole
     * point — Townstead's registry returns a zero/default spec rather than nothing, and 1.4.0 could
     * not tell that apart from a real track.
     *
     * <p>Callers must check {@link TownsteadCapability#READ_PROFESSION_SPEC} before treating a
     * non-progressive answer as proof: with the capability unbound this returns the same shape, and
     * "we cannot tell" must hide content rather than condemn a track that is really there.
     */
    TownsteadProfessionTrackView professionTrack(String professionId);

    /** True when Townstead's skill registry knows this id. False when the registry is unreadable. */
    boolean isKnownSkill(ResourceLocation skillId);

    /** Every registered skill id, for diagnostics and validation. Empty when unreadable. */
    Set<ResourceLocation> knownSkillIds();

    /**
     * The last state Townstead recorded for a villager, loaded or not, from its resident register.
     * Empty for a Townstead that keeps no register (0.7.x), for a villager it has never ticked, and
     * whenever the capability is unbound. The reading carries its own age and membership, and the
     * caller decides whether it is evidence enough -- see {@code TownsteadResidentEvidence}.
     */
    default Optional<TownsteadResidentRecordView> lastKnownResident(MinecraftServer server, java.util.UUID villager) {
        return Optional.empty();
    }

    // ------------------------------------------------- Townstead 0.8 api.v1 reads (1.8.2)
    //
    // Every one of these answers empty, or the permissive default, on a bridge that cannot read it -- the
    // reflective 0.7.x binding, the disabled and absent bridges -- so callers gate on the capability named
    // in each javadoc rather than reading meaning into an empty answer.

    /**
     * The world's Townstead settings ({@link TownsteadCapability#READ_SETTINGS}). Empty when this Townstead
     * has no settings API or its settings could not be read -- which callers must treat as "unknown", not as
     * "everything is off".
     */
    default Optional<TownsteadSettingsView> settings(MinecraftServer server) {
        return Optional.empty();
    }

    /**
     * Whether one of Townstead's blocks or items is usable in this world. Anything that is not Townstead's
     * reads as enabled, as does everything when settings are unreadable.
     */
    default boolean contentEnabled(ResourceLocation blockOrItem) {
        return true;
    }

    /** A career's definition by any of its ids ({@link TownsteadCapability#READ_CAREERS}). */
    default Optional<TownsteadProfessionDefView> professionDefinition(String careerId) {
        return Optional.empty();
    }

    /** Every registered career's canonical id ({@link TownsteadCapability#READ_CAREERS}). */
    default List<String> professionIds() {
        return List.of();
    }

    /**
     * One named career's own stored progress for a villager or player, whether or not it is the career they
     * practise now ({@link TownsteadCapability#READ_CAREERS}). Empty when the career has no track or the
     * entity keeps no career profile.
     */
    default Optional<TownsteadCareerProgressView> careerProgress(Entity entity, String careerId) {
        return Optional.empty();
    }

    /** A villager's or player's career profile ({@link TownsteadCapability#READ_CAREERS}). */
    default Optional<TownsteadCareerView> career(Entity entity) {
        return Optional.empty();
    }

    /**
     * Just the needs, with every need's structured level ({@link TownsteadCapability#READ_NEED_LEVELS}) --
     * cheaper than the full villager snapshot when nothing else is wanted.
     */
    default Optional<TownsteadNeedsView> needs(Entity entity) {
        return Optional.empty();
    }

    /**
     * Every building Townstead's own view of a village holds, with its completeness
     * ({@link TownsteadCapability#READ_BUILDING} on the typed path). Empty when the village could not be read,
     * which is never the same answer as an empty list.
     */
    default Optional<List<TownsteadVillageBuilding>> villageBuildings(MinecraftServer server, ResourceLocation dimension,
                                                                      int villageId) {
        return Optional.empty();
    }

    /** The worksites Townstead files under one village ({@link TownsteadCapability#READ_WORK}). */
    default List<TownsteadWorksiteView> worksites(MinecraftServer server, ResourceLocation dimension, int villageId) {
        return List.of();
    }

    /** One worksite by id, while it exists ({@link TownsteadCapability#READ_WORK}). */
    default Optional<TownsteadWorksiteView> worksite(MinecraftServer server, long worksiteId) {
        return Optional.empty();
    }

    /** A worksite's orders, top priority first ({@link TownsteadCapability#READ_WORK}). */
    default List<TownsteadOrderView> orders(MinecraftServer server, long worksiteId) {
        return List.of();
    }

    /**
     * Items of {@code id} -- an item id, or an item tag when {@code tag} -- counted across a village's
     * recognised storage ({@link TownsteadCapability#READ_STOCK}).
     *
     * <p>Empty when the count cannot be taken at all: no capability, or {@code level} is not the village's
     * dimension. A present zero is still weak evidence -- Townstead answers zero for an empty store, for
     * storage that is not loaded and for an error alike -- so callers must not read it as a census.
     */
    default OptionalInt stockCount(ServerLevel level, int villageId, ResourceLocation id, boolean tag) {
        return OptionalInt.empty();
    }

    /** The visit a villager is on, from setting out until it leaves ({@link TownsteadCapability#READ_HANGOUTS}). */
    default Optional<TownsteadHangoutVisitView> hangoutVisit(Entity villager) {
        return Optional.empty();
    }

    /** Every registered hangout venue id ({@link TownsteadCapability#READ_HANGOUTS}). */
    default List<ResourceLocation> hangoutVenueIds() {
        return List.of();
    }

    /**
     * Records one moment in Townstead's Chronicles ({@link TownsteadCapability#RECORD_CHRONICLES}). Best
     * effort: see {@link TownsteadChronicleOutcome} for why a {@code NO_STORY} answer is never retried.
     */
    default TownsteadChronicleOutcome recordChronicle(ServerLevel level, LivingEntity actor,
                                                      @javax.annotation.Nullable LivingEntity other, String triggerKey,
                                                      float magnitude, java.util.Map<String, String> params) {
        return TownsteadChronicleOutcome.UNAVAILABLE;
    }

    /** The faction holding one settlement, with its governance ({@link TownsteadCapability#READ_POLITICS}). */
    default Optional<TownsteadFactionView> settlementFaction(MinecraftServer server, ResourceLocation dimension,
                                                             int villageId) {
        return Optional.empty();
    }

    /**
     * Whether a person may use a capability for a faction, with Townstead's reason
     * ({@link TownsteadCapability#READ_POLITICS}). Empty when it cannot be asked.
     */
    default Optional<TownsteadAuthorityView> mayAct(MinecraftServer server, java.util.UUID person,
                                                    ResourceLocation faction, ResourceLocation capability) {
        return Optional.empty();
    }

    /**
     * The capabilities this bridge's binding path can offer at all. A bridge is {@link TownsteadStatus#FULL}
     * when it binds every one of these; the reflective 0.7.x binding offers only
     * {@link TownsteadCapability#LEGACY}, so its install is not "partial" for lacking 0.8's features.
     */
    default Set<TownsteadCapability> offeredCapabilities() {
        return TownsteadCapability.LEGACY;
    }

    // ------------------------------------------------------------ mutations

    TownsteadMutationResult changeNeeds(Entity villager, NeedMutation mutation);

    TownsteadMutationResult awardProfessionXp(Entity villager, String professionId, int requestedXp,
                                              boolean respectDailyCap);

    TownsteadMutationResult learnSkill(Entity villager, ResourceLocation skillId, boolean force);

    TownsteadMutationResult forgetSkill(Entity villager, ResourceLocation skillId);

    /**
     * Awards Townstead career experience to a <em>player</em> (1.8.2, {@link TownsteadCapability#READ_CAREERS}
     * and {@link TownsteadCapability#AWARD_PROFESSION_XP}). Townstead keeps the same career profile for
     * players as for villagers, so this is the one mutation MCA: Quests extends to players; needs, skills and
     * reactions stay villager-only.
     */
    default TownsteadMutationResult awardPlayerCareerXp(net.minecraft.server.level.ServerPlayer player, String careerId,
                                                        int requestedXp, boolean respectDailyCap) {
        return TownsteadMutationResult.failed(TownsteadMutationResult.Reason.CAPABILITY_MISSING);
    }

    /**
     * Play Townstead's reaction for a lifecycle transition. Called <em>after</em> the MCA: Quests
     * transaction has committed, so a failure here is cosmetic and never rolls anything back.
     */
    TownsteadMutationResult dispatchTransition(ServerLevel level, LivingEntity villager,
                                               ResourceLocation taskId, String phase);

    // ------------------------------------------------------------ convenience

    default boolean has(TownsteadCapability capability) {
        return capabilities().contains(capability);
    }

    /** True when Townstead is installed and at least its baseline facade bound. */
    default boolean isAvailable() {
        return status() == TownsteadStatus.FULL || status() == TownsteadStatus.PARTIAL;
    }

    /**
     * How this bridge reaches Townstead: {@code "reflective"} for the by-name binding used on
     * Townstead 0.7.x, {@code "api-v1"} for the typed adapter over Townstead's public API, or a
     * short reason when neither could be used. Diagnostics only; never used to pick a code path.
     */
    default String bindingPath() {
        return "reflective";
    }

    /**
     * Members that were expected but did not bind, named for a bug report. Empty when everything
     * bound and when Townstead is absent -- an absent mod is not a partial binding.
     */
    default java.util.List<String> unresolvedMembers() {
        return java.util.List.of();
    }

    final class Holder {
        private static volatile TownsteadBridge instance = NoopTownsteadBridge.INSTANCE;

        private Holder() {
        }

        public static TownsteadBridge get() {
            return instance;
        }

        /**
         * Set once from {@link TownsteadCompat#init()}. Public rather than package-private because
         * the caller could legitimately live in another package; last writer wins.
         */
        public static void set(TownsteadBridge bridge) {
            instance = bridge == null ? NoopTownsteadBridge.INSTANCE : bridge;
        }
    }
}
