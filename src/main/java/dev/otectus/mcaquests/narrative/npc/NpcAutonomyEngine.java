package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.NpcAutonomyDelegate;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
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

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Bounded NPC autonomy coordinator. Prefers {@link NpcAutonomyDelegate} physical execution when a
 * companion mod supports it; otherwise runs deterministic, lightweight abstract off-screen endeavors
 * without ever force-loading chunks or fabricating physical item/death state.
 */
public final class NpcAutonomyEngine implements NarrativeDirector.CycleDelegate {

    public static final NpcAutonomyEngine INSTANCE = new NpcAutonomyEngine();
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

    @Override
    public int onAutonomyCycle(MinecraftServer server, long now, int budget) {
        if (!McaQuestsConfig.COMMON.enableNpcAutonomy.get() || budget <= 0) {
            return 0;
        }
        int actions = 0;
        NpcAutonomySavedData autonomyData = NpcAutonomySavedData.get(server);
        CircumstanceSavedData circData = CircumstanceSavedData.get(server);

        // 1. Advance existing due endeavors within tick budget.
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
            if (!shouldProgressOffscreen(server, endeavor.simulationMode(), circOpt.get())) {
                continue;
            }
            if (endeavor.isDueAt(now)) {
                concludeEndeavor(server, autonomyData, circData, circOpt.get(), endeavor, now);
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
                if (!shouldProgressOffscreen(server, SimulationMode.ABSTRACT_OFFSCREEN, c)) {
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
                autonomyData.put(endeavor);
                actions++;
            }
        }
        autonomyData.pruneCompleted();
        return actions;
    }

    private static void concludeEndeavor(MinecraftServer server, NpcAutonomySavedData autonomyData,
                                         CircumstanceSavedData circData, Circumstance c,
                                         NpcEndeavor endeavor, long now) {
        long seed = server.overworld().getSeed() ^ endeavor.endeavorId().getMostSignificantBits() ^ now;
        boolean succeeded = new Random(seed).nextDouble() <= endeavor.successChance();
        endeavor.markCompleted(succeeded, now);
        autonomyData.markDirty();

        if (succeeded) {
            int sevDelta = -Math.max(15, Math.abs(endeavor.severityDelta()));
            c.applyDelta(50, sevDelta, -10, now);
            if (c.progress() >= 100 || c.severity() <= 15) {
                CircumstanceManager.resolve(server, c.id(), endeavor.outcomeTag(), endeavor.npcUuid());
            } else {
                circData.markUpdated(c);
            }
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
        }
    }

    private static boolean shouldProgressOffscreen(MinecraftServer server, SimulationMode mode, Circumstance c) {
        if (mode == SimulationMode.PHYSICAL_DELEGATED) {
            return true;
        }
        if (!McaQuestsConfig.COMMON.enableOffscreenSimulation.get()) {
            return false;
        }
        String timeMode = McaQuestsConfig.COMMON.offscreenTimeMode.get();
        if ("pause_unloaded".equalsIgnoreCase(timeMode)) {
            if (c.anchorPos() == null) {
                return false;
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, c.dimension()));
            return level != null && level.isLoaded(c.anchorPos());
        }
        return true;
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
