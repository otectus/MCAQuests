package dev.otectus.mcaquests.mixin;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards MCA: Quests screens against spurious {@code ClientboundContainerClosePacket(0)} closes.
 *
 * <p>MCA's {@code EntityCommandHandler#stopInteracting} calls {@code ServerPlayer#closeContainer()}
 * even though villager interaction uses no server container menu, sending a container-close packet
 * for {@code containerId == 0} whose client handler unconditionally runs {@code setScreen(null)}.
 * Cancelling only when {@code containerId == 0}, the player's open menu is still their own
 * {@code inventoryMenu}, and an MCA: Quests screen is active leaves real container closes
 * completely untouched while preventing villagers going home or expiring interaction leases from
 * abruptly dismissing an open quest screen.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerContainerCloseMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(
            method = "handleContainerClose",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;clientSideCloseContainer()V"
            ),
            cancellable = true
    )
    private void mcaquests$ignoreSpuriousInventoryClose(ClientboundContainerClosePacket packet, CallbackInfo ci) {
        if (packet.getContainerId() == 0
                && this.minecraft.player != null
                && this.minecraft.player.containerMenu == this.minecraft.player.inventoryMenu
                && QuestClientHandlers.isProtectedQuestsScreen(this.minecraft.screen)) {
            ci.cancel();
        }
    }
}
