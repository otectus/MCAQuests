package dev.otectus.mcaquests.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadObjective;
import dev.otectus.mcaquests.api.event.QuestFailedEvent;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.network.FtbqEditorIdsSync;
import dev.otectus.mcaquests.project.ProjectManager;
import dev.otectus.mcaquests.quest.FailureSpec;
import dev.otectus.mcaquests.quest.kingdom.KingdomQuestLifecycle;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.CapitalsQuestRequirements;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import dev.otectus.mcaquests.quest.TurnInMode;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.BreedAnimalsObjective;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.CureVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.EnterStructureObjective;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.HealEntityObjective;
import dev.otectus.mcaquests.quest.objective.InstallAtSiteObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.ProtectEntityObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.ReachLocationObjective;
import dev.otectus.mcaquests.quest.objective.SleepOrRestObjective;
import dev.otectus.mcaquests.quest.objective.TalkToProfessionObjective;
import dev.otectus.mcaquests.quest.objective.TameAnimalObjective;
import dev.otectus.mcaquests.quest.objective.TradeWithVillagerObjective;
import dev.otectus.mcaquests.quest.objective.UseItemObjective;
import dev.otectus.mcaquests.quest.objective.VillagerTargeted;
import dev.otectus.mcaquests.quest.objective.VisitBiomeObjective;
import dev.otectus.mcaquests.quest.objective.VisitDimensionObjective;
import dev.otectus.mcaquests.quest.situation.CapitalsSituationDetector;
import dev.otectus.mcaquests.quest.objective.WorkOutcome;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.situation.SituationDetectors;
import dev.otectus.mcaquests.quest.situation.SituationManager;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.situation.state.SituationSavedData;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.DeadGiversData;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Server-side progress tracking for event-driven objectives (spec section 19). Only credits the
 * player who earned it; runs only for players who actually have an active quest of the matching type.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class QuestProgressEvents {

    /**
     * Recently credited block interactions, keyed by player, position and tick. See
     * {@link #creditedInteraction} for why this is swept inline rather than on a tick event.
     */
    private static final Map<String, Long> RECENT_INTERACTIONS = new HashMap<>();

    /** A ceiling on {@link #RECENT_INTERACTIONS}, so a misbehaving mod cannot grow it without bound. */
    private static final int INTERACT_CAP = 512;

    /**
     * One-tick deduplication for {@code legacyInteractDelivery} across {@code EntityInteractSpecific}
     * and {@code EntityInteract}, keyed by {@code (player, entityId, hand)} (XM-002).
     */
    private record LegacyDeliveryKey(UUID playerId, int entityId, InteractionHand hand) {
    }

    private static final Map<LegacyDeliveryKey, Long> RECENT_LEGACY_DELIVERIES = new HashMap<>();

    private QuestProgressEvents() {
    }

    @SubscribeEvent
    public static void onBoardLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
            dev.otectus.mcaquests.quest.escort.EscortMovement.releaseForPlayer(player, null);
            long day = dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(player.getServer()).currentBusinessDay();
            QuestCapabilities.get(player).ifPresent(data -> data.setLastSeenBusinessDay(day));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            QuestCapabilities.get(player).ifPresent(data -> {
                if (data.consumeReadOnlyWarning()) {
                    McaQuests.LOGGER.warn("[MCA: Quests] Player {} ({}) has read-only quarantined quest data ({}); "
                                    + "mutations are disabled until the server runs a compatible version or the save is repaired.",
                            player.getGameProfile().getName(), player.getUUID(),
                            data.incompatibleRootReason().orElse("unknown"));
                }
            });
            // Before the log is synced, so a quest whose giver died while this player was offline is
            // already gone from it rather than appearing for a moment and then vanishing.
            dev.otectus.mcaquests.narrative.economy.SpotDeliveryBridge.recoverOnLogin(player);
            dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.deliverPendingPersonalConsequences(player);
            reconcileDeadGivers(player);
            dev.otectus.mcaquests.quest.TargetDeathReconciler.reconcileOnLogin(player);
            dev.otectus.mcaquests.quest.guide.GuideProgressEvaluator.evaluateRetroactive(player);
            dev.otectus.mcaquests.compat.runic.RunicRacesCompat.syncPlayerHeritage(player);
            QuestManager.reconcileLegacyBoardIssuersOnLogin(player);
            QuestManager.reconcilePlayerProfessionsOnLogin(player);
            SituationManager.reconcileFailedCopies(player);
            if (player.getServer() != null) {
                QuestCapabilities.get(player).ifPresent(data -> {
                    for (SituationInstance instance : SituationManager.openInstances(player.getServer())) {
                        if (!instance.participants().contains(player.getUUID())) {
                            continue;
                        }
                        SituationManager.refreshParticipantRequirements(player, instance.instanceId(), data.active());
                        for (ActiveQuest active : data.active()) {
                            if (active.situationInstance().map(instance.instanceId()::equals).orElse(false)) {
                                active.addSituationSuspendedTicks(instance.missingSuspendedTicks(
                                        active.situationSuspendedTicks(), player.level().getGameTime()));
                            }
                        }
                    }
                });
            }
            QuestManager.syncLog(player);
            dev.otectus.mcaquests.narrative.WorldAffairsSync.sendTo(player);
            if (player.getServer() != null) {
                var retSummary = dev.otectus.mcaquests.narrative.history.ReturnSummaryService
                        .evaluateOnLogin(player.getServer(), player);
                if (!retSummary.items().isEmpty()) {
                    var lines = retSummary.items().stream()
                            .map(dev.otectus.mcaquests.narrative.history.ReturnSummaryService.ReturnSummaryItem::line)
                            .toList();
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                            new dev.otectus.mcaquests.network.S2CReturnSummaryPacket(
                                    retSummary.absenceDays(), retSummary.currentBusinessDay(), lines));
                }
            }
            dev.otectus.mcaquests.quest.JournalService.markDirty(player.getUUID());
            // Task M5.1: FTB editor known-ids sync (no-op unless FTB Quests is loaded + syncFtbqEditorIds).
            FtbqEditorIdsSync.maybeSend(player);
        }
    }

    /**
     * Applies {@link #onGiverDeath}'s rule to the deaths this player was offline for.
     *
     * <p>Only givers {@link DeadGiversData} recorded as <em>dead</em> count. A giver who is merely
     * unloaded — the usual state of a village nobody is standing in — is left exactly alone, because
     * "not in memory" and "no longer exists" are the same empty from {@code ServerLevel#getEntity} and
     * failing on it would take quests away for a chunk boundary.
     */
    private static void reconcileDeadGivers(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        DeadGiversData dead = DeadGiversData.get(server);
        if (dead.isEmpty()) {
            return;
        }
        boolean globalFail = McaQuestsConfig.COMMON.failQuestIfGiverDies.get();
        QuestCapabilities.get(player).ifPresent(data -> {
            List<ActiveQuest> failed = new ArrayList<>();
            for (ActiveQuest active : data.active()) {
                boolean aliveInWorld = isLivingEntityLoaded(server, active.villagerUuid());
                if (!shouldFailOnLoginReconcile(dead, aliveInWorld, active.villagerUuid(),
                        active.instanceIfPresent().orElse(null), active.startGameTime())) {
                    continue;
                }
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    if (def.turnIn().mode().failsOnGiverDeath(def.failure(), globalFail)) {
                        failed.add(active);
                    }
                });
            }
            for (ActiveQuest active : failed) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                        QuestManager.failQuest(player, active, active.resolve(base),
                                QuestFailedEvent.Reason.GIVER_DIED, null, data));
            }
            if (!failed.isEmpty()) {
                player.sendSystemMessage(Component.translatable("mcaquests.message.giver_died"));
            }
        });
    }

    /**
     * Decides whether a quest whose giver appears in {@link DeadGiversData} should fail on login
     * (MQ-004): if the giver is currently alive in any loaded level, their stale death entry is
     * cleared (revival via Staff of Life / MCACorpses / Tombstone); otherwise only a confirmed death
     * at or after {@code acceptedTick} fails the quest.
     */
    static boolean shouldFailOnLoginReconcile(DeadGiversData dead, boolean aliveInWorld,
                                              @Nullable UUID villagerUuid,
                                              @Nullable UUID questInstance,
                                              long acceptedTick) {
        if (villagerUuid == null) {
            return false;
        }
        if (aliveInWorld) {
            dead.clearDeath(villagerUuid);
            return false;
        }
        return dead.confirmedDeathTick(villagerUuid, questInstance, acceptedTick).isPresent();
    }

    private static boolean isLivingEntityLoaded(MinecraftServer server, @Nullable UUID uuid) {
        if (uuid == null) {
            return false;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity loaded = level.getEntity(uuid);
            if (loaded instanceof LivingEntity living && living.isAlive()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The player a kill belongs to, whether they struck the blow or merely arranged it.
     *
     * <p>Only {@code getSource().getEntity()} used to count, which is melee and player-fired projectiles
     * and nothing else: a wolf's kill, a TNT kill, a lava or fall-damage kill after the player landed the
     * first hit all read as nobody's, while the quest text says "kill". So this falls back to the
     * tamed animal's owner, and then to the vanilla notion of credit
     * ({@link LivingEntity#getKillCredit()} — the last player to hurt them, within the same window the
     * death message uses).
     *
     * <p>A player who dies is never credited with their own death, and credit never crosses levels — the
     * objectives all reason about one {@link ServerLevel}.
     */
    static Optional<ServerPlayer> creditedPlayer(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        ServerPlayer credited = null;
        if (event.getSource().getEntity() instanceof ServerPlayer direct) {
            credited = direct;
        } else if (event.getSource().getEntity() instanceof OwnableEntity pet
                && pet.getOwner() instanceof ServerPlayer owner) {
            credited = owner;
        } else if (dead.getKillCredit() instanceof ServerPlayer lastHurtBy) {
            credited = lastHurtBy;
        }
        if (credited == null || credited == dead || credited.level() != dead.level()) {
            return Optional.empty();
        }
        return Optional.of(credited);
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onEntityKilled(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()) {
            return;
        }
        // Credit the responsible player: the one who struck, whose pet struck, or whose hit vanilla
        // still remembers when something else finished the job.
        Optional<ServerPlayer> credited = creditedPlayer(event);
        if (credited.isPresent()) {
            ServerPlayer player = credited.get();
            LivingEntity dead = event.getEntity();
            ServerLevel level = (ServerLevel) player.level();
            forActiveObjectives(player, KillEntityObjective.class,
                    (objective, active, progress) -> {
                        if (objective.creditKill(progress, dead) && active.graphState() != null) {
                            QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                                    QuestCapabilities.get(player).ifPresent(data ->
                                            dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.evaluateState(
                                                    player, data, active, active.resolve(base))));
                        }
                    });
            forActiveObjectives(player, DefendVillagerObjective.class,
                    (objective, active, progress) -> {
                        int before = progress.count();
                        objective.onKill(player, active, progress, dead, level);
                        if (progress.count() > before && active.graphState() != null) {
                            QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                                    QuestCapabilities.get(player).ifPresent(data ->
                                            dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.evaluateState(
                                                    player, data, active, active.resolve(base))));
                        }
                    });
            QuestWorkFeedback feedback = new QuestWorkFeedback(true);
            boolean[] counted = {false};
            forActiveObjectives(player, DefendLocationObjective.class, null, (objective, active, index, progress) -> {
                WorkOutcome outcome = objective.credit(player, active, progress, dead);
                if (outcome.credited()) {
                    counted[0] = true;
                    if (active.graphState() != null) {
                        QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                                QuestCapabilities.get(player).ifPresent(data ->
                                        dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.evaluateState(
                                                player, data, active, active.resolve(base))));
                    }
                } else {
                    feedback.offer(player, active, index, objective, outcome);
                }
            }, null);
            feedback.send(player, counted[0]);
        }
    }

    /**
     * Credits {@code use_item} objectives that count a right-click, whether or not anything came of it.
     *
     * <p>This is the half that fires for an item with no use duration — a Dragon Seeker, a map, a
     * thrown trinket — where "used it" is the click and there is nothing further to wait for. The
     * event is never cancelled and never consumed: an objective observes the interaction, it does not
     * take part in it.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack used = event.getItemStack();
        forActiveObjectives(player, UseItemObjective.class,
                (objective, progress) -> {
                    if (!objective.requireSuccess() && objective.matches(used)) {
                        progress.add(1);
                    }
                });
    }

    /**
     * Credits {@code use_item} objectives that asked for the use to be <em>finished</em>.
     *
     * <p>{@code require_success = true} only ever fires for an item that has a use duration — food,
     * a potion, a drawn bow, a spyglass — because that is the only kind of use vanilla reports a
     * completion for. An objective naming an instant-use item with this set would never advance, so
     * a seeker-style item uses {@code false}.
     */
    @SubscribeEvent
    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        creditCompletedUse(player, event.getItem());
    }

    /**
     * Credits {@code use_item} objectives naming a bow or a crossbow when the shot actually goes off.
     *
     * <p>Neither weapon's use is ever <em>finished</em> in the sense {@code Finish} means. A drawn bow
     * ends its use with {@link LivingEntityUseItemEvent.Stop} when it is let go, and a crossbow
     * declares {@code useOnRelease}, so its use never completes either — loading ends on {@code Stop}
     * and firing happens later, outside any use. A pack asking for {@code require_success} on either
     * could never advance through {@link #onUseItemFinish}. Both do post an arrow-loose, vanilla for
     * the bow and the loader's patch in {@code CrossbowItem#performShooting} for the crossbow, so this
     * is the one hook that sees both shots and {@link UseItemObjective#loosedArrow} decides which
     * releases count: a dry release or a flick of the button credits nothing.
     *
     * <p>{@link EventPriority#LOWEST} with {@code receiveCanceled = false}: the event is cancelable and
     * a cancelled release never lets an arrow go, so whatever mod vetoed it has already had its say.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!UseItemObjective.loosedArrow(event.getBow(), event.hasAmmo(), event.getCharge())) {
            return;
        }
        creditCompletedUse(player, event.getBow());
    }

    /**
     * The one place a completed use is credited, so a bow release and an eaten apple latch and dedupe
     * through exactly the same path.
     */
    private static void creditCompletedUse(ServerPlayer player, ItemStack used) {
        forActiveObjectives(player, UseItemObjective.class,
                (objective, progress) -> {
                    if (objective.requireSuccess() && objective.matches(used)) {
                        progress.add(1);
                    }
                });
    }

    /**
     * Credits {@code interact_block} objectives from a server-side block use.
     *
     * <p>Three deliberate choices, each of them about staying out of the way of whatever mod owns the
     * block:
     *
     * <ul>
     *   <li>{@link EventPriority#LOWEST} with {@code receiveCanceled = false}, so every mod that
     *       wanted to veto the interaction has already had its say and a vetoed click credits
     *       nothing.</li>
     *   <li>{@code getUseBlock() == TriState.FALSE} is skipped for the same reason — the block will
     *       not be used, so the player did not use it. {@code DEFAULT} is vanilla's own decision and
     *       counts.</li>
     *   <li>The event is only ever read. Nothing here cancels it or sets a result, so a bounty board
     *       still opens its own screen and the objective simply notices.</li>
     * </ul>
     *
     * <p>Vanilla fires this once per hand, so a single click on a block arrives twice on the same
     * tick. {@link #creditedInteraction} collapses that to one credit.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getUseBlock() == TriState.FALSE) {
            return;
        }
        ServerLevel level = (ServerLevel) event.getLevel();
        BlockPos pos = event.getPos();
        if (!creditedInteraction(player.getUUID(), pos, level.getGameTime())) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        forActiveObjectives(player, dev.otectus.mcaquests.narrative.fieldwork.FieldworkStudyObjective.class,
                (objective, active, progress) -> objective.studyAt(player, active, progress, pos, state));
        forActiveObjectives(player, InteractBlockObjective.class,
                (objective, progress) -> {
                    if (objective.matches(state)) {
                        progress.add(1);
                    }
                });
    }

    /**
     * True the first time a (player, position, tick) triple is seen, false for the off-hand repeat.
     *
     * <p>The map is bounded and swept by age rather than by a tick handler, because it only ever holds
     * the interactions of the current tick plus at most one tick of stragglers — a scheduled sweep
     * would be a second moving part for state whose whole lifetime is two ticks. {@link #INTERACT_CAP}
     * is a floor under pathological input (a mod firing the event in a loop), not an expected size.
     */
    private static synchronized boolean creditedInteraction(UUID playerId, BlockPos pos, long gameTime) {
        RECENT_INTERACTIONS.values().removeIf(tick -> gameTime - tick > 1);
        if (RECENT_INTERACTIONS.size() > INTERACT_CAP) {
            RECENT_INTERACTIONS.clear();
        }
        return RECENT_INTERACTIONS.put(playerId.toString() + '@' + pos.asLong() + '@' + gameTime,
                gameTime) == null;
    }

    /**
     * Unified death handler for bound {@code protect_entity} and engaged staged {@code escort_entity}
     * targets through {@link dev.otectus.mcaquests.quest.TargetDeathReconciler} (MED-05, MED-06).
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onProtectedDeath(LivingDeathEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide() || !McaCompat.isMcaVillager(dead)) {
            return;
        }
        dev.otectus.mcaquests.quest.escort.EscortMovement.releaseEntity(dead);
        MinecraftServer server = dead.getServer();
        if (server == null) {
            return;
        }
        ServerLevel level = (ServerLevel) dead.level();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestCapabilities.get(player).ifPresent(data ->
                    dev.otectus.mcaquests.quest.TargetDeathReconciler.onOnlineVillagerDeath(player, data, dead, level));
        }
    }

    /**
     * Works out the one thing the player is being sent to, and outlines the villager it is about.
     *
     * <p>Both halves come from one walk of one quest — the tracked one — so the beam and the outline
     * can never end up on different quests. See {@code GuidanceService} for how that quest and that
     * objective are chosen.
     *
     * <p>This used to outline a villager for <b>every</b> incomplete villager-targeted objective of
     * <b>every</b> active quest, and, for a quest that named no villager at all, to fall back to
     * outlining the giver for the quest's entire lifetime. A player holding five errands therefore had
     * five permanently glowing villagers, four of which were glowing only because they had once handed
     * out a quest. Highlighting meant "I have spoken to this person", which is not worth a colour.
     *
     * <p>Now a villager glows when reaching them is the thing the player is actually doing: the
     * escortee they are walking, the recipient of the delivery they are carrying, the person to heal
     * or cure or find — and the giver, once the quest is finished and handing it back is the last step.
     * {@code highlightAllActiveQuests} restores the old behaviour for anyone who preferred it.
     *
     * <p>By default the outline is drawn <b>on the quest owner's client only</b> — see
     * {@link HighlightService}. The older server-side vanilla Glowing effect is still available behind
     * {@code highlightUsesGlowingEffect} for packs whose shaders or minimaps key off the real effect; it
     * is visible to everyone on the server, which is why it is no longer the default.
     */
    private static void highlightTargets(ServerPlayer player, ServerLevel level) {
        Optional<PlayerQuestData> capability = QuestCapabilities.get(player);
        if (capability.isEmpty()) {
            GuidanceService.clear(player);
            HighlightService.clear(player);
            return;
        }
        PlayerQuestData data = capability.get();
        Optional<LivingEntity> focused = GuidanceService.update(player, level, data);
        // Guidance off is off (1.9.0): no outline either, including the every-quest one below.
        if (!McaQuestsConfig.COMMON.highlightQuestTargets.get()
                || data.selection().mode() == dev.otectus.mcaquests.quest.guidance.GuidanceMode.OFF) {
            HighlightService.clear(player);
            return;
        }
        List<LivingEntity> targets = McaQuestsConfig.COMMON.highlightAllActiveQuests.get()
                ? everyActiveTarget(player, level, data)
                : focused.map(List::of).orElseGet(List::of);
        if (McaQuestsConfig.COMMON.highlightUsesGlowingEffect.get()) {
            targets.forEach(QuestProgressEvents::glow);
            HighlightService.clear(player); // don't double-outline when the effect already does it
            return;
        }
        int[] ids = new int[targets.size()];
        for (int i = 0; i < targets.size(); i++) {
            ids[i] = targets.get(i).getId();
        }
        HighlightService.send(player, ids);
    }

    /**
     * Every villager any active quest names, which is what the mod did before 1.5.0.
     *
     * <p>Kept behind {@code highlightAllActiveQuests} rather than deleted: a player who runs one quest
     * at a time never saw the problem this replaced, and for them the old behaviour is simply "my quest
     * target glows". The giver fallback is deliberately <em>not</em> reproduced — outlining somebody
     * because they once gave you a quest was the part that carried no information.
     */
    private static List<LivingEntity> everyActiveTarget(ServerPlayer player, ServerLevel level,
                                                        PlayerQuestData data) {
        List<LivingEntity> targets = new ArrayList<>();
        for (ActiveQuest active : data.active()) {
            QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                QuestDefinition def = active.resolve(base);
                // The same limits the focused outline keeps (1.9.0): a paused quest advertises no work,
                // and a person whose place the pack withheld or blurred is not outlined.
                if (QuestManager.executionGate(player, def, active).isPresent()) {
                    return;
                }
                dev.otectus.mcaquests.quest.guidance.GuidanceMeta meta = def.guidanceMeta();
                List<QuestObjective> objectives = def.objectives();
                for (int i = 0; i < objectives.size(); i++) {
                    if (objectives.get(i) instanceof VillagerTargeted targeted
                            && dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.effectiveReveal(meta, i)
                            == dev.otectus.mcaquests.quest.guidance.GuidanceMeta.Reveal.STANDARD) {
                        targeted.highlightTarget(player, active, active.progress(i), level)
                                .ifPresent(targets::add);
                    }
                }
            });
        }
        return targets;
    }

    /** Applies a brief, particle-free Glowing so the target shows through walls; refreshed by the poll. */
    private static void glow(LivingEntity entity) {
        entity.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, false, false));
    }

    /**
     * Drops the player's tracked highlight set so the next poll resends from scratch. Needed on logout
     * (otherwise the map grows one entry per player forever) and on a dimension change, because entity
     * network ids are per-dimension and get reused — a remembered id from the overworld could otherwise
     * suppress a legitimate send in the Nether.
     */
    @SubscribeEvent
    public static void onLoggedOutClearHighlights(PlayerEvent.PlayerLoggedOutEvent event) {
        QuestManager.forgetLogDigest(event.getEntity().getUUID());
        HighlightService.forget(event.getEntity().getUUID());
        GuidanceService.forgetSession(event.getEntity().getUUID());
        dev.otectus.mcaquests.narrative.WorldAffairsSync.clearPlayer(event.getEntity().getUUID());
        // The per-player throttle stamps and wake flags must be cleared on logout so a long-running
        // server never retains dead UUIDs or leaks wakes into a later session.
        lastTownsteadPoll.remove(event.getEntity().getUUID());
        lastBankedRetryDay.remove(event.getEntity().getUUID());
        WOKEN.remove(event.getEntity().getUUID());
        forgetLegacyDeliveryPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimensionClearHighlights(PlayerEvent.PlayerChangedDimensionEvent event) {
        QuestManager.forgetLogDigest(event.getEntity().getUUID());
        HighlightService.forget(event.getEntity().getUUID());
        GuidanceService.forget(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) {
            // Forgetting alone only stops the next send being suppressed; something still has to make
            // one happen, and a player who has just walked through a portal should not spend a second
            // in the Nether with the overworld's waypoints on their map.
            GuidanceService.markDirty(player);
            dev.otectus.mcaquests.quest.JournalService.markDirty(player.getUUID());
            dev.otectus.mcaquests.narrative.WorldAffairsSync.markDirty(player);
        }
    }

    /**
     * Resends guidance after a death.
     *
     * <p>Both halves are needed. The respawned player's destinations are usually identical to the ones
     * they had when they died, so the equality suppression would drop the first snapshot after the
     * respawn — and the client cleared everything it had when the level was replaced. Forgetting makes
     * the send possible; marking makes it happen this tick rather than at the next poll.
     */
    @SubscribeEvent
    public static void onRespawnResendGuidance(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            QuestManager.forgetLogDigest(player.getUUID());
            GuidanceService.forget(player.getUUID());
            GuidanceService.markDirty(player);
            dev.otectus.mcaquests.quest.JournalService.markDirty(player.getUUID());
            dev.otectus.mcaquests.narrative.WorldAffairsSync.markDirty(player);
        }
    }

    /**
     * Recomputes guidance for the players a mutation marked, once, at the end of the tick.
     *
     * <p>The counterpart of {@code QuestManager.syncLog} marking them: a turn-in that completes a chain
     * and starts its next quest marks the same player several times in one tick and is answered here
     * once. Everything else about a guidance recompute — the search budget, the equality suppression —
     * is unchanged, because this runs exactly the pass the once-a-second poll runs.
     */
    @SubscribeEvent
    public static void onServerTickFlushGuidance(ServerTickEvent.Post event) {
        dev.otectus.mcaquests.quest.escort.EscortMovement.expire(event.getServer());
        // The journal's counterpart: standing, titles and the archive, pushed once per marked player.
        dev.otectus.mcaquests.quest.JournalService.flushDirty(event.getServer());
        // Coalesced world-affairs snapshot flush: at most one full snapshot per dirty player per tick (MED-07, HV-03).
        dev.otectus.mcaquests.narrative.WorldAffairsSync.flushDirty(event.getServer());
        // Bound a synchronized wave of logins, reloads or 1 Hz polls. Finish one player's snapshot
        // atomically, then yield after four milliseconds. New marks wait behind older work.
        int pending = GuidanceService.pendingUpdates();
        if (pending == 0) return;
        long telemetryStart = dev.otectus.mcaquests.debug.PerfTelemetry.startTimer();
        long started = System.nanoTime();
        for (int i = 0; i < pending; i++) {
            if (i > 0 && System.nanoTime() - started >= 4_000_000L) break;
            UUID id = GuidanceService.nextUpdate();
            if (id == null) break;
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            // A player who logged out between the mutation and the flush has nothing to be told.
            if (player != null && player.level() instanceof ServerLevel level) {
                highlightTargets(player, level);
            }
        }
        dev.otectus.mcaquests.debug.PerfTelemetry.recordGuidanceFlush(telemetryStart);
    }

    /**
     * Polls MCA Capitals for court changes worth a situation (1.6.0).
     *
     * <p>Throttled by {@code compat.capitals.pollIntervalTicks} rather than run every tick: a court
     * changes hands a handful of times a world, and the poll walks every capital. {@code Post} so the
     * reading is of a tick that has finished — Capitals settles a succession during the tick that
     * killed the sovereign, and asking at the start of one would see the throne mid-handover.
     */
    @SubscribeEvent
    public static void onServerTickPollCapitals(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int interval = McaQuestsConfig.COMMON.capitalsPollIntervalTicks.get();
        if (server == null || interval <= 0 || server.getTickCount() % interval != 0) {
            return;
        }
        CapitalsSituationDetector.poll(server);
    }

    @SubscribeEvent
    public static void onServerStoppedCleanupEscorts(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        dev.otectus.mcaquests.quest.escort.EscortMovement.clearAll();
        dev.otectus.mcaquests.narrative.WorldAffairsSync.clearSessionState();
        resetSchedulingState();
    }

    static void resetSchedulingState() {
        cadenceServer = null;
        lastSituationScan = Long.MIN_VALUE;
        lastProjectPoll = Long.MIN_VALUE;
        lastTownsteadPoll.clear();
        lastBankedRetryDay.clear();
        WOKEN.clear();
        clearLegacyDeliveryDedup();
        SituationDetectors.resetScanCursors();
    }

    @SubscribeEvent
    public static void onLevelUnloadCleanupEscorts(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            dev.otectus.mcaquests.quest.escort.EscortMovement.clearForLevel(event.getLevel());
        }
    }

    /** Opens a {@code villager_death} situation when an MCA villager with a home village dies (0.8.0). */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onVillagerDeathSituation(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()
                || !McaCompat.isMcaVillager(event.getEntity())) {
            return;
        }
        MinecraftServer server = event.getEntity().getServer();
        if (server == null) {
            return;
        }
        SituationDetectors.onVillagerDeath(server, (ServerLevel) event.getEntity().level(), event.getEntity());
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        // A canceled interaction never happened, so it never counts (QuestEventHandlers.onEntityInteract).
        if (event.isCanceled()) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer player
                && !(player instanceof net.neoforged.neoforge.common.util.FakePlayer)
                && event.getLevel() instanceof ServerLevel level) {
            creditBreakBlock(player, level, event.getPos(), event.getState());
        }
    }

    /** Credits active {@code break_block} objectives, enforcing self-placed exclusions when {@code pos != null}. */
    public static void creditBreakBlock(ServerPlayer player, ServerLevel level,
                                        @javax.annotation.Nullable BlockPos pos, BlockState state) {
        ResourceLocation dimension = level.dimension().location();
        forActiveObjectives(player, BreakBlockObjective.class,
                (objective, progress) -> {
                    // A block the player placed during the objective is not progress (1.7.0) — in
                    // the world it was placed in (1.8.1).
                    if (objective.matches(state)
                            && (pos == null || !BreakBlockObjective.consumePlaced(progress, dimension, pos))) {
                        progress.add(1);
                    }
                });
        if (pos != null) {
            forActiveObjectives(player, BuildNearLocationObjective.class,
                    (objective, progress) -> BuildNearLocationObjective.forgetPending(progress, dimension, pos));
            forActiveObjectives(player, InstallAtSiteObjective.class,
                    (objective, progress) -> BuildNearLocationObjective.forgetPending(progress, dimension, pos));
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        PlayerQuestData playerData = QuestCapabilities.get(player).orElse(null);
        // Per-tick: keep led escortees moving smoothly ONLY when this player actually holds an escort
        // objective, avoiding a 20 Hz walk over all quests and profession checks every tick.
        if (playerData != null && playerData.hasActiveEscortObjective()) {
            forActiveObjectives(player, EscortEntityObjective.class, null,
                    (objective, active, index, progress) -> objective.drive(player, active, progress, level),
                    null, false);
        }
        if (player.tickCount % 20 != 0) {
            if (playerData != null && ReachLocationObjective.crossedBoundary(player)) {
                forActiveObjectives(player, ReachLocationObjective.class, null,
                        (objective, active, index, progress) -> {
                            if (objective.location().residentSite()) objective.poll(player, active, progress, level);
                        }, null, false);
            }
            return;
        }
        dev.otectus.mcaquests.quest.reward.ItemRewardDelivery.flush(player);
        if (playerData != null && playerData.hasPollingObjectives()) {
            boolean townsteadDue = townsteadPollDue(player, level);
            pollActiveObjectivesSinglePass(player, playerData, level, townsteadDue);
        }
        if (playerData != null && playerData.history().isOversized()) {
            playerData.history().maybeExpireAt(level.getGameTime(), 1200L);
        }
        accrueSuspendedTime(player);
        QuestManager.reconcileLoadedGiverProfessions(player);
        checkFailureTriggers(player);
        autoCompleteSelfQuests(player);
        maybeScanSituations(player);
        maybePollProjects(player);
        maybeRetryBankedRewards(player, level);
        QuestManager.checkReadyTransitions(player);
        // Mark guidance once after failures, completions and project polls settle so the end-of-tick
        // flush runs a single guidance/highlight pass per tick instead of duplicating work mid-tick.
        GuidanceService.markDirty(player);
        // Refresh the client quest log + HUD (~once per second) only when relevant state actually changed.
        if (playerData != null && !playerData.active().isEmpty()) {
            QuestManager.syncLogIfDirty(player);
        }
    }

    /**
     * Single-pass 1 Hz polling sweep across all poll-driven active objectives so we resolve definitions,
     * templates, Capitals/drift gates once per active quest instead of eight times.
     */
    private static void pollActiveObjectivesSinglePass(ServerPlayer player, PlayerQuestData data,
                                                       ServerLevel level, boolean townsteadDue) {
        List<dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.TerminalIntent> graphTerminals = new ArrayList<>();
        for (ActiveQuest active : new ArrayList<>(data.active())) {
            QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                QuestDefinition def = active.resolve(base);
                if (CapitalsQuestRequirements.unavailableReason(def).isPresent()
                        || dev.otectus.mcaquests.quest.QuestDrift.drifted(active, def)) {
                    return;
                }
                List<QuestObjective> objectives = def.objectives();
                Set<Integer> activeIndices = dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                        .activeObjectiveIndices(def, active);
                for (int i = 0; i < objectives.size(); i++) {
                    if (!activeIndices.contains(i)
                            || dev.otectus.mcaquests.quest.JourneyActivation.waiting(def, active, i)) {
                        continue;
                    }
                    QuestObjective objective = objectives.get(i);
                    ObjectiveProgress progress = active.progress(i);
                    // Refresh even unavailable assignments so revocation retires the old marker.
                    if (objective instanceof ReachLocationObjective reach) {
                        reach.poll(player, active, progress, level);
                        continue;
                    }
                    if (objective.unavailableReason(player, active, progress, level).isPresent()) {
                        progress.pauseHold();
                        continue;
                    }
                    if (objective instanceof VisitBiomeObjective vb) {
                        if (progress.count() == 0 && vb.matches(player)) {
                            progress.setCount(1);
                        }
                    } else if (objective instanceof VisitDimensionObjective vd) {
                        if (progress.count() == 0 && vd.matches(player)) {
                            progress.setCount(1);
                        }
                    } else if (objective instanceof EscortEntityObjective escort) {
                        escort.poll(player, active, progress, level);
                    } else if (objective instanceof ProtectEntityObjective protect) {
                        protect.poll(player, active, progress, level);
                    } else if (objective instanceof CureVillagerObjective cure) {
                        cure.poll(player, active, progress, level);
                    } else if (objective instanceof EnterStructureObjective structure) {
                        structure.poll(player, progress, level);
                    } else if (objective instanceof BuildNearLocationObjective build) {
                        if (progress.count() < build.count() && BuildNearLocationObjective.hasPending(progress)) {
                            build.reconcilePending(player, active, progress);
                        }
                    } else if (objective instanceof InstallAtSiteObjective install) {
                        if (progress.count() < install.count() && BuildNearLocationObjective.hasPending(progress)) {
                            install.reconcilePending(player, active, progress);
                        }
                    } else if (objective instanceof PollingObjective polling) {
                        if (objective instanceof TownsteadObjective && !townsteadDue) {
                            continue;
                        }
                        polling.poll(player, active, progress);
                    }
                }
                if (active.graphState() != null
                        || def.narrativeMeta().flatMap(dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta::graph).isPresent()) {
                    dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.evaluateState(player, data, active, def);
                    dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.collectTerminalIntent(
                            active, def, graphTerminals);
                }
            });
        }
        if (!graphTerminals.isEmpty()) {
            dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.dispatchTerminalIntents(
                    player, data, graphTerminals);
        }
    }

    /** Server instance owning the cadence clocks; switching worlds resets both sentinels cleanly. */
    @javax.annotation.Nullable
    private static Object cadenceServer;
    /** Game time of the last server-wide situation scan, so the per-player tick runs it only once per interval. */
    private static long lastSituationScan = Long.MIN_VALUE;
    /** Sibling of {@link #lastSituationScan} for the project sweep; initialized to the same sentinel. */
    private static long lastProjectPoll = Long.MIN_VALUE;

    /**
     * Runs the periodic situation detector sweep at most once per {@code situationDetectionIntervalTicks},
     * server-wide. Driven from the per-player tick (which already throttles to ~1/sec); the game-time guard
     * collapses the many per-player calls in a tick down to a single scan.
     */
    private static void maybeScanSituations(ServerPlayer player) {
        if (!McaQuestsConfig.COMMON.enableSituations.get()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (!tryAcquireSituationScan(server, now, McaQuestsConfig.COMMON.situationDetectionIntervalTicks.get())) {
            return;
        }
        SituationDetectors.scan(server);
        SituationManager.tick(server);
    }

    static boolean tryAcquireSituationScan(Object serverScope, long now, long interval) {
        ensureCadenceScope(serverScope);
        if (!due(now, lastSituationScan, interval)) {
            return false;
        }
        lastSituationScan = now;
        return true;
    }

    static boolean tryAcquireProjectPoll(Object serverScope, long now, long interval) {
        ensureCadenceScope(serverScope);
        if (!due(now, lastProjectPoll, interval)) {
            return false;
        }
        lastProjectPoll = now;
        return true;
    }

    private static void ensureCadenceScope(Object serverScope) {
        if (cadenceServer != serverScope) {
            cadenceServer = serverScope;
            lastSituationScan = Long.MIN_VALUE;
            lastProjectPoll = Long.MIN_VALUE;
        }
    }

    /** Game time each player's Townstead objectives were last read, so the interval is honoured per player. */
    private static final Map<UUID, Long> lastTownsteadPoll = new HashMap<>();

    /**
     * Whether this player's Townstead-backed objectives are due to re-read villager state.
     *
     * <p>Per player rather than server-wide, because these objectives read the state of the villager
     * <em>that player's</em> quest is about; a shared clock would let one player's tick consume another's
     * turn and leave a quest sitting still.
     */
    private static boolean townsteadPollDue(ServerPlayer player, ServerLevel level) {
        return townsteadPollDue(player.getUUID(), level.getGameTime(),
                McaQuestsConfig.COMMON.townsteadPollIntervalTicks.get());
    }

    static boolean townsteadPollDue(UUID playerId, long now, long interval) {
        Long last = lastTownsteadPoll.get(playerId);
        if (last == null || due(now, last, interval)) {
            WOKEN.remove(playerId); // normal pass satisfied any pending wake
            lastTownsteadPoll.put(playerId, now);
            return true;
        }
        if (WOKEN.contains(playerId) && due(now, last, WAKE_FLOOR_TICKS)) {
            WOKEN.remove(playerId); // consume wake only when it actually runs
            lastTownsteadPoll.put(playerId, now);
            return true;
        }
        return false;
    }

    /** Players whose Townstead objectives asked to be looked at sooner than their interval (1.8.2). */
    private static final java.util.Set<UUID> WOKEN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** The closest two woken polls of one player may be, however often Townstead reports a meal. */
    private static final long WAKE_FLOOR_TICKS = 5L;

    /**
     * Asks for this player's Townstead objectives to be polled at the next tick rather than the next interval
     * (1.8.2): a villager one of them watches has just eaten or drunk. Bounded by {@link #WAKE_FLOOR_TICKS}, so
     * a village of hungry residents cannot turn the throttle off.
     */
    public static void wakeTownsteadPoll(ServerPlayer player) {
        wakeTownsteadPoll(player.getUUID());
    }

    static void wakeTownsteadPoll(UUID playerId) {
        WOKEN.add(playerId);
    }

    static boolean hasPendingTownsteadWake(UUID playerId) {
        return WOKEN.contains(playerId);
    }

    static void forgetTownsteadPlayerState(UUID playerId) {
        lastTownsteadPoll.remove(playerId);
        lastBankedRetryDay.remove(playerId);
        WOKEN.remove(playerId);
    }

    /**
     * Whether a server-wide pass is due, handling the {@link Long#MIN_VALUE} uninitialized sentinel
     * without signed overflow and tolerating world time that has gone <em>backwards</em>.
     */
    static boolean due(long now, long last, long interval) {
        long safeInterval = Math.max(1L, interval);
        return last == Long.MIN_VALUE || now < last || now - last >= safeInterval;
    }

    /**
     * Advances project objectives that watch the world rather than waiting to be told about it.
     *
     * <p>Hung off the player tick because that is the only server tick this mod subscribes to, and
     * adding a second subscriber for one bounded sweep would be worse. The pass itself is server-wide
     * and player-independent -- it runs once per interval no matter how many players are online -- so
     * hosting it here is a scheduling detail, not a scoping one.
     */
    private static void maybePollProjects(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (!tryAcquireProjectPoll(server, now, McaQuestsConfig.COMMON.townsteadProjectPollIntervalTicks.get())) {
            return;
        }
        ProjectManager.pollProjects(server);
    }

    /** In-game day (per player) the banked-reward retry last ran, so it fires at most once per day (task M3.1). */
    private static final Map<UUID, Long> lastBankedRetryDay = new HashMap<>();

    /**
     * Retries any banked FTB-claim rewards (village_reputation / hearts / grant_title with no resolvable
     * target at claim time — spec 1.0.0 §16, task M3.1) at most once per in-game day while the player is
     * online, piggybacking this existing ~once/sec-throttled tick rather than adding new tick machinery
     * (user decision). Login already retries via {@code ProjectLifecycleEvents.onPlayerLogin} →
     * {@code ProjectManager.deliverPending}; this covers the case of a long, uninterrupted session where
     * a village/spouse only becomes reachable well after login.
     */
    private static void maybeRetryBankedRewards(ServerPlayer player, ServerLevel level) {
        long day = level.getDayTime() / 24000L;
        Long lastDay = lastBankedRetryDay.get(player.getUUID());
        if (lastDay != null && lastDay == day) {
            return;
        }
        lastBankedRetryDay.put(player.getUUID(), day);
        ProjectManager.deliverPending(player);
    }

    /**
     * Fails active quests whose {@code failure} triggers have fired: a relative {@code deadline_ticks}
     * budget elapsed, a {@code deadline_time} time-of-day window passed, or required weather stopped.
     * Time deadlines are derived from the persisted {@code startGameTime}, so they survive logout /
     * restart. A quest whose objectives are already satisfied is left untouched — the player keeps a
     * grace window to turn it in. Each failure routes through {@link QuestManager#failQuest} so the
     * configured outcome (hearts / retry cooldown / dialogue) and the FAILED history record apply
     * uniformly with every other failure path.
     */
    /** One polling pass, in ticks: the cadence {@code onPlayerTick} throttles its ~1 Hz block to. */
    private static final long POLL_INTERVAL_TICKS = 20L;

    /**
     * Adds this pass's worth of ticks to every quest that is currently unplayable, so a deadline does not
     * run down while the mod one of its objectives reads is uninstalled (Townstead spec 10.1).
     *
     * <p>Called once per pass, before the failure check, and deliberately not from
     * {@link #forActiveObjectives} — that runs once per objective type, so accruing there would count the
     * same second several times over.
     */
    private static void accrueSuspendedTime(ServerPlayer player) {
        QuestCapabilities.get(player).ifPresent(data -> {
            MinecraftServer server = player.getServer();
            long now = player.level().getGameTime();
            dev.otectus.mcaquests.state.ContentOutageData ledger =
                    dev.otectus.mcaquests.state.ContentOutageData.current().orElse(null);
            // MCA: Crime (1.7.1): a jailed player's quests are as unplayable as one whose mod is missing,
            // so their clocks freeze for the sentence. Asked once per pass, not once per quest.
            boolean jailed = dev.otectus.mcaquests.compat.CrimeBridge.pausesQuests(player);
            for (ActiveQuest active : data.active()) {
                // Time the definition was missing, whether or not this player was online to notice it
                // (1.7.0). A situation's copies follow its shared clock instead, which the ledger feeds.
                boolean ledgerTracks = ledger != null && active.situationInstance().isEmpty()
                        && creditOutage(ledger, active, now);
                if (server != null && active.situationInstance().isPresent()) {
                    SituationSavedData situations = SituationSavedData.get(server);
                    SituationInstance instance = situations.getInstance(active.situationInstance().get())
                            .filter(SituationInstance::isOpen).orElse(null);
                    if (instance != null) {
                        SituationManager.refreshParticipantRequirements(player, instance.instanceId(), data.active());
                        // Align before any failure check, even when this player just returned after
                        // an outage. The shared clock covers offline participants and late joiners.
                        boolean sharedPause = SituationManager.pauseUnavailableSituation(situations, instance, now);
                        active.addSituationSuspendedTicks(instance.missingSuspendedTicks(
                                active.situationSuspendedTicks(), now));
                        if (sharedPause) {
                            continue; // the shared elapsed time replaces the normal +20 accrual
                        }
                    }
                }
                QuestDefinitions.resolve(active.questId()).ifPresentOrElse(base -> {
                    QuestDefinition def = active.resolve(base);
                    if (jailed
                            || KingdomQuestLifecycle.activeStatus(def, active, player,
                                    QuestManager.resolveGiverForLifecycle(player, active))
                            == KingdomQuestLifecycle.ActiveStatus.WAIT
                            || QuestManager.isSuspended(player, def, active)) {
                        active.addSuspendedTicks(POLL_INTERVAL_TICKS);
                    }
                }, () -> {
                    // A quest whose definition is quarantined, or whose compat pack is not mounted, is
                    // exactly as unplayable as one whose objective reports unavailable — so its clock
                    // must freeze too, or removing a mod for a week would expire every quest that
                    // needed it (1.5.4). The outage ledger credits that above when it is tracking the
                    // definition; this second-by-second accrual is the fallback for one it never saw.
                    if (!ledgerTracks && (QuestManager.compatSuspensionSubject(active.questId()).isPresent()
                            || dev.otectus.mcaquests.data.QuestRegistry.isSwitchedOff(active.questId()))) {
                        active.addSuspendedTicks(POLL_INTERVAL_TICKS);
                    }
                });
            }
        });
    }

    /**
     * Credits the time since this quest was last accounted during which its definition was missing, and
     * says whether the ledger is tracking it as missing now. A quest seen for the first time starts
     * accounting from now.
     */
    static boolean creditOutage(dev.otectus.mcaquests.state.ContentOutageData ledger, ActiveQuest active, long now) {
        String key = dev.otectus.mcaquests.state.ContentOutageData.questKey(active.questId());
        long from = active.outageAccountedUntil();
        if (from >= 0L && now > from) {
            active.addSuspendedTicks(ledger.overlap(key, from, now));
        }
        active.setOutageAccountedUntil(now);
        return ledger.covers(key);
    }

    private static void checkFailureTriggers(ServerPlayer player) {
        QuestCapabilities.get(player).ifPresent(data -> {
            long now = player.level().getGameTime();
            List<FailedTrigger> toFail = new ArrayList<>();
            for (ActiveQuest active : data.active()) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    KingdomQuestLifecycle.ActiveStatus lifecycle = KingdomQuestLifecycle.activeStatus(
                            def, active, player, QuestManager.resolveGiverForLifecycle(player, active));
                    if (lifecycle == KingdomQuestLifecycle.ActiveStatus.FAIL_KINGDOM
                            || lifecycle == KingdomQuestLifecycle.ActiveStatus.FAIL_CIVIC) {
                        boolean civic = lifecycle == KingdomQuestLifecycle.ActiveStatus.FAIL_CIVIC;
                        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                                KingdomQuestLifecycle.failureReason(def, civic)));
                        toFail.add(new FailedTrigger(active, def, civic
                                ? QuestFailedEvent.Reason.CIVIC_BUILDING_LOST
                                : QuestFailedEvent.Reason.KINGDOM_CHANGED));
                        return;
                    }
                    def.failure().ifPresent(failure -> {
                        if (QuestManager.isComplete(player, def, active)) {
                            return; // ready to turn in — never failed by a time/weather trigger
                        }
                        // Checked BEFORE the suspension guard, and it is the only trigger that is: a
                        // lost target is itself a suspension, so guarding first would make the opt-in
                        // unreachable and the quest would wait forever for someone who is never coming.
                        if (failure.failOnTargetLost()
                                && QuestManager.hasLostBoundTarget(player, def, active)) {
                            toFail.add(new FailedTrigger(active, def, QuestFailedEvent.Reason.TARGET_LOST));
                            return;
                        }
                        if (QuestManager.isSuspended(player, def, active)) {
                            return; // unplayable right now — its clock is frozen, so nothing can expire
                        }
                        QuestFailedEvent.Reason reason = firedReason(player, active, failure, now);
                        if (reason != null) {
                            toFail.add(new FailedTrigger(active, def, reason));
                        }
                    });
                });
            }
            for (FailedTrigger ft : toFail) {
                QuestManager.failQuest(player, ft.active(), ft.def(), ft.reason(), null, data);
            }
        });
    }

    /** The first failure trigger that has fired for {@code active}, or {@code null} if none has. */
    @Nullable
    private static QuestFailedEvent.Reason firedReason(ServerPlayer player, ActiveQuest active,
                                                       FailureSpec failure, long now) {
        ServerLevel level = (ServerLevel) player.level();
        OptionalLong deadline = failure.deadlineGameTime(active.startGameTime(), active.startDayTime(),
                now, level.getDayTime());
        // Time spent suspended does not count against the deadline (Townstead spec 10.1). The offset is
        // applied to "now" rather than to the start, because a deadline_time_of_day is anchored on the
        // time of day the quest was accepted -- moving the start would retarget it to a different hour
        // instead of merely postponing it.
        if (deadline.isPresent() && active.effectiveNow(now) >= deadline.getAsLong()) {
            return failure.timeDeadlineReason();
        }
        if (failure.requireWeather().isPresent() && !failure.requireWeather().get().matches(level)) {
            return QuestFailedEvent.Reason.WEATHER;
        }
        return null;
    }

    private record FailedTrigger(ActiveQuest active, QuestDefinition def, QuestFailedEvent.Reason reason) {
    }

    /** Turns in SELF_COMPLETE quests as soon as their objectives are satisfied (spec section 17). */
    private static void autoCompleteSelfQuests(ServerPlayer player) {
        QuestCapabilities.get(player).ifPresent(data -> {
            List<ActiveQuest> ready = new ArrayList<>();
            for (ActiveQuest active : data.active()) {
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    QuestDefinition def = active.resolve(base);
                    if (def.turnIn().mode() == TurnInMode.SELF_COMPLETE && !active.rewardClaimed()
                            && QuestManager.isComplete(player, def, active)) {
                        ready.add(active);
                    }
                });
            }
            ready.forEach(active -> QuestManager.selfComplete(player, active));
        });
    }

    /**
     * When a quest giver dies, fail the affected quests. A quest fails if its {@code failure} block
     * opts in with {@code fail_on_giver_death}, OR (legacy global behaviour) if the
     * {@code failQuestIfGiverDies} config is on and the quest is turned in to its original giver. All
     * failures route through {@link QuestManager#failQuest} (spec section 17).
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onGiverDeath(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide()
                || !McaCompat.isMcaVillager(event.getEntity())) {
            return;
        }
        dev.otectus.mcaquests.quest.escort.EscortMovement.releaseEntity(event.getEntity());
        MinecraftServer server = event.getEntity().getServer();
        if (server == null) {
            return;
        }
        boolean globalFail = McaQuestsConfig.COMMON.failQuestIfGiverDies.get();
        Entity giverEntity = event.getEntity();
        UUID giver = giverEntity.getUUID();
        // Written down for the players who are not here to see it: login reads this back and applies
        // exactly the rule below (F-B03). Recorded unconditionally, because whether a quest cares about
        // the death is a per-quest question this villager knows nothing about.
        DeadGiversData.get(server).record(giver, giverEntity.level().getGameTime());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestCapabilities.get(player).ifPresent(data -> {
                List<ActiveQuest> failed = new ArrayList<>();
                for (ActiveQuest active : data.byVillager(giver)) {
                    QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                        QuestDefinition def = active.resolve(base);
                        if (def.turnIn().mode().failsOnGiverDeath(def.failure(), globalFail)) {
                            failed.add(active);
                        }
                    });
                }
                for (ActiveQuest active : failed) {
                    QuestDefinitions.resolve(active.questId()).ifPresent(base ->
                            QuestManager.failQuest(player, active, active.resolve(base),
                                    QuestFailedEvent.Reason.GIVER_DIED, giverEntity, data));
                }
                if (!failed.isEmpty()) {
                    player.sendSystemMessage(Component.translatable("mcaquests.message.giver_died"));
                }
            });
        }
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ItemStack crafted = event.getCrafting();
            boolean[] credited = {false};
            forActiveObjectives(player, CraftItemObjective.class,
                    (objective, progress) -> {
                        if (objective.matches(crafted)) {
                            progress.add(crafted.getCount());
                            credited[0] = true;
                        }
                    });
            if (credited[0]) {
                QuestManager.settleProgress(player);
            }
        }
    }

    /**
     * One player's verified placements for one tick (1.8.1), credited to their quests together.
     *
     * <p>Built by {@link PlacementEvidence} once a placement has survived every listener and still stands
     * at the end of the tick. Each logical object is offered to the {@code place_block},
     * {@code break_block} (as self-placed memory) and {@code build_near_location} objectives of the quest
     * copies the player held when they placed it — never to a copy accepted since. Positions carry their
     * world. The batch settles once, however many blocks it holds, and explains a refusal only when
     * nothing in it counted.
     */
    static final class PlacementBatch {
        private final ServerPlayer player;
        private final QuestWorkFeedback feedback = new QuestWorkFeedback(false);
        private boolean advanced;

        PlacementBatch(ServerPlayer player) {
            this.player = player;
        }

        void add(ServerLevel level, PlacementEvidence.Placed placed, Set<UUID> instances) {
            ResourceLocation dimension = level.dimension().location();
            BlockState state = placed.state();
            BlockPos pos = placed.pos();
            // One credit per position and world (1.7.0, 1.8.1): re-placing a block where one already
            // counted does not count again. Positions are only recorded while the objective still needs
            // them, so the set is bounded by the objective's own count.
            forActiveObjectives(player, PlaceBlockObjective.class, instances, (objective, active, index, progress) -> {
                if (objective.matches(state) && progress.count() < objective.count()
                        && progress.addVisited(dimension, pos)) {
                    progress.add(1);
                    advanced = true;
                }
            }, null);
            forActiveObjectives(player, BreakBlockObjective.class, instances, (objective, active, index, progress) -> {
                if (objective.matches(state) && progress.count() < objective.count()) {
                    BreakBlockObjective.rememberPlaced(progress, dimension, pos);
                }
            }, null);
            forActiveObjectives(player, BuildNearLocationObjective.class, instances,
                    (objective, active, index, progress) -> {
                        WorkOutcome outcome = objective.credit(player, active, progress, state, pos, dimension);
                        if (outcome.credited()) {
                            advanced = true;
                        } else {
                            feedback.offer(player, active, index, objective, outcome);
                        }
                    },
                    (objective, active, index, reason) -> {
                        // A paused quest counts nothing; say so for the material it is waiting on.
                        if (objective.block().matches(state) && active.progress(index).count() < objective.count()) {
                            feedback.offer(player, active, index, objective, WorkOutcome.refused(reason));
                        }
                    });
            forActiveObjectives(player, InstallAtSiteObjective.class, instances,
                    (objective, active, index, progress) -> {
                        WorkOutcome outcome = objective.credit(player, active, progress, state, pos, dimension);
                        if (outcome.credited()) {
                            advanced = true;
                        } else {
                            feedback.offer(player, active, index, objective, outcome);
                        }
                    },
                    (objective, active, index, reason) -> {
                        if (objective.block().matches(state) && active.progress(index).count() < objective.count()) {
                            feedback.offer(player, active, index, objective, WorkOutcome.refused(reason));
                        }
                    });
        }

        void commit() {
            if (advanced) {
                QuestManager.settleProgress(player);
            }
            feedback.send(player, advanced);
        }
    }

    @SubscribeEvent
    public static void onTradeWithVillager(TradeWithVillagerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        AbstractVillager merchant = event.getAbstractVillager();
        if (merchant.level().isClientSide()) {
            return;
        }
        ServerLevel level = (ServerLevel) merchant.level();
        forActiveObjectives(player, TradeWithVillagerObjective.class,
                (objective, active, progress) -> objective.onTrade(player, active, progress, merchant, level));
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onAnimalTamed(AnimalTameEvent event) {
        if (!(event.getTamer() instanceof ServerPlayer player)) {
            return;
        }
        Animal animal = event.getAnimal();
        if (animal.level().isClientSide()) {
            return;
        }
        ServerLevel level = (ServerLevel) animal.level();
        forActiveObjectives(player, TameAnimalObjective.class,
                (objective, active, progress) -> objective.onTame(player, active, progress, animal, level));
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        if (!(event.getCausedByPlayer() instanceof ServerPlayer player)) {
            return;
        }
        AgeableMob child = event.getChild();
        if (child == null || child.level().isClientSide()) {
            return;
        }
        ServerLevel level = (ServerLevel) child.level();
        forActiveObjectives(player, BreedAnimalsObjective.class,
                (objective, active, progress) -> objective.onBreed(player, active, progress, child, level));
    }

    /**
     * Credits {@code sleep_or_rest} objectives that asked for the night to pass, when it has.
     *
     * <p>Only those: an objective with {@code require_morning = false} asked for a rest rather than a
     * dawn, and is answered by {@link #onPlayerWakeUp} instead. Crediting both from here would make
     * the flag mean nothing, which is what it used to mean.
     */
    @SubscribeEvent
    public static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (player.isSleepingLongEnough()) {
                forActiveObjectives(player, SleepOrRestObjective.class,
                        (objective, progress) -> {
                            if (SleepOrRestObjective.creditsOnMorning(objective.requireMorning())) {
                                progress.setCount(1);
                            }
                        });
            }
        }
    }

    /**
     * Credits {@code sleep_or_rest} objectives that only asked for a rest, when the player gets up.
     *
     * <p>The other half of {@link #onSleepFinished}: on a server where somebody stays awake, morning
     * never arrives and the sleep-finished event never fires, so a {@code require_morning = false}
     * objective has to be finished by leaving the bed.
     *
     * <p>NeoForge fires this at the top of {@code Player#stopSleepInBed}, before vanilla stops the
     * sleep and resets the counter, so {@code isSleepingLongEnough()} still answers for the sleep that
     * just ended — no session bookkeeping is needed to remember it. {@code wakeImmediately} is
     * vanilla's own word for a bounce-out (a disconnect, a dimension change, a bed made unusable
     * underneath the player) as opposed to getting up, and a bounce-out is not a rest.
     *
     * <p>On an ordinary night both handlers fire; {@code setCount(1)} is idempotent, and the two never
     * credit the same objective anyway.
     */
    @SubscribeEvent
    public static void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        boolean sleptLongEnough = player.isSleepingLongEnough();
        forActiveObjectives(player, SleepOrRestObjective.class,
                (objective, progress) -> {
                    if (SleepOrRestObjective.creditsOnWake(objective.requireMorning(),
                            event.wakeImmediately(), sleptLongEnough)) {
                        progress.setCount(1);
                    }
                });
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onItemFished(ItemFishedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        for (ItemStack drop : event.getDrops()) {
            forActiveObjectives(player, FishItemObjective.class,
                    (objective, progress) -> {
                        if (objective.matches(drop)) {
                            progress.add(drop.getCount());
                        }
                    });
        }
    }

    /**
     * Item-driven villager objectives (deliver / heal / cure). Unlike a conversation these are meant to
     * happen with something in hand, so there is no empty-hand gate here — and MCA: Quests never cancels
     * the interaction, so MCA's own handling of the same click still runs.
     *
     * <p>Conversation credit is <em>not</em> done here: {@link QuestEventHandlers} owns that decision so
     * the empty-hand / non-canceled gate lives in exactly one place.
     *
     * <p>Since 1.8.1 tending and curing listen to both interaction routes, as conversations have since
     * 1.7.0. MCA answers a right-click from {@code interactAt}, which Forge reports as
     * {@code EntityInteractSpecific}; when that succeeds the client never sends the packet
     * {@code EntityInteract} is fired for, so a remedy used on an MCA villager could reach neither
     * objective. Both routes now queue the click ({@link #queueItemInteraction}); the second report of
     * the same click is dropped, and credit is settled at the end of the tick, once every listener has
     * had its say, so a cancelled click neither counts nor costs a remedy.
     */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onTalkToVillager(PlayerInteractEvent.EntityInteract event) {
        queueItemInteraction(event, event.getTarget());
        tryLegacyInteractDelivery(event, event.getTarget());
    }

    /** MCA's own right-click route (1.8.1 / XM-002). See {@link #onTalkToVillager}. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onItemInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        queueItemInteraction(event, event.getTarget());
        tryLegacyInteractDelivery(event, event.getTarget());
    }

    private static void tryLegacyInteractDelivery(PlayerInteractEvent event, Entity target) {
        // A canceled interaction never happened, so it never counts (QuestEventHandlers.onEntityInteract).
        if (canceled(event)) {
            return;
        }
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !McaCompat.isMcaVillager(target)) {
            return;
        }
        if (target instanceof LivingEntity villager
                && McaQuestsConfig.COMMON.legacyInteractDelivery.get()) {
            if (!claimLegacyDelivery(player.getUUID(), villager.getId(), event.getHand(),
                    player.level().getGameTime())) {
                return;
            }
            // Off by default. A right-click is also how a player opens a conversation, so taking a
            // delivery payload from it takes goods the player never chose to hand over; the Deliver
            // action and MCA's Gift are the routes that ask first. When a server does opt back in,
            // it goes through DeliveryService like every other route, so the transaction, the slot
            // policy and the ledger are the same ones - and a refusal is now explained rather than
            // silent, which is what made this path so hard to diagnose.
            forActiveObjectives(player, DeliverToVillagerObjective.class,
                    (objective, active, progress) ->
                            DeliveryService.legacyInteract(player, active, objective, progress, villager));
        }
    }

    static synchronized boolean claimLegacyDelivery(UUID playerId, int entityId,
                                                    InteractionHand hand, long gameTime) {
        RECENT_LEGACY_DELIVERIES.values().removeIf(tick -> gameTime - tick > 1L || gameTime < tick);
        if (RECENT_LEGACY_DELIVERIES.size() >= INTERACT_CAP) {
            RECENT_LEGACY_DELIVERIES.clear();
        }
        LegacyDeliveryKey key = new LegacyDeliveryKey(playerId, entityId, hand);
        Long previous = RECENT_LEGACY_DELIVERIES.get(key);
        if (previous != null && previous == gameTime) {
            return false;
        }
        RECENT_LEGACY_DELIVERIES.put(key, gameTime);
        return true;
    }

    static synchronized void forgetLegacyDeliveryPlayer(UUID playerId) {
        RECENT_LEGACY_DELIVERIES.keySet().removeIf(k -> k.playerId().equals(playerId));
    }

    static synchronized void clearLegacyDeliveryDedup() {
        RECENT_LEGACY_DELIVERIES.clear();
    }

    /**
     * One click with an item on an MCA villager, captured as it happened: the hand and a copy of the
     * stack in it, the villager, and the two facts the objectives read — how hurt they were and whether
     * they were infected — before MCA's own handling of the click could change either. The event itself
     * is kept for one tick so its final cancellation can be read once every listener has run.
     */
    record ItemInteraction(PlayerInteractEvent event, ServerPlayer player, LivingEntity target,
                           InteractionHand hand, ItemStack held, double healthFraction, boolean infected,
                           long tick) {
    }

    /** Whether a player-interaction event was vetoed; only its concrete subclasses are cancellable here. */
    private static boolean canceled(PlayerInteractEvent event) {
        return event instanceof net.neoforged.bus.api.ICancellableEvent cancellable && cancellable.isCanceled();
    }

    private static final List<ItemInteraction> PENDING_ITEM_INTERACTIONS = new ArrayList<>();
    private static final int ITEM_INTERACTION_CAP = 512;

    /** Drops every queued click; the server is stopping. */
    public static void clearItemInteractions() {
        PENDING_ITEM_INTERACTIONS.clear();
    }

    private static void queueItemInteraction(PlayerInteractEvent event, Entity target) {
        if (canceled(event) || event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return; // main hand only, as tending has always been; a canceled click is not a click
        }
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player instanceof net.neoforged.neoforge.common.util.FakePlayer
                || !(target instanceof LivingEntity villager) || !McaCompat.isMcaVillager(target)) {
            return;
        }
        ItemStack held = event.getItemStack();
        if (held.isEmpty()) {
            return; // tending and curing are done with something in hand
        }
        long tick = player.level().getGameTime();
        for (ItemInteraction queued : PENDING_ITEM_INTERACTIONS) {
            if (queued.player() == player && queued.target() == villager && queued.tick() == tick) {
                return; // the second route reporting the same click
            }
        }
        if (PENDING_ITEM_INTERACTIONS.size() >= ITEM_INTERACTION_CAP) {
            return;
        }
        PENDING_ITEM_INTERACTIONS.add(new ItemInteraction(event, player, villager, event.getHand(), held.copy(),
                McaCompat.getHealthFraction(villager).orElse(1.0D), McaCompat.isInfected(villager), tick));
    }

    /** Settles the tick's item clicks, now that every listener has had the chance to veto them. */
    @SubscribeEvent
    public static void onServerTickItemInteractions(ServerTickEvent.Post event) {
        if (PENDING_ITEM_INTERACTIONS.isEmpty()) {
            return;
        }
        List<ItemInteraction> drained = new ArrayList<>(PENDING_ITEM_INTERACTIONS);
        PENDING_ITEM_INTERACTIONS.clear();
        for (ItemInteraction click : drained) {
            ServerPlayer player = click.player();
            if (canceled(click.event()) || player.hasDisconnected() || !click.target().isAlive()
                    || player.level() != click.target().level() || !(player.level() instanceof ServerLevel level)) {
                continue;
            }
            boolean[] charged = {false};
            forActiveObjectives(player, HealEntityObjective.class,
                    (objective, active, progress) -> {
                        if (objective.tend(player, active, progress, click.target(), click.held(), click.hand(),
                                click.healthFraction(), level, charged[0]) && objective.consume()) {
                            charged[0] = true; // one remedy pays for one tending, however many quests ask
                        }
                    });
            forActiveObjectives(player, CureVillagerObjective.class,
                    (objective, active, progress) -> objective.onInteract(player, active, progress,
                            click.target(), click.held(), click.infected(), level));
        }
    }

    /**
     * Credits one conversation with {@code villager} to every active {@code talk_to_profession} objective
     * whose profession matches under the configured matching mode.
     *
     * <p>Counts <b>distinct</b> villagers: the villager's UUID is recorded on the objective's progress and
     * a repeat visit to the same villager never advances it again. That is what makes the credit idempotent,
     * so the base interaction hook and an MCA: Conversations signal for the same conversation cannot both
     * count. Progress is settled (self-complete → ready → sync) straight away rather than waiting for the
     * next per-second tick.
     */
    public static void creditTalk(ServerPlayer player, Entity villager) {
        ResourceLocation profession = McaCompat.getProfessionId(villager).orElse(null);
        UUID villagerUuid = villager.getUUID();
        boolean[] advanced = {false};
        // The most useful refusal, for a conversation that was plausibly meant for a quest: the right
        // trade, but somebody already counted or not from the quest's village (1.9.0). A conversation
        // with a villager of another trade is not a refusal; it was simply not about the quest.
        ActiveQuest[] refusedQuest = {null};
        Component[] refusal = {null};
        ServerLevel level = (ServerLevel) player.level();
        Component name = McaCompat.getVillagerDisplayName(villager);
        forActiveObjectives(player, TalkToProfessionObjective.class,
                (objective, active, progress) -> {
                    if (progress.count() >= objective.required()) {
                        return; // already satisfied
                    }
                    if (!objective.matches(profession)) {
                        QuestEventHandlers.debugReject("profession mismatch (wanted " + objective.profession()
                                + ", villager is " + profession + ")", villager);
                        return;
                    }
                    if (!objective.acceptsPlace(player, active, level, villager)) {
                        // The same test the guidance marker uses, so nobody is pointed at who would not count.
                        QuestEventHandlers.debugReject("not at the quest's destination", villager);
                        if (refusal[0] == null) {
                            refusedQuest[0] = active;
                            refusal[0] = Component.translatable("mcaquests.work.talk.wrong_place", name);
                        }
                        return;
                    }
                    if (!progress.markTalkedTo(villagerUuid)) {
                        QuestEventHandlers.debugReject("duplicate villager — already counted", villager);
                        refusedQuest[0] = active;
                        refusal[0] = Component.translatable("mcaquests.work.talk.already", name);
                        return;
                    }
                    progress.add(1);
                    advanced[0] = true;
                });
        forActiveObjectives(player, dev.otectus.mcaquests.quest.objective.InvestigateClueObjective.class,
                (objective, active, progress) -> {
                    if (progress.count() >= objective.required()) {
                        return;
                    }
                    if (!objective.matchesVillager(villager, player, active, level)) {
                        return;
                    }
                    if (progress.markTalkedTo(villagerUuid)) {
                        progress.add(1);
                        advanced[0] = true;
                    }
                });
        forActiveObjectives(player, dev.otectus.mcaquests.quest.objective.SocialActivityObjective.class,
                (objective, active, progress) -> {
                    if (progress.count() >= objective.required()) {
                        return;
                    }
                    if (!objective.matchesVillager(villager, player, active, level)) {
                        return;
                    }
                    if (progress.markTalkedTo(villagerUuid)) {
                        progress.add(1);
                        advanced[0] = true;
                    }
                });
        forActiveObjectives(player, dev.otectus.mcaquests.quest.objective.NegotiateAgreementObjective.class,
                (objective, active, progress) -> {
                    if (progress.count() >= objective.required()) {
                        return;
                    }
                    if (!objective.canNegotiate(player, active, progress, level, villager)) {
                        return;
                    }
                    if (progress.markTalkedTo(villagerUuid)) {
                        progress.add(1);
                        advanced[0] = true;
                    }
                });
        if (advanced[0]) {
            QuestManager.settleProgress(player);
        } else if (refusal[0] != null) {
            dev.otectus.mcaquests.quest.guidance.ProgressLog.rejected(player,
                    QuestManager.logInstanceKey(refusedQuest[0]), refusal[0]);
            // Said on screen only for the quest being followed: an unrelated quest's rule is not a
            // complaint the player asked to hear.
            boolean followed = QuestCapabilities.get(player).map(data -> data.isTracked(refusedQuest[0])).orElse(false);
            if (followed) {
                player.displayClientMessage(refusal[0], true);
            }
        }
    }

    /**
     * Credits every active objective of {@code type} that {@code matches}, by {@code amount}.
     *
     * <p>The one way in for progress that comes from outside this class -- today, a Bountiful cash-in
     * observed by a guarded hook. It exists so such a source credits through exactly the path
     * {@code kill_entity} does rather than reaching into a player's quest data itself: the suspension
     * gate inside {@link #forActiveObjectives}, the template resolution, and the per-objective
     * progress lookup are all things an outside caller would otherwise have to remember, and the one
     * it would forget is the gate.
     *
     * <p>Like a kill, this does not settle: the credit lands on the client through the ordinary
     * per-tick sweep, which is already the very next tick.
     */
    public static <T extends QuestObjective> void creditObjectives(
            ServerPlayer player, Class<T> type, java.util.function.Predicate<T> matches, int amount) {
        forActiveObjectives(player, type, (objective, progress) -> {
            if (matches.test(objective)) {
                progress.add(amount);
            }
        });
    }

    /** Applies {@code action} to each active-quest objective of {@code type} with its progress. */
    private static <T extends QuestObjective> void forActiveObjectives(
            ServerPlayer player, Class<T> type, BiConsumer<T, ObjectiveProgress> action) {
        forActiveObjectives(player, type, (objective, active, progress) -> action.accept(objective, progress));
    }

    /**
     * Applies {@code action} to each active-quest objective of {@code type} with its owning
     * {@link ActiveQuest} and progress. The NPC/village objectives need the {@code ActiveQuest} to
     * resolve the giver → villager/anchor (the giver UUID lives on the snapshot).
     */
    static <T extends QuestObjective> void forActiveObjectives(
            ServerPlayer player, Class<T> type, ObjectiveAction<T> action) {
        forActiveObjectives(player, type, null,
                (objective, active, index, progress) -> action.accept(objective, active, progress), null);
    }

    /**
     * The full form (1.8.1): each objective's index, only the quest copies named in {@code instances}
     * when that is not null, and — for feedback — the objectives skipped because their quest or the
     * objective itself is paused, with the reason.
     */
    static <T extends QuestObjective> void forActiveObjectives(
            ServerPlayer player, Class<T> type, @Nullable Set<UUID> instances, IndexedAction<T> action,
            @Nullable SkippedAction<T> skipped) {
        forActiveObjectives(player, type, instances, action, skipped, true);
    }

    static <T extends QuestObjective> void forActiveObjectives(
            ServerPlayer player, Class<T> type, @Nullable Set<UUID> instances, IndexedAction<T> action,
            @Nullable SkippedAction<T> skipped, boolean checkProfession) {
        QuestCapabilities.get(player).ifPresent(data -> {
            for (ActiveQuest active : new ArrayList<>(data.active())) {
                if (instances != null && !instances.contains(active.instance())) {
                    continue; // accepted after the action happened: it is not this copy's work
                }
                QuestDefinitions.resolve(active.questId()).ifPresent(base -> {
                    // Resolve template values so progress is tracked against this copy's concrete objectives.
                    ServerLevel level = (ServerLevel) player.level();
                    QuestDefinition def = active.resolve(base);
                    dev.otectus.mcaquests.quest.objective.WorkOutcome.Reason paused = null;
                    if (CapitalsQuestRequirements.unavailableReason(def).isPresent()) {
                        paused = dev.otectus.mcaquests.quest.objective.WorkOutcome.Reason.REQUIRED_CONTENT_UNAVAILABLE;
                    } else if (dev.otectus.mcaquests.quest.QuestDrift.drifted(active, def)) {
                        // drifted: paused until an operator accepts the new definition (1.7.0)
                        paused = dev.otectus.mcaquests.quest.objective.WorkOutcome.Reason.DEFINITION_CHANGED;
                    }
                    List<QuestObjective> objectives = def.objectives();
                    Set<Integer> activeIndices = active.graphState() != null
                            ? dev.otectus.mcaquests.narrative.graph.QuestGraphEngine.activeObjectiveIndices(def, active)
                            : null;
                    boolean professionChecked = !checkProfession;
                    for (int i = 0; i < objectives.size(); i++) {
                        if (activeIndices != null && !activeIndices.contains(i)) {
                            continue;
                        }
                        if (dev.otectus.mcaquests.quest.JourneyActivation.waiting(def, active, i)) {
                            continue;
                        }
                        QuestObjective objective = objectives.get(i);
                        if (!type.isInstance(objective)) {
                            continue;
                        }
                        if (paused != null) {
                            if (skipped != null) {
                                skipped.skipped(type.cast(objective), active, i, paused);
                            }
                            continue;
                        }
                        ObjectiveProgress progress = active.progress(i);
                        // Skip per objective, not per quest: a Townstead objective sitting beside an
                        // ordinary "bring me six loaves" must not freeze the loaves too. This is also the
                        // one guard covering event credit as well as polling, since both route through here.
                        if (objective.unavailableReason(player, active, progress, level).isPresent()) {
                            if (skipped != null) {
                                skipped.skipped(type.cast(objective), active, i,
                                        dev.otectus.mcaquests.quest.objective.WorkOutcome.Reason.REQUIRED_CONTENT_UNAVAILABLE);
                            }
                            continue;
                        }
                        if (!professionChecked) {
                            professionChecked = true;
                            if (QuestManager.reconcileActiveQuestGiverProfession(player, active, data, true)) {
                                return;
                            }
                        }
                        action.accept(type.cast(objective), active, i, progress);
                    }
                });
            }
        });
    }

    /** Callback that also receives the owning {@link ActiveQuest} (for giver/villager resolution). */
    @FunctionalInterface
    interface ObjectiveAction<T extends QuestObjective> {
        void accept(T objective, ActiveQuest active, ObjectiveProgress progress);
    }

    /** As {@link ObjectiveAction}, with the objective's index in its quest (1.8.1). */
    @FunctionalInterface
    interface IndexedAction<T extends QuestObjective> {
        void accept(T objective, ActiveQuest active, int index, ObjectiveProgress progress);
    }

    /** An objective {@link #forActiveObjectives} did not offer the work to, and why (1.8.1). */
    @FunctionalInterface
    interface SkippedAction<T extends QuestObjective> {
        void skipped(T objective, ActiveQuest active, int index,
                     dev.otectus.mcaquests.quest.objective.WorkOutcome.Reason reason);
    }
}
