package dev.otectus.mcaquests.quest.target;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.OptionalInt;

/**
 * Where an accepted objective's positional work counts, as one value shared by credit, guidance, the
 * player's area outline and operator diagnostics (1.8.1).
 *
 * <p>Before this, {@code build_near_location} and {@code defend_location} each measured a full
 * three-dimensional distance from a resolved anchor, and the anchor's own Y was trusted. A village
 * anchor's Y is not a place anyone builds: MCA's village centre and, more starkly, the vanilla
 * structure locator's chunk corner (always at Y 0) can sit a hundred blocks below a village on a
 * mountain. A player standing three blocks from the marker at Y 146 was refused by a 12-block sphere
 * centred at Y 0, while the HUD — which measures horizontally — said they were there.
 *
 * <p>The metric is decided by what the anchor <em>means</em>, never by the value of a coordinate:
 * <ul>
 *   <li>{@link Metric#HORIZONTAL} for the village anchors ({@code home_village}, {@code nearest_village},
 *       {@code nearest_other_village}), whichever provider placed them. Work anywhere in the X/Z circle
 *       counts, at any height.</li>
 *   <li>{@link Metric#SPHERE} for everything that is a point: a bed, a workstation, a villager, the
 *       giver, explicit coordinates, a registered building. Their Y is real, so their range stays 3D.</li>
 * </ul>
 *
 * <p>Every comparison is on squared distances in {@code long} arithmetic, with an <b>inclusive</b>
 * boundary: a block exactly {@code radius} away counts, one further does not. A block is measured from
 * its own coordinate to the centre's (equivalently, block centre to block centre); an entity from its
 * exact position to the centre block's centre. The outline is drawn on the same convention, so what the
 * client shows as inside is what the server credits.
 *
 * @param dimension   the world the area is in; work in any other world is {@link Verdict#WRONG_DIMENSION}
 *                    before a single coordinate is compared
 * @param anchorType  the anchor this area was resolved from
 * @param provenance  who placed the centre — MCA, the vanilla structure locator, a live entity
 * @param villageId   the MCA village behind it, when there is one; dimension-local, so only meaningful
 *                    together with {@link #dimension}
 * @param center      the credit centre. For a horizontal area its Y is carried, never measured
 * @param radius      the authored radius, unchanged by any of this
 * @param metric      how distance is measured
 * @param approximate true when the centre is a locator's estimate (the vanilla structure start) rather
 *                    than a surveyed position. The boundary itself is still exact around the marker
 */
public record ObjectiveArea(ResourceLocation dimension, LocationAnchor.Type anchorType,
                            FrozenLocation.Provenance provenance, OptionalInt villageId, BlockPos center,
                            int radius, Metric metric, boolean approximate) {

    public enum Metric {
        /** X/Z only: the village anchors. */
        HORIZONTAL,
        /** X/Y/Z: every anchor that is a real point. */
        SPHERE
    }

    public enum Verdict {
        INSIDE, OUTSIDE, WRONG_DIMENSION
    }

    /**
     * One answer: whether the work counts here, and how far out it was for the explanation.
     *
     * @param distanceSquared the squared distance under the area's metric; {@code -1} in another world
     * @param blocksOutside   whole blocks beyond the boundary, {@code 0} when inside
     */
    public record Evaluation(Verdict verdict, long distanceSquared, int blocksOutside) {
        public boolean inside() {
            return verdict == Verdict.INSIDE;
        }
    }

    public ObjectiveArea {
        radius = Math.max(0, radius);
    }

    /** The metric an anchor type is measured with. See the class javadoc for why it is by type. */
    public static Metric metricFor(LocationAnchor.Type type) {
        return switch (type) {
            case HOME_VILLAGE, NEAREST_VILLAGE, NEAREST_OTHER_VILLAGE -> Metric.HORIZONTAL;
            case GIVER_POS, VILLAGER, WORKSTATION, BED, COORDS, TOWNSTEAD_BUILDING -> Metric.SPHERE;
        };
    }

    /** The area around a bound or live destination, measured the way its anchor type means. */
    public static ObjectiveArea of(LocationAnchor.Type type, FrozenLocation location, int radius) {
        return new ObjectiveArea(location.dimension(), type, location.effectiveProvenance(type),
                location.villageId(), location.pos(), radius, metricFor(type), location.approximate());
    }

    /** Whether a block placed (or broken) at {@code pos} in {@code dim} is inside. */
    public Evaluation evaluateBlock(ResourceLocation dim, BlockPos pos) {
        if (!dimension.equals(dim)) {
            return new Evaluation(Verdict.WRONG_DIMENSION, -1L, 0);
        }
        long dx = (long) pos.getX() - center.getX();
        long dy = metric == Metric.SPHERE ? (long) pos.getY() - center.getY() : 0L;
        long dz = (long) pos.getZ() - center.getZ();
        return judge(dx * dx + dy * dy + dz * dz);
    }

    /** Whether an entity standing at {@code x, y, z} in {@code dim} is inside, measured to the centre block's centre. */
    public Evaluation evaluatePoint(ResourceLocation dim, double x, double y, double z) {
        if (!dimension.equals(dim)) {
            return new Evaluation(Verdict.WRONG_DIMENSION, -1L, 0);
        }
        double dx = (center.getX() + 0.5D) - x;
        double dy = metric == Metric.SPHERE ? (center.getY() + 0.5D) - y : 0.0D;
        double dz = (center.getZ() + 0.5D) - z;
        double squared = dx * dx + dy * dy + dz * dz;
        double limit = (double) radius * radius;
        if (squared <= limit) {
            return new Evaluation(Verdict.INSIDE, (long) Math.floor(squared), 0);
        }
        return new Evaluation(Verdict.OUTSIDE, (long) Math.min(Long.MAX_VALUE, Math.ceil(squared)),
                Math.max(1, (int) Math.ceil(Math.sqrt(squared) - radius)));
    }

    private Evaluation judge(long squared) {
        long limit = (long) radius * radius;
        if (squared <= limit) {
            return new Evaluation(Verdict.INSIDE, squared, 0);
        }
        return new Evaluation(Verdict.OUTSIDE, squared, Math.max(1, (int) Math.ceil(Math.sqrt((double) squared) - radius)));
    }
}
