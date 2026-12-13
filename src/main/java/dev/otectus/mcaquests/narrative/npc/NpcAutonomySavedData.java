package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent storage for active and recently concluded bounded {@link NpcEndeavor} instances.
 */
public final class NpcAutonomySavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_npc_autonomy";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_ARCHIVE = 256;

    private final Map<UUID, NpcEndeavor> endeavors = new LinkedHashMap<>();

    public static final SavedData.Factory<NpcAutonomySavedData> FACTORY =
            new SavedData.Factory<>(NpcAutonomySavedData::new, NpcAutonomySavedData::load, null);

    public NpcAutonomySavedData() {
    }

    public static NpcAutonomySavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized List<NpcEndeavor> active() {
        List<NpcEndeavor> out = new ArrayList<>();
        for (NpcEndeavor e : endeavors.values()) {
            if (!e.isCompleted()) {
                out.add(e);
            }
        }
        return out;
    }

    public synchronized boolean hasActiveForCircumstance(UUID circumstanceId) {
        for (NpcEndeavor e : endeavors.values()) {
            if (!e.isCompleted() && e.circumstanceId().equals(circumstanceId)) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean hasActiveForNpc(UUID npcUuid) {
        for (NpcEndeavor e : endeavors.values()) {
            if (!e.isCompleted() && e.npcUuid().equals(npcUuid)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void put(NpcEndeavor endeavor) {
        endeavors.put(endeavor.endeavorId(), endeavor);
        setDirty();
    }

    public synchronized void markDirty() {
        setDirty();
    }

    public synchronized int pruneCompleted() {
        List<NpcEndeavor> completed = new ArrayList<>();
        for (NpcEndeavor e : endeavors.values()) {
            if (e.isCompleted()) {
                completed.add(e);
            }
        }
        if (completed.size() <= MAX_ARCHIVE) {
            return 0;
        }
        completed.sort(Comparator.comparingLong(NpcEndeavor::completedTick));
        int toRemove = completed.size() - MAX_ARCHIVE;
        for (int i = 0; i < toRemove; i++) {
            endeavors.remove(completed.get(i).endeavorId());
        }
        setDirty();
        return toRemove;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (NpcEndeavor e : endeavors.values()) {
            list.add(e.save());
        }
        tag.put("endeavors", list);
        return tag;
    }

    public static NpcAutonomySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static NpcAutonomySavedData load(CompoundTag tag) {
        NpcAutonomySavedData data = new NpcAutonomySavedData();
        ListTag list = tag.getList("endeavors", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            NpcEndeavor e = NpcEndeavor.load(list.getCompound(i));
            if (e != null) {
                data.endeavors.put(e.endeavorId(), e);
            }
        }
        return data;
    }
}
