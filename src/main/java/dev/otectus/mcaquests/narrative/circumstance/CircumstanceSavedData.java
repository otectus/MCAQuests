package dev.otectus.mcaquests.narrative.circumstance;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Overworld-pinned world persistence for {@link Circumstance} instances with secondary indices
 * and bounded terminal-entry retention.
 */
public final class CircumstanceSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_circumstances";
    public static final int SCHEMA_VERSION = 1;
    public static final long TERMINAL_RETENTION_TICKS = 10L * 24000L;
    public static final int MAX_TERMINAL_ARCHIVE = 256;

    private final Map<UUID, Circumstance> byId = new LinkedHashMap<>();
    private final List<CompoundTag> unreadableEntries = new ArrayList<>();
    private final Map<String, Long> scopeCooldowns = new LinkedHashMap<>();

    // Transient indices rebuilt on put/remove/load for O(1) lookups.
    private final Map<String, Set<UUID>> bySettlement = new HashMap<>();
    private final Map<UUID, Set<UUID>> byNpc = new HashMap<>();
    private final Map<ResourceLocation, Set<UUID>> byType = new HashMap<>();
    private final Map<String, UUID> byExternalKey = new HashMap<>();

    public static final SavedData.Factory<CircumstanceSavedData> FACTORY =
            new SavedData.Factory<>(CircumstanceSavedData::new, CircumstanceSavedData::load, null);

    public CircumstanceSavedData() {
    }

    public static CircumstanceSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void put(Circumstance circumstance) {
        Circumstance prev = byId.put(circumstance.id(), circumstance);
        if (prev != null) {
            unindex(prev);
        }
        index(circumstance);
        setDirty();
    }

    public synchronized Optional<Circumstance> get(UUID id) {
        return Optional.ofNullable(byId.get(id));
    }

    public synchronized Optional<Circumstance> findByExternalKey(String externalKey) {
        if (externalKey == null || externalKey.isEmpty()) {
            return Optional.empty();
        }
        UUID id = byExternalKey.get(externalKey);
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    public synchronized List<Circumstance> allLive() {
        List<Circumstance> out = new ArrayList<>();
        for (Circumstance c : byId.values()) {
            if (c.isLive()) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized List<Circumstance> all() {
        return new ArrayList<>(byId.values());
    }

    public synchronized int liveCount() {
        int count = 0;
        for (Circumstance c : byId.values()) {
            if (c.isLive()) count++;
        }
        return count;
    }

    public synchronized List<Circumstance> liveForSettlement(ResourceLocation dimension, int settlementId) {
        Set<UUID> ids = bySettlement.get(settlementKey(dimension, settlementId));
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Circumstance> out = new ArrayList<>();
        for (UUID id : ids) {
            Circumstance c = byId.get(id);
            if (c != null && c.isLive()) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized List<Circumstance> liveForNpc(UUID npcUuid) {
        Set<UUID> ids = byNpc.get(npcUuid);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Circumstance> out = new ArrayList<>();
        for (UUID id : ids) {
            Circumstance c = byId.get(id);
            if (c != null && c.isLive()) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized List<Circumstance> liveByType(ResourceLocation typeId) {
        Set<UUID> ids = byType.get(typeId);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Circumstance> out = new ArrayList<>();
        for (UUID id : ids) {
            Circumstance c = byId.get(id);
            if (c != null && c.isLive()) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized boolean remove(UUID id) {
        Circumstance removed = byId.remove(id);
        if (removed == null) {
            return false;
        }
        unindex(removed);
        setDirty();
        return true;
    }

    public synchronized void markUpdated(Circumstance circumstance) {
        if (byId.containsKey(circumstance.id())) {
            index(circumstance);
            setDirty();
        }
    }

    public synchronized boolean isOnCooldown(String scopeKey, ResourceLocation typeId, long now) {
        Long until = scopeCooldowns.get(cooldownKey(scopeKey, typeId));
        return until != null && now < until;
    }

    public synchronized void setCooldown(String scopeKey, ResourceLocation typeId, long untilTick) {
        if (untilTick > 0L) {
            scopeCooldowns.put(cooldownKey(scopeKey, typeId), untilTick);
            setDirty();
        }
    }

    /** Evicts expired terminal records and stale cooldowns to bound save size. */
    public synchronized int pruneTerminal(long now) {
        int removed = 0;
        List<UUID> terminalIds = new ArrayList<>();
        for (Circumstance c : byId.values()) {
            if (!c.isLive()) {
                if ((now - c.updatedTick()) > TERMINAL_RETENTION_TICKS) {
                    terminalIds.add(c.id());
                }
            }
        }
        for (UUID id : terminalIds) {
            if (remove(id)) {
                removed++;
            }
        }
        int remainingTerminal = 0;
        for (Circumstance c : byId.values()) {
            if (!c.isLive()) remainingTerminal++;
        }
        if (remainingTerminal > MAX_TERMINAL_ARCHIVE) {
            int toDrop = remainingTerminal - MAX_TERMINAL_ARCHIVE;
            List<UUID> extraDrop = new ArrayList<>();
            for (Circumstance c : byId.values()) {
                if (!c.isLive() && extraDrop.size() < toDrop) {
                    extraDrop.add(c.id());
                }
            }
            for (UUID id : extraDrop) {
                if (remove(id)) removed++;
            }
        }
        if (scopeCooldowns.values().removeIf(until -> now >= until)) {
            setDirty();
        }
        return removed;
    }

    private void index(Circumstance c) {
        if (c.settlementId().isPresent()) {
            bySettlement.computeIfAbsent(settlementKey(c.dimension(), c.settlementId().getAsInt()),
                    k -> new LinkedHashSet<>()).add(c.id());
        }
        for (UUID npc : c.affectedNpcs()) {
            byNpc.computeIfAbsent(npc, k -> new LinkedHashSet<>()).add(c.id());
        }
        byType.computeIfAbsent(c.typeId(), k -> new LinkedHashSet<>()).add(c.id());
        if (!c.externalKey().isEmpty()) {
            byExternalKey.put(c.externalKey(), c.id());
        }
    }

    private void unindex(Circumstance c) {
        if (c.settlementId().isPresent()) {
            Set<UUID> set = bySettlement.get(settlementKey(c.dimension(), c.settlementId().getAsInt()));
            if (set != null) {
                set.remove(c.id());
                if (set.isEmpty()) bySettlement.remove(settlementKey(c.dimension(), c.settlementId().getAsInt()));
            }
        }
        for (UUID npc : c.affectedNpcs()) {
            Set<UUID> set = byNpc.get(npc);
            if (set != null) {
                set.remove(c.id());
                if (set.isEmpty()) byNpc.remove(npc);
            }
        }
        Set<UUID> typeSet = byType.get(c.typeId());
        if (typeSet != null) {
            typeSet.remove(c.id());
            if (typeSet.isEmpty()) byType.remove(c.typeId());
        }
        if (!c.externalKey().isEmpty()) {
            byExternalKey.remove(c.externalKey(), c.id());
        }
    }

    private static String settlementKey(ResourceLocation dim, int id) {
        return dim + "|" + id;
    }

    private static String cooldownKey(String scopeKey, ResourceLocation typeId) {
        return scopeKey + "|" + typeId;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag entries = new ListTag();
        byId.values().forEach(c -> entries.add(c.save()));
        unreadableEntries.forEach(raw -> entries.add(raw.copy()));
        tag.put("entries", entries);
        if (!scopeCooldowns.isEmpty()) {
            CompoundTag cds = new CompoundTag();
            scopeCooldowns.forEach(cds::putLong);
            tag.put("cooldowns", cds);
        }
        return tag;
    }

    public static CircumstanceSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static CircumstanceSavedData load(CompoundTag tag) {
        CircumstanceSavedData data = new CircumstanceSavedData();
        ListTag entries = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag raw = entries.getCompound(i);
            try {
                Circumstance c = Circumstance.load(raw);
                data.byId.put(c.id(), c);
                data.index(c);
            } catch (RuntimeException ex) {
                data.unreadableEntries.add(raw.copy());
                McaQuests.LOGGER.warn("[MCA: Quests] Preserving unreadable circumstance entry for recovery", ex);
            }
        }
        if (tag.contains("cooldowns", Tag.TAG_COMPOUND)) {
            CompoundTag cds = tag.getCompound("cooldowns");
            for (String key : cds.getAllKeys()) {
                data.scopeCooldowns.put(key, cds.getLong(key));
            }
        }
        return data;
    }

    public synchronized Set<UUID> associatedUnreadableCount() {
        return Collections.emptySet();
    }

    public synchronized int unreadableCount() {
        return unreadableEntries.size();
    }
}
