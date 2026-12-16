package dev.otectus.mcaquests.compat.mobcompat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.CapabilityEvidence;
import dev.otectus.mcaquests.compat.CompatCapability;
import dev.otectus.mcaquests.compat.CompatProvider;
import dev.otectus.mcaquests.compat.CompatStatus;
import dev.otectus.mcaquests.compat.McaVillagerSnapshot;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Purely reflection- and tag-isolated integration for {@code mcamobcompat} ({@code MCA: Mob Compatibility}).
 * Resolves bridged species characters, sub-roles, actors/proxies, and faction metadata without static
 * bytecode dependencies on {@code dev.otectus.mcamobcompat} or optional creature mods.
 */
public final class MobCompatBridge implements CompatProvider {

    public static final String MOD_ID = "mcamobcompat";
    private static final String API_CLASS = "dev.otectus.mcamobcompat.api.MobCompatibilityAPI";
    private static final String EVENT_SURRENDERED = "dev.otectus.mcamobcompat.api.event.CharacterSurrenderedEvent";
    private static final String EVENT_REDEEMED = "dev.otectus.mcamobcompat.api.event.CharacterRedeemedEvent";
    private static final String EVENT_SURRENDER_BROKEN = "dev.otectus.mcamobcompat.api.event.CharacterSurrenderBrokenEvent";

    private static final List<String> SPECIES_MOD_IDS = List.of(
            "ribbits",
            "guardribbits",
            "kobolds",
            "dwarfs_tyranny",
            "goblins_tyranny",
            "seadwellers",
            "vinery",
            "irons_spellbooks",
            "guardvillagers",
            "recruits",
            "workers"
    );

    private static volatile boolean loaded;
    private static volatile boolean apiBound;
    @Nullable
    private static volatile Method characterInfoMethod;
    @Nullable
    private static volatile Method characterActorMethod;
    @Nullable
    private static volatile Method characterIdentityMethod;
    @Nullable
    private static volatile Method isCharacterActorMethod;
    @Nullable
    private static volatile Method isProxyMethod;
    @Nullable
    private static volatile Method isHostileCharacterMethod;
    @Nullable
    private static volatile Method maySocializeMethod;
    @Nullable
    private static volatile Method characterUuidMethod;
    @Nullable
    private static volatile Method isSurrenderEnabledMethod;
    @Nullable
    private static volatile Method surrenderStageMethod;
    @Nullable
    private static volatile Method isRedeemedMethod;
    @Nullable
    private static volatile Method redemptionInfoMethod;
    private static volatile boolean surrenderApiBound;
    private static volatile boolean eventsSubscribed;
    private static volatile boolean bindLogged;
    private static volatile boolean loggedSurrenderApi;
    private static volatile boolean loggedEventsSubscribed;
    @Nullable
    private static volatile Boolean testSurrenderIntegrationOverride;

    @Nullable
    private static volatile Function<Entity, Optional<ProxyCharacterInfo>> testInfoResolver;

    private static final Map<Class<?>, Optional<Method>> RIBBIT_DATA_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> KOBOLD_ENCHANTER_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> KOBOLD_ENGINEER_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> KOBOLD_WARRIOR_METHODS = new ConcurrentHashMap<>();

    public record ProxyCharacterInfo(
            @Nullable UUID characterUuid,
            @Nullable UUID actorUuid,
            @Nullable UUID identityUuid,
            String adapter,
            String actorType,
            String standing,
            String lifecycle,
            boolean lawEnforcement,
            boolean nativeTrading,
            boolean civilian,
            boolean questGiver,
            String subRole,
            MobCompatArchetype archetype,
            String surrenderStage,
            boolean redeemed,
            @Nullable UUID redeemedBy,
            long redeemedAt) {

        public ProxyCharacterInfo(
                @Nullable UUID characterUuid,
                @Nullable UUID actorUuid,
                @Nullable UUID identityUuid,
                String adapter,
                String actorType,
                String standing,
                String lifecycle,
                boolean lawEnforcement,
                boolean nativeTrading,
                boolean civilian,
                boolean questGiver,
                String subRole,
                MobCompatArchetype archetype) {
            this(characterUuid, actorUuid, identityUuid, adapter, actorType, standing, lifecycle,
                    lawEnforcement, nativeTrading, civilian, questGiver, subRole, archetype,
                    "none", false, null, 0L);
        }

        /** Backward-compatible 3-argument view used by callers/tests prior to 2.0.1. */
        public ProxyCharacterInfo(boolean questGiver, boolean civilian, String standing) {
            this(null, null, null, "", "",
                    standing == null ? "neutral" : standing,
                    "active", false, false, civilian, questGiver, "",
                    MobCompatArchetype.OTHER, "none", false, null, 0L);
        }

        /** True only when this character is currently an active outlaw (not redeemed/released). */
        public boolean isActiveOutlaw() {
            if (redeemed || isResidentReleased()) {
                return false;
            }
            return archetype.isOutlaw() || "hostile".equalsIgnoreCase(standing);
        }

        /** True when the underlying actor is calmly surrendered. */
        public boolean isSurrendered() {
            return "surrendered".equalsIgnoreCase(surrenderStage);
        }

        /** True when a surrendered actor is temporarily retaliating. */
        public boolean isRetaliating() {
            return "retaliating".equalsIgnoreCase(surrenderStage);
        }

        /** True in either surrendered or retaliating stage. */
        public boolean isSurrenderedOrRetaliating() {
            return isSurrendered() || isRetaliating();
        }

        /** True when this villager is a redeemed former hostile outlaw. */
        public boolean isFormerOutlaw() {
            return redeemed && archetype.isOutlaw();
        }

        /** True when this character has settled or been redeemed into normal resident villager life. */
        public boolean isResidentReleased() {
            return redeemed || ("resident".equalsIgnoreCase(standing) && "released".equalsIgnoreCase(lifecycle));
        }
    }

    public static synchronized void init() {
        loaded = ReflectiveEvents.isModLoaded(MOD_ID);
        if (!loaded) {
            apiBound = false;
            surrenderApiBound = false;
            bindLogged = false;
            characterInfoMethod = null;
            characterActorMethod = null;
            characterIdentityMethod = null;
            isCharacterActorMethod = null;
            isProxyMethod = null;
            isHostileCharacterMethod = null;
            maySocializeMethod = null;
            characterUuidMethod = null;
            isSurrenderEnabledMethod = null;
            surrenderStageMethod = null;
            isRedeemedMethod = null;
            redemptionInfoMethod = null;
            return;
        }
        Class<?> apiCls = ReflectiveEvents.classOrNull(API_CLASS);
        characterInfoMethod = ReflectiveEvents.methodOrNull(apiCls, "characterInfo", Entity.class);
        characterActorMethod = ReflectiveEvents.methodOrNull(apiCls, "characterActor", Entity.class);
        characterIdentityMethod = ReflectiveEvents.methodOrNull(apiCls, "characterIdentity", Entity.class);
        isCharacterActorMethod = ReflectiveEvents.methodOrNull(apiCls, "isCharacterActor", Entity.class);
        isProxyMethod = ReflectiveEvents.methodOrNull(apiCls, "isProxy", Entity.class);
        isHostileCharacterMethod = ReflectiveEvents.methodOrNull(apiCls, "isHostileCharacter", Entity.class);
        maySocializeMethod = ReflectiveEvents.methodOrNull(apiCls, "maySocialize", Entity.class, Player.class);
        characterUuidMethod = ReflectiveEvents.methodOrNull(apiCls, "characterUuid", Entity.class);
        isSurrenderEnabledMethod = ReflectiveEvents.methodOrNull(apiCls, "isSurrenderEnabled");
        surrenderStageMethod = ReflectiveEvents.methodOrNull(apiCls, "surrenderStage", Entity.class);
        isRedeemedMethod = ReflectiveEvents.methodOrNull(apiCls, "isRedeemed", Entity.class);
        redemptionInfoMethod = ReflectiveEvents.methodOrNull(apiCls, "redemptionInfo", Entity.class);
        apiBound = characterInfoMethod != null;
        surrenderApiBound = surrenderStageMethod != null && isRedeemedMethod != null;
        if (!eventsSubscribed) {
            boolean subSurrender = ReflectiveEvents.subscribeReflective(EVENT_SURRENDERED,
                    MobCompatSurrenderProgress::onReflectiveSurrendered);
            boolean subRedeem = ReflectiveEvents.subscribeReflective(EVENT_REDEEMED,
                    MobCompatSurrenderProgress::onReflectiveRedeemed);
            ReflectiveEvents.subscribeReflective(EVENT_SURRENDER_BROKEN,
                    MobCompatSurrenderProgress::onReflectiveSurrenderBroken);
            eventsSubscribed = subSurrender && subRedeem;
        }
        if (shouldLogBind(apiBound, surrenderApiBound, eventsSubscribed)) {
            McaQuests.LOGGER.info("[MCA: Quests] Bound MCA: Mob Compatibility API (surrender_api={}, events={}).",
                    surrenderApiBound, eventsSubscribed);
        }
    }

    static synchronized boolean shouldLogBind(boolean bound, boolean surrenderBound, boolean eventsBound) {
        if (!bound) {
            bindLogged = false;
            return false;
        }
        if (bindLogged && loggedSurrenderApi == surrenderBound && loggedEventsSubscribed == eventsBound) {
            return false;
        }
        bindLogged = true;
        loggedSurrenderApi = surrenderBound;
        loggedEventsSubscribed = eventsBound;
        return true;
    }

    static synchronized void resetBindLogForTest() {
        bindLogged = false;
        loggedSurrenderApi = false;
        loggedEventsSubscribed = false;
    }

    /** Test seam for unit tests simulating bridged MobCompat characters without Forge/MobCompat. */
    public static void setTestInfoResolver(@Nullable Function<Entity, Optional<ProxyCharacterInfo>> resolver) {
        testInfoResolver = resolver;
    }

    /** Test seam allowing unit tests to pin surrender-integration availability cleanly. */
    public static void setSurrenderIntegrationOverrideForTest(@Nullable Boolean enabled) {
        testSurrenderIntegrationOverride = enabled;
    }

    public static boolean isEnabled() {
        try {
            return McaQuestsConfig.COMMON.mobCompatEnabled.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static boolean speciesExclusiveOffersEnabled() {
        if (!isEnabled()) {
            return false;
        }
        try {
            return McaQuestsConfig.COMMON.mobCompatSpeciesExclusiveOffers.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static boolean illagerParleyEnabled() {
        if (!isEnabled()) {
            return false;
        }
        try {
            return McaQuestsConfig.COMMON.mobCompatEnableIllagerParley.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static boolean witchBargainEnabled() {
        if (!isEnabled()) {
            return false;
        }
        try {
            return McaQuestsConfig.COMMON.mobCompatEnableWitchBargain.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static int parleyDurationTicks() {
        try {
            return McaQuestsConfig.COMMON.mobCompatParleyDurationTicks.get();
        } catch (RuntimeException e) {
            return 6000;
        }
    }

    public static boolean isSurrenderIntegrationEnabled() {
        if (!isEnabled()) {
            return false;
        }
        try {
            return McaQuestsConfig.COMMON.mobCompatEnableSurrenderIntegration.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static boolean isSurrenderFeatureEnabled() {
        if (testSurrenderIntegrationOverride != null) {
            return testSurrenderIntegrationOverride;
        }
        if (!loaded) {
            return false;
        }
        if (isSurrenderEnabledMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, isSurrenderEnabledMethod));
        }
        return true;
    }

    public static boolean isSurrenderIntegrationAvailable() {
        if (testSurrenderIntegrationOverride != null) {
            return testSurrenderIntegrationOverride && isSurrenderIntegrationEnabled();
        }
        return loaded && isSurrenderIntegrationEnabled() && isSurrenderFeatureEnabled()
                && (surrenderApiBound || eventsSubscribed);
    }

    public static boolean nonLethalCountsForEliminationEnabled() {
        if (!isSurrenderIntegrationEnabled()) {
            return false;
        }
        try {
            return McaQuestsConfig.COMMON.mobCompatNonLethalCountsForElimination.get();
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static int redeemedVillagerReputationBonus() {
        if (!isSurrenderIntegrationEnabled()) {
            return 0;
        }
        try {
            return Math.max(0, McaQuestsConfig.COMMON.mobCompatRedeemedVillagerReputationBonus.get());
        } catch (RuntimeException e) {
            return 5;
        }
    }

    public static String surrenderStage(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return "none";
        }
        Function<Entity, Optional<ProxyCharacterInfo>> resolver = testInfoResolver;
        if (resolver != null) {
            Optional<ProxyCharacterInfo> resolved = resolver.apply(entity);
            if (resolved.isPresent()) {
                return safeLower(resolved.get().surrenderStage()).isEmpty()
                        ? "none"
                        : safeLower(resolved.get().surrenderStage());
            }
        }
        if (loaded && surrenderStageMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, surrenderStageMethod, entity);
            if (raw != null) {
                String stage = safeLower(raw.toString());
                if (!stage.isEmpty()) {
                    return stage;
                }
            }
        }
        var root = entity.getPersistentData();
        if (root.contains("mcamobcompat:surrender", 10)) {
            byte code = root.getCompound("mcamobcompat:surrender").getByte("State");
            if (code == 1) {
                return "surrendered";
            }
            if (code == 2) {
                return "retaliating";
            }
        }
        return "none";
    }

    public static boolean isSurrenderedOrRetaliating(@Nullable Entity entity) {
        String stage = surrenderStage(entity);
        return "surrendered".equals(stage) || "retaliating".equals(stage);
    }

    public static boolean isRedeemed(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        Function<Entity, Optional<ProxyCharacterInfo>> resolver = testInfoResolver;
        if (resolver != null) {
            return resolver.apply(entity).map(ProxyCharacterInfo::redeemed).orElse(false);
        }
        if (entity.getPersistentData().hasUUID("mcamobcompat:redeemed")) {
            return true;
        }
        if (loaded && isRedeemedMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, isRedeemedMethod, entity));
        }
        return false;
    }

    public static boolean isProxyEntity(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        if (entity.getTags().contains("mcamobcompat_proxy")
                || entity.getPersistentData().getBoolean("mcamobcompat:proxy")) {
            return true;
        }
        if (loaded && isProxyMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, isProxyMethod, entity));
        }
        return false;
    }

    public static boolean isHostileProxy(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        if (entity.getTags().contains("mcamobcompat_hostile")) {
            return true;
        }
        if (loaded && isHostileCharacterMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, isHostileCharacterMethod, entity));
        }
        return false;
    }

    public static boolean isCharacterActor(@Nullable Entity entity) {
        if (entity == null || !loaded || !isEnabled()) {
            return false;
        }
        if (isCharacterActorMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, isCharacterActorMethod, entity));
        }
        return false;
    }

    public static Optional<Mob> resolveActor(@Nullable Entity identityOrActor) {
        if (identityOrActor == null || !loaded || !isEnabled()) {
            return Optional.empty();
        }
        if (isCharacterActor(identityOrActor) && identityOrActor instanceof Mob mob) {
            return Optional.of(mob);
        }
        if (characterActorMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, characterActorMethod, identityOrActor);
            if (raw instanceof Optional<?> opt) {
                raw = opt.orElse(null);
            }
            if (raw instanceof Mob mob) {
                return Optional.of(mob);
            }
        }
        return Optional.empty();
    }

    public static Optional<Mob> resolveIdentity(@Nullable Entity actorOrIdentity) {
        if (actorOrIdentity == null || !loaded || !isEnabled()) {
            return Optional.empty();
        }
        if (isProxyEntity(actorOrIdentity) && actorOrIdentity instanceof Mob mob) {
            return Optional.of(mob);
        }
        if (characterIdentityMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, characterIdentityMethod, actorOrIdentity);
            if (raw instanceof Optional<?> opt) {
                raw = opt.orElse(null);
            }
            if (raw instanceof Mob mob) {
                return Optional.of(mob);
            }
        }
        return Optional.empty();
    }

    public static boolean maySocialize(@Nullable Entity entity, @Nullable Player player) {
        if (entity == null || player == null || !loaded || !isEnabled()) {
            return false;
        }
        if (maySocializeMethod != null) {
            return Boolean.TRUE.equals(ReflectiveEvents.invoke(null, maySocializeMethod, entity, player));
        }
        return !isOutlaw(entity);
    }

    /**
     * Resolves an MCA villager's persistent UUID across enlistments, releases, traveling traders,
     * and Carry On / proxy wrappers without allocating unstable temporary IDs (§12 Mob Compat).
     */
    @Nullable
    public static UUID resolvePersistentVillagerUuid(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        if (loaded && isEnabled() && characterUuidMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, characterUuidMethod, entity);
            if (raw instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID id) {
                return id;
            }
            if (raw instanceof UUID id) {
                return id;
            }
        }
        var tag = entity.getPersistentData();
        for (String key : List.of("mcamobcompat:original_uuid", "MCAOriginalUUID", "MCAUuid", "mca_uuid")) {
            if (tag.hasUUID(key)) {
                return tag.getUUID(key);
            }
            if (tag.contains(key)) {
                try {
                    return UUID.fromString(tag.getString(key));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return entity.getUUID();
    }

    @SuppressWarnings("unchecked")
    public static Optional<ProxyCharacterInfo> characterInfo(@Nullable McaVillagerSnapshot snapshot,
                                                               @Nullable Entity entity) {
        if (snapshot == null) {
            return characterInfo(entity);
        }
        return (Optional<ProxyCharacterInfo>) snapshot.getOrComputeCompatCache(() -> characterInfo(entity));
    }

    public static Optional<ProxyCharacterInfo> characterInfo(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return Optional.empty();
        }
        Function<Entity, Optional<ProxyCharacterInfo>> resolver = testInfoResolver;
        if (resolver != null) {
            return resolver.apply(entity);
        }
        if (!loaded) {
            return Optional.empty();
        }
        if (characterInfoMethod != null) {
            Object raw = ReflectiveEvents.invoke(null, characterInfoMethod, entity);
            if (raw instanceof Optional<?> opt) {
                raw = opt.orElse(null);
            }
            if (raw != null) {
                UUID characterUuid = ReflectiveEvents.uuidProp(raw, "character");
                UUID actorUuid = ReflectiveEvents.uuidProp(raw, "actor");
                UUID identityUuid = ReflectiveEvents.uuidProp(raw, "identity");
                String adapter = safeLower(ReflectiveEvents.stringProp(raw, "adapter"));
                String actorType = safeLower(ReflectiveEvents.stringProp(raw, "actorType"));
                String standing = safeLower(ReflectiveEvents.stringProp(raw, "standing"));
                if (standing.isEmpty()) {
                    standing = "neutral";
                }
                String lifecycle = safeLower(ReflectiveEvents.stringProp(raw, "lifecycle"));
                if (lifecycle.isEmpty()) {
                    lifecycle = "active";
                }
                boolean lawEnforcement = ReflectiveEvents.boolProp(raw, "lawEnforcement", false);
                boolean nativeTrading = ReflectiveEvents.boolProp(raw, "nativeTrading", false);
                boolean civilian = ReflectiveEvents.boolProp(raw, "civilian", true);
                boolean questGiver = ReflectiveEvents.boolProp(raw, "questGiver", false);

                String stage = surrenderStage(entity);
                boolean redeemed = isRedeemed(entity)
                        || ("resident".equals(standing) && "released".equals(lifecycle)
                        && entity.getPersistentData().hasUUID("mcamobcompat:redeemed"));
                UUID redeemedBy = null;
                long redeemedAt = 0L;
                if (redeemed && redemptionInfoMethod != null) {
                    Object riRaw = ReflectiveEvents.invoke(null, redemptionInfoMethod, entity);
                    if (riRaw instanceof Optional<?> opt) {
                        riRaw = opt.orElse(null);
                    }
                    if (riRaw != null) {
                        redeemedBy = ReflectiveEvents.uuidProp(riRaw, "redeemedBy");
                        Object atObj = ReflectiveEvents.callNoArg(riRaw, "redeemedAt");
                        if (atObj instanceof Number n) {
                            redeemedAt = n.longValue();
                        }
                        if (adapter.isEmpty()) {
                            adapter = safeLower(ReflectiveEvents.stringProp(riRaw, "formerAdapter"));
                        }
                        if (actorType.isEmpty()) {
                            actorType = safeLower(ReflectiveEvents.stringProp(riRaw, "formerActorType"));
                        }
                    }
                }

                MobCompatArchetype archetype = MobCompatArchetype.classify(adapter, actorType, standing);
                Mob actor = resolveActor(entity).orElse(null);
                String detectedSubRole = detectRuntimeSubRole(actor, archetype, actorType);
                String subRole = MobCompatArchetype.inferSubRole(archetype, actorType, detectedSubRole);

                return Optional.of(new ProxyCharacterInfo(
                        characterUuid, actorUuid, identityUuid,
                        adapter, actorType, standing, lifecycle,
                        lawEnforcement, nativeTrading, civilian, questGiver,
                        subRole, archetype, stage, redeemed, redeemedBy, redeemedAt));
            }
        }
        if (isProxyEntity(entity)) {
            boolean hostile = isHostileProxy(entity);
            String stage = surrenderStage(entity);
            return Optional.of(new ProxyCharacterInfo(
                    null, null, entity.getUUID(),
                    "", "", hostile ? "hostile" : "friendly", "active",
                    false, false, !hostile, true, "other", MobCompatArchetype.OTHER,
                    stage, false, null, 0L));
        }
        return Optional.empty();
    }

    public static Optional<MobCompatArchetype> archetypeOf(@Nullable Entity entity) {
        return characterInfo(entity).map(ProxyCharacterInfo::archetype);
    }

    public static boolean isOutlaw(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        Optional<ProxyCharacterInfo> info = characterInfo(entity);
        if (info.isPresent()) {
            return info.get().isActiveOutlaw();
        }
        return isHostileProxy(entity);
    }

    public static boolean isSpeciesExclusive(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        Optional<ProxyCharacterInfo> info = characterInfo(entity);
        if (info.isEmpty()) {
            return false;
        }
        ProxyCharacterInfo ci = info.get();
        if (ci.isResidentReleased()) {
            return false;
        }
        MobCompatArchetype archetype = ci.archetype();
        return ci.isActiveOutlaw() || (archetype.isSpeciesExclusive() && speciesExclusiveOffersEnabled());
    }

    public static boolean isCrimeExempt(@Nullable Entity entity) {
        if (entity == null || !isEnabled()) {
            return false;
        }
        return characterInfo(entity)
                .map(info -> info.isActiveOutlaw() || (!info.isResidentReleased() && info.archetype().isCrimeExempt()))
                .orElse(false);
    }

    public static Optional<Component> displayRole(@Nullable Entity entity) {
        return characterInfo(entity).map(info -> info.redeemed()
                ? Component.translatable(info.archetype().redeemedRoleKey())
                : Component.translatable(info.archetype().roleKey(info.subRole())));
    }

    public static Optional<Component> badge(@Nullable Entity entity) {
        Optional<ProxyCharacterInfo> info = characterInfo(entity);
        if (info.isPresent()) {
            if (info.get().redeemed()) {
                return Optional.of(Component.translatable("mcaquests.gui.cinematic.badge.mobcompat.redeemed"));
            }
            return Optional.of(Component.translatable(info.get().archetype().badgeKey()));
        }
        if (isProxyEntity(entity)) {
            return Optional.of(Component.translatable("mcaquests.gui.cinematic.badge.guest"));
        }
        return Optional.empty();
    }

    public static Optional<String> crestKind(@Nullable Entity entity) {
        Optional<ProxyCharacterInfo> info = characterInfo(entity);
        if (info.isPresent()) {
            if (info.get().redeemed()) {
                return Optional.of("mobcompat");
            }
            return Optional.of(info.get().archetype().crestKind());
        }
        if (isProxyEntity(entity)) {
            return Optional.of("mobcompat");
        }
        return Optional.empty();
    }

    @Nullable
    private static String detectRuntimeSubRole(@Nullable Mob actor,
                                               MobCompatArchetype archetype,
                                               String actorType) {
        if (actor == null) {
            return null;
        }
        try {
            if (archetype == MobCompatArchetype.PILLAGER
                    && actor instanceof PatrollingMonster patrolling
                    && patrolling.isPatrolLeader()) {
                return "captain";
            }
            if (archetype == MobCompatArchetype.RIBBIT) {
                Method getData = RIBBIT_DATA_METHODS.computeIfAbsent(actor.getClass(),
                        cls -> Optional.ofNullable(ReflectiveEvents.methodOrNull(cls, "getRibbitData")))
                        .orElse(null);
                Object data = getData != null ? ReflectiveEvents.invoke(actor, getData) : null;
                Object prof = data != null ? ReflectiveEvents.callNoArg(data, "getProfession") : null;
                String id = prof != null ? ReflectiveEvents.stringProp(prof, "getId") : null;
                if (id != null && !id.isBlank()) {
                    return id;
                }
            }
            if (archetype == MobCompatArchetype.KOBOLD
                    && ("kobolds:kobold".equals(actorType) || actorType.isEmpty())) {
                if (callBoolCached(actor, KOBOLD_ENCHANTER_METHODS, "isEnchanter")) {
                    return "enchanter";
                }
                if (callBoolCached(actor, KOBOLD_ENGINEER_METHODS, "isEngineer")) {
                    return "engineer";
                }
                if (callBoolCached(actor, KOBOLD_WARRIOR_METHODS, "isWarrior")) {
                    return "warrior";
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean callBoolCached(Object actor,
                                          Map<Class<?>, Optional<Method>> cache,
                                          String methodName) {
        Method m = cache.computeIfAbsent(actor.getClass(),
                cls -> Optional.ofNullable(ReflectiveEvents.methodOrNull(cls, methodName)))
                .orElse(null);
        return m != null && Boolean.TRUE.equals(ReflectiveEvents.invoke(actor, m));
    }

    private static String safeLower(@Nullable String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public String id() {
        return MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("mcaquests.compat.mcamobcompat.name");
    }

    @Override
    public Set<String> namespaces() {
        return Set.of(MOD_ID);
    }

    @Override
    public CompatStatus status() {
        boolean present = loaded || ReflectiveEvents.isModLoaded(MOD_ID);
        if (!present) {
            return CompatStatus.ABSENT;
        }
        if (!isEnabled()) {
            return CompatStatus.DISABLED;
        }
        return apiBound ? CompatStatus.FULL : CompatStatus.PARTIAL;
    }

    @Override
    public List<CompatCapability> capabilities() {
        boolean present = loaded || ReflectiveEvents.isModLoaded(MOD_ID);
        boolean active = present && isEnabled();
        List<CompatCapability> caps = new ArrayList<>();
        caps.add(new CompatCapability("proxy_tags", active, CapabilityEvidence.ADAPTER_CONFIRMED,
                "proxy entity tags"));
        caps.add(new CompatCapability("character_api", active && apiBound, CapabilityEvidence.ADAPTER_CONFIRMED,
                "MobCompatibilityAPI.characterInfo"));
        caps.add(new CompatCapability("actor_api", active && characterActorMethod != null && characterIdentityMethod != null,
                CapabilityEvidence.ADAPTER_CONFIRMED, "MobCompatibilityAPI.characterActor/characterIdentity"));
        caps.add(new CompatCapability("vanilla_outlaws", active && apiBound, CapabilityEvidence.ADAPTER_CONFIRMED,
                "Pillager, Illager Parley, and Witch's Bargain integration"));
        caps.add(new CompatCapability("surrender_api",
                active && isSurrenderIntegrationAvailable() && surrenderApiBound,
                CapabilityEvidence.ADAPTER_CONFIRMED,
                "MobCompatibilityAPI surrenderStage/isRedeemed/redemptionInfo"));
        caps.add(new CompatCapability("surrender_events",
                active && isSurrenderIntegrationAvailable() && eventsSubscribed,
                CapabilityEvidence.ADAPTER_CONFIRMED,
                "CharacterSurrenderedEvent & CharacterRedeemedEvent listeners"));
        for (String speciesMod : SPECIES_MOD_IDS) {
            boolean speciesLoaded = active && ReflectiveEvents.isModLoaded(speciesMod);
            caps.add(new CompatCapability("species." + speciesMod, speciesLoaded,
                    CapabilityEvidence.FLAVOR_DECLARED, speciesMod));
        }
        return List.copyOf(caps);
    }

    @Override
    public List<Component> diagnostics() {
        boolean present = loaded || ReflectiveEvents.isModLoaded(MOD_ID);
        if (!present) {
            return List.of();
        }
        int detectedSpecies = 0;
        for (String mod : SPECIES_MOD_IDS) {
            if (ReflectiveEvents.isModLoaded(mod)) {
                detectedSpecies++;
            }
        }
        return List.of(
                Component.translatable("mcaquests.command.compat.mobcompat.diag.summary",
                        Component.translatable(isEnabled()
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent"),
                        Component.translatable(apiBound
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent")),
                Component.translatable("mcaquests.command.compat.mobcompat.diag.switches",
                        Component.translatable(illagerParleyEnabled()
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent"),
                        Component.translatable(witchBargainEnabled()
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent"),
                        Component.translatable(speciesExclusiveOffersEnabled()
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent")),
                Component.translatable("mcaquests.command.compat.mobcompat.diag.surrender",
                        Component.translatable(isSurrenderIntegrationAvailable()
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent"),
                        Component.translatable(surrenderApiBound && eventsSubscribed
                                ? "mcaquests.command.compat.status.present"
                                : "mcaquests.command.compat.status.absent")),
                Component.translatable("mcaquests.command.compat.mobcompat.diag.species",
                        detectedSpecies, SPECIES_MOD_IDS.size()));
    }

    @Override
    public void reprobe(@Nullable RegistryAccess access) {
        init();
    }
}
