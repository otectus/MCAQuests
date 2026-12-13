package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Compact persisted index of NPC narrative profiles (capped and lazily populated).
 */
public final class NpcProfileSavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_npc_profiles";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_PROFILES = 2048;

    private final Map<UUID, NpcNarrativeProfile> profiles = new LinkedHashMap<>();

    public static final SavedData.Factory<NpcProfileSavedData> FACTORY =
            new SavedData.Factory<>(NpcProfileSavedData::new, NpcProfileSavedData::load, null);

    public NpcProfileSavedData() {
    }

    public static NpcProfileSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized Optional<NpcNarrativeProfile> get(UUID npcUuid) {
        return Optional.ofNullable(profiles.get(npcUuid));
    }

    public synchronized NpcNarrativeProfile getOrCreate(UUID npcUuid) {
        NpcNarrativeProfile existing = profiles.get(npcUuid);
        if (existing != null) {
            return existing;
        }
        if (profiles.size() >= MAX_PROFILES) {
            pruneOldest(profiles.size() - MAX_PROFILES + 32);
        }
        NpcNarrativeProfile created = new NpcNarrativeProfile(npcUuid);
        profiles.put(npcUuid, created);
        setDirty();
        return created;
    }

    public synchronized void markDirty() {
        setDirty();
    }

    public synchronized void remove(UUID npcUuid) {
        if (profiles.remove(npcUuid) != null) {
            setDirty();
        }
    }

    public synchronized int size() {
        return profiles.size();
    }

    private void pruneOldest(int count) {
        List<NpcNarrativeProfile> ordered = profiles.values().stream()
                .filter(p -> p.memories().isEmpty())
                .sorted(Comparator.comparingLong(NpcNarrativeProfile::lastDerivedTick))
                .toList();
        int removed = 0;
        for (NpcNarrativeProfile p : ordered) {
            if (removed >= count) break;
            profiles.remove(p.npcUuid());
            removed++;
        }
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (NpcNarrativeProfile p : profiles.values()) {
            list.add(p.save());
        }
        tag.put("profiles", list);
        return tag;
    }

    public static NpcProfileSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static NpcProfileSavedData load(CompoundTag tag) {
        NpcProfileSavedData data = new NpcProfileSavedData();
        ListTag list = tag.getList("profiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            NpcNarrativeProfile p = NpcNarrativeProfile.load(list.getCompound(i));
            if (p != null) {
                data.profiles.put(p.npcUuid(), p);
            }
        }
        return data;
    }
}
