package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Client to server: how this player wants to be guided.
 *
 * <p>Since 1.9.0 the request says which of three things it means, where the old packet had a quest or
 * nothing and "nothing" had to stand for both "pick for me" and "show nothing":
 *
 * <ul>
 *   <li>{@link #auto()}: recommend a task for me.</li>
 *   <li>{@link #of(UUID, ResourceLocation)}, {@link #objective} and {@link #project}: follow exactly
 *       this, and never substitute another task for it.</li>
 *   <li>{@link #off()}: no automatic marker, outline or map point.</li>
 * </ul>
 *
 * <p>{@link #none()} and {@link #of(UUID, ResourceLocation)} are kept under their old names because
 * other mods' journals call them by name. {@code none()} clears a focus and returns to
 * recommendations; it has never meant "off" to a caller outside this mod, and still does not.
 * {@code of} on the quest already being followed un-follows it, as one pin button always has.
 *
 * <p>A quest is named by its giver and id, like {@link QuestAbandonFromLogC2SPacket}, because the same
 * quest can be active from two villagers; the giver need not be loaded. Identifiers only: the server
 * re-resolves everything against its own state and ignores a task the player does not hold.
 *
 * @param preference whether the request is only reporting the player's auto-advance preference
 * @param autoAdvance whether finishing the followed task hands guidance back to recommendations
 */
public record QuestTrackC2SPacket(GuidanceMode mode, Optional<UUID> villagerUuid,
                                  Optional<ResourceLocation> questId, String objectiveKey,
                                  String projectKey, boolean toggle, boolean preference,
                                  boolean autoAdvance) {

    private static final int MAX_KEY = 256;

    public QuestTrackC2SPacket {
        mode = mode == null ? GuidanceMode.AUTO : mode;
        villagerUuid = villagerUuid == null ? Optional.empty() : villagerUuid;
        questId = questId == null ? Optional.empty() : questId;
        objectiveKey = clip(objectiveKey);
        projectKey = clip(projectKey);
    }

    private static String clip(String value) {
        return value == null ? "" : value.length() > MAX_KEY ? value.substring(0, MAX_KEY) : value;
    }

    /** Clear the focus and return to recommendations. The pre-1.9.0 "stop following". */
    public static QuestTrackC2SPacket none() {
        return auto();
    }

    /** Recommend a task for me. */
    public static QuestTrackC2SPacket auto() {
        return new QuestTrackC2SPacket(GuidanceMode.AUTO, Optional.empty(), Optional.empty(), "", "",
                false, false, true);
    }

    /** No automatic marker, outline or map point. */
    public static QuestTrackC2SPacket off() {
        return new QuestTrackC2SPacket(GuidanceMode.OFF, Optional.empty(), Optional.empty(), "", "",
                false, false, true);
    }

    /** Follow this quest; or, when it is already the one followed, stop following it. */
    public static QuestTrackC2SPacket of(UUID villagerUuid, ResourceLocation questId) {
        return new QuestTrackC2SPacket(GuidanceMode.FOCUS, Optional.of(villagerUuid), Optional.of(questId),
                "", "", true, false, true);
    }

    /** Follow this quest, whether or not it is already followed. */
    public static QuestTrackC2SPacket focus(UUID villagerUuid, ResourceLocation questId) {
        return new QuestTrackC2SPacket(GuidanceMode.FOCUS, Optional.of(villagerUuid), Optional.of(questId),
                "", "", false, false, true);
    }

    /** Follow one objective of this quest; an empty key means the quest's own next step. */
    public static QuestTrackC2SPacket objective(UUID villagerUuid, ResourceLocation questId, String objectiveKey) {
        return new QuestTrackC2SPacket(GuidanceMode.FOCUS, Optional.of(villagerUuid), Optional.of(questId),
                objectiveKey, "", false, false, true);
    }

    /** Follow a village project instance, and one objective of it when the key is not empty. */
    public static QuestTrackC2SPacket project(String projectKey, String objectiveKey) {
        return new QuestTrackC2SPacket(GuidanceMode.FOCUS, Optional.empty(), Optional.empty(), objectiveKey,
                projectKey, false, false, true);
    }

    /** Reports the player's auto-advance preference without changing what is followed. */
    public static QuestTrackC2SPacket preference(boolean autoAdvance) {
        return new QuestTrackC2SPacket(GuidanceMode.AUTO, Optional.empty(), Optional.empty(), "", "",
                false, true, autoAdvance);
    }

    public static void encode(QuestTrackC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.mode.ordinal());
        buf.writeOptional(msg.villagerUuid, FriendlyByteBuf::writeUUID);
        buf.writeOptional(msg.questId, FriendlyByteBuf::writeResourceLocation);
        buf.writeUtf(msg.objectiveKey, MAX_KEY);
        buf.writeUtf(msg.projectKey, MAX_KEY);
        buf.writeBoolean(msg.toggle);
        buf.writeBoolean(msg.preference);
        buf.writeBoolean(msg.autoAdvance);
    }

    public static QuestTrackC2SPacket decode(FriendlyByteBuf buf) {
        return new QuestTrackC2SPacket(GuidanceMode.byOrdinal(buf.readVarInt()),
                buf.readOptional(FriendlyByteBuf::readUUID),
                buf.readOptional(FriendlyByteBuf::readResourceLocation),
                buf.readUtf(MAX_KEY), buf.readUtf(MAX_KEY), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean());
    }

    public static void handle(QuestTrackC2SPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        PacketRequests.enqueue(context, () -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            if (msg.preference) {
                QuestCapabilities.get(player).ifPresent(data -> data.setAutoAdvance(msg.autoAdvance));
                return;
            }
            if (msg.toggle && msg.villagerUuid.isPresent() && msg.questId.isPresent()) {
                QuestManager.track(player, msg.villagerUuid.get(), msg.questId.get());
                return;
            }
            QuestManager.select(player, msg.mode, msg.villagerUuid.orElse(null), msg.questId.orElse(null),
                    msg.objectiveKey, msg.projectKey);
        });
        context.setPacketHandled(true);
    }
}
