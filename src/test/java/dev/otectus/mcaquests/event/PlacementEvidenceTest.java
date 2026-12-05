package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A placement is counted as the logical objects it made (1.8.1): four beds are four beds, a bulk
 * placement of independent blocks is each block, a duplicate report is one, and a placement that did not
 * survive its listeners counts nothing.
 */
class PlacementEvidenceTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static PlacementEvidence.Placed placed(BlockPos pos, BlockState state) {
        return new PlacementEvidence.Placed(pos, state, AIR);
    }

    @Test
    @DisplayName("a bed's foot and head are one bed, counted at the foot")
    void bedIsOneObject() {
        BlockPos foot = new BlockPos(0, 64, 0);
        BlockState footState = Blocks.WHITE_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT);
        BlockState headState = footState.setValue(BedBlock.PART, BedPart.HEAD);
        BlockPos head = foot.relative(Direction.NORTH);
        List<PlacementEvidence.Placed> objects = PlacementEvidence.logicalObjects(
                List.of(placed(foot, footState), placed(head, headState)));
        assertEquals(1, objects.size());
        assertEquals(foot, objects.get(0).pos());
        assertEquals(BedPart.FOOT, objects.get(0).state().getValue(BedBlock.PART));
        // Reported head first, the bed is still counted once, at its foot.
        assertEquals(List.of(foot), PlacementEvidence.logicalObjects(
                List.of(placed(head, headState), placed(foot, footState))).stream().map(PlacementEvidence.Placed::pos).toList());
    }

    @Test
    @DisplayName("a door and a tall flower are one object each, counted at the lower half")
    void doubleBlocksAreOneObject() {
        BlockPos lower = new BlockPos(5, 64, 5);
        BlockState doorLower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState doorUpper = doorLower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        assertEquals(List.of(lower), PlacementEvidence.logicalObjects(
                        List.of(placed(lower, doorLower), placed(lower.above(), doorUpper))).stream()
                .map(PlacementEvidence.Placed::pos).toList());
        BlockState flowerLower = Blocks.SUNFLOWER.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState flowerUpper = flowerLower.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);
        assertEquals(1, PlacementEvidence.logicalObjects(
                List.of(placed(lower, flowerLower), placed(lower.above(), flowerUpper))).size());
    }

    @Test
    @DisplayName("independent blocks placed together each count; a repeated snapshot and air do not")
    void bulkPlacement() {
        BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState();
        List<PlacementEvidence.Placed> objects = PlacementEvidence.logicalObjects(List.of(
                placed(new BlockPos(0, 64, 0), bricks),
                placed(new BlockPos(1, 64, 0), bricks),
                placed(new BlockPos(0, 64, 0), bricks),
                placed(new BlockPos(2, 64, 0), AIR),
                placed(new BlockPos(3, 64, 0), bricks)));
        assertEquals(List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(3, 64, 0)),
                objects.stream().map(PlacementEvidence.Placed::pos).toList());
    }

    @Test
    @DisplayName("four beds in one action are four beds, not eight halves")
    void fourBeds() {
        BlockState foot = Blocks.WHITE_BED.defaultBlockState()
                .setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, BedPart.FOOT);
        BlockState head = foot.setValue(BedBlock.PART, BedPart.HEAD);
        List<PlacementEvidence.Placed> raw = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            BlockPos at = new BlockPos(0, 64, i * 2);
            raw.add(placed(at, foot));
            raw.add(placed(at.relative(Direction.EAST), head));
        }
        assertEquals(4, PlacementEvidence.logicalObjects(raw).size());
    }

    @Test
    @DisplayName("a placement still standing counts; one rolled back by a later veto does not")
    void survivalCheck() {
        BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState();
        PlacementEvidence.Placed brick = placed(new BlockPos(0, 64, 0), bricks);
        assertTrue(PlacementEvidence.stillPlaced(brick, bricks));
        assertFalse(PlacementEvidence.stillPlaced(brick, AIR), "restored to what it replaced: vetoed");
        BlockState wall = Blocks.COBBLESTONE_WALL.defaultBlockState();
        PlacementEvidence.Placed walled = placed(new BlockPos(1, 64, 0), wall);
        assertTrue(PlacementEvidence.stillPlaced(walled, wall.setValue(net.minecraft.world.level.block.WallBlock.UP, false)),
                "a neighbour reshaping a wall after it lands is still the wall that was placed");
    }

    @Test
    @DisplayName("a doubled slab rolled back to a single slab is not mistaken for a surviving placement")
    void sameBlockReplacementNeedsTheExactState() {
        BlockState single = Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState doubled = single.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        PlacementEvidence.Placed doubling = new PlacementEvidence.Placed(new BlockPos(0, 64, 0), doubled, single);
        assertTrue(PlacementEvidence.stillPlaced(doubling, doubled));
        assertFalse(PlacementEvidence.stillPlaced(doubling, single), "the restoration leaves the same block behind");
    }
}
