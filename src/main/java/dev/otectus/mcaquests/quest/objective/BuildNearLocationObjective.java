package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.target.BlockTarget;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.block.state.BlockState;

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

    public static final MapCodec<BuildNearLocationObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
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
    public WorkOutcome credit(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                              BlockState placed, BlockPos pos, ResourceLocation dimension) {
        if (progress.count() >= count) {
            return WorkOutcome.SATISFIED;
        }
        if (!block.matches(placed)) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        return judge(progress, location.binding(player, active), pos, dimension);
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
