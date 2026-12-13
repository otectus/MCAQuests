package dev.otectus.mcaquests.narrative.opportunity;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Overworld-stored indexed repository of dynamic quest opportunities.
 */
public final class OpportunitySavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_opportunities";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_TERMINAL_ARCHIVE = 256;

    private record SettlementKey(ResourceLocation dimension, int settlementId) {}

    private final Map<UUID, QuestOpportunity> byId = new LinkedHashMap<>();
    private final Map<UUID, List<UUID>> byCircumstance = new HashMap<>();
    private final Map<SettlementKey, List<UUID>> bySettlement = new HashMap<>();
    private final Map<UUID, List<UUID>> byGiver = new HashMap<>();
    private final Map<ResourceLocation, List<UUID>> byQuest = new HashMap<>();

    public static final SavedData.Factory<OpportunitySavedData> FACTORY =
            new SavedData.Factory<>(OpportunitySavedData::new, OpportunitySavedData::load, null);

    public OpportunitySavedData() {
    }

    public static OpportunitySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized Optional<QuestOpportunity> get(UUID id) {
        return Optional.ofNullable(byId.get(id));
    }

    public synchronized List<QuestOpportunity> allLive() {
        List<QuestOpportunity> out = new ArrayList<>();
        for (QuestOpportunity opp : byId.values()) {
            if (opp.status().isLive()) {
                out.add(opp);
            }
        }
        return out;
    }

    public synchronized List<QuestOpportunity> all() {
        return new ArrayList<>(byId.values());
    }

    public synchronized List<QuestOpportunity> forCircumstance(UUID circumstanceId) {
        return resolveList(byCircumstance.get(circumstanceId), false);
    }

    public synchronized List<QuestOpportunity> liveForCircumstance(UUID circumstanceId) {
        return resolveList(byCircumstance.get(circumstanceId), true);
    }

    public synchronized List<QuestOpportunity> liveForSettlement(ResourceLocation dimension, int settlementId) {
        return resolveList(bySettlement.get(new SettlementKey(dimension, settlementId)), true);
    }

    public synchronized List<QuestOpportunity> liveForGiver(UUID giverNpcUuid) {
        return resolveList(byGiver.get(giverNpcUuid), true);
    }

    public synchronized List<QuestOpportunity> liveForQuest(ResourceLocation questId) {
        return resolveList(byQuest.get(questId), true);
    }

    public synchronized boolean hasLiveMatch(UUID circumstanceId, ResourceLocation archetypeId, String approachId) {
        List<UUID> ids = byCircumstance.get(circumstanceId);
        if (ids == null) {
            return false;
        }
        for (UUID id : ids) {
            QuestOpportunity opp = byId.get(id);
            if (opp != null && opp.status().isLive()
                    && opp.archetypeId().equals(archetypeId)
                    && opp.approachId().equals(approachId)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void put(QuestOpportunity opp) {
        if (byId.containsKey(opp.opportunityId())) {
            unindex(byId.get(opp.opportunityId()));
        }
        byId.put(opp.opportunityId(), opp);
        index(opp);
        setDirty();
    }

    public synchronized void markDirty() {
        setDirty();
    }

    public synchronized void reindex(QuestOpportunity opp) {
        unindex(opp);
        index(opp);
        setDirty();
    }

    public synchronized int pruneTerminal(long now, long retentionTicks) {
        List<QuestOpportunity> terminal = new ArrayList<>();
        for (QuestOpportunity opp : byId.values()) {
            if (opp.status().isTerminal()) {
                terminal.add(opp);
            }
        }
        if (terminal.isEmpty()) {
            return 0;
        }
        terminal.sort(Comparator.comparingLong(QuestOpportunity::updatedTick));
        int removed = 0;
        for (QuestOpportunity opp : terminal) {
            boolean overCap = (terminal.size() - removed) > MAX_TERMINAL_ARCHIVE;
            boolean expiredRetention = retentionTicks > 0 && (now - opp.updatedTick()) > retentionTicks;
            if (overCap || expiredRetention) {
                unindex(opp);
                byId.remove(opp.opportunityId());
                removed++;
            }
        }
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    private List<QuestOpportunity> resolveList(@Nullable List<UUID> ids, boolean liveOnly) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<QuestOpportunity> out = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            QuestOpportunity opp = byId.get(id);
            if (opp != null && (!liveOnly || opp.status().isLive())) {
                out.add(opp);
            }
        }
        return out;
    }

    private void index(QuestOpportunity opp) {
        byCircumstance.computeIfAbsent(opp.circumstanceId(), k -> new ArrayList<>()).add(opp.opportunityId());
        if (opp.settlementId().isPresent()) {
            bySettlement.computeIfAbsent(new SettlementKey(opp.dimension(), opp.settlementId().getAsInt()),
                    k -> new ArrayList<>()).add(opp.opportunityId());
        }
        if (opp.giverNpcUuid() != null) {
            byGiver.computeIfAbsent(opp.giverNpcUuid(), k -> new ArrayList<>()).add(opp.opportunityId());
        }
        byQuest.computeIfAbsent(opp.questDefinitionId(), k -> new ArrayList<>()).add(opp.opportunityId());
    }

    private void unindex(QuestOpportunity opp) {
        removeId(byCircumstance, opp.circumstanceId(), opp.opportunityId());
        if (opp.settlementId().isPresent()) {
            removeId(bySettlement, new SettlementKey(opp.dimension(), opp.settlementId().getAsInt()), opp.opportunityId());
        }
        if (opp.giverNpcUuid() != null) {
            removeId(byGiver, opp.giverNpcUuid(), opp.opportunityId());
        }
        removeId(byQuest, opp.questDefinitionId(), opp.opportunityId());
    }

    private static <K> void removeId(Map<K, List<UUID>> map, K key, UUID id) {
        List<UUID> list = map.get(key);
        if (list != null) {
            list.remove(id);
            if (list.isEmpty()) {
                map.remove(key);
            }
        }
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (QuestOpportunity opp : byId.values()) {
            list.add(opp.save());
        }
        tag.put("opportunities", list);
        return tag;
    }

    public static OpportunitySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static OpportunitySavedData load(CompoundTag tag) {
        OpportunitySavedData data = new OpportunitySavedData();
        ListTag list = tag.getList("opportunities", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            QuestOpportunity opp = QuestOpportunity.load(list.getCompound(i));
            if (opp != null) {
                data.byId.put(opp.opportunityId(), opp);
                data.index(opp);
            }
        }
        return data;
    }
}
