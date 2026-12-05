package dev.otectus.mcaquests.quest.target;

import dev.otectus.mcaquests.project.scope.ScopeGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 1.8.1 area rule: a village anchor's work counts in a horizontal circle, a point anchor's in a
 * sphere, always in the bound world, with an inclusive boundary — and the outline the client draws is
 * the predicate the server credits by.
 */
class ObjectiveAreaTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation NETHER = ResourceLocation.withDefaultNamespace("the_nether");

    /** The reported well: a vanilla-located village centre at (-272, 0, 48), radius 12. */
    private static ObjectiveArea well() {
        return ObjectiveArea.of(LocationAnchor.Type.NEAREST_VILLAGE,
                FrozenLocation.vanillaVillage(new BlockPos(-272, 0, 48), OVERWORLD), 12);
    }

    @Test
    @DisplayName("the reported placement at Y 146 near a Y 0 village centre counts")
    void reportedWellPlacementCounts() {
        ObjectiveArea.Evaluation at146 = well().evaluateBlock(OVERWORLD, new BlockPos(-270, 146, 50));
        assertTrue(at146.inside(), "horizontal squared distance 8 is inside a 12-block circle");
        assertEquals(8L, at146.distanceSquared());
    }

    @Test
    @DisplayName("the same X/Z counts at sea level, underground and on a mountain")
    void heightNeverVetoesAVillageArea() {
        for (int y : new int[]{63, -40, 0, 146, 300}) {
            assertTrue(well().evaluateBlock(OVERWORLD, new BlockPos(-270, y, 50)).inside(), "y=" + y);
        }
    }

    @Test
    @DisplayName("a village whose centre really is at Y 0 behaves the same, with no special case")
    void genuineYZeroVillage() {
        ObjectiveArea mca = ObjectiveArea.of(LocationAnchor.Type.HOME_VILLAGE,
                FrozenLocation.village(new BlockPos(100, 0, 100), OVERWORLD, 7), 12);
        assertTrue(mca.evaluateBlock(OVERWORLD, new BlockPos(105, 0, 105)).inside());
        assertTrue(mca.evaluateBlock(OVERWORLD, new BlockPos(105, 90, 105)).inside());
        assertEquals(ObjectiveArea.Metric.HORIZONTAL, mca.metric());
        assertFalse(mca.approximate(), "an MCA centre is not a locator estimate");
    }

    @Test
    @DisplayName("exactly 12 blocks counts and one block further does not, with the distance reported")
    void inclusiveBoundary() {
        assertTrue(well().evaluateBlock(OVERWORLD, new BlockPos(-260, 70, 48)).inside(), "dx = 12");
        ObjectiveArea.Evaluation beyond = well().evaluateBlock(OVERWORLD, new BlockPos(-260, 70, 49));
        assertFalse(beyond.inside(), "dx = 12, dz = 1");
        assertEquals(ObjectiveArea.Verdict.OUTSIDE, beyond.verdict());
        assertEquals(1, beyond.blocksOutside());
        ObjectiveArea.Evaluation far = well().evaluateBlock(OVERWORLD, new BlockPos(-232, 70, 48));
        assertEquals(28, far.blocksOutside(), "40 away from a 12-block radius is 28 outside");
    }

    @Test
    @DisplayName("a bed, workstation or coordinate keeps its 3D range: no false credit from the village fix")
    void pointAnchorsStaySpheres() {
        for (LocationAnchor.Type type : new LocationAnchor.Type[]{LocationAnchor.Type.BED,
                LocationAnchor.Type.WORKSTATION, LocationAnchor.Type.COORDS, LocationAnchor.Type.GIVER_POS,
                LocationAnchor.Type.VILLAGER, LocationAnchor.Type.TOWNSTEAD_BUILDING}) {
            ObjectiveArea bed = ObjectiveArea.of(type, FrozenLocation.live(new BlockPos(10, 64, 10), OVERWORLD,
                    OptionalInt.empty(), FrozenLocation.Provenance.ENTITY), 12);
            assertEquals(ObjectiveArea.Metric.SPHERE, bed.metric(), type.name());
            assertTrue(bed.evaluateBlock(OVERWORLD, new BlockPos(10, 70, 10)).inside(), type.name());
            assertFalse(bed.evaluateBlock(OVERWORLD, new BlockPos(10, 100, 10)).inside(),
                    type + ": 36 blocks above the bed is not within 12 of it");
        }
    }

    @Test
    @DisplayName("the village anchors are horizontal whoever placed them; nothing is inferred from a Y value")
    void metricFollowsAnchorType() {
        assertEquals(ObjectiveArea.Metric.HORIZONTAL, ObjectiveArea.metricFor(LocationAnchor.Type.HOME_VILLAGE));
        assertEquals(ObjectiveArea.Metric.HORIZONTAL, ObjectiveArea.metricFor(LocationAnchor.Type.NEAREST_VILLAGE));
        assertEquals(ObjectiveArea.Metric.HORIZONTAL, ObjectiveArea.metricFor(LocationAnchor.Type.NEAREST_OTHER_VILLAGE));
        ObjectiveArea atZero = ObjectiveArea.of(LocationAnchor.Type.COORDS, FrozenLocation.live(new BlockPos(0, 0, 0),
                OVERWORLD, OptionalInt.empty(), FrozenLocation.Provenance.POSITION), 12);
        assertEquals(ObjectiveArea.Metric.SPHERE, atZero.metric(), "coordinates at Y 0 are still a point");
    }

    @Test
    @DisplayName("identical coordinates in another world never count")
    void otherDimensionIsRefusedFirst() {
        ObjectiveArea.Evaluation nether = well().evaluateBlock(NETHER, new BlockPos(-270, 146, 50));
        assertEquals(ObjectiveArea.Verdict.WRONG_DIMENSION, nether.verdict());
        assertEquals(ObjectiveArea.Verdict.WRONG_DIMENSION,
                well().evaluatePoint(NETHER, -271.5, 70, 48.5).verdict());
    }

    @Test
    @DisplayName("a kill at Y 146 near a Y 0 village centre counts; one outside the circle does not")
    void defenceUsesTheSameArea() {
        ObjectiveArea gate = ObjectiveArea.of(LocationAnchor.Type.HOME_VILLAGE,
                FrozenLocation.village(new BlockPos(-272, 0, 48), OVERWORLD, 3), 20);
        assertTrue(gate.evaluatePoint(OVERWORLD, -262.5, 146.0, 58.5).inside());
        assertFalse(gate.evaluatePoint(OVERWORLD, -240.0, 146.0, 48.5).inside());
    }

    @Test
    @DisplayName("world-border coordinates do not overflow")
    void extremeCoordinates() {
        ObjectiveArea edge = ObjectiveArea.of(LocationAnchor.Type.NEAREST_VILLAGE,
                FrozenLocation.vanillaVillage(new BlockPos(29_999_984, 0, -29_999_984), OVERWORLD), 64);
        ObjectiveArea.Evaluation across = edge.evaluateBlock(OVERWORLD, new BlockPos(-29_999_984, 0, 29_999_984));
        assertEquals(ObjectiveArea.Verdict.OUTSIDE, across.verdict());
        assertTrue(across.distanceSquared() > 0, "no wrap-around into a negative distance");
        assertTrue(across.blocksOutside() > 0);
    }

    @Test
    @DisplayName("the outline drawn is exactly the area credited, block for block")
    void outlineAgreesWithPredicate() {
        BlockPos centre = new BlockPos(-272, 0, 48);
        ScopeGeometry outline = ScopeGeometry.horizontalRadius(OVERWORLD, centre, 12);
        assertTrue(outline.exact());
        for (int dx = -15; dx <= 15; dx++) {
            for (int dz = -15; dz <= 15; dz++) {
                BlockPos at = new BlockPos(centre.getX() + dx, 146, centre.getZ() + dz);
                boolean credited = well().evaluateBlock(OVERWORLD, at).inside();
                assertEquals(credited, outline.contains(OVERWORLD, at), "dx=" + dx + " dz=" + dz);
                assertEquals(credited, outline.blocksOutside(at) == 0, "dx=" + dx + " dz=" + dz);
            }
        }
        assertFalse(outline.contains(NETHER, centre));
    }

    @Test
    @DisplayName("a vanilla-located centre is approximate; the boundary is still exact")
    void vanillaCentreIsLabelledApproximate() {
        assertTrue(well().approximate());
        assertEquals(FrozenLocation.Provenance.VANILLA_VILLAGE, well().provenance());
    }

    @Test
    @DisplayName("a located village start is accepted only within the anchor's own radius, horizontally")
    void fallbackCandidateIsBoundedBySelectionRadius() {
        BlockPos giver = new BlockPos(0, 70, 0);
        assertTrue(LocationAnchor.withinSelection(giver, new BlockPos(96, 0, 0), 96));
        assertFalse(LocationAnchor.withinSelection(giver, new BlockPos(96, 0, 1), 96));
        assertTrue(LocationAnchor.withinSelection(giver, new BlockPos(60, -64, 60), 96), "Y is not measured");
        assertEquals(1, LocationAnchor.vanillaSearchRegions(96));
        assertEquals(1, LocationAnchor.vanillaSearchRegions(128));
        assertEquals(16, LocationAnchor.vanillaSearchRegions(2048));
        assertEquals(100, LocationAnchor.vanillaSearchRegions(1_000_000), "never beyond the old ceiling");
    }
}
