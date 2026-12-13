package dev.otectus.mcaquests.api.integration;

import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Generic extension contract for inspecting item craftsmanship quality, maker provenance, and
 * material properties (used by built-in Immersive/RPGLore/RunicSkills adapters and future Lorecraft).
 */
public interface ItemQualityAdapter {

    record QualityInspection(
            int score,
            String grade,
            @Nullable UUID makerUuid,
            @Nullable String makerName,
            boolean playerCrafted,
            double conditionRatio,
            Set<String> provenanceTags,
            String providerId) {
    }

    String adapterId();

    Optional<QualityInspection> inspect(ItemStack stack);
}
