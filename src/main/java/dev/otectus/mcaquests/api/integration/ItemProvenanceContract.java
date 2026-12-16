package dev.otectus.mcaquests.api.integration;

import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * SPI inspecting full four-dimensional artisan provenance across Immersive Smithing, Tanning, Jewelry,
 * Enchantment, Brewing, Wool, RPG Lore, and future crafting extensions (Runecraft §09).
 */
public interface ItemProvenanceContract {

    record ProvenanceSnapshot(
            int qualityScore,
            String grade,
            boolean faulty,
            String enchantBindingTier,
            String finish,
            Set<String> hideTraits,
            String cutStyle,
            String patternTag,
            @Nullable UUID makerUuid,
            @Nullable String makerName,
            List<String> inscriptionLines,
            @Nullable UUID artifactUuid,
            boolean reproduction,
            String providerId) {
    }

    String contractId();

    Optional<ProvenanceSnapshot> inspect(ItemStack stack);
}
