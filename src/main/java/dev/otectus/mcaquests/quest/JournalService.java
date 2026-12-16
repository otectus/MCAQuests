package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.network.JournalArchiveEntry;
import dev.otectus.mcaquests.network.JournalOutcomeEntry;
import dev.otectus.mcaquests.network.JournalSyncS2CPacket;
import dev.otectus.mcaquests.network.JournalVillageEntry;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.project.state.ProjectSavedData;
import dev.otectus.mcaquests.quest.reputation.ReputationService;
import dev.otectus.mcaquests.quest.reputation.ReputationTier;
import dev.otectus.mcaquests.quest.reputation.ReputationTierSet;
import dev.otectus.mcaquests.quest.reputation.ReputationTiers;
import dev.otectus.mcaquests.quest.template.PlaceholderResolver;
import dev.otectus.mcaquests.quest.title.Titles;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import dev.otectus.mcaquests.state.QuestHistory;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Builds the server-authoritative journal snapshot (spec 0.7.0): per-village reputation/tier/titles, the
 * player's global titles, and a completed-quest archive. The archive builder is a pure static method so
 * it can be unit-tested without game registries.
 */
public final class JournalService {

    /** Cap on archive lines sent to the client, so a long history cannot bloat the packet. */
    public static final int ARCHIVE_CAP = 100;

    /**
     * Players whose journal may be out of date (1.7.1).
     *
     * <p>The journal used to be sent only when its screen asked, once per open, so a journal left open
     * while a project paid out, a quest completed itself in the field or MCA: Reputation moved a score
     * kept showing the numbers it opened with. Every change to what the journal shows — standing, a
     * title, the completion archive — now marks its player, and the end of the tick sends each marked
     * player one fresh snapshot, however many changes landed in between.
     */
    private static final dev.otectus.mcaquests.quest.guidance.GuidanceDirtySet DIRTY =
            new dev.otectus.mcaquests.quest.guidance.GuidanceDirtySet();

    private JournalService() {
    }

    /** Notes that something {@code player}'s journal shows has changed. Repeats in one tick cost nothing. */
    public static void markDirty(UUID player) {
        DIRTY.mark(player);
    }

    /** Sends one snapshot to every marked player still online. Called once at the end of each server tick. */
    public static void flushDirty(MinecraftServer server) {
        if (DIRTY.isEmpty()) {
            return;
        }
        for (UUID id : DIRTY.drain()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                sendSnapshot(player);
            }
        }
    }

    public static void sendSnapshot(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return;
        }
        ProjectSavedData saved = ProjectSavedData.get(level.getServer());
        ReputationTierSet ladder = ReputationTiers.getDefault();

        dev.otectus.mcaquests.quest.reputation.QuestReputation.globalTitles(level.getServer(), player.getUUID())
                .forEach(data.titles()::grantGlobal);
        List<Component> globalTitles = new ArrayList<>();
        data.titles().global().forEach(id -> globalTitles.add(Titles.displayName(id)));

        List<JournalVillageEntry> villages = collectAllDimensionVillages(level, player, data, ladder);

        // The journal is this player's history, so resolve {player} in archived titles to their MCA name.
        PlaceholderResolver resolver = PlaceholderResolver.forPlayer(player);
        Function<ResourceLocation, Component> titleResolver = id ->
                QuestRegistry.get(id).map(def -> def.title(resolver)).orElseGet(() -> Component.literal(id.toString()));
        List<JournalArchiveEntry> archive = buildArchive(data.history().completionsView(), titleResolver, ARCHIVE_CAP);
        List<JournalOutcomeEntry> outcomes = buildOutcomes(data.history().outcomesView(), titleResolver, ARCHIVE_CAP);

        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new JournalSyncS2CPacket(globalTitles, villages, archive,
                        dev.otectus.mcaquests.compat.ReputationBridge.isCanonical(), outcomes));
    }

    /**
     * Villages the player "knows": any they have standing with, plus any they hold a title with.
     *
     * <p>Reads through the bridge rather than the saved data directly, so with MCA: Reputation
     * installed the Journal lists the villages <em>this player</em> actually has a history with
     * instead of every village anyone has ever touched (§29.7).
     */
    private static List<JournalVillageEntry> collectAllDimensionVillages(ServerLevel currentLevel,
                                                                           ServerPlayer player,
                                                                           PlayerQuestData data,
                                                                           ReputationTierSet ladder) {
        MinecraftServer server = currentLevel.getServer();
        ResourceLocation currentDim = currentLevel.dimension().location();
        java.util.Map<ResourceLocation, ServerLevel> levelsByDim = new java.util.LinkedHashMap<>();
        java.util.Map<ResourceLocation, Set<Integer>> idsByDim = new java.util.LinkedHashMap<>();
        for (ServerLevel sl : server.getAllLevels()) {
            ResourceLocation dim = sl.dimension().location();
            levelsByDim.put(dim, sl);
            Set<Integer> ids = new LinkedHashSet<>(
                    dev.otectus.mcaquests.quest.reputation.QuestReputation
                            .villageScores(server, player.getUUID(), dim).keySet());
            ids.addAll(data.titles().villageIdsIn(dim));
            if (!ids.isEmpty()) {
                idsByDim.put(dim, ids);
            }
        }
        // Include any dimension present in saved village titles whose ServerLevel is not currently loaded.
        for (String compositeKey : data.titles().byVillage().keySet()) {
            int sep = compositeKey.indexOf('|');
            if (sep <= 0 || sep >= compositeKey.length() - 1) {
                continue;
            }
            ResourceLocation dim = ResourceLocation.tryParse(compositeKey.substring(0, sep));
            if (dim == null) {
                continue;
            }
            try {
                int vid = Integer.parseInt(compositeKey.substring(sep + 1));
                idsByDim.computeIfAbsent(dim, k -> new LinkedHashSet<>()).add(vid);
            } catch (NumberFormatException ignored) {
            }
        }

        List<ResourceLocation> orderedDims = new ArrayList<>(idsByDim.keySet());
        orderedDims.sort(java.util.Comparator.<ResourceLocation>comparingInt(d -> d.equals(currentDim) ? 0 : 1)
                .thenComparing(ResourceLocation::toString));

        List<JournalVillageEntry> entries = new ArrayList<>();
        for (ResourceLocation dim : orderedDims) {
            ServerLevel targetLevel = levelsByDim.get(dim);
            List<Integer> sortedIds = new ArrayList<>(idsByDim.get(dim));
            java.util.Collections.sort(sortedIds);
            for (int villageId : sortedIds) {
                if (targetLevel != null) {
                    entries.add(villageEntry(targetLevel, player, data, ladder, villageId));
                } else {
                    entries.add(unloadedVillageEntry(server, dim, player, data, ladder, villageId));
                }
            }
        }
        return entries;
    }

    private static JournalVillageEntry unloadedVillageEntry(MinecraftServer server,
                                                            ResourceLocation dimension,
                                                            ServerPlayer player,
                                                            PlayerQuestData data,
                                                            ReputationTierSet ladder,
                                                            int villageId) {
        Component name = Component.translatable("mcaquests.journal.village_fallback", villageId);
        var community = new dev.otectus.mcaquests.quest.reputation.QuestReputation.Community(dimension, villageId);
        int rep = dev.otectus.mcaquests.quest.reputation.QuestReputation.score(server, player.getUUID(), community);
        Component currentTier = Component.literal(ladder.tierFor(rep).name());
        ReputationTier next = ladder.nextTier(rep).orElse(null);
        Component nextTier = next != null ? Component.literal(next.name()) : Component.empty();
        int nextThreshold = next != null ? next.threshold() : -1;
        List<Component> titles = new ArrayList<>();
        data.titles().forVillage(dimension, villageId).forEach(id -> titles.add(Titles.displayName(id)));
        return new JournalVillageEntry(dimension, villageId, name, rep, currentTier, nextTier, nextThreshold, titles);
    }

    private static JournalVillageEntry villageEntry(ServerLevel level, ServerPlayer player,
                                                    PlayerQuestData data, ReputationTierSet ladder,
                                                    int villageId) {
        Component name = McaCompat.villageName(level, villageId)
                .map(s -> (Component) Component.literal(s))
                .orElseGet(() -> Component.translatable("mcaquests.journal.village_fallback", villageId));
        // Canonical when MCA: Reputation is installed, Quests' own per-player store otherwise —
        // either way the Journal never maintains a contradictory local score of its own (§29.7).
        int rep = dev.otectus.mcaquests.quest.reputation.QuestReputation.score(player, dev.otectus.mcaquests.quest.reputation.QuestReputation.inLevel(level, villageId));
        Component currentTier = Component.literal(ladder.tierFor(rep).name());
        ReputationTier next = ladder.nextTier(rep).orElse(null);
        Component nextTier = next != null ? Component.literal(next.name()) : Component.empty();
        int nextThreshold = next != null ? next.threshold() : -1;

        List<Component> titles = new ArrayList<>();
        data.titles().forVillage(level.dimension().location(), villageId)
                .forEach(id -> titles.add(Titles.displayName(id)));

        return new JournalVillageEntry(level.dimension().location(), villageId, name, rep, currentTier,
                nextTier, nextThreshold, titles);
    }

    /**
     * Pure: turns a quest-completion map into sorted, capped archive lines (most-completed first, then by
     * id for stability). {@code titleResolver} maps a quest id to its display title.
     */
    public static List<JournalArchiveEntry> buildArchive(Map<ResourceLocation, Integer> completions,
                                                         Function<ResourceLocation, Component> titleResolver,
                                                         int cap) {
        return completions.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue() > 0)
                .sorted(Comparator.<Map.Entry<ResourceLocation, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(e -> e.getKey().toString()))
                .limit(cap)
                .map(e -> new JournalArchiveEntry(titleResolver.apply(e.getKey()), e.getValue(), e.getKey()))
                .toList();
    }

    /**
     * Pure: turns raw {@code "<quest>|<OUTCOME>"} outcome counts into sorted, capped journal outcome
     * entries for failed, abandoned, and declined quests.
     */
    public static List<JournalOutcomeEntry> buildOutcomes(Map<String, Integer> rawOutcomes,
                                                          Function<ResourceLocation, Component> titleResolver,
                                                          int cap) {
        if (rawOutcomes == null || rawOutcomes.isEmpty() || cap <= 0) {
            return List.of();
        }
        List<JournalOutcomeEntry> out = new ArrayList<>();
        rawOutcomes.entrySet().stream()
                .filter(e -> e.getKey() != null && e.getValue() != null && e.getValue() > 0)
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    if (out.size() >= cap) {
                        return;
                    }
                    int sep = entry.getKey().lastIndexOf('|');
                    if (sep <= 0 || sep >= entry.getKey().length() - 1) {
                        return;
                    }
                    ResourceLocation questId = ResourceLocation.tryParse(entry.getKey().substring(0, sep));
                    if (questId == null) {
                        return;
                    }
                    QuestHistory.Outcome outcome;
                    try {
                        outcome = QuestHistory.Outcome.valueOf(entry.getKey().substring(sep + 1));
                    } catch (IllegalArgumentException ignored) {
                        return;
                    }
                    if (outcome == QuestHistory.Outcome.COMPLETED) {
                        return;
                    }
                    out.add(new JournalOutcomeEntry(questId, titleResolver.apply(questId), outcome, entry.getValue()));
                });
        return List.copyOf(out);
    }
}
