package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.graph.ActiveGraphState;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import dev.otectus.mcaquests.narrative.history.HistoricalRecord;
import dev.otectus.mcaquests.narrative.history.WorldHistorySavedData;
import dev.otectus.mcaquests.narrative.opportunity.OpportunitySavedData;
import dev.otectus.mcaquests.narrative.opportunity.QuestOpportunity;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChoiceEntry;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.ChronicleSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.CircumstanceSummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.OpportunitySummary;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket.PendingQuestChoices;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.reputation.QuestReputation;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Builds and dispatches bounded server-authoritative {@link S2CSyncWorldAffairsPacket} snapshots to
 * connected players without leaking hidden graph outcomes or flooding distant world events.
 */
public final class WorldAffairsSync {

    private static final int MAX_CIRCUMSTANCES = 32;
    private static final int MAX_OPPORTUNITIES = 48;
    private static final int MAX_CHRONICLE = 48;
    private static final long FLUSH_BUDGET_NS = 4_000_000L;

    /** Coalesced per-player dirty queue flushed at most once per player per server tick (MED-07, HV-03). */
    private static final Set<UUID> DIRTY_PLAYERS = new LinkedHashSet<>();

    private WorldAffairsSync() {
    }

    /** Marks one player for a coalesced world-affairs snapshot on the current tick's end flush. */
    public static void markDirty(@javax.annotation.Nullable ServerPlayer player) {
        if (player != null) {
            markDirty(player.getUUID());
        }
    }

    /** Marks one player UUID for a coalesced world-affairs snapshot on the current tick's end flush. */
    public static void markDirty(@javax.annotation.Nullable UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (DIRTY_PLAYERS) {
            if (!DIRTY_PLAYERS.add(playerId)) {
                dev.otectus.mcaquests.debug.PerfTelemetry.recordWorldAffairsCoalesced();
            }
        }
    }

    /** Marks all currently connected players dirty (used after reloads and shared opportunity state changes). */
    public static void markAllDirty(@javax.annotation.Nullable MinecraftServer server) {
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        synchronized (DIRTY_PLAYERS) {
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (!DIRTY_PLAYERS.add(online.getUUID())) {
                    dev.otectus.mcaquests.debug.PerfTelemetry.recordWorldAffairsCoalesced();
                }
            }
        }
    }

    /** Clears pending dirty work for a disconnected player. */
    public static void clearPlayer(@javax.annotation.Nullable UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (DIRTY_PLAYERS) {
            DIRTY_PLAYERS.remove(playerId);
        }
    }

    /** Clears all queued dirty markers on server stop/restart. */
    public static void clearSessionState() {
        synchronized (DIRTY_PLAYERS) {
            DIRTY_PLAYERS.clear();
        }
    }

    /** Number of players currently awaiting a coalesced world-affairs flush. */
    public static int pendingDirtyCount() {
        synchronized (DIRTY_PLAYERS) {
            return DIRTY_PLAYERS.size();
        }
    }

    /**
     * Flushes queued dirty players once per server tick, bounded by a fairness time budget so a
     * burst of logins or reloads cannot stall a tick. Remaining players carry over cleanly.
     */
    public static void flushDirty(@javax.annotation.Nullable MinecraftServer server) {
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        int pending = pendingDirtyCount();
        if (pending == 0) {
            return;
        }
        long started = System.nanoTime();
        for (int i = 0; i < pending; i++) {
            if (i > 0 && System.nanoTime() - started >= FLUSH_BUDGET_NS) {
                break;
            }
            UUID nextId;
            synchronized (DIRTY_PLAYERS) {
                var it = DIRTY_PLAYERS.iterator();
                if (!it.hasNext()) {
                    break;
                }
                nextId = it.next();
                it.remove();
            }
            ServerPlayer player = server.getPlayerList().getPlayer(nextId);
            if (player != null && !player.isRemoved()) {
                sendNow(server, player);
            }
        }
    }

    /** Sends a full replacement snapshot immediately (e.g. login) and clears any queued dirty mark. */
    public static void sendTo(ServerPlayer player) {
        if (player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        clearPlayer(player.getUUID());
        sendNow(server, player);
    }

    private static void sendNow(MinecraftServer server, ServerPlayer player) {
        long t0 = dev.otectus.mcaquests.debug.PerfTelemetry.startTimer();
        S2CSyncWorldAffairsPacket snapshot = buildSnapshot(server, player);
        dev.otectus.mcaquests.debug.PerfTelemetry.recordWorldAffairsBuild(t0);
        QuestNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with(() -> player),
                snapshot);
    }

    public static S2CSyncWorldAffairsPacket buildSnapshot(MinecraftServer server, ServerPlayer player) {
        ResourceLocation playerDim = player.level().dimension().location();
        Set<Integer> knownSettlements = new LinkedHashSet<>(
                QuestReputation.villageScores(server, player.getUUID(), playerDim).keySet());
        if (player.level() instanceof ServerLevel sl) {
            QuestReputation.resolveNearest(sl, player.blockPosition(), 256)
                    .ifPresent(c -> knownSettlements.add(c.villageId()));
        }

        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data != null) {
            for (ActiveQuest aq : data.active()) {
                aq.villageId().ifPresent(knownSettlements::add);
            }
        }

        CircumstanceSavedData circData = CircumstanceSavedData.get(server);
        Map<UUID, Circumstance> circById = new HashMap<>();
        List<Circumstance> rankedCircs = circData.allLive().stream()
                .filter(c -> c.dimension().equals(playerDim)
                        || (c.settlementId().isPresent() && knownSettlements.contains(c.settlementId().getAsInt()))
                        || knownSettlements.isEmpty())
                .sorted(Comparator.<Circumstance>comparingInt(c ->
                                c.settlementId().isPresent() && knownSettlements.contains(c.settlementId().getAsInt()) ? 0 : 1)
                        .thenComparingInt(c -> -(c.urgency() + c.severity())))
                .limit(MAX_CIRCUMSTANCES)
                .toList();

        List<CircumstanceSummary> circSummaries = new ArrayList<>(rankedCircs.size());
        for (Circumstance c : rankedCircs) {
            circById.put(c.id(), c);
            Optional<CircumstanceTypeDefinition> typeDef = CircumstanceTypeRegistry.get(c.typeId());
            Component title = Component.translatable(typeDef.map(CircumstanceTypeDefinition::resolvedTitleKey)
                    .orElse("mcaquests.circumstance." + c.typeId().getNamespace() + "." + c.typeId().getPath().replace('/', '.')));
            Component desc = Component.translatable(typeDef.map(CircumstanceTypeDefinition::resolvedDescriptionKey)
                    .orElse("mcaquests.circumstance." + c.typeId().getNamespace() + "." + c.typeId().getPath().replace('/', '.') + ".desc"));
            circSummaries.add(new CircumstanceSummary(
                    c.id(),
                    c.typeId(),
                    c.category().serializedName(),
                    c.status().serializedName(),
                    c.dimension(),
                    c.settlementId().orElse(-1),
                    settlementName(server, c.dimension(), c.settlementId()),
                    c.severity(),
                    c.urgency(),
                    c.stage(),
                    title,
                    desc));
        }

        long now = server.overworld().getGameTime();
        OpportunitySavedData oppData = OpportunitySavedData.get(server);
        List<QuestOpportunity> rankedOpps = oppData.allLive().stream()
                .filter(o -> o.discoveryChannel().surfacesInOpportunitiesBoard())
                .filter(o -> !o.isExpired(now) || o.claimedByPlayers().contains(player.getUUID()))
                .filter(o -> circData.get(o.circumstanceId()).map(c -> c.status().isLive()).orElse(false))
                .filter(o -> o.dimension().equals(playerDim)
                        || o.claimedByPlayers().contains(player.getUUID())
                        || (o.settlementId().isPresent() && knownSettlements.contains(o.settlementId().getAsInt())))
                .sorted(Comparator.<QuestOpportunity>comparingInt(o -> o.claimedByPlayers().contains(player.getUUID()) ? 0 : 1)
                        .thenComparingInt(o -> -(o.urgency() + o.priority() * 10)))
                .limit(MAX_OPPORTUNITIES)
                .toList();

        List<OpportunitySummary> oppSummaries = new ArrayList<>(rankedOpps.size());
        for (QuestOpportunity o : rankedOpps) {
            Circumstance parent = circById.getOrDefault(o.circumstanceId(),
                    circData.get(o.circumstanceId()).orElse(null));
            Component title = QuestDefinitions.resolve(o.questDefinitionId())
                    .map(def -> def.title(dev.otectus.mcaquests.quest.template.PlaceholderResolver
                            .forPlayerName(player.getScoreboardName())))
                    .orElseGet(() -> Component.literal(o.questDefinitionId().toString()));
            Component contextLine;
            if (parent != null) {
                Optional<CircumstanceTypeDefinition> ct = CircumstanceTypeRegistry.get(parent.typeId());
                Component parentTitle = Component.translatable(ct.map(CircumstanceTypeDefinition::resolvedTitleKey)
                        .orElse("mcaquests.circumstance." + parent.typeId().getNamespace() + "." + parent.typeId().getPath().replace('/', '.')));
                contextLine = Component.translatable("mcaquests.ui.opportunity.why", parentTitle);
            } else {
                contextLine = Component.translatable("mcaquests.ui.opportunity.standalone");
            }
            dev.otectus.mcaquests.quest.OpportunityEligibility.Evaluation eval = data != null
                    ? dev.otectus.mcaquests.quest.OpportunityEligibility.evaluateBoard(server, player, data, o, o.revision())
                    : dev.otectus.mcaquests.quest.OpportunityEligibility.Evaluation.deny(
                            dev.otectus.mcaquests.quest.OpportunityEligibility.Source.BOARD, o,
                            "mcaquests.ui.recovery.unknown", "missing_data", false);
            oppSummaries.add(new OpportunitySummary(
                    o.opportunityId(),
                    o.circumstanceId(),
                    o.questDefinitionId(),
                    title,
                    contextLine,
                    o.ownership().serializedName(),
                    o.discoveryChannel().serializedName(),
                    o.informalInvitation(),
                    o.status().serializedName(),
                    o.dimension(),
                    o.settlementId().orElse(-1),
                    settlementName(server, o.dimension(), o.settlementId()),
                    o.urgency(),
                    o.expiresTick(),
                    o.claimedByPlayers().contains(player.getUUID()),
                    o.claimedByPlayers().size(),
                    o.maxParticipants(),
                    o.revision(),
                    eval.eligible(),
                    eval.eligible() ? "" : dev.otectus.mcaquests.quest.RecoveryReasons.sanitizeBareKey(eval.reasonKey())));
        }

        List<PendingQuestChoices> pendingChoices = new ArrayList<>();
        if (data != null) {
            for (ActiveQuest aq : data.active()) {
                ActiveGraphState gs = aq.graphState();
                if (gs == null || gs.choiceAnswered() || aq.isGraphQuarantined() || aq.rewardClaimed()) {
                    continue;
                }
                Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(aq.questId());
                if (defOpt.isEmpty()) {
                    continue;
                }
                Optional<QuestGraphDefinition> graphOpt = defOpt.get().narrativeMeta().flatMap(QuestNarrativeMeta::graph);
                if (graphOpt.isEmpty()) {
                    continue;
                }
                Optional<QuestGraphNode> nodeOpt = graphOpt.get().node(gs.currentNodeId());
                if (nodeOpt.isEmpty() || nodeOpt.get().choices().isEmpty()) {
                    continue;
                }
                Entity giver = QuestManager.resolveGiver(player, aq);
                QuestContext qCtx = new QuestContext(player, giver != null ? giver : player, data, aq.questId());
                List<ChoiceEntry> choiceEntries = new ArrayList<>();
                for (NarrativeChoice ch : nodeOpt.get().choices()) {
                    boolean avail = true;
                    Component unavailable = Component.empty();
                    if (ch.requiredCondition().isPresent() && !ch.requiredCondition().get().test(qCtx)) {
                        avail = false;
                        unavailable = Component.translatable("mcaquests.ui.choice.locked_condition");
                    } else if (ch.skillCheck().isPresent() && "require".equalsIgnoreCase(ch.skillCheck().get().checkMode())) {
                        var sc = ch.skillCheck().get();
                        boolean met = false;
                        for (ProfessionSkillProvider p : IntegrationContracts.skillProviders()) {
                            if (p.getSkillLevel(player, sc.skillId()).orElse(0) >= sc.minLevel()) {
                                met = true;
                                break;
                            }
                        }
                        if (!met) {
                            avail = false;
                            unavailable = Component.translatable("mcaquests.ui.choice.locked_skill", sc.skillId(), sc.minLevel());
                        }
                    }
                    choiceEntries.add(new ChoiceEntry(
                            ch.choiceId(),
                            Component.translatable(ch.labelKey()),
                            ch.tooltipKey().isBlank() ? Component.empty() : Component.translatable(ch.tooltipKey()),
                            avail,
                            unavailable));
                }
                pendingChoices.add(new PendingQuestChoices(
                        QuestManager.logInstanceKey(aq),
                        aq.questId(),
                        gs.currentNodeId(),
                        choiceEntries));
            }
        }

        List<HistoricalRecord> records = WorldHistorySavedData.get(server).recent(MAX_CHRONICLE);
        List<ChronicleSummary> chronicle = new ArrayList<>(records.size());
        for (int i = records.size() - 1; i >= 0; i--) {
            HistoricalRecord r = records.get(i);
            chronicle.add(new ChronicleSummary(
                    r.recordId(),
                    r.gameTime(),
                    r.dimension(),
                    r.settlementId().orElse(-1),
                    settlementName(server, r.dimension(), r.settlementId()),
                    r.significance().serializedName(),
                    r.reliability().serializedName(),
                    r.category(),
                    Component.translatable(r.summaryKey()),
                    r.sourceModId()));
        }

        return new S2CSyncWorldAffairsPacket(circSummaries, oppSummaries, pendingChoices, chronicle);
    }

    private static Component settlementName(MinecraftServer server, ResourceLocation dim, OptionalInt settlementId) {
        if (settlementId.isEmpty()) {
            return Component.translatable("mcaquests.ui.settlement.wilderness");
        }
        int id = settlementId.getAsInt();
        ResourceKey<Level> key = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim);
        ServerLevel sl = server.getLevel(key);
        if (sl != null) {
            Optional<String> name = McaCompat.villageName(sl, id);
            if (name.isPresent()) {
                return Component.literal(name.get());
            }
        }
        return Component.translatable("mcaquests.journal.village_fallback", id);
    }
}
