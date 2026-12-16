package dev.otectus.mcaquests.quest.objective;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Per-objective UUID deduplication and resolution-channel bookkeeping stored inside
 * {@link ObjectiveProgress#extra()}.
 *
 * <p>Prevents double-counting across Surrender &amp; Redemption lifecycle transitions:
 * <ul>
 *   <li>A mob that surrenders, retaliates, and returns to surrender cannot credit twice.</li>
 *   <li>A mob credited non-lethally (by surrender or redemption) cannot credit the same
 *       elimination/defense objective a second time if killed or further transitioned afterward.</li>
 *   <li>Duplicate redemption transactions ({@code transactionId}) or aliased actor/canonical UUIDs
 *       for the same character can only claim an objective once.</li>
 * </ul>
 */
public final class MobCompatObjectiveDedupe {

    private static final String KEY_CREDITED = "mc_credited";
    private static final String KEY_RESOLUTION_PREFIX = "mc_res_";
    private static final int MAX_TRACKED_IDS = 256;

    private MobCompatObjectiveDedupe() {
    }

    /**
     * Atomically checks whether any of {@code canonicalUuid}, {@code actorUuid}, or {@code txUuid}
     * has already been claimed on {@code progress}. If none have, records all non-null IDs and
     * returns {@code true}; otherwise leaves state unchanged and returns {@code false}.
     */
    public static boolean tryClaim(ObjectiveProgress progress,
                                   @Nullable UUID canonicalUuid,
                                   @Nullable UUID actorUuid,
                                   @Nullable UUID txUuid) {
        Set<String> incoming = new LinkedHashSet<>(3);
        if (canonicalUuid != null) {
            incoming.add(canonicalUuid.toString());
        }
        if (actorUuid != null) {
            incoming.add(actorUuid.toString());
        }
        if (txUuid != null) {
            incoming.add(txUuid.toString());
        }
        if (incoming.isEmpty()) {
            return true;
        }
        CompoundTag extra = progress.extra();
        ListTag list = extra.contains(KEY_CREDITED, Tag.TAG_LIST)
                ? extra.getList(KEY_CREDITED, Tag.TAG_STRING)
                : new ListTag();
        Set<String> existing = new LinkedHashSet<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            existing.add(list.getString(i));
        }
        for (String id : incoming) {
            if (existing.contains(id)) {
                return false;
            }
        }
        for (String id : incoming) {
            if (list.size() >= MAX_TRACKED_IDS && !list.isEmpty()) {
                list.remove(0);
            }
            list.add(StringTag.valueOf(id));
        }
        extra.put(KEY_CREDITED, list);
        return true;
    }

    /** Returns true if {@code uuid} has already been claimed on {@code progress}. */
    public static boolean hasClaimed(ObjectiveProgress progress, @Nullable UUID uuid) {
        if (uuid == null) {
            return false;
        }
        CompoundTag extra = progress.extra();
        if (!extra.contains(KEY_CREDITED, Tag.TAG_LIST)) {
            return false;
        }
        String needle = uuid.toString();
        ListTag list = extra.getList(KEY_CREDITED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (needle.equals(list.getString(i))) {
                return true;
            }
        }
        return false;
    }

    /** Records how an objective step was resolved ({@code "kill"}, {@code "surrender"}, {@code "redeem"}). */
    public static void recordResolution(ObjectiveProgress progress, String kind) {
        if (kind == null || kind.isBlank()) {
            return;
        }
        String key = KEY_RESOLUTION_PREFIX + kind.trim().toLowerCase(java.util.Locale.ROOT);
        CompoundTag extra = progress.extra();
        extra.putInt(key, Math.max(0, extra.getInt(key)) + 1);
    }

    /** Returns how many times this objective has been credited via {@code kind}. */
    public static int resolutionCount(ObjectiveProgress progress, String kind) {
        if (kind == null || kind.isBlank()) {
            return 0;
        }
        String key = KEY_RESOLUTION_PREFIX + kind.trim().toLowerCase(java.util.Locale.ROOT);
        return Math.max(0, progress.extra().getInt(key));
    }
}
