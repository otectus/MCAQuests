package dev.otectus.mcaquests.narrative.civic;

import dev.otectus.mcaquests.api.integration.BlockPermissionContract;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.UUID;

/**
 * Mediates land-claim & structural boundary checks against registered {@link BlockPermissionContract}s
 * (Runecraft §04 / §13 / §14 T13).
 *
 * <p>When a claim owner or permission contract denies block modification, Quests never forces blocks
 * onto protected ground and degrades cleanly to a virtual/ledger chronicle record or player-built
 * equivalent recognition.
 */
public final class BlockPermissionGuard {

    public record PlacementDecision(
            boolean physicalBlockAllowed,
            boolean virtualFallbackRecommended,
            @Nullable String deniedByProviderId) {
    }

    private BlockPermissionGuard() {
    }

    public static PlacementDecision evaluateBlockPlacement(
            @Nullable ServerPlayer actor,
            @Nullable UUID settlementOwner,
            ResourceLocation dimension,
            BlockPos pos,
            String context) {
        for (BlockPermissionContract contract : IntegrationContracts.blockPermissionContracts()) {
            try {
                if (!contract.canModifyBlock(actor, settlementOwner, dimension, pos, context)) {
                    return new PlacementDecision(false, true, contract.providerId());
                }
            } catch (Throwable ignored) {
                return new PlacementDecision(false, true, contract.providerId());
            }
        }
        return new PlacementDecision(true, false, null);
    }

    /**
     * Recognizes a player-built equivalent structure/work (e.g. cobblestone/plank span for a bridge)
     * alongside formal schematic projects so solo builders are never forced into duplicate placement.
     */
    public static boolean recognizesPlayerBuiltEquivalent(String requiredStructureTag, Set<String> observedStructureTags) {
        if (requiredStructureTag == null || requiredStructureTag.isBlank()) {
            return true;
        }
        if (observedStructureTags == null || observedStructureTags.isEmpty()) {
            return false;
        }
        if (observedStructureTags.contains(requiredStructureTag)) {
            return true;
        }
        return switch (requiredStructureTag) {
            case "bridge_crossing" -> observedStructureTags.contains("player_bridge") || observedStructureTags.contains("ford_stones");
            case "notice_post" -> observedStructureTags.contains("player_notice_board") || observedStructureTags.contains("signpost");
            case "landmark_plaque" -> observedStructureTags.contains("chronicle_entry") || observedStructureTags.contains("virtual_plaque");
            default -> false;
        };
    }
}
