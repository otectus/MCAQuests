package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;


import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.target.BlockTarget;
import net.minecraft.network.chat.Component;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Break a number of matching blocks (spec sections 14, 19). Only player breaks are credited, and since
 * 1.7.0 never a block the player placed themselves while the objective was active.
 */
public record BreakBlockObjective(BlockTarget target, int count,
                                  Optional<SourceHint> source) implements QuestObjective {

    /**
     * The shape this objective had before {@code source} existed, kept so an add-on that builds
     * one in code still compiles. Adding a record component is a source break for every caller of
     * the canonical constructor, and no source hint means what it has always meant: no marker.
     */
    public BreakBlockObjective(BlockTarget target, int count) {
        this(target, count, Optional.empty());
    }

    public static final MapCodec<BreakBlockObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            BlockTarget.MAP_CODEC.forGetter(BreakBlockObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(BreakBlockObjective::count),
            SourceHint.FIELD.forGetter(BreakBlockObjective::source)
    ).apply(instance, BreakBlockObjective::new));

    /**
     * Never offered while the target's tag is bound and empty, and paused — progress kept — if it empties
     * after acceptance (1.8.1, {@code TagAvailability}). An exact id is unaffected.
     */
    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unofferableReason(
            dev.otectus.mcaquests.quest.condition.QuestContext context) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, target.tag());
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unavailableReason(
            net.minecraft.server.level.ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
            net.minecraft.server.level.ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, target.tag());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.BREAK_BLOCK;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.break_block", count, target.describe());
    }

    /**
     * Where the thing this asks for can actually be got, when the pack said.
     *
     * <p>Nothing is inferred. There is no index of where eight prismarine crystals are, and a guess
     * would send the player somewhere confidently wrong — which is worse than sending them nowhere,
     * because they would go. So an objective with no {@code source} draws no marker and the quest
     * text carries the whole instruction, exactly as it always did. See {@link SourceHint}.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }

    @Override
    public void validate(ResourceLocation questId, int index, java.util.List<String> errors) {
        source.ifPresent(hint ->
                hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    public boolean matches(BlockState state) {
        return target.matches(state);
    }

    /** How many self-placed positions are remembered in all, legacy and per-world; older ones go first. */
    static final int PLACED_MEMORY = 512;
    /** Entries written before 1.8.1: positions with no world (legacy tombstones). */
    private static final String KEY_PLACED = "placed_by_player";
    /** Since 1.8.1: the positions, oldest first, beside the index of each one's world in {@link #KEY_PLACED_DIMS}. */
    private static final String KEY_PLACED_AT = "placed_at";
    private static final String KEY_PLACED_IN = "placed_in";
    private static final String KEY_PLACED_DIMS = "placed_dims";

    /**
     * Remembers that the player placed a block this objective would count (1.7.0), so breaking it again
     * is not progress. Without this, placing and breaking one block repeatedly advanced both a
     * {@code place_block} and a {@code break_block} objective.
     *
     * <p>Since 1.8.1 the world is part of the memory, so a block placed in one dimension no longer
     * suppresses credit for a natural block at the same coordinates in another. The cap is unchanged: at
     * most {@link #PLACED_MEMORY} positions across every world and the legacy entries, the oldest
     * forgotten first (legacy entries are older than any per-world one).
     */
    public static void rememberPlaced(ObjectiveProgress progress, ResourceLocation dimension, BlockPos pos) {
        CompoundTag extra = progress.extra();
        long key = pos.asLong();
        List<String> dims = dimensions(extra);
        int dim = dims.indexOf(dimension.toString());
        long[] at = extra.getLongArray(KEY_PLACED_AT);
        int[] in = extra.getIntArray(KEY_PLACED_IN);
        if (at.length != in.length) {
            at = new long[0]; // malformed: the two halves disagree, so neither can be trusted to pair up
            in = new int[0];
        }
        if (dim >= 0) {
            for (int i = 0; i < at.length; i++) {
                if (at[i] == key && in[i] == dim) {
                    return;
                }
            }
        } else {
            dims.add(dimension.toString());
            dim = dims.size() - 1;
        }
        long[] legacy = extra.getLongArray(KEY_PLACED);
        // Make room: legacy entries are the oldest, so they are forgotten before any per-world one.
        int over = legacy.length + at.length + 1 - PLACED_MEMORY;
        if (over > 0 && legacy.length > 0) {
            int drop = Math.min(over, legacy.length);
            legacy = java.util.Arrays.copyOfRange(legacy, drop, legacy.length);
            over -= drop;
            putOrRemove(extra, legacy);
        }
        if (over > 0) {
            at = java.util.Arrays.copyOfRange(at, over, at.length);
            in = java.util.Arrays.copyOfRange(in, over, in.length);
        }
        long[] nextAt = java.util.Arrays.copyOf(at, at.length + 1);
        int[] nextIn = java.util.Arrays.copyOf(in, in.length + 1);
        nextAt[at.length] = key;
        nextIn[in.length] = dim;
        extra.putLongArray(KEY_PLACED_AT, nextAt);
        extra.putIntArray(KEY_PLACED_IN, nextIn);
        saveDimensions(extra, dims);
    }

    /**
     * Whether a broken block was one the player placed while this objective was active, forgetting it
     * either way: the position is free to count again once something else stands there.
     *
     * <p>A per-world entry must match the world; a legacy entry, having none, matches the coordinates in
     * any world — so an old memory can suppress one break it should not have, and never award one.
     */
    public static boolean consumePlaced(ObjectiveProgress progress, ResourceLocation dimension, BlockPos pos) {
        CompoundTag extra = progress.extra();
        long key = pos.asLong();
        List<String> dims = dimensions(extra);
        int dim = dims.indexOf(dimension.toString());
        long[] at = extra.getLongArray(KEY_PLACED_AT);
        int[] in = extra.getIntArray(KEY_PLACED_IN);
        if (dim >= 0 && at.length == in.length) {
            for (int i = 0; i < at.length; i++) {
                if (at[i] == key && in[i] == dim) {
                    long[] nextAt = remove(at, i);
                    int[] nextIn = new int[in.length - 1];
                    System.arraycopy(in, 0, nextIn, 0, i);
                    System.arraycopy(in, i + 1, nextIn, i, in.length - i - 1);
                    if (nextAt.length == 0) {
                        extra.remove(KEY_PLACED_AT);
                        extra.remove(KEY_PLACED_IN);
                        extra.remove(KEY_PLACED_DIMS);
                    } else {
                        extra.putLongArray(KEY_PLACED_AT, nextAt);
                        extra.putIntArray(KEY_PLACED_IN, nextIn);
                    }
                    return true;
                }
            }
        }
        return consumePlaced(progress, pos);
    }

    /**
     * The pre-1.8.1 memory: a position with no world. Kept for add-ons; it records a legacy entry, which
     * matches those coordinates in every world.
     *
     * @deprecated since 1.8.1. Use {@link #rememberPlaced(ObjectiveProgress, ResourceLocation, BlockPos)}.
     */
    @Deprecated
    public static void rememberPlaced(ObjectiveProgress progress, BlockPos pos) {
        long[] placed = progress.extra().getLongArray(KEY_PLACED);
        long key = pos.asLong();
        for (long entry : placed) {
            if (entry == key) {
                return;
            }
        }
        int keep = Math.min(placed.length, PLACED_MEMORY - 1);
        long[] next = new long[keep + 1];
        System.arraycopy(placed, placed.length - keep, next, 0, keep);
        next[keep] = key;
        progress.extra().putLongArray(KEY_PLACED, next);
    }

    /**
     * Consumes a legacy (world-less) entry for {@code pos}, if there is one.
     *
     * @deprecated since 1.8.1. Use {@link #consumePlaced(ObjectiveProgress, ResourceLocation, BlockPos)}.
     */
    @Deprecated
    public static boolean consumePlaced(ObjectiveProgress progress, BlockPos pos) {
        long[] placed = progress.extra().getLongArray(KEY_PLACED);
        long key = pos.asLong();
        for (int i = 0; i < placed.length; i++) {
            if (placed[i] == key) {
                putOrRemove(progress.extra(), remove(placed, i));
                return true;
            }
        }
        return false;
    }

    /** How many remembered self-placed positions have no world (written before 1.8.1). */
    public static int legacyPlacedCount(ObjectiveProgress progress) {
        return progress.extra().getLongArray(KEY_PLACED).length;
    }

    /** How many remembered self-placed positions carry their world. */
    public static int placedCount(ObjectiveProgress progress) {
        return progress.extra().getLongArray(KEY_PLACED_AT).length;
    }

    /**
     * Gives every legacy entry a world an operator has established, keeping the cap and the order
     * (1.8.1). Returns how many moved; a second call finds none.
     */
    public static int assignLegacyPlaced(ObjectiveProgress progress, ResourceLocation dimension) {
        long[] legacy = progress.extra().getLongArray(KEY_PLACED);
        if (legacy.length == 0) {
            return 0;
        }
        CompoundTag extra = progress.extra();
        List<String> dims = dimensions(extra);
        int dim = dims.indexOf(dimension.toString());
        if (dim < 0) {
            dims.add(dimension.toString());
            dim = dims.size() - 1;
        }
        long[] at = extra.getLongArray(KEY_PLACED_AT);
        int[] in = extra.getIntArray(KEY_PLACED_IN);
        if (at.length != in.length) {
            at = new long[0];
            in = new int[0];
        }
        long[] nextAt = new long[legacy.length + at.length];
        int[] nextIn = new int[legacy.length + in.length];
        System.arraycopy(legacy, 0, nextAt, 0, legacy.length); // legacy entries are the older ones
        System.arraycopy(at, 0, nextAt, legacy.length, at.length);
        java.util.Arrays.fill(nextIn, 0, legacy.length, dim);
        System.arraycopy(in, 0, nextIn, legacy.length, in.length);
        extra.putLongArray(KEY_PLACED_AT, nextAt);
        extra.putIntArray(KEY_PLACED_IN, nextIn);
        saveDimensions(extra, dims);
        extra.remove(KEY_PLACED);
        return legacy.length;
    }

    private static List<String> dimensions(CompoundTag extra) {
        ListTag list = extra.getList(KEY_PLACED_DIMS, Tag.TAG_STRING);
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            out.add(list.getString(i));
        }
        return out;
    }

    private static void saveDimensions(CompoundTag extra, List<String> dims) {
        ListTag list = new ListTag();
        dims.forEach(dim -> list.add(StringTag.valueOf(dim)));
        extra.put(KEY_PLACED_DIMS, list);
    }

    private static long[] remove(long[] values, int index) {
        long[] next = new long[values.length - 1];
        System.arraycopy(values, 0, next, 0, index);
        System.arraycopy(values, index + 1, next, index, values.length - index - 1);
        return next;
    }

    private static void putOrRemove(CompoundTag extra, long[] legacy) {
        if (legacy.length == 0) {
            extra.remove(KEY_PLACED);
        } else {
            extra.putLongArray(KEY_PLACED, legacy);
        }
    }
}
