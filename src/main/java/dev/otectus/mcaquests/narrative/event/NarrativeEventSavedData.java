package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persists durable pending {@link NarrativeEvent}s across world reloads and server restarts.
 */
public final class NarrativeEventSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_narrative_events";
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_PERSISTED_EVENTS = 256;

    private final Map<UUID, NarrativeEvent> pending = new LinkedHashMap<>();

    public static final SavedData.Factory<NarrativeEventSavedData> FACTORY =
            new SavedData.Factory<>(NarrativeEventSavedData::new, NarrativeEventSavedData::load, null);

    public NarrativeEventSavedData() {
    }

    public static NarrativeEventSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void enqueue(NarrativeEvent event) {
        if (event == null) return;
        while (pending.size() >= MAX_PERSISTED_EVENTS) {
            var it = pending.entrySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
        pending.put(event.eventId(), event);
        setDirty();
    }

    public synchronized void remove(UUID eventId) {
        if (eventId != null && pending.remove(eventId) != null) {
            setDirty();
        }
    }

    public synchronized List<NarrativeEvent> drainExpiredAndSnapshot(long now) {
        boolean changed = pending.values().removeIf(e -> e.isExpiredAt(now));
        if (changed) setDirty();
        return new ArrayList<>(pending.values());
    }

    public synchronized int size() {
        return pending.size();
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        pending.values().forEach(e -> list.add(e.save()));
        tag.put("pending", list);
        return tag;
    }

    public static NarrativeEventSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static NarrativeEventSavedData load(CompoundTag tag) {
        NarrativeEventSavedData data = new NarrativeEventSavedData();
        ListTag list = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            try {
                NarrativeEvent event = NarrativeEvent.load(list.getCompound(i));
                data.pending.put(event.eventId(), event);
            } catch (RuntimeException ex) {
                McaQuests.LOGGER.warn("[MCA: Quests] Skipped corrupt persisted narrative event", ex);
            }
        }
        return data;
    }
}
