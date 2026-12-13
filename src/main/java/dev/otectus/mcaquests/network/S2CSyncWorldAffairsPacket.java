package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.ClientWorldAffairsData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client (protocol 22): bounded snapshot of world circumstances, available opportunities,
 * pending narrative branching choices for active quests, and recent historical chronicle entries.
 */
public record S2CSyncWorldAffairsPacket(
        List<CircumstanceSummary> circumstances,
        List<OpportunitySummary> opportunities,
        List<PendingQuestChoices> pendingChoices,
        List<ChronicleSummary> chronicle) {

    public record CircumstanceSummary(
            UUID id,
            ResourceLocation typeId,
            String category,
            String status,
            ResourceLocation dimension,
            int settlementId,
            Component settlementName,
            int severity,
            int urgency,
            int stage,
            Component title,
            Component description) {

        public static void encode(FriendlyByteBuf buf, CircumstanceSummary e) {
            buf.writeUUID(e.id);
            buf.writeResourceLocation(e.typeId);
            buf.writeUtf(e.category, 64);
            buf.writeUtf(e.status, 32);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            buf.writeComponent(e.settlementName);
            buf.writeVarInt(e.severity);
            buf.writeVarInt(e.urgency);
            buf.writeVarInt(e.stage);
            buf.writeComponent(e.title);
            buf.writeComponent(e.description);
        }

        public static CircumstanceSummary decode(FriendlyByteBuf buf) {
            return new CircumstanceSummary(
                    buf.readUUID(),
                    buf.readResourceLocation(),
                    buf.readUtf(64),
                    buf.readUtf(32),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readComponent(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readComponent(),
                    buf.readComponent());
        }
    }

    public record OpportunitySummary(
            UUID opportunityId,
            UUID circumstanceId,
            ResourceLocation questId,
            Component title,
            Component contextLine,
            String ownership,
            String discoveryChannel,
            boolean informalInvitation,
            String status,
            ResourceLocation dimension,
            int settlementId,
            Component settlementName,
            int urgency,
            long expiresTick,
            boolean claimedByMe,
            int claimCount,
            int maxParticipants) {

        public static void encode(FriendlyByteBuf buf, OpportunitySummary e) {
            buf.writeUUID(e.opportunityId);
            buf.writeUUID(e.circumstanceId);
            buf.writeResourceLocation(e.questId);
            buf.writeComponent(e.title);
            buf.writeComponent(e.contextLine);
            buf.writeUtf(e.ownership, 32);
            buf.writeUtf(e.discoveryChannel, 32);
            buf.writeBoolean(e.informalInvitation);
            buf.writeUtf(e.status, 32);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            buf.writeComponent(e.settlementName);
            buf.writeVarInt(e.urgency);
            buf.writeVarLong(e.expiresTick);
            buf.writeBoolean(e.claimedByMe);
            buf.writeVarInt(e.claimCount);
            buf.writeVarInt(e.maxParticipants);
        }

        public static OpportunitySummary decode(FriendlyByteBuf buf) {
            return new OpportunitySummary(
                    buf.readUUID(),
                    buf.readUUID(),
                    buf.readResourceLocation(),
                    buf.readComponent(),
                    buf.readComponent(),
                    buf.readUtf(32),
                    buf.readUtf(32),
                    buf.readBoolean(),
                    buf.readUtf(32),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readComponent(),
                    buf.readVarInt(),
                    buf.readVarLong(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt());
        }
    }

    public record ChoiceEntry(
            String choiceId,
            Component label,
            Component tooltip,
            boolean available,
            Component unavailableReason) {

        public static void encode(FriendlyByteBuf buf, ChoiceEntry e) {
            buf.writeUtf(e.choiceId, 128);
            buf.writeComponent(e.label);
            buf.writeComponent(e.tooltip);
            buf.writeBoolean(e.available);
            buf.writeComponent(e.unavailableReason);
        }

        public static ChoiceEntry decode(FriendlyByteBuf buf) {
            return new ChoiceEntry(
                    buf.readUtf(128),
                    buf.readComponent(),
                    buf.readComponent(),
                    buf.readBoolean(),
                    buf.readComponent());
        }
    }

    public record PendingQuestChoices(
            String instanceKey,
            ResourceLocation questId,
            String currentNodeId,
            List<ChoiceEntry> choices) {

        public static void encode(FriendlyByteBuf buf, PendingQuestChoices e) {
            buf.writeUtf(e.instanceKey, 256);
            buf.writeResourceLocation(e.questId);
            buf.writeUtf(e.currentNodeId, 128);
            buf.writeCollection(e.choices, ChoiceEntry::encode);
        }

        public static PendingQuestChoices decode(FriendlyByteBuf buf) {
            return new PendingQuestChoices(
                    buf.readUtf(256),
                    buf.readResourceLocation(),
                    buf.readUtf(128),
                    PacketCollections.readList(buf, ChoiceEntry::decode));
        }
    }

    public record ChronicleSummary(
            UUID recordId,
            long gameTime,
            ResourceLocation dimension,
            int settlementId,
            Component settlementName,
            String significance,
            String reliability,
            String category,
            Component summary,
            String sourceModId) {

        public static void encode(FriendlyByteBuf buf, ChronicleSummary e) {
            buf.writeUUID(e.recordId);
            buf.writeVarLong(e.gameTime);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            buf.writeComponent(e.settlementName);
            buf.writeUtf(e.significance, 32);
            buf.writeUtf(e.reliability, 32);
            buf.writeUtf(e.category, 64);
            buf.writeComponent(e.summary);
            buf.writeUtf(e.sourceModId, 64);
        }

        public static ChronicleSummary decode(FriendlyByteBuf buf) {
            return new ChronicleSummary(
                    buf.readUUID(),
                    buf.readVarLong(),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    buf.readComponent(),
                    buf.readUtf(32),
                    buf.readUtf(32),
                    buf.readUtf(64),
                    buf.readComponent(),
                    buf.readUtf(64));
        }
    }

    public static void encode(S2CSyncWorldAffairsPacket msg, FriendlyByteBuf buf) {
        buf.writeCollection(msg.circumstances, CircumstanceSummary::encode);
        buf.writeCollection(msg.opportunities, OpportunitySummary::encode);
        buf.writeCollection(msg.pendingChoices, PendingQuestChoices::encode);
        buf.writeCollection(msg.chronicle, ChronicleSummary::encode);
    }

    public static S2CSyncWorldAffairsPacket decode(FriendlyByteBuf buf) {
        return new S2CSyncWorldAffairsPacket(
                PacketCollections.readList(buf, CircumstanceSummary::decode),
                PacketCollections.readList(buf, OpportunitySummary::decode),
                PacketCollections.readList(buf, PendingQuestChoices::decode),
                PacketCollections.readList(buf, ChronicleSummary::decode));
    }

    public static void handle(S2CSyncWorldAffairsPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientWorldAffairsData.update(msg)));
        context.setPacketHandled(true);
    }
}
