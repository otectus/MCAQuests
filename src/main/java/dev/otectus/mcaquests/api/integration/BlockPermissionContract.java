package dev.otectus.mcaquests.api.integration;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * SPI negotiating single-owner block/claim placement permissions with Townstead, MCA: Kingdoms, and
 * land-claim mods (Runecraft §04 / T13). Prevents civic projects or plaques from overwriting private land.
 */
public interface BlockPermissionContract {

    String providerId();

    boolean canModifyBlock(@Nullable ServerPlayer actor,
                           @Nullable UUID settlementOwner,
                           ResourceLocation dimension,
                           BlockPos pos,
                           String context);
}
