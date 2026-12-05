package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;

import java.util.Optional;

/**
 * One building MCA has registered for a village, as enumerated across the whole village rather than
 * looked up at a position.
 *
 * <p>Separate from {@link TownsteadBuildingView} on purpose. That view comes from Townstead's
 * positional API and carries full bounds; this one comes from MCA's building registry and honestly
 * carries only what that registry cheaply gives — half-filling the richer record with a centre
 * repeated as its own min and max would read like real bounds and quietly break any objective that
 * trusted them.
 *
 * <p>Buildings are an <b>MCA</b> concept that Townstead contributes type ids to, which is why counting
 * docks in a village is an MCA read cross-referenced against Townstead's ids rather than a Townstead
 * call. Tier parsing is shared with {@link TownsteadBuildingView} so the two can never disagree.
 */
public record TownsteadVillageBuilding(int id, String type, int size, BlockPos center, Optional<Boolean> complete) {

    public TownsteadVillageBuilding {
        complete = complete == null ? Optional.empty() : complete;
    }

    /** The shape before 1.8.2, for a registry read that says nothing about completeness. */
    public TownsteadVillageBuilding(int id, String type, int size, BlockPos center) {
        this(id, type, size, center, Optional.empty());
    }

    /**
     * True when the building is known to be complete (1.8.2). A read that could not say counts as complete,
     * as every registered building did before MCA exposed the flag; {@code false} means MCA reported the
     * building as missing blocks its type requires.
     */
    public boolean completeOrUnknown() {
        return complete.orElse(true);
    }

    /** The tier in a {@code _lN} suffix, or {@code 1} for an untiered building. */
    public int level() {
        return TownsteadBuildingView.levelOf(type);
    }

    /** The type id with any {@code _lN} suffix removed, so all three dock levels share a family. */
    public String family() {
        return TownsteadBuildingView.familyOf(type);
    }

    /** True when this building is the named type or a tier of it: {@code dock} matches {@code dock_l2}. */
    public boolean matches(String wanted) {
        return type.equals(wanted) || family().equals(wanted);
    }
}
