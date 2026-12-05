package dev.otectus.mcaquests.compat;

import com.google.gson.JsonObject;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.kingdom.CivicBuildingSpec;
import dev.otectus.mcaquests.quest.kingdom.KingdomGateSpec;
import dev.otectus.mcaquests.state.CivicBuildingBinding;
import dev.otectus.mcaquests.state.KingdomBindingSnapshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reflection-only access to MCA: Kingdoms' stable gating, factions, and Townstead facades.
 *
 * <p>Every class and method is looked up once and kept, including the answer "not there": a gate is
 * asked on every offer pass, and a failed {@code Class.forName} on an installation without Kingdoms costs
 * an exception each time. Kingdoms' classes cannot change while the game runs, so nothing expires.
 *
 * <p>MCA: Kingdoms was called Ultima Kingdoms until its 0.1.1 rename, which changed its loader id, its API
 * package and the names of three facades. Both generations are recognised for one release (the pack
 * may still ship the old jar); the current one wins when, improbably, both are installed. Every name is
 * resolved against the installed generation, so the two are never mixed.
 */
public final class KingdomIntegration {
    /** The loader id MCA: Kingdoms registers under. */
    public static final String MOD_ID = "mcakingdoms";
    /** The loader id the same mod used as Ultima Kingdoms, before 0.1.1. Accepted for one release. */
    public static final String LEGACY_MOD_ID = "ultima_kingdoms";

    /** Capabilities content can require, by the facade that answers them (see {@link #has}). */
    public static final String GATING = "gating";
    public static final String FACTIONS = "factions";
    public static final String CIVIC_BUILDINGS = "civic_buildings";
    public static final String INSTITUTIONS = "institutions";

    // API classes, relative to the installed generation's package; "%s" is its facade prefix.
    private static final String GATE_API = "gating.KingdomGateApi";
    private static final String KINGDOM_CONTEXT = "gating.KingdomContext";
    private static final String FACTIONS_API = "factions.%sFactionsApi";
    private static final String FACTIONS_SERVICE = "factions.%sFactionsService";
    private static final String STANDING_SCOPE = "factions.StandingScope";
    private static final String COMMUNITY_REF = "McaCommunityRef";
    private static final String STANDING_REQUEST = "factions.FactionStandingRequest";
    private static final String CHANGE_CAUSE = "factions.FactionChangeCause";
    private static final String TOWNSTEAD_API = "townstead.%sTownsteadApi";
    private static final String TOWNSTEAD_SERVICE = "townstead.TownsteadService";
    private static final String BUILDING_VIEW = "townstead.TownsteadBuildingView";
    private static final String BOUND_BUILDING = "townstead.BoundCivicBuilding";
    private static final String RECOVERY_POLICY = "townstead.BuildingRecoveryPolicy";
    private static final String KINGDOMS_API = "dev.otectus.mcakingdoms.api.McaKingdomsApi";
    private static final String KINGDOMS_SERVICE = "dev.otectus.mcakingdoms.api.KingdomsService";
    /** {@code KingdomsService#resolveSettlementId}, or empty on a Kingdoms without it; looked up once. */
    private static volatile Optional<Method> resolveSettlement;
    private static final AtomicBoolean FAILURE_REPORTED = new AtomicBoolean();
    private static final Map<String, Optional<Class<?>>> CLASSES = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();

    /** One generation of the mod: its loader id, its API package, and the prefix of three facade names. */
    private enum Generation {
        CURRENT(MOD_ID, "dev.otectus.mcakingdoms.api", "Kingdoms"),
        LEGACY(LEGACY_MOD_ID, "com.ultimakingdoms.api", "Ultima");

        private final String modId;
        private final String apiPackage;
        private final String facadePrefix;

        Generation(String modId, String apiPackage, String facadePrefix) {
            this.modId = modId;
            this.apiPackage = apiPackage;
            this.facadePrefix = facadePrefix;
        }

        private String className(String relative) {
            return apiPackage + '.' + relative.replace("%s", facadePrefix);
        }
    }

    private KingdomIntegration() {
    }

    /** The installed generation, if any: the current one first. */
    private static Optional<Generation> installed() {
        net.minecraftforge.fml.ModList mods = net.minecraftforge.fml.ModList.get();
        if (mods == null) return Optional.empty();
        if (mods.isLoaded(MOD_ID)) return Optional.of(Generation.CURRENT);
        if (mods.isLoaded(LEGACY_MOD_ID)) return Optional.of(Generation.LEGACY);
        return Optional.empty();
    }

    /** Names resolve against the installed generation, and against the current one when none is. */
    private static Generation generation() {
        return installed().orElse(Generation.CURRENT);
    }

    /** The fully qualified name of one API class of the installed generation, e.g. {@code civic.InstitutionalCommissionApi}. */
    public static String apiClass(String relative) {
        return generation().className(relative);
    }

    /** Every API class this bridge reads, as one generation names it. A test seam for the two name tables. */
    static java.util.List<String> apiClassNames(boolean legacy) {
        Generation generation = legacy ? Generation.LEGACY : Generation.CURRENT;
        return java.util.stream.Stream.of(GATE_API, KINGDOM_CONTEXT, FACTIONS_API, FACTIONS_SERVICE, STANDING_SCOPE,
                        COMMUNITY_REF, STANDING_REQUEST, CHANGE_CAUSE, TOWNSTEAD_API, TOWNSTEAD_SERVICE, BUILDING_VIEW,
                        BOUND_BUILDING, RECOVERY_POLICY, "civic.InstitutionalCommissionApi")
                .map(generation::className).toList();
    }

    /** The loader id Kingdoms is installed under, or {@link #MOD_ID} when it is not installed. */
    public static String namespace() {
        return generation().modId;
    }

    /** The old Ultima Kingdoms jar is the one installed. */
    public static boolean legacyInstalled() {
        return installed().filter(found -> found == Generation.LEGACY).isPresent();
    }

    /** Whether {@code modId} is either loader id this mod has had. */
    public static boolean isKingdomsModId(String modId) {
        return MOD_ID.equals(modId) || LEGACY_MOD_ID.equals(modId);
    }

    /** Kingdoms is installed and its gating facade is present. */
    public static boolean available() {
        return installed().isPresent() && present(GATE_API);
    }

    /**
     * Whether one facade of an installed Kingdoms is present. Used by the loaders to decide whether
     * kingdom content can be played here at all; whether a particular player passes a gate is the offer
     * pipeline's question.
     */
    public static boolean has(String capability) {
        if (!available()) return false;
        return switch (capability) {
            case GATING -> true;
            case FACTIONS -> present(FACTIONS_API) && present(FACTIONS_SERVICE);
            case CIVIC_BUILDINGS -> present(TOWNSTEAD_API) && present(TOWNSTEAD_SERVICE);
            case INSTITUTIONS -> dev.otectus.mcaquests.quest.InstitutionalCommissionBridge.serviceAvailable();
            default -> false;
        };
    }

    private static boolean present(String relative) {
        return CLASSES.computeIfAbsent(apiClass(relative), KingdomIntegration::find).isPresent();
    }

    private static Optional<Class<?>> find(String name) {
        try {
            return Optional.of(Class.forName(name, false, KingdomIntegration.class.getClassLoader()));
        } catch (Throwable absent) {
            return Optional.empty();
        }
    }

    public static boolean allows(KingdomGateSpec spec, ServerPlayer player, Entity giver) {
        try {
            Class<?> api = api(GATE_API);
            if (spec.namedGate().isPresent()) {
                return (boolean) method(api, "testNamed", ServerPlayer.class, Entity.class,
                                ResourceLocation.class, Optional.class)
                        .invoke(null, player, giver, spec.namedGate().get(), spec.explicitSettlementId());
            }
            return (boolean) method(api, "testJson", ServerPlayer.class, Entity.class, String.class, Optional.class)
                    .invoke(null, player, giver, spec.predicateJson().toString(), spec.explicitSettlementId());
        } catch (ClassNotFoundException unavailable) {
            return spec.allowsWhenUnavailable();
        } catch (Throwable failure) {
            report(failure);
            return false;
        }
    }

    public static Optional<KingdomBindingSnapshot> capture(String subject, Optional<UUID> settlement,
                                                            ServerPlayer player, Entity giver) {
        try {
            Object context = method(api(GATE_API), "resolveSnapshot", ServerPlayer.class, Entity.class,
                            String.class, Optional.class)
                    .invoke(null, player, giver, subject, settlement);
            if (!(context instanceof Optional<?> optional) || optional.isEmpty()) return Optional.empty();
            Object value = optional.get();
            UUID settlementId = (UUID) accessor(value, "settlementId");
            Optional<ResourceLocation> localDimension = Optional.empty();
            OptionalInt localVillage = OptionalInt.empty();
            try {
                Object community = method(api(GATE_API), "resolveMcaCommunity", ServerPlayer.class, UUID.class)
                        .invoke(null, player, settlementId);
                if (community instanceof Optional<?> local && local.isPresent()) {
                    localDimension = Optional.of((ResourceLocation) accessor(local.get(), "dimension"));
                    localVillage = OptionalInt.of((int) accessor(local.get(), "villageId"));
                }
            } catch (NoSuchMethodException ignored) {
                // Older Kingdoms API: political binding remains usable; local standing is unavailable.
            }
            return Optional.of(new KingdomBindingSnapshot(
                    settlementId,
                    (ResourceLocation) accessor(value, "kingdomId"),
                    (long) accessor(value, "settlementRevision"),
                    (ResourceLocation) accessor(value, "dimension"), localDimension, localVillage));
        } catch (Throwable failure) {
            if (!(unwrap(failure) instanceof ClassNotFoundException)) report(failure);
            return Optional.empty();
        }
    }

    /**
     * The settlement {@code settlementId} denotes now: Kingdoms retires a merged settlement's id into the one it was
     * merged into. Returns the id unchanged when Kingdoms is absent, too old to say, or not running.
     */
    public static UUID resolveSettlementId(@Nullable MinecraftServer server, UUID settlementId) {
        if (server == null || installed().filter(found -> found == Generation.CURRENT).isEmpty()) return settlementId;
        try {
            Optional<Method> resolve = resolveSettlement;
            if (resolve == null) {
                Optional<Method> found;
                try {
                    found = Optional.of(load(KINGDOMS_SERVICE).getMethod("resolveSettlementId", UUID.class));
                } catch (NoSuchMethodException | ClassNotFoundException older) {
                    found = Optional.empty();
                }
                resolveSettlement = resolve = found;
            }
            if (resolve.isEmpty()) return settlementId;
            Object service = method(load(KINGDOMS_API), "get", MinecraftServer.class).invoke(null, server);
            return resolve.get().invoke(service, settlementId) instanceof UUID current ? current : settlementId;
        } catch (Throwable failure) {
            // Kingdoms not attached yet (server starting or stopping) answers with an exception: nothing to resolve.
            if (!(unwrap(failure) instanceof IllegalStateException)) report(failure);
            return settlementId;
        }
    }

    public static boolean allowsBound(KingdomGateSpec spec, KingdomBindingSnapshot snapshot,
                                      ServerPlayer player) {
        try {
            Class<?> contextType = api(KINGDOM_CONTEXT);
            Object context = contextType.getConstructor(UUID.class, ResourceLocation.class,
                    ResourceLocation.class, long.class).newInstance(snapshot.settlementId(), snapshot.kingdomId(),
                    snapshot.dimension(), snapshot.settlementRevision());
            Class<?> api = api(GATE_API);
            if (spec.namedGate().isPresent()) {
                return (boolean) method(api, "testNamedAgainst", ServerPlayer.class, ResourceLocation.class,
                                contextType)
                        .invoke(null, player, spec.namedGate().get(), context);
            }
            return (boolean) method(api, "testJsonAgainst", String.class, contextType)
                    .invoke(null, spec.predicateJson().toString(), context);
        } catch (Throwable failure) {
            report(failure);
            return false;
        }
    }

    public static boolean standingAllows(KingdomGateSpec.StandingGate gate, KingdomBindingSnapshot context,
                                         ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) return false;
        try {
            Object service = method(api(FACTIONS_API), "get", MinecraftServer.class).invoke(null, server);
            ResourceLocation kingdom = gate.kingdom().orElse(context.kingdomId());
            OptionalInt local = OptionalInt.empty();
            if (gate.scope() != KingdomGateSpec.StandingScope.FACTION
                    && context.localDimension().isPresent() && context.localVillageId().isPresent()) {
                Object community = api(COMMUNITY_REF).getConstructor(ResourceLocation.class, int.class)
                        .newInstance(context.localDimension().get(), context.localVillageId().getAsInt());
                Object value = invokePublic(service, apiClass(FACTIONS_SERVICE), "getLocalStanding",
                        new Class<?>[]{UUID.class, api(COMMUNITY_REF)}, player.getUUID(), community);
                if (value instanceof OptionalInt score) local = score;
            }
            Class<?> scopeType = api(STANDING_SCOPE);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object scope = Enum.valueOf((Class<? extends Enum>) scopeType.asSubclass(Enum.class), gate.scope().name());
            return (boolean) invokePublic(service, apiClass(FACTIONS_SERVICE), "matches",
                    new Class<?>[]{scopeType, UUID.class, ResourceLocation.class, OptionalInt.class,
                            int.class, int.class}, scope, player.getUUID(), kingdom, local,
                    gate.minimum(), gate.maximum());
        } catch (Throwable failure) {
            report(failure);
            return false;
        }
    }

    public static Optional<CivicBuildingBinding> bindBuilding(CivicBuildingSpec spec, ServerPlayer player,
                                                               Entity giver) {
        MinecraftServer server = player.getServer();
        Entity target = spec.target() == CivicBuildingSpec.Target.PLAYER ? player : giver;
        if (server == null || !(target.level() instanceof ServerLevel level)) return Optional.empty();
        try {
            Object service = method(api(TOWNSTEAD_API), "get", MinecraftServer.class).invoke(null, server);
            Object found = invokePublic(service, apiClass(TOWNSTEAD_SERVICE), "buildingAt",
                    new Class<?>[]{ServerLevel.class, net.minecraft.core.BlockPos.class},
                    level, target.blockPosition());
            if (!(found instanceof Optional<?> optional) || optional.isEmpty()) return Optional.empty();
            Object bound = invokePublic(service, apiClass(TOWNSTEAD_SERVICE), "bind",
                    new Class<?>[]{api(BUILDING_VIEW)}, optional.get());
            return Optional.of(readBuilding(bound));
        } catch (Throwable failure) {
            report(failure);
            return Optional.empty();
        }
    }

    public enum RecoveryStatus { FOUND, WAITING, REBOUND, FAILED, UNAVAILABLE }
    public record Recovery(RecoveryStatus status, Optional<CivicBuildingBinding> binding, String reason) { }

    public static Recovery recoverBuilding(CivicBuildingBinding binding, CivicBuildingSpec spec,
                                            ServerPlayer player) {
        MinecraftServer server = player.getServer();
        ServerLevel level = server == null ? null : server.getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, binding.dimension()));
        if (server == null || level == null) return new Recovery(RecoveryStatus.WAITING, Optional.of(binding), "dimension unavailable");
        try {
            Object service = method(api(TOWNSTEAD_API), "get", MinecraftServer.class).invoke(null, server);
            Class<?> boundType = api(BOUND_BUILDING);
            Object bound = boundType.getConstructor(UUID.class, UUID.class, ResourceLocation.class, int.class,
                            int.class, String.class, String.class)
                    .newInstance(binding.bindingId(), binding.settlementId(), binding.dimension(), binding.villageId(),
                            binding.buildingId(), binding.family(), binding.typeAtBinding());
            Class<?> policyType = api(RECOVERY_POLICY);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object policy = Enum.valueOf((Class<? extends Enum>) policyType.asSubclass(Enum.class), spec.recovery().name());
            Object result = invokePublic(service, apiClass(TOWNSTEAD_SERVICE), "recover",
                    new Class<?>[]{ServerLevel.class, boundType, policyType}, level, bound, policy);
            RecoveryStatus status = RecoveryStatus.valueOf(accessor(result, "status").toString());
            Object recovered = accessor(result, "binding");
            Optional<CivicBuildingBinding> updated = recovered instanceof Optional<?> optional && optional.isPresent()
                    ? Optional.of(readBuilding(optional.get())) : Optional.empty();
            return new Recovery(status, updated, String.valueOf(accessor(result, "reason")));
        } catch (ClassNotFoundException unavailable) {
            return new Recovery(RecoveryStatus.UNAVAILABLE, Optional.of(binding), "Kingdoms Townstead API unavailable");
        } catch (Throwable failure) {
            report(failure);
            return new Recovery(RecoveryStatus.UNAVAILABLE, Optional.of(binding), "Kingdoms Townstead API failed");
        }
    }

    public static boolean grantFactionStanding(ServerPlayer player, ResourceLocation kingdom, int delta,
                                                ResourceLocation source, UUID operationId, long sourceRevision,
                                                Optional<UUID> settlementId, Optional<String> description,
                                                boolean quiet) {
        MinecraftServer server = player.getServer();
        if (server == null) return false;
        try {
            Object service = method(api(FACTIONS_API), "get", MinecraftServer.class).invoke(null, server);
            Class<?> causeType = api(CHANGE_CAUSE);
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object cause = Enum.valueOf((Class<? extends Enum>) causeType.asSubclass(Enum.class), "QUEST");
            Class<?> requestType = api(STANDING_REQUEST);
            Constructor<?> ctor = requestType.getConstructor(UUID.class, ResourceLocation.class, int.class,
                    ResourceLocation.class, causeType, UUID.class, long.class, Optional.class, Optional.class,
                    boolean.class);
            Object request = ctor.newInstance(player.getUUID(), kingdom, delta, source, cause, operationId,
                    Math.max(0L, sourceRevision), settlementId, description, quiet);
            Object result = invokePublic(service, apiClass(FACTIONS_SERVICE), "apply",
                    new Class<?>[]{requestType}, request);
            String status = String.valueOf(accessor(result, "status"));
            if (!"APPLIED".equals(status) && !"REPLAYED".equals(status)) return false;
            Object flushed = invokePublic(service, apiClass(FACTIONS_SERVICE), "flushStandingChanges",
                    new Class<?>[0]);
            return !(flushed instanceof Boolean success) || success;
        } catch (Throwable failure) {
            report(failure);
            return false;
        }
    }

    public static UUID rewardOperation(UUID instance, ResourceLocation quest, int rewardIndex) {
        return UUID.nameUUIDFromBytes((instance + "|" + quest + "|" + rewardIndex)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static CivicBuildingBinding readBuilding(Object value) throws ReflectiveOperationException {
        return new CivicBuildingBinding((UUID) accessor(value, "bindingId"),
                (UUID) accessor(value, "settlementId"), (ResourceLocation) accessor(value, "dimension"),
                (int) accessor(value, "villageId"), (int) accessor(value, "buildingId"),
                String.valueOf(accessor(value, "family")), String.valueOf(accessor(value, "typeAtBinding")));
    }

    private static Object accessor(Object target, String name) throws ReflectiveOperationException {
        return method(target.getClass(), name).invoke(target);
    }

    static Object invokePublic(Object target, String interfaceName, String method,
                               Class<?>[] parameterTypes, Object... arguments)
            throws ReflectiveOperationException {
        return method(load(interfaceName), method, parameterTypes).invoke(target, arguments);
    }

    /** One API class of the installed generation, by its name relative to the API package. */
    private static Class<?> api(String relative) throws ClassNotFoundException {
        return load(apiClass(relative));
    }

    private static Class<?> load(String name) throws ClassNotFoundException {
        return CLASSES.computeIfAbsent(name, KingdomIntegration::find)
                .orElseThrow(() -> new ClassNotFoundException(name));
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        String key = owner.getName() + '#' + name + Arrays.toString(parameterTypes);
        Method found = METHODS.get(key);
        if (found == null) {
            found = owner.getMethod(name, parameterTypes);
            METHODS.put(key, found);
        }
        return found;
    }

    private static Throwable unwrap(Throwable throwable) {
        while (throwable instanceof java.lang.reflect.InvocationTargetException invocation
                && invocation.getCause() != null) throwable = invocation.getCause();
        return throwable;
    }

    private static void report(Throwable failure) {
        if (FAILURE_REPORTED.compareAndSet(false, true)) {
            McaQuests.LOGGER.error("[MCA: Quests] Optional MCA: Kingdoms integration failed closed", unwrap(failure));
        }
    }
}
