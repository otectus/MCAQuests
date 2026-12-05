package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Complete when villagers have done enough of a kind of work after the quest was accepted (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_work_completed",
 *   "target": "bound",
 *   "profession": "minecraft:farmer",
 *   "count": 12,
 *   "unit": "work_events",
 *   "after_acceptance": true
 * }
 * }</pre>
 *
 * <p>Counted from Townstead's {@code WorkCompletedEvent}: the one report Townstead makes when a worker finishes a
 * unit of work, which it makes even when that worker has reached the day's experience cap. Experience a quest
 * awards is not work and is never reported, so it never counts.
 *
 * <h2>What a unit is</h2>
 *
 * <p>One event. Townstead's event carries a {@code magnitude}, but its meaning differs between the tasks that
 * report it and none of them promise it is an item count, so "count 32" here means thirty-two finished pieces of
 * work, not thirty-two loaves. {@code unit} must say {@code work_events}: any other unit needs a quantity Townstead
 * does not publish, and is refused when the datapack loads rather than counted wrongly.
 *
 * <h2>Whose work</h2>
 *
 * <p>{@code target} {@code giver}, {@code bound}, {@code related} or {@code nearest} binds one villager when the
 * quest is accepted, and only their work counts. {@code village_any} counts any resident of the village the
 * quest was accepted in -- a world and an id together, by MCA's own residency. A player's own career work never
 * counts, and work done before acceptance is never counted: no history of it is kept to count from.
 *
 * <h2>Continuity</h2>
 *
 * <p>The count is part of the quest's saved progress, so it survives a restart like any other count. Townstead's
 * event names no order, worksite or event id, so nothing can be replayed after a crash or tied to one order.
 */
public record TownsteadWorkCompletedObjective(TownsteadTarget target, Optional<String> profession,
                                              Optional<String> verb, Optional<ResourceLocation> object, int count,
                                              String unit, boolean afterAcceptance, List<String> systems)
        implements TownsteadEventObjective {

    /** The only unit Townstead's work report can honestly be counted in. */
    public static final String UNIT_WORK_EVENTS = "work_events";

    private static final MapCodec<TownsteadWorkCompletedObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(TownsteadTarget.CODEC, "target", TownsteadTarget.BOUND)
                            .forGetter(TownsteadWorkCompletedObjective::target),
                    StrictCodecs.strictOptional(Codec.STRING, "profession")
                            .forGetter(TownsteadWorkCompletedObjective::profession),
                    StrictCodecs.strictOptional(Codec.STRING, "verb").forGetter(TownsteadWorkCompletedObjective::verb),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "object")
                            .forGetter(TownsteadWorkCompletedObjective::object),
                    ExtraCodecs.POSITIVE_INT.fieldOf("count").forGetter(TownsteadWorkCompletedObjective::count),
                    StrictCodecs.strictOptional(Codec.STRING, "unit", UNIT_WORK_EVENTS)
                            .forGetter(TownsteadWorkCompletedObjective::unit),
                    StrictCodecs.strictOptional(Codec.BOOL, "after_acceptance", true)
                            .forGetter(TownsteadWorkCompletedObjective::afterAcceptance),
                    StrictCodecs.strictOptional(Codec.STRING.listOf(), "systems", List.of())
                            .forGetter(TownsteadWorkCompletedObjective::systems)
            ).apply(instance, TownsteadWorkCompletedObjective::new));

    // Validated on the MapCodec: see TownsteadProfessionProgressObjective for why it is never a Codec chained
    // off create(...).
    public static final MapCodec<TownsteadWorkCompletedObjective> CODEC =
            BASE.flatXmap(TownsteadWorkCompletedObjective::validate, DataResult::success);

    public TownsteadWorkCompletedObjective {
        systems = List.copyOf(systems);
    }

    private static DataResult<TownsteadWorkCompletedObjective> validate(TownsteadWorkCompletedObjective o) {
        if (!UNIT_WORK_EVENTS.equals(o.unit)) {
            return DataResult.error(() -> "townstead_work_completed 'unit' must be '" + UNIT_WORK_EVENTS + "': Townstead's "
                    + "work report carries no verified item quantity, so '" + o.unit + "' cannot be counted");
        }
        if (!o.afterAcceptance) {
            return DataResult.error(() -> "townstead_work_completed 'after_acceptance' cannot be false: no record of "
                    + "work done before a quest was accepted is kept to count from");
        }
        if (o.target == TownsteadTarget.RECIPIENT) {
            return DataResult.error(() -> "townstead_work_completed 'target' cannot be 'recipient'; use 'bound' or "
                    + "'village_any'");
        }
        return DataResult.success(o);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_WORK_COMPLETED;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return target == TownsteadTarget.VILLAGE_ANY
                ? Set.of(TownsteadCapability.OBSERVE_WORK)
                : Set.of(TownsteadCapability.OBSERVE_WORK, TownsteadCapability.READ_VILLAGER);
    }

    /** Townstead's work system, plus any production system the definition names (farming, fishing, ...). */
    @Override
    public Set<String> requiredSystems() {
        Set<String> out = new LinkedHashSet<>();
        out.add(TownsteadFeatureAvailability.WORK);
        out.addAll(systems);
        return Set.copyOf(out);
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(count, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    /** Binds the one worker whose work counts, unless any resident's does. */
    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (target == TownsteadTarget.VILLAGE_ANY || progress.targetUuid() != null) {
            return;
        }
        TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level)
                .ifPresent(worker -> progress.setTargetUuid(worker.getUUID()));
    }

    @Override
    public Optional<Entity> townsteadSubject(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                             ServerLevel level) {
        return target == TownsteadTarget.VILLAGE_ANY ? Optional.empty()
                : TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level);
    }

    /** A village-wide count needs the village the quest was accepted in; a copy that has none says so. */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadEventObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        if (target == TownsteadTarget.VILLAGE_ANY && TownsteadVillageRef.accepted(active).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.village_unknown"));
        }
        return Optional.empty();
    }

    @Override
    public boolean onTownsteadEvent(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                    TownsteadEventFact fact) {
        if (!(fact instanceof TownsteadEventFact.Work work) || progress.count() >= count) {
            return false;
        }
        if (target == TownsteadTarget.VILLAGE_ANY) {
            Optional<TownsteadVillageRef> village = TownsteadVillageRef.accepted(active);
            if (village.isEmpty() || work.homeVillage().isEmpty()
                    || !village.get().is(work.dimension(), work.homeVillage().getAsInt())) {
                return false;
            }
        } else {
            UUID bound = progress.targetUuid();
            if (bound == null) {
                // Bound at acceptance; a copy whose worker was not loaded then binds them on its first event.
                freezeBaseline(player, active, progress, (ServerLevel) player.level());
                bound = progress.targetUuid();
            }
            if (bound == null || !bound.equals(work.worker())) {
                return false;
            }
        }
        if (!matches(work)) {
            return false;
        }
        progress.add(1);
        return true;
    }

    /** True when the work is the kind this objective asks for. */
    boolean matches(TownsteadEventFact.Work work) {
        if (profession.isPresent() && !TownsteadCareers.same(profession.get(), work.careerId())) {
            return false;
        }
        if (verb.isPresent() && !sameId(verb.get(), work.verb())) {
            return false;
        }
        return object.isEmpty() || work.object().map(object.get()::equals).orElse(false);
    }

    /** Townstead's verbs are namespaced ({@code townstead:cooked}); a bare one is read in Townstead's namespace. */
    public static boolean sameId(String wanted, String actual) {
        if (actual == null || actual.isEmpty()) {
            return false;
        }
        String a = wanted.indexOf(':') >= 0 ? wanted : "townstead:" + wanted;
        String b = actual.indexOf(':') >= 0 ? actual : "townstead:" + actual;
        return a.equalsIgnoreCase(b);
    }

    /** Work cannot have been done for a quest not yet accepted. */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false;
    }

    @Override
    public Component describe() {
        Component kind = profession.<Component>map(TownsteadCareers::name)
                .orElseGet(() -> Component.translatable("mcaquests.objective.townstead_work.any_trade"));
        return Component.translatable(target == TownsteadTarget.VILLAGE_ANY
                        ? "mcaquests.objective.townstead_work_completed.village"
                        : "mcaquests.objective.townstead_work_completed.worker",
                count, kind);
    }
}
