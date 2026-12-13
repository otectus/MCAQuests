package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/**
 * Client to server (protocol 22): submits an interactive player decision on a branching quest node.
 */
public record C2SSelectQuestChoicePacket(String instanceKey, String choiceId) implements CustomPacketPayload {

    public static final Type<C2SSelectQuestChoicePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "select_quest_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, C2SSelectQuestChoicePacket> STREAM_CODEC =
            CustomPacketPayload.codec(C2SSelectQuestChoicePacket::encode, C2SSelectQuestChoicePacket::decode);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(this.instanceKey, 256);
        buf.writeUtf(this.choiceId, 128);
    }

    public static C2SSelectQuestChoicePacket decode(RegistryFriendlyByteBuf buf) {
        return new C2SSelectQuestChoicePacket(buf.readUtf(256), buf.readUtf(128));
    }

    public static void handle(C2SSelectQuestChoicePacket msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer sender)
                || !PacketRequests.allow(sender)
                || msg.instanceKey.isBlank()
                || msg.choiceId.isBlank()) {
            return;
        }
        QuestCapabilities.get(sender).ifPresent(data -> {
            ActiveQuest target = null;
            for (ActiveQuest q : data.active()) {
                if (QuestManager.logInstanceKey(q).equals(msg.instanceKey)) {
                    target = q;
                    break;
                }
            }
            if (target == null) {
                return;
            }
            Optional<QuestDefinition> defOpt = QuestDefinitions.resolve(target.questId());
            if (defOpt.isEmpty()) {
                return;
            }
            QuestGraphEngine.ChoiceResult res = QuestGraphEngine.selectChoice(
                    sender, data, target, defOpt.get(), msg.choiceId);
            QuestManager.syncLog(sender);
            WorldAffairsSync.sendTo(sender);
            if (!res.accepted()) {
                sender.displayClientMessage(Component.translatable("mcaquests.ui.choice.denied"), true);
            } else if (res.outcome().isTerminal()) {
                PacketDistributor.sendToPlayer(sender,
                        new S2CNarrativeNotificationPacket(
                                defOpt.get().title(dev.otectus.mcaquests.quest.template.PlaceholderResolver
                                        .forPlayerName(sender.getScoreboardName())),
                                Component.translatable("mcaquests.toast.narrative.choice_resolved"),
                                "outcome"));
            }
        });
    }
}
