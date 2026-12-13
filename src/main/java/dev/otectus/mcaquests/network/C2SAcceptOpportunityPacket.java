package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import dev.otectus.mcaquests.quest.QuestManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client to server (protocol 22): accepts a live emergent opportunity server-authoritatively.
 */
public record C2SAcceptOpportunityPacket(UUID opportunityId) implements CustomPacketPayload {

    public static final Type<C2SAcceptOpportunityPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "accept_opportunity"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SAcceptOpportunityPacket> STREAM_CODEC =
            CustomPacketPayload.codec(C2SAcceptOpportunityPacket::encode, C2SAcceptOpportunityPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUUID(this.opportunityId);
    }

    public static C2SAcceptOpportunityPacket decode(RegistryFriendlyByteBuf buf) {
        return new C2SAcceptOpportunityPacket(buf.readUUID());
    }

    public static void handle(C2SAcceptOpportunityPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer sender)
                || !PacketRequests.allow(sender)
                || msg.opportunityId == null) {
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
        PacketDistributor.sendToPlayer(sender,
                new S2CNarrativeNotificationPacket(title, body, accepted ? "choice" : "info"));
    }
}
