package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.QuestClientHandlers;
import dev.otectus.mcaquests.quest.QuestMenuStatus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server to client: the villager header (name / profession / hearts / greeting / status /
 * contextual integration metadata) plus the quest cards to render — up to {@code offersPerVillager}
 * offers, or the single active quest.
 */
public record QuestMenuDataS2CPacket(UUID villagerUuid,
                                     Component villagerName,
                                     Component profession,
                                     int hearts,
                                     Component greeting,
                                     QuestMenuStatus status,
                                     List<QuestCard> cards,
                                     Component notice,
                                     VillagerMenuContext context) {

    public QuestMenuDataS2CPacket {
        context = context == null ? VillagerMenuContext.EMPTY : context;
    }

    public QuestMenuDataS2CPacket(UUID villagerUuid, Component villagerName, Component profession, int hearts,
                                  Component greeting, QuestMenuStatus status, List<QuestCard> cards,
                                  Component notice) {
        this(villagerUuid, villagerName, profession, hearts, greeting, status, cards, notice,
                VillagerMenuContext.EMPTY);
    }

    public static QuestMenuDataS2CPacket noQuest(UUID villager, Component name, Component profession, int hearts,
                                                 QuestMenuStatus status) {
        return noQuest(villager, name, profession, hearts, status, VillagerMenuContext.EMPTY);
    }

    public static QuestMenuDataS2CPacket noQuest(UUID villager, Component name, Component profession, int hearts,
                                                 QuestMenuStatus status, VillagerMenuContext context) {
        return new QuestMenuDataS2CPacket(villager, name, profession, hearts, Component.empty(), status,
                List.of(), Component.empty(), context);
    }

    public static QuestMenuDataS2CPacket cards(UUID villager, Component name, Component profession, int hearts,
                                               QuestMenuStatus status, List<QuestCard> cards) {
        return cards(villager, name, profession, hearts, Component.empty(), status, cards,
                VillagerMenuContext.EMPTY);
    }

    public static QuestMenuDataS2CPacket cards(UUID villager, Component name, Component profession, int hearts,
                                               QuestMenuStatus status, List<QuestCard> cards,
                                               VillagerMenuContext context) {
        return cards(villager, name, profession, hearts, Component.empty(), status, cards, context);
    }

    public static QuestMenuDataS2CPacket cards(UUID villager, Component name, Component profession, int hearts,
                                               Component greeting, QuestMenuStatus status,
                                               List<QuestCard> cards) {
        return cards(villager, name, profession, hearts, greeting, status, cards, VillagerMenuContext.EMPTY);
    }

    public static QuestMenuDataS2CPacket cards(UUID villager, Component name, Component profession, int hearts,
                                               Component greeting, QuestMenuStatus status,
                                               List<QuestCard> cards, VillagerMenuContext context) {
        return new QuestMenuDataS2CPacket(villager, name, profession, hearts, greeting, status, cards,
                Component.empty(), context);
    }

    /** The same screen with a result line on it, preserving header context. */
    public QuestMenuDataS2CPacket withNotice(Component line) {
        return new QuestMenuDataS2CPacket(villagerUuid, villagerName, profession, hearts, greeting, status,
                cards, line == null ? Component.empty() : line, context);
    }

    public static void encode(QuestMenuDataS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.villagerUuid);
        buf.writeComponent(msg.villagerName);
        buf.writeComponent(msg.profession);
        buf.writeVarInt(msg.hearts);
        buf.writeComponent(msg.greeting);
        buf.writeEnum(msg.status);
        buf.writeCollection(msg.cards, QuestCard::encode);
        buf.writeComponent(msg.notice);
        VillagerMenuContext.encode(buf, msg.context);
    }

    public static QuestMenuDataS2CPacket decode(FriendlyByteBuf buf) {
        return new QuestMenuDataS2CPacket(
                buf.readUUID(),
                buf.readComponent(),
                buf.readComponent(),
                buf.readVarInt(),
                buf.readComponent(),
                buf.readEnum(QuestMenuStatus.class),
                PacketCollections.readList(buf, QuestCard::decode),
                buf.readComponent(),
                VillagerMenuContext.decode(buf));
    }

    public static void handle(QuestMenuDataS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> QuestClientHandlers.openMenu(msg)));
        context.setPacketHandled(true);
    }
}
