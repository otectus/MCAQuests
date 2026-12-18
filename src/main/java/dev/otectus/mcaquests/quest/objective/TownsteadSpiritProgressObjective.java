package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadSpiritView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when a village's spirit has grown far enough (Townstead spec §5.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_spirit_progress",
 *   "spirit": "industrious",
 *   "points_delta": 60,
 *   "target_tier": 2
 * }
 * }</pre>
 *
 * <p>Spirit accrues from what a village builds, so this is the long-horizon "make this place into
 * something" objective. {@code points_delta} measures from a baseline frozen at accept; {@code
 * target_tier} is absolute. When {@code spirit} names one, points are that spirit's; otherwise they
 * are the village total.
 */
public record TownsteadSpiritProgressObjective(Optional<String> spirit, OptionalInt pointsDelta,
                                               OptionalInt targetTier)
        implements PollingObjective, TownsteadObjective {

    private static final String K_PATH = "spirit.points";

    /**
     * Split from {@link #CODEC} so the record type can be inferred: chaining flatXmap straight
     * onto RecordCodecBuilder.create leaves it with no target type to infer from.
     */
    private static final MapCodec<TownsteadSpiritProgressObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(Codec.STRING, "spirit")
                            .forGetter(TownsteadSpiritProgressObjective::spirit),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "points_delta")
                            .forGetter((TownsteadSpiritProgressObjective o) -> box(o.pointsDelta())),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "target_tier")
                            .forGetter((TownsteadSpiritProgressObjective o) -> box(o.targetTier()))
            ).apply(instance, (spirit, delta, tier) ->
                    new TownsteadSpiritProgressObjective(spirit, unbox(delta), unbox(tier))));

    /** Validated at parse time, so a contradictory goal fails the reload rather than a quest. */
    // mapCodec(...)...codec(), never create(...) chained: a Codec that is not a MapCodecCodec
    // makes DFU's dispatch look for the fields under a nested "value" key instead of inline
    // beside "type". See DispatchedCodecInlinesTest.
    public static final Codec<TownsteadSpiritProgressObjective> CODEC =
            BASE.flatXmap(TownsteadSpiritProgressObjective::validateGoal, DataResult::success).codec();

    private static DataResult<TownsteadSpiritProgressObjective> validateGoal(
            TownsteadSpiritProgressObjective objective) {
        if (objective.pointsDelta.isEmpty() && objective.targetTier.isEmpty()) {
            return DataResult.error(() ->
                    "townstead_spirit_progress needs 'points_delta' or 'target_tier'");
        }
        if (objective.pointsDelta.isPresent() && objective.targetTier.isPresent()) {
            return DataResult.error(() -> "townstead_spirit_progress takes one of 'points_delta' or "
                    + "'target_tier', not both: one is relative and the other absolute");
        }
        return DataResult.success(objective);
    }

    private static Optional<Integer> box(OptionalInt value) {
        return value.isPresent() ? Optional.of(value.getAsInt()) : Optional.empty();
    }

    private static OptionalInt unbox(Optional<Integer> value) {
        return value.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_SPIRIT_PROGRESS;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_SPIRIT);
    }

    /** Spirit only moves while Townstead's spirit system runs in this world (1.8.2). */
    @Override
    public Set<String> requiredSystems() {
        return Set.of(dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.SPIRIT);
    }

    @Override
    public int required() {
        return pointsDelta.orElseGet(() -> targetTier.orElse(1));
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(required(), progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= required();
    }

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        dev.otectus.mcaquests.compat.TownsteadBridge bridge = dev.otectus.mcaquests.compat.TownsteadBridge.Holder.get();
        if (!bridge.isAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.unavailable"));
        }
        if (!bridge.has(TownsteadCapability.READ_SPIRIT)) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.capability_missing"));
        }
        Optional<dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker> blocker = featureBlocker();
        if (blocker.isPresent()) {
            return Optional.of(blocker.get().reason());
        }
        OptionalInt village = McaCompat.getHomeVillageId(context.villager());
        if (village.isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.no_home_village"));
        }
        if (context.mca().townstead().spirit(context.level(), village.getAsInt()).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.unofferable.townstead_census_unreadable"));
        }
        return Optional.empty();
    }

    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               ServerLevel level) {
        if (pointsDelta.isEmpty()) {
            return;
        }
        TownsteadSpiritView view = read(active, level);
        if (view != null) {
            TownsteadBaseline.freeze(progress, "spirit", K_PATH, null, points(view), level.getGameTime());
        }
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        ServerLevel level = (ServerLevel) player.level();
        TownsteadSpiritView view = read(quest, level);
        if (view == null) {
            return false;
        }
        if (pointsDelta.isPresent() && !TownsteadBaseline.isFrozen(progress)) {
            return false;
        }

        int reached;
        if (targetTier.isPresent()) {
            reached = effectiveTier(view);
        } else {
            OptionalDouble baseline = TownsteadBaseline.number(progress);
            reached = baseline.isEmpty() ? 0 : (int) Math.max(0, points(view) - baseline.getAsDouble());
        }
        if (reached <= progress.count()) {
            return false; // spirit can fall when a building is lost; never walk the player backwards
        }
        progress.setCount(Math.min(required(), reached));
        return true;
    }

    private int points(TownsteadSpiritView view) {
        return spirit.map(view::pointsFor).orElseGet(view::total);
    }

    private int effectiveTier(TownsteadSpiritView view) {
        if (spirit.isEmpty()) {
            return view.tier();
        }
        String target = spirit.get();
        if (view.pointsFor(target) <= 0) {
            return 0;
        }
        if (target.equalsIgnoreCase(view.primaryId()) || target.equalsIgnoreCase(view.secondaryId())) {
            return view.tier();
        }
        return 0;
    }

    @Nullable
    private TownsteadSpiritView read(ActiveQuest active, ServerLevel level) {
        Optional<TownsteadVillageRef> bound = TownsteadVillageRef.accepted(active);
        if (bound.isPresent()) {
            TownsteadVillageRef ref = bound.get();
            ServerLevel villageLevel = ref.dimension().equals(level.dimension().location())
                    ? level : ref.level(level.getServer());
            return villageLevel == null ? null
                    : new TownsteadEvaluation().spirit(villageLevel, ref.villageId()).orElse(null);
        }
        Entity giver = level.getEntity(active.villagerUuid());
        if (giver == null) {
            return null;
        }
        OptionalInt village = McaCompat.getHomeVillageId(giver);
        return village.isEmpty()
                ? null
                : new TownsteadEvaluation().spirit(level, village.getAsInt()).orElse(null);
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        if (targetTier.isEmpty()) {
            return false;
        }
        OptionalInt village = McaCompat.getHomeVillageId(context.villager());
        return village.isPresent() && context.mca().townstead()
                .spirit(context.level(), village.getAsInt())
                .map(view -> effectiveTier(view) >= targetTier.getAsInt())
                .orElse(false);
    }

    /**
     * Four wordings rather than one with an argument that is sometimes blank. "Raise the village to
     * spirit tier 2 " -- with a trailing space where the spirit should have been -- is what the single
     * key produced whenever the goal named no particular spirit, which is most of the time.
     */
    @Override
    public Component describe() {
        boolean tier = targetTier.isPresent();
        if (spirit.isEmpty()) {
            return Component.translatable(tier
                    ? "mcaquests.objective.townstead_spirit_tier_any"
                    : "mcaquests.objective.townstead_spirit_points_any", required());
        }
        return Component.translatable(tier
                        ? "mcaquests.objective.townstead_spirit_tier"
                        : "mcaquests.objective.townstead_spirit_points",
                required(), TownsteadNames.spirit(spirit.get()));
    }
}
