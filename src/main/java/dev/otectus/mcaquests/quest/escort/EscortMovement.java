package dev.otectus.mcaquests.quest.escort;

import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Server-thread-only movement ownership for quest escorts. A staged safety hold has its own durable
 * registry ({@link EscortHoldRegistry}).
 *
 * <p>Publishes the ecosystem-shared {@link #ESCORT_LEASE_KEY} {@code PersistentData} boolean while
 * an escort lease is active, and yields/pauses whenever {@link #CRIME_DETAINED_KEY} is set on the
 * villager (XM-007: {@code mcacrime:detained} &gt; {@code mcakingdoms:duty} &gt; {@code mcaquests:escort}).
 */
public final class EscortMovement {

    /** Shared cross-mod PersistentData boolean marker published during active quest escorts (XM-007). */
    public static final String ESCORT_LEASE_KEY = "mcaquests:escort";
    /** Higher-priority MCA: Crime detention/custody PersistentData marker that preempts quest escorts. */
    public static final String CRIME_DETAINED_KEY = "mcacrime:detained";

    private EscortMovement() {}

    private record Lease(ServerPlayer player, ActiveQuest quest, ObjectiveProgress leg, boolean lead, int tick) {}
    private static final Map<LivingEntity, Lease> LEASES = new IdentityHashMap<>();

    /** True when MCA: Crime has marked {@code entity} as detained/in-custody. */
    public static boolean isDetained(@Nullable Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(CRIME_DETAINED_KEY);
    }

    /** True when {@code entity} currently holds an active in-memory escort movement lease. */
    public static boolean isLeased(@Nullable Entity entity) {
        return entity instanceof LivingEntity living && LEASES.containsKey(living);
    }

    /** Publishes the {@link #ESCORT_LEASE_KEY} PersistentData marker on {@code entity}. */
    public static void markEscorting(@Nullable Entity entity) {
        if (entity != null && !isDetained(entity)) {
            entity.getPersistentData().putBoolean(ESCORT_LEASE_KEY, true);
        }
    }

    /** Removes the {@link #ESCORT_LEASE_KEY} PersistentData marker from {@code entity}. */
    public static void clearEscorting(@Nullable Entity entity) {
        if (entity != null && entity.getPersistentData().contains(ESCORT_LEASE_KEY)) {
            entity.getPersistentData().remove(ESCORT_LEASE_KEY);
        }
    }

    public static boolean claim(ServerPlayer player, ActiveQuest quest, ObjectiveProgress leg,
                                LivingEntity subject, boolean lead) {
        Lease current = LEASES.get(subject);
        if (isDetained(subject)) {
            if (current != null) {
                stop(subject, LEASES.remove(subject));
            } else {
                clearEscorting(subject);
            }
            return false;
        }
        if (current != null && (current.player != player || current.quest != quest || current.leg != leg))
            return false;
        // Never take over a player's existing FOLLOW order.
        if ((current == null || lead) && McaHandles.isFollowing(subject)) return false;
        LEASES.put(subject, new Lease(player, quest, leg, lead, player.serverLevel().getServer().getTickCount()));
        markEscorting(subject);
        return true;
    }

    public static boolean owns(LivingEntity subject, ObjectiveProgress leg) {
        if (isDetained(subject)) {
            Lease removed = LEASES.remove(subject);
            if (removed != null) {
                stop(subject, removed);
            } else {
                clearEscorting(subject);
            }
            return false;
        }
        Lease current = LEASES.get(subject);
        return current != null && current.leg == leg;
    }

    public static void release(LivingEntity subject, ObjectiveProgress leg) {
        Lease current = LEASES.get(subject);
        if (current != null && current.leg == leg) {
            stop(subject, LEASES.remove(subject));
        }
    }

    /** Releases any escort movement lease on {@code subject} (e.g. on death or arrest preemption). */
    public static void releaseEntity(@Nullable Entity subject) {
        if (subject instanceof LivingEntity living) {
            Lease removed = LEASES.remove(living);
            if (removed != null) {
                stop(living, removed);
                return;
            }
        }
        clearEscorting(subject);
    }

    public static void releaseForPlayer(ServerPlayer player, ActiveQuest quest) {
        LEASES.entrySet().removeIf(entry -> {
            Lease lease = entry.getValue();
            if (lease.player != player || (quest != null && lease.quest != quest)) return false;
            stop(entry.getKey(), lease);
            return true;
        });
    }

    public static void expire(MinecraftServer server) {
        if (LEASES.isEmpty()) return;
        LEASES.entrySet().removeIf(entry -> {
            Lease lease = entry.getValue();
            LivingEntity subject = entry.getKey();
            if (!isDetained(subject)
                    && lease.player.getServer() == server && lease.player.isAlive() && !lease.player.isRemoved()
                    && subject.isAlive() && subject.level() == lease.player.level()
                    && server.getTickCount() - lease.tick <= 21) return false;
            stop(subject, lease);
            return true;
        });
    }

    private static void stop(LivingEntity subject, Lease lease) {
        clearEscorting(subject);
        if (lease.lead) McaCompat.stopVillagerLeading(subject);
        else McaCompat.setQuestGiverFollow(lease.player, subject, false);
    }

    public static void clearForLevel(net.minecraft.world.level.LevelAccessor level) {
        if (LEASES.isEmpty() || level == null) return;
        LEASES.entrySet().removeIf(entry -> {
            if (entry.getKey().level() == level || entry.getValue().player.level() == level) {
                clearEscorting(entry.getKey());
                return true;
            }
            return false;
        });
    }

    public static void clearAll() {
        for (LivingEntity subject : LEASES.keySet()) {
            clearEscorting(subject);
        }
        LEASES.clear();
    }
}
