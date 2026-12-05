package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.quest.guidance.ActionLens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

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
public record InspectTargetC2SPacket(int sequence, int entityId, BlockPos pos, Direction face) {

    public static InspectTargetC2SPacket entity(int sequence, int entityId) {
        return new InspectTargetC2SPacket(sequence, entityId, BlockPos.ZERO, Direction.UP);
    }

    public static InspectTargetC2SPacket block(int sequence, BlockPos pos, Direction face) {
        return new InspectTargetC2SPacket(sequence, -1, pos, face);
    }

    public static void encode(InspectTargetC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.sequence);
        buf.writeVarInt(msg.entityId + 1);
        buf.writeBlockPos(msg.pos);
        buf.writeEnum(msg.face);
    }

    public static InspectTargetC2SPacket decode(FriendlyByteBuf buf) {
        return new InspectTargetC2SPacket(buf.readVarInt(), buf.readVarInt() - 1, buf.readBlockPos(),
                buf.readEnum(Direction.class));
    }

    public static void handle(InspectTargetC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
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
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new InspectResultS2CPacket(msg.sequence, result));
        });
        context.setPacketHandled(true);
    }
}
