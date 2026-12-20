package dev.otectus.mcaquests.compat.mobcompat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.ReflectiveEvents;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.narrative.graph.QuestGraphEngine;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.RedeemCharacterObjective;
import dev.otectus.mcaquests.quest.objective.SurrenderMobObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Receives reflection-isolated MobCompat 0.4.0 surrender and redemption events, advances
 * matching quest objectives with strict UUID deduplication, preserves target UUID bindings across
 * actor-to-resident redemption transitions, evaluates branching quest graphs immediately, and
 * emits narrative events.
 */
public final class MobCompatSurrenderProgress {

    public static final String FLAG_HAS_REDEEMED_OUTLAW = "mcaquests:has_redeemed_outlaw";
    public static final String FLAG_REDEEMED_ILLAGER = "mcaquests:redeemed_illager";
    public static final String FLAG_REDEEMED_WITCH = "mcaquests:redeemed_witch";

    private MobCompatSurrenderProgress() {
    }

    public static void onReflectiveSurrendered(@Nullable Object event) {
        if (event == null) {
            return;
        }
        Object levelObj = ReflectiveEvents.callNoArg(event, "getLevel");
        Object actorObj = ReflectiveEvents.callNoArg(event, "getActor");
        Object causeObj = ReflectiveEvents.callNoArg(event, "getCause");
        UUID characterUuid = ReflectiveEvents.uuidProp(event, "getCharacterUuid");
        String adapter = nonNull(ReflectiveEvents.stringProp(event, "getAdapter"));
        String actorType = nonNull(ReflectiveEvents.stringProp(event, "getActorType"));
        boolean initial = ReflectiveEvents.boolProp(event, "isInitialSurrender", false);
        String reason = nonNull(ReflectiveEvents.stringProp(event, "getTriggerReason"));
        if (levelObj instanceof ServerLevel level && actorObj instanceof Mob actor && characterUuid != null) {
            ServerPlayer cause = causeObj instanceof ServerPlayer sp ? sp : null;
            handleSurrendered(level, actor, cause, characterUuid, adapter, actorType, initial, reason);
        }
    }

    public static void onReflectiveRedeemed(@Nullable Object event) {
        if (event == null) {
            return;
        }
        Object levelObj = ReflectiveEvents.callNoArg(event, "getLevel");
        Object playerObj = ReflectiveEvents.callNoArg(event, "getPlayer");
        Object formerActorObj = ReflectiveEvents.callNoArg(event, "getFormerActor");
        Object redeemedPersonObj = ReflectiveEvents.callNoArg(event, "getRedeemedPerson");
        UUID characterUuid = ReflectiveEvents.uuidProp(event, "getCharacterUuid");
        UUID formerActorUuid = ReflectiveEvents.uuidProp(event, "getFormerActorUuid");
        String formerAdapter = nonNull(ReflectiveEvents.stringProp(event, "getFormerAdapter"));
        String formerActorType = nonNull(ReflectiveEvents.stringProp(event, "getFormerActorType"));
        UUID txId = ReflectiveEvents.uuidProp(event, "getTransactionId");
        if (levelObj instanceof ServerLevel level
                && playerObj instanceof ServerPlayer player
                && redeemedPersonObj instanceof LivingEntity redeemedPerson
                && characterUuid != null) {
            LivingEntity formerActor = formerActorObj instanceof LivingEntity le ? le : null;
            handleRedeemed(level, player, formerActor, redeemedPerson, characterUuid, formerActorUuid,
                    formerAdapter, formerActorType, txId);
        }
    }

    public static void onReflectiveSurrenderBroken(@Nullable Object event) {
        if (event == null || !MobCompatBridge.isSurrenderIntegrationAvailable()) {
            return;
        }
        Object levelObj = ReflectiveEvents.callNoArg(event, "getLevel");
        UUID characterUuid = ReflectiveEvents.uuidProp(event, "getCharacterUuid");
        Object aggressorPlayerObj = ReflectiveEvents.callNoArg(event, "getAggressorPlayer");
        int betrayalCount = ReflectiveEvents.intProp(event, "getBetrayalCount", 1);
        boolean already = ReflectiveEvents.boolProp(event, "isAlreadyRetaliating", false);
        if (already || !(levelObj instanceof ServerLevel level) || characterUuid == null) {
            return;
        }
        List<UUID> players = aggressorPlayerObj instanceof ServerPlayer sp ? List.of(sp.getUUID()) : List.of();
        ReflectiveEvents.publishNarrative(
                level.getServer(),
                NarrativeEventTypes.MOBCOMPAT_SURRENDER_BROKEN.id(),
                MobCompatBridge.MOD_ID,
                true,
                level.dimension().location(),
                OptionalInt.empty(),
                List.of(characterUuid),
                players,
                Map.of("betrayal_count", Integer.toString(betrayalCount)),
                "surrender_broken:" + characterUuid + ":" + betrayalCount);
    }

    /** Directly testable entry point for surrender progression. */
    public static void handleSurrendered(ServerLevel level,
                                         LivingEntity actor,
                                         @Nullable ServerPlayer cause,
                                         UUID characterUuid,
                                         String adapter,
                                         String actorType,
                                         boolean initialSurrender,
                                         String triggerReason) {
        if (!MobCompatBridge.isSurrenderIntegrationAvailable() || cause == null || !initialSurrender) {
            return;
        }
        if (cause.level() != level) {
            return;
        }
        UUID actorUuid = actor.getUUID();
        boolean[] anyChanged = {false};

        QuestCapabilities.get(cause).ifPresent(data -> {
            List<QuestGraphEngine.TerminalIntent> graphTerminals = new ArrayList<>();
            for (ActiveQuest active : new ArrayList<>(data.active())) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    if (QuestDrift.drifted(active, def)) {
                        return;
                    }
                    boolean questChanged = false;
                    List<QuestObjective> objectives = def.objectives();
                    Set<Integer> activeIndices = active.graphState() != null
                            ? QuestGraphEngine.activeObjectiveIndices(def, active)
                            : null;
                    for (int i = 0; i < objectives.size(); i++) {
                        if (activeIndices != null && !activeIndices.contains(i)) {
                            continue;
                        }
                        QuestObjective objective = objectives.get(i);
                        ObjectiveProgress progress = active.progress(i);
                        if (objective.unavailableReason(cause, active, progress, level).isPresent()) {
                            continue;
                        }
                        if (objective instanceof SurrenderMobObjective surrenderObj) {
                            questChanged |= surrenderObj.creditSurrender(
                                    cause, active, progress, actor, characterUuid, adapter, actorType);
                        } else if (objective instanceof KillEntityObjective killObj) {
                            questChanged |= killObj.creditNonLethal(
                                    progress, actor, characterUuid, actorUuid, "surrender");
                        } else if (objective instanceof DefendLocationObjective defendLoc) {
                            questChanged |= defendLoc.creditNonLethal(
                                    cause, active, progress, actor, characterUuid, actorUuid, "surrender").credited();
                        } else if (objective instanceof DefendVillagerObjective defendVil) {
                            questChanged |= defendVil.onNonLethal(
                                    cause, active, progress, actor, characterUuid, actorUuid, "surrender", level);
                        }
                    }
                    if (questChanged) {
                        anyChanged[0] = true;
                        if (active.graphState() != null) {
                            QuestGraphEngine.evaluateState(cause, data, active, def);
                            QuestGraphEngine.collectTerminalIntent(active, def, graphTerminals);
                        }
                    }
                });
            }
            QuestGraphEngine.dispatchTerminalIntents(cause, data, graphTerminals);
        });

        if (anyChanged[0]) {
            QuestManager.syncLog(cause);
        }

        ReflectiveEvents.publishNarrative(
                level.getServer(),
                NarrativeEventTypes.MOBCOMPAT_CHARACTER_SURRENDERED.id(),
                MobCompatBridge.MOD_ID,
                true,
                level.dimension().location(),
                McaCompat.getHomeVillageId(actor),
                List.of(characterUuid),
                List.of(cause.getUUID()),
                Map.of(
                        "adapter", adapter,
                        "actor_type", actorType,
                        "reason", triggerReason),
                "surrender:" + characterUuid);
    }

    /** Directly testable entry point for redemption progression and UUID continuity. */
    public static void handleRedeemed(ServerLevel level,
                                      ServerPlayer player,
                                      @Nullable LivingEntity formerActor,
                                      LivingEntity redeemedPerson,
                                      UUID characterUuid,
                                      @Nullable UUID formerActorUuid,
                                      String formerAdapter,
                                      String formerActorType,
                                      @Nullable UUID transactionId) {
        if (!MobCompatBridge.isSurrenderIntegrationAvailable() || player == null || player.level() != level) {
            return;
        }

        remapTargetBindingsAcrossOnlinePlayers(level.getServer(), formerActorUuid, characterUuid);

        boolean[] anyChanged = {false};
        MobCompatArchetype formerArch = MobCompatArchetype.classify(formerAdapter, formerActorType, "hostile");

        QuestCapabilities.get(player).ifPresent(data -> {
            data.addKnowledgeFlag(FLAG_HAS_REDEEMED_OUTLAW);
            if (formerArch.isWitch()) {
                data.addKnowledgeFlag(FLAG_REDEEMED_WITCH);
            } else if (formerArch.isIllagerFamily()) {
                data.addKnowledgeFlag(FLAG_REDEEMED_ILLAGER);
            }

            LivingEntity matchEntity = formerActor != null ? formerActor : redeemedPerson;
            List<QuestGraphEngine.TerminalIntent> graphTerminals = new ArrayList<>();
            for (ActiveQuest active : new ArrayList<>(data.active())) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    if (QuestDrift.drifted(active, def)) {
                        return;
                    }
                    boolean questChanged = false;
                    List<QuestObjective> objectives = def.objectives();
                    Set<Integer> activeIndices = active.graphState() != null
                            ? QuestGraphEngine.activeObjectiveIndices(def, active)
                            : null;
                    for (int i = 0; i < objectives.size(); i++) {
                        if (activeIndices != null && !activeIndices.contains(i)) {
                            continue;
                        }
                        QuestObjective objective = objectives.get(i);
                        ObjectiveProgress progress = active.progress(i);
                        if (objective.unavailableReason(player, active, progress, level).isPresent()) {
                            continue;
                        }
                        if (objective instanceof RedeemCharacterObjective redeemObj) {
                            questChanged |= redeemObj.creditRedemption(
                                    player, active, progress, formerActor, redeemedPerson,
                                    characterUuid, formerActorUuid, formerAdapter, formerActorType, transactionId);
                        } else if (objective instanceof KillEntityObjective killObj) {
                            questChanged |= killObj.creditNonLethal(
                                    progress, matchEntity, characterUuid, formerActorUuid, "redeem");
                        } else if (objective instanceof DefendLocationObjective defendLoc) {
                            questChanged |= defendLoc.creditNonLethal(
                                    player, active, progress, matchEntity, characterUuid, formerActorUuid, "redeem")
                                    .credited();
                        } else if (objective instanceof DefendVillagerObjective defendVil) {
                            questChanged |= defendVil.onNonLethal(
                                    player, active, progress, matchEntity, characterUuid, formerActorUuid, "redeem",
                                    level);
                        }
                    }
                    if (questChanged) {
                        anyChanged[0] = true;
                        if (active.graphState() != null) {
                            QuestGraphEngine.evaluateState(player, data, active, def);
                            QuestGraphEngine.collectTerminalIntent(active, def, graphTerminals);
                        }
                    }
                });
            }
            QuestGraphEngine.dispatchTerminalIntents(player, data, graphTerminals);
        });

        if (anyChanged[0]) {
            QuestManager.syncLog(player);
        }

        String dedupeId = transactionId != null ? transactionId.toString() : characterUuid.toString();
        ReflectiveEvents.publishNarrative(
                level.getServer(),
                NarrativeEventTypes.MOBCOMPAT_CHARACTER_REDEEMED.id(),
                MobCompatBridge.MOD_ID,
                true,
                level.dimension().location(),
                McaCompat.getHomeVillageId(redeemedPerson),
                List.of(characterUuid),
                List.of(player.getUUID()),
                Map.of(
                        "former_adapter", formerAdapter,
                        "former_actor_type", formerActorType,
                        "former_archetype", formerArch.id()),
                "redeem:" + dedupeId);
    }

    /**
     * Remaps any active objective target UUIDs pointing at the retired native actor UUID to the
     * canonical MCA person UUID ({@code characterUuid}), keeping rescue/escort/protect/defend
     * objectives intact after redemption.
     */
    public static int remapTargetBindings(@Nullable PlayerQuestData data,
                                          @Nullable UUID formerActorUuid,
                                          @Nullable UUID canonicalUuid) {
        if (data == null || formerActorUuid == null || canonicalUuid == null || formerActorUuid.equals(canonicalUuid)) {
            return 0;
        }
        int remapped = 0;
        for (ActiveQuest active : data.active()) {
            for (ObjectiveProgress progress : active.allProgress()) {
                if (formerActorUuid.equals(progress.targetUuid())) {
                    progress.setTargetUuid(canonicalUuid);
                    remapped++;
                }
            }
        }
        return remapped;
    }

    private static void remapTargetBindingsAcrossOnlinePlayers(@Nullable MinecraftServer server,
                                                               @Nullable UUID formerActorUuid,
                                                               @Nullable UUID canonicalUuid) {
        if (server == null || formerActorUuid == null || canonicalUuid == null
                || formerActorUuid.equals(canonicalUuid)) {
            return;
        }
        Set<ServerPlayer> updated = new LinkedHashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestCapabilities.get(player).ifPresent(data -> {
                if (remapTargetBindings(data, formerActorUuid, canonicalUuid) > 0) {
                    updated.add(player);
                }
            });
        }
        updated.forEach(QuestManager::syncLog);
    }

    private static String nonNull(@Nullable String s) {
        return s == null ? "" : s;
    }
}
