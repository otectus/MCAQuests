package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.state.QuestHistory;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Aggregated non-completion quest outcome entry (failed, abandoned, or declined) synced for the
 * Adventurer's Journal history view.
 */
public record JournalOutcomeEntry(
        ResourceLocation questId,
        Component questTitle,
        QuestHistory.Outcome outcome,
        int count) {

    public JournalOutcomeEntry {
        questId = questId == null ? new ResourceLocation("mcaquests", "unknown") : questId;
        questTitle = questTitle == null ? Component.empty() : questTitle;
        outcome = outcome == null ? QuestHistory.Outcome.FAILED : outcome;
        count = Math.max(1, count);
    }

    public static void encode(FriendlyByteBuf buf, JournalOutcomeEntry entry) {
        buf.writeResourceLocation(entry.questId);
        buf.writeComponent(entry.questTitle);
        buf.writeEnum(entry.outcome);
        buf.writeVarInt(entry.count);
    }

    public static JournalOutcomeEntry decode(FriendlyByteBuf buf) {
        return new JournalOutcomeEntry(
                buf.readResourceLocation(),
                buf.readComponent(),
                buf.readEnum(QuestHistory.Outcome.class),
                buf.readVarInt());
    }
}
