package dev.otectus.mcaquests.mixin.mapatlases;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcaquests.compat.mapatlases.AtlasHookManifest;
import dev.otectus.mcaquests.compat.mapatlases.client.AtlasQuestOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "pepjebs.mapatlases.client.AbstractAtlasDisplay", remap = false)
public abstract class AtlasDisplayV7Mixin {
    @Unique private AtlasQuestOverlay.Frame mcaquests$v7Frame;

    @Inject(method = "drawAtlas" + AtlasHookManifest.DRAW_V7, at = @At("HEAD"), require = 0)
    private void mcaquests$begin(GuiGraphics graphics, int x, int y, int width, int height,
            float zoom, @Coerce Object type, int light, MapItemSavedData selected, CallbackInfo ci) {
        mcaquests$v7Frame = AtlasQuestOverlay.begin(this, graphics, x, y, width, height);
    }

    // Upstream names stay literal. Minecraft invocation targets alone are refmap-remapped.
    @Inject(method = "drawMap" + AtlasHookManifest.TILE_V7, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V", remap = true), require = 0)
    private void mcaquests$capture(Player player, PoseStack pose, MultiBufferSource.BufferSource buffers,
            int ix, int iy, @Coerce Object holder, int light, CallbackInfoReturnable<Matrix4f> cir) {
        AtlasQuestOverlay.capture(mcaquests$v7Frame, holder, pose);
    }

    @Inject(method = "drawAtlas" + AtlasHookManifest.DRAW_V7, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V",
            ordinal = 0, shift = At.Shift.AFTER, remap = true), require = 0)
    private void mcaquests$overlay(GuiGraphics graphics, int x, int y, int width, int height,
            float zoom, @Coerce Object type, int light, MapItemSavedData selected, CallbackInfo ci) {
        AtlasQuestOverlay.render(mcaquests$v7Frame, graphics);
    }

    @Inject(method = "drawAtlas" + AtlasHookManifest.DRAW_V7, at = @At("RETURN"), require = 0)
    private void mcaquests$end(GuiGraphics graphics, int x, int y, int width, int height,
            float zoom, @Coerce Object type, int light, MapItemSavedData selected, CallbackInfo ci) {
        mcaquests$v7Frame = null;
    }
}
