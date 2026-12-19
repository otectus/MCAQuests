package dev.otectus.mcaquests.quest.objective;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mutable per-objective progress, serialised with the owning {@code ActiveQuest}. For possession
 * objectives this stays empty (completion is computed live); accumulation objectives bump
 * {@link #count}.
 *
 * <p>The NPC/village objective types (escort, protect, build-near, cure, …) need a little more state
 * than a single counter: a duration accrual ({@link #elapsedTicks}), a locked target villager
 * ({@link #targetUuid}), a deduped set of placed block positions ({@link #visitedPositions}), a deduped
 * set of talked-to villagers ({@link #talkedTo}), and a free-form scratch bag ({@link #extra}) for the
 * rare flag. Every extra field is written to NBT only
 * when it carries a non-default value, so old saves (which only have {@code "count"}) load unchanged
 * and a plain counting objective serialises to exactly the same tag it always did.
 *
 * <h2>Placed positions carry their world (1.8.1)</h2>
 *
 * <p>A placement used to be remembered as {@code BlockPos.asLong()} alone, so a brick counted at
 * {@code (10, 64, 10)} in the Overworld blocked a legitimate brick at {@code (10, 64, 10)} in the Nether.
 * New entries are kept per dimension ({@code "visited_dim"}). Entries written before 1.8.1
 * ({@code "visited"}) have no world and none is guessed for them: they are kept as <b>legacy
 * tombstones</b> that refuse the same coordinates in every world, which can never award a position
 * twice and costs at most one position per old entry. The count is never derived from either set — it
 * is only ever incremented — so a copy saved with a count and no positions keeps its count. An operator
 * who knows which world an old copy was built in can assign it ({@code /mcaquests quest repair}).
 */
public final class ObjectiveProgress {

    private int count;
    private long elapsedTicks;
    // Sampling evidence belongs to this online session only. Persist earned time independently.
    long lastHoldSample = Long.MIN_VALUE;

    public void pauseHold() {
        lastHoldSample = Long.MIN_VALUE;
    }

    @Nullable
    private UUID targetUuid;
    /** Positions credited before 1.8.1, with no world recorded: legacy tombstones. */
    @Nullable
    private Set<Long> visitedPositions;
    /** Positions credited since 1.8.1, by dimension id. */
    @Nullable
    private Map<String, Set<Long>> visitedByDimension;
    @Nullable
    private Set<UUID> talkedTo;
    @Nullable
    private CompoundTag extra;

    public ObjectiveProgress() {
        this(0);
    }

    public ObjectiveProgress(int count) {
        setCount(count);
    }

    public int count() {
        return count;
    }

    public void setCount(int value) {
        this.count = Math.max(0, value);
    }

    public void add(int delta) {
        this.count = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, (long) this.count + delta));
    }

    // --- Duration accrual (protect_entity) -------------------------------------------------------

    public long elapsedTicks() {
        return elapsedTicks;
    }

    public void addElapsed(long delta) {
        if (delta > 0 && this.elapsedTicks > Long.MAX_VALUE - delta) {
            this.elapsedTicks = Long.MAX_VALUE;
        } else {
            this.elapsedTicks = Math.max(0L, this.elapsedTicks + delta);
        }
    }

    public void resetElapsed() {
        this.elapsedTicks = 0L;
    }

    // --- Locked target (escort/protect/cure resolve once, then track the same villager) ----------

    @Nullable
    public UUID targetUuid() {
        return targetUuid;
    }

    public void setTargetUuid(@Nullable UUID id) {
        this.targetUuid = id;
    }

    // --- Deduped block positions (build_near_location anti-farming) -------------------------------

    /**
     * True if {@code pos} in {@code dimension} has already been credited — or a legacy entry with no
     * world names the same coordinates, which is refused in every world (1.8.1).
     */
    public boolean hasVisited(ResourceLocation dimension, BlockPos pos) {
        long key = pos.asLong();
        if (visitedPositions != null && visitedPositions.contains(key)) {
            return true;
        }
        Set<Long> inWorld = visitedByDimension == null ? null : visitedByDimension.get(dimension.toString());
        return inWorld != null && inWorld.contains(key);
    }

    /**
     * Records {@code pos} in {@code dimension}; true only on the first insert, so re-placing a block
     * never re-credits. False, recording nothing, for a position a legacy tombstone already covers.
     */
    public boolean addVisited(ResourceLocation dimension, BlockPos pos) {
        if (hasVisited(dimension, pos)) {
            return false;
        }
        if (visitedByDimension == null) {
            visitedByDimension = new HashMap<>();
        }
        return visitedByDimension.computeIfAbsent(dimension.toString(), ignored -> new HashSet<>())
                .add(pos.asLong());
    }

    /**
     * True if {@code pos} has been credited in any world, or by a legacy entry.
     *
     * @deprecated since 1.8.1: a position means nothing without its world. Use
     *             {@link #hasVisited(ResourceLocation, BlockPos)}.
     */
    @Deprecated
    public boolean hasVisited(BlockPos pos) {
        long key = pos.asLong();
        if (visitedPositions != null && visitedPositions.contains(key)) {
            return true;
        }
        if (visitedByDimension != null) {
            for (Set<Long> inWorld : visitedByDimension.values()) {
                if (inWorld.contains(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Records {@code pos} with no world, as every caller did before 1.8.1. The entry is a legacy
     * tombstone: it refuses those coordinates in every world.
     *
     * @deprecated since 1.8.1. Use {@link #addVisited(ResourceLocation, BlockPos)}.
     */
    @Deprecated
    public boolean addVisited(BlockPos pos) {
        if (hasVisited(pos)) {
            return false;
        }
        if (visitedPositions == null) {
            visitedPositions = new HashSet<>();
        }
        return visitedPositions.add(pos.asLong());
    }

    /** Every credited position, legacy and per-world. Never used to derive {@link #count}. */
    public int visitedCount() {
        int total = visitedPositions == null ? 0 : visitedPositions.size();
        if (visitedByDimension != null) {
            for (Set<Long> inWorld : visitedByDimension.values()) {
                total += inWorld.size();
            }
        }
        return total;
    }

    /** How many credited positions have no world recorded (written before 1.8.1). */
    public int legacyVisitedCount() {
        return visitedPositions == null ? 0 : visitedPositions.size();
    }

    /** Credited positions per dimension id, for diagnostics; counts only, never the positions. */
    public Map<String, Integer> visitedCountsByDimension() {
        Map<String, Integer> out = new java.util.TreeMap<>();
        if (visitedByDimension != null) {
            visitedByDimension.forEach((dimension, inWorld) -> out.put(dimension, inWorld.size()));
        }
        return out;
    }

    /**
     * Gives every legacy entry the world an operator has established it was credited in, and returns
     * how many moved (1.8.1, {@code /mcaquests quest repair ... legacy-dimension}). Idempotent: a
     * second call finds nothing left to move.
     */
    public int assignLegacyVisited(ResourceLocation dimension) {
        if (visitedPositions == null || visitedPositions.isEmpty()) {
            return 0;
        }
        if (visitedByDimension == null) {
            visitedByDimension = new HashMap<>();
        }
        Set<Long> inWorld = visitedByDimension.computeIfAbsent(dimension.toString(), ignored -> new HashSet<>());
        int moved = visitedPositions.size();
        inWorld.addAll(visitedPositions);
        visitedPositions = null;
        return moved;
    }

    // --- Deduped villagers (talk_to_profession counts *distinct* villagers) ------------------------

    /** True if {@code villager} has already been credited to this objective. */
    public boolean hasTalkedTo(UUID villager) {
        return talkedTo != null && talkedTo.contains(villager);
    }

    /** Records {@code villager}; returns true only on the first insert, so re-talking never re-credits. */
    public boolean markTalkedTo(UUID villager) {
        if (talkedTo == null) {
            talkedTo = new HashSet<>();
        }
        return talkedTo.add(villager);
    }

    // --- Free-form scratch (e.g. cure state flags) -----------------------------------------------

    /** A lazily-created scratch tag for per-objective flags the typed fields don't cover. */
    public CompoundTag extra() {
        if (extra == null) {
            extra = new CompoundTag();
        }
        return extra;
    }

    /**
     * True when nothing has ever been recorded here: no count, no time, no bound target, no visited
     * positions or villagers, and no scratch data (1.8.0). Reading it creates nothing.
     */
    public boolean isEmpty() {
        return count == 0 && elapsedTicks == 0L && targetUuid == null
                && visitedCount() == 0
                && (talkedTo == null || talkedTo.isEmpty())
                && (extra == null || extra.isEmpty());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("count", count);
        if (elapsedTicks != 0L) {
            tag.putLong("elapsed", elapsedTicks);
        }
        if (targetUuid != null) {
            tag.putUUID("target", targetUuid);
        }
        if (visitedPositions != null && !visitedPositions.isEmpty()) {
            tag.putLongArray("visited", visitedPositions.stream().mapToLong(Long::longValue).toArray());
        }
        if (visitedByDimension != null) {
            CompoundTag byDimension = new CompoundTag();
            visitedByDimension.forEach((dimension, inWorld) -> {
                if (!inWorld.isEmpty()) {
                    byDimension.putLongArray(dimension, inWorld.stream().mapToLong(Long::longValue).toArray());
                }
            });
            if (!byDimension.isEmpty()) {
                tag.put("visited_dim", byDimension);
            }
        }
        if (talkedTo != null && !talkedTo.isEmpty()) {
            ListTag list = new ListTag();
            talkedTo.forEach(uuid -> list.add(StringTag.valueOf(uuid.toString())));
            tag.put("talked_to", list);
        }
        if (extra != null && !extra.isEmpty()) {
            tag.put("extra", extra);
        }
        return tag;
    }

    public static ObjectiveProgress load(CompoundTag tag) {
        ObjectiveProgress progress = new ObjectiveProgress(tag.getInt("count"));
        progress.elapsedTicks = Math.max(0L, tag.getLong("elapsed")); // 0 when absent
        if (tag.hasUUID("target")) {
            progress.targetUuid = tag.getUUID("target");
        }
        if (tag.contains("visited", Tag.TAG_LONG_ARRAY)) {
            Set<Long> visited = new HashSet<>();
            for (long packed : tag.getLongArray("visited")) {
                visited.add(packed);
            }
            progress.visitedPositions = visited;
        }
        if (tag.contains("visited_dim", Tag.TAG_COMPOUND)) {
            CompoundTag byDimension = tag.getCompound("visited_dim");
            for (String dimension : byDimension.getAllKeys()) {
                if (!byDimension.contains(dimension, Tag.TAG_LONG_ARRAY)) {
                    continue; // malformed: not a position list
                }
                Set<Long> inWorld = new HashSet<>();
                for (long packed : byDimension.getLongArray(dimension)) {
                    inWorld.add(packed);
                }
                if (ResourceLocation.tryParse(dimension) == null) {
                    // A world name this build cannot read still refuses its coordinates: kept as
                    // tombstones rather than dropped, so it can never let a position count twice.
                    if (progress.visitedPositions == null) {
                        progress.visitedPositions = new HashSet<>();
                    }
                    progress.visitedPositions.addAll(inWorld);
                    continue;
                }
                if (progress.visitedByDimension == null) {
                    progress.visitedByDimension = new HashMap<>();
                }
                progress.visitedByDimension.put(dimension, inWorld);
            }
        }
        if (tag.contains("talked_to", Tag.TAG_LIST)) {
            Set<UUID> talked = new HashSet<>();
            ListTag list = tag.getList("talked_to", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                try {
                    talked.add(UUID.fromString(list.getString(i)));
                } catch (IllegalArgumentException ignored) {
                    // Drop an unparseable id rather than failing the whole quest load.
                }
            }
            progress.talkedTo = talked;
        }
        if (tag.contains("extra", Tag.TAG_COMPOUND)) {
            progress.extra = tag.getCompound("extra").copy();
        }
        return progress;
    }
}
