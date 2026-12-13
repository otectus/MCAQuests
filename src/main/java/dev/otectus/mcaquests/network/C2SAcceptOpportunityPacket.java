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
 * Client to server (protocol 22): accepts a live emergent opportunity server-authoritatively.
 */
public record C2SAcceptOpportunityPacket(UUID opportunityId) {

    public static void encode(C2SAcceptOpportunityPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.opportunityId);
    }

    public static C2SAcceptOpportunityPacket decode(FriendlyByteBuf buf) {
        return new C2SAcceptOpportunityPacket(buf.readUUID());
    }

    public static void handle(C2SAcceptOpportunityPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null || msg.opportunityId == null) {
                return;
            }
            boolean accepted = QuestManager.acceptOpportunity(sender, msg.opportunityId);
            WorldAffairsSync.sendTo(sender);
            Component title = Component.translatable(accepted
                    ? "mcaquests.toast.narrative.opportunity_accepted"
                    : "mcaquests.toast.narrative.opportunity_unavailable");
            Component body = Component.translatable(accepted
                    ? "mcaquests.toast.narrative.opportunity_accepted.body"
                    : "mcaquests.toast.narrative.opportunity_unavailable.body");
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sender),
                    new S2CNarrativeNotificationPacket(title, body, accepted ? "choice" : "info"));
        });
        context.setPacketHandled(true);
    }
}
