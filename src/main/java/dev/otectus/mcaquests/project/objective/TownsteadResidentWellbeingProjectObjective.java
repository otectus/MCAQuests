package dev.otectus.mcaquests.project.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.quest.objective.TownsteadResidentEvidence;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;

import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A project phase that finishes when the village has been well for long enough (Townstead spec 5.4).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_resident_wellbeing_project",
 *   "minimum_observed": 5, "minimum_fraction": 0.8, "hunger_min": 60, "hold_ticks": 6000,
 *   "last_known_max_age_days": 0 }
 * }</pre>
 *
 * <p>The hold runs in project time, not player time: it accrues once per sweep however many players
 * are online, so a busy server does not finish this five times faster than a quiet one.
 *
 * <p>{@code last_known_max_age_days} works as on the personal objective: off by default, and when
 * set it adds Townstead's fresh-enough last-known record of each unloaded resident to what the
 * village is judged on, without touching the loaded-fraction gate. See
 * {@link TownsteadResidentEvidence}.
 */
public record TownsteadResidentWellbeingProjectObjective(int minimumObserved, double minimumFraction,
                                                         OptionalInt hungerMin, OptionalInt thirstMin,
                                                         OptionalInt energyMin,
                                                         boolean requireNotCollapsed,
                                                         double minimumLoadedFraction,
                                                         int holdTicks,
                                                         int lastKnownMaxAgeDays)
        implements TownsteadProjectObjective {

    /**
     * The shape this objective had before {@code last_known_max_age_days} (1.7.0), kept so an add-on
     * that builds one in code still compiles. No last-known age means what it always meant: only loaded
     * residents are judged.
     */
    public TownsteadResidentWellbeingProjectObjective(int minimumObserved, double minimumFraction,
                                                      OptionalInt hungerMin, OptionalInt thirstMin,
                                                      OptionalInt energyMin, boolean requireNotCollapsed,
                                                      double minimumLoadedFraction, int holdTicks) {
        this(minimumObserved, minimumFraction, hungerMin, thirstMin, energyMin, requireNotCollapsed,
                minimumLoadedFraction, holdTicks, 0);
    }

    private static final String K_HELD = "townstead_held_ticks";

    /** Spec 5.7. Matches the personal objective, so the two cannot disagree about the same village. */
    private static final double DEFAULT_LOADED_FRACTION = 0.50D;

    public static final MapCodec<TownsteadResidentWellbeingProjectObjective> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "minimum_observed", 3)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::minimumObserved),
                    StrictCodecs.strictOptional(Codec.doubleRange(0.0D, 1.0D), "minimum_fraction", 0.75D)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::minimumFraction),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "hunger_min")
                            .forGetter((TownsteadResidentWellbeingProjectObjective o) -> box(o.hungerMin())),
                    StrictCodecs.strictOptional(Codec.intRange(0, 20), "thirst_min")
                            .forGetter((TownsteadResidentWellbeingProjectObjective o) -> box(o.thirstMin())),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "energy_min")
                            .forGetter((TownsteadResidentWellbeingProjectObjective o) -> box(o.energyMin())),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_not_collapsed", true)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::requireNotCollapsed),
                    StrictCodecs.strictOptional(Codec.doubleRange(0.0D, 1.0D), "minimum_loaded_fraction",
                                    DEFAULT_LOADED_FRACTION)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::minimumLoadedFraction),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "hold_ticks", 1200)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::holdTicks),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "last_known_max_age_days", 0)
                            .forGetter(TownsteadResidentWellbeingProjectObjective::lastKnownMaxAgeDays)
            ).apply(instance, (observed, fraction, hunger, thirst, energy, collapsed, loaded, hold, lastKnown) ->
                    new TownsteadResidentWellbeingProjectObjective(observed, fraction, unbox(hunger),
                            unbox(thirst), unbox(energy), collapsed, loaded, hold, lastKnown)));

    private static Optional<Integer> box(OptionalInt value) {
        return value.isPresent() ? Optional.of(value.getAsInt()) : Optional.empty();
    }

    private static OptionalInt unbox(Optional<Integer> value) {
        return value.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    @Override
    public ProjectObjectiveType<?> type() {
        return ProjectObjectiveTypes.TOWNSTEAD_RESIDENT_WELLBEING;
    }

    @Override
    public int required() {
        return Math.max(1, holdTicks / 20);
    }

    @Override
    public java.util.Set<TownsteadCapability> requiredCapabilities() {
        return java.util.Set.of(TownsteadCapability.READ_NEEDS);
    }

    /** Every need this check has a threshold on, by its world switch (1.8.2); collapse is an energy reading. */
    @Override
    public java.util.Set<String> requiredNeeds() {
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
    public boolean poll(MinecraftServer server, ServerLevel level, ProjectDefinition definition,
                        ProjectState state, SharedObjectiveProgress progress) {
        OptionalInt village = state.villageId();
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (village.isEmpty() || !bridge.has(TownsteadCapability.READ_NEEDS)) {
            return false;
        }
        List<Entity> residents = McaCompat.loadedVillageResidents(level, village.getAsInt());
        java.util.Set<java.util.UUID> rollAll = McaCompat.villageResidentUuids(level, village.getAsInt());
        if ((rollAll.isEmpty() && residents.isEmpty())
                || !enoughOfTheVillageIsLoaded(residents.size(), rollAll.size())) {
            // Unloaded population: pause without resetting elapsed hold progress until reloaded.
            return false;
        }
        java.util.Set<java.util.UUID> roll = lastKnownMaxAgeDays > 0 ? rollAll : java.util.Set.of();
        TownsteadResidentEvidence.Readings readings = TownsteadResidentEvidence.readings(level, village.getAsInt(),
                residents, roll, lastKnownMaxAgeDays);
        int observed = readings.size();
        if (observed == 0) {
            return false;
        }
        int well = 0;
        for (TownsteadNeedsView needs : readings.needs()) {
            if (isWell(needs)) {
                well++;
            }
        }
        if (observed < minimumObserved || (double) well / observed < minimumFraction) {
            return reset(progress);
        }

        int interval = dev.otectus.mcaquests.McaQuestsConfig.COMMON.townsteadProjectPollIntervalTicks.get();
        long held = progress.extra().getLong(K_HELD) + interval;
        progress.extra().putLong(K_HELD, held);
        int seconds = Math.min(required(), (int) (held / 20));
        if (seconds == progress.count()) {
            return false;
        }
        progress.setCount(seconds);
        return true;
    }

    /**
     * True when enough of the village's roll is observable to make a claim about it (spec 5.7).
     * An unreadable roll counts as satisfied: with no denominator there is nothing to compare, and
     * refusing to ever run would strand the phase.
     */
    private boolean enoughOfTheVillageIsLoaded(int loaded, int roll) {
        if (minimumLoadedFraction <= 0.0D) {
            return true;
        }
        return roll <= 0 || (double) loaded / roll >= minimumLoadedFraction;
    }

    private boolean isWell(TownsteadNeedsView needs) {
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

    private static boolean reset(SharedObjectiveProgress progress) {
        if (progress.extra().getLong(K_HELD) == 0L && progress.count() == 0) {
            return false;
        }
        progress.extra().putLong(K_HELD, 0L);
        progress.setCount(0);
        return true;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.project.objective.townstead_wellbeing",
                (int) Math.round(minimumFraction * 100), required());
    }
}
