package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.narrative.WorldAffairsSync;
import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Client to server (protocol 22): submits an interactive player decision on a branching quest node.
 */
public record C2SSelectQuestChoicePacket(String instanceKey, String choiceId) {

    public static void encode(C2SSelectQuestChoicePacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.instanceKey, 256);
        buf.writeUtf(msg.choiceId, 128);
    }

    public static C2SSelectQuestChoicePacket decode(FriendlyByteBuf buf) {
        return new C2SSelectQuestChoicePacket(buf.readUtf(256), buf.readUtf(128));
    }

    public static void handle(C2SSelectQuestChoicePacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null || msg.instanceKey.isBlank() || msg.choiceId.isBlank()) {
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
                    QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sender),
                            new S2CNarrativeNotificationPacket(
                                    defOpt.get().title(dev.otectus.mcaquests.quest.template.PlaceholderResolver
                                            .forPlayerName(sender.getScoreboardName())),
                                    Component.translatable("mcaquests.toast.narrative.choice_resolved"),
                                    "outcome"));
                }
            });
        });
        context.setPacketHandled(true);
    }
}
