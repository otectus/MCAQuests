package dev.otectus.mcaquests.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One completed-quest line in the journal archive: its display title and how many times completed (0.7.0),
 * and since 1.8.2 the quest id it aggregates -- the archive's durable identity. A title is localised and a row
 * position moves whenever anything else is completed, so neither can key a pin or a deep link; the quest id is
 * what the completion history itself is keyed on.
 */
public record JournalArchiveEntry(Component questTitle, int count, ResourceLocation questId) {

    /** The pre-1.8.2 shape, with no identity; only for callers that never had one. */
    public JournalArchiveEntry(Component questTitle, int count) {
        this(questTitle, count, ResourceLocation.fromNamespaceAndPath("mcaquests", "unknown"));
    }

    public static void encode(RegistryFriendlyByteBuf buf, JournalArchiveEntry entry) {
        NetComponents.write(buf, entry.questTitle);
        buf.writeVarInt(entry.count);
        buf.writeResourceLocation(entry.questId);
    }

    public static JournalArchiveEntry decode(RegistryFriendlyByteBuf buf) {
        return new JournalArchiveEntry(NetComponents.read(buf), buf.readVarInt(), buf.readResourceLocation());
    }
}
