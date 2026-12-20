package dev.otectus.mcaquests.narrative.graph;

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
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Persists delayed narrative consequences scheduled by branching quests with split world and personal
 * durability phases so offline players never lose knowledge flags, interrupted world effects enter
 * review instead of replaying blindly, and full queues refuse new entries rather than evicting earlier
 * obligations (HIGH-10 / T1.6).
 */
public final class DelayedConsequenceSavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_delayed_consequences";
    private static final int SCHEMA_VERSION = 2;
    public static final int MAX_PENDING = 1024;
    public static final int MAX_BATCH = 16;

    public enum WorldState {
        PENDING("pending"),
        APPLYING("applying"),
        DONE("done"),
        REVIEW("review");

        private final String serialized;

        WorldState(String serialized) {
            this.serialized = serialized;
        }

        public String serializedName() {
            return serialized;
        }

        public static WorldState byName(String name) {
            if (name != null) {
                for (WorldState value : values()) {
                    if (value.serialized.equals(name)) {
                        return value;
                    }
                }
            }
            return PENDING;
        }
    }

    public record Entry(
            UUID id,
            UUID playerUuid,
            ResourceLocation questId,
            @Nullable UUID circumstanceId,
            OptionalInt settlementId,
            ResourceLocation dimension,
            long executeAtTick,
            NarrativeConsequenceSpec spec,
            WorldState worldState,
            boolean personalDone) {

        /** Legacy 8-arg constructor for newly scheduled entries (world PENDING, personal not yet done). */
        public Entry(UUID id,
                     UUID playerUuid,
                     ResourceLocation questId,
                     @Nullable UUID circumstanceId,
                     OptionalInt settlementId,
                     ResourceLocation dimension,
                     long executeAtTick,
                     NarrativeConsequenceSpec spec) {
            this(id, playerUuid, questId, circumstanceId, settlementId, dimension, executeAtTick, spec,
                    WorldState.PENDING, false);
        }

        public Entry {
            worldState = worldState == null ? WorldState.PENDING : worldState;
        }

        public boolean hasWorldEffects() {
            return (circumstanceId != null
                    && (spec.circumstanceProgressDelta() != 0 || spec.circumstanceSeverityDelta() != 0))
                    || !spec.followUpArchetype().isBlank()
                    || (spec.reputationDelta() != 0 && settlementId.isPresent());
        }

        public boolean hasPersonalEffects() {
            return !spec.addKnowledgeFlag().isBlank() || !spec.messageKey().isBlank();
        }

        public Entry withWorldState(WorldState next) {
            return new Entry(id, playerUuid, questId, circumstanceId, settlementId, dimension, executeAtTick,
                    spec, next, personalDone);
        }

        public Entry withPersonalDone(boolean done) {
            return new Entry(id, playerUuid, questId, circumstanceId, settlementId, dimension, executeAtTick,
                    spec, worldState, done);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putUUID("player", playerUuid);
            tag.putString("quest", questId.toString());
            if (circumstanceId != null) tag.putUUID("circumstance", circumstanceId);
            if (settlementId.isPresent()) tag.putInt("settlement", settlementId.getAsInt());
            tag.putString("dimension", dimension.toString());
            tag.putLong("execute_at", executeAtTick);
            tag.putString("outcome_tag", spec.outcomeTag());
            tag.putInt("circ_prog", spec.circumstanceProgressDelta());
            tag.putInt("circ_sev", spec.circumstanceSeverityDelta());
            tag.putString("hist_cat", spec.historyCategory());
            tag.putInt("rep_delta", spec.reputationDelta());
            tag.putString("follow_up", spec.followUpArchetype());
            tag.putString("knowledge_flag", spec.addKnowledgeFlag());
            tag.putString("message_key", spec.messageKey());
            if (worldState != WorldState.PENDING) {
                tag.putString("world_state", worldState.serializedName());
            }
            if (personalDone) {
                tag.putByte("personal_done", (byte) 1);
            }
            return tag;
        }

        @Nullable
        public static Entry load(CompoundTag tag) {
            if (!tag.hasUUID("id") || !tag.hasUUID("player")) {
                return null;
            }
            ResourceLocation quest = ResourceLocation.tryParse(tag.getString("quest"));
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
            if (quest == null || dim == null) {
                return null;
            }
            NarrativeConsequenceSpec spec = new NarrativeConsequenceSpec(
                    0L,
                    tag.getString("outcome_tag"),
                    tag.getInt("circ_prog"),
                    tag.getInt("circ_sev"),
                    tag.getString("hist_cat"),
                    tag.getInt("rep_delta"),
                    tag.getString("follow_up"),
                    tag.getString("knowledge_flag"),
                    tag.getString("message_key"));
            WorldState state = tag.contains("world_state", Tag.TAG_STRING)
                    ? WorldState.byName(tag.getString("world_state")) : WorldState.PENDING;
            // Interrupted APPLYING entries must never blindly rerun external world effects on restart.
            if (state == WorldState.APPLYING) {
                state = WorldState.REVIEW;
            }
            boolean personalDone = tag.contains("personal_done", Tag.TAG_BYTE)
                    ? tag.getByte("personal_done") != 0
                    : tag.getBoolean("personal_done");
            return new Entry(
                    tag.getUUID("id"),
                    tag.getUUID("player"),
                    quest,
                    tag.hasUUID("circumstance") ? tag.getUUID("circumstance") : null,
                    tag.contains("settlement", Tag.TAG_INT) ? OptionalInt.of(tag.getInt("settlement")) : OptionalInt.empty(),
                    dim,
                    tag.getLong("execute_at"),
                    spec,
                    state,
                    personalDone);
        }
    }

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    /** Index of entries whose world phase is DONE and whose personal phase awaits an offline/online player. */
    private final Map<UUID, Set<UUID>> waitingByPlayer = new HashMap<>();

    public static final SavedData.Factory<DelayedConsequenceSavedData> FACTORY =
            new SavedData.Factory<>(DelayedConsequenceSavedData::new, DelayedConsequenceSavedData::load, null);

    public DelayedConsequenceSavedData() {
    }

    public static DelayedConsequenceSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized boolean canSchedule(int count) {
        return count >= 0 && entries.size() + count <= MAX_PENDING;
    }

    /**
     * Enqueues {@code entry} without ever evicting earlier records.
     *
     * @return true if scheduled (or already present by id); false when at {@link #MAX_PENDING} capacity.
     */
    public synchronized boolean trySchedule(Entry entry) {
        if (entry == null) {
            return false;
        }
        if (entries.containsKey(entry.id())) {
            return true;
        }
        if (entries.size() >= MAX_PENDING) {
            return false;
        }
        entries.put(entry.id(), entry);
        reindex(entry);
        setDirty();
        return true;
    }

    /** Backwards-compatible alias delegating to {@link #trySchedule(Entry)} without evicting existing entries. */
    public synchronized boolean schedule(Entry entry) {
        return trySchedule(entry);
    }

    public synchronized Optional<Entry> get(UUID id) {
        return id == null ? Optional.empty() : Optional.ofNullable(entries.get(id));
    }

    /**
     * Non-destructively selects up to {@code min(budget, MAX_BATCH)} due entries whose world phase is
     * still {@link WorldState#PENDING}.
     */
    public synchronized List<Entry> selectDueForWorld(long now, int budget) {
        int cap = Math.min(Math.max(0, budget), MAX_BATCH);
        if (entries.isEmpty() || cap == 0) {
            return List.of();
        }
        List<Entry> due = new ArrayList<>(cap);
        for (Entry e : entries.values()) {
            if (due.size() >= cap) {
                break;
            }
            if (e.worldState() == WorldState.PENDING && e.executeAtTick() <= now) {
                due.add(e);
            }
        }
        return due;
    }

    /**
     * Non-destructively selects up to {@code min(budget, MAX_BATCH)} entries waiting on personal
     * delivery for players currently matching {@code isOnline}.
     */
    public synchronized List<Entry> selectOnlineWaiting(Predicate<UUID> isOnline, int budget) {
        int cap = Math.min(Math.max(0, budget), MAX_BATCH);
        if (waitingByPlayer.isEmpty() || cap == 0 || isOnline == null) {
            return List.of();
        }
        List<Entry> ready = new ArrayList<>(cap);
        for (Map.Entry<UUID, Set<UUID>> bucket : waitingByPlayer.entrySet()) {
            if (ready.size() >= cap) {
                break;
            }
            if (!isOnline.test(bucket.getKey())) {
                continue;
            }
            for (UUID id : bucket.getValue()) {
                if (ready.size() >= cap) {
                    break;
                }
                Entry e = entries.get(id);
                if (e != null && e.worldState() == WorldState.DONE && !e.personalDone()) {
                    ready.add(e);
                }
            }
        }
        return ready;
    }

    /** O(entries for player) lookup for personal consequences waiting on login delivery. */
    public synchronized List<Entry> pendingPersonalFor(UUID playerUuid) {
        if (playerUuid == null) {
            return List.of();
        }
        Set<UUID> ids = waitingByPlayer.get(playerUuid);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Entry> out = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            Entry e = entries.get(id);
            if (e != null && e.worldState() == WorldState.DONE && !e.personalDone()) {
                out.add(e);
            }
        }
        return out;
    }

    /** Returns every still-live entry UUID belonging to {@code playerUuid} so personal receipts stay pinned. */
    public synchronized Set<UUID> liveIdsForPlayer(UUID playerUuid) {
        if (playerUuid == null || entries.isEmpty()) {
            return Set.of();
        }
        Set<UUID> live = new LinkedHashSet<>();
        for (Entry e : entries.values()) {
            if (playerUuid.equals(e.playerUuid())) {
                live.add(e.id());
            }
        }
        return Collections.unmodifiableSet(live);
    }

    /** Transitions an entry from {@link WorldState#PENDING} to {@link WorldState#APPLYING} before world writes. */
    public synchronized boolean markWorldApplying(UUID id) {
        Entry current = entries.get(id);
        if (current == null || current.worldState() != WorldState.PENDING) {
            return false;
        }
        Entry updated = current.withWorldState(WorldState.APPLYING);
        entries.put(id, updated);
        removeFromWaiting(updated);
        setDirty();
        return true;
    }

    /**
     * Marks world effects complete. Removes the entry immediately when no personal delivery remains;
     * otherwise moves it into the per-player waiting index.
     */
    public synchronized Optional<Entry> markWorldDone(UUID id) {
        Entry current = entries.get(id);
        if (current == null) {
            return Optional.empty();
        }
        Entry updated = current.withWorldState(WorldState.DONE);
        if (!updated.hasPersonalEffects() || updated.personalDone()) {
            entries.remove(id);
            removeFromWaiting(updated);
            setDirty();
            return Optional.of(updated.withPersonalDone(true));
        }
        entries.put(id, updated);
        reindex(updated);
        setDirty();
        return Optional.of(updated);
    }

    /** Retains an entry whose world effects threw/interrupted for operator inspection without auto-replay. */
    public synchronized void markWorldReview(UUID id) {
        Entry current = entries.get(id);
        if (current == null) {
            return;
        }
        Entry updated = current.withWorldState(WorldState.REVIEW);
        entries.put(id, updated);
        removeFromWaiting(updated);
        setDirty();
    }

    /**
     * Acknowledges verified personal delivery. Removes the entry once world phase is {@link WorldState#DONE};
     * preserves {@link WorldState#REVIEW} rows with {@code personalDone=true} so personal state is not lost.
     */
    public synchronized void acknowledgePersonal(UUID id) {
        Entry current = entries.get(id);
        if (current == null) {
            return;
        }
        removeFromWaiting(current);
        if (current.worldState() == WorldState.DONE) {
            entries.remove(id);
        } else {
            entries.put(id, current.withPersonalDone(true));
        }
        setDirty();
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized int waitingPlayerCount() {
        return waitingByPlayer.size();
    }

    private void reindex(Entry entry) {
        if (entry.worldState() == WorldState.DONE && !entry.personalDone() && entry.hasPersonalEffects()) {
            waitingByPlayer.computeIfAbsent(entry.playerUuid(), ignored -> new LinkedHashSet<>()).add(entry.id());
        } else {
            removeFromWaiting(entry);
        }
    }

    private void removeFromWaiting(Entry entry) {
        Set<UUID> ids = waitingByPlayer.get(entry.playerUuid());
        if (ids != null) {
            ids.remove(entry.id());
            if (ids.isEmpty()) {
                waitingByPlayer.remove(entry.playerUuid());
            }
        }
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        entries.values().forEach(e -> list.add(e.save()));
        tag.put("entries", list);
        return tag;
    }

    public static DelayedConsequenceSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static DelayedConsequenceSavedData load(CompoundTag tag) {
        DelayedConsequenceSavedData data = new DelayedConsequenceSavedData();
        ListTag list = tag.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Entry e = Entry.load(list.getCompound(i));
            if (e != null) {
                data.entries.put(e.id(), e);
                data.reindex(e);
            }
        }
        return data;
    }
}
