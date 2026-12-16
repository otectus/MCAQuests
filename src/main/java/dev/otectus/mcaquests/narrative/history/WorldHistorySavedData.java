package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Bounded persistent world-history chronicle store with era compaction.
 */
public final class WorldHistorySavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_world_history";
    private static final int SCHEMA_VERSION = 1;

    private record SettlementKey(ResourceLocation dimension, int settlementId) {}

    private final List<HistoricalRecord> records = new ArrayList<>();
    private final Map<SettlementKey, SettlementEraSummary> summaries = new LinkedHashMap<>();

    public static final SavedData.Factory<WorldHistorySavedData> FACTORY =
            new SavedData.Factory<>(WorldHistorySavedData::new, WorldHistorySavedData::load, null);

    public WorldHistorySavedData() {
    }

    public static WorldHistorySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void append(HistoricalRecord record, int maxRecords) {
        if (record == null) {
            return;
        }
        records.add(record);
        if (records.size() > Math.max(32, maxRecords)) {
            compact(Math.max(32, maxRecords));
        }
        setDirty();
    }

    public synchronized List<HistoricalRecord> recent(int limit) {
        if (records.isEmpty() || limit <= 0) {
            return List.of();
        }
        int from = Math.max(0, records.size() - limit);
        return Collections.unmodifiableList(new ArrayList<>(records.subList(from, records.size())));
    }

    public synchronized List<HistoricalRecord> all() {
        return Collections.unmodifiableList(new ArrayList<>(records));
    }

    public synchronized boolean hasMatchingRecord(String category, String tag,
                                                  UUID playerId, int settlementId) {
        for (int i = records.size() - 1; i >= 0; i--) {
            HistoricalRecord r = records.get(i);
            if (!category.isBlank() && !r.category().equals(category)) {
                continue;
            }
            if (!tag.isBlank() && !r.tags().contains(tag)) {
                continue;
            }
            if (playerId != null && !r.playerIds().contains(playerId)) {
                continue;
            }
            if (settlementId >= 0 && r.settlementId().orElse(-1) != settlementId) {
                continue;
            }
            return true;
        }
        return false;
    }

    public synchronized Optional<SettlementEraSummary> summaryFor(ResourceLocation dim, int settlementId) {
        return Optional.ofNullable(summaries.get(new SettlementKey(dim, settlementId)));
    }

    /**
     * Three-tier retention compaction (Runecraft §14):
     * Pass 1 compacts {@link RetentionTier#KEEP_BRIEFLY}, Pass 2 compacts
     * {@link RetentionTier#CONDENSED_LOCAL}, and Pass 3 compacts {@link RetentionTier#LANDMARK} only if
     * still above {@code cap}. Absorbed records roll up into {@link SettlementEraSummary}.
     */
    public synchronized int compact(int cap) {
        if (records.size() <= cap) {
            return 0;
        }
        int compacted = 0;
        RetentionTier[] order = {RetentionTier.KEEP_BRIEFLY, RetentionTier.CONDENSED_LOCAL, RetentionTier.LANDMARK};
        for (RetentionTier tierToEvict : order) {
            for (int i = 0; i < records.size() && records.size() > cap; ) {
                HistoricalRecord r = records.get(i);
                if (r.retentionTier() == tierToEvict) {
                    if (r.settlementId().isPresent()) {
                        SettlementKey key = new SettlementKey(r.dimension(), r.settlementId().getAsInt());
                        summaries.computeIfAbsent(key, k -> new SettlementEraSummary(k.dimension(), k.settlementId()))
                                .absorb(r);
                    }
                    records.remove(i);
                    compacted++;
                } else {
                    i++;
                }
            }
        }
        if (compacted > 0) {
            setDirty();
        }
        return compacted;
    }

    public synchronized int size() {
        return records.size();
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        records.forEach(r -> list.add(r.save()));
        tag.put("records", list);
        if (!summaries.isEmpty()) {
            ListTag sums = new ListTag();
            summaries.values().forEach(s -> sums.add(s.save()));
            tag.put("summaries", sums);
        }
        return tag;
    }

    public static WorldHistorySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static WorldHistorySavedData load(CompoundTag tag) {
        WorldHistorySavedData data = new WorldHistorySavedData();
        ListTag list = tag.getList("records", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            HistoricalRecord r = HistoricalRecord.load(list.getCompound(i));
            if (r != null) {
                data.records.add(r);
            }
        }
        ListTag sums = tag.getList("summaries", Tag.TAG_COMPOUND);
        for (int i = 0; i < sums.size(); i++) {
            SettlementEraSummary s = SettlementEraSummary.load(sums.getCompound(i));
            if (s != null) {
                data.summaries.put(new SettlementKey(s.dimension(), s.settlementId()), s);
            }
        }
        return data;
    }
}
