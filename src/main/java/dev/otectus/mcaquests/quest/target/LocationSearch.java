package dev.otectus.mcaquests.quest.target;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * A destination search an accepted quest has started and not finished (1.8.1).
 *
 * <p>The vanilla-village fallback is a structure search, and structure searches run a slice at a time on
 * the server-wide queue: the answer may arrive seconds after the quest was accepted. Until 1.8.1 that
 * search was asked again from wherever the <em>player</em> happened to be standing on each poll, so a
 * player who accepted a well-repair job and walked away could have the job's village chosen near the
 * next town instead. The search is now pinned: where it started (the giver, at acceptance), in which
 * world, and when, so walking elsewhere can never change what the job means.
 *
 * @param origin    where the search measures from: the giver's position when the quest was accepted
 * @param dimension the world the search runs in, which is the world the quest was accepted in
 * @param startedAt the game time the search began
 * @param missedAt  the game time a finished search last came back with nothing within the quest's
 *                  radius, or {@code -1} while it is still running. A miss is retried after a while:
 *                  a bounded search that found nothing is not proof that no village will ever generate
 */
public record LocationSearch(BlockPos origin, ResourceLocation dimension, long startedAt, long missedAt) {

    private static final String K_ORIGIN = "origin";
    private static final String K_DIMENSION = "dim";
    private static final String K_STARTED = "started";
    private static final String K_MISSED = "missed";

    public static LocationSearch start(BlockPos origin, ResourceLocation dimension, long now) {
        return new LocationSearch(origin, dimension, now, -1L);
    }

    public boolean missed() {
        return missedAt >= 0L;
    }

    public LocationSearch miss(long now) {
        return new LocationSearch(origin, dimension, startedAt, now);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong(K_ORIGIN, origin.asLong());
        tag.putString(K_DIMENSION, dimension.toString());
        tag.putLong(K_STARTED, startedAt);
        if (missedAt >= 0L) {
            tag.putLong(K_MISSED, missedAt);
        }
        return tag;
    }

    /** Reads one back, or {@code null} when the tag is absent or malformed. */
    @Nullable
    public static LocationSearch load(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains(K_ORIGIN, Tag.TAG_LONG) || !tag.contains(K_DIMENSION, Tag.TAG_STRING)) {
            return null;
        }
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(K_DIMENSION));
        if (dimension == null) {
            return null;
        }
        return new LocationSearch(BlockPos.of(tag.getLong(K_ORIGIN)), dimension, tag.getLong(K_STARTED),
                tag.contains(K_MISSED, Tag.TAG_LONG) ? tag.getLong(K_MISSED) : -1L);
    }
}
