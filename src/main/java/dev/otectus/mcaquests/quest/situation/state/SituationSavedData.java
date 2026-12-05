package dev.otectus.mcaquests.quest.situation.state;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The single world-level store for all open situations (the "Living Village" phase, 0.8.0). Pinned to
 * the overworld's {@link net.minecraft.world.level.storage.DimensionDataStorage} so one store holds
 * every village's situations regardless of where players are, exactly like {@code ProjectSavedData}.
 * Persists to {@code <world>/data/mcaquests_situations.dat} on autosave/shutdown. {@link #setDirty()} is
 * called after every mutation.
 *
 * <p>Alongside the live instances it keeps a per-(village, definition) cooldown table: the game time
 * before which that definition may not re-open in that village (anti-spam throttle bookkeeping).
 */
public final class SituationSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_situations";

    /** DataFixTypes is null: no vanilla data fixer applies to this mod's own store. */
    public static final SavedData.Factory<SituationSavedData> FACTORY =
            new SavedData.Factory<>(SituationSavedData::new, SituationSavedData::load, null);

    private final Map<UUID, SituationInstance> instances = new LinkedHashMap<>();
    private final List<CompoundTag> unreadableInstances = new ArrayList<>();
    /** Key {@code "<dimension>|<villageId>|<defId>"} -> earliest game time the definition may re-open in the village. */
    private final Map<String, Long> cooldownUntil = new LinkedHashMap<>();
    /** Key {@code "<dimension>|<villageId>"} -> earliest game time <em>any</em> situation may open there (global anti-spam). */
    private final Map<String, Long> globalCooldownUntil = new LinkedHashMap<>();
    /**
     * Situations that ended in failure, and when (1.7.0). A failure fails the copies of participants who
     * are online; one who was offline finds their copy reconciled the same way at their next login, rather
     * than keeping a job for a situation that no longer exists. Kept for {@link #FAILED_RETENTION_TICKS}.
     */
    private final Map<UUID, Long> failedAt = new LinkedHashMap<>();

    /** Twenty in-game days: long enough for a returning player, short enough to bound. */
    public static final long FAILED_RETENTION_TICKS = 20L * 24000L;

    public SituationSavedData() {
    }

    public static SituationSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    // --- instances ---

    public Optional<SituationInstance> getInstance(UUID instanceId) {
        return Optional.ofNullable(instances.get(instanceId));
    }

    public void putInstance(SituationInstance instance) {
        instances.put(instance.instanceId(), instance);
        setDirty();
    }

    public void removeInstance(UUID instanceId) {
        if (instances.remove(instanceId) != null) {
            setDirty();
        }
    }

    /** Records {@code player} as a participant in an open instance (0.8.0); no-op if it is gone. */
    public void recordParticipant(UUID instanceId, UUID player) {
        SituationInstance instance = instances.get(instanceId);
        if (instance != null && instance.addParticipant(player)) {
            setDirty();
        }
    }

    public Collection<SituationInstance> allInstances() {
        return new ArrayList<>(instances.values());
    }

    /** Open instances scoped to Overworld {@code villageId} (legacy helper). */
    public List<SituationInstance> openInstancesInVillage(int villageId) {
        return openInstancesInVillage(net.minecraft.world.level.Level.OVERWORLD.location(), villageId);
    }

    /** Open instances scoped to {@code (dimension, villageId)}. */
    public List<SituationInstance> openInstancesInVillage(ResourceLocation dimension, int villageId) {
        ResourceLocation scopeDim = dimension == null ? net.minecraft.world.level.Level.OVERWORLD.location() : dimension;
        List<SituationInstance> out = new ArrayList<>();
        for (SituationInstance instance : instances.values()) {
            if (instance.isOpen() && instance.villageId() == villageId && instance.dimension().equals(scopeDim)) {
                out.add(instance);
            }
        }
        return out;
    }

    /** Count of open instances scoped to Overworld {@code villageId}. */
    public int openCountInVillage(int villageId) {
        return openCountInVillage(net.minecraft.world.level.Level.OVERWORLD.location(), villageId);
    }

    /** Count of open instances scoped to {@code (dimension, villageId)} (used by the concurrency throttle). */
    public int openCountInVillage(ResourceLocation dimension, int villageId) {
        return openInstancesInVillage(dimension, villageId).size();
    }

    /** Whether an open instance of {@code defId} already exists in Overworld {@code villageId}. */
    public boolean hasOpenOfDef(int villageId, ResourceLocation defId) {
        return hasOpenOfDef(net.minecraft.world.level.Level.OVERWORLD.location(), villageId, defId);
    }

    /** Whether an open instance of {@code defId} already exists in {@code (dimension, villageId)} (dedupe guard). */
    public boolean hasOpenOfDef(ResourceLocation dimension, int villageId, ResourceLocation defId) {
        ResourceLocation scopeDim = dimension == null ? net.minecraft.world.level.Level.OVERWORLD.location() : dimension;
        for (SituationInstance instance : instances.values()) {
            if (instance.isOpen() && instance.villageId() == villageId
                    && instance.dimension().equals(scopeDim)
                    && instance.defId().equals(defId)) {
                return true;
            }
        }
        return false;
    }

    // --- cooldowns ---

    private static String cooldownKey(ResourceLocation dimension, int villageId, ResourceLocation defId) {
        ResourceLocation scopeDim = dimension == null ? net.minecraft.world.level.Level.OVERWORLD.location() : dimension;
        return scopeDim + "|" + villageId + "|" + defId;
    }

    private static String globalCooldownKey(ResourceLocation dimension, int villageId) {
        ResourceLocation scopeDim = dimension == null ? net.minecraft.world.level.Level.OVERWORLD.location() : dimension;
        return scopeDim + "|" + villageId;
    }

    /** Records that a situation ended in failure, dropping failures older than the retention. */
    public void recordFailure(UUID instanceId, long gameTime) {
        failedAt.put(instanceId, gameTime);
        failedAt.values().removeIf(when -> gameTime - when > FAILED_RETENTION_TICKS);
        setDirty();
    }

    /** Whether this situation is known to have ended in failure. */
    public boolean failed(UUID instanceId) {
        return failedAt.containsKey(instanceId);
    }

    public long cooldownUntil(int villageId, ResourceLocation defId) {
        return cooldownUntil(net.minecraft.world.level.Level.OVERWORLD.location(), villageId, defId);
    }

    public long cooldownUntil(ResourceLocation dimension, int villageId, ResourceLocation defId) {
        return cooldownUntil.getOrDefault(cooldownKey(dimension, villageId, defId), Long.MIN_VALUE);
    }

    public void setCooldownUntil(int villageId, ResourceLocation defId, long gameTime) {
        setCooldownUntil(net.minecraft.world.level.Level.OVERWORLD.location(), villageId, defId, gameTime);
    }

    public void setCooldownUntil(ResourceLocation dimension, int villageId, ResourceLocation defId, long gameTime) {
        cooldownUntil.put(cooldownKey(dimension, villageId, defId), gameTime);
        setDirty();
    }

    public long globalCooldownUntil(int villageId) {
        return globalCooldownUntil(net.minecraft.world.level.Level.OVERWORLD.location(), villageId);
    }

    public long globalCooldownUntil(ResourceLocation dimension, int villageId) {
        return globalCooldownUntil.getOrDefault(globalCooldownKey(dimension, villageId), Long.MIN_VALUE);
    }

    public void setGlobalCooldownUntil(int villageId, long gameTime) {
        setGlobalCooldownUntil(net.minecraft.world.level.Level.OVERWORLD.location(), villageId, gameTime);
    }

    public void setGlobalCooldownUntil(ResourceLocation dimension, int villageId, long gameTime) {
        globalCooldownUntil.put(globalCooldownKey(dimension, villageId), gameTime);
        setDirty();
    }

    // --- persistence ---

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag instanceList = new ListTag();
        for (SituationInstance instance : instances.values()) {
            instanceList.add(instance.save());
        }
        unreadableInstances.forEach(entry -> instanceList.add(entry.copy()));
        tag.put("instances", instanceList);

        CompoundTag cooldowns = new CompoundTag();
        cooldownUntil.forEach(cooldowns::putLong);
        tag.put("cooldowns", cooldowns);

        CompoundTag globalCooldowns = new CompoundTag();
        globalCooldownUntil.forEach(globalCooldowns::putLong);
        tag.put("global_cooldowns", globalCooldowns);

        if (!failedAt.isEmpty()) {
            CompoundTag failed = new CompoundTag();
            failedAt.forEach((id, when) -> failed.putLong(id.toString(), when));
            tag.put("failed", failed);
        }
        return tag;
    }

    public static SituationSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        SituationSavedData data = new SituationSavedData();
        ListTag instanceList = tag.getList("instances", Tag.TAG_COMPOUND);
        for (int i = 0; i < instanceList.size(); i++) {
            CompoundTag entry = instanceList.getCompound(i);
            try {
                SituationInstance instance = SituationInstance.load(entry);
                data.instances.put(instance.instanceId(), instance);
            } catch (RuntimeException failure) {
                data.unreadableInstances.add(entry.copy());
                dev.otectus.mcaquests.McaQuests.LOGGER.warn(
                        "[MCA: Quests] preserving unreadable situation for recovery", failure);
            }
        }
        CompoundTag failed = tag.getCompound("failed"); // absent before 1.7.0 -> nothing recorded
        for (String key : failed.getAllKeys()) {
            try {
                data.failedAt.put(UUID.fromString(key), failed.getLong(key));
            } catch (IllegalArgumentException ignored) {
                // skip malformed instance key
            }
        }
        CompoundTag cooldowns = tag.getCompound("cooldowns");
        ResourceLocation overworld = net.minecraft.world.level.Level.OVERWORLD.location();
        for (String key : cooldowns.getAllKeys()) {
            long value = cooldowns.getLong(key);
            int firstSep = key.indexOf('|');
            if (firstSep > 0 && key.indexOf('|', firstSep + 1) > firstSep) {
                data.cooldownUntil.put(key, value);
            } else if (firstSep > 0) {
                data.cooldownUntil.put(overworld + "|" + key, value);
            }
        }
        CompoundTag globalCooldowns = tag.getCompound("global_cooldowns");
        for (String key : globalCooldowns.getAllKeys()) {
            long value = globalCooldowns.getLong(key);
            if (key.indexOf('|') > 0) {
                data.globalCooldownUntil.put(key, value);
            } else {
                try {
                    data.globalCooldownUntil.put(globalCooldownKey(overworld, Integer.parseInt(key)), value);
                } catch (NumberFormatException ignored) {
                    // skip malformed village-id key
                }
            }
        }
        return data;
    }
}
