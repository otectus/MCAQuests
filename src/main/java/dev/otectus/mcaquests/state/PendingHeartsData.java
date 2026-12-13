package dev.otectus.mcaquests.state;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Hearts owed to a villager who was not loaded when the reward was granted, kept until the villager
 * and the player are both available.
 *
 * <h2>Why MCA: Quests owns this</h2>
 *
 * <p>Community-project and situation rewards pay hearts to every resident of a village, but a resident
 * who is unloaded cannot receive them there and then. Through MCA 7.6 this mod handed the amount to
 * MCA's own {@code Village#pushHearts(UUID,int)} queue — but MCA deleted that queue (and the whole
 * "unspent hearts" mechanism behind it) in the 7.7 line, so there is nothing left to hand off to.
 *
 * <p>Keeping the ledger here is also more faithful than the old behaviour was. MCA's queue was
 * village-wide and player-agnostic, while the loaded-villager path right beside it
 * ({@code McaCompat.addHearts}) has always been <em>per player</em> — the same grant therefore meant
 * two different things depending on whether a chunk happened to be loaded. This ledger records the
 * player, so loaded and unloaded residents now receive exactly the same reward, on every MCA version.
 *
 * <p>Stored as {@code villager UUID -> player UUID -> amount} and pinned to the overworld's data
 * storage, matching {@code ProjectSavedData}. Amounts for the same pair accumulate, and an entry that
 * sums to zero is dropped rather than persisted. Entries survive restarts; they are drained by
 * {@code PendingHeartsEvents} when the villager next loads or the player next logs in.
 */
public final class PendingHeartsData extends SavedData {

    public static final String DATA_NAME = "mcaquests_pending_hearts";

    /** DataFixTypes is null: no vanilla data fixer applies to this mod's own store. */
    public static final SavedData.Factory<PendingHeartsData> FACTORY =
            new SavedData.Factory<>(PendingHeartsData::new, PendingHeartsData::load, null);

    private static final String KEY_ENTRIES = "entries";
    private static final String KEY_VILLAGER = "villager";
    private static final String KEY_OWED = "owed";
    private static final String KEY_PLAYER = "player";
    private static final String KEY_AMOUNT = "amount";
    private static final String KEY_UPDATED_TICK = "updated_tick";

    private final Map<UUID, Map<UUID, Integer>> owed = new LinkedHashMap<>();
    private final Map<UUID, Long> updatedAt = new LinkedHashMap<>();

    public PendingHeartsData() {
    }

    public static PendingHeartsData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Adds {@code amount} hearts owed by {@code player} to {@code villager}. Amounts accumulate, and a
     * pair whose running total reaches zero is removed — so equal and opposite grants leave no trace.
     */
    public void queue(UUID villager, UUID player, int amount) {
        queue(villager, player, amount, -1L);
    }

    /** Variant recording the current game tick for bounded age eviction. */
    public void queue(UUID villager, UUID player, int amount, long gameTime) {
        if (villager == null || player == null || amount == 0) {
            return;
        }
        Map<UUID, Integer> perPlayer = owed.computeIfAbsent(villager, key -> new LinkedHashMap<>());
        int total = perPlayer.merge(player, amount, (before, delta) ->
                (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (long) before + delta)));
        if (total == 0) {
            perPlayer.remove(player);
        }
        if (perPlayer.isEmpty()) {
            owed.remove(villager);
            updatedAt.remove(villager);
        } else if (gameTime >= 0L) {
            updatedAt.put(villager, gameTime);
        }
        setDirty();
    }

    /** True when anything at all is owed — lets the join handler skip work in the common case. */
    public boolean isEmpty() {
        return owed.isEmpty();
    }

    /** Everything owed to {@code villager}, as an immutable snapshot. Never null. */
    public Map<UUID, Integer> owedTo(UUID villager) {
        Map<UUID, Integer> perPlayer = owed.get(villager);
        return perPlayer == null ? Map.of() : Map.copyOf(perPlayer);
    }

    /** Every villager with something owed, as a snapshot safe to iterate while draining. */
    public List<UUID> villagersOwed() {
        return new ArrayList<>(owed.keySet());
    }

    /** Clears one (villager, player) debt after it has actually been paid. */
    public void clear(UUID villager, UUID player) {
        Map<UUID, Integer> perPlayer = owed.get(villager);
        if (perPlayer == null || perPlayer.remove(player) == null) {
            return;
        }
        if (perPlayer.isEmpty()) {
            owed.remove(villager);
            updatedAt.remove(villager);
        }
        setDirty();
    }

    /**
     * Evicts debts belonging to known-dead villagers, expired entries past {@code maxAgeTicks}, and
     * oldest entries beyond {@code maxEntries}. Returns how many villager buckets were removed.
     */
    public int pruneDeadAndExpired(DeadGiversData deadGivers, long now, long maxAgeTicks, int maxEntries) {
        int removed = 0;
        var it = owed.entrySet().iterator();
        while (it.hasNext()) {
            UUID villager = it.next().getKey();
            boolean dead = deadGivers != null && deadGivers.isDead(villager);
            Long stamp = updatedAt.get(villager);
            boolean expired = maxAgeTicks > 0L && stamp != null && stamp >= 0L && (now - stamp) > maxAgeTicks;
            if (dead || expired) {
                it.remove();
                updatedAt.remove(villager);
                removed++;
            }
        }
        if (maxEntries > 0 && owed.size() > maxEntries) {
            int excess = owed.size() - maxEntries;
            var capIt = owed.entrySet().iterator();
            while (capIt.hasNext() && excess > 0) {
                UUID villager = capIt.next().getKey();
                capIt.remove();
                updatedAt.remove(villager);
                removed++;
                excess--;
            }
        }
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        owed.forEach((villager, perPlayer) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID(KEY_VILLAGER, villager);
            Long stamp = updatedAt.get(villager);
            if (stamp != null && stamp >= 0L) {
                entry.putLong(KEY_UPDATED_TICK, stamp);
            }
            ListTag debts = new ListTag();
            perPlayer.forEach((player, amount) -> {
                CompoundTag debt = new CompoundTag();
                debt.putUUID(KEY_PLAYER, player);
                debt.putInt(KEY_AMOUNT, amount);
                debts.add(debt);
            });
            entry.put(KEY_OWED, debts);
            entries.add(entry);
        });
        tag.put(KEY_ENTRIES, entries);
        return tag;
    }

    public static PendingHeartsData load(CompoundTag tag, HolderLookup.Provider registries) {
        PendingHeartsData data = new PendingHeartsData();
        ListTag entries = tag.getList(KEY_ENTRIES, Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID(KEY_VILLAGER)) {
                continue;
            }
            UUID villager = entry.getUUID(KEY_VILLAGER);
            Map<UUID, Integer> perPlayer = new LinkedHashMap<>();
            ListTag debts = entry.getList(KEY_OWED, Tag.TAG_COMPOUND);
            for (int j = 0; j < debts.size(); j++) {
                CompoundTag debt = debts.getCompound(j);
                if (!debt.hasUUID(KEY_PLAYER)) {
                    continue;
                }
                int amount = debt.getInt(KEY_AMOUNT);
                if (amount != 0) {
                    perPlayer.put(debt.getUUID(KEY_PLAYER), amount);
                }
            }
            if (!perPlayer.isEmpty()) {
                data.owed.put(villager, perPlayer);
                if (entry.contains(KEY_UPDATED_TICK, Tag.TAG_LONG)) {
                    data.updatedAt.put(villager, entry.getLong(KEY_UPDATED_TICK));
                }
            }
        }
        return data;
    }
}
