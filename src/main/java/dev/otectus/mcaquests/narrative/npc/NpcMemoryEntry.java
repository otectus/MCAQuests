package dev.otectus.mcaquests.narrative.npc;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Compact episodic memory entry explaining how an NPC remembers a player or settlement development.
 */
public record NpcMemoryEntry(
        long gameTime,
        @Nullable UUID playerUuid,
        String tag,
        int sentimentDelta,
        String summaryKey) {

    public CompoundTag save() {
        CompoundTag nbt = new CompoundTag();
        nbt.putLong("time", gameTime);
        if (playerUuid != null) nbt.putUUID("player", playerUuid);
        nbt.putString("tag", tag == null ? "" : tag);
        nbt.putInt("sentiment", sentimentDelta);
        nbt.putString("summary", summaryKey == null ? "" : summaryKey);
        return nbt;
    }

    public static NpcMemoryEntry load(CompoundTag nbt) {
        return new NpcMemoryEntry(
                nbt.getLong("time"),
                nbt.hasUUID("player") ? nbt.getUUID("player") : null,
                nbt.getString("tag"),
                nbt.getInt("sentiment"),
                nbt.getString("summary"));
    }
}
