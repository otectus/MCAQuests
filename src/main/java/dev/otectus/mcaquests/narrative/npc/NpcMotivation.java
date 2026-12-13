package dev.otectus.mcaquests.narrative.npc;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Bounded persistent personal motivation or concern held by an NPC.
 */
public record NpcMotivation(
        MotivationCategory category,
        String goalKey,
        int strength,
        @Nullable UUID targetEntityUuid,
        long createdTick,
        long expiresTick) {

    public NpcMotivation {
        category = category == null ? MotivationCategory.IMMEDIATE_NEED : category;
        goalKey = goalKey == null ? "" : goalKey;
        strength = Math.max(0, Math.min(100, strength));
    }

    public boolean isExpiredAt(long now) {
        return expiresTick > 0L && now >= expiresTick;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("cat", category.serializedName());
        tag.putString("goal", goalKey);
        tag.putInt("strength", strength);
        if (targetEntityUuid != null) tag.putUUID("target", targetEntityUuid);
        tag.putLong("created", createdTick);
        tag.putLong("expires", expiresTick);
        return tag;
    }

    public static NpcMotivation load(CompoundTag tag) {
        return new NpcMotivation(
                MotivationCategory.byName(tag.getString("cat")),
                tag.getString("goal"),
                tag.getInt("strength"),
                tag.hasUUID("target") ? tag.getUUID("target") : null,
                tag.getLong("created"),
                tag.getLong("expires"));
    }
}
