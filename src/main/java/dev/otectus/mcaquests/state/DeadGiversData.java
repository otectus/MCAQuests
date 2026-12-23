package dev.otectus.mcaquests.state;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Positive death evidence store for quest givers and bound protection / engaged escort targets
 * so offline players are reconciled accurately on login without ever inferring death from chunk
 * unloads or absence (MED-06 / T2.2).
 */
public final class DeadGiversData extends SavedData {

    public static final String DATA_NAME = "mcaquests_dead_givers";

    /** DataFixTypes is null: no vanilla data fixer applies to this mod's own store. */
    public static final SavedData.Factory<DeadGiversData> FACTORY =
            new SavedData.Factory<>(DeadGiversData::new, DeadGiversData::load, null);

    /** How long a general death stays on the books: long enough for a returning player, short enough to bound. */
    public static final long RETENTION_TICKS = 20L * 24000L;
    private static final int MAX_TARGET_WATCHES = 4096;

    private static final String KEY_ENTRIES = "entries";
    private static final String KEY_GIVER = "giver";
    private static final String KEY_TICK = "tick";
    private static final String KEY_TARGET_WATCHES = "target_watches";

    public record TargetWatch(UUID questInstance, UUID targetUuid, long acceptedTick, long deathTick) {
        public boolean hasConfirmedDeath() {
            return deathTick >= 0L;
        }

        public TargetWatch withDeathTick(long confirmedAt) {
            return new TargetWatch(questInstance, targetUuid, acceptedTick, confirmedAt);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("instance", questInstance);
            tag.putUUID("target", targetUuid);
            tag.putLong("accepted", acceptedTick);
            if (deathTick >= 0L) {
                tag.putLong("death_tick", deathTick);
            }
            return tag;
        }

        @Nullable
        public static TargetWatch load(CompoundTag tag) {
            if (!tag.hasUUID("instance") || !tag.hasUUID("target")) {
                return null;
            }
            long death = tag.contains("death_tick", Tag.TAG_LONG) ? tag.getLong("death_tick") : -1L;
            return new TargetWatch(tag.getUUID("instance"), tag.getUUID("target"),
                    tag.getLong("accepted"), death);
        }
    }

    private record WatchKey(UUID questInstance, UUID targetUuid) {
    }

    private final Map<UUID, Long> deaths = new HashMap<>();
    private final Map<WatchKey, TargetWatch> targetWatches = new LinkedHashMap<>();

    public DeadGiversData() {
    }

    public static DeadGiversData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /** Records that {@code giver} died at {@code gameTime}, pins matching watches, and prunes old unpinned records. */
    public synchronized void record(UUID giver, long gameTime) {
        if (giver == null) {
            return;
        }
        deaths.put(giver, gameTime);
        deaths.values().removeIf(when -> gameTime - when > RETENTION_TICKS);
        for (Map.Entry<WatchKey, TargetWatch> entry : targetWatches.entrySet()) {
            TargetWatch watch = entry.getValue();
            if (giver.equals(watch.targetUuid()) && !watch.hasConfirmedDeath()
                    && gameTime >= watch.acceptedTick()) {
                entry.setValue(watch.withDeathTick(gameTime));
            }
        }
        setDirty();
    }

    /** Registers a watch pinning positive death evidence for a bound protection or engaged escort target. */
    public synchronized void watchTarget(UUID questInstance, UUID targetUuid, long acceptedTick) {
        if (questInstance == null || targetUuid == null) {
            return;
        }
        WatchKey key = new WatchKey(questInstance, targetUuid);
        if (targetWatches.containsKey(key)) {
            return;
        }
        if (targetWatches.size() >= MAX_TARGET_WATCHES) {
            WatchKey victim = null;
            for (Map.Entry<WatchKey, TargetWatch> entry : targetWatches.entrySet()) {
                if (!entry.getValue().hasConfirmedDeath()) {
                    victim = entry.getKey();
                    break;
                }
            }
            if (victim == null) {
                return;
            }
            targetWatches.remove(victim);
        }
        Long existingDeath = deaths.get(targetUuid);
        long confirmed = existingDeath != null && existingDeath >= acceptedTick ? existingDeath : -1L;
        targetWatches.put(key, new TargetWatch(questInstance, targetUuid, acceptedTick, confirmed));
        setDirty();
    }

    /** Releases every target watch owned by {@code questInstance} after reconciliation or terminal transition. */
    public synchronized void releaseWatch(@Nullable UUID questInstance) {
        if (questInstance == null || targetWatches.isEmpty()) {
            return;
        }
        if (targetWatches.keySet().removeIf(k -> questInstance.equals(k.questInstance()))) {
            setDirty();
        }
    }

    /**
     * Positive confirmed death tick for {@code targetUuid} relative to {@code acceptedTick}, checking
     * pinned target watches first (which survive past general retention) and then recent death records.
     */
    public synchronized OptionalLong confirmedDeathTick(@Nullable UUID targetUuid,
                                                      @Nullable UUID questInstance,
                                                      long acceptedTick) {
        if (targetUuid == null) {
            return OptionalLong.empty();
        }
        if (questInstance != null) {
            TargetWatch watch = targetWatches.get(new WatchKey(questInstance, targetUuid));
            if (watch != null && watch.hasConfirmedDeath() && watch.deathTick() >= acceptedTick) {
                return OptionalLong.of(watch.deathTick());
            }
        }
        Long recorded = deaths.get(targetUuid);
        if (recorded != null && recorded >= acceptedTick) {
            return OptionalLong.of(recorded);
        }
        return OptionalLong.empty();
    }

    /**
     * Clears the general death record for a villager that has been resurrected or cured alive
     * (Staff of Life / Tombstone / MCACorpses / zombie cure, MQ-004). Historical pinned target watches
     * remain intact so offline players whose pre-revival quest watched an earlier death still reconcile
     * via {@link #confirmedDeathTick(UUID, UUID, long)} while post-revival quests are never failed.
     */
    public synchronized boolean clearDeath(@Nullable UUID villagerUuid) {
        if (villagerUuid == null) {
            return false;
        }
        if (deaths.remove(villagerUuid) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    /** True when this villager is known to have died (rather than merely being out of loaded chunks). */
    public synchronized boolean isDead(UUID giver) {
        if (giver == null) {
            return false;
        }
        if (deaths.containsKey(giver)) {
            return true;
        }
        for (TargetWatch watch : targetWatches.values()) {
            if (giver.equals(watch.targetUuid()) && watch.hasConfirmedDeath()) {
                return true;
            }
        }
        return false;
    }

    /** True when nothing at all is recorded — lets the login handler skip the whole pass. */
    public synchronized boolean isEmpty() {
        return deaths.isEmpty() && targetWatches.isEmpty();
    }

    public synchronized List<TargetWatch> watches() {
        return new ArrayList<>(targetWatches.values());
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        deaths.forEach((giver, when) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID(KEY_GIVER, giver);
            entry.putLong(KEY_TICK, when);
            entries.add(entry);
        });
        tag.put(KEY_ENTRIES, entries);
        if (!targetWatches.isEmpty()) {
            ListTag watches = new ListTag();
            targetWatches.values().forEach(w -> watches.add(w.save()));
            tag.put(KEY_TARGET_WATCHES, watches);
        }
        return tag;
    }

    public static DeadGiversData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static DeadGiversData load(CompoundTag tag) {
        DeadGiversData data = new DeadGiversData();
        ListTag entries = tag.getList(KEY_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (entry.hasUUID(KEY_GIVER)) {
                data.deaths.put(entry.getUUID(KEY_GIVER), entry.getLong(KEY_TICK));
            }
        }
        if (tag.contains(KEY_TARGET_WATCHES, Tag.TAG_LIST)) {
            ListTag watches = tag.getList(KEY_TARGET_WATCHES, Tag.TAG_COMPOUND);
            for (int i = 0; i < watches.size(); i++) {
                TargetWatch w = TargetWatch.load(watches.getCompound(i));
                if (w != null) {
                    data.targetWatches.put(new WatchKey(w.questInstance(), w.targetUuid()), w);
                }
            }
        }
        return data;
    }
}
