package dev.otectus.mcaquests.compat.crime;

import dev.otectus.mcacrime.api.event.BountyResolvedEvent;
import dev.otectus.mcacrime.api.event.CrimeCommittedEvent;
import dev.otectus.mcacrime.api.event.CrimeRecordResolvedEvent;
import dev.otectus.mcacrime.api.event.CrimeWitnessedEvent;
import dev.otectus.mcacrime.api.event.EntityKidnappedEvent;
import dev.otectus.mcacrime.api.event.NpcCrimeCommittedEvent;
import dev.otectus.mcacrime.api.event.PlayerJailedEvent;
import dev.otectus.mcacrime.api.event.PlayerReleasedFromJailEvent;
import dev.otectus.mcacrime.api.event.WantedStatusChangedEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.OptionalInt;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the set of players MCA: Crime has jailed this session, so the once-a-second progress pass
 * can ask cheaply. Registered on {@code MinecraftForge.EVENT_BUS} <b>only</b> from
 * {@link QuestsCrimeCompat#register()}, never as an {@code @Mod.EventBusSubscriber}, which would put
 * {@code dev.otectus.mcacrime.*} on the classpath of an install that has no Crime.
 */
public final class QuestsCrimeEvents {

    private static final Set<UUID> JAILED = ConcurrentHashMap.newKeySet();

    static boolean isJailed(UUID player) {
        return JAILED.contains(player);
    }

    @SubscribeEvent
    public void onJailed(PlayerJailedEvent event) {
        if (event.getPlayer() != null) {
            JAILED.add(event.getPlayer().getUUID());
        }
    }

    @SubscribeEvent
    public void onReleased(PlayerReleasedFromJailEvent event) {
        if (event.getPlayer() != null) {
            JAILED.remove(event.getPlayer().getUUID());
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // Dropped, not kept: the sentence read in QuestsCrimeCompat is the durable answer on relog.
        JAILED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        JAILED.clear();
    }

    @SubscribeEvent
    public void onCrimeCommitted(CrimeCommittedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ResourceLocation dim = event.getCommunity().map(c -> c.dimension()).orElse(Level.OVERWORLD.location());
        OptionalInt village = event.getCommunity().map(c -> OptionalInt.of(c.villageId())).orElse(OptionalInt.empty());
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CRIME_COMMITTED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(dim)
                .settlementId(village)
                .put("crime_type", event.getCrimeType().toString())
                .put("record_id", String.valueOf(event.getRecordId()))
                .put("witnessed", String.valueOf(event.isWitnessed()))
                .dedupeKey("crime_commit:" + event.getRecordId());
        if (event.getPlayer() != null) b.addPlayer(event.getPlayer().getUUID());
        if (event.getVictim() != null) b.addNpc(event.getVictim());
        event.getWitnessIds().forEach(b::addNpc);
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public void onCrimeWitnessed(CrimeWitnessedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CRIME_COMMITTED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(Level.OVERWORLD.location())
                .put("crime_type", event.getCrimeType().toString())
                .put("witness_count", String.valueOf(event.getWitnessCount()))
                .dedupeKey("crime_witness:" + event.getCrimeType() + ":" + event.getVictim() + ":"
                        + (server.overworld().getGameTime() / 20L));
        if (event.getPlayer() != null) b.addPlayer(event.getPlayer().getUUID());
        if (event.getVictim() != null) b.addNpc(event.getVictim());
        event.getWitnessIds().forEach(b::addNpc);
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public void onCrimeResolved(CrimeRecordResolvedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.getAfter() == null) return;
        var after = event.getAfter();
        ResourceLocation dim = after.community().map(c -> c.dimension()).orElse(Level.OVERWORLD.location());
        OptionalInt village = after.community().map(c -> OptionalInt.of(c.villageId())).orElse(OptionalInt.empty());
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CRIMINAL_APPREHENDED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(dim)
                .settlementId(village)
                .put("record_id", after.id().toString())
                .put("resolution", after.resolution().name())
                .dedupeKey("crime_resolved:" + after.id() + ":" + after.resolutionRevision());
        if (event.getPlayer() != null) b.addPlayer(event.getPlayer().getUUID());
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public void onBountyResolved(BountyResolvedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.getResolution() == null) return;
        var res = event.getResolution();
        NarrativeEventBus.publish(server, NarrativeEvent.builder(NarrativeEventTypes.CRIMINAL_APPREHENDED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(Level.OVERWORLD.location())
                .addPlayer(res.claimant())
                .put("bounty_target", res.target().toString())
                .put("resolution_type", res.resolutionType().name())
                .dedupeKey("bounty_res:" + res.target() + ":" + (server.overworld().getGameTime() / 20L))
                .build());
    }

    @SubscribeEvent
    public void onWantedChanged(WantedStatusChangedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.getPlayer() == null) return;
        NarrativeEventBus.publish(server, NarrativeEvent.builder(
                        event.isWanted() ? NarrativeEventTypes.CRIME_COMMITTED.id()
                                : NarrativeEventTypes.CRIMINAL_APPREHENDED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(event.getPlayer().level().dimension().location())
                .addPlayer(event.getPlayer().getUUID())
                .put("wanted", String.valueOf(event.isWanted()))
                .put("heat", String.valueOf(event.getHeat()))
                .dedupeKey("wanted:" + event.getPlayer().getUUID() + ":" + event.isWanted())
                .build());
    }

    @SubscribeEvent
    public void onNpcCrime(NpcCrimeCommittedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CRIME_COMMITTED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(Level.OVERWORLD.location())
                .put("crime_id", String.valueOf(event.getCrimeId()))
                .put("record_id", String.valueOf(event.getRecordId()))
                .dedupeKey("npc_crime:" + event.getRecordId());
        if (event.getOffender() != null) b.addNpc(event.getOffender());
        if (event.getVictim() != null) b.addNpc(event.getVictim());
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public void onKidnapped(EntityKidnappedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.CRIME_COMMITTED.id())
                .sourceModId("mcacrime")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(Level.OVERWORLD.location())
                .put("restraint", event.getRestraint().name())
                .dedupeKey("kidnap:" + event.getCaptive() + ":" + (server.overworld().getGameTime() / 20L));
        if (!event.isCaptivePlayer() && event.getCaptive() != null) b.addNpc(event.getCaptive());
        if (event.getCaptorPlayer() != null) b.addPlayer(event.getCaptorPlayer().getUUID());
        NarrativeEventBus.publish(server, b.build());
    }
}
