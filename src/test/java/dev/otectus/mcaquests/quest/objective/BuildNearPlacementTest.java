package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.quest.target.BlockTarget;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mend the Village Well, judged the 1.8.1 way: the reported placement counts, the rules around it hold,
 * and a copy carried over from before 1.8.1 can only go up.
 */
class BuildNearPlacementTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation NETHER = ResourceLocation.withDefaultNamespace("the_nether");

    /** The well as shipped: 8 stone bricks within 12 of the nearest village (selected within 96). */
    private static BuildNearLocationObjective well() {
        return new BuildNearLocationObjective(new BlockTarget(Optional.of(Blocks.STONE_BRICKS), Optional.empty()),
                new LocationAnchor(LocationAnchor.Type.NEAREST_VILLAGE, Optional.of(96), Optional.empty(),
                        Optional.empty()), 12, 8);
    }

    private static LocationAnchor.Binding reportedVillage() {
        return LocationAnchor.Binding.bound(FrozenLocation.vanillaVillage(new BlockPos(-272, 0, 48), OVERWORLD));
    }

    @Test
    @DisplayName("eight unique bricks at Y 146 take the well from 0 to 8")
    void reportedQuestAdvances() {
        BuildNearLocationObjective well = well();
        ObjectiveProgress progress = new ObjectiveProgress();
        for (int i = 0; i < 8; i++) {
            BlockPos at = new BlockPos(-270 + i, 146, 50);
            assertTrue(well.block().matches(Blocks.STONE_BRICKS.defaultBlockState()));
            assertEquals(WorkOutcome.CREDITED, well.judge(progress, reportedVillage(), at, OVERWORLD), "brick " + i);
        }
        assertEquals(8, progress.count());
        assertEquals(WorkOutcome.SATISFIED, well.judge(progress, reportedVillage(), new BlockPos(-272, 146, 48), OVERWORLD),
                "a satisfied objective stops collecting positions");
        assertEquals(8, progress.visitedCount());
    }

    @Test
    @DisplayName("re-placing a counted brick never counts again")
    void samePositionCountsOnce() {
        ObjectiveProgress progress = new ObjectiveProgress();
        BlockPos at = new BlockPos(-270, 146, 50);
        assertTrue(well().judge(progress, reportedVillage(), at, OVERWORLD).credited());
        for (int i = 0; i < 5; i++) {
            WorkOutcome again = well().judge(progress, reportedVillage(), at, OVERWORLD);
            assertEquals(WorkOutcome.Reason.ALREADY_COUNTED, again.reason());
        }
        assertEquals(1, progress.count());
    }

    @Test
    @DisplayName("only the authored material counts: slabs and stairs are not stone bricks")
    void wrongMaterial() {
        BlockTarget bricks = well().block();
        assertTrue(bricks.matches(Blocks.STONE_BRICKS.defaultBlockState()));
        assertFalse(bricks.matches(Blocks.STONE_BRICK_SLAB.defaultBlockState()));
        assertFalse(bricks.matches(Blocks.STONE_BRICK_STAIRS.defaultBlockState()));
        assertFalse(bricks.matches(Blocks.MOSSY_STONE_BRICKS.defaultBlockState()));
    }

    @Test
    @DisplayName("outside the circle, in another world, or with no destination: refused for a stated reason")
    void refusals() {
        ObjectiveProgress progress = new ObjectiveProgress();
        WorkOutcome outside = well().judge(progress, reportedVillage(), new BlockPos(-250, 146, 48), OVERWORLD);
        assertEquals(WorkOutcome.Reason.OUTSIDE_AREA, outside.reason());
        assertEquals(10, outside.blocksOutside());
        assertEquals(WorkOutcome.Reason.WRONG_DIMENSION,
                well().judge(progress, reportedVillage(), new BlockPos(-270, 146, 50), NETHER).reason());
        assertEquals(WorkOutcome.Reason.DESTINATION_PENDING, well().judge(progress,
                LocationAnchor.Binding.of(LocationAnchor.Binding.Status.PENDING), new BlockPos(-270, 146, 50), OVERWORLD).reason());
        assertEquals(WorkOutcome.Reason.DESTINATION_UNAVAILABLE, well().judge(progress,
                LocationAnchor.Binding.of(LocationAnchor.Binding.Status.UNBOUND), new BlockPos(-270, 146, 50), OVERWORLD).reason());
        assertEquals(0, progress.count(), "nothing refused changed the count");
        assertEquals(0, progress.visitedCount(), "and nothing refused was remembered");
    }

    @Test
    @DisplayName("a copy saved with a count and no positions keeps its count; a new brick adds one")
    void legacyCountOnlyProgressNeverDrops() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("count", 5);
        ObjectiveProgress progress = ObjectiveProgress.load(saved);
        assertTrue(well().judge(progress, reportedVillage(), new BlockPos(-270, 146, 50), OVERWORLD).credited());
        assertEquals(6, progress.count(), "1.7.1 set the count to the size of the position set, which would be 1");
    }

    @Test
    @DisplayName("a 1.7.1 position, which has no world, still refuses its coordinates")
    void legacyPositionIsATombstone() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("count", 1);
        saved.putLongArray("visited", new long[]{new BlockPos(-270, 146, 50).asLong()});
        ObjectiveProgress progress = ObjectiveProgress.load(saved);
        assertEquals(WorkOutcome.Reason.ALREADY_COUNTED,
                well().judge(progress, reportedVillage(), new BlockPos(-270, 146, 50), OVERWORLD).reason());
        assertTrue(well().judge(progress, reportedVillage(), new BlockPos(-269, 146, 50), OVERWORLD).credited());
        assertEquals(2, progress.count());
    }

    @Test
    @DisplayName("an explicit-coordinate build far above its radius earns nothing")
    void pointTargetsKeepTheirHeight() {
        BuildNearLocationObjective pad = new BuildNearLocationObjective(
                new BlockTarget(Optional.of(Blocks.STONE_BRICKS), Optional.empty()),
                new LocationAnchor(LocationAnchor.Type.COORDS, Optional.empty(), Optional.empty(),
                        Optional.of(new BlockPos(0, 64, 0))), 8, 4);
        LocationAnchor.Binding coords = LocationAnchor.Binding.bound(FrozenLocation.live(new BlockPos(0, 64, 0),
                OVERWORLD, OptionalInt.empty(), FrozenLocation.Provenance.POSITION));
        ObjectiveProgress progress = new ObjectiveProgress();
        assertEquals(WorkOutcome.Reason.OUTSIDE_AREA, pad.judge(progress, coords, new BlockPos(0, 120, 0), OVERWORLD).reason());
        assertTrue(pad.judge(progress, coords, new BlockPos(3, 66, 3), OVERWORLD).credited());
    }
}
