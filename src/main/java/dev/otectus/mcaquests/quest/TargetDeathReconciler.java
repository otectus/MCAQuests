package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ProtectEntityObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.DeadGiversData;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntPredicate;

/**
 * Single authoritative evaluator for bound protection and engaged staged-escort target deaths
 * across online death events, login catch-up, and resume (MED-05, MED-06 / T2.2).
 *
 * <p>Filters to currently visible graph objectives and active journey stages, skips copies held for
 * unresolved hand-overs, deduplicates failures by quest copy, attributes failure strictly to the
 * actual giver (never the victim), and emits one message only on actual removal.
 */
public final class TargetDeathReconciler {

    private static final String KEY_LAST_DEATH_RESET = "lastDeathResetTick";

    public enum ActionKind {
        NONE,
        FAIL_PROTECT,
        RESET_PROTECT,
        FAIL_ESCORT
    }

    public record Evaluation(ActionKind kind, List<Integer> resetObjectiveIndices, long deathTick) {
        public static final Evaluation NONE = new Evaluation(ActionKind.NONE, List.of(), -1L);
    }

    public record ReconcileSummary(int protectFailures, int protectResets, int escortFailures) {
        public boolean anyRemoved() {
            return protectFailures > 0 || escortFailures > 0;
        }
    }

    private TargetDeathReconciler() {
    }

    /**
     * Pure evaluator shared by online death handling, login reconciliation, and unit tests.
     * Never infers death from absence; {@code confirmedDeathTick} must supply positive death evidence.
     */
    public static Evaluation evaluate(ActiveQuest active,
                                      QuestDefinition def,
                                      Set<Integer> visibleGraphIndices,
                                      IntPredicate journeyWaiting,
                                      Function<ObjectiveCheck, OptionalLong> confirmedDeathTick) {
        if (active == null || def == null || active.transactionFault().isPresent()) {
            return Evaluation.NONE;
        }
        List<QuestObjective> objectives = def.objectives();
        List<Integer> resetIndices = new ArrayList<>();
        long resetDeathTick = -1L;

        for (int i : visibleGraphIndices) {
            if (i < 0 || i >= objectives.size() || journeyWaiting.test(i)) {
                continue;
            }
            QuestObjective obj = objectives.get(i);
            ObjectiveProgress progress = active.progress(i);

            if (obj instanceof ProtectEntityObjective protect) {
                if (progress.elapsedTicks() >= protect.durationTicks()) {
                    continue; // already protected for the full duration
                }
                UUID boundTarget = boundProtectTargetUuid(protect, active, progress);
                OptionalLong diedAt = confirmedDeathTick.apply(new ObjectiveCheck(i, protect, progress, boundTarget));
                if (diedAt.isEmpty()) {
                    continue;
                }
                if (protect.failOnDeath()) {
                    return new Evaluation(ActionKind.FAIL_PROTECT, List.of(), diedAt.getAsLong());
                }
                long lastReset = progress.extra().contains(KEY_LAST_DEATH_RESET)
                        ? progress.extra().getLong(KEY_LAST_DEATH_RESET) : Long.MIN_VALUE;
                if (diedAt.getAsLong() > lastReset) {
                    resetIndices.add(i);
                    resetDeathTick = Math.max(resetDeathTick, diedAt.getAsLong());
                }
            } else if (obj instanceof EscortEntityObjective escort && escort.isStaged()) {
                if (progress.count() >= 1 || !progress.extra().getBoolean("engaged")) {
                    continue; // completed or Phase-A waiting escortee
                }
                UUID boundTarget = progress.targetUuid();
                if (boundTarget == null) {
                    continue;
                }
                OptionalLong diedAt = confirmedDeathTick.apply(new ObjectiveCheck(i, escort, progress, boundTarget));
                if (diedAt.isPresent()) {
                    return new Evaluation(ActionKind.FAIL_ESCORT, List.of(), diedAt.getAsLong());
                }
            }
        }
        if (!resetIndices.isEmpty()) {
            return new Evaluation(ActionKind.RESET_PROTECT, List.copyOf(resetIndices), resetDeathTick);
        }
        return Evaluation.NONE;
    }

    public record ObjectiveCheck(int index, QuestObjective objective, ObjectiveProgress progress,
                                 @Nullable UUID boundTargetUuid) {
    }

    @Nullable
    public static UUID boundProtectTargetUuid(ProtectEntityObjective protect, ActiveQuest active,
                                              ObjectiveProgress progress) {
        if (progress.targetUuid() != null) {
            return progress.targetUuid();
        }
        if (protect.villager().mode() == VillagerTarget.Mode.SELF) {
            return active.villagerUuid();
        }
        return null;
    }

    /** Handles an online MCA villager death for one player (replaces split protect/escort loops). */
    public static ReconcileSummary onOnlineVillagerDeath(ServerPlayer player, PlayerQuestData data,
                                                         LivingEntity dead, ServerLevel deadLevel) {
        if (player == null || data == null || dead == null || data.isReadOnlyPreserved()) {
            return new ReconcileSummary(0, 0, 0);
        }
        UUID deadId = dead.getUUID();
        long deathTick = deadLevel.getGameTime();
        return reconcileForPlayer(player, data, (active, def, check) -> {
            if (check.objective() instanceof ProtectEntityObjective protect) {
                return protect.matchesTarget(dead, player, active, check.progress(), deadLevel)
                        ? OptionalLong.of(deathTick) : OptionalLong.empty();
            }
            if (check.objective() instanceof EscortEntityObjective) {
                return deadId.equals(check.boundTargetUuid())
                        ? OptionalLong.of(deathTick) : OptionalLong.empty();
            }
            return OptionalLong.empty();
        }, dead);
    }

    /** Replays positive confirmed death evidence from {@link DeadGiversData} when a player logs in. */
    public static ReconcileSummary reconcileOnLogin(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return new ReconcileSummary(0, 0, 0);
        }
        DeadGiversData deadData = DeadGiversData.get(player.getServer());
        if (deadData.isEmpty()) {
            return new ReconcileSummary(0, 0, 0);
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.isReadOnlyPreserved()) {
            return new ReconcileSummary(0, 0, 0);
        }
        return reconcileForPlayer(player, data, (active, def, check) ->
                deadData.confirmedDeathTick(
                        check.boundTargetUuid(),
                        active.instanceIfPresent().orElse(null),
                        active.startGameTime()),
                null);
    }

    @FunctionalInterface
    private interface DeathEvidenceLookup {
        OptionalLong lookup(ActiveQuest active, QuestDefinition def, ObjectiveCheck check);
    }

    private static ReconcileSummary reconcileForPlayer(ServerPlayer player, PlayerQuestData data,
                                                       DeathEvidenceLookup evidence,
                                                       @Nullable LivingEntity dyingEntity) {
        Map<ActiveQuest, FailureIntent> toFail = new LinkedHashMap<>();
        int resets = 0;

        for (ActiveQuest active : new ArrayList<>(data.active())) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            Set<Integer> visible = QuestGraphEngine.visibleObjectiveIndices(player, def, active);
            Evaluation eval = evaluate(
                    active, def, visible,
                    idx -> JourneyActivation.waiting(def, active, idx),
                    check -> evidence.lookup(active, def, check));

            switch (eval.kind()) {
                case FAIL_PROTECT -> toFail.putIfAbsent(active,
                        new FailureIntent(def, QuestFailedEvent.Reason.PROTECT_TARGET_DIED));
                case FAIL_ESCORT -> toFail.putIfAbsent(active,
                        new FailureIntent(def, QuestFailedEvent.Reason.ESCORT_TARGET_DIED));
                case RESET_PROTECT -> {
                    for (int idx : eval.resetObjectiveIndices()) {
                        ObjectiveProgress progress = active.progress(idx);
                        progress.resetElapsed();
                        progress.extra().putLong(KEY_LAST_DEATH_RESET, eval.deathTick());
                        resets++;
                    }
                }
                case NONE -> {
                }
            }
        }

        int protectFailed = 0;
        int escortFailed = 0;
        MinecraftServer server = player.getServer();
        DeadGiversData deadData = server == null ? null : DeadGiversData.get(server);

        for (Map.Entry<ActiveQuest, FailureIntent> entry : toFail.entrySet()) {
            ActiveQuest active = entry.getKey();
            FailureIntent intent = entry.getValue();
            // Always attribute failure to the ACTUAL giver (never the victim if victim != giver, MED-05).
            Entity actualGiver = (dyingEntity != null && dyingEntity.getUUID().equals(active.villagerUuid()))
                    ? dyingEntity
                    : QuestManager.resolveGiver(player, active);
            boolean removed = QuestManager.tryFailQuest(player, active, intent.def(), intent.reason(), actualGiver, data);
            if (removed) {
                if (deadData != null) {
                    active.instanceIfPresent().ifPresent(deadData::releaseWatch);
                }
                if (intent.reason() == QuestFailedEvent.Reason.PROTECT_TARGET_DIED) {
                    protectFailed++;
                } else if (intent.reason() == QuestFailedEvent.Reason.ESCORT_TARGET_DIED) {
                    escortFailed++;
                }
            }
        }
        if (protectFailed > 0) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.protect_target_died"));
        }
        if (escortFailed > 0) {
            player.sendSystemMessage(Component.translatable("mcaquests.message.escort_target_died"));
        }
        return new ReconcileSummary(protectFailed, resets, escortFailed);
    }

    private record FailureIntent(QuestDefinition def, QuestFailedEvent.Reason reason) {
    }
}
