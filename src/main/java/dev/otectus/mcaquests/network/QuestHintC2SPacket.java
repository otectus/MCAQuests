package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.quest.QuestManager;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client to server: the player asked the villager they are talking to a question about a quest (1.9.0).
 *
 * <p>The villager is re-resolved from the player's own world and reach, and the quest is looked up in
 * the player's own state by its instance key, so a question can only be asked of a villager who is
 * actually there about a quest the player actually holds. The answer comes back on the quest screen.
 */
public record QuestHintC2SPacket(UUID villagerUuid, String instanceKey, HintQuestion question) implements CustomPacketPayload {

    public static final Type<QuestHintC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "quest_hint"));

    public static final StreamCodec<RegistryFriendlyByteBuf, QuestHintC2SPacket> STREAM_CODEC =
            CustomPacketPayload.codec(QuestHintC2SPacket::encode, QuestHintC2SPacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static final int MAX_KEY = 256;

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUUID(this.villagerUuid);
        buf.writeUtf(this.instanceKey, MAX_KEY);
        buf.writeVarInt(this.question.ordinal());
    }

    public static QuestHintC2SPacket decode(RegistryFriendlyByteBuf buf) {
        return new QuestHintC2SPacket(buf.readUUID(), buf.readUtf(MAX_KEY), HintQuestion.byOrdinal(buf.readVarInt()));
    }

    public static void handle(QuestHintC2SPacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !PacketRequests.allow(player)) {
            return;
        }
        QuestManager.askHint(player, msg.villagerUuid, msg.instanceKey, msg.question);
    }
}
