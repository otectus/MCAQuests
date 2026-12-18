package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadHangoutVisitView;
import dev.otectus.mcaquests.compat.TownsteadResidentRecordView;
import dev.otectus.mcaquests.project.ProjectManager;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadEventObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadObjective;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.QuestCapabilities;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Where Townstead's events become quest and project credit (1.8.2).
 *
 * <p>The typed bridge subscribes once and hands each event here, already on the server thread and unpacked
 * into {@link TownsteadEventFact}. Every quest copy is offered the fact through the same route every other
 * event credit takes, which is what keeps a paused quest, a drifted definition or a world with the system
 * switched off from being credited; each project instance is offered it once.
 *
 * <h2>What is deliberately not done</h2>
 * <ul>
 *   <li><b>No deduplication by likeness.</b> Two loaves baked by one baker in the same tick are two units of
 *       work, and Townstead publishes no event id to tell a duplicate delivery from a second loaf; hashing
 *       worker, verb and time would throw real work away. Each event is subscribed through exactly one route
 *       instead -- not also through the loader's event bus, which mirrors the same events.</li>
 *   <li><b>No player work.</b> A player's own career work is never a villager's production.</li>
 *   <li><b>No chunk loading.</b> A subject that is not loaded is placed by Townstead's resident register,
 *       or not at all.</li>
 * </ul>
 */
public final class TownsteadEventCredit {

    private TownsteadEventCredit() {
    }

    /** A villager finished a unit of work. */
    public static void workCompleted(MinecraftServer server, LivingEntity worker, UUID workerUuid, String careerId,
                                     String verb, Optional<ResourceLocation> object) {
        if (!open(TownsteadCapability.OBSERVE_WORK) || worker == null || worker instanceof Player
                || !TownsteadFeatureAvailability.systemEnabled(TownsteadFeatureAvailability.WORK)) {
            return;
        }
        TownsteadEventFact.Work fact = new TownsteadEventFact.Work(workerUuid, worker,
                worker.level().dimension().location(), McaCompat.getHomeVillageId(worker),
                careerId == null ? "" : careerId, verb == null ? "" : verb,
                object == null ? Optional.empty() : object);
        dispatch(server, fact);
    }

    /** As above, with the work's magnitude, which is reported but never counted as items (see the work objective). */
    public static void workCompleted(MinecraftServer server, LivingEntity worker, UUID workerUuid, String careerId,
                                     String verb, Optional<ResourceLocation> object, float magnitude) {
        workCompleted(server, worker, workerUuid, careerId, verb, object);
    }

    /** A hangout visit ended. Only a successful one is ever credited; that is the objective's decision. */
    public static void hangoutEnded(MinecraftServer server, Optional<Entity> villager, UUID visitor,
                                    TownsteadHangoutVisitView visit, boolean success) {
        if (!open(TownsteadCapability.READ_HANGOUTS) || visit == null
                || !TownsteadFeatureAvailability.systemEnabled(TownsteadFeatureAvailability.HANGOUTS)) {
            return;
        }
        Entity loaded = villager == null ? null : villager.orElse(null);
        OptionalInt home = loaded != null ? McaCompat.getHomeVillageId(loaded)
                : registeredVillage(server, visitor, visit.dimension());
        dispatch(server, new TownsteadEventFact.Hangout(visitor, loaded, visit.dimension(), home, visit, success));
    }

    /** Two villagers finished a conversation. */
    public static void conversationHeld(MinecraftServer server, LivingEntity initiator, UUID initiatorUuid,
                                        LivingEntity responder, UUID responderUuid, ResourceLocation topic,
                                        String outcome) {
        if (!open(TownsteadCapability.OBSERVE_CONVERSATIONS) || initiator == null || responder == null
                || initiator instanceof Player || responder instanceof Player) {
            return;
        }
        dispatch(server, new TownsteadEventFact.Conversation(initiatorUuid, responderUuid,
                initiator.level().dimension().location(), McaCompat.getHomeVillageId(initiator),
                McaCompat.getHomeVillageId(responder), topic, outcome == null ? "" : outcome));
    }

    /**
     * A villager ate or drank. Not credit by itself -- it does not say who supplied the food -- but the
     * objectives watching that villager's needs are polled at the next opportunity rather than at the next
     * interval, so a recovery is noticed while it is happening.
     */
    public static void refueled(MinecraftServer server, UUID villager) {
        if (!open(TownsteadCapability.READ_NEEDS)) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (watches(player, villager)) {
                QuestProgressEvents.wakeTownsteadPoll(player);
            }
        }
    }

    // --- plumbing --------------------------------------------------------------------------------

    private static boolean open(TownsteadCapability capability) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        return McaQuestsConfig.COMMON.townsteadEnabled.get() && bridge.isAvailable() && bridge.has(capability);
    }

    /** Offers one fact to every online player's quest copies, then to every project instance, once each. */
    static void dispatch(MinecraftServer server, TownsteadEventFact fact) {
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (!hasEventObjective(player)) {
                continue;
            }
            QuestProgressEvents.forActiveObjectives(player, TownsteadEventObjective.class,
                    (objective, active, progress) -> objective.onTownsteadEvent(player, active, progress, fact));
        }
        ProjectManager.creditTownsteadEvent(server, fact);
    }

    /** A cheap pre-check, so a work event in a busy village does not resolve every quest of every player. */
    private static boolean hasEventObjective(ServerPlayer player) {
        return QuestCapabilities.get(player).map(data -> {
            for (ActiveQuest active : data.active()) {
                Optional<List<QuestObjective>> objectives = QuestDefinitions.resolve(active.questId())
                        .map(def -> active.resolve(def).objectives());
                if (objectives.isPresent()
                        && objectives.get().stream().anyMatch(o -> o instanceof TownsteadEventObjective)) {
                    return true;
                }
            }
            return false;
        }).orElse(false);
    }

    /** True when one of this player's Townstead need objectives is about {@code villager}. */
    private static boolean watches(ServerPlayer player, UUID villager) {
        return QuestCapabilities.get(player).map(data -> {
            for (ActiveQuest active : data.active()) {
                var def = QuestDefinitions.resolve(active.questId())
                        .map(active::resolve)
                        .orElse(null);
                if (def == null) {
                    continue;
                }
                List<QuestObjective> objectives = def.objectives();
                for (int i = 0; i < objectives.size(); i++) {
                    if (!(objectives.get(i) instanceof TownsteadObjective townstead) || townstead.requiredNeeds().isEmpty()) {
                        continue;
                    }
                    ObjectiveProgress progress = active.progress(i);
                    if (villager.equals(progress.targetUuid()) || villager.equals(active.villagerUuid())) {
                        return true;
                    }
                }
            }
            return false;
        }).orElse(false);
    }

    /** The village Townstead's resident register files an unloaded villager under, in {@code dimension}. */
    private static OptionalInt registeredVillage(MinecraftServer server, UUID villager, ResourceLocation dimension) {
        Optional<TownsteadResidentRecordView> record = TownsteadBridge.Holder.get().lastKnownResident(server, villager);
        if (record.isEmpty() || !record.get().alive() || !dimension.equals(record.get().villageDimension())) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(record.get().villageId());
    }

    /** The UUID of an entity, or null. */
    @Nullable
    static UUID uuidOf(@Nullable Entity entity) {
        return entity == null ? null : entity.getUUID();
    }
}
