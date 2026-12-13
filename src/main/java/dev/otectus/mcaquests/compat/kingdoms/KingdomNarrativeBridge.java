package dev.otectus.mcaquests.compat.kingdoms;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.integration.GuildOrganizationProvider;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.WorldCircumstanceContributor;
import dev.otectus.mcaquests.compat.KingdomIntegration;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Purely reflection-isolated bridge translating MCA: Kingdoms lifecycle, political, diplomatic,
 * public-work, and warfare events into emergent narrative events while exposing Kingdoms'
 * {@code OrganizationApi} through {@link GuildOrganizationProvider}.
 */
public final class KingdomNarrativeBridge {

    private static volatile boolean initialized;
    private static volatile boolean subscribed;

    private KingdomNarrativeBridge() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!ReflectiveEvents.isModLoaded(KingdomIntegration.MOD_ID)
                && !ReflectiveEvents.isModLoaded(KingdomIntegration.LEGACY_MOD_ID)) {
            return;
        }
        subscribeEvents();
        registerSpiAdapters();
    }

    public static boolean isSubscribed() {
        return subscribed;
    }

    private static void subscribeEvents() {
        String pkg = "dev.otectus.mcakingdoms.api.event.";
        String warPkg = "dev.otectus.mcakingdoms.api.warfare.v1.WarfareEvents$";
        String factionPkg = "dev.otectus.mcakingdoms.api.factions.event.";
        boolean any = false;
        any |= ReflectiveEvents.subscribeReflective(pkg + "SettlementCreatedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.SETTLEMENT_FOUNDED.id(), "settlement_created"));
        any |= ReflectiveEvents.subscribeReflective(pkg + "SettlementKingdomChangedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.LEADERSHIP_CHANGED.id(), "kingdom_changed"));
        any |= ReflectiveEvents.subscribeReflective(pkg + "ResidentJoinedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.NPC_MIGRATED.id(), "resident_joined"));
        any |= ReflectiveEvents.subscribeReflective(pkg + "ResidentLeftEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.NPC_MIGRATED.id(), "resident_left"));
        any |= ReflectiveEvents.subscribeReflective(pkg + "PublicWorkCompletedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.CONSTRUCTION_COMPLETED.id(), "public_work"));
        any |= ReflectiveEvents.subscribeReflective(warPkg + "WarDeclaredEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.WAR_DECLARED.id(), "war_declared"));
        any |= ReflectiveEvents.subscribeReflective(warPkg + "TreatyRatifiedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.PEACE_ESTABLISHED.id(), "treaty_ratified"));
        any |= ReflectiveEvents.subscribeReflective(warPkg + "SiegeConcludedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.SETTLEMENT_DAMAGED.id(), "siege_concluded"));
        any |= ReflectiveEvents.subscribeReflective(factionPkg + "FactionStandingChangedEvent",
                ev -> publishFromEvent(ev, NarrativeEventTypes.RELATIONSHIP_CHANGED.id(), "faction_standing"));
        subscribed = any;
        if (any) {
            McaQuests.LOGGER.info("[MCA: Quests] Wired MCA: Kingdoms emergent narrative event bridge.");
        }
    }

    private static void publishFromEvent(Object ev, ResourceLocation typeId, String tag) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || ev == null) {
            return;
        }
        int villageId = ReflectiveEvents.intProp(ev, "villageId", ReflectiveEvents.intProp(ev, "getVillageId", -1));
        OptionalInt settlement = villageId >= 0 ? OptionalInt.of(villageId) : OptionalInt.empty();
        UUID npc = ReflectiveEvents.uuidProp(ev, "entityId");
        if (npc == null) npc = ReflectiveEvents.uuidProp(ev, "residentId");
        List<UUID> npcs = npc != null ? List.of(npc) : List.of();
        Object requestObj = ReflectiveEvents.callNoArg(ev, "request");
        UUID player = ReflectiveEvents.uuidProp(ev, "playerId");
        if (player == null) player = ReflectiveEvents.uuidProp(ev, "proposer");
        if (player == null && requestObj != null) player = ReflectiveEvents.uuidProp(requestObj, "playerId");
        List<UUID> players = player != null ? List.of(player) : List.of();

        Object settlementView = ReflectiveEvents.callNoArg(ev, "settlement");
        ResourceLocation dim = Level.OVERWORLD.location();
        if (settlementView != null) {
            Object dimObj = ReflectiveEvents.callNoArg(settlementView, "dimension");
            if (dimObj instanceof net.minecraft.resources.ResourceKey<?> rk) {
                dim = rk.location();
            } else if (dimObj instanceof ResourceLocation rl) {
                dim = rl;
            }
        }

        String kingdom = ReflectiveEvents.stringProp(ev, "kingdomName");
        if (kingdom == null) kingdom = ReflectiveEvents.stringProp(ev, "newKingdom");
        if (kingdom == null) kingdom = ReflectiveEvents.stringProp(ev, "kingdom");
        if (kingdom == null && settlementView != null) kingdom = ReflectiveEvents.stringProp(settlementView, "kingdomId");
        if (kingdom == null && requestObj != null) kingdom = ReflectiveEvents.stringProp(requestObj, "kingdomId");

        UUID distinctId = settlementView != null ? ReflectiveEvents.uuidProp(settlementView, "id") : null;
        if (distinctId == null) distinctId = ReflectiveEvents.uuidProp(ev, "warId");
        if (distinctId == null) distinctId = ReflectiveEvents.uuidProp(ev, "siegeId");
        if (distinctId == null) distinctId = ReflectiveEvents.uuidProp(ev, "project");
        String scopeKey = distinctId != null ? distinctId.toString() : String.valueOf(villageId);

        Map<String, String> payload = kingdom != null ? Map.of("kingdom", kingdom, "tag", tag) : Map.of("tag", tag);
        String dedupe = "kingdoms:" + tag + ":" + scopeKey + ":" + (server.overworld().getGameTime() / 20L);
        ReflectiveEvents.publishNarrative(server, typeId, KingdomIntegration.MOD_ID, true,
                dim, settlement, npcs, players, payload, dedupe);
    }

    private static void registerSpiAdapters() {
        IntegrationContracts.registerCircumstanceContributor(new WorldCircumstanceContributor() {
            @Override
            public String contributorId() {
                return KingdomIntegration.MOD_ID;
            }

            @Override
            public Optional<String> contradictionReason(MinecraftServer server, ResourceLocation circumstanceType,
                                                        ResourceLocation dimension, OptionalInt settlementId) {
                if (server != null && (circumstanceType.getPath().contains("war")
                        || circumstanceType.getPath().contains("military"))) {
                    Class<?> warApi = ReflectiveEvents.classOrNull("dev.otectus.mcakingdoms.api.warfare.v1.NativeWarfareApi");
                    if (warApi != null) {
                        Object optRaw = ReflectiveEvents.invoke(null,
                                ReflectiveEvents.methodOrNull(warApi, "get", MinecraftServer.class), server);
                        Object provider = optRaw instanceof Optional<?> opt ? opt.orElse(null) : optRaw;
                        if (provider != null) {
                            Object active = ReflectiveEvents.callNoArg(provider, "activeWars");
                            if (active instanceof java.util.Collection<?> wars && wars.isEmpty()) {
                                return Optional.of("kingdoms_reports_no_active_wars");
                            }
                        }
                    }
                }
                return Optional.empty();
            }
        });

        Class<?> orgApi = ReflectiveEvents.classOrNull("dev.otectus.mcakingdoms.api.factions.organization.OrganizationApi");
        if (orgApi != null) {
            IntegrationContracts.registerGuildProvider(new KingdomsGuildAdapter(orgApi));
        }
    }

    private static final class KingdomsGuildAdapter implements GuildOrganizationProvider {
        private final Class<?> orgApiClass;

        private KingdomsGuildAdapter(Class<?> orgApiClass) {
            this.orgApiClass = orgApiClass;
        }

        @Override
        public String providerId() {
            return "mcakingdoms:organizations";
        }

        @Override
        public List<GuildMembershipView> memberships(ServerPlayer player) {
            MinecraftServer server = player == null ? null : player.getServer();
            Object api = server == null ? null
                    : ReflectiveEvents.invoke(null, ReflectiveEvents.methodOrNull(orgApiClass, "get", MinecraftServer.class), server);
            if (api == null || player == null) {
                return List.of();
            }
            Method snapM = ReflectiveEvents.methodOrNull(api.getClass(), "ownSnapshot", ServerPlayer.class);
            Object snap = ReflectiveEvents.invoke(api, snapM, player);
            if (snap == null) {
                return List.of();
            }
            Object raw = ReflectiveEvents.callNoArg(snap, "memberships");
            Method defM = ReflectiveEvents.methodOrNull(api.getClass(), "definition", ResourceLocation.class);
            if (raw instanceof java.util.Collection<?> col) {
                return col.stream()
                        .map(entry -> {
                            Object orgIdObj = ReflectiveEvents.callNoArg(entry, "organizationId");
                            ResourceLocation orgId = orgIdObj instanceof ResourceLocation rl
                                    ? rl : ResourceLocation.tryParse(String.valueOf(orgIdObj));
                            if (orgId == null) {
                                return null;
                            }
                            Object rankRaw = ReflectiveEvents.callNoArg(entry, "rank");
                            String rank = rankRaw instanceof Optional<?> opt
                                    ? opt.map(Object::toString).orElse("")
                                    : (rankRaw != null ? rankRaw.toString() : "");
                            String name = orgId.toString();
                            if (defM != null) {
                                Object defOpt = ReflectiveEvents.invoke(api, defM, orgId);
                                Object def = defOpt instanceof Optional<?> opt ? opt.orElse(null) : defOpt;
                                String nameKey = ReflectiveEvents.stringProp(def, "nameKey");
                                if (nameKey != null && !nameKey.isBlank()) {
                                    name = nameKey;
                                }
                            }
                            return new GuildMembershipView(orgId, name, rank, ReflectiveEvents.intProp(entry, "standing", 0));
                        })
                        .filter(java.util.Objects::nonNull)
                        .toList();
            }
            return List.of();
        }

        @Override
        public OptionalInt organizationReputation(MinecraftServer server, ServerPlayer player, ResourceLocation guildId) {
            for (GuildMembershipView view : memberships(player)) {
                if (guildId.equals(view.guildId())) {
                    return OptionalInt.of(view.reputation());
                }
            }
            return OptionalInt.empty();
        }

        @Override
        public boolean grantOrganizationRecognition(ServerPlayer player, ResourceLocation guildId,
                                                    int delta, String reason) {
            MinecraftServer server = player == null ? null : player.getServer();
            Object api = server == null ? null
                    : ReflectiveEvents.invoke(null, ReflectiveEvents.methodOrNull(orgApiClass, "get", MinecraftServer.class), server);
            if (api == null || player == null || guildId == null) {
                return false;
            }
            Method m = ReflectiveEvents.methodOrNull(api.getClass(), "recordDeed",
                    UUID.class, ResourceLocation.class, UUID.class, String.class, int.class, Optional.class);
            String deedReason = (reason == null || reason.isBlank()) ? "quest" : reason;
            Object res = ReflectiveEvents.invoke(api, m,
                    UUID.randomUUID(), guildId, player.getUUID(), deedReason, delta, Optional.empty());
            return Boolean.TRUE.equals(ReflectiveEvents.callNoArg(res, "applied"));
        }
    }
}
