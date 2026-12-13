package dev.otectus.mcaquests.narrative.profession;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.UUID;

/**
 * Unified snapshot of an item's craftsmanship, condition, maker provenance, and specialization
 * attributes evaluated without static dependencies on any crafting companion mod.
 */
public record QualitySnapshot(
        int qualityScore,
        String grade,
        double conditionRatio,
        @Nullable UUID makerUuid,
        @Nullable String makerName,
        boolean playerCrafted,
        boolean specializedDataPresent,
        Set<String> properties,
        String providerId) {
}
