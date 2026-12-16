package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.target.EntityTarget;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Defeat a number of hostile threats near a fixed {@link LocationAnchor} (a gate, well, village center, …)
 * — the place-anchored sibling of {@code defend_villager}. Credited on {@code LivingDeathEvent} when the
 * player kills a hostile matching {@code threat} within {@code radius} of the resolved anchor. An
 * unresolved anchor (unloaded giver/village) pauses crediting rather than failing.
 *
 * <p>Since 1.8.1 the range is the shared {@link ObjectiveArea}, exactly as for
 * {@code build_near_location}: horizontal around a village anchor, so a raid on a hillside village counts
 * at the height it happens; a sphere around a bed or other point; and always in the bound destination's
 * own world.
 */
public record DefendLocationObjective(LocationAnchor location, EntityTarget threat,
                                      int radius, int count,
                                      Optional<Boolean> allowNonLethal) implements QuestObjective, AreaObjective {

    public DefendLocationObjective(LocationAnchor location, EntityTarget threat, int radius, int count) {
        this(location, threat, radius, count, Optional.empty());
    }

    public static final MapCodec<DefendLocationObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            LocationAnchor.MAP_CODEC.fieldOf("location").forGetter(DefendLocationObjective::location),
            EntityTarget.MAP_CODEC.fieldOf("threat").forGetter(DefendLocationObjective::threat),
            StrictCodecs.strictOptional(Codec.intRange(1, 64), "radius", 16).forGetter(DefendLocationObjective::radius),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 5).forGetter(DefendLocationObjective::count),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_non_lethal").forGetter(DefendLocationObjective::allowNonLethal)
    ).apply(instance, DefendLocationObjective::new));

    /** Whether surrender/redemption inside the defended zone satisfies this objective. */
    public boolean acceptsNonLethal() {
        return allowNonLethal.orElseGet(MobCompatBridge::nonLethalCountsForEliminationEnabled);
    }

    /**
     * Never offered when this objective's destination is a place the giver does not have, or when its
     * threat tag is bound and empty (1.8.1).
     */
    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return location.unofferableReason(context)
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                        dev.otectus.mcaquests.quest.template.RegistryKind.ENTITY, threat.tag()));
    }

    /** Paused, progress kept, while its threat tag is bound and empty (1.8.1). */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.ENTITY, threat.tag());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.DEFEND_LOCATION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.defend_location", count, threat.describe(), location.describe());
    }

    /**
     * The place being defended, so a player who has wandered off can get back to the fight.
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
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    /** Credit a kill if {@code dead} is a matching hostile within range of the resolved anchor. */
    public void onKill(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                       LivingEntity dead, ServerLevel level) {
        credit(player, active, progress, dead);
    }

    /** Credits one attributed kill, or says why not (1.8.1). The killer's attribution is the caller's. */
    public WorkOutcome credit(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, LivingEntity dead) {
        return assess(player, active, progress, dead, true, null, null, "kill");
    }

    /** Credits one non-lethal surrender or redemption within the defended perimeter. */
    public WorkOutcome creditNonLethal(ServerPlayer player,
                                       ActiveQuest active,
                                       ObjectiveProgress progress,
                                       LivingEntity foe,
                                       @Nullable UUID canonicalUuid,
                                       @Nullable UUID actorUuid,
                                       String resolutionKind) {
        if (!acceptsNonLethal()) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        return assess(player, active, progress, foe, true, canonicalUuid, actorUuid, resolutionKind);
    }

    /**
     * What {@link #credit} would answer if {@code foe} fell where it stands now, without counting it
     * (1.9.0). The same rule, read-only, for the Action Lens.
     */
    public WorkOutcome preview(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, LivingEntity foe) {
        return assess(player, active, progress, foe, false, null, null, "kill");
    }

    private WorkOutcome assess(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               LivingEntity dead, boolean commit,
                               @Nullable UUID canonicalUuid, @Nullable UUID actorUuid, String resolutionKind) {
        if (progress.count() >= count) {
            return WorkOutcome.SATISFIED;
        }
        if (!ObjectiveSupport.isHostile(dead) || !threat.matches(dead)) {
            return WorkOutcome.WRONG_MATERIAL;
        }
        LocationAnchor.Binding binding = location.binding(player, active);
        if (!binding.isBound()) {
            return WorkOutcome.refused(binding.status() == LocationAnchor.Binding.Status.PENDING
                    ? WorkOutcome.Reason.DESTINATION_PENDING : WorkOutcome.Reason.DESTINATION_UNAVAILABLE);
        }
        ObjectiveArea.Evaluation where = ObjectiveArea.of(location.type(), binding.location().get(), radius)
                .evaluatePoint(dead.level().dimension().location(), dead.getX(), dead.getY(), dead.getZ());
        return switch (where.verdict()) {
            case WRONG_DIMENSION -> WorkOutcome.refused(WorkOutcome.Reason.WRONG_DIMENSION);
            case OUTSIDE -> WorkOutcome.outside(where.blocksOutside());
            case INSIDE -> {
                if (commit) {
                    boolean isMobCompat = canonicalUuid != null || actorUuid != null
                            || MobCompatBridge.isCharacterActor(dead)
                            || MobCompatBridge.isSurrenderedOrRetaliating(dead);
                    if (isMobCompat) {
                        UUID resolvedCanonical = canonicalUuid != null
                                ? canonicalUuid
                                : MobCompatBridge.resolvePersistentVillagerUuid(dead);
                        UUID resolvedActor = actorUuid != null ? actorUuid : dead.getUUID();
                        if (!MobCompatObjectiveDedupe.tryClaim(progress, resolvedCanonical, resolvedActor, null)) {
                            yield WorkOutcome.SATISFIED;
                        }
                    }
                    progress.add(1);
                    MobCompatObjectiveDedupe.recordResolution(progress, resolutionKind);
                }
                yield WorkOutcome.CREDITED;
            }
        };
    }

    @Override
    public Component workLine() {
        return Component.translatable("mcaquests.rule.work.defeat", count, threat.describe());
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        location.validate("Quest '" + questId + "': objective[" + index + "] location", errors);
    }
}
