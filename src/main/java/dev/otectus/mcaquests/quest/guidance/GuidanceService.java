package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.network.QuestGuidanceS2CPacket;
import dev.otectus.mcaquests.network.QuestNetwork;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.GuidanceSelection;
import dev.otectus.mcaquests.state.KnownPlaces;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Works out the next action for each of a player's tasks, and pushes the set to them when it changes.
 *
 * <h2>Every task answers; one of them gets the beam</h2>
 *
 * <p>One walk over the player's quests and the village projects they take part in produces a
 * {@link TaskGuide} for each ({@link GuidancePlanner}, {@code ProjectGuides}): what to do next, whether
 * it can be done, and a place when one is known and may be told. Which task takes the world marker and
 * the villager outline is then a rule about that list and the player's {@link GuidanceMode}
 * ({@link GuidanceSnapshot#select}): the task they focused on, never another; the task recommendations
 * picked ({@link AutoFocus}); or none.
 *
 * <p>Before 1.9.0 this walk kept only the quests that could name a place and marked the first of them
 * unless the followed quest could answer, so a followed quest with nowhere to point silently handed
 * the marker to a different quest, and following nothing still marked one. Both are gone.
 *
 * <h2>The outline comes from the same answer as the marker</h2>
 *
 * <p>The villager to outline is the one the primary task's own plan named, so the beam and the outline
 * are decided by one walk of one task and cannot end up on different ones.
 *
 * <h2>Cost</h2>
 *
 * <p>Recomputed on the once-a-second poll and at the end of any tick in which a mutation marked the
 * player, and diffed against what the player was last sent, so the common case is zero packets. World
 * searches run inside {@link LocateCache#beginPass()}, which caps the synchronous ones per pass. The
 * per-objective detail the journal shows is built only for the one task whose page the player has
 * open, on this same pass: a client's request never runs a world read of its own.
 */
public final class GuidanceService {

    /** Last snapshot sent to each player, so an unchanged answer costs nothing. Cleared on logout. */
    private static final Map<UUID, GuidanceSnapshot> LAST_SENT = new ConcurrentHashMap<>();
    /** Last detail page sent to each player. */
    private static final Map<UUID, GuideDetail> LAST_DETAIL = new ConcurrentHashMap<>();
    /** The task whose detail page each player has open, and the game time the request lapses. */
    private static final Map<UUID, DetailRequest> DETAIL = new ConcurrentHashMap<>();
    /** What recommendations last picked for each player, and when. */
    private static final Map<UUID, AutoPick> AUTO = new ConcurrentHashMap<>();

    /** Players whose guidance a mutation has invalidated, recomputed once at end of tick. */
    private static final GuidanceDirtySet DIRTY = new GuidanceDirtySet();

    /** How long a detail request stays alive without being renewed by the open screen. */
    private static final long DETAIL_TTL_TICKS = 100L;
    /** How recently a task must have advanced to count as the one the player is working on. */
    private static final long JUST_ADVANCED_TICKS = 600L;
    private static final double NEARBY_BLOCKS = 128.0D;
    private static final double READY_BLOCKS = 96.0D;

    private record DetailRequest(String instanceKey, long until) {
    }

    private record AutoPick(String instanceKey, long since) {
    }

    private GuidanceService() {
    }

    /**
     * Recomputes {@code player}'s guidance and sends it if it differs from what they were last sent.
     *
     * @return the villager the primary task wants outlined right now, so the highlight and the marker
     *         are decided by one walk of one task and cannot disagree about which villager matters
     */
    public static Optional<LivingEntity> update(ServerPlayer player, ServerLevel level,
                                                PlayerQuestData data) {
        Walk walk = walk(player, level, data, true);
        send(player, walk.snapshot());
        if (!walk.acknowledgements().isEmpty() && progressFeedback()) {
            QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new dev.otectus.mcaquests.network.ProgressAckS2CPacket(walk.acknowledgements()));
        }
        walk.detail().ifPresent(detail -> sendDetail(player, detail));
        if (data.consumeGuidanceNotice()) {
            // Once, for a player whose pre-1.9.0 save had no followed quest: their choice was kept as
            // guidance off, and Auto is new, so they are told it exists.
            player.sendSystemMessage(Component.translatable("mcaquests.guide.notice.migrated_off"));
        }
        return walk.markedVillager();
    }

    /**
     * The next action for every one of {@code player}'s tasks right now, without sending anything.
     *
     * <p>Exists for {@code /mcaquests debug guidance}.
     */
    public static GuidanceSnapshot snapshot(ServerPlayer player, ServerLevel level,
                                            PlayerQuestData data) {
        return walk(player, level, data, false).snapshot();
    }

    /**
     * Where one quest is sending the player right now, or empty when it has no place to name.
     *
     * <p>Kept for callers that only want the place; {@link #task} is the whole answer.
     */
    public static Optional<ActiveGuidance> forQuest(ServerPlayer player, ActiveQuest active,
                                                    ServerLevel level) {
        return task(player, active, level).spatial();
    }

    /** One quest's next action, spatial or not, without sending anything. */
    public static TaskGuide task(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        PlayerQuestData data = dev.otectus.mcaquests.state.QuestCapabilities.get(player).orElse(null);
        String selected = data != null && data.selection().matches(active) ? data.selection().objectiveKey() : "";
        return GuidancePlanner.plan(player, level, data, active, selected, false,
                GuidancePlanner.playerName(player)).task();
    }

    /** One walk over every task: the snapshot to send, who to outline, and what to tell the player. */
    private record Walk(GuidanceSnapshot snapshot, Optional<LivingEntity> markedVillager,
                        List<Component> acknowledgements, Optional<GuideDetail> detail) {
    }

    private static Walk walk(ServerPlayer player, ServerLevel level, PlayerQuestData data, boolean live) {
        GuidanceSelection selection = data.selection();
        // Resolving the followed quest binds a focus migrated from an old save to its instance id.
        Optional<ActiveQuest> focused = data.trackedQuest();
        selection = data.selection();
        UUID playerId = player.getUUID();
        long now = level.getGameTime();
        String detailKey = detailKey(playerId, now);
        List<ActiveQuest> active = data.active();
        List<TaskGuide> tasks = new ArrayList<>(active.size() + 2);
        List<Optional<LivingEntity>> villagers = new ArrayList<>(active.size() + 2);
        List<Component> acknowledgements = new ArrayList<>(1);
        Optional<GuideDetail> detail = Optional.empty();
        int focusIndex = -1;
        java.util.function.Supplier<String> mcaName = GuidancePlanner.playerName(player);
        java.util.Set<String> liveKeys = new java.util.HashSet<>();
        LocateCache.beginPass();
        boolean lookups = dev.otectus.mcaquests.compat.McaCompat.beginLookupPass();
        try {
            for (ActiveQuest quest : active) {
                boolean isFocus = focused.isPresent() && focused.get() == quest;
                String instanceKey = QuestManager.logInstanceKey(quest);
                boolean wantsDetail = instanceKey.equals(detailKey);
                GuidancePlanner.Plan plan = GuidancePlanner.plan(player, level, data, quest,
                        isFocus ? selection.objectiveKey() : "", wantsDetail, mcaName);
                if (isFocus) {
                    focusIndex = tasks.size();
                }
                liveKeys.add(plan.task().instanceKey());
                if (live) {
                    acknowledgements.addAll(ProgressLog.observe(player, plan, now));
                    observeGiver(level, data, quest, now);
                }
                if (wantsDetail) {
                    detail = Optional.of(new GuideDetail(plan.task(), plan.objectives(),
                            ProgressLog.recent(playerId, instanceKey, ObjectiveGuide.MAX_LINES), plan.notes()));
                }
                tasks.add(plan.task());
                villagers.add(plan.villager());
            }
            String projectFocus = selection.focusesProject() ? selection.projectKey() : "";
            for (dev.otectus.mcaquests.project.ProjectGuides.Plan plan
                    : dev.otectus.mcaquests.project.ProjectGuides.plans(player, projectFocus,
                    selection.objectiveKey(), detailKey == null ? "" : detailKey)) {
                String instanceKey = plan.task().instanceKey();
                if (instanceKey.equals(projectFocus)) {
                    focusIndex = tasks.size();
                }
                liveKeys.add(instanceKey);
                if (live) {
                    acknowledgements.addAll(ProgressLog.observe(player, plan, now));
                }
                if (instanceKey.equals(detailKey)) {
                    detail = Optional.of(new GuideDetail(plan.task(), plan.objectives(),
                            ProgressLog.recent(playerId, instanceKey, ObjectiveGuide.MAX_LINES), plan.notes()));
                }
                tasks.add(plan.task());
                villagers.add(plan.villager());
            }
        } finally {
            dev.otectus.mcaquests.compat.McaCompat.endLookupPass(lookups);
            LocateCache.endPass();
        }
        if (live) {
            ProgressLog.retain(playerId, liveKeys);
            long maxAge = whereaboutsMaxAgeTicks();
            data.knownPlaces().expire(now, maxAge);
        }
        int autoIndex = -1;
        if (selection.mode() == GuidanceMode.AUTO && !tasks.isEmpty()) {
            autoIndex = recommend(player, level, tasks, now, live);
            if (autoIndex >= 0) {
                AutoFocus.Tier tier = tier(player, level, tasks.get(autoIndex), now);
                tasks.set(autoIndex, tasks.get(autoIndex).withReason(Component.translatable(tier.reasonKey())));
            }
        }
        // Which task takes the marker is a rule about a list of answers, not about the world, so it
        // lives on the snapshot where it can be exercised without a running server.
        GuidanceSnapshot snapshot = GuidanceSnapshot.select(tasks, selection.mode(), focusIndex, autoIndex);
        int wanted = switch (selection.mode()) {
            case FOCUS -> focusIndex;
            case AUTO -> autoIndex;
            case OFF -> -1;
        };
        Optional<LivingEntity> outlined = wanted >= 0 && wanted < villagers.size()
                ? villagers.get(wanted) : Optional.empty();
        return new Walk(snapshot.withNotices(heldRewardNotices(player, data)), outlined, acknowledgements, detail);
    }

    /**
     * "Reward pending": a reward that could not be paid when its quest finished is held for the
     * server's operators, and the player is told so, with the reason and how it is paid, until it is.
     * Before 1.9.0 nothing reached the player at all.
     */
    private static List<Component> heldRewardNotices(ServerPlayer player, PlayerQuestData data) {
        List<dev.otectus.mcaquests.state.HeldQuestReward> held = data.heldRewards();
        if (held.isEmpty()) {
            return List.of();
        }
        List<Component> notices = new ArrayList<>(Math.min(held.size(), GuidanceSnapshot.MAX_NOTICES));
        for (int i = 0; i < held.size() && notices.size() < GuidanceSnapshot.MAX_NOTICES - 1; i++) {
            dev.otectus.mcaquests.state.HeldQuestReward reward = held.get(i);
            Component title = dev.otectus.mcaquests.quest.situation.QuestDefinitions.resolve(reward.questId())
                    .map(def -> def.title(dev.otectus.mcaquests.quest.template.PlaceholderResolver
                            .forPlayerName(null)))
                    .orElse(Component.literal(reward.questId().toString()));
            notices.add(Component.translatable("mcaquests.guide.reward_pending", title, reward.rewardType(),
                    player.getGameProfile().getName(), i + 1));
        }
        if (held.size() > notices.size()) {
            notices.add(Component.translatable("mcaquests.guide.reward_pending_more", held.size() - notices.size()));
        }
        return notices;
    }

    /** Records where a quest's giver is while they are loaded, so the hand-in has a lead when they are not. */
    private static void observeGiver(ServerLevel level, PlayerQuestData data, ActiveQuest quest, long now) {
        if (!rememberWhereabouts()) {
            return;
        }
        if (level.getEntity(quest.villagerUuid()) instanceof LivingEntity giver && giver.isAlive()) {
            data.knownPlaces().observe(giver.getUUID(), quest.villagerName().getString(),
                    level.dimension().location(), giver.blockPosition(), now, KnownPlaces.Source.SEEN);
        }
    }

    private static int recommend(ServerPlayer player, ServerLevel level, List<TaskGuide> tasks, long now,
                                 boolean live) {
        List<AutoFocus.Candidate> candidates = new ArrayList<>(tasks.size());
        for (TaskGuide task : tasks) {
            candidates.add(new AutoFocus.Candidate(task.instanceKey(), tier(player, level, task, now)));
        }
        AutoPick previous = AUTO.get(player.getUUID());
        AutoFocus.Choice choice = AutoFocus.choose(candidates,
                previous == null ? null : previous.instanceKey(), previous == null ? now : previous.since(), now);
        if (live && choice.index() >= 0 && (choice.switched() || previous == null)) {
            AUTO.put(player.getUUID(), new AutoPick(tasks.get(choice.index()).instanceKey(), now));
        }
        return choice.index();
    }

    /** Why a task is worth recommending right now. See {@link AutoFocus.Tier}. */
    static AutoFocus.Tier tier(ServerPlayer player, ServerLevel level, TaskGuide task, long now) {
        double distance = distance(player, level, task);
        boolean near = distance <= NEARBY_BLOCKS;
        if (task.execution() == ExecutionStatus.PAUSED || task.execution() == ExecutionStatus.UNAVAILABLE
                || task.execution() == ExecutionStatus.LOST) {
            return AutoFocus.Tier.STUCK;
        }
        boolean danger = task.verb() == GuideVerb.PROTECT || task.verb() == GuideVerb.DEFEND
                || task.verb() == GuideVerb.ESCORT || task.verb() == GuideVerb.CURE;
        if (danger && near && task.execution() != ExecutionStatus.COMPLETE) {
            return AutoFocus.Tier.URGENT;
        }
        long advanced = ProgressLog.lastAdvance(player.getUUID(), task.instanceKey());
        if (advanced != Long.MIN_VALUE && now - advanced <= JUST_ADVANCED_TICKS && task.actionable()) {
            return AutoFocus.Tier.JUST_ADVANCED;
        }
        if (task.ready()) {
            return distance <= READY_BLOCKS ? AutoFocus.Tier.READY_HERE
                    : task.target().isPresent() ? AutoFocus.Tier.ACTIONABLE_PLACE : AutoFocus.Tier.WAITING;
        }
        if (task.execution() == ExecutionStatus.WAITING) {
            return AutoFocus.Tier.WAITING;
        }
        if (near) {
            return AutoFocus.Tier.NEARBY;
        }
        return task.target().isPresent() ? AutoFocus.Tier.ACTIONABLE_PLACE : AutoFocus.Tier.ACTIONABLE;
    }

    /** Horizontal blocks to a task's place, or infinity when it has none in this dimension. */
    private static double distance(ServerPlayer player, ServerLevel level, TaskGuide task) {
        if (!task.drawable() || !task.target().get().dimension().equals(level.dimension())) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = task.target().get().pos().getX() + 0.5D - player.getX();
        double dz = task.target().get().pos().getZ() + 0.5D - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ---------------------------------------------------------------- detail pages

    /**
     * Notes that {@code player} has a task's detail page open. Called from the client's request, which
     * does no more than this: the page is built on the next guidance pass with everything else.
     *
     * <p>Only a task the player actually has is ever described, because the walk only builds detail
     * for a key that matches one of its own plans. A key naming somebody else's quest matches nothing.
     */
    public static void requestDetail(ServerPlayer player, String instanceKey) {
        if (instanceKey == null || instanceKey.isEmpty() || instanceKey.length() > 256) {
            DETAIL.remove(player.getUUID());
            LAST_DETAIL.remove(player.getUUID());
            return;
        }
        DetailRequest previous = DETAIL.put(player.getUUID(),
                new DetailRequest(instanceKey, player.level().getGameTime() + DETAIL_TTL_TICKS));
        if (previous == null || !previous.instanceKey().equals(instanceKey)) {
            LAST_DETAIL.remove(player.getUUID());
            markDirty(player);
        }
    }

    private static String detailKey(UUID playerId, long now) {
        DetailRequest request = DETAIL.get(playerId);
        if (request == null) {
            return null;
        }
        if (now > request.until()) {
            DETAIL.remove(playerId);
            LAST_DETAIL.remove(playerId);
            return null;
        }
        return request.instanceKey();
    }

    private static void sendDetail(ServerPlayer player, GuideDetail detail) {
        GuideDetail previous = LAST_DETAIL.put(player.getUUID(), detail);
        if (detail.equals(previous)) {
            return;
        }
        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new dev.otectus.mcaquests.network.GuideDetailS2CPacket(detail));
    }

    /**
     * Notes that {@code quest} was just accepted, so recommendations put it forward first. It changes
     * nothing for a player who is focused on another task or has guidance off.
     */
    public static void noteAccepted(ServerPlayer player, ActiveQuest quest) {
        ProgressLog.advanced(player.getUUID(), QuestManager.logInstanceKey(quest), player.level().getGameTime());
        AUTO.remove(player.getUUID());
    }

    /** A selection changed: recommendations start afresh, and the answer is recomputed this tick. */
    public static void selectionChanged(ServerPlayer player) {
        AUTO.remove(player.getUUID());
        markDirty(player);
    }

    private static boolean progressFeedback() {
        try {
            return McaQuestsConfig.COMMON.guidanceProgressFeedback.get();
        } catch (RuntimeException noConfig) {
            return true;
        }
    }

    /**
     * Whether a quest is ready to hand in, by the hand-in's own rule: suspension, aggregate payment and
     * every whole-quest gate included. Guidance never keeps a second opinion about this.
     */
    static boolean isComplete(ServerPlayer player, ActiveQuest active,
                              dev.otectus.mcaquests.quest.QuestDefinition def) {
        return QuestManager.isComplete(player, def, active);
    }

    private static boolean rememberWhereabouts() {
        try {
            return McaQuestsConfig.COMMON.guidanceRememberWhereabouts.get();
        } catch (RuntimeException noConfig) {
            return true;
        }
    }

    private static long whereaboutsMaxAgeTicks() {
        try {
            return McaQuestsConfig.COMMON.guidanceWhereaboutsMaxAgeDays.get() * 24000L;
        } catch (RuntimeException noConfig) {
            return 0L;
        }
    }

    /** Sends {@code snapshot} to {@code player} if it differs from what they were last sent. */
    public static void send(ServerPlayer player, GuidanceSnapshot snapshot) {
        if (!shouldSend(player.getUUID(), snapshot)) {
            return;
        }
        remember(player.getUUID(), snapshot);
        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new QuestGuidanceS2CPacket(snapshot));
    }

    /**
     * Whether {@code snapshot} is news to this player.
     *
     * <p>The suppression rule on its own, because it is the one thing in the recompute path that can
     * silently swallow a legitimate update: after a death the destinations are recomputed from scratch
     * and can be byte-identical to the ones the player had before dying, which is exactly when the
     * client has nothing left and most needs to be told. {@link #forget} is the counterpart, and the
     * respawn hook calls it for this reason.
     */
    public static boolean shouldSend(UUID playerId, GuidanceSnapshot snapshot) {
        GuidanceSnapshot previous = LAST_SENT.get(playerId);
        return previous == null || !previous.equals(snapshot);
    }

    /** Records what a player was last sent. The counterpart of {@link #shouldSend}, and its only writer. */
    static void remember(UUID playerId, GuidanceSnapshot snapshot) {
        LAST_SENT.put(playerId, snapshot);
    }

    /**
     * Notes that {@code player}'s destinations may have changed, for the recompute at end of tick.
     *
     * <p>Called from the mutations that can change where a player is being sent, so a quest accepted,
     * turned in, abandoned or followed moves the marker and the map on the same tick as the click
     * rather than up to a second later. The once-a-second pass stays as the safety net for the
     * objectives that are inherently polled — an escort walking, a location being reached — since
     * nothing about those is an event anybody could mark on.
     */
    public static void markDirty(ServerPlayer player) {
        DIRTY.mark(player.getUUID());
    }

    /** Every player marked since the last drain; empty on the overwhelming majority of ticks. */
    public static int pendingUpdates() {
        return DIRTY.size();
    }

    public static UUID nextUpdate() {
        return DIRTY.poll();
    }

    public static Set<UUID> drainDirty() {
        return DIRTY.drain();
    }

    /**
     * Clears every destination the player currently has, unconditionally.
     *
     * <p>Sent rather than merely forgotten, so a player who turns the feature off or finishes their
     * last quest does not keep a beacon standing in a field and a waypoint on their map.
     */
    public static void clear(ServerPlayer player) {
        send(player, GuidanceSnapshot.EMPTY);
    }

    /**
     * Drops the remembered answer so the next pass resends from scratch.
     *
     * <p>Needed on logout (otherwise the map grows an entry per player forever) and on a dimension
     * change, because a target carries an entity network id and those are per-dimension and reused —
     * a remembered overworld id could otherwise suppress a legitimate send in the Nether.
     */
    public static void forget(UUID playerId) {
        LAST_SENT.remove(playerId);
        LAST_DETAIL.remove(playerId);
    }

    /** Drops everything remembered about every player: on server stop. */
    public static void clearSessionState() {
        LAST_SENT.clear();
        LAST_DETAIL.clear();
        DETAIL.clear();
        AUTO.clear();
    }

    /** Drops everything remembered about a player: on logout. */
    public static void forgetSession(UUID playerId) {
        forget(playerId);
        DETAIL.remove(playerId);
        AUTO.remove(playerId);
        ProgressLog.forget(playerId);
        QuestHints.forget(playerId);
    }
}
