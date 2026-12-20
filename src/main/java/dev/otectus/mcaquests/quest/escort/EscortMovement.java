package dev.otectus.mcaquests.quest.escort;

import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.IdentityHashMap;
import java.util.Map;

/** Server-thread-only movement ownership. A staged safety hold has its own durable registry. */
public final class EscortMovement {
    private EscortMovement() {}

    private record Lease(ServerPlayer player, ActiveQuest quest, ObjectiveProgress leg, boolean lead, int tick) {}
    private static final Map<LivingEntity, Lease> LEASES = new IdentityHashMap<>();

    public static boolean claim(ServerPlayer player, ActiveQuest quest, ObjectiveProgress leg,
                                LivingEntity subject, boolean lead) {
        Lease current = LEASES.get(subject);
        if (current != null && (current.player != player || current.quest != quest || current.leg != leg))
            return false;
        // Never take over a player's existing FOLLOW order.
        if ((current == null || lead) && McaHandles.isFollowing(subject)) return false;
        LEASES.put(subject, new Lease(player, quest, leg, lead, player.serverLevel().getServer().getTickCount()));
        return true;
    }

    public static boolean owns(LivingEntity subject, ObjectiveProgress leg) {
        Lease current = LEASES.get(subject);
        return current != null && current.leg == leg;
    }

    public static void release(LivingEntity subject, ObjectiveProgress leg) {
        if (owns(subject, leg)) stop(subject, LEASES.remove(subject));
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
            if (lease.player.getServer() == server && lease.player.isAlive() && !lease.player.isRemoved()
                    && subject.isAlive() && subject.level() == lease.player.level()
                    && server.getTickCount() - lease.tick <= 21) return false;
            stop(subject, lease);
            return true;
        });
    }

    private static void stop(LivingEntity subject, Lease lease) {
        if (lease.lead) McaCompat.stopVillagerLeading(subject);
        else McaCompat.setQuestGiverFollow(lease.player, subject, false);
    }

    public static void clearForLevel(net.minecraft.world.level.LevelAccessor level) {
        if (LEASES.isEmpty() || level == null) return;
        LEASES.entrySet().removeIf(entry -> entry.getKey().level() == level || entry.getValue().player.level() == level);
    }

    public static void clearAll() {
        LEASES.clear();
    }
}
