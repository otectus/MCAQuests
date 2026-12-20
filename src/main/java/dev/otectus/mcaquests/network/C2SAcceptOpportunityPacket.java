package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server (protocol 25): accepts a live emergent opportunity server-authoritatively with
 * optimistic revision matching and shared request-budget protection (HIGH-03, MED-01, MED-02 / T4.1).
 */
public record C2SAcceptOpportunityPacket(UUID opportunityId, int expectedRevision) {

    public static void encode(C2SAcceptOpportunityPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.opportunityId);
        buf.writeVarInt(msg.expectedRevision);
    }

    public static C2SAcceptOpportunityPacket decode(FriendlyByteBuf buf) {
        return new C2SAcceptOpportunityPacket(buf.readUUID(), buf.readVarInt());
    }

    public static void handle(C2SAcceptOpportunityPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer sender = context.getSender();
            if (sender == null || !sender.isAlive() || sender.isRemoved() || sender.isSpectator()) {
                return;
            }
            if (msg.opportunityId == null || msg.expectedRevision <= 0) {
                WorldAffairsSync.markDirty(sender);
                return;
            }
            QuestManager.OpportunityAcceptResult eval = QuestManager.acceptOpportunity(
                    sender, msg.opportunityId, msg.expectedRevision);
            boolean accepted = eval.eligible();
            WorldAffairsSync.markDirty(sender);
            Component title = Component.translatable(accepted
                    ? "mcaquests.toast.narrative.opportunity_accepted"
                    : "mcaquests.toast.narrative.opportunity_unavailable");
            Component body = accepted
                    ? Component.translatable("mcaquests.toast.narrative.opportunity_accepted.body")
                    : (eval.reasonKey().isBlank()
                            ? Component.translatable("mcaquests.toast.narrative.opportunity_unavailable.body")
                            : dev.otectus.mcaquests.quest.RecoveryReasons.translateBare(eval.reasonKey()));
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sender),
                    new S2CNarrativeNotificationPacket(title, body, accepted ? "choice" : "info"));
        });
        context.setPacketHandled(true);
    }
}
