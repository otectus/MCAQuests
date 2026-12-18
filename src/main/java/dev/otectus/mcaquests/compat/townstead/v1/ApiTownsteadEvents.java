package dev.otectus.mcaquests.compat.townstead.v1;

import com.aetherianartificer.townstead.api.v1.EventsApi;
import com.aetherianartificer.townstead.api.v1.TownsteadApiV1;
import com.aetherianartificer.townstead.api.v1.event.BuildingEstablishedEvent;
import com.aetherianartificer.townstead.api.v1.event.BuildingUpgradedEvent;
import com.aetherianartificer.townstead.api.v1.event.CalendarRolloverEvent;
import com.aetherianartificer.townstead.api.v1.event.DialogueOpenedEvent;
import com.aetherianartificer.townstead.api.v1.event.Subscription;
import com.aetherianartificer.townstead.api.v1.event.TownsteadEvent;
import com.aetherianartificer.townstead.api.v1.event.VillageSpiritChangedEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerCollapsedEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerDiedEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerLifeStageChangedEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerRecoveredEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerTierChangedEvent;
import com.aetherianartificer.townstead.api.v1.event.BuildingRemovedEvent;
import com.aetherianartificer.townstead.api.v1.event.ConversationHeldEvent;
import com.aetherianartificer.townstead.api.v1.event.HangoutEndedEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerRefueledEvent;
import com.aetherianartificer.townstead.api.v1.event.VillagerRootChangedEvent;
import com.aetherianartificer.townstead.api.v1.event.WorkCompletedEvent;
import com.aetherianartificer.townstead.api.v1.event.WorldSettingsChangedEvent;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import dev.otectus.mcaquests.compat.TownsteadLifeStageView;
import dev.otectus.mcaquests.compat.TownsteadRootView;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.event.ConversationCredit;
import dev.otectus.mcaquests.event.TownsteadEventCredit;
import dev.otectus.mcaquests.quest.situation.SituationDetectors;
import dev.otectus.mcaquests.quest.situation.SituationManager;
import dev.otectus.mcaquests.quest.situation.SituationSignalType;
import dev.otectus.mcaquests.quest.situation.TownsteadEventSignals;
import dev.otectus.mcaquests.quest.situation.TownsteadSituationDetector;
import dev.otectus.mcaquests.quest.situation.VillagePlace;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Subscribes to Townstead's events and hands each one, unpacked into primitives, to
 * {@link TownsteadEventSignals}, which decides whether it is news. Nothing about baselines or
 * deduplication lives here; this class only knows the API's record shapes and the gates.
 *
 * <h2>Gates</h2>
 *
 * <p>An event is dropped, and <em>nothing is recorded</em>, unless the scan would have observed the
 * same moment: situations on, Townstead content on, the bridge available with the capability the
 * scan requires for that signal, and a loaded definition that wants it. The scan does not seed
 * baselines it is not asked for, and neither does this.
 *
 * <h2>Where an event belongs</h2>
 *
 * <p>A villager's event is filed under their MCA home village, resolved the way the scan resolves
 * residents, so a villager with no home village is no village's news on either path. Village and
 * calendar events name their village and dimension themselves.
 *
 * <h2>Lifetime and thread</h2>
 *
 * <p>Townstead keeps its listener list for the JVM, not per server session, so the subscriptions
 * are made once when the bridge binds and released only if binding fails; every handler takes its
 * server from the event it received, which is what makes an integrated server's world switch
 * safe. The API posts on the server thread after the change has committed; any event arriving
 * from elsewhere is hopped back onto it before anything is read or written.
 */
final class ApiTownsteadEvents {

    private static final List<Subscription> SUBSCRIPTIONS = new ArrayList<>();

    private ApiTownsteadEvents() {
    }

    /**
     * Subscribes once. If any of the core subscriptions throws, every one made so far is closed before
     * the failure propagates, so a bridge that then goes disabled leaves no listener behind.
     *
     * <p>The events added for 1.8.2 are optional: each is subscribed on its own, and one this build cannot
     * subscribe to -- an older Townstead without the event class, a record that moved -- costs only the
     * capability that needs it, which is returned so the bridge can stop reporting it bound.
     *
     * @return the capabilities whose event could not be subscribed to
     */
    static synchronized Set<TownsteadCapability> start(TownsteadApiV1 api, Predicate<TownsteadCapability> bound) {
        if (!SUBSCRIPTIONS.isEmpty()) {
            return Set.copyOf(OPTIONAL_FAILURES);
        }
        try {
            EventsApi events = api.events();
            subscribe(events, VillagerCollapsedEvent.class, e -> onCollapsed(e));
            subscribe(events, VillagerRecoveredEvent.class, e -> onRecovered(e));
            subscribe(events, VillagerDiedEvent.class, e -> onDied(e));
            subscribe(events, VillagerTierChangedEvent.class, e -> onTierChanged(e));
            subscribe(events, VillagerLifeStageChangedEvent.class, e -> onLifeStage(api, e));
            subscribe(events, VillageSpiritChangedEvent.class, e -> onSpiritChanged(e));
            subscribe(events, BuildingEstablishedEvent.class,
                    e -> onBuilding(e.level(), e.village().villageId(), e.buildingId(), e.family(), e.tier()));
            subscribe(events, BuildingUpgradedEvent.class,
                    e -> onBuilding(e.level(), e.village().villageId(), e.buildingId(),
                            ApiTownsteadBridge.family(e.typeAfter()), e.tierAfter()));
            subscribe(events, CalendarRolloverEvent.class, e -> onCalendar(e));
            subscribe(events, DialogueOpenedEvent.class, e -> onDialogueOpened(e));
        } catch (Throwable t) {
            stop();
            throw t;
        }
        OPTIONAL_FAILURES.clear();
        EventsApi events = api.events();
        optional(TownsteadCapability.READ_SETTINGS, "WorldSettingsChangedEvent", bound,
                () -> subscribe(events, WorldSettingsChangedEvent.class, e -> onSettingsChanged(e)));
        optional(TownsteadCapability.OBSERVE_WORK, "WorkCompletedEvent", bound,
                () -> subscribe(events, WorkCompletedEvent.class, e -> onWorkCompleted(e)));
        optional(TownsteadCapability.READ_HANGOUTS, "HangoutEndedEvent", bound,
                () -> subscribe(events, HangoutEndedEvent.class, e -> onHangoutEnded(e)));
        optional(TownsteadCapability.OBSERVE_CONVERSATIONS, "ConversationHeldEvent", bound,
                () -> subscribe(events, ConversationHeldEvent.class, e -> onConversationHeld(e)));
        // These three only wake or re-seed something; losing one costs no capability.
        optional(null, "VillagerRefueledEvent", bound,
                () -> subscribe(events, VillagerRefueledEvent.class, e -> onRefueled(e)));
        optional(null, "BuildingRemovedEvent", bound,
                () -> subscribe(events, BuildingRemovedEvent.class, e -> onBuildingRemoved(e)));
        optional(null, "VillagerRootChangedEvent", bound,
                () -> subscribe(events, VillagerRootChangedEvent.class, e -> onRootChanged(e)));
        McaQuests.LOGGER.info("[MCA: Quests] Townstead events wired: {} subscriptions report transitions the "
                + "moment they happen; the scans stay on for what has no event.", SUBSCRIPTIONS.size());
        dev.otectus.mcaquests.api.integration.IntegrationContracts.registerCulturalProvider(
                new dev.otectus.mcaquests.api.integration.CulturalIdentityProvider() {
                    @Override
                    public String providerId() {
                        return "townstead:roots";
                    }

                    @Override
                    public Optional<String> getPlayerCultureOrRace(net.minecraft.server.level.ServerPlayer player) {
                        return Optional.empty();
                    }

                    @Override
                    public Optional<String> getNpcHeritage(Entity npc) {
                        if (!TownsteadEvaluation.has(TownsteadCapability.READ_ROOT) || npc == null) {
                            return Optional.empty();
                        }
                        return new TownsteadEvaluation().villager(npc)
                                .map(TownsteadVillagerView::rootId)
                                .filter(r -> !r.isBlank());
                    }
                });
        return Set.copyOf(OPTIONAL_FAILURES);
    }

    /** Capabilities whose 1.8.2 event could not be subscribed to on this run. */
    private static final Set<TownsteadCapability> OPTIONAL_FAILURES = java.util.EnumSet.noneOf(TownsteadCapability.class);

    /**
     * One optional subscription. Never subscribed for a capability the probe already left unbound -- there
     * is nothing for its events to feed -- and a failure is named once in the log, never thrown.
     */
    private static void optional(@javax.annotation.Nullable TownsteadCapability capability, String event,
                                 Predicate<TownsteadCapability> bound, Runnable subscription) {
        if (capability != null && !bound.test(capability)) {
            return;
        }
        try {
            subscription.run();
        } catch (LinkageError | RuntimeException failure) {
            if (capability != null) {
                OPTIONAL_FAILURES.add(capability);
            }
            McaQuests.LOGGER.warn("[MCA: Quests] Could not subscribe to Townstead's {} ({}); {}.", event, failure.toString(),
                    capability == null ? "nothing depends on it but its signals are now scan-only"
                            : "the content needing " + capability.name() + " pauses");
        }
    }

    /** Closes every subscription. Idempotent. */
    static synchronized void stop() {
        for (Subscription subscription : SUBSCRIPTIONS) {
            try {
                subscription.close();
            } catch (Throwable ignored) {
                // Closing is contractually idempotent and never throws; belt and braces.
            }
        }
        SUBSCRIPTIONS.clear();
    }

    static synchronized int activeSubscriptions() {
        int active = 0;
        for (Subscription subscription : SUBSCRIPTIONS) {
            if (subscription.isActive()) {
                active++;
            }
        }
        return active;
    }

    private static <E extends TownsteadEvent> void subscribe(EventsApi events, Class<E> type, Consumer<E> handler) {
        SUBSCRIPTIONS.add(events.subscribe(type, guarded(type, handler)));
    }

    /**
     * The listener actually registered: a record accessor that moved raises a {@link LinkageError}
     * inside the handler, which is named once and swallowed, so that event kind is simply not news
     * until the mod is rebuilt. Townstead's dispatcher would swallow it anyway; the scans still cover
     * the moment.
     */
    static <E extends TownsteadEvent> Consumer<E> guarded(Class<E> type, Consumer<E> handler) {
        return event -> {
            try {
                handler.accept(event);
            } catch (LinkageError drift) {
                ApiTownsteadBridge.reportDrift("event " + type.getSimpleName(), drift);
            }
        };
    }

    // --- conversations ---------------------------------------------------------------------------

    /**
     * Townstead 0.8 can open its own dialogue with a player (1.7.0). That is a conversation for talk
     * objectives exactly as MCA's is, so it goes through the same credit service, which checks the
     * villager is a live MCA villager within reach and drops the second report when MCA's own dialogue
     * hook saw the same click. Unlike the signals below it needs no situation gate: it is quest credit.
     */
    private static void onDialogueOpened(DialogueOpenedEvent e) {
        if (e.player() == null || e.villager() == null || e.player().getServer() == null) {
            return;
        }
        onServerThread(e.player().getServer(),
                () -> ConversationCredit.credit(e.player(), e.villager(), ConversationCredit.Source.TOWNSTEAD_DIALOGUE));
    }

    // --- villagers -------------------------------------------------------------------------------

    private static void onCollapsed(VillagerCollapsedEvent e) {
        Placed placed = place(e.villager());
        if (placed == null) {
            return;
        }
        onServerThread(placed.server(), () -> {
            dev.otectus.mcaquests.compat.ReflectiveEvents.publishNarrative(
                    placed.server(),
                    dev.otectus.mcaquests.narrative.event.NarrativeEventTypes.NPC_INJURED.id(),
                    "townstead", true, placed.level().dimension().location(),
                    OptionalInt.of(placed.villageId()), List.of(e.uuid()), List.of(),
                    java.util.Map.of("cause", "townstead_collapsed"),
                    "ts_collapsed:" + e.uuid() + ":" + (placed.server().overworld().getGameTime() / 200L));
            if (open(SituationSignalType.TOWNSTEAD_COLLAPSE, TownsteadCapability.READ_VILLAGER)) {
                signals(placed.server()).collapsed(placed.level(), placed.villageId(), e.uuid());
            }
        });
    }

    private static void onRecovered(VillagerRecoveredEvent e) {
        MinecraftServer server = serverOf(e.villager());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> {
            if (open(SituationSignalType.TOWNSTEAD_COLLAPSE, TownsteadCapability.READ_VILLAGER)) {
                signals(server).recovered(e.uuid());
            }
        });
    }

    private static void onDied(VillagerDiedEvent e) {
        MinecraftServer server = serverOf(e.villager());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> {
            if (baseGatesOpen()) {
                signals(server).died(e.uuid());
            }
        });
    }

    private static void onTierChanged(VillagerTierChangedEvent e) {
        Placed placed = place(e.worker());
        if (placed == null) {
            return;
        }
        onServerThread(placed.server(), () -> {
            dev.otectus.mcaquests.compat.ReflectiveEvents.publishNarrative(
                    placed.server(),
                    dev.otectus.mcaquests.narrative.event.NarrativeEventTypes.PROFESSION_MILESTONE.id(),
                    "townstead", true, placed.level().dimension().location(),
                    OptionalInt.of(placed.villageId()), List.of(e.uuid()), List.of(),
                    java.util.Map.of("profession", String.valueOf(e.professionId()),
                            "tier_after", String.valueOf(e.tierAfter())),
                    "ts_tier:" + e.uuid() + ":" + e.tierAfter());
            if (open(SituationSignalType.TOWNSTEAD_PROFESSION_TIER, TownsteadCapability.READ_VILLAGER)) {
                signals(placed.server()).tierChanged(placed.level(), placed.villageId(), e.uuid(), e.professionId(),
                        e.tierBefore(), e.tierAfter());
            }
        });
    }

    private static void onLifeStage(TownsteadApiV1 api, VillagerLifeStageChangedEvent e) {
        Placed placed = place(e.villager());
        if (placed == null) {
            return;
        }
        onServerThread(placed.server(), () -> {
            if (!open(SituationSignalType.TOWNSTEAD_LIFE_TRANSITION, TownsteadCapability.READ_VILLAGER)) {
                return;
            }
            // Both canonical stages come from the villager's root definition, resolved through the
            // bridge the way the scan resolves them, so a root that calls its adult stage "butterfly"
            // still yields the semantic child-to-adult crossing.
            TownsteadEvaluation evaluation = new TownsteadEvaluation();
            String rootId = evaluation.villager(e.villager()).map(TownsteadVillagerView::rootId).orElse("");
            String canonicalBefore = "";
            String canonicalAfter = "";
            if (!rootId.isEmpty() && TownsteadEvaluation.has(TownsteadCapability.READ_ROOT)) {
                ResourceLocation root = ResourceLocation.tryParse(rootId);
                Optional<TownsteadRootView> definition = root == null ? Optional.empty() : evaluation.root(root);
                if (definition.isPresent()) {
                    canonicalBefore = presentsAs(definition.get(), e.stageBefore());
                    canonicalAfter = presentsAs(definition.get(), e.stageAfter());
                }
            }
            signals(placed.server()).lifeStageChanged(placed.level(), placed.villageId(), e.uuid(), e.stageBefore(),
                    e.stageAfter(), e.senior(), canonicalBefore, canonicalAfter);
        });
    }

    private static String presentsAs(TownsteadRootView root, String stageId) {
        if (stageId == null || stageId.isEmpty()) {
            return "";
        }
        for (TownsteadLifeStageView stage : root.lifeStages()) {
            if (stage.id().equalsIgnoreCase(stageId)) {
                return stage.presentsAs();
            }
        }
        return "";
    }

    // --- villages --------------------------------------------------------------------------------

    private static void onSpiritChanged(VillageSpiritChangedEvent e) {
        ServerLevel level = e.level();
        if (level == null || level.getServer() == null || e.after() == null) {
            return;
        }
        onServerThread(level.getServer(), () -> {
            if (!open(SituationSignalType.TOWNSTEAD_SPIRIT, TownsteadCapability.READ_SPIRIT)) {
                return;
            }
            int villageId = e.village().villageId();
            int tierBefore = e.before() == null ? e.after().tierIndex() : e.before().tierIndex();
            String primaryBefore = e.before() == null ? "" : e.before().primarySpiritId().orElse("");
            String classBefore = e.before() == null ? "" : e.before().classification();
            signals(level.getServer()).spiritChanged(level, villageId, tierBefore, e.after().tierIndex(),
                    primaryBefore, e.after().primarySpiritId().orElse(""), classBefore, e.after().classification());
        });
    }

    private static void onBuilding(ServerLevel level, int villageId, int buildingId, String family, int tier) {
        if (level == null || level.getServer() == null) {
            return;
        }
        onServerThread(level.getServer(), () -> {
            dev.otectus.mcaquests.compat.ReflectiveEvents.publishNarrative(
                    level.getServer(),
                    dev.otectus.mcaquests.narrative.event.NarrativeEventTypes.SETTLEMENT_EXPANDED.id(),
                    "townstead", true, level.dimension().location(),
                    OptionalInt.of(villageId), List.of(), List.of(),
                    java.util.Map.of("building_family", family == null ? "" : family, "tier", String.valueOf(tier)),
                    "ts_build:" + villageId + ":" + buildingId + ":" + family + ":" + tier);
            if (!open(SituationSignalType.TOWNSTEAD_BUILDING, TownsteadCapability.READ_BUILDING)) {
                return;
            }
            TownsteadEvaluation.VillageBuildingReport report =
                    new TownsteadEvaluation().evaluateVillageBuildings(level, villageId);
            Optional<List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding>> snapshot =
                    report.readable() ? Optional.of(report.buildings()) : Optional.empty();
            OptionalInt signature = TownsteadSituationDetector.currentRegisterSignature(level, villageId);
            signals(level.getServer()).buildingChange(level, villageId, OptionalInt.of(buildingId),
                    family == null ? "" : family, tier, snapshot, signature);
        });
    }

    private static void onCalendar(CalendarRolloverEvent e) {
        // Every period is derived from the day, and the pure side compares before and after for each
        // one, so the DAY event alone carries the week, month, season and year crossings.
        if (e.kind() != CalendarRolloverEvent.Kind.DAY || e.server() == null) {
            return;
        }
        MinecraftServer server = e.server();
        onServerThread(server, () -> {
            if (!open(SituationSignalType.TOWNSTEAD_CALENDAR_TRANSITION, TownsteadCapability.READ_CALENDAR)) {
                return;
            }
            List<VillagePlace> villages = SituationDetectors.villagesNearPlayers(server);
            if (villages.isEmpty()) {
                return;
            }
            signals(server).dayRolledOver(
                    e.before() == null ? null : ApiTownsteadBridge.calendarView(e.before()),
                    ApiTownsteadBridge.calendarView(e.after()), villages);
        });
    }

    // --- 1.8.2 events ----------------------------------------------------------------------------

    /**
     * World Setup was saved, an operator ran Townstead's switchboard, or the modpack file reloaded. Not posted
     * when a world loads, which is why the availability service also reads the settings itself on server start,
     * on world load and on a slow reconciliation pass.
     */
    private static void onSettingsChanged(WorldSettingsChangedEvent e) {
        MinecraftServer server = e.server();
        if (server == null) {
            return;
        }
        onServerThread(server, () -> TownsteadFeatureAvailability.onSettingsChanged(server, e.changedKeys(),
                e.systemsOn(), e.systemsOff()));
    }

    /**
     * A worker finished a unit of work. The one route this mod counts production through: Townstead also
     * mirrors its events onto the loader's bus, and listening there as well would count every unit twice.
     */
    private static void onWorkCompleted(WorkCompletedEvent e) {
        MinecraftServer server = serverOf(e.worker());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> TownsteadEventCredit.workCompleted(server, e.worker(), e.uuid(),
                e.professionId(), e.verb(), e.objectId(), e.magnitude()));
    }

    /** A hangout visit ended. The villager may be unloaded; the visit record names it regardless. */
    private static void onHangoutEnded(HangoutEndedEvent e) {
        if (e.visit() == null) {
            return;
        }
        MinecraftServer server = e.villager().map(ApiTownsteadEvents::serverOf).orElseGet(
                net.neoforged.neoforge.server.ServerLifecycleHooks::getCurrentServer);
        if (server == null) {
            return;
        }
        TownsteadHangoutVisitView visit = ApiReads.visitView(e.visit());
        Optional<Entity> villager = e.villager().map(entity -> entity);
        onServerThread(server, () -> TownsteadEventCredit.hangoutEnded(server, villager, e.uuid(), visit, e.success()));
    }

    /** Two villagers finished a conversation. Never a player's conversation: those go through ConversationCredit. */
    private static void onConversationHeld(ConversationHeldEvent e) {
        MinecraftServer server = serverOf(e.initiator());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> TownsteadEventCredit.conversationHeld(server, e.initiator(), e.initiatorUuid(),
                e.responder(), e.responderUuid(), e.topic(), e.outcome() == null ? "" : e.outcome()));
    }

    /** A villager ate or drank: worth an early look by the objectives watching that villager's needs. */
    private static void onRefueled(VillagerRefueledEvent e) {
        MinecraftServer server = serverOf(e.villager());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> TownsteadEventCredit.refueled(server, e.uuid()));
    }

    private static void onBuildingRemoved(BuildingRemovedEvent e) {
        ServerLevel level = e.level();
        if (level == null || level.getServer() == null) {
            return;
        }
        onServerThread(level.getServer(), () -> {
            if (!open(SituationSignalType.TOWNSTEAD_BUILDING, TownsteadCapability.READ_BUILDING)) {
                return;
            }
            int villageId = e.village().villageId();
            TownsteadEvaluation.VillageBuildingReport report =
                    new TownsteadEvaluation().evaluateVillageBuildings(level, villageId);
            Optional<List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding>> snapshot =
                    report.readable() ? Optional.of(report.buildings()) : Optional.empty();
            OptionalInt signature = TownsteadSituationDetector.currentRegisterSignature(level, villageId);
            signals(level.getServer()).buildingRemoved(level, villageId, snapshot, signature);
        });
    }

    /** A root was reassigned: root-derived reads cached by reload generation are stale for that entity. */
    private static void onRootChanged(VillagerRootChangedEvent e) {
        MinecraftServer server = serverOf(e.entity());
        if (server == null) {
            return;
        }
        onServerThread(server, () -> TownsteadBridge.Holder.get().invalidateDataCaches());
    }

    // --- plumbing --------------------------------------------------------------------------------

    private record Placed(ServerLevel level, int villageId) {
        MinecraftServer server() {
            return level.getServer();
        }
    }

    /** The villager's home village, by MCA's own residency, as the scan files residents. */
    private static Placed place(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel level) || level.getServer() == null) {
            return null;
        }
        OptionalInt home = McaCompat.getHomeVillageId(entity);
        return home.isPresent() ? new Placed(level, home.getAsInt()) : null;
    }

    private static MinecraftServer serverOf(Entity entity) {
        return entity != null && entity.level() instanceof ServerLevel level ? level.getServer() : null;
    }

    private static boolean baseGatesOpen() {
        return McaQuestsConfig.COMMON.townsteadEnabled.get()
                && McaQuestsConfig.COMMON.enableSituations.get()
                && McaQuestsConfig.COMMON.townsteadContentEnabled.get()
                && TownsteadBridge.Holder.get().isAvailable();
    }

    private static boolean open(SituationSignalType type, TownsteadCapability capability) {
        return baseGatesOpen()
                && TownsteadBridge.Holder.get().has(capability)
                && TownsteadSituationDetector.wants(type);
    }

    private static TownsteadEventSignals signals(MinecraftServer server) {
        return new TownsteadEventSignals(TownsteadSignalStateSavedData.get(server),
                TownsteadSituationDetector::wants, signal -> SituationManager.onSignal(server, signal));
    }

    private static void onServerThread(MinecraftServer server, Runnable body) {
        if (server.isSameThread()) {
            body.run();
        } else {
            server.execute(body);
        }
    }
}
