package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.quest.guidance.ActionLens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client to server: the Action Lens is asking about the villager, creature or block under the
 * crosshair (1.9.0).
 *
 * <p>Sent when the thing looked at changes, never every frame, and rate-limited with every other
 * request. Everything in it is a claim the server checks: the entity must exist in the sender's own
 * level, alive and within {@code guidanceInspectDistance}; the block must be loaded and within the
 * same distance. A request that fails those checks is answered "unrelated", exactly as an honest
 * request about an irrelevant block is, so nothing can be learned from the difference.
 *
 * @param sequence echoed in the answer, so a reply that arrives after the player has looked away is dropped
 * @param entityId the entity's network id, or -1 when asking about a block
 */
public record InspectTargetC2SPacket(int sequence, int entityId, BlockPos pos, Direction face) implements CustomPacketPayload {

    public static final Type<InspectTargetC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "inspect_target"));

    public static final StreamCodec<RegistryFriendlyByteBuf, InspectTargetC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(InspectTargetC2SPacket::encode, InspectTargetC2SPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static InspectTargetC2SPacket entity(int sequence, int entityId) {
        return new InspectTargetC2SPacket(sequence, entityId, BlockPos.ZERO, Direction.UP);
    }

    public static InspectTargetC2SPacket block(int sequence, BlockPos pos, Direction face) {
        return new InspectTargetC2SPacket(sequence, -1, pos, face);
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(this.sequence);
        buf.writeVarInt(this.entityId + 1);
        buf.writeBlockPos(this.pos);
        buf.writeEnum(this.face);
    }

    public static InspectTargetC2SPacket decode(RegistryFriendlyByteBuf buf) {
        return new InspectTargetC2SPacket(buf.readVarInt(), buf.readVarInt() - 1, buf.readBlockPos(),
                buf.readEnum(Direction.class));
    }

    public static void handle(InspectTargetC2SPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !PacketRequests.allow(player)) {
            return;
        }
        ActionLens.Result result;
        if (msg.entityId >= 0) {
            Entity target = player.level().getEntity(msg.entityId);
            result = target == null || target == player ? ActionLens.Result.UNRELATED
                    : ActionLens.inspectEntity(player, target);
        } else {
            result = ActionLens.inspectBlock(player, msg.pos, msg.face);
        }
        PacketDistributor.sendToPlayer(player, new InspectResultS2CPacket(msg.sequence, result));
    }
}
