package dev.otectus.mcaquests.api.narrative;

import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventFilter;
import dev.otectus.mcaquests.narrative.event.NarrativeEventType;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.BiFunction;
import java.util.function.BiConsumer;

/**
 * Public server-authoritative API for emergent storytelling: world circumstances, versioned
 * narrative events, dynamic opportunities, historical records, and NPC narrative context.
 *
 * <p>All methods return immutable read-only views and enforce server-thread discipline for mutations.
 */
public final class NarrativeApi {

    private static volatile Function<MinecraftServer, List<OpportunityView>> opportunityQueryHook = s -> List.of();
    private static volatile BiFunction<MinecraftServer, Integer, List<HistoricalRecordView>> historyQueryHook = (s, l) -> List.of();
    private static volatile BiFunction<MinecraftServer, UUID, Optional<NpcProfileView>> npcProfileHook = (s, id) -> Optional.empty();
    private static volatile TriConsumer<ServerPlayer, UUID, String> conversationTopicHook = (p, n, t) -> {};

    @FunctionalInterface
    public interface TriConsumer<A, B, C> {
        void accept(A a, B b, C c);
    }

    private NarrativeApi() {
    }

    /** Internal hook wiring for Milestone II/III engines. */
    public static void wireInternalHooks(
            Function<MinecraftServer, List<OpportunityView>> opps,
            BiFunction<MinecraftServer, Integer, List<HistoricalRecordView>> history,
            BiFunction<MinecraftServer, UUID, Optional<NpcProfileView>> npcProfiles,
            TriConsumer<ServerPlayer, UUID, String> topics) {
        if (opps != null) opportunityQueryHook = opps;
        if (history != null) historyQueryHook = history;
        if (npcProfiles != null) npcProfileHook = npcProfiles;
        if (topics != null) conversationTopicHook = topics;
    }

    public static void registerEventType(ResourceLocation id, int schemaVersion, String category,
                                         long defaultTtlTicks, long dedupeWindowTicks,
                                         boolean persistAcrossReload) {
        CircumstanceCategory cat = parseCategory(category);
        NarrativeEventTypes.register(new NarrativeEventType(
                id, Math.max(1, schemaVersion), cat, defaultTtlTicks, dedupeWindowTicks, persistAcrossReload));
    }

    public static String publishEvent(MinecraftServer server,
                                      ResourceLocation typeId,
                                      String sourceModId,
                                      boolean authoritative,
                                      ResourceLocation dimension,
                                      OptionalInt settlementId,
                                      @Nullable BlockPos pos,
                                      List<UUID> actorNpcs,
                                      List<UUID> subjectPlayers,
                                      Map<String, String> payload,
                                      @Nullable UUID correlationId,
                                      @Nullable UUID causeEventId,
                                      String dedupeKey) {
        requireServerThread(server);
        long now = server.overworld().getGameTime();
        NarrativeEvent.Builder b = NarrativeEvent.builder(typeId)
                .sourceModId(sourceModId)
                .authoritative(authoritative)
                .gameTime(now)
                .dimension(dimension)
                .settlementId(settlementId)
                .pos(pos)
                .correlationId(correlationId)
                .causeEventId(causeEventId)
                .dedupeKey(dedupeKey);
        if (actorNpcs != null) actorNpcs.forEach(b::addNpc);
        if (subjectPlayers != null) subjectPlayers.forEach(b::addPlayer);
        if (payload != null) payload.forEach(b::put);
        return NarrativeEventBus.publish(server, b.build()).name();
    }

    public static void subscribeEvents(ResourceLocation subscriberId, Consumer<NarrativeEventView> listener) {
        NarrativeEventBus.subscribe(subscriberId, NarrativeEventFilter.any(), (server, event) ->
                listener.accept(toView(event)));
    }

    public static void unsubscribeEvents(ResourceLocation subscriberId) {
        NarrativeEventBus.unsubscribe(subscriberId);
    }

    public static List<NarrativeEventView> recentEvents(int limit) {
        List<NarrativeEvent> recent = NarrativeEventBus.recentEvents();
        if (recent.isEmpty() || limit <= 0) return List.of();
        int from = Math.max(0, recent.size() - limit);
        return recent.subList(from, recent.size()).stream().map(NarrativeApi::toView).toList();
    }

    public static Optional<CircumstanceView> openCircumstance(MinecraftServer server,
                                                              ResourceLocation typeId,
                                                              String category,
                                                              String provenance,
                                                              String scope,
                                                              ResourceLocation dimension,
                                                              OptionalInt settlementId,
                                                              int severity,
                                                              int urgency,
                                                              long durationTicks,
                                                              String sourceModId,
                                                              String externalKey,
                                                              @Nullable UUID initialNpcUuid) {
        requireServerThread(server);
        CircumstanceManager.OpenSpec spec = new CircumstanceManager.OpenSpec(
                typeId,
                parseCategory(category),
                parseProvenance(provenance),
                parseScope(scope),
                dimension,
                settlementId,
                null,
                null,
                null,
                severity,
                urgency,
                durationTicks,
                0L,
                sourceModId,
                externalKey,
                initialNpcUuid);
        return CircumstanceManager.openOrUpdate(server, spec).map(NarrativeApi::toView);
    }

    public static boolean resolveCircumstance(MinecraftServer server, UUID circumstanceId,
                                              String outcomeTag, @Nullable UUID resolverId) {
        requireServerThread(server);
        return CircumstanceManager.resolve(server, circumstanceId, outcomeTag, resolverId);
    }

    public static List<CircumstanceView> liveCircumstances(MinecraftServer server) {
        if (server == null) return List.of();
        return CircumstanceSavedData.get(server).allLive().stream().map(NarrativeApi::toView).toList();
    }

    public static List<CircumstanceView> liveCircumstancesForSettlement(MinecraftServer server,
                                                                        ResourceLocation dimension,
                                                                        int settlementId) {
        if (server == null) return List.of();
        return CircumstanceSavedData.get(server)
                .liveForSettlement(dimension, settlementId)
                .stream()
                .map(NarrativeApi::toView)
                .toList();
    }

    public static List<OpportunityView> availableOpportunities(MinecraftServer server) {
        return server == null ? List.of() : Collections.unmodifiableList(opportunityQueryHook.apply(server));
    }

    public static List<HistoricalRecordView> recentHistory(MinecraftServer server, int limit) {
        return server == null ? List.of() : Collections.unmodifiableList(historyQueryHook.apply(server, limit));
    }

    public static Optional<NpcProfileView> npcProfile(MinecraftServer server, UUID npcUuid) {
        return server == null || npcUuid == null ? Optional.empty() : npcProfileHook.apply(server, npcUuid);
    }

    public static void notifyConversationTopic(ServerPlayer player, UUID npcUuid, String topicKey) {
        if (player == null || npcUuid == null || topicKey == null) return;
        requireServerThread(player.getServer());
        conversationTopicHook.accept(player, npcUuid, topicKey);
    }

    private static void requireServerThread(@Nullable MinecraftServer server) {
        if (server == null || !server.isSameThread()) {
            throw new IllegalStateException("NarrativeApi mutations require the server thread");
        }
    }

    private static CircumstanceCategory parseCategory(String raw) {
        for (CircumstanceCategory c : CircumstanceCategory.values()) {
            if (c.serializedName().equalsIgnoreCase(raw)) return c;
        }
        return CircumstanceCategory.CUSTOM;
    }

    private static CircumstanceProvenance parseProvenance(String raw) {
        for (CircumstanceProvenance p : CircumstanceProvenance.values()) {
            if (p.serializedName().equalsIgnoreCase(raw)) return p;
        }
        return CircumstanceProvenance.EXTERNAL_SIMULATION;
    }

    private static CircumstanceScope parseScope(String raw) {
        for (CircumstanceScope s : CircumstanceScope.values()) {
            if (s.serializedName().equalsIgnoreCase(raw)) return s;
        }
        return CircumstanceScope.SETTLEMENT;
    }

    private static CircumstanceView toView(Circumstance c) {
        return new CircumstanceView(
                c.id(), c.typeId(), c.category().serializedName(), c.provenance().serializedName(),
                c.scope().serializedName(), c.status().serializedName(), c.dimension(),
                c.settlementId(), c.factionId(), c.anchorPos(), c.affectedNpcs(),
                c.involvedResources(), c.severity(), c.urgency(), c.stage(), c.progress(),
                c.createdTick(), c.updatedTick(), c.expiresTick(), c.associatedOpportunityIds(),
                c.potentialConsequences(), c.sourceModId(), c.resolvedOutcome());
    }

    private static NarrativeEventView toView(NarrativeEvent e) {
        return new NarrativeEventView(
                e.eventId(), e.typeId(), e.schemaVersion(), e.sourceModId(), e.authoritative(),
                e.gameTime(), e.dimension(), e.settlementId(), e.factionId(), e.pos(),
                e.actorNpcs(), e.subjectPlayers(), e.payload(), e.correlationId(), e.causeEventId());
    }
}
