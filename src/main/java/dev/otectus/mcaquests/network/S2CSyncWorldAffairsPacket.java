package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server to client (protocol 25): bounded snapshot of world circumstances, available opportunities,
 * pending narrative branching choices for active quests, and recent historical chronicle entries.
 */
public record S2CSyncWorldAffairsPacket(
        List<CircumstanceSummary> circumstances,
        List<OpportunitySummary> opportunities,
        List<PendingQuestChoices> pendingChoices,
        List<ChronicleSummary> chronicle) implements CustomPacketPayload {

    public static final Type<S2CSyncWorldAffairsPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "sync_world_affairs"));

    public static final StreamCodec<RegistryFriendlyByteBuf, S2CSyncWorldAffairsPacket> STREAM_CODEC =
            CustomPacketPayload.codec(S2CSyncWorldAffairsPacket::encode, S2CSyncWorldAffairsPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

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

        public static void encode(RegistryFriendlyByteBuf buf, CircumstanceSummary e) {
            buf.writeUUID(e.id);
            buf.writeResourceLocation(e.typeId);
            buf.writeUtf(QuestWireLimits.clampForWire(e.category, QuestWireLimits.MAX_CATEGORY_CHARS),
                    QuestWireLimits.MAX_CATEGORY_CHARS);
            buf.writeUtf(QuestWireLimits.clampForWire(e.status, QuestWireLimits.MAX_STATUS_CHARS),
                    QuestWireLimits.MAX_STATUS_CHARS);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            NetComponents.write(buf, e.settlementName);
            buf.writeVarInt(e.severity);
            buf.writeVarInt(e.urgency);
            buf.writeVarInt(e.stage);
            NetComponents.write(buf, e.title);
            NetComponents.write(buf, e.description);
        }

        public static CircumstanceSummary decode(RegistryFriendlyByteBuf buf) {
            return new CircumstanceSummary(
                    buf.readUUID(),
                    buf.readResourceLocation(),
                    buf.readUtf(QuestWireLimits.MAX_CATEGORY_CHARS),
                    buf.readUtf(QuestWireLimits.MAX_STATUS_CHARS),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    NetComponents.read(buf),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    NetComponents.read(buf),
                    NetComponents.read(buf));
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
            int maxParticipants,
            int revision,
            boolean canClaim,
            String reasonKey) {

        public OpportunitySummary {
            reasonKey = reasonKey == null ? "" : reasonKey;
        }

        public static void encode(RegistryFriendlyByteBuf buf, OpportunitySummary e) {
            buf.writeUUID(e.opportunityId);
            buf.writeUUID(e.circumstanceId);
            buf.writeResourceLocation(e.questId);
            NetComponents.write(buf, e.title);
            NetComponents.write(buf, e.contextLine);
            buf.writeUtf(QuestWireLimits.clampForWire(e.ownership, QuestWireLimits.MAX_OWNERSHIP_CHARS),
                    QuestWireLimits.MAX_OWNERSHIP_CHARS);
            buf.writeUtf(QuestWireLimits.clampForWire(e.discoveryChannel, QuestWireLimits.MAX_CHANNEL_CHARS),
                    QuestWireLimits.MAX_CHANNEL_CHARS);
            buf.writeBoolean(e.informalInvitation);
            buf.writeUtf(QuestWireLimits.clampForWire(e.status, QuestWireLimits.MAX_STATUS_CHARS),
                    QuestWireLimits.MAX_STATUS_CHARS);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            NetComponents.write(buf, e.settlementName);
            buf.writeVarInt(e.urgency);
            buf.writeVarLong(e.expiresTick);
            buf.writeBoolean(e.claimedByMe);
            buf.writeVarInt(e.claimCount);
            buf.writeVarInt(e.maxParticipants);
            buf.writeVarInt(e.revision);
            buf.writeBoolean(e.canClaim);
            buf.writeUtf(QuestWireLimits.clampForWire(e.reasonKey, QuestWireLimits.MAX_REASON_KEY_CHARS),
                    QuestWireLimits.MAX_REASON_KEY_CHARS);
        }

        public static OpportunitySummary decode(RegistryFriendlyByteBuf buf) {
            return new OpportunitySummary(
                    buf.readUUID(),
                    buf.readUUID(),
                    buf.readResourceLocation(),
                    NetComponents.read(buf),
                    NetComponents.read(buf),
                    buf.readUtf(QuestWireLimits.MAX_OWNERSHIP_CHARS),
                    buf.readUtf(QuestWireLimits.MAX_CHANNEL_CHARS),
                    buf.readBoolean(),
                    buf.readUtf(QuestWireLimits.MAX_STATUS_CHARS),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    NetComponents.read(buf),
                    buf.readVarInt(),
                    buf.readVarLong(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readUtf(QuestWireLimits.MAX_REASON_KEY_CHARS));
        }
    }

    public record ChoiceEntry(
            String choiceId,
            Component label,
            Component tooltip,
            boolean available,
            Component unavailableReason) {

        public static void encode(RegistryFriendlyByteBuf buf, ChoiceEntry e) {
            buf.writeUtf(QuestWireLimits.clampForWire(e.choiceId, QuestWireLimits.MAX_CHOICE_ID_CHARS),
                    QuestWireLimits.MAX_CHOICE_ID_CHARS);
            NetComponents.write(buf, e.label);
            NetComponents.write(buf, e.tooltip);
            buf.writeBoolean(e.available);
            NetComponents.write(buf, e.unavailableReason);
        }

        public static ChoiceEntry decode(RegistryFriendlyByteBuf buf) {
            return new ChoiceEntry(
                    buf.readUtf(QuestWireLimits.MAX_CHOICE_ID_CHARS),
                    NetComponents.read(buf),
                    NetComponents.read(buf),
                    buf.readBoolean(),
                    NetComponents.read(buf));
        }
    }

    public record PendingQuestChoices(
            String instanceKey,
            ResourceLocation questId,
            String currentNodeId,
            List<ChoiceEntry> choices) {

        public static void encode(RegistryFriendlyByteBuf buf, PendingQuestChoices e) {
            buf.writeUtf(QuestWireLimits.clampForWire(e.instanceKey, QuestWireLimits.MAX_INSTANCE_KEY_CHARS),
                    QuestWireLimits.MAX_INSTANCE_KEY_CHARS);
            buf.writeResourceLocation(e.questId);
            buf.writeUtf(QuestWireLimits.clampForWire(e.currentNodeId, QuestWireLimits.MAX_NODE_ID_CHARS),
                    QuestWireLimits.MAX_NODE_ID_CHARS);
            buf.writeCollection(e.choices, (b, c) -> ChoiceEntry.encode((RegistryFriendlyByteBuf) b, c));
        }

        public static PendingQuestChoices decode(RegistryFriendlyByteBuf buf) {
            return new PendingQuestChoices(
                    buf.readUtf(QuestWireLimits.MAX_INSTANCE_KEY_CHARS),
                    buf.readResourceLocation(),
                    buf.readUtf(QuestWireLimits.MAX_NODE_ID_CHARS),
                    PacketCollections.readRegistryList(buf, ChoiceEntry::decode));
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

        public static void encode(RegistryFriendlyByteBuf buf, ChronicleSummary e) {
            buf.writeUUID(e.recordId);
            buf.writeVarLong(e.gameTime);
            buf.writeResourceLocation(e.dimension);
            buf.writeVarInt(e.settlementId);
            NetComponents.write(buf, e.settlementName);
            buf.writeUtf(QuestWireLimits.clampForWire(e.significance, QuestWireLimits.MAX_SIGNIFICANCE_CHARS),
                    QuestWireLimits.MAX_SIGNIFICANCE_CHARS);
            buf.writeUtf(QuestWireLimits.clampForWire(e.reliability, QuestWireLimits.MAX_RELIABILITY_CHARS),
                    QuestWireLimits.MAX_RELIABILITY_CHARS);
            buf.writeUtf(QuestWireLimits.clampForWire(e.category, QuestWireLimits.MAX_CATEGORY_CHARS),
                    QuestWireLimits.MAX_CATEGORY_CHARS);
            NetComponents.write(buf, e.summary);
            buf.writeUtf(QuestWireLimits.clampForWire(e.sourceModId, QuestWireLimits.MAX_SOURCE_MOD_CHARS),
                    QuestWireLimits.MAX_SOURCE_MOD_CHARS);
        }

        public static ChronicleSummary decode(RegistryFriendlyByteBuf buf) {
            return new ChronicleSummary(
                    buf.readUUID(),
                    buf.readVarLong(),
                    buf.readResourceLocation(),
                    buf.readVarInt(),
                    NetComponents.read(buf),
                    buf.readUtf(QuestWireLimits.MAX_SIGNIFICANCE_CHARS),
                    buf.readUtf(QuestWireLimits.MAX_RELIABILITY_CHARS),
                    buf.readUtf(QuestWireLimits.MAX_CATEGORY_CHARS),
                    NetComponents.read(buf),
                    buf.readUtf(QuestWireLimits.MAX_SOURCE_MOD_CHARS));
        }
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeCollection(this.circumstances, (b, c) -> CircumstanceSummary.encode((RegistryFriendlyByteBuf) b, c));
        buf.writeCollection(this.opportunities, (b, c) -> OpportunitySummary.encode((RegistryFriendlyByteBuf) b, c));
        buf.writeCollection(this.pendingChoices, (b, c) -> PendingQuestChoices.encode((RegistryFriendlyByteBuf) b, c));
        buf.writeCollection(this.chronicle, (b, c) -> ChronicleSummary.encode((RegistryFriendlyByteBuf) b, c));
    }

    public static S2CSyncWorldAffairsPacket decode(RegistryFriendlyByteBuf buf) {
        return new S2CSyncWorldAffairsPacket(
                PacketCollections.readRegistryList(buf, CircumstanceSummary::decode),
                PacketCollections.readRegistryList(buf, OpportunitySummary::decode),
                PacketCollections.readRegistryList(buf, PendingQuestChoices::decode),
                PacketCollections.readRegistryList(buf, ChronicleSummary::decode));
    }
}
