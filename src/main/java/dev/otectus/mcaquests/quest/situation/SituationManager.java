package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.TownsteadContentGate;
import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.api.event.SituationResolvedEvent;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.capitals.CapitalsCapability;
import dev.otectus.mcaquests.compat.capitals.CapitalsCompat;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.SituationToastS2CPacket;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.CapitalsQuestRequirements;
import dev.otectus.mcaquests.quest.WeightedPicker;
import dev.otectus.mcaquests.quest.reputation.ReputationService;
import dev.otectus.mcaquests.quest.situation.SituationOutcomes.Outcome;
import dev.otectus.mcaquests.quest.situation.SituationThrottle.Decision;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.situation.state.SituationSavedData;
import dev.otectus.mcaquests.quest.situation.state.SituationStatus;
import dev.otectus.mcaquests.quest.situation.trigger.LowFoodTrigger;
import dev.otectus.mcaquests.quest.situation.trigger.RaidTrigger;
import dev.otectus.mcaquests.quest.template.PlaceholderResolver;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.ProgressionStats;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Opens situations in response to detected {@link TriggerSignal}s (the "Living Village" phase, 0.8.0).
 * It matches a signal against the loaded {@link SituationDefinition}s, picks one deterministically (a
 * per-village/per-day weighted draw), and opens it through the throttle ({@link SituationThrottle}).
 * Opened situations are persisted in {@link SituationSavedData}; everything is server-authoritative.
 *
 * <p>{@link #tryOpen} is split out as a pure-ish core (takes the store + parameters, no server lookups)
 * so the throttle/dedupe/cooldown bookkeeping is unit-testable; later phases (offers, resolution) read
 * the instances this opens.
 */
public final class SituationManager {

    private static final long DAY_LENGTH = 24000L;
    /** Radius (blocks) around a village center within which players are toasted when a situation opens. */
    private static final double NOTIFY_RADIUS = 96.0D;

    private SituationManager() {
    }

    /**
     * True when this situation cannot run without Townstead, so the content switch knows whether it
     * applies. Derived from the typed trigger and offer (IntegrationRequirements) rather than the file's
     * location, so the answer stays right if a definition moves.
     */
    private static boolean readsTownstead(SituationDefinition def) {
        return dev.otectus.mcaquests.quest.IntegrationRequirements.dependsOn(def,
                dev.otectus.mcaquests.quest.IntegrationRequirements.Integration.TOWNSTEAD);
    }

    /** Dispatches a detected signal: matches definitions, picks one, and opens it if the throttle allows. */
    public static void onSignal(MinecraftServer server, TriggerSignal signal) {
        if (!McaQuestsConfig.COMMON.enableSituations.get()) {
            return;
        }
        List<SituationDefinition> matches = SituationRegistry.all().stream()
                .filter(SituationDefinition::enabled)
                .filter(def -> def.trigger().signalType() == signal.type())
                .filter(def -> def.trigger().matches(signal))
                .filter(def -> TownsteadContentGate.allowsSituation(def.id(), readsTownstead(def)))
                .filter(CapitalsQuestRequirements::allowsSituation)
                // Not while the Townstead system the trigger watches, or the offer needs, is switched off (1.8.2).
                .filter(def -> !readsTownstead(def)
                        || dev.otectus.mcaquests.quest.TownsteadFeatureGates.forSituation(def).isEmpty())
                .toList();
        if (matches.isEmpty()) {
            if (signal.type() == SituationSignalType.LOW_FOOD) {
                SituationTrace.event("low_food signal village={} food={} before={} matched no definition",
                        signal.villageId(), signal.magnitude(), signal.signalContext()
                                .flatMap(ctx -> ctx.tierBefore().isPresent()
                                        ? Optional.of(ctx.tierBefore().getAsInt()) : Optional.empty())
                                .map(String::valueOf).orElse("none"));
            }
            return;
        }

        SituationSavedData data = SituationSavedData.get(server);
        ResourceLocation dimension = signal.level() != null
                ? signal.level().dimension().location()
                : net.minecraft.world.level.Level.OVERWORLD.location();
        long now = server.overworld().getGameTime();
        int maxConcurrent = McaQuestsConfig.COMMON.maxConcurrentSituationsPerVillage.get();
        long globalCooldownTicks = McaQuestsConfig.COMMON.situationGlobalCooldownTicks.get();

        // Deterministic per-village/per-day weighted ordering; open the first that clears the throttle.
        long day = Math.floorDiv(now, DAY_LENGTH);
        long seed = ((long) signal.villageId() * 31L + day) * 7L + signal.type().ordinal();
        List<SituationDefinition> order = WeightedPicker.pickMany(matches, def -> def.offer().weight(), seed, matches.size());
        for (SituationDefinition def : order) {
            Optional<SituationInstance> opened = tryOpen(data, def, dimension, signal.villageId(),
                    signal.villagerUuid(), signal.familyRootUuid(), now, maxConcurrent, globalCooldownTicks);
            if (opened.isPresent()) {
                if (signal.type() == SituationSignalType.LOW_FOOD && signal.signalContext()
                        .map(ctx -> ctx.tierBefore().isPresent()).orElse(false)) {
                    opened.get().setEvidence(SituationInstance.EVIDENCE_FOOD_WATCH);
                    data.setDirty();
                }
                SituationTrace.event("opened def={} source={} instance={} dim={} village={} food={} tick={}",
                        def.id(), SituationRegistry.sourceOf(def.id()), opened.get().instanceId(), dimension,
                        signal.villageId(), signal.magnitude(), now);
                dev.otectus.mcaquests.narrative.circumstance.SituationCircumstanceBridge
                        .onSituationOpened(server, opened.get());
                notifyOpened(server, dimension, signal.villageId(), def, opened.get());
                break;
            }
        }
    }

    /** Sends the "village needs help" toast to players near the village when a situation opens. */
    private static void notifyOpened(MinecraftServer server, ResourceLocation dimension, int villageId,
                                     SituationDefinition def, SituationInstance instance) {
        ServerLevel level = levelFor(server, dimension);
        if (!level.dimension().location().equals(dimension)) {
            SituationTrace.event("toast skipped instance={} dimension {} is not loaded", instance.instanceId(), dimension);
            return; // never announce one dimension's village to the players of another
        }
        Optional<BlockPos> center = McaCompat.villageCenter(level, villageId);
        if (center.isEmpty()) {
            SituationTrace.event("toast skipped instance={} village={} has no center", instance.instanceId(), villageId);
            return;
        }
        Component fallback = Component.translatable("mcaquests.situation.generic");
        int sent = 0;
        for (ServerPlayer player : level.players()) {
            if (player.blockPosition().closerThan(center.get(), NOTIFY_RADIUS)) {
                // Resolve per recipient so a {player} token in the situation title renders that player's MCA name.
                Component title = def.offer().titleOr(fallback, PlaceholderResolver.forPlayer(player));
                QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new SituationToastS2CPacket(title, instance.instanceId(), def.id()));
                sent++;
                SituationTrace.event("toast sent instance={} def={} to={} ({}) distance={}",
                        instance.instanceId(), def.id(), player.getGameProfile().getName(), player.getUUID(),
                        (int) Math.sqrt(player.blockPosition().distSqr(center.get())));
            }
        }
        SituationTrace.event("toast packets instance={} def={} village={} center={} sent={}",
                instance.instanceId(), def.id(), villageId, center.get().toShortString(), sent);
    }

    private static ServerLevel levelFor(MinecraftServer server, @Nullable ResourceLocation dimension) {
        if (dimension != null) {
            ServerLevel target = server.getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION, dimension));
            if (target != null) {
                return target;
            }
        }
        return server.overworld();
    }

    /** Convenience overload for a loaded definition in the Overworld; mints a random instance id and seed. */
    public static Optional<SituationInstance> tryOpen(SituationSavedData data, SituationDefinition def, int villageId,
                                                      @Nullable UUID villager, @Nullable UUID familyRoot,
                                                      long now, int maxConcurrent, long globalCooldownTicks) {
        return tryOpen(data, def, net.minecraft.world.level.Level.OVERWORLD.location(), villageId, villager,
                familyRoot, now, maxConcurrent, globalCooldownTicks);
    }

    /** Convenience overload for a loaded definition; mints a random instance id and a per-instance seed. */
    public static Optional<SituationInstance> tryOpen(SituationSavedData data, SituationDefinition def,
                                                      ResourceLocation dimension, int villageId,
                                                      @Nullable UUID villager, @Nullable UUID familyRoot,
                                                      long now, int maxConcurrent, long globalCooldownTicks) {
        UUID instanceId = UUID.randomUUID();
        long seed = instanceId.getMostSignificantBits() ^ instanceId.getLeastSignificantBits();
        return tryOpen(data, def.id(), def.durationTicks(), def.cooldownTicks(), dimension, villageId, villager,
                familyRoot, now, maxConcurrent, globalCooldownTicks, instanceId, seed);
    }

    /** Legacy Overworld overload kept for tests that construct definitions without a dimension. */
    public static Optional<SituationInstance> tryOpen(SituationSavedData data, ResourceLocation defId,
                                                      int durationTicks, int cooldownTicks, int villageId,
                                                      @Nullable UUID villager, @Nullable UUID familyRoot,
                                                      long now, int maxConcurrent, long globalCooldownTicks,
                                                      UUID instanceId, long seed) {
        return tryOpen(data, defId, durationTicks, cooldownTicks, net.minecraft.world.level.Level.OVERWORLD.location(),
                villageId, villager, familyRoot, now, maxConcurrent, globalCooldownTicks, instanceId, seed);
    }

    /**
     * The throttle + open core, in terms of primitives so it is unit-testable without bootstrapping the
     * registry-backed {@link SituationDefinition} codec. Returns the opened instance, or empty when the
     * open was suppressed (an instance of this definition is already open in the village, the per-village
     * concurrency cap is reached, or a per-definition / global cooldown is still active — each logged so
     * caps are never silent). On success it persists the instance and writes both cooldowns.
     */
    public static Optional<SituationInstance> tryOpen(SituationSavedData data, ResourceLocation defId,
                                                      int durationTicks, int cooldownTicks, ResourceLocation dimension,
                                                      int villageId, @Nullable UUID villager, @Nullable UUID familyRoot,
                                                      long now, int maxConcurrent, long globalCooldownTicks,
                                                      UUID instanceId, long seed) {
        ResourceLocation scopeDim = dimension == null
                ? net.minecraft.world.level.Level.OVERWORLD.location() : dimension;
        if (data.hasOpenOfDef(scopeDim, villageId, defId)) {
            McaQuests.LOGGER.debug("[MCA: Quests] Situation '{}' already open in village {} ({}); not re-opening.",
                    defId, villageId, scopeDim);
            SituationTrace.observe("throttle|" + scopeDim + "|" + villageId + "|" + defId, "already_open", now,
                    "open suppressed def={} dim={} village={} reason=already_open tick={}", defId, scopeDim,
                    villageId, now);
            return Optional.empty();
        }
        Decision decision = SituationThrottle.evaluate(
                data.openCountInVillage(scopeDim, villageId), maxConcurrent,
                data.cooldownUntil(scopeDim, villageId, defId),
                data.globalCooldownUntil(scopeDim, villageId), now);
        if (!decision.allowed()) {
            McaQuests.LOGGER.debug("[MCA: Quests] Situation '{}' suppressed in village {} ({}) ({}).",
                    defId, villageId, scopeDim, decision);
            SituationTrace.observe("throttle|" + scopeDim + "|" + villageId + "|" + defId, String.valueOf(decision),
                    now, "open suppressed def={} dim={} village={} throttle={} cooldownUntil={} globalUntil={} tick={}",
                    defId, scopeDim, villageId, decision, data.cooldownUntil(scopeDim, villageId, defId),
                    data.globalCooldownUntil(scopeDim, villageId), now);
            return Optional.empty();
        }

        SituationInstance instance = new SituationInstance(instanceId, defId, scopeDim, villageId, villager,
                familyRoot, now, now + durationTicks, seed, SituationStatus.OPEN);
        data.putInstance(instance);
        data.setCooldownUntil(scopeDim, villageId, defId, now + cooldownTicks);
        data.setGlobalCooldownUntil(scopeDim, villageId, now + globalCooldownTicks);
        McaQuests.LOGGER.info("[MCA: Quests] Opened situation '{}' in village {} ({}) (closes in {} ticks).",
                defId, villageId, scopeDim, durationTicks);
        return Optional.of(instance);
    }

    /** All currently-open situation instances across every village (for commands/debug). */
    public static List<SituationInstance> openInstances(MinecraftServer server) {
        return SituationSavedData.get(server).allInstances().stream()
                .filter(SituationInstance::isOpen)
                .toList();
    }

    // ---------------------------------------------------------------- resolution

    /**
     * Resolves an open situation as a success — the first participant completed its offer quest. Applies
     * the {@code success} outcome (village reputation via {@code ReputationService}, plus hearts to the
     * focal villager) and closes it. Idempotent: a no-op once the situation is gone or already resolved.
     */
    public static void resolveSuccess(MinecraftServer server, UUID instanceId, @Nullable ServerPlayer player) {
        SituationSavedData data = SituationSavedData.get(server);
        data.getInstance(instanceId).filter(SituationInstance::isOpen).ifPresent(instance -> {
            SituationRegistry.get(instance.defId())
                    .ifPresent(def -> applyOutcome(server, instance, def.outcomes().success(), player));
            McaQuests.LOGGER.info("[MCA: Quests] Situation '{}' in village {} resolved: SUCCESS.",
                    instance.defId(), instance.villageId());
            data.removeInstance(instanceId);
            recordSituationSuccess(server, instance);
            postResolved(server, instance, SituationResolvedEvent.Resolution.SUCCESS, player);
        });
    }

    /**
     * ProgressionStats (spec section 11.2): +1 per online participant, keyed by the situation's SOURCE
     * definition id. Success only — failure/cleared resolutions do not count. Inline at this funnel
     * (not an event listener) so it lands the same tick as the resolution itself.
     */
    private static void recordSituationSuccess(MinecraftServer server, SituationInstance instance) {
        for (UUID uuid : instance.participants()) {
            ServerPlayer participant = server.getPlayerList().getPlayer(uuid);
            if (participant != null) {
                QuestCapabilities.get(participant).ifPresent(pdata ->
                        ProgressionStats.increment(pdata.stats().situationSuccesses(), instance.defId(), 1));
            }
        }
    }

    /**
     * Resolves an open situation as a failure — its deadline expired or the condition turned against the
     * village. Applies the {@code failure} outcome (a reputation penalty), fails any still-active offer
     * copies, and closes it.
     */
    public static void resolveFailure(MinecraftServer server, UUID instanceId) {
        SituationSavedData data = SituationSavedData.get(server);
        data.getInstance(instanceId).filter(SituationInstance::isOpen).ifPresent(instance -> {
            if (pauseUnavailableSituation(data, instance, server.overworld().getGameTime())) {
                return;
            }
            SituationRegistry.get(instance.defId())
                    .ifPresent(def -> applyOutcome(server, instance, def.outcomes().failure(), null));
            failOutstandingCopies(server, instanceId);
            data.recordFailure(instanceId, server.overworld().getGameTime());
            McaQuests.LOGGER.info("[MCA: Quests] Situation '{}' in village {} resolved: FAILURE.",
                    instance.defId(), instance.villageId());
            data.removeInstance(instanceId);
            postResolved(server, instance, SituationResolvedEvent.Resolution.FAILURE, null);
        });
    }

    /**
     * Resolves an open situation as cleared — the condition lifted on its own (e.g. the raid ended, food
     * recovered) before anyone acted. Applies the usually-neutral {@code cleared} outcome and closes it,
     * leaving any active offer copies to expire on their own deadline.
     */
    public static void resolveCleared(MinecraftServer server, UUID instanceId) {
        SituationSavedData data = SituationSavedData.get(server);
        data.getInstance(instanceId).filter(SituationInstance::isOpen).ifPresent(instance -> {
            SituationRegistry.get(instance.defId())
                    .ifPresent(def -> applyOutcome(server, instance, def.outcomes().cleared(), null));
            McaQuests.LOGGER.info("[MCA: Quests] Situation '{}' in village {} resolved: CLEARED.",
                    instance.defId(), instance.villageId());
            data.removeInstance(instanceId);
            postResolved(server, instance, SituationResolvedEvent.Resolution.CLEARED, null);
        });
    }

    /**
     * The single funnel through which every resolution posts {@link SituationResolvedEvent} (Risk R1):
     * {@code resolveSuccess}/{@code resolveFailure}/{@code resolveCleared} each call this exactly once,
     * after their outcome has applied and the instance has been removed, so no path double-posts.
     */
    private static void postResolved(MinecraftServer server, SituationInstance instance,
                                     SituationResolvedEvent.Resolution resolution,
                                     @Nullable ServerPlayer resolvingPlayer) {
        dev.otectus.mcaquests.narrative.circumstance.SituationCircumstanceBridge
                .onSituationResolved(server, instance.instanceId(), resolution,
                        resolvingPlayer == null ? null : resolvingPlayer.getUUID());
        MinecraftForge.EVENT_BUS.post(new SituationResolvedEvent(instance.defId(), instance.villageId(), resolution,
                Set.copyOf(instance.participants()), resolvingPlayer));
    }

    /** Periodic maintenance: expire situations past their deadline and clear ones whose condition lifted. */
    public static void tick(MinecraftServer server) {
        if (!McaQuestsConfig.COMMON.enableSituations.get()) {
            return;
        }
        long now = server.overworld().getGameTime();
        SituationSavedData data = SituationSavedData.get(server);
        for (SituationInstance instance : data.allInstances()) {
            if (!instance.isOpen()) {
                continue;
            }
            if (pauseUnavailableSituation(data, instance, now)) {
                continue;
            }
            if (isUnfoundedLegacyFamine(server, instance)) {
                retireUnfounded(server, data, instance);
                continue;
            }
            boolean expired = instance.isExpiredAt(now);
            boolean cleared = !expired && isCleared(server, instance);
            switch (tickDecision(true, expired, cleared)) {
                case EXPIRE -> resolveFailure(server, instance.instanceId());
                case CLEAR -> resolveCleared(server, instance.instanceId());
                case NONE -> { /* still running */ }
            }
        }
    }

    /** Accepted work keeps its shared deadline while Capitals content or a required capability is absent. */
    public static boolean pauseUnavailableSituation(SituationSavedData data, SituationInstance instance,
                                                     long now) {
        // A missing definition the outage ledger tracks is credited from it, including time nobody was
        // online to run this (1.7.0); the live pause below then covers only the other reasons.
        dev.otectus.mcaquests.state.ContentOutageData ledger =
                dev.otectus.mcaquests.state.ContentOutageData.current().orElse(null);
        boolean ledgerTracks = false;
        if (ledger != null) {
            if (instance.creditOutage(ledger, now) > 0L) {
                data.setDirty();
            }
            ledgerTracks = SituationRegistry.get(instance.defId()).isEmpty()
                    && ledger.covers(dev.otectus.mcaquests.state.ContentOutageData.situationKey(instance.defId()));
        }
        if (ledgerTracks) {
            pauseUnavailableSituation(data, instance, now, false);
            return instance.isOpen() && instance.hasActiveParticipants();
        }
        boolean unavailable = instance.hasActiveParticipants() && (instance.needsUnavailableCapability(
                CapitalsCompat.bridge()::has) || SituationRegistry.get(instance.defId())
                .map(def -> CapitalsQuestRequirements.unavailableReason(def.offer().toQuestDefinition(
                        SituationIds.syntheticId(def.id()), def.enabled(), Optional.empty())).isPresent())
                .orElse(CapitalsQuestRequirements.isBundled(instance.defId())
                        // Kept out of the registry because its optional mod is missing: paused, not failed.
                        || dev.otectus.mcaquests.data.UnavailableContent.contains(
                                dev.otectus.mcaquests.data.UnavailableContent.Kind.SITUATION, instance.defId())));
        return pauseUnavailableSituation(data, instance, now, unavailable);
    }

    /** Pure maintenance step, also used to protect direct failure resolution from missing dependencies. */
    public static boolean pauseUnavailableSituation(SituationSavedData data, SituationInstance instance,
                                                    long now, boolean unavailable) {
        boolean suspended = instance.isOpen() && instance.hasActiveParticipants() && unavailable;
        if (instance.updateSuspension(now, suspended)) {
            data.setDirty();
        }
        return suspended;
    }

    /** Persists the resolved requirements of all this player's active copies, or releases their pause claim. */
    public static void refreshParticipantRequirements(ServerPlayer player, UUID instanceId,
                                                       List<ActiveQuest> activeQuests) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        SituationSavedData data = SituationSavedData.get(server);
        data.getInstance(instanceId).filter(SituationInstance::isOpen).ifPresent(instance -> {
            Set<CapitalsCapability> required = EnumSet.noneOf(CapitalsCapability.class);
            boolean found = false;
            for (ActiveQuest active : activeQuests) {
                if (!active.situationInstance().map(instanceId::equals).orElse(false)) {
                    continue;
                }
                found = true;
                QuestDefinitions.resolve(active.questId()).ifPresentOrElse(base ->
                                required.addAll(CapitalsQuestRequirements.requiredCapabilities(active.resolve(base))),
                        () -> required.addAll(instance.participantRequirements(player.getUUID())));
            }
            boolean changed = found ? instance.setParticipantRequirements(player.getUUID(), required)
                    : instance.removeActiveParticipant(player.getUUID());
            if (changed) {
                data.setDirty();
            }
            pauseUnavailableSituation(data, instance, server.overworld().getGameTime());
        });
    }

    /**
     * True for a {@code low_food} situation that a pre-2.0.5 build opened and that the village's storage
     * proves could not have been a famine: it carries no food-watch evidence, and MCA confirms the village
     * has no food store at all (2.0.5). Earlier builds opened these from MCA's tax queue and from partial
     * scans; the fixed detector never opens a famine for a village with nothing to measure.
     */
    static boolean isUnfoundedLegacyFamine(MinecraftServer server, SituationInstance instance) {
        if (!instance.isOpen() || !instance.evidence().isEmpty()) {
            return false;
        }
        Optional<SituationDefinition> def = SituationRegistry.get(instance.defId());
        if (def.isEmpty() || !(def.get().trigger() instanceof LowFoodTrigger)) {
            return false;
        }
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, instance.dimension()));
        if (level == null) {
            return false; // the dimension is not loaded: nothing can be proven
        }
        return isUnfoundedLegacyFamine(instance, McaCompat.readVillageFood(level, instance.villageId()));
    }

    /** The proof step, separated for unit testing. */
    public static boolean isUnfoundedLegacyFamine(SituationInstance instance,
                                                  dev.otectus.mcaquests.compat.VillageFoodReading reading) {
        return instance.isOpen() && instance.evidence().isEmpty()
                && reading.status() == dev.otectus.mcaquests.compat.VillageFoodReading.Status.ABSENT;
    }

    /**
     * Closes a proven-unfounded famine without applying any outcome: no reputation, no hearts, no
     * failure for its participants (2.0.5). Accepted copies run to their own deadline, as for a cleared
     * situation. Idempotent: the instance is gone afterwards, so a second pass finds nothing.
     */
    private static void retireUnfounded(MinecraftServer server, SituationSavedData data, SituationInstance instance) {
        McaQuests.LOGGER.info("[MCA: Quests] Retired pre-2.0.5 situation '{}' ({}) in village {} ({}): the village "
                        + "has no food storage, so it could not have been a famine. No outcome was applied.",
                instance.defId(), instance.instanceId(), instance.villageId(), instance.dimension());
        data.removeInstance(instance.instanceId());
        postResolved(server, instance, SituationResolvedEvent.Resolution.CLEARED, null);
    }

    /** Pure tick state machine, extracted for unit testing. */
    public static TickAction tickDecision(boolean open, boolean expired, boolean cleared) {
        if (!open) {
            return TickAction.NONE;
        }
        if (expired) {
            return TickAction.EXPIRE;
        }
        return cleared ? TickAction.CLEAR : TickAction.NONE;
    }

    /** Whether an open situation's underlying condition has lifted (currently raid-ended / food-recovered). */
    private static boolean isCleared(MinecraftServer server, SituationInstance instance) {
        Optional<SituationDefinition> defOpt = SituationRegistry.get(instance.defId());
        if (defOpt.isEmpty()) {
            return false;
        }
        ServerLevel level = levelFor(server, instance.dimension());
        int villageId = instance.villageId();
        SituationTrigger trigger = defOpt.get().trigger();
        if (trigger instanceof RaidTrigger) {
            return McaCompat.villageCenter(level, villageId)
                    .map(center -> !McaCompat.isRaidActive(level, center))
                    .orElse(false);
        }
        if (trigger instanceof LowFoodTrigger lowFood) {
            OptionalInt food = McaCompat.getVillageFoodCount(level, villageId);
            return food.isPresent() && food.getAsInt() > lowFood.threshold();
        }
        return false;
    }

    /**
     * Applies one resolution's reputation and hearts to whoever earned them.
     *
     * <p>Both are per-player: MCA's hearts are a relationship between one villager and one player, and
     * §29.5 says a situation's standing goes to whoever resolved it rather than to everyone nearby or to
     * an anonymous village total.
     *
     * <p>What that reasoning got wrong was the <em>failure</em> case. {@code resolveFailure} and
     * {@code resolveCleared} passed a literal {@code null} player and both branches here required one, so
     * every {@code "failure": {"reputation": -10}} a datapack wrote was parsed and silently discarded —
     * including in the shipped pack. But a situation that expires has people who signed up for it and did
     * not finish: the participants. They are who the penalty is for.
     */
    private static void applyOutcome(MinecraftServer server, SituationInstance instance, Outcome outcome,
                                     @Nullable ServerPlayer player) {
        ServerLevel level = levelFor(server, instance.dimension());
        for (ServerPlayer recipient : recipients(server, instance, player)) {
            if (outcome.reputation() != 0) {
                var community = dev.otectus.mcaquests.quest.reputation.QuestReputation
                        .inLevel(level, instance.villageId());
                dev.otectus.mcaquests.quest.reputation.QuestReputation.award(
                        dev.otectus.mcaquests.compat.ReputationAward
                                .builder(server, recipient.getUUID(), community.dimension(),
                                        community.villageId(),
                                        dev.otectus.mcaquests.quest.reputation.QuestReputation.SOURCE)
                                .delta(outcome.reputation())
                                .incident(dev.otectus.mcaquests.quest.reputation.QuestReputationBlock
                                        .Incidents.SITUATION_RESOLVED)
                                .dedupeKey(dev.otectus.mcaquests.quest.reputation.ReputationDedupe
                                        .situation(instance.instanceId(), recipient.getUUID(),
                                                outcome.reputation() >= 0 ? "success" : "failure"))
                                .context("source_title", instance.defId().getPath())
                                .build());
            }
            if (outcome.hearts() != 0) {
                instance.villagerUuid().ifPresent(uuid ->
                        McaCompat.awardHearts(level, uuid, recipient, outcome.hearts()));
            }
        }
    }

    /**
     * Who an outcome lands on: the player who resolved it if there is one, otherwise everyone who took
     * part and is online to receive it.
     *
     * <p>Offline participants are skipped rather than banked. Reputation and hearts both need a live
     * player object, and a penalty delivered days later, out of context, would be worse than one missed.
     */
    private static List<ServerPlayer> recipients(MinecraftServer server, SituationInstance instance,
                                                 @Nullable ServerPlayer player) {
        if (player != null) {
            return List.of(player);
        }
        List<ServerPlayer> online = new ArrayList<>();
        for (UUID uuid : instance.participants()) {
            ServerPlayer participant = server.getPlayerList().getPlayer(uuid);
            if (participant != null) {
                online.add(participant);
            }
        }
        return online;
    }

    /**
     * Fails, at login, the copies of situations that failed while this player was offline (1.7.0) —
     * exactly what {@link #failOutstandingCopies} did to the copies of participants who were online, so the
     * two cannot end up with different outcomes for one shared situation. A situation that succeeded or
     * cleared leaves copies to their own deadlines, online or not, and is not touched here.
     */
    public static void reconcileFailedCopies(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        SituationSavedData situations = SituationSavedData.get(server);
        QuestCapabilities.get(player).ifPresent(data -> {
            List<ActiveQuest> toFail = new ArrayList<>();
            for (ActiveQuest active : data.active()) {
                active.situationInstance()
                        .filter(id -> situations.getInstance(id).filter(SituationInstance::isOpen).isEmpty())
                        .filter(situations::failed)
                        .ifPresent(id -> toFail.add(active));
            }
            for (ActiveQuest active : toFail) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                        QuestManager.failQuest(player, active, active.resolve(base),
                                QuestFailedEvent.Reason.SITUATION_CLOSED, null, data));
            }
        });
    }

    private static void failOutstandingCopies(MinecraftServer server, UUID instanceId) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestCapabilities.get(player).ifPresent(data -> {
                List<ActiveQuest> toFail = new ArrayList<>();
                for (ActiveQuest active : data.active()) {
                    if (active.situationInstance().map(instanceId::equals).orElse(false)) {
                        toFail.add(active);
                    }
                }
                for (ActiveQuest active : toFail) {
                    QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                            QuestManager.failQuest(player, active, active.resolve(base),
                                    QuestFailedEvent.Reason.SITUATION_CLOSED, null, data));
                }
            });
        }
    }

    /** Outcome of a maintenance tick for one open situation. */
    public enum TickAction {
        NONE,
        EXPIRE,
        CLEAR
    }
}
