package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.target.BlockTarget;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Place a number of matching blocks within {@code radius} of a {@link LocationAnchor} (a village
 * centre, the giver's home, fixed coords, …). Credited from the player's placements after acceptance
 * ({@code PlacementEvidence}). Each unique position counts once (tracked per world in
 * {@link ObjectiveProgress#addVisited(net.minecraft.resources.ResourceLocation, BlockPos)}), so
 * breaking and re-placing a block never re-credits.
 *
 * <p>Since 1.8.1 the area is the shared {@link ObjectiveArea}: around a village anchor it is measured
 * horizontally, so a village on a mountain can be built at the height it actually stands; around a bed,
 * a workstation, a villager or coordinates it stays a sphere. The anchor is the destination bound when
 * the quest was accepted, in that world. Nothing here recognises a physical well or wall: "the village
 * well" in a quest's text means the area around the bound village centre, and the rule line says so.
 */
public record BuildNearLocationObjective(BlockTarget block, LocationAnchor location,
                                         int radius, int count) implements QuestObjective, AreaObjective {

    public static final Codec<BuildNearLocationObjective> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BlockTarget.MAP_CODEC.forGetter(BuildNearLocationObjective::block),
            LocationAnchor.MAP_CODEC.fieldOf("location").forGetter(BuildNearLocationObjective::location),
            StrictCodecs.strictOptional(Codec.intRange(1, 64), "radius", 8).forGetter(BuildNearLocationObjective::radius),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 8).forGetter(BuildNearLocationObjective::count)
    ).apply(instance, BuildNearLocationObjective::new));

    /**
     * Never offered when this objective's destination is a place the giver does not have, or when its
     * block tag is bound and empty (1.8.1).
     */
    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return location.unofferableReason(context)
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                        dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, block.tag()));
    }

    /** Paused, progress kept, while its block tag is bound and empty (1.8.1). */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.BLOCK, block.tag());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.BUILD_NEAR_LOCATION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.build_near_location", count, block.describe(), location.describe());
    }

    /**
     * Where the building has to happen. Blocks placed anywhere else do not count, so a marker here is
     * the difference between the objective being clear and being a guessing game.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        return ObjectiveSupport.anchorGuidance(location, player, active, level, radius);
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

    /** Credit a placement if the block matches, it is in range of the anchor, and the pos is new. */
    public void onPlace(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                        BlockState placed, BlockPos pos, ServerLevel level) {
        credit(player, active, progress, placed, pos, level.dimension().location());
    }

    /**
     * Credits one placement of {@code placed} at {@code pos} in {@code dimension}, or says why not (1.8.1).
     *
     * <p>In order: the objective still needs work; the block is the authored material; the destination
     * is bound; the placement is in its world; inside its area; at a position not already counted. A
     * credited position is added to the count — the count is never recomputed from the position set,
     * so a copy carried over from before 1.8.1 can only go up.
     */
    static final String K_PENDING_AT = "build_pending_at";
    static final String K_PENDING_IN = "build_pending_in";
    static final String K_PENDING_DIMS = "build_pending_dims";
    static final int MAX_PENDING = 64;

    public WorkOutcome credit(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                              BlockState placed, BlockPos pos, ResourceLocation dimension) {
        if (progress.count() >= count) {
            clearPending(progress);
            return WorkOutcome.SATISFIED;
        }
        if (!block.matches(placed)) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        LocationAnchor.Binding binding = location.binding(player, active);
        if (!binding.isBound() && location.type() == LocationAnchor.Type.TOWNSTEAD_BUILDING) {
            if (!dimension.equals(active.dimension())) {
                return WorkOutcome.refused(WorkOutcome.Reason.WRONG_DIMENSION);
            }
            rememberPending(progress, dimension, pos);
            return WorkOutcome.refused(WorkOutcome.Reason.DESTINATION_PENDING);
        }
        WorkOutcome outcome = judge(progress, binding, pos, dimension);
        if (binding.isBound() && hasPending(progress) && progress.count() < count) {
            reconcilePending(player, active, progress);
        }
        return outcome;
    }

    /**
     * Reconciles post-acceptance placements recorded while a {@code townstead_building} anchor was
     * waiting for its structure to register, checking loaded chunks and current world blocks safely.
     */
    public boolean reconcilePending(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress) {
        return reconcilePendingPlacements(player, active, progress, location, radius, block, count);
    }

    static boolean reconcilePendingPlacements(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                              LocationAnchor location, int radius, BlockTarget block, int count) {
        if (!hasPending(progress)) {
            return false;
        }
        if (progress.count() >= count) {
            clearPending(progress);
            return false;
        }
        LocationAnchor.Binding binding = location.binding(player, active);
        if (!binding.isBound() || binding.location().isEmpty()) {
            return false;
        }
        FrozenLocation bound = binding.location().get();
        ServerLevel targetLevel = levelForDimension(player, bound.dimension());
        if (targetLevel == null) {
            return false;
        }

        CompoundTag extra = progress.extra();
        List<String> dims = readDimensions(extra);
        long[] at = extra.getLongArray(K_PENDING_AT);
        int[] in = extra.getIntArray(K_PENDING_IN);
        if (at.length != in.length || at.length == 0) {
            clearPending(progress);
            return false;
        }

        List<String> keptDims = new ArrayList<>();
        List<Long> keptAt = new ArrayList<>();
        List<Integer> keptIn = new ArrayList<>();
        ObjectiveArea area = ObjectiveArea.of(location.type(), bound, radius);
        boolean advanced = false;

        for (int i = 0; i < at.length; i++) {
            int dimIdx = in[i];
            if (dimIdx < 0 || dimIdx >= dims.size()) {
                continue;
            }
            String entryDim = dims.get(dimIdx);
            if (!entryDim.equals(bound.dimension().toString())) {
                continue; // wrong dimension; discard
            }
            BlockPos pos = BlockPos.of(at[i]);
            if (!targetLevel.isLoaded(pos)) {
                int kIdx = indexOfDim(keptDims, entryDim);
                keptAt.add(at[i]);
                keptIn.add(kIdx);
                continue;
            }
            if (area.evaluateBlock(bound.dimension(), pos).verdict() != ObjectiveArea.Verdict.INSIDE) {
                continue; // outside area; discard
            }
            BlockState current = targetLevel.getBlockState(pos);
            if (!block.matches(current)) {
                continue; // broken or altered; discard
            }
            if (progress.count() < count && progress.addVisited(bound.dimension(), pos)) {
                progress.add(1);
                advanced = true;
            }
        }

        if (progress.count() >= count || keptAt.isEmpty()) {
            clearPending(progress);
        } else {
            savePending(extra, keptDims, keptAt, keptIn);
        }
        return advanced;
    }

    public static boolean hasPending(ObjectiveProgress progress) {
        return progress.extra().getLongArray(K_PENDING_AT).length > 0;
    }

    public static void rememberPending(ObjectiveProgress progress, ResourceLocation dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return;
        }
        CompoundTag extra = progress.extra();
        String dimStr = dimension.toString();
        long key = pos.asLong();
        List<String> dims = readDimensions(extra);
        int dimIdx = indexOfDim(dims, dimStr);
        long[] at = extra.getLongArray(K_PENDING_AT);
        int[] in = extra.getIntArray(K_PENDING_IN);
        if (at.length != in.length) {
            at = new long[0];
            in = new int[0];
        }
        for (int i = 0; i < at.length; i++) {
            if (at[i] == key && in[i] == dimIdx) {
                return; // already pending at this exact world position
            }
        }
        int drop = Math.max(0, at.length + 1 - MAX_PENDING);
        int keep = at.length - drop;
        long[] nextAt = new long[keep + 1];
        int[] nextIn = new int[keep + 1];
        if (keep > 0) {
            System.arraycopy(at, drop, nextAt, 0, keep);
            System.arraycopy(in, drop, nextIn, 0, keep);
        }
        nextAt[keep] = key;
        nextIn[keep] = dimIdx;
        extra.putLongArray(K_PENDING_AT, nextAt);
        extra.putIntArray(K_PENDING_IN, nextIn);
        saveDimensions(extra, dims);
    }

    public static boolean forgetPending(ObjectiveProgress progress, ResourceLocation dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return false;
        }
        CompoundTag extra = progress.extra();
        List<String> dims = readDimensions(extra);
        int dimIdx = dims.indexOf(dimension.toString());
        if (dimIdx < 0) {
            return false;
        }
        long key = pos.asLong();
        long[] at = extra.getLongArray(K_PENDING_AT);
        int[] in = extra.getIntArray(K_PENDING_IN);
        if (at.length != in.length) {
            clearPending(progress);
            return false;
        }
        for (int i = 0; i < at.length; i++) {
            if (at[i] == key && in[i] == dimIdx) {
                if (at.length == 1) {
                    clearPending(progress);
                    return true;
                }
                long[] nextAt = new long[at.length - 1];
                int[] nextIn = new int[in.length - 1];
                System.arraycopy(at, 0, nextAt, 0, i);
                System.arraycopy(at, i + 1, nextAt, i, at.length - i - 1);
                System.arraycopy(in, 0, nextIn, 0, i);
                System.arraycopy(in, i + 1, nextIn, i, in.length - i - 1);
                extra.putLongArray(K_PENDING_AT, nextAt);
                extra.putIntArray(K_PENDING_IN, nextIn);
                return true;
            }
        }
        return false;
    }

    private static void clearPending(ObjectiveProgress progress) {
        CompoundTag extra = progress.extra();
        extra.remove(K_PENDING_AT);
        extra.remove(K_PENDING_IN);
        extra.remove(K_PENDING_DIMS);
    }

    private static void savePending(CompoundTag extra, List<String> dims, List<Long> atList, List<Integer> inList) {
        long[] at = new long[atList.size()];
        int[] in = new int[inList.size()];
        for (int i = 0; i < atList.size(); i++) {
            at[i] = atList.get(i);
            in[i] = inList.get(i);
        }
        extra.putLongArray(K_PENDING_AT, at);
        extra.putIntArray(K_PENDING_IN, in);
        saveDimensions(extra, dims);
    }

    private static List<String> readDimensions(CompoundTag extra) {
        List<String> out = new ArrayList<>();
        if (extra.contains(K_PENDING_DIMS, Tag.TAG_LIST)) {
            ListTag list = extra.getList(K_PENDING_DIMS, Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                out.add(list.getString(i));
            }
        }
        return out;
    }

    private static void saveDimensions(CompoundTag extra, List<String> dims) {
        ListTag list = new ListTag();
        for (String d : dims) {
            list.add(StringTag.valueOf(d));
        }
        extra.put(K_PENDING_DIMS, list);
    }

    private static int indexOfDim(List<String> dims, String dim) {
        int idx = dims.indexOf(dim);
        if (idx >= 0) {
            return idx;
        }
        dims.add(dim);
        return dims.size() - 1;
    }

    @javax.annotation.Nullable
    private static ServerLevel levelForDimension(ServerPlayer player, ResourceLocation dimension) {
        if (player.level() instanceof ServerLevel sl && dimension.equals(sl.dimension().location())) {
            return sl;
        }
        MinecraftServer server = player.getServer();
        return server == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
    }

    /**
     * The placement judged against a binding: everything {@link #credit} decides once the material is
     * known to match. Split out so the rule can be tested without a running world.
     */
    WorkOutcome judge(ObjectiveProgress progress, LocationAnchor.Binding binding, BlockPos pos,
                      ResourceLocation dimension) {
        return assess(progress, binding, pos, dimension, true);
    }

    /**
     * What {@link #credit} would answer for this placement, without recording anything (1.9.0).
     *
     * <p>The same rule, in the same order, read-only: the Action Lens asks this before a block is
     * placed, and the placement itself is still judged by {@link #credit} when it happens. A preview
     * can be overtaken by the world, so it is worded as an expectation; the committed answer is final.
     */
    public WorkOutcome preview(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               BlockState placed, BlockPos pos, ResourceLocation dimension) {
        if (progress.count() >= count) {
            return WorkOutcome.SATISFIED;
        }
        if (!block.matches(placed)) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        return assess(progress, location.binding(player, active), pos, dimension, false);
    }

    private WorkOutcome assess(ObjectiveProgress progress, LocationAnchor.Binding binding, BlockPos pos,
                               ResourceLocation dimension, boolean commit) {
        if (progress.count() >= count) {
            return WorkOutcome.SATISFIED;
        }
        if (!binding.isBound()) {
            return WorkOutcome.refused(binding.status() == LocationAnchor.Binding.Status.PENDING
                    ? WorkOutcome.Reason.DESTINATION_PENDING : WorkOutcome.Reason.DESTINATION_UNAVAILABLE);
        }
        ObjectiveArea.Evaluation where = ObjectiveArea.of(location.type(), binding.location().get(), radius)
                .evaluateBlock(dimension, pos);
        switch (where.verdict()) {
            case WRONG_DIMENSION -> {
                return WorkOutcome.refused(WorkOutcome.Reason.WRONG_DIMENSION);
            }
            case OUTSIDE -> {
                return WorkOutcome.outside(where.blocksOutside());
            }
            default -> {
            }
        }
        if (!commit) {
            return progress.hasVisited(dimension, pos)
                    ? WorkOutcome.refused(WorkOutcome.Reason.ALREADY_COUNTED) : WorkOutcome.CREDITED;
        }
        if (!progress.addVisited(dimension, pos)) {
            return WorkOutcome.refused(WorkOutcome.Reason.ALREADY_COUNTED);
        }
        progress.add(1);
        return WorkOutcome.CREDITED;
    }

    @Override
    public Component workLine() {
        return Component.translatable("mcaquests.rule.work.place", count, block.describe());
    }

    @Override
    public boolean placesBlocks() {
        return true;
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        location.validate("Quest '" + questId + "': objective[" + index + "] location", errors);
    }
}
