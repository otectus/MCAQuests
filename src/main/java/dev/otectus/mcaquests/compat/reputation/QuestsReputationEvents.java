package dev.otectus.mcaquests.compat.reputation;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.ReputationTierReachedEvent;
import dev.otectus.mcaquests.api.event.TitleGrantedEvent;
import dev.otectus.mcaquests.compat.ReputationBridge;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.quest.title.TitleScope;
import dev.otectus.mcareputation.api.McaReputationApi;
import dev.otectus.mcareputation.api.ReputationIncidentView;
import dev.otectus.mcareputation.api.event.ReputationChangedEvent;
import dev.otectus.mcareputation.api.event.ReputationIncidentCreatedEvent;
import dev.otectus.mcareputation.api.event.ReputationIncidentResolvedEvent;
import dev.otectus.mcareputation.api.event.ReputationTierChangedEvent;
import dev.otectus.mcareputation.api.event.ReputationTitleGrantedEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.OptionalInt;

/**
 * Registers Quests' side of the MCA: Reputation integration and translates Reputation's events back
 * into the ones Quests has always published (spec §29.8).
 *
 * <p><b>Only ever loaded when Reputation is present</b> — {@link dev.otectus.mcaquests.compat.ReputationBridge}
 * registers this class on the event bus after the mod-present check, never at class-init time. That is
 * why it can name {@code mcareputation} types freely.
 *
 * <h2>Event translation, exactly once</h2>
 *
 * <p>Other mods and title-chain quests already listen for {@link ReputationTierReachedEvent} and
 * {@link TitleGrantedEvent}. Those consumers must keep working when standing moves to Reputation, so
 * each canonical event is re-posted in Quests' vocabulary.
 *
 * <p>There is no double-post risk, and the reason is structural rather than a guard: with Reputation
 * installed, Quests' own {@code LegacyReputationBackend} — the only thing that posts those events
 * natively — is not in use at all. Exactly one of the two paths is ever live.
 *
 * <p>Only the <em>first time</em> a tier is reached is translated. Quests'
 * {@code ReputationTierReachedEvent} has always meant "a new best with this village", and firing it on
 * every oscillation across a threshold would change what existing listeners believe it means.
 */
public final class QuestsReputationEvents {

    private static QuestsReputationMirror mirror;
    private static QuestsLegacyImportProvider importProvider;

    private QuestsReputationEvents() {
    }

    /** Called by the bridge once the backend has been chosen. */
    public static void register() {
        MinecraftForge.EVENT_BUS.register(QuestsReputationEvents.class);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        if (!ReputationBridge.isCanonical()) return;
        releaseRegistrations();
        MinecraftServer server = event.getServer();
        try {
            mirror = new QuestsReputationMirror(server);
            McaReputationApi.registerMirror(mirror);

            importProvider = new QuestsLegacyImportProvider();
            McaReputationApi.registerImportProvider(importProvider);

            McaQuests.LOGGER.info("[MCA: Quests] registered the fallback mirror and the legacy "
                    + "reputation import provider with MCA: Reputation.");
        } catch (Throwable t) {
            McaQuests.LOGGER.error("[MCA: Quests] could not register with MCA: Reputation; standing will "
                    + "still work, but Quests' fallback copy will not be kept up to date.", t);
        }
    }

    /** Unregisters on shutdown so a second world in the same JVM does not mirror into the first. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        releaseRegistrations();
        // Readiness is per world: the next one may load different packs, and a cached "profiles are
        // live" from the world just closed would answer for content no longer published (§14.4).
        CanonicalReputationBackend.forgetCapabilities();
    }

    /**
     * Drops the cached capability snapshot on every datapack reload.
     *
     * <p>Reputation advertises its five profile features only while profile content is actually
     * published, so a reload can switch them on or off. Nothing is re-probed here — the next question
     * probes lazily, which is also why this does not care whether it runs before or after
     * Reputation's own reload listener.
     */
    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        CanonicalReputationBackend.forgetCapabilities();
    }

    private static void releaseRegistrations() {
        try {
            if (mirror != null) {
                mirror.close();
                McaReputationApi.unregisterMirror(mirror);
                mirror = null;
            }
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] failed to unregister the Reputation mirror", t);
        }
        try {
            if (importProvider != null) {
                McaReputationApi.unregisterImportProvider(importProvider);
                importProvider = null;
            }
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] failed to unregister the Reputation import provider", t);
        }
    }

    @SubscribeEvent
    public static void onTierChanged(ReputationTierChangedEvent event) {
        if (!ReputationBridge.isCanonical() || !event.upward() || !event.firstTime()) {
            return;
        }
        try {
            MinecraftForge.EVENT_BUS.post(new ReputationTierReachedEvent(
                    event.player().orElse(null),
                    event.community().villageId(),
                    // Quests' event carries its own ladder id; the canonical ladder is the same
                    // ladder under a different namespace (see ReputationTiers' alias), so consumers
                    // that compare against mcaquests:default keep matching.
                    dev.otectus.mcaquests.quest.reputation.ReputationTiers.DEFAULT_ID,
                    event.newTierId(),
                    event.newIndex()));
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] could not translate a tier change into the legacy "
                    + "Quests event", t);
        }
    }

    @SubscribeEvent
    public static void onTitleGranted(ReputationTitleGrantedEvent event) {
        if (!ReputationBridge.isCanonical()) return;
        try {
            event.player().ifPresent(player -> MinecraftForge.EVENT_BUS.post(new TitleGrantedEvent(
                    player,
                    event.title(),
                    event.scope() == dev.otectus.mcareputation.reputation.TitleScope.GLOBAL
                            ? TitleScope.GLOBAL
                            : TitleScope.VILLAGE,
                    event.communityOrEmpty()
                            .map(community -> java.util.OptionalInt.of(community.villageId()))
                            .orElseGet(java.util.OptionalInt::empty))));
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] could not translate a title grant into the legacy "
                    + "Quests event", t);
        }
    }

    @SubscribeEvent
    public static void onIncidentCreated(ReputationIncidentCreatedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.incident() == null) return;
        ReputationIncidentView inc = event.incident();
        NarrativeEvent.Builder b = NarrativeEvent.builder(NarrativeEventTypes.RELATIONSHIP_CHANGED.id())
                .sourceModId("mcareputation")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(inc.community().dimension())
                .settlementId(OptionalInt.of(inc.community().villageId()))
                .addPlayer(event.playerId())
                .put("incident_id", inc.id().toString())
                .put("incident_type", inc.type().toString())
                .put("delta", String.valueOf(inc.baseDelta()))
                .dedupeKey("rep_inc_new:" + inc.id());
        inc.witnesses().forEach(b::addNpc);
        NarrativeEventBus.publish(server, b.build());
    }

    @SubscribeEvent
    public static void onIncidentResolved(ReputationIncidentResolvedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.incident() == null) return;
        ReputationIncidentView inc = event.incident();
        NarrativeEventBus.publish(server, NarrativeEvent.builder(NarrativeEventTypes.CIRCUMSTANCE_RESOLVED.id())
                .sourceModId("mcareputation")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(inc.community().dimension())
                .settlementId(OptionalInt.of(inc.community().villageId()))
                .addPlayer(event.playerId())
                .put("incident_id", inc.id().toString())
                .put("new_status", event.newStatus().name())
                .dedupeKey("rep_inc_res:" + inc.id() + ":" + event.newStatus().name())
                .build());
    }

    @SubscribeEvent
    public static void onReputationChanged(ReputationChangedEvent event) {
        if (event.quiet() || Math.abs(event.delta()) < 5) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        NarrativeEventBus.publish(server, NarrativeEvent.builder(NarrativeEventTypes.RELATIONSHIP_CHANGED.id())
                .sourceModId("mcareputation")
                .authoritative(true)
                .gameTime(server.overworld().getGameTime())
                .dimension(event.community().dimension())
                .settlementId(OptionalInt.of(event.community().villageId()))
                .addPlayer(event.playerId())
                .put("old_score", String.valueOf(event.oldScore()))
                .put("new_score", String.valueOf(event.newScore()))
                .dedupeKey("rep_chg:" + event.playerId() + ":" + event.community().villageId() + ":" + event.newScore())
                .build());
    }
}
