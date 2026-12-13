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
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Persists delayed narrative consequences scheduled by branching quests so they fire reliably
 * even after server restarts or dimension transitions.
 */
public final class DelayedConsequenceSavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_delayed_consequences";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_PENDING = 1024;

    public record Entry(
            UUID id,
            UUID playerUuid,
            ResourceLocation questId,
            @Nullable UUID circumstanceId,
            OptionalInt settlementId,
            ResourceLocation dimension,
            long executeAtTick,
            NarrativeConsequenceSpec spec) {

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
            return new Entry(
                    tag.getUUID("id"),
                    tag.getUUID("player"),
                    quest,
                    tag.hasUUID("circumstance") ? tag.getUUID("circumstance") : null,
                    tag.contains("settlement", Tag.TAG_INT) ? OptionalInt.of(tag.getInt("settlement")) : OptionalInt.empty(),
                    dim,
                    tag.getLong("execute_at"),
                    spec);
        }
    }

    private final List<Entry> pending = new ArrayList<>();

    public static final SavedData.Factory<DelayedConsequenceSavedData> FACTORY =
            new SavedData.Factory<>(DelayedConsequenceSavedData::new, DelayedConsequenceSavedData::load, null);

    public DelayedConsequenceSavedData() {
    }

    public static DelayedConsequenceSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void schedule(Entry entry) {
        if (entry == null) {
            return;
        }
        if (pending.size() >= MAX_PENDING) {
            pending.sort(Comparator.comparingLong(Entry::executeAtTick));
            pending.remove(0);
        }
        pending.add(entry);
        setDirty();
    }

    public synchronized List<Entry> popDue(long now, int budget) {
        if (pending.isEmpty() || budget <= 0) {
            return List.of();
        }
        List<Entry> due = new ArrayList<>();
        Iterator<Entry> it = pending.iterator();
        while (it.hasNext() && due.size() < budget) {
            Entry e = it.next();
            if (e.executeAtTick() <= now) {
                due.add(e);
                it.remove();
            }
        }
        if (!due.isEmpty()) {
            setDirty();
        }
        return due;
    }

    public synchronized int size() {
        return pending.size();
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        pending.forEach(e -> list.add(e.save()));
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
                data.pending.add(e);
            }
        }
        return data;
    }
}
