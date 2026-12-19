package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when enough of a village's residents are in good shape, and stay that way
 * (Townstead spec §5.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_healthy_residents",
 *   "minimum_observed": 4,
 *   "minimum_fraction": 0.75,
 *   "hunger_min": 60,
 *   "energy_min": 8,
 *   "hold_ticks": 1200,
 *   "last_known_max_age_days": 0
 * }
 * }</pre>
 *
 * <p>Two safeguards make this honest rather than exploitable. Only <b>loaded</b> villagers can be read
 * live, so {@code minimum_observed} sets a floor on how many the check must actually see — otherwise a
 * player could stand somewhere with one contented villager in range and satisfy "the village is well
 * fed". And residents are visited in a capped, rotating window, so a large village costs a bounded
 * amount of work per second and still gets seen in full over a few passes.
 *
 * <p>{@code last_known_max_age_days} (default {@code 0}, off) additionally lets Townstead's own
 * last-known record stand in for a resident who is <em>not</em> loaded, when that record is no older
 * than the given number of world days -- see {@link TownsteadResidentEvidence} for exactly what is
 * accepted. It widens what the village is judged on; it never lowers {@code minimum_loaded_fraction},
 * which is still measured against loaded residents. Townstead 0.7.x keeps no such record, so there
 * the field changes nothing.
 */
public record TownsteadHealthyResidentsObjective(int minimumObserved, double minimumFraction,
                                                 OptionalInt hungerMin, OptionalInt thirstMin,
                                                 OptionalInt energyMin,
                                                 boolean requireNotCollapsed,
                                                 double minimumLoadedFraction, int holdTicks,
                                                 int lastKnownMaxAgeDays)
        implements PollingObjective, TownsteadObjective {

    /**
     * The shape this objective had before {@code last_known_max_age_days} (1.7.0), kept so an add-on
     * that builds one in code still compiles. No last-known age means only loaded residents are judged.
     */
    public TownsteadHealthyResidentsObjective(int minimumObserved, double minimumFraction,
                                              OptionalInt hungerMin, OptionalInt thirstMin,
                                              OptionalInt energyMin, boolean requireNotCollapsed,
                                              double minimumLoadedFraction, int holdTicks) {
        this(minimumObserved, minimumFraction, hungerMin, thirstMin, energyMin, requireNotCollapsed,
                minimumLoadedFraction, holdTicks, 0);
    }

    private static final int TICKS_PER_SECOND = 20;

    /** The share of the village that must be observable before the hold timer may run (spec 5.7). */
    private static final double DEFAULT_LOADED_FRACTION = 0.50D;

    public static final MapCodec<TownsteadHealthyResidentsObjective> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "minimum_observed", 3)
                            .forGetter(TownsteadHealthyResidentsObjective::minimumObserved),
                    StrictCodecs.strictOptional(Codec.doubleRange(0.0D, 1.0D), "minimum_fraction", 0.75D)
                            .forGetter(TownsteadHealthyResidentsObjective::minimumFraction),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "hunger_min")
                            .forGetter((TownsteadHealthyResidentsObjective o) -> box(o.hungerMin())),
                    StrictCodecs.strictOptional(Codec.intRange(0, 20), "thirst_min")
                            .forGetter((TownsteadHealthyResidentsObjective o) -> box(o.thirstMin())),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "energy_min")
                            .forGetter((TownsteadHealthyResidentsObjective o) -> box(o.energyMin())),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_not_collapsed", true)
                            .forGetter(TownsteadHealthyResidentsObjective::requireNotCollapsed),
                    StrictCodecs.strictOptional(Codec.doubleRange(0.0D, 1.0D), "minimum_loaded_fraction",
                                    DEFAULT_LOADED_FRACTION)
                            .forGetter(TownsteadHealthyResidentsObjective::minimumLoadedFraction),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "hold_ticks", TICKS_PER_SECOND)
                            .forGetter(TownsteadHealthyResidentsObjective::holdTicks),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "last_known_max_age_days", 0)
                            .forGetter(TownsteadHealthyResidentsObjective::lastKnownMaxAgeDays)
            ).apply(instance, (observed, fraction, hunger, thirst, energy, collapsed, loaded, hold, lastKnown) ->
                    new TownsteadHealthyResidentsObjective(observed, fraction, unbox(hunger), unbox(thirst),
                            unbox(energy), collapsed, loaded, hold, lastKnown)));

    private static Optional<Integer> box(OptionalInt value) {
        return value.isPresent() ? Optional.of(value.getAsInt()) : Optional.empty();
    }

    private static OptionalInt unbox(Optional<Integer> value) {
        return value.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_HEALTHY_RESIDENTS;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_VILLAGER, TownsteadCapability.READ_NEEDS);
    }

    /** Every need this check has a threshold on, by its world switch (1.8.2); collapse is an energy reading. */
    @Override
    public Set<String> requiredNeeds() {
        java.util.Set<String> needs = new java.util.LinkedHashSet<>();
        if (hungerMin.isPresent()) {
            needs.add(dev.otectus.mcaquests.compat.TownsteadNeedLevelView.HUNGER);
        }
        if (thirstMin.isPresent()) {
            needs.add(dev.otectus.mcaquests.compat.TownsteadNeedLevelView.THIRST);
        }
        if (energyMin.isPresent() || requireNotCollapsed) {
            needs.add(dev.otectus.mcaquests.compat.TownsteadNeedLevelView.ENERGY);
        }
        return java.util.Set.copyOf(needs);
    }

    @Override
    public int required() {
        return 1 + (holdTicks - 1) / TICKS_PER_SECOND;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return isSatisfied(player, progress) ? required() : (int) (progress.elapsedTicks() / TICKS_PER_SECOND);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.elapsedTicks() >= holdTicks;
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        if (isSatisfied(player, progress)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        // Real time since the last poll rather than one flat second per poll -- see
        // TownsteadObjectives.elapsedSincePoll; polls run every townsteadPollIntervalTicks.
        long previous = progress.lastHoldSample;
        progress.pauseHold();
        ServerLevel villageLevel;
        OptionalInt villageId;
        Optional<TownsteadVillageRef> bound = TownsteadVillageRef.accepted(quest);
        if (bound.isPresent()) {
            TownsteadVillageRef ref = bound.get();
            villageLevel = ref.dimension().equals(level.dimension().location())
                    ? level : ref.level(level.getServer());
            if (villageLevel == null) {
                return false;
            }
            villageId = OptionalInt.of(ref.villageId());
        } else {
            villageLevel = level;
            Entity giver = level.getEntity(quest.villagerUuid());
            villageId = TownsteadResidentEvidence.villageOf(giver);
        }
        if (villageId.isEmpty()) {
            // Unloaded legacy giver or missing village binding: unknown, not a failure.
            return false;
        }
        int vid = villageId.getAsInt();
        List<Entity> residents = TownsteadTargetResolver.residents(villageLevel, vid, level.getGameTime());
        Set<java.util.UUID> rollAll = McaCompat.villageResidentUuids(villageLevel, vid);
        if ((rollAll.isEmpty() && residents.isEmpty())
                || !enoughOfTheVillageIsLoaded(villageLevel, vid, residents, rollAll.size())) {
            // Too little of the village visible to make a claim about it. Not a failure -- pause
            // without resetting elapsed progress until enough of the village loads again.
            return false;
        }

        // Loaded residents are read live. With last_known_max_age_days set, Townstead's last-known
        // record of each unloaded resident on the roll is added when it is fresh enough.
        Set<java.util.UUID> roll = lastKnownMaxAgeDays > 0 ? rollAll : Set.of();
        TownsteadResidentEvidence.Readings readings = TownsteadResidentEvidence.readings(villageLevel,
                vid, residents, roll, lastKnownMaxAgeDays);
        int observed = readings.size();
        if (observed == 0) {
            return false;
        }
        if (observed < minimumObserved) {
            return resetIfRunning(progress);
        }
        int healthy = 0;
        for (TownsteadNeedsView needs : readings.needs()) {
            if (isHealthy(needs)) {
                healthy++;
            }
        }
        if ((double) healthy / observed < minimumFraction) {
            return resetIfRunning(progress);
        }

        progress.lastHoldSample = previous;
        progress.addElapsed(TownsteadObjectives.elapsedSincePoll(progress, level.getGameTime(),
                McaQuestsConfig.COMMON.townsteadPollIntervalTicks.get()));
        return true;
    }

    /**
     * True when enough of the village's <em>roll</em> is observable to make a claim about it (spec 5.7).
     *
     * <p>{@code minimum_observed} alone is not enough. In a village of forty, seeing three contented
     * residents is not evidence that the village is fed -- it is evidence about three people. This
     * measures the loaded residents against MCA's full resident roll, so an unloaded population is
     * never counted as healthy; the hold simply waits.
     *
     * <p>An unreadable roll is treated as satisfied rather than as a permanent block: without MCA's
     * resident list there is no denominator, and refusing to ever run would strand the quest.
     */
    private boolean enoughOfTheVillageIsLoaded(ServerLevel level, int villageId,
                                               List<Entity> observed, int roll) {
        if (minimumLoadedFraction <= 0.0D) {
            return true;
        }
        if (roll <= 0) {
            return true;
        }
        // The resident window is capped per pass, so compare against the true loaded count rather than
        // against the sample this pass happened to draw.
        int loaded = Math.max(observed.size(),
                McaCompat.loadedVillageResidents(level, villageId).size());
        return (double) loaded / roll >= minimumLoadedFraction;
    }

    private boolean isHealthy(TownsteadNeedsView needs) {
        if (requireNotCollapsed && needs.collapsed()) {
            return false;
        }
        if (hungerMin.isPresent() && needs.hunger() < hungerMin.getAsInt()) {
            return false;
        }
        if (thirstMin.isPresent() && needs.thirst() < thirstMin.getAsInt()) {
            return false;
        }
        return energyMin.isEmpty() || needs.energy() >= energyMin.getAsInt();
    }

    private static boolean resetIfRunning(ObjectiveProgress progress) {
        if (progress.elapsedTicks() > 0L) {
            progress.resetElapsed();
            return true;
        }
        return false;
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false; // a hold always takes real time
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.townstead_healthy_residents",
                (int) Math.round(minimumFraction * 100), required());
    }
}
