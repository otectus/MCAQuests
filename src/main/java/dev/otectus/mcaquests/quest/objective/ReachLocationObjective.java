package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ResidentSite;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;

/**
 * Reach a {@link LocationAnchor} on foot: sticks complete once the PLAYER reaches the resolved anchor.
 * Arrival is border-aware — for a village anchor the player need only be inside the village border; for
 * every other anchor it is a horizontal (Y-ignored) distance within {@code radius}. Polled once per second
 * by {@code QuestProgressEvents}. An unresolved anchor (an unloaded giver/village) simply pauses the
 * objective — it never false-completes. Distinct from {@code enter_structure} (which keys off a named
 * structure) and from {@code escort_entity} (which moves a villager rather than tracking the player).
 */
public record ReachLocationObjective(LocationAnchor location, int radius,
                                     Optional<Integer> minJourney) implements QuestObjective {

    public static final MapCodec<ReachLocationObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            LocationAnchor.MAP_CODEC.fieldOf("location").forGetter(ReachLocationObjective::location),
            StrictCodecs.strictOptional(Codec.intRange(1, 64), "radius", 6).forGetter(ReachLocationObjective::radius),
            StrictCodecs.strictOptional(Codec.intRange(0, 512), "min_journey").forGetter(ReachLocationObjective::minJourney)
    ).apply(instance, ReachLocationObjective::new));

    /** How far the player must start from the anchor, defaulting to {@code minEscortJourney}. */
    public int effectiveMinJourney() {
        return ObjectiveSupport.effectiveMinJourney(minJourney);
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return location.resolveTarget(context.player(), context.villager(), context.level())
                .map(dest -> ObjectiveSupport.withinJourneyOf(context.player(), context.level(), dest,
                        radius, effectiveMinJourney()))
                .orElse(false);
    }

    /** Never offered when this objective's destination is a place the giver does not have. */
    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return location.travelRefusal(context);
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        if (isSatisfied(player, progress) || !location.residentSite()) return Optional.empty();
        ResidentSite site = ResidentSite.resolve(location, player, active, null, false);
        return site.destination().isEmpty() ? Optional.of(site.reason()) : Optional.empty();
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.REACH_LOCATION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.reach_location", location.describe());
    }

    @Override
    public Component describe(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (!location.residentSite() || isSatisfied(player, progress)) return describe();
        ResidentSite site = ResidentSite.resolve(location, player, active, null, false);
        if (site.destination().isEmpty()) return describe();
        if (!site.site().dimension().equals(level.dimension().location()))
            return Component.translatable("mcaquests.site.world", site.name(), site.label(), site.site().dimension().toString());
        if (ObjectiveSupport.journeyPending(progress)) {
            int threshold = progress.extra().contains("departureWorld") ? Math.max(radius, effectiveMinJourney()) : radius;
            return Component.translatable("mcaquests.site.depart", site.name(), site.label(), threshold, radius);
        }
        return Component.translatable("mcaquests.site.visit", site.name(), site.label(), radius);
    }

    /**
     * The place itself. This is the one objective whose whole content is a position, and until now
     * the player was given its description in words and left to find it.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        return ObjectiveSupport.anchorGuidance(location, player, active, level, radius);
    }

    @Override
    public int required() {
        return 1;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), 1);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= 1;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    /**
     * Per-second poll: stick complete once the player reaches the anchor (inside the village border, or
     * within radius) — but only once the journey has actually been made. A quest granted outside the
     * offer pipeline (a chain stage, a command) can land with the player already standing on the
     * destination, and crediting that would hand over the reward for nothing; see
     * {@link ObjectiveSupport#isJourneyArmed}.
     */
    public void poll(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (progress.count() >= 1) {
            return;
        }
        if (location.residentSite()) {
            var watches = BOUNDARIES.get(player);
            if (watches != null) watches.remove(progress);
        }
        Optional<LocationAnchor.Resolved> destination = location.residentSite()
                ? ResidentSite.resolve(location, player, active, null, true).destination()
                        .filter(site -> site.dimension().equals(level.dimension().location())
                                && (level.hasChunkAt(site.pos()) || !ObjectiveSupport.withinRadiusXZ(player, site.pos(), radius)))
                        .map(dev.otectus.mcaquests.quest.target.FrozenLocation::resolved)
                : location.resolveTarget(player, active, level);
        destination.ifPresent(resolved -> {
            boolean armed = ObjectiveSupport.isJourneyArmed(progress, active, level, player, resolved,
                    radius, effectiveMinJourney());
            if (location.residentSite() && !(armed && ObjectiveSupport.withinRadiusXZ(player, resolved.pos(), radius))) {
                int threshold = armed || !progress.extra().contains("departureWorld")
                        ? radius : Math.max(radius, effectiveMinJourney());
                BOUNDARIES.computeIfAbsent(player, ignored -> new java.util.WeakHashMap<>()).put(progress,
                        new Boundary(level.dimension(), resolved.pos(), threshold, armed));
            }
            if (!armed) {
                return;
            }
            boolean arrived = resolved.villageId().isPresent()
                    && McaCompat.villageExists(level, resolved.villageId().getAsInt())
                    ? McaCompat.isWithinVillage(level, resolved.villageId().getAsInt(), player.blockPosition())
                    : ObjectiveSupport.withinRadiusXZ(player, resolved.pos(), radius);
            if (arrived) {
                progress.setCount(1);
            }
        });
    }

    // Server thread only. Coordinates are a wake-up hint, never evidence for credit. On a crossing
    // the event dispatcher rechecks the active copy, branch, assignment and journey before awarding.
    private record Boundary(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
                            net.minecraft.core.BlockPos pos, int radius, boolean armed) {}
    private static final java.util.Map<ServerPlayer, java.util.Map<ObjectiveProgress, Boundary>> BOUNDARIES =
            new java.util.WeakHashMap<>();

    public static boolean crossedBoundary(ServerPlayer player) {
        var watches = BOUNDARIES.get(player);
        if (watches == null) return false;
        boolean crossed = watches.values().removeIf(b -> !b.dimension.equals(player.level().dimension())
                || ObjectiveSupport.withinRadiusXZ(player, b.pos, b.radius) == b.armed);
        if (watches.isEmpty()) BOUNDARIES.remove(player);
        return crossed;
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        location.validate("Quest '" + questId + "': objective[" + index + "] location", errors);
    }
}
