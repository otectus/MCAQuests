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
 * Client to server (protocol 25): accepts a live emergent opportunity server-authoritatively with
 * optimistic revision matching and shared request-budget protection (HIGH-03, MED-01, MED-02 / T4.1).
 */
public record C2SAcceptOpportunityPacket(UUID opportunityId, int expectedRevision) implements CustomPacketPayload {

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
        buf.writeVarInt(this.expectedRevision);
    }

    public static C2SAcceptOpportunityPacket decode(RegistryFriendlyByteBuf buf) {
        return new C2SAcceptOpportunityPacket(buf.readUUID(), buf.readVarInt());
    }

    public static void handle(C2SAcceptOpportunityPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer sender) || !PacketRequests.allow(sender)) {
            return;
        }
        if (!sender.isAlive() || sender.isRemoved() || sender.isSpectator()) {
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
        PacketDistributor.sendToPlayer(sender,
                new S2CNarrativeNotificationPacket(title, body, accepted ? "choice" : "info"));
    }
}
