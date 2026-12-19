package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.RelativeCandidate;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Small shared helpers for the NPC/village objective types: resolving the quest giver from the
 * persisted snapshot, proximity tests, and hostile-mob classification. Kept here so the objective
 * classes and {@code QuestProgressEvents} share one implementation.
 */
public final class ObjectiveSupport {

    private ObjectiveSupport() {
    }

    /** The quest giver entity if it is currently loaded in {@code level}, else empty. */
    public static Optional<Entity> giver(ServerLevel level, ActiveQuest active) {
        return Optional.ofNullable(level.getEntity(active.villagerUuid()));
    }

    /**
     * Resolves {@code target}, <b>locking its UUID into {@code progress} on the first resolution</b> so every
     * later call — the objective line, the highlight, and the credit check — means the same villager for the
     * rest of the quest.
     *
     * <p>Only {@code "mode": "family"} is locked. That is the mode that needs it:
     * {@code McaCompat.findGiverRelative} prefers whichever relative happens to be loaded, so an unlocked
     * family target silently moves between a giver's children as chunks load and unload.
     * {@code self} and {@code uuid} already name exactly one villager, and {@code profession} is deliberately
     * left live — pinning "a weaponsmith" to one smith would dead-end the quest if that smith dies or moves
     * away, where re-resolving simply finds another.
     *
     * <p>Quests accepted before the binding existed have no locked id and bind here on their next resolution,
     * which is why this locks lazily rather than relying on the bind at accept.
     *
     * <p>Returns empty when the bound villager is not currently loaded — the objective pauses rather than
     * failing, matching every other target resolution in this package.
     */
    public static Optional<LivingEntity> resolveLocked(VillagerTarget target, ServerPlayer player,
                                                       ActiveQuest active, ObjectiveProgress progress,
                                                       ServerLevel level) {
        return resolveLocked(target, player, active, progress, level, false);
    }

    /**
     * As {@link #resolveLocked}, but {@code lockEveryMode} pins whichever villager resolved regardless of the
     * selector's mode. Used by the escort objective, whose escortee must not change identity part-way through
     * even when it was chosen by profession — you are walking one specific person somewhere.
     */
    public static Optional<LivingEntity> resolveLocked(VillagerTarget target, ServerPlayer player,
                                                       ActiveQuest active, ObjectiveProgress progress,
                                                       ServerLevel level, boolean lockEveryMode) {
        UUID locked = progress.targetUuid();
        if (locked != null) {
            return target.resolve(player, active, level, locked);
        }
        if (target.mode() == VillagerTarget.Mode.CAPITAL_ROLE) {
            // Freeze the person before looking for their loaded entity. Legacy quests and quests
            // recovering from a vacant office must not change targets as chunks load or thrones pass.
            return bindSelectedTarget(progress,
                    () -> target.selectRelativeForBinding(level.getEntity(active.villagerUuid()), level))
                    .flatMap(uuid -> target.resolve(player, active, level, uuid));
        }
        Optional<LivingEntity> resolved = target.resolve(player, active, level);
        if (resolved.isEmpty() && target.mode() == VillagerTarget.Mode.FAMILY) {
            // The moment the offer gate described has passed - a "require": "nearby" relative has
            // wandered away from the giver. Bind the same person anyway rather than leave the objective
            // permanently unbound; see VillagerTarget#selectRelativeForBinding for why that is the same
            // person and not a looser one.
            resolved = target.selectRelativeForBinding(level.getEntity(active.villagerUuid()), level)
                    .flatMap(uuid -> target.resolve(player, active, level, uuid));
        }
        if (lockEveryMode || target.mode() == VillagerTarget.Mode.FAMILY) {
            resolved.ifPresent(entity -> progress.setTargetUuid(entity.getUUID()));
        }
        return resolved;
    }

    /** Bind an identity independently of whether Minecraft has loaded that person's entity yet. */
    static Optional<UUID> bindSelectedTarget(ObjectiveProgress progress, Supplier<Optional<UUID>> selector) {
        if (progress.targetUuid() != null) {
            return Optional.of(progress.targetUuid());
        }
        Optional<UUID> selected = selector.get();
        selected.ifPresent(progress::setTargetUuid);
        return selected;
    }

    /**
     * Why the villager this objective bound can no longer be found, if they cannot.
     *
     * <p>A quest that has bound a target and then lost them used to sit in the log forever at 0/1 with no
     * explanation: the objective simply never resolved, so it never progressed and never failed. This
     * turns that silence into a sentence, routed through the existing {@code unavailableReason} channel so
     * it renders as a reason line instead of a counter and inherits 1.4.0's suspend-do-not-fail semantics
     * — the deadline stops running down, the quest stays abandonable, and it resumes if they come back.
     *
     * <p>Two states count as lost, and only two:
     * <ul>
     *   <li><b>Deceased.</b> Definite, and never reversible.</li>
     *   <li><b>No body anywhere and on no village roll</b>, for a target that asserted they could be
     *   found. Being merely unloaded is <em>not</em> lost — that is the whole reason the roll is
     *   consulted, and a {@code require: missing} target is supposed to be in exactly this state.</li>
     * </ul>
     *
     * <p>Anything else, including "MCA could not be read", answers empty. A quest is never accused of
     * losing its target on the strength of an unreadable answer.
     */
    public static Optional<Component> boundTargetLost(VillagerTarget target, ActiveQuest active,
                                                      ObjectiveProgress progress, ServerLevel level) {
        if (target == null || active == null || progress == null || level == null) {
            return Optional.empty();
        }
        UUID bound = progress.targetUuid();
        // An unbound office waits for an appointment. Once a person is bound, their former office's
        // vacancy is irrelevant: an escort still means that same villager after abdication.
        if (target.mode() == VillagerTarget.Mode.CAPITAL_ROLE
                && bound == null
                && target.capitalRoleHolders(level.getEntity(active.villagerUuid()), level).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.unavailable.capital_role",
                    target.describe()));
        }
        if (bound == null || level.getEntity(bound) != null) {
            return Optional.empty();
        }
        Optional<RelativeCandidate> who =
                McaCompat.describeVillager(level, level.getEntity(active.villagerUuid()), bound);
        if (who.isEmpty()) {
            return Optional.empty();
        }
        RelativeCandidate villager = who.get();
        Component name = Component.literal(villager.name() == null ? "" : villager.name());
        if (villager.deceased()) {
            return Optional.of(Component.translatable("mcaquests.status.target_died", name));
        }
        if (target.requiresExistence() && !villager.residentAnywhere()) {
            return Optional.of(Component.translatable("mcaquests.status.target_lost", name));
        }
        return Optional.empty();
    }

    /**
     * Where a bound-but-unloaded villager was last known to live, as guidance the client can draw.
     *
     * <p>This is the case a direction cue matters most in: there is no entity to walk toward, so
     * without it the player is told a name and nothing else. MCA keeps village rolls persistently, so
     * a villager two thousand blocks away and long unloaded still has a village centre to aim at.
     *
     * <p>Marked {@code approximate}, because it is a village and not a person, and filtered to this
     * dimension — a marker in another world would draw through bedrock at a coordinate that means
     * nothing here. Empty when the villager is not bound, is loaded (the caller has a better answer),
     * or cannot be placed at all.
     */
    public static Optional<GuidanceTarget> lastKnownWhereabouts(ServerPlayer player, ActiveQuest active,
                                                                ObjectiveProgress progress,
                                                                ServerLevel level) {
        UUID bound = progress.targetUuid();
        if (bound == null || level.getEntity(bound) != null) {
            return Optional.empty();
        }
        // The name comes from the giver's family tree, so it needs the giver loaded; it is remembered the
        // first time it is read, so the clue does not vanish as the player walks away from the giver
        // (1.7.0). The home comes from MCA's village rolls and needs nobody loaded.
        Entity giver = level.getEntity(active.villagerUuid());
        Optional<String> name = giver == null ? Optional.empty() : McaCompat.getRelativeDisplayName(giver, bound);
        if (name.isPresent()) {
            progress.extra().putString(K_WHEREABOUTS_NAME, name.get());
        } else if (progress.extra().contains(K_WHEREABOUTS_NAME)) {
            name = Optional.of(progress.extra().getString(K_WHEREABOUTS_NAME));
        }
        if (name.isEmpty()) {
            return Optional.empty();
        }
        Optional<net.minecraft.core.BlockPos> home = McaCompat.getRelativeHome(level, bound)
                .filter(found -> found.dimension().equals(level.dimension()))
                .map(found -> found.pos());
        if (home.isPresent()) {
            progress.extra().putLong(K_WHEREABOUTS_POS, home.get().asLong());
            progress.extra().putString(K_WHEREABOUTS_DIM, level.dimension().location().toString());
        } else if (progress.extra().contains(K_WHEREABOUTS_POS)
                && level.dimension().location().toString().equals(progress.extra().getString(K_WHEREABOUTS_DIM))) {
            // MCA could not place them this pass; where they were last placed is still the best clue.
            home = Optional.of(net.minecraft.core.BlockPos.of(progress.extra().getLong(K_WHEREABOUTS_POS)));
        }
        String label = name.get();
        return home.map(pos -> GuidanceTarget.ofPos(pos, level, GuidanceKind.VILLAGE,
                Component.literal(label), LAST_KNOWN_ARRIVE_RADIUS, true).asLastKnown());
    }

    /** Progress keys for the remembered clue (1.7.0). */
    static final String K_WHEREABOUTS_NAME = "whereabouts_name";
    static final String K_WHEREABOUTS_POS = "whereabouts_pos";
    static final String K_WHEREABOUTS_DIM = "whereabouts_dim";

    /** How close counts as "you have reached the village they were last known to live in". */
    private static final int LAST_KNOWN_ARRIVE_RADIUS = 24;

    /**
     * A {@link LocationAnchor} as guidance the client can draw, or empty while it will not resolve.
     *
     * <p>Six objective types carry an anchor and none of them wanted a different answer, so they
     * share this one rather than each growing a copy that could drift.
     *
     * <p>Since 1.8.1 it reads the quest's {@link LocationAnchor#binding binding}, so the marker names the
     * destination the job was accepted for, in its own world — a destination in another dimension is
     * sent with that dimension, and the tracker says which world to go to instead of pointing through
     * bedrock. A village anchor is a horizontal area: its target is marked {@code horizontal}, stood on
     * the loaded terrain, and a vanilla-located centre is marked approximate. A destination still being
     * searched for, or one an older quest never recorded, is a line of text saying so.
     *
     * <p>Empty while the provider cannot answer: an unloaded giver or an unsurveyed building is a
     * temporary "not yet", and drawing the player's own feet in the meantime would be a marker that
     * means nothing.
     */
    public static Optional<GuidanceTarget> anchorGuidance(LocationAnchor anchor, ServerPlayer player,
                                                          ActiveQuest active, ServerLevel level,
                                                          int arriveRadius) {
        LocationAnchor.Binding binding = anchor.binding(player, active);
        switch (binding.status()) {
            case PENDING -> {
                return Optional.of(GuidanceTarget.instruction(level.dimension(), Component.translatable(
                        "mcaquests.guidance.destination.searching", anchor.describe(player, active, level))));
            }
            case UNBOUND -> {
                return Optional.of(GuidanceTarget.instruction(level.dimension(), Component.translatable(
                        "mcaquests.guidance.destination.unbound", active.villagerName())));
            }
            case NOT_FOUND -> {
                return Optional.of(GuidanceTarget.instruction(level.dimension(), Component.translatable(
                        "mcaquests.guidance.destination.not_found", anchor.effectiveNearestRadius())));
            }
            default -> {
            }
        }
        return binding.location().map(location -> {
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension =
                    net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                            location.dimension());
            GuidanceTarget target = GuidanceTarget.ofPos(location.pos(), dimension,
                    anchor.guidanceKind(location.villageId().isPresent()), anchor.describe(player, active, level),
                    arriveRadius, location.approximate());
            if (ObjectiveArea.metricFor(anchor.type()) != ObjectiveArea.Metric.HORIZONTAL) {
                return target;
            }
            ServerLevel there = player.getServer() == null ? null : player.getServer().getLevel(dimension);
            return target.asHorizontal(displayPosition(there, location.pos()));
        });
    }

    /**
     * Where to stand a marker for a horizontal area centred on {@code center}: on the terrain at its X/Z
     * when that column is loaded, otherwise at {@code center} itself (which the client then labels
     * approximate). Never loads or generates a chunk for a better number.
     */
    static BlockPos displayPosition(@javax.annotation.Nullable ServerLevel level, BlockPos center) {
        if (level == null || !level.hasChunkAt(center)) {
            return center;
        }
        int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                center.getX(), center.getZ());
        return new BlockPos(center.getX(), Math.max(level.getMinBuildHeight(), surface), center.getZ());
    }

    /**
     * Where an anchored objective's positional work counts, and why it cannot be judged when it cannot
     * (1.8.1). The one place build and defence objectives turn a binding into an area, so both measure
     * the same way: horizontally around a village, in three dimensions around a point.
     */
    public static Optional<ObjectiveArea> area(LocationAnchor anchor, ServerPlayer player, ActiveQuest active,
                                               int radius) {
        return anchor.area(player, active, radius);
    }

    /**
     * True when {@code candidate} is the villager {@code target} means - binding the target first if it
     * has not been bound yet, so this and {@link #resolveLocked} are one implementation of one question.
     *
     * <p>They were two. The quest log and the highlight went through {@code resolveLocked}, which pins a
     * family target's UUID the first time it resolves; the credit check went through {@code matches},
     * which re-ran the selection query from scratch every time it was asked. So the log could name one
     * person while the hand-over refused to accept them, and nothing anywhere said so. Resolving here
     * first makes the credit check a UUID comparison in every mode, which is what {@code self},
     * {@code uuid} and {@code situation_focus} have always been.
     */
    public static boolean matchesLocked(VillagerTarget target, LivingEntity candidate, ServerPlayer player,
                                        ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (progress.targetUuid() == null) {
            resolveLocked(target, player, active, progress, level);
        }
        return target.matches(candidate, player, active, level, progress.targetUuid());
    }

    /** Names the villager {@code target} means, honouring an already-locked binding. */
    public static Component describeLocked(VillagerTarget target, ServerPlayer player, ActiveQuest active,
                                           ObjectiveProgress progress, ServerLevel level) {
        return target.describeResolved(player, active, level, progress.targetUuid());
    }

    /** True for a hostile mob (anything implementing vanilla {@link Enemy}). */
    public static boolean isHostile(Entity entity) {
        return entity instanceof Enemy;
    }

    /** True when {@code entity} is within {@code radius} blocks of the block center {@code pos}. */
    public static boolean withinRadius(Entity entity, BlockPos pos, double radius) {
        double dx = (pos.getX() + 0.5D) - entity.getX();
        double dy = (pos.getY() + 0.5D) - entity.getY();
        double dz = (pos.getZ() + 0.5D) - entity.getZ();
        return (dx * dx + dy * dy + dz * dz) <= radius * radius;
    }

    /**
     * True when {@code entity} is within {@code radius} blocks of the block center {@code pos}
     * <em>horizontally</em> (the Y delta is ignored). Used for "reached this place" arrival tests where a
     * resolved anchor's Y (e.g. an MCA village center) may differ from where the entity actually walks, so
     * a 3D check could make arrival impossible.
     */
    public static boolean withinRadiusXZ(Entity entity, BlockPos pos, double radius) {
        double dx = (pos.getX() + 0.5D) - entity.getX();
        double dz = (pos.getZ() + 0.5D) - entity.getZ();
        return (dx * dx + dz * dz) <= radius * radius;
    }

    /** True when the two entities are within {@code radius} blocks of each other. */
    public static boolean withinRadius(Entity a, Entity b, double radius) {
        return a.distanceToSqr(b) <= radius * radius;
    }

    /** Total count of items matching {@code item} in the player's inventory (including Numismatic purse coins). */
    public static int countMatching(ServerPlayer player, ItemTarget item) {
        int found = 0;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (item.matches(stack)) {
                found += stack.getCount();
            }
        }
        if (item.item().isPresent() && item.tag().isEmpty()) {
            int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, item.item().get());
            return (int) Math.min(Integer.MAX_VALUE, (long) found + purse);
        }
        return found;
    }

    /** Removes up to {@code amount} matching items from the player's inventory; returns the number consumed. */
    public static int consumeMatching(ServerPlayer player, ItemTarget item, int amount) {
        int remaining = amount;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (item.matches(stack)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        return amount - remaining;
    }

    // ---------------------------------------------------------------------------------------------
    // "Did the player actually travel?" — the guard on escort_entity / reach_location.
    //
    // Without it, a quest whose subject is ALREADY at the destination is satisfied by the first poll a
    // second after accept, and can be handed straight back to the giver standing right there for
    // currency, XP and hearts — repeatable every cooldown. "Walk me to my bed", offered at night by a
    // villager already at their bed, was the worst case.
    //
    // Two layers use these helpers. At offer time, QuestObjective#isTriviallySatisfied stops such a
    // quest being offered at all. At runtime, the latch below refuses to credit arrival until the
    // subject has genuinely been away from the destination — which is what covers a quest that never
    // passed the offer gate, such as a chain stage or one granted by command.
    // ---------------------------------------------------------------------------------------------

    /** {@code progress.extra()} key: the subject began this quest away from its destination. */
    private static final String K_STARTED_AWAY = "startedAway";

    /** The journey distance an objective asks for, falling back to the configured default. */
    public static int effectiveMinJourney(Optional<Integer> minJourney) {
        return minJourney.orElseGet(() -> McaQuestsConfig.COMMON.minEscortJourney.get());
    }

    /**
     * True when {@code subject} is close enough to {@code dest} that going there is not a journey: inside
     * the village border for a village anchor, or within whichever is larger of the objective's own
     * arrival radius and {@code minJourney} for any other anchor.
     *
     * <p>Deliberately reuses the village-border test that arrival itself uses, so "already there" and
     * "has arrived" can never disagree about a village anchor.
     */
    public static boolean withinJourneyOf(Entity subject, ServerLevel level, LocationAnchor.Resolved dest,
                                          int arrivalRadius, int minJourney) {
        if (subject == null) {
            return false;
        }
        if (dest.villageId().isPresent() && McaCompat.villageExists(level, dest.villageId().getAsInt())
                && McaCompat.isWithinVillage(level, dest.villageId().getAsInt(), subject.blockPosition())) {
            return true;
        }
        return withinRadiusXZ(subject, dest.pos(), Math.max(arrivalRadius, minJourney));
    }

    /** Capture at activation, even when the destination cannot yet resolve. */
    public static void recordDeparture(ObjectiveProgress progress, Entity subject) {
        CompoundTag tag = progress.extra();
        if (tag.contains("departureWorld")) return;
        tag.putString("departureWorld", subject.level().dimension().location().toString());
        tag.putDouble("departureX", subject.getX());
        tag.putDouble("departureY", subject.getY());
        tag.putDouble("departureZ", subject.getZ());
    }

    public static boolean isJourneyArmed(ObjectiveProgress progress, ActiveQuest active, ServerLevel level,
                                         Entity subject, LocationAnchor.Resolved dest,
                                         int arrivalRadius, int minJourney) {
        CompoundTag tag = progress.extra();
        String world = level.dimension().location().toString();
        if (subject.level() != level) return false;
        boolean changed = tag.contains("journeyWorld") && (!world.equals(tag.getString("journeyWorld"))
                || tag.getLong("journeyTarget") != dest.pos().asLong());
        if (changed) {
            tag.remove(K_STARTED_AWAY);
            tag.remove("departureWorld");
            recordDeparture(progress, subject);
        }
        tag.putString("journeyWorld", world);
        tag.putLong("journeyTarget", dest.pos().asLong());
        boolean recorded = tag.contains("departureWorld");
        if (recorded && !tag.contains(K_STARTED_AWAY)) {
            double x = tag.getDouble("departureX"), z = tag.getDouble("departureZ");
            boolean inVillage = dest.villageId().isPresent()
                    && McaCompat.villageExists(level, dest.villageId().getAsInt())
                    && McaCompat.isWithinVillage(level, dest.villageId().getAsInt(),
                            net.minecraft.core.BlockPos.containing(x, tag.getDouble("departureY"), z));
            tag.putBoolean(K_STARTED_AWAY, !world.equals(tag.getString("departureWorld"))
                    || (!inVillage && outside(x, z, dest.pos(), Math.max(arrivalRadius, minJourney))));
        }
        // Pre-2.0.3 has no departure coordinates. Preserve true, require a witnessed exit
        // from the arrival area for ambiguous or false latches.
        return isJourneyArmed(progress, level.getGameTime(), active.startGameTime(),
                withinJourneyOf(subject, level, dest, arrivalRadius, recorded ? minJourney : 0));
    }

    public static boolean outside(double x, double z, net.minecraft.core.BlockPos target, int radius) {
        double dx = x - (target.getX() + 0.5), dz = z - (target.getZ() + 0.5);
        return dx * dx + dz * dz > (double) radius * radius;
    }

    /**
     * Whether a journey objective is still waiting for its journey to begin (1.9.0): the quest was
     * granted with the subject already at the destination, so arriving cannot count until they have
     * been away. Read-only; it reports what {@link #isJourneyArmed} last recorded and changes nothing.
     */
    public static boolean journeyPending(ObjectiveProgress progress) {
        CompoundTag extra = progress.extra();
        return extra.contains(K_STARTED_AWAY) && !extra.getBoolean(K_STARTED_AWAY);
    }

    /**
     * The latch itself, over plain values — the world lookups live in the overload above. Split out so
     * the decision table can be tested directly, without a live {@link ServerLevel}.
     *
     * @param gameTime        the level's current game time
     * @param questStartTime  when the owning quest was accepted
     * @param withinJourney   whether the subject is currently too close to the destination to count
     */
    public static boolean isJourneyArmed(ObjectiveProgress progress, long gameTime, long questStartTime,
                                         boolean withinJourney) {
        CompoundTag extra = progress.extra();
        if (!extra.contains(K_STARTED_AWAY)) {
            extra.putBoolean(K_STARTED_AWAY, !withinJourney);
        }
        if (extra.getBoolean(K_STARTED_AWAY)) {
            return true;
        }
        if (!withinJourney) {
            extra.putBoolean(K_STARTED_AWAY, true); // one-way: the journey has begun
            return true;
        }
        return false;
    }
}
