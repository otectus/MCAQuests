package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.network.CardObjective;
import dev.otectus.mcaquests.network.NetComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * A client-facing snapshot of one active quest, synced for the quest log + HUD tracker (spec §21).
 * Built server-side from {@code ActiveQuest} + its definition, including objective progress text.
 *
 * <p>{@code deadlineGameTime} is the absolute world game-time this quest expires at when it has a
 * {@code failure} time deadline, or empty otherwise; the HUD turns it into a live countdown by
 * comparing against the client's synced game-time. Weather/giver-death failures carry no countdown.
 *
 * <p>{@code villagerUuid} identifies the giver so the log's Abandon button can name the exact
 * active quest to drop — the same {@code questId} may be active from two different villagers. It
 * is the giver's stored identity, not a live entity, so it stays valid once the giver is gone.
 *
 * <p><b>Where a quest is sending the player is not here.</b> It used to be, as a {@code TargetHint}
 * of a name and a {@code BlockPos} — with no dimension, because "an arrow across dimensions would be
 * a lie" — and it could only ever name a villager, so a quest about an ancient city had nothing to
 * put in it. That is {@code GuidanceTarget}'s job, it does it for places as well as people and with
 * the dimension attached, and since 1.5.0 the guidance packet carries one per quest rather than one
 * per player. Keeping both would have been two answers to one question, drifting apart.
 *
 * <p>{@code tracked} is whether this is the quest the world marker and the villager outline are about.
 * Exactly one entry can have it, and none need to. It is here rather than on the guidance packet
 * because the quest log has to draw the pin on the right row, which is a question about the list and
 * not about the marker.
 *
 * <p>{@code notes} (1.8.1) are the rules the server applies to this quest's positional work, in words —
 * "within 12 blocks horizontally of the marked village centre; each new position counts once" — and the
 * destination's state while it is being found. They are always shown, unlike the Townstead context
 * lines. {@code hasArea} says the quest has an area the player can ask to see outlined.
 *
 * <p>The last four (1.8.2) are what a journal outside this mod needs to show a quest without guessing:
 * {@code instanceKey} names this accepted copy -- stable across syncs, different for the same quest from two
 * givers and for a repeat of it -- {@code description} is what the giver asked, {@code rewards} the reward
 * lines the quest card shows, and {@code suspensionReason} the sentence a paused quest is paused with. Townstead
 * 0.8.0's journal already asks a log entry for its {@code description()}; until 1.8.2 there was none to give.
 */
public record QuestLogEntry(ResourceLocation questId, UUID villagerUuid, Component title, Component giverName,
                            Component chainLabel, List<CardObjective> objectives, boolean ready,
                            boolean suspended, boolean tracked, OptionalLong deadlineGameTime,
                            List<Component> townsteadContext, List<Component> notes, boolean hasArea,
                            String instanceKey, Component description, List<Component> rewards,
                            Optional<Component> suspensionReason) {

    /** Bound on the rule lines one entry carries over the network. */
    public static final int MAX_NOTES = 8;
    /** Bound on the reward lines one entry carries over the network (1.8.2). */
    public static final int MAX_REWARDS = 16;

    public QuestLogEntry {
        notes = notes.size() > MAX_NOTES ? List.copyOf(notes.subList(0, MAX_NOTES)) : notes;
        instanceKey = instanceKey == null || instanceKey.isEmpty() ? questId + "@" + villagerUuid : instanceKey;
        description = description == null ? Component.empty() : description;
        rewards = rewards == null ? List.of()
                : rewards.size() > MAX_REWARDS ? List.copyOf(rewards.subList(0, MAX_REWARDS)) : List.copyOf(rewards);
        suspensionReason = suspensionReason == null ? Optional.empty() : suspensionReason;
    }

    /** The 1.8.1 shape: rule lines and an area, nothing a journal needs (1.8.2). */
    public QuestLogEntry(ResourceLocation questId, UUID villagerUuid, Component title, Component giverName,
                         Component chainLabel, List<CardObjective> objectives, boolean ready,
                         boolean suspended, boolean tracked, OptionalLong deadlineGameTime,
                         List<Component> townsteadContext, List<Component> notes, boolean hasArea) {
        this(questId, villagerUuid, title, giverName, chainLabel, objectives, ready, suspended, tracked,
                deadlineGameTime, townsteadContext, notes, hasArea, "", Component.empty(), List.of(), Optional.empty());
    }

    /** The 1.8.0 shape: no rule lines, no area. */
    public QuestLogEntry(ResourceLocation questId, UUID villagerUuid, Component title, Component giverName,
                         Component chainLabel, List<CardObjective> objectives, boolean ready,
                         boolean suspended, boolean tracked, OptionalLong deadlineGameTime,
                         List<Component> townsteadContext) {
        this(questId, villagerUuid, title, giverName, chainLabel, objectives, ready, suspended, tracked,
                deadlineGameTime, townsteadContext, List.of(), false);
    }

    public static void encode(RegistryFriendlyByteBuf buf, QuestLogEntry entry) {
        buf.writeResourceLocation(entry.questId);
        buf.writeUUID(entry.villagerUuid);
        NetComponents.write(buf, entry.title);
        NetComponents.write(buf, entry.giverName);
        NetComponents.write(buf, entry.chainLabel);
        buf.writeCollection(entry.objectives, (b, v) -> CardObjective.encode((RegistryFriendlyByteBuf) b, v));
        buf.writeBoolean(entry.ready);
        buf.writeBoolean(entry.suspended);
        buf.writeBoolean(entry.tracked);
        buf.writeBoolean(entry.deadlineGameTime.isPresent());
        if (entry.deadlineGameTime.isPresent()) {
            buf.writeVarLong(entry.deadlineGameTime.getAsLong());
        }
        buf.writeCollection(entry.townsteadContext, NetComponents::write);
        buf.writeCollection(entry.notes, NetComponents::write);
        buf.writeBoolean(entry.hasArea);
        buf.writeUtf(entry.instanceKey, 256);
        NetComponents.write(buf, entry.description);
        buf.writeCollection(entry.rewards, NetComponents::write);
        buf.writeBoolean(entry.suspensionReason.isPresent());
        entry.suspensionReason.ifPresent(reason -> NetComponents.write(buf, reason));
    }

    public static QuestLogEntry decode(RegistryFriendlyByteBuf buf) {
        return new QuestLogEntry(
                buf.readResourceLocation(),
                buf.readUUID(),
                NetComponents.read(buf),
                NetComponents.read(buf),
                NetComponents.read(buf),
                dev.otectus.mcaquests.network.PacketCollections.readList(buf, b -> CardObjective.decode((RegistryFriendlyByteBuf) b)),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean() ? OptionalLong.of(buf.readVarLong()) : OptionalLong.empty(),
                dev.otectus.mcaquests.network.PacketCollections.readList(buf, NetComponents::read),
                dev.otectus.mcaquests.network.PacketCollections.readList(buf, NetComponents::read),
                buf.readBoolean(),
                buf.readUtf(256),
                NetComponents.read(buf),
                dev.otectus.mcaquests.network.PacketCollections.readList(buf, NetComponents::read),
                buf.readBoolean() ? Optional.of(NetComponents.read(buf)) : Optional.empty());
    }
}
