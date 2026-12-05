package dev.otectus.mcaquests.quest.condition.leaf;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Far from the village" is measured on the ground (1.8.1): a village centre's Y is not a distance. */
class GiverDistanceHorizontalTest {

    @Test
    @DisplayName("a giver in their own square below a hill-top centre is not far from home")
    void heightIsNotDistance() {
        BlockPos centre = new BlockPos(0, 140, 0);
        assertFalse(GiverDistanceFromVillageCondition.farEnough(centre, new BlockPos(10, 64, 10), 64),
                "76 blocks below but 14 across: in the village");
        assertTrue(GiverDistanceFromVillageCondition.farEnough(centre, new BlockPos(64, 140, 0), 64),
                "exactly 64 across counts as far enough");
        assertFalse(GiverDistanceFromVillageCondition.farEnough(centre, new BlockPos(63, 140, 0), 64));
        assertTrue(GiverDistanceFromVillageCondition.farEnough(centre, new BlockPos(5, 5, 5), 0), "no minimum");
    }
}
