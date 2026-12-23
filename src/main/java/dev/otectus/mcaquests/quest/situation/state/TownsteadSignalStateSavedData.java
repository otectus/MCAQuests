package dev.otectus.mcaquests.quest.situation.state;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What Townstead state looked like the last time it was observed, so a signal fires on a
 * <em>change</em> rather than on every scan (Townstead spec §7.3).
 *
 * <h2>Why this has to be persisted</h2>
 *
 * <p>Without it, every restart would look like the whole village had just changed at once: every
 * collapsed villager would collapse again, every master artisan would be promoted again, and every
 * player would be greeted by a queue of situations for things that happened days ago. Remembering the
 * previous reading is the only thing that separates "this is news" from "this is Tuesday".
 *
 * <p>A first observation is deliberately <b>never</b> news. The first time a village is seen there is
 * nothing to compare against, so the reading is recorded and nothing fires — otherwise installing this
 * mod on an existing world would open a situation for every villager in it.
 *
 * <h2>Why this one is versioned when nothing else in the mod is</h2>
 *
 * <p>Every other store here evolves by adding optional tags guarded by {@code contains}, which works
 * because their contents are independent facts. This one is a <em>comparison baseline</em>: if the
 * meaning of a stored number ever changes, silently reading the old one produces a wrong answer rather
 * than a missing one, and wrong answers here look like spurious situations rather than like a bug. A
 * version lets a future change say "these readings mean something else now, take them again" instead.
 */
public final class TownsteadSignalStateSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_townstead_signals";

    /** DataFixTypes is null: no vanilla data fixer applies to this mod's own store. */
    public static final SavedData.Factory<TownsteadSignalStateSavedData> FACTORY =
            new SavedData.Factory<>(TownsteadSignalStateSavedData::new, TownsteadSignalStateSavedData::load, null);

    /** Bumped only when a stored reading changes meaning; see the class javadoc. */
    private static final int SCHEMA = 1;

    private static final String K_SCHEMA = "schema";
    private static final String K_READINGS = "readings";
    private static final String K_LABELS = "labels";
    private static final String K_VILLAGE_BUILDINGS = "village_buildings";
    private static final String K_FOOD_WATCH = "food_watch";
    /** The 2.0.4 food baseline key ({@code <village>|food}): a bare count with no storage identity, dropped on load (2.0.5). */
    static final java.util.regex.Pattern LEGACY_FOOD_KEY =
            java.util.regex.Pattern.compile("^(?:[^|]+\\|)?-?\\d+\\|food$");

    /**
     * What the {@code low_food} detector last knew about one village's food stores (2.0.5).
     *
     * @param fingerprint      the storage identity the readings below were taken from
     * @param stableFood       the last confirmed reading, the one a drop is measured from
     * @param pendingFood      a reading that crossed a threshold and is waiting for confirmation, or -1
     * @param pendingScans     how many consecutive complete scans have confirmed that crossing
     * @param lastCompleteTick game time of the last complete, comparable reading
     */
    public record FoodWatch(long fingerprint, int stableFood, int pendingFood, int pendingScans,
                            long lastCompleteTick) {
        public FoodWatch withoutPending() {
            return new FoodWatch(fingerprint, stableFood, -1, 0, lastCompleteTick);
        }
    }

    /** Per-building baseline snapshot used for deterministic per-village building diffs. */
    public record BuildingSnapshotEntry(String family, int tier, boolean complete) {
    }

    /** A newly completed or upgraded building discovered between two observations. */
    public record BuildingDiff(int id, String family, int tier, boolean upgrade) {
    }

    /**
     * Key to last observed value. Keys are composed by the detector and are deliberately plain strings
     * ({@code "12|need|hunger"}, {@code "12|spirit"}, {@code "<uuid>|collapsed"}) so nothing
     * Townstead-shaped is persisted — only numbers whose meaning this mod owns.
     */
    private final Map<String, Integer> readings = new LinkedHashMap<>();

    /**
     * The same idea for readings that are <em>names</em> rather than numbers: which season the calendar
     * was in, which life stage a villager presented as, which classification a village had.
     *
     * <p>These could have been stored as hash codes in {@link #readings}, and detecting a change would
     * have worked. But a transition signal has to report what it changed <b>from</b> — "child to adult",
     * "autumn to winter" — and a hash cannot be turned back into a season. Storing the name is the only
     * way for a definition to gate on {@code "from"} at all.
     */
    private final Map<String, String> labels = new LinkedHashMap<>();

    /** Per-village building registry snapshot keyed by villageKey -> buildingId. */
    private final Map<String, Map<Integer, BuildingSnapshotEntry>> villageBuildings = new LinkedHashMap<>();

    /** Per-village food watch, keyed by {@link TownsteadSignalKeys#village}; see {@link FoodWatch}. */
    private final Map<String, FoodWatch> foodWatches = new LinkedHashMap<>();

    public TownsteadSignalStateSavedData() {
    }

    public static TownsteadSignalStateSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Records an observation and reports what changed.
     *
     * @return {@code true} only when there was a previous reading <em>and</em> it differed, so a first
     *         sighting is recorded silently
     */
    public boolean observeChanged(String key, int value) {
        Integer previous = readings.put(key, value);
        if (previous == null) {
            setDirty();
            return false; // first sighting: remember it, announce nothing
        }
        if (previous == value) {
            return false;
        }
        setDirty();
        return true;
    }

    /**
     * As {@link #observeChanged}, but only an <em>increase</em> is news — for tiers, which are worth
     * celebrating when they rise and not worth mentioning when a building is lost.
     */
    public boolean observeIncrease(String key, int value) {
        Integer previous = readings.put(key, value);
        if (previous == null) {
            setDirty();
            return false;
        }
        if (value <= previous) {
            if (value != previous) {
                setDirty(); // a fall is still recorded, so the next rise is measured from here
            }
            return false;
        }
        setDirty();
        return true;
    }

    /**
     * As {@link #observeChanged}, but only a false-to-true crossing is news — for states like collapse,
     * which should be announced once rather than every second the villager stays down.
     */
    public boolean observeRisingEdge(String key, boolean value) {
        return observeIncrease(key, value ? 1 : 0);
    }

    /**
     * Records a named observation and reports the value it replaced.
     *
     * <p>Empty on a first sighting, which callers must treat as "seed, do not fire" — installing this
     * mod on an existing world would otherwise announce a season change for the season it was already
     * in. Empty is also returned when nothing changed, so a caller that fires on any present value is
     * correct by construction.
     *
     * <p>An empty {@code value} is not recorded at all: it means the reading could not be taken, and
     * storing it would make the next real reading look like a transition out of nowhere.
     */
    public java.util.Optional<String> observeLabel(String key, String value) {
        if (value == null || value.isEmpty()) {
            return java.util.Optional.empty();
        }
        String previous = labels.put(key, value);
        if (previous == null) {
            setDirty();
            return java.util.Optional.empty(); // first sighting: remember it, announce nothing
        }
        if (previous.equals(value)) {
            return java.util.Optional.empty();
        }
        setDirty();
        return java.util.Optional.of(previous);
    }

    /** The previous named reading, or an empty string when this key has never been seen. */
    public String lastLabel(String key) {
        return labels.getOrDefault(key, "");
    }

    /** The previous reading, or {@code fallback} when this key has never been seen. */
    public int lastReading(String key, int fallback) {
        return readings.getOrDefault(key, fallback);
    }

    /** Forgets a key, for a village or villager that no longer exists. */
    public void forget(String key) {
        boolean removed = readings.remove(key) != null;
        removed |= labels.remove(key) != null;
        if (removed) {
            setDirty();
        }
    }

    /** The food watch for a village, or {@code null} when none has been seeded. */
    @javax.annotation.Nullable
    public FoodWatch foodWatch(String villageKey) {
        return foodWatches.get(villageKey);
    }

    public void putFoodWatch(String villageKey, FoodWatch watch) {
        if (!watch.equals(foodWatches.put(villageKey, watch))) {
            setDirty();
        }
    }

    public void forgetFoodWatch(String villageKey) {
        if (foodWatches.remove(villageKey) != null) {
            setDirty();
        }
    }

    public int size() {
        return readings.size() + labels.size();
    }

    /**
     * Records a readable per-village building snapshot and returns every newly complete or upgraded
     * building relative to the previous snapshot. First sightings (even empty) record silently.
     */
    public java.util.List<BuildingDiff> observeBuildingSnapshot(
            String villageKey,
            java.util.List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding> current,
            int signature) {
        readings.put(villageKey + "|buildings", signature);
        Map<Integer, BuildingSnapshotEntry> currMap = toSnapshotMap(current);
        Map<Integer, BuildingSnapshotEntry> prevMap = villageBuildings.put(villageKey, currMap);
        if (prevMap == null) {
            setDirty();
            return java.util.List.of();
        }
        java.util.List<BuildingDiff> diffs = new java.util.ArrayList<>();
        for (dev.otectus.mcaquests.compat.TownsteadVillageBuilding b : current) {
            if (!b.completeOrUnknown()) {
                continue;
            }
            BuildingSnapshotEntry prev = prevMap.get(b.id());
            String family = dev.otectus.mcaquests.compat.TownsteadBuildings.normalise(b.type());
            if (prev == null || !prev.complete()) {
                diffs.add(new BuildingDiff(b.id(), family, b.level(), false));
            } else if (b.level() > prev.tier()) {
                diffs.add(new BuildingDiff(b.id(), family, b.level(), true));
            }
        }
        if (!diffs.isEmpty()) {
            diffs.sort(java.util.Comparator.comparingInt(BuildingDiff::id));
        }
        if (!currMap.equals(prevMap)) {
            setDirty();
        }
        return java.util.List.copyOf(diffs);
    }

    /** Silently replaces the village's building snapshot without emitting diffs (used on removals). */
    public void seedBuildingSnapshot(
            String villageKey,
            java.util.Optional<java.util.List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding>> current,
            java.util.OptionalInt signature) {
        if (current.isPresent()) {
            villageBuildings.put(villageKey, toSnapshotMap(current.get()));
        } else {
            villageBuildings.remove(villageKey);
        }
        if (signature.isPresent()) {
            readings.put(villageKey + "|buildings", signature.getAsInt());
        } else {
            readings.remove(villageKey + "|buildings");
        }
        setDirty();
    }

    /**
     * Records an API building established/upgraded event, returning {@code true} only if the polling
     * scan has not already reported the same building at this tier or higher.
     */
    public boolean observeBuildingEvent(
            String villageKey,
            java.util.OptionalInt buildingId,
            String family,
            int tier,
            java.util.Optional<java.util.List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding>> currentSnapshot,
            java.util.OptionalInt signature) {
        Map<Integer, BuildingSnapshotEntry> prevMap = villageBuildings.get(villageKey);
        String normFamily = dev.otectus.mcaquests.compat.TownsteadBuildings.normalise(family);
        if (buildingId.isPresent() && prevMap != null) {
            BuildingSnapshotEntry prev = prevMap.get(buildingId.getAsInt());
            if (prev != null && prev.complete() && prev.tier() >= tier) {
                if (signature.isPresent()) {
                    readings.put(villageKey + "|buildings", signature.getAsInt());
                }
                if (currentSnapshot.isPresent()) {
                    villageBuildings.put(villageKey, toSnapshotMap(currentSnapshot.get()));
                }
                return false;
            }
        }
        if (currentSnapshot.isPresent()) {
            Map<Integer, BuildingSnapshotEntry> nextMap = toSnapshotMap(currentSnapshot.get());
            if (buildingId.isPresent() && !normFamily.isEmpty()) {
                BuildingSnapshotEntry existing = nextMap.get(buildingId.getAsInt());
                if (existing == null || !existing.complete() || existing.tier() < tier) {
                    nextMap.put(buildingId.getAsInt(), new BuildingSnapshotEntry(normFamily, tier, true));
                }
            }
            villageBuildings.put(villageKey, nextMap);
        } else if (buildingId.isPresent() && !normFamily.isEmpty()) {
            Map<Integer, BuildingSnapshotEntry> nextMap = prevMap == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(prevMap);
            nextMap.put(buildingId.getAsInt(), new BuildingSnapshotEntry(normFamily, tier, true));
            villageBuildings.put(villageKey, nextMap);
        } else {
            villageBuildings.remove(villageKey);
        }
        if (signature.isPresent()) {
            readings.put(villageKey + "|buildings", signature.getAsInt());
        } else if (currentSnapshot.isEmpty()) {
            readings.remove(villageKey + "|buildings");
        }
        setDirty();
        return true;
    }

    private static Map<Integer, BuildingSnapshotEntry> toSnapshotMap(
            java.util.List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding> current) {
        Map<Integer, BuildingSnapshotEntry> out = new LinkedHashMap<>();
        java.util.List<dev.otectus.mcaquests.compat.TownsteadVillageBuilding> sorted = new java.util.ArrayList<>(current);
        sorted.sort(java.util.Comparator.comparingInt(dev.otectus.mcaquests.compat.TownsteadVillageBuilding::id));
        for (dev.otectus.mcaquests.compat.TownsteadVillageBuilding b : sorted) {
            out.put(b.id(), new BuildingSnapshotEntry(
                    dev.otectus.mcaquests.compat.TownsteadBuildings.normalise(b.type()),
                    b.level(),
                    b.completeOrUnknown()));
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(K_SCHEMA, SCHEMA);
        CompoundTag stored = new CompoundTag();
        readings.forEach(stored::putInt);
        tag.put(K_READINGS, stored);
        if (!labels.isEmpty()) {
            CompoundTag names = new CompoundTag();
            labels.forEach(names::putString);
            tag.put(K_LABELS, names);
        }
        if (!villageBuildings.isEmpty()) {
            CompoundTag allVillages = new CompoundTag();
            villageBuildings.forEach((vKey, entries) -> {
                CompoundTag villageTag = new CompoundTag();
                entries.forEach((id, entry) -> {
                    CompoundTag item = new CompoundTag();
                    item.putString("f", entry.family());
                    item.putInt("t", entry.tier());
                    item.putBoolean("c", entry.complete());
                    villageTag.put(String.valueOf(id), item);
                });
                allVillages.put(vKey, villageTag);
            });
            tag.put(K_VILLAGE_BUILDINGS, allVillages);
        }
        if (!foodWatches.isEmpty()) {
            CompoundTag watches = new CompoundTag();
            foodWatches.forEach((vKey, watch) -> {
                CompoundTag item = new CompoundTag();
                item.putLong("fp", watch.fingerprint());
                item.putInt("s", watch.stableFood());
                item.putInt("pf", watch.pendingFood());
                item.putInt("pn", watch.pendingScans());
                item.putLong("lt", watch.lastCompleteTick());
                watches.put(vKey, item);
            });
            tag.put(K_FOOD_WATCH, watches);
        }
        return tag;
    }

    public static TownsteadSignalStateSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        TownsteadSignalStateSavedData data = new TownsteadSignalStateSavedData();
        int schema = tag.contains(K_SCHEMA, Tag.TAG_INT) ? tag.getInt(K_SCHEMA) : 0;
        if (schema != SCHEMA) {
            // Deterministic migration: discard. These are only comparison baselines, so the cost of
            // dropping them is that the next scan re-observes and stays quiet -- which is exactly the
            // first-sighting behaviour, and strictly better than comparing against a number that no
            // longer means what it did.
            McaQuests.LOGGER.info("[MCA: Quests] Townstead signal baselines were written by schema {} "
                    + "and this build uses {}; they will be taken again on the next scan. No situations "
                    + "are lost.", schema, SCHEMA);
            return data;
        }
        CompoundTag stored = tag.getCompound(K_READINGS);
        int legacyFood = 0;
        for (String key : stored.getAllKeys()) {
            if (LEGACY_FOOD_KEY.matcher(key).matches()) {
                // 2.0.4 food baselines carry no storage identity and may have been taken from the tax
                // queue or a partial scan, so nothing can safely be compared with them (2.0.5). The
                // food watch reseeds silently on the next complete scan.
                legacyFood++;
                continue;
            }
            data.readings.put(key, stored.getInt(key));
        }
        if (legacyFood > 0) {
            McaQuests.LOGGER.info("[MCA: Quests] Dropped {} pre-2.0.5 village food baseline(s); each village's "
                    + "food stores are taken again, silently, on the next complete scan.", legacyFood);
            data.setDirty();
        }
        if (tag.contains(K_FOOD_WATCH, Tag.TAG_COMPOUND)) {
            CompoundTag watches = tag.getCompound(K_FOOD_WATCH);
            for (String vKey : watches.getAllKeys()) {
                CompoundTag item = watches.getCompound(vKey);
                data.foodWatches.put(vKey, new FoodWatch(item.getLong("fp"), item.getInt("s"),
                        item.getInt("pf"), item.getInt("pn"), item.getLong("lt")));
            }
        }
        // Absent on every pre-1.4.1 save. An empty label map reads as "never seen", so the first scan
        // after an update seeds the named baselines and stays quiet -- the same as a fresh world.
        CompoundTag names = tag.getCompound(K_LABELS);
        for (String key : names.getAllKeys()) {
            data.labels.put(key, names.getString(key));
        }
        if (tag.contains(K_VILLAGE_BUILDINGS, Tag.TAG_COMPOUND)) {
            CompoundTag allVillages = tag.getCompound(K_VILLAGE_BUILDINGS);
            for (String vKey : allVillages.getAllKeys()) {
                CompoundTag villageTag = allVillages.getCompound(vKey);
                Map<Integer, BuildingSnapshotEntry> map = new LinkedHashMap<>();
                for (String idKey : villageTag.getAllKeys()) {
                    try {
                        int id = Integer.parseInt(idKey);
                        CompoundTag item = villageTag.getCompound(idKey);
                        map.put(id, new BuildingSnapshotEntry(
                                item.getString("f"), item.getInt("t"), item.getBoolean("c")));
                    } catch (NumberFormatException ignored) {
                    }
                }
                data.villageBuildings.put(vKey, map);
            }
        }
        return data;
    }
}
