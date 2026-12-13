package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.McaQuestsConfig.ProfessionMatchingMode;
import dev.otectus.mcaquests.profession.ProfessionEligibility;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Latest known professions and recent profession transitions per villager UUID, so players who were
 * offline or restarting a world are reconciled even if a villager's chunk is not loaded (or if a
 * villager cycled {@code A -> B -> A} while they were away).
 *
 * <p>Pinned to the overworld's data storage, matching {@link DeadGiversData}. Entries are never cleared
 * on villager death so an offline player whose quest-giver changed profession and later died is still
 * reconciled when {@code failQuestIfGiverDies} is disabled.
 */
public final class VillagerProfessionsData extends SavedData {

    public static final String DATA_NAME = "mcaquests_villager_professions";

    public static final SavedData.Factory<VillagerProfessionsData> FACTORY =
            new SavedData.Factory<>(VillagerProfessionsData::new, VillagerProfessionsData::load, null);

    public static final int MAX_ENTRIES = 8192;
    public static final int MAX_TRANSITIONS_PER_VILLAGER = 8;

    private static final String KEY_ENTRIES = "entries";
    private static final String KEY_VILLAGER = "villager";
    private static final String KEY_PROFESSION = "profession";
    private static final String KEY_TICK = "tick";
    private static final String KEY_HISTORY = "history";

    /** One recorded profession change for a villager at a monotonic overworld game time. */
    public record Transition(ResourceLocation profession, long atGameTime) {
    }

    /** Current profession snapshot plus bounded recent transition history for one villager. */
    public record Entry(ResourceLocation currentProfession, long updatedAtGameTime,
                        List<Transition> transitions) {

        public Entry {
            transitions = transitions == null ? List.of() : List.copyOf(transitions);
        }

        /**
         * True when the villager's current profession satisfies {@code def} and, when
         * {@code includeHistory} is set, no recorded transition in {@code (sinceGameTime, now]}
         * passed through a profession ineligible for {@code def}.
         */
        public boolean allProfessionsEligible(QuestDefinition def, long sinceGameTime, long now,
                                              boolean includeHistory, ProfessionMatchingMode mode) {
            if (!ProfessionEligibility.isEligible(def, currentProfession, mode)) {
                return false;
            }
            if (!includeHistory) {
                return true;
            }
            for (Transition transition : transitions) {
                long at = transition.atGameTime();
                if (at > sinceGameTime && at <= now
                        && !ProfessionEligibility.isEligible(def, transition.profession(), mode)) {
                    return false;
                }
            }
            return true;
        }
    }

    private final Map<UUID, Entry> entries = new HashMap<>();

    public VillagerProfessionsData() {
    }

    public static VillagerProfessionsData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Records a villager's current profession if it differs from the stored state (or has never been
     * recorded). Returns {@code true} only when stored state actually changed.
     */
    public boolean record(UUID villagerUuid, ResourceLocation profession, long gameTime) {
        if (villagerUuid == null || profession == null) {
            return false;
        }
        Entry existing = entries.get(villagerUuid);
        if (existing != null && existing.currentProfession().equals(profession)) {
            return false;
        }
        List<Transition> history = existing == null
                ? new ArrayList<>(1)
                : new ArrayList<>(existing.transitions());
        history.add(new Transition(profession, gameTime));
        while (history.size() > MAX_TRANSITIONS_PER_VILLAGER) {
            history.remove(0);
        }
        entries.put(villagerUuid, new Entry(profession, gameTime, history));
        evictIfOverCap(villagerUuid);
        setDirty();
        return true;
    }

    private void evictIfOverCap(UUID preserveKey) {
        while (entries.size() > MAX_ENTRIES) {
            UUID oldestKey = null;
            long oldestTick = Long.MAX_VALUE;
            for (Map.Entry<UUID, Entry> candidate : entries.entrySet()) {
                if (candidate.getKey().equals(preserveKey)) {
                    continue;
                }
                long tick = candidate.getValue().updatedAtGameTime();
                if (oldestKey == null || tick < oldestTick) {
                    oldestKey = candidate.getKey();
                    oldestTick = tick;
                }
            }
            if (oldestKey == null) {
                break;
            }
            entries.remove(oldestKey);
        }
    }

    public Optional<Entry> entryOf(UUID villagerUuid) {
        return villagerUuid == null ? Optional.empty() : Optional.ofNullable(entries.get(villagerUuid));
    }

    public Optional<ResourceLocation> professionOf(UUID villagerUuid) {
        return entryOf(villagerUuid).map(Entry::currentProfession);
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag serialized = new ListTag();
        entries.forEach((villager, entry) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID(KEY_VILLAGER, villager);
            row.putString(KEY_PROFESSION, entry.currentProfession().toString());
            row.putLong(KEY_TICK, entry.updatedAtGameTime());
            if (!entry.transitions().isEmpty()) {
                ListTag history = new ListTag();
                for (Transition transition : entry.transitions()) {
                    CompoundTag item = new CompoundTag();
                    item.putString(KEY_PROFESSION, transition.profession().toString());
                    item.putLong(KEY_TICK, transition.atGameTime());
                    history.add(item);
                }
                row.put(KEY_HISTORY, history);
            }
            serialized.add(row);
        });
        tag.put(KEY_ENTRIES, serialized);
        return tag;
    }

    public static VillagerProfessionsData load(CompoundTag tag, HolderLookup.Provider registries) {
        VillagerProfessionsData data = new VillagerProfessionsData();
        ListTag serialized = tag.getList(KEY_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < serialized.size() && data.entries.size() < MAX_ENTRIES; i++) {
            CompoundTag row = serialized.getCompound(i);
            if (!row.hasUUID(KEY_VILLAGER)) {
                continue;
            }
            ResourceLocation current = ResourceLocation.tryParse(row.getString(KEY_PROFESSION));
            if (current == null) {
                continue;
            }
            long updatedAt = row.getLong(KEY_TICK);
            List<Transition> history = new ArrayList<>();
            if (row.contains(KEY_HISTORY, Tag.TAG_LIST)) {
                ListTag historyTag = row.getList(KEY_HISTORY, Tag.TAG_COMPOUND);
                for (int j = 0; j < historyTag.size(); j++) {
                    CompoundTag item = historyTag.getCompound(j);
                    ResourceLocation prof = ResourceLocation.tryParse(item.getString(KEY_PROFESSION));
                    if (prof != null) {
                        history.add(new Transition(prof, item.getLong(KEY_TICK)));
                    }
                }
                while (history.size() > MAX_TRANSITIONS_PER_VILLAGER) {
                    history.remove(0);
                }
            }
            data.entries.put(row.getUUID(KEY_VILLAGER), new Entry(current, updatedAt, history));
        }
        return data;
    }
}
