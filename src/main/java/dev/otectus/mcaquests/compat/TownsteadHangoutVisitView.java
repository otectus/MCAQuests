package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.UUID;

/**
 * One villager's visit to a Townstead hangout venue (1.8.2).
 *
 * <p>{@link #phase()} is {@code traveling}, {@code present}, {@code complete} or {@code interrupted}. A visit
 * that has started is not a visit that happened: only Townstead's end-of-visit report says whether it
 * succeeded, and that report may arrive for a villager who is no longer loaded.
 */
public record TownsteadHangoutVisitView(UUID visitId, UUID visitor, ResourceLocation dimension,
                                        ResourceLocation venue, int buildingId, BlockPos venueAnchor, String phase,
                                        long createdAt, long presentAt, String exitReason) {

    public TownsteadHangoutVisitView {
        phase = phase == null ? "" : phase.toLowerCase(Locale.ROOT);
        exitReason = exitReason == null ? "" : exitReason;
    }
}
