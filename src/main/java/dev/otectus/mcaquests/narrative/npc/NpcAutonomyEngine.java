package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.NpcAutonomyDelegate;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.director.DirectorBudget;
import dev.otectus.mcaquests.narrative.director.NarrativeDirector;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Bounded NPC autonomy coordinator. Prefers {@link NpcAutonomyDelegate} physical execution when a
 * companion mod supports it; otherwise runs deterministic, lightweight abstract off-screen endeavors
 * without ever force-loading chunks or fabricating physical item/death state (MED-13, MED-14).
 */
public final class NpcAutonomyEngine implements NarrativeDirector.CycleDelegate {

    public enum OffscreenTimeMode {
        PAUSE_UNLOADED("pause_unloaded"),
        ELAPSED_CAPPED("elapsed_capped"),
        FULL_REALTIME("full_realtime");

        private final String serializedName;

        OffscreenTimeMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    public enum ConclusionDisposition {
        FAILED,
        PARTIAL_PROGRESS,
        RESOLVED
    }

    public static final NpcAutonomyEngine INSTANCE = new NpcAutonomyEngine();
    private static final Set<String> WARNED_BAD_MODES = ConcurrentHashMap.newKeySet();
    private static boolean bootstrapped;

    private NpcAutonomyEngine() {
    }

    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        NarrativeDirector.registerDelegate(INSTANCE);
    }

    /**
     * Validates {@code offscreenTimeMode} against the three lowercase modes, warning once per bad
     * value and falling back to {@link OffscreenTimeMode#ELAPSED_CAPPED} (MED-13).
     */
    public static OffscreenTimeMode parseOffscreenTimeMode(@Nullable String raw) {
        if (raw != null) {
            for (OffscreenTimeMode mode : OffscreenTimeMode.values()) {
                if (mode.serializedName().equals(raw)) {
                    return mode;
                }
            }
        }
        String key = raw == null ? "<null>" : raw;
        if (WARNED_BAD_MODES.add(key)) {
            McaQuests.LOGGER.warn("[MCA: Quests] Invalid narrative.offscreenTimeMode '{}'; expected "
                    + "'pause_unloaded', 'elapsed_capped', or 'full_realtime'. Using 'elapsed_capped'.", key);
        }
        return OffscreenTimeMode.ELAPSED_CAPPED;
    }

    public static void clearWarningsForTest() {
        WARNED_BAD_MODES.clear();
    }

    @Override
    public int onAutonomyCycle(MinecraftServer server, long now, int budget) {
        if (!McaQuestsConfig.COMMON.enableNpcAutonomy.get() || budget <= 0) {
            return 0;
        }
        int actions = 0;
        NpcAutonomySavedData autonomyData = NpcAutonomySavedData.get(server);
        CircumstanceSavedData circData = CircumstanceSavedData.get(server);
        boolean offscreenEnabled = McaQuestsConfig.COMMON.enableOffscreenSimulation.get();
        OffscreenTimeMode timeMode = parseOffscreenTimeMode(McaQuestsConfig.COMMON.offscreenTimeMode.get());
        long autonomyInterval = Math.max(20L, DirectorBudget.autonomyIntervalTicks());

        // 1. Advance existing endeavors within tick budget.
        for (NpcEndeavor endeavor : autonomyData.active()) {
            if (actions >= budget) {
                break;
            }
            Optional<Circumstance> circOpt = circData.get(endeavor.circumstanceId());
            if (circOpt.isEmpty() || !circOpt.get().isLive()) {
                endeavor.markCompleted(false, now);
                autonomyData.markDirty();
                actions++;
                continue;
            }
            Circumstance circ = circOpt.get();
            boolean anchorLoaded = isAnchorLoadedWithoutLoading(server, circ);
            if (endeavor.advanceSample(now, anchorLoaded, timeMode, offscreenEnabled, autonomyInterval)) {
                autonomyData.markDirty();
            }
            boolean canConclude = endeavor.simulationMode() == SimulationMode.PHYSICAL_DELEGATED
                    || (offscreenEnabled && (timeMode != OffscreenTimeMode.PAUSE_UNLOADED || anchorLoaded));
            if (canConclude && endeavor.isDueAt(now)) {
                concludeEndeavor(server, autonomyData, circData, circ, endeavor, now);
                actions++;
            }
        }

        // 2. Initiate new endeavors for unresolved circumstances eligible for NPC self-help.
        if (actions < budget) {
            List<Circumstance> live = circData.allLive();
            for (Circumstance c : live) {
                if (actions >= budget) {
                    break;
                }
                if (!c.isLive() || autonomyData.hasActiveForCircumstance(c.id())) {
                    continue;
                }
                boolean anchorLoaded = isAnchorLoadedWithoutLoading(server, c);
                if (!canStartAbstractOrPhysical(offscreenEnabled, timeMode, anchorLoaded)) {
                    continue;
                }
                StoryArchetypeDefinition match = findAutonomousArchetype(c, now);
                if (match == null || match.autonomousResolution().isEmpty()) {
                    continue;
                }
                StoryArchetypeDefinition.AutonomyRule rule = match.autonomousResolution().get();
                if (!rule.enabled() || (now - c.createdTick()) < rule.minElapsedTicks()) {
                    continue;
                }
                UUID npcId = !c.affectedNpcs().isEmpty()
                        ? c.affectedNpcs().iterator().next()
                        : UUID.nameUUIDFromBytes((c.id() + ":autonomy").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (autonomyData.hasActiveForNpc(npcId)) {
                    continue;
                }
                SimulationMode mode = tryDelegatePhysically(server, npcId, c, rule)
                        ? SimulationMode.PHYSICAL_DELEGATED
                        : SimulationMode.ABSTRACT_OFFSCREEN;

                long duration = mode == SimulationMode.PHYSICAL_DELEGATED
                        ? Math.max(400L, rule.durationTicks() / 2L)
                        : rule.durationTicks();
                NpcEndeavor endeavor = new NpcEndeavor(
                        UUID.randomUUID(),
                        npcId,
                        c.id(),
                        match.id(),
                        rule.outcomeTag(),
                        mode,
                        c.dimension(),
                        c.settlementId(),
                        now,
                        duration,
                        rule.successChance(),
                        rule.outcomeTag(),
                        rule.severityDelta());
                endeavor.initializeSampling(now, anchorLoaded);
                autonomyData.put(endeavor);
                actions++;
            }
        }
        autonomyData.pruneCompleted();
        return actions;
    }

    private static boolean canStartAbstractOrPhysical(boolean offscreenEnabled,
                                                      OffscreenTimeMode timeMode,
                                                      boolean anchorLoaded) {
        if (!offscreenEnabled) {
            return !IntegrationContracts.autonomyDelegates().isEmpty();
        }
        if (timeMode == OffscreenTimeMode.PAUSE_UNLOADED && !anchorLoaded) {
            return !IntegrationContracts.autonomyDelegates().isEmpty();
        }
        return true;
    }

    private static void concludeEndeavor(MinecraftServer server, NpcAutonomySavedData autonomyData,
                                         CircumstanceSavedData circData, Circumstance c,
                                         NpcEndeavor endeavor, long now) {
        long seed = server.overworld().getSeed() ^ endeavor.endeavorId().getMostSignificantBits() ^ now;
        boolean succeeded = new Random(seed).nextDouble() <= endeavor.successChance();
        ConclusionDisposition disposition = applyEndeavorConclusion(
                c, endeavor, succeeded, now,
                () -> CircumstanceManager.resolve(server, c.id(), endeavor.outcomeTag(), endeavor.npcUuid()),
                () -> circData.markUpdated(c));
        autonomyData.markDirty();

        // MED-14: Publish CIRCUMSTANCE_RESOLVED strictly and ONLY if authoritative resolve succeeded!
        if (disposition == ConclusionDisposition.RESOLVED) {
            NarrativeEventBus.publish(server, NarrativeEvent.builder(NarrativeEventTypes.CIRCUMSTANCE_RESOLVED.id())
                    .sourceModId(McaQuests.MOD_ID)
                    .authoritative(true)
                    .gameTime(now)
                    .dimension(c.dimension())
                    .settlementId(c.settlementId())
                    .addNpc(endeavor.npcUuid())
                    .put("circumstance_id", c.id().toString())
                    .put("resolved_by", "npc_autonomy:" + endeavor.simulationMode().serializedName())
                    .dedupeKey("npc_autonomy:" + endeavor.endeavorId())
                    .build());
        } else if (disposition == ConclusionDisposition.PARTIAL_PROGRESS) {
            NarrativeEventBus.publish(server, NarrativeEvent.builder(NarrativeEventTypes.CIRCUMSTANCE_PROGRESSED.id())
                    .sourceModId(McaQuests.MOD_ID)
                    .authoritative(true)
                    .gameTime(now)
                    .dimension(c.dimension())
                    .settlementId(c.settlementId())
                    .addNpc(endeavor.npcUuid())
                    .put("circumstance_id", c.id().toString())
                    .put("progress", String.valueOf(c.progress()))
                    .put("severity", String.valueOf(c.severity()))
                    .dedupeKey("npc_autonomy_progress:" + endeavor.endeavorId())
                    .build());
        }
    }

    /**
     * Pure outcome decision separating failure, partial progress, and authoritative terminal
     * resolution so {@code CIRCUMSTANCE_RESOLVED} is never published for a still-live circumstance (MED-14).
     */
    public static ConclusionDisposition applyEndeavorConclusion(
            Circumstance c, NpcEndeavor endeavor, boolean succeeded, long now,
            BooleanSupplier authoritativeResolve, Runnable onPartialUpdate) {
        endeavor.markCompleted(succeeded, now);
        if (!succeeded) {
            return ConclusionDisposition.FAILED;
        }
        int sevDelta = -Math.max(15, Math.abs(endeavor.severityDelta()));
        c.applyDelta(50, sevDelta, -10, now);
        if (c.progress() >= 100 || c.severity() <= 15) {
            if (authoritativeResolve.getAsBoolean()) {
                return ConclusionDisposition.RESOLVED;
            }
            return ConclusionDisposition.PARTIAL_PROGRESS;
        }
        onPartialUpdate.run();
        return ConclusionDisposition.PARTIAL_PROGRESS;
    }

    /** Samples loaded state strictly via {@link ServerLevel#isLoaded} without ever loading a chunk. */
    private static boolean isAnchorLoadedWithoutLoading(MinecraftServer server, Circumstance c) {
        if (c.anchorPos() == null) {
            return false;
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, c.dimension()));
        return level != null && level.isLoaded(c.anchorPos());
    }

    private static StoryArchetypeDefinition findAutonomousArchetype(Circumstance c, long now) {
        for (StoryArchetypeDefinition def : StoryArchetypeRegistry.all()) {
            if (!def.enabled() || def.autonomousResolution().isEmpty()) {
                continue;
            }
            if (!def.triggerCircumstanceTypes().isEmpty() && !def.triggerCircumstanceTypes().contains(c.typeId())) {
                continue;
            }
            if (c.severity() < def.minSeverity() || c.severity() > def.maxSeverity()) {
                continue;
            }
            if ((now - c.createdTick()) >= def.autonomousResolution().get().minElapsedTicks()) {
                return def;
            }
        }
        return null;
    }

    private static boolean tryDelegatePhysically(MinecraftServer server, UUID npcUuid,
                                                 Circumstance c, StoryArchetypeDefinition.AutonomyRule rule) {
        for (NpcAutonomyDelegate delegate : IntegrationContracts.autonomyDelegates()) {
            if (delegate.ownsNpc(server, npcUuid)) {
                return delegate.advanceEndeavor(server, npcUuid, c.id(), c.typeId(), rule.outcomeTag()).isPresent();
            }
        }
        return false;
    }
}
