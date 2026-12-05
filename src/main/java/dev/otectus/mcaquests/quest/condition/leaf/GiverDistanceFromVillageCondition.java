package dev.otectus.mcaquests.quest.condition.leaf;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import net.minecraft.core.BlockPos;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Offered only when the giver villager is at least {@code min_distance} blocks from the center of its MCA
 * home village (and, when {@code require_outside_border} is set, also outside the village border). This is
 * the gate for "out in the wilds" content such as lead-style escorts — pair it with
 * {@code mcaquests:time} {@code NIGHT} via {@code any_of} for "far from home, or after dark".
 *
 * <p>Fails safe to <b>not met</b> when the giver has no home village or its center cannot be resolved, so a
 * villager standing in its own square is never offered an "escort me home" quest.
 */
public record GiverDistanceFromVillageCondition(double minDistance, boolean requireOutsideBorder)
        implements QuestCondition {

    // Validate on the MapCodec, never on a Codec chained off create(...): the dispatch registry
    // takes a MapCodec so the fields stay inline beside "type" rather than under a nested
    // "value" key, which optionalFieldOf would then swallow silently.
    // See DispatchedCodecInlinesTest.
    public static final MapCodec<GiverDistanceFromVillageCondition> CODEC =
            RecordCodecBuilder.<GiverDistanceFromVillageCondition>mapCodec(instance -> instance.group(
                    StrictCodecs.strictOptional(Codec.DOUBLE, "min_distance", 0.0D).forGetter(GiverDistanceFromVillageCondition::minDistance),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_outside_border", false).forGetter(GiverDistanceFromVillageCondition::requireOutsideBorder)
            ).apply(instance, GiverDistanceFromVillageCondition::new))
            .flatXmap(GiverDistanceFromVillageCondition::validate, GiverDistanceFromVillageCondition::validate);

    private static DataResult<GiverDistanceFromVillageCondition> validate(GiverDistanceFromVillageCondition condition) {
        if (condition.minDistance < 0.0D) {
            return DataResult.error(() ->
                    "mcaquests:giver_distance_from_village 'min_distance' must be >= 0, was " + condition.minDistance);
        }
        return DataResult.success(condition);
    }

    /**
     * Whether {@code giver} is at least {@code minDistance} from {@code center}, measured on X and Z only
     * (1.8.1). "Out in the wilds" is a question about how far the giver has walked, and a village centre's
     * Y is an average of its buildings: in three dimensions a villager standing in their own square below
     * a hill-top centre read as far from home and was offered the escort home. Pure, for the tests.
     */
    static boolean farEnough(BlockPos center, BlockPos giver, double minDistance) {
        return minDistance <= 0.0D
                || (double) McaCompat.horizontalDistanceSqr(center, giver) >= minDistance * minDistance;
    }

    @Override
    public QuestConditionType<?> type() {
        return ConditionTypes.GIVER_DISTANCE_FROM_VILLAGE;
    }

    @Override
    public boolean test(QuestContext context) {
        if (!context.mca().hasHomeVillage()) {
            return false;
        }
        Optional<BlockPos> center = context.mca().homeVillageCenter();
        if (center.isEmpty()) {
            return false;
        }
        BlockPos giverPos = context.villager().blockPosition();
        if (!farEnough(center.get(), giverPos, minDistance)) {
            return false;
        }
        if (!requireOutsideBorder) {
            return true;
        }
        OptionalInt villageId = McaCompat.getHomeVillageId(context.villager());
        return villageId.isEmpty()
                || !McaCompat.isWithinVillage(context.level(), villageId.getAsInt(), giverPos);
    }
}
