package dev.otectus.mcaquests.narrative.director;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventFilter;
import dev.otectus.mcaquests.narrative.event.NarrativeEventType;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Server-authoritative narrative director translating events and persistent world circumstances
 * into contextual opportunities, story arcs, and bounded NPC autonomy within strict tick budgets.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class NarrativeDirector {

    /** Lifecycle hooks registered by Milestone II/III subsystems (opportunities, autonomy, history, delayed consequences). */
    public interface CycleDelegate {
        default int onCircumstanceCycle(MinecraftServer server, Circumstance circumstance,
                                        List<StoryArchetypeDefinition> eligibleArchetypes, Random rng, long now) {
            return 0;
        }
        default int onRetireStale(MinecraftServer server, long now) { return 0; }
        default int onAutonomyCycle(MinecraftServer server, long now, int budget) { return 0; }
        default void onDelayedConsequences(MinecraftServer server, long now, int budget) {}
    }

    public static final int MAINTENANCE_INTERVAL_TICKS = 1200;
    private static final List<CycleDelegate> DELEGATES = new CopyOnWriteArrayList<>();
    private static final ResourceLocation DIRECTOR_LISTENER_ID = new ResourceLocation(McaQuests.MOD_ID, "director");
    private static int evaluationCursor = 0;
    private static long lastCycleTick = Long.MIN_VALUE;
    private static long lastAutonomyTick = Long.MIN_VALUE;
    private static long lastMaintenanceTick = Long.MIN_VALUE;

    static {
        NarrativeEventBus.subscribe(DIRECTOR_LISTENER_ID, NarrativeEventFilter.any(), NarrativeDirector::handleEvent);
    }

    private NarrativeDirector() {
    }

    public static void registerDelegate(CycleDelegate delegate) {
        if (delegate != null && !DELEGATES.contains(delegate)) {
            DELEGATES.add(delegate);
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        lastCycleTick = Long.MIN_VALUE;
        lastAutonomyTick = Long.MIN_VALUE;
        lastMaintenanceTick = Long.MIN_VALUE;
        evaluationCursor = 0;
        // Two-phase PendingTransferJournal crash recovery on world load (§16).
        dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(server)
                .recoverPendingTransfers(server, journal -> {
                    McaQuests.LOGGER.warn("[MCA: Quests] Retaining unresolved transfer {} for order {}",
                            journal.journalId(), journal.orderId());
                    return false;
                });
    }

    @SubscribeEvent
    public static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (event.getLevel() instanceof ServerLevel level && level.getServer() != null) {
            dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(level.getServer())
                    .onSleepFinished(event.getNewTime(), level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        var clock = dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(server);
        clock.advanceTick(server);
        if (!McaQuestsConfig.COMMON.pauseCivicSimulationWhenEmpty.get() || server.getPlayerCount() > 0) {
            long now = server.overworld().getGameTime();
            if (now % 20L == 0L) {
                dev.otectus.mcaquests.narrative.economy.VillageEconomy.tick(server, now, clock.currentBusinessDay());
            }
        }
        tick(server);
    }

    static boolean cycleDue(long last, long now, int interval) {
        return last == Long.MIN_VALUE || now < last || now - last >= interval;
    }

    /** Independent 1,200-tick archive maintenance predicate with server-start and clock-rollback reset (MED-11). */
    public static boolean maintenanceDue(long last, long now) {
        return last == Long.MIN_VALUE || now < last || now - last >= MAINTENANCE_INTERVAL_TICKS;
    }

    /** Runs one bounded terminal-archive and archetype-cooldown maintenance pass. */
    public static void runMaintenance(MinecraftServer server, long now) {
        CircumstanceSavedData circData = CircumstanceSavedData.get(server);
        dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData oppData =
                dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData.get(server);
        circData.pruneTerminal(now);
        oppData.pruneTerminal(now, 24000L * 7L);
        oppData.pruneArchetypeCooldowns(now, circData);
    }

    public static void tick(MinecraftServer server) {
        if (!McaQuestsConfig.COMMON.enableEmergentNarrative.get()) {
            return;
        }
        long now = server.overworld().getGameTime();
        int drained = NarrativeEventBus.drainBudget(server, DirectorBudget.maxEventsPerTick());
        DirectorBudget.recordEventsProcessed(drained);

        for (CycleDelegate d : DELEGATES) {
            d.onDelayedConsequences(server, now, 16);
        }

        // Independent maintenance sample outside the evaluation interval so archive pruning never
        // depends on a tick-modulo coincidence (MED-11).
        if (maintenanceDue(lastMaintenanceTick, now)) {
            lastMaintenanceTick = now;
            runMaintenance(server, now);
        }

        int interval = Math.max(20, DirectorBudget.cycleIntervalTicks());
        if (!cycleDue(lastCycleTick, now, interval)) {
            return;
        }
        lastCycleTick = now;
        runCycle(server, now);
    }

    /** Executes one staggered, budgeted evaluation cycle. Public for deterministic simulation & admin commands. */
    public static void runCycle(MinecraftServer server, long now) {
        long startNs = System.nanoTime();
        CircumstanceSavedData data = CircumstanceSavedData.get(server);
        List<Circumstance> live = data.allLive();

        int evalCap = Math.max(1, DirectorBudget.maxCircumstancesPerCycle());
        int evaluated = 0;
        int oppsCreated = 0;
        int oppsRetired = 0;
        int autonomySteps = 0;

        if (!live.isEmpty()) {
            live.sort(Comparator.comparing(c -> c.id().toString()));
            int count = live.size();
            int start = Math.floorMod(evaluationCursor, count);
            for (int i = 0; i < count && evaluated < evalCap; i++) {
                Circumstance c = live.get((start + i) % count);
                CircumstanceManager.evaluateTick(server, c, now);
                if (c.isLive()) {
                    oppsCreated += evaluateArchetypesFor(server, c, now);
                }
                evaluated++;
            }
            evaluationCursor = (start + evaluated) % count;
        }

        for (CycleDelegate d : DELEGATES) {
            oppsRetired += d.onRetireStale(server, now);
        }

        int autoInterval = Math.max(20, DirectorBudget.autonomyIntervalTicks());
        if (McaQuestsConfig.COMMON.enableNpcAutonomy.get()
                && cycleDue(lastAutonomyTick, now, autoInterval)) {
            lastAutonomyTick = now;
            int autoBudget = DirectorBudget.maxAutonomyActionsPerCycle();
            for (CycleDelegate d : DELEGATES) {
                if (autoBudget <= 0) break;
                int used = d.onAutonomyCycle(server, now, autoBudget);
                autonomySteps += used;
                autoBudget -= used;
            }
        }

        DirectorBudget.recordCycle(evaluated, oppsCreated, oppsRetired, autonomySteps, System.nanoTime() - startNs);
    }

    private static int evaluateArchetypesFor(MinecraftServer server, Circumstance c, long now) {
        dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData oppData =
                dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData.get(server);
        int maxActive = dev.otectus.mcaquests.narrative.opportunity.OpportunityManager
                .effectiveMaxActiveOpportunities();
        int liveCount = dev.otectus.mcaquests.narrative.opportunity.OpportunityManager
                .liveCountForScope(oppData, c);
        if (liveCount >= maxActive) {
            return 0;
        }
        int complexityLimit = McaQuestsConfig.COMMON.narrativeComplexity.get();
        List<StoryArchetypeDefinition> candidates = new ArrayList<>();
        for (StoryArchetypeDefinition def : StoryArchetypeRegistry.all()) {
            if (!def.enabled()) {
                continue;
            }
            if (oppData.isArchetypeOnCooldown(c.id(), def.id(), now)) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, def.id(), c.id(), c.settlementId(),
                        false, "archetype_cooldown", 0.0, List.of()));
                continue;
            }
            if (def.narrativeComplexityMin() > complexityLimit) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, def.id(), c.id(), c.settlementId(),
                        false, "below_narrative_complexity", 0.0, List.of()));
                continue;
            }
            if (c.severity() < def.minSeverity() || c.severity() > def.maxSeverity()) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, def.id(), c.id(), c.settlementId(),
                        false, "severity_out_of_range", 0.0, List.of()));
                continue;
            }
            boolean matchesType = def.triggerCircumstanceTypes().isEmpty()
                    || def.triggerCircumstanceTypes().contains(c.typeId());
            if (!matchesType) {
                continue;
            }
            if (!capabilitiesPresent(def)) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, def.id(), c.id(), c.settlementId(),
                        false, "missing_required_capability", 0.0, List.of()));
                continue;
            }
            boolean blockedByPackRules = false;
            for (var packRules : dev.otectus.mcaquests.api.integration.IntegrationContracts.packRulesProviders()) {
                if (!packRules.allowArchetype(null, def.id())) {
                    blockedByPackRules = true;
                    break;
                }
            }
            if (blockedByPackRules) {
                OpportunityTrace.record(new OpportunityTrace.Entry(now, def.id(), c.id(), c.settlementId(),
                        false, "blocked_by_pack_rules", 0.0, List.of()));
                continue;
            }
            candidates.add(def);
        }
        if (candidates.isEmpty()) {
            return 0;
        }
        long seed = server.overworld().getSeed()
                ^ c.id().getMostSignificantBits()
                ^ (now / Math.max(1, DirectorBudget.cycleIntervalTicks()));
        Random rng = new Random(seed);
        int created = 0;
        for (CycleDelegate d : DELEGATES) {
            created += d.onCircumstanceCycle(server, c, candidates, rng, now);
        }
        return created;
    }

    private static boolean capabilitiesPresent(StoryArchetypeDefinition def) {
        for (String cap : def.requiredCapabilities()) {
            int colon = cap.indexOf(':');
            if (colon <= 0) {
                if (CompatRegistry.get().provider(cap)
                        .map(p -> p.status() != dev.otectus.mcaquests.compat.CompatStatus.FULL
                                && p.status() != dev.otectus.mcaquests.compat.CompatStatus.PARTIAL)
                        .orElse(true)) {
                    return false;
                }
            } else {
                String mod = cap.substring(0, colon);
                String capability = cap.substring(colon + 1);
                if (!CompatRegistry.get().has(mod, capability)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void handleEvent(@Nullable MinecraftServer server, NarrativeEvent event) {
        if (server == null) {
            return;
        }
        Optional<NarrativeEventType> typeOpt = NarrativeEventTypes.get(event.typeId());
        if (typeOpt.isEmpty() || !typeOpt.get().opensCircumstanceByDefault()) {
            return;
        }
        // Causal cargo-theft gating (§07): never manufacture theft/broker cases when missingUnits == 0.
        if (event.payload().containsKey("missing_units")) {
            try {
                if (Integer.parseInt(event.payload().get("missing_units")) <= 0) {
                    return;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        ResourceLocation circTypeId = typeOpt.get().defaultCircumstanceType();
        Optional<CircumstanceTypeDefinition> defOpt = CircumstanceTypeRegistry.get(circTypeId);
        CircumstanceCategory cat = defOpt.map(CircumstanceTypeDefinition::category).orElse(typeOpt.get().category());
        CircumstanceScope scope = defOpt.map(CircumstanceTypeDefinition::defaultScope)
                .orElse(event.settlementId().isPresent() ? CircumstanceScope.SETTLEMENT : CircumstanceScope.REGION);
        int severity = defOpt.map(CircumstanceTypeDefinition::defaultSeverity).orElse(45);
        int urgency = defOpt.map(CircumstanceTypeDefinition::defaultUrgency).orElse(40);
        long duration = defOpt.map(CircumstanceTypeDefinition::defaultDurationTicks).orElse(72000L);
        long cooldown = defOpt.map(CircumstanceTypeDefinition::cooldownTicks).orElse(48000L);

        UUID firstNpc = event.actorNpcs().isEmpty() ? null : event.actorNpcs().get(0);
        String extKey = event.payload().getOrDefault("external_key", "");
        CircumstanceManager.OpenSpec spec = new CircumstanceManager.OpenSpec(
                circTypeId,
                cat,
                event.authoritative() ? CircumstanceProvenance.EXTERNAL_SIMULATION : CircumstanceProvenance.GENERATED_NARRATIVE,
                scope,
                event.dimension(),
                event.settlementId(),
                null,
                event.factionId().orElse(null),
                event.pos(),
                severity,
                urgency,
                duration,
                cooldown,
                event.sourceModId(),
                extKey,
                firstNpc);
        CircumstanceManager.openOrUpdate(server, spec).ifPresent(c -> {
            event.actorNpcs().forEach(c::addAffectedNpc);
            CircumstanceSavedData.get(server).markUpdated(c);
        });
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() == null || event.getEntity().level().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!McaCompat.isMcaVillager(entity) || entity.getServer() == null) {
            return;
        }
        MinecraftServer server = entity.getServer();
        long now = server.overworld().getGameTime();
        dev.otectus.mcaquests.narrative.opportunity.OpportunityReconciler
                .reconcileDeceasedReceiver(server, entity.getUUID(), now);
    }

    /** Utility check that an NPC is alive and non-hostile for opportunity/story casting. */
    public static boolean isEligibleCivilianNpc(@Nullable ServerLevel level, @Nullable Entity entity) {
        if (entity == null || !entity.isAlive()) {
            return false;
        }
        if (entity.getTags().contains("mcamobcompat_hostile")) {
            return false;
        }
        return McaCompat.isMcaVillager(entity);
    }

    /** Resets director tick cursors (server stop / test isolation). */
    public static void resetForTest() {
        evaluationCursor = 0;
        lastCycleTick = Long.MIN_VALUE;
        lastAutonomyTick = Long.MIN_VALUE;
        lastMaintenanceTick = Long.MIN_VALUE;
        OpportunityTrace.clear();
        DirectorBudget.reset();
    }
}
