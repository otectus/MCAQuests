package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadNeedLevelView;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.compat.McaCompat;
import net.minecraft.network.chat.Component;
import java.util.Optional;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadQuery;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Collections;
import java.util.Set;

/** Shared plumbing for the Townstead objective types. */
final class TownsteadObjectives {

    private TownsteadObjectives() {
    }

    /**
     * Exactly the capabilities a query needs — <b>derived from its path, not just its source</b>.
     *
     * <p>Precision matters here. If every villager query claimed {@code READ_VILLAGER} alone, a
     * Townstead release that moved its needs accessors would leave hunger quests polling a snapshot
     * whose needs are all zero and completing on garbage. If instead every villager query claimed all
     * of needs, schedule and profession, one missing accessor would suspend quests that never touched
     * it. Reading the first path segment costs nothing and gets both cases right.
     */
    static Set<TownsteadCapability> capabilitiesFor(TownsteadQuery query) {
        EnumSet<TownsteadCapability> needed = EnumSet.noneOf(TownsteadCapability.class);
        switch (query.source()) {
            case CALENDAR -> needed.add(TownsteadCapability.READ_CALENDAR);
            case BUILDING -> needed.add(TownsteadCapability.READ_BUILDING);
            case SPIRIT -> needed.add(TownsteadCapability.READ_SPIRIT);
            case GENE -> needed.add(TownsteadCapability.READ_GENE);
            case HANGOUT -> needed.add(TownsteadCapability.READ_HANGOUTS);
            case ROOT -> {
                needed.add(TownsteadCapability.READ_VILLAGER); // the root id comes off the villager
                needed.add(TownsteadCapability.READ_ROOT);
            }
            case VILLAGER -> {
                needed.add(TownsteadCapability.READ_VILLAGER);
                String head = query.path().isEmpty() ? "" : query.path().get(0);
                if (head.equals("needs")) {
                    needed.add(TownsteadCapability.READ_NEEDS);
                } else if (head.equals("schedule")) {
                    needed.add(TownsteadCapability.READ_SCHEDULE);
                } else if (head.startsWith("profession")) {
                    needed.add(TownsteadCapability.READ_PROFESSION);
                }
            }
        }
        return Collections.unmodifiableSet(needed);
    }

    /**
     * The Townstead systems a query's reading stops meaning anything without (1.8.2): a spirit read needs the
     * {@code spirit} system, a calendar read the {@code calendar}, a schedule read {@code shifts}, a profession
     * read {@code careers} and a root or gene read {@code roots}. With the system off Townstead keeps the old
     * value but nothing moves it, so a hold or change objective on it could never finish.
     */
    static Set<String> systemsFor(TownsteadQuery query) {
        return switch (query.source()) {
            case CALENDAR -> Set.of(TownsteadFeatureAvailability.CALENDAR);
            case SPIRIT -> Set.of(TownsteadFeatureAvailability.SPIRIT);
            case ROOT, GENE -> Set.of(TownsteadFeatureAvailability.ROOTS);
            case BUILDING -> Set.of();
            case HANGOUT -> Set.of(TownsteadFeatureAvailability.HANGOUTS);
            case VILLAGER -> {
                String head = query.path().isEmpty() ? "" : query.path().get(0);
                if (head.equals("schedule")) {
                    yield Set.of(TownsteadFeatureAvailability.SHIFTS);
                }
                yield head.startsWith("profession") ? Set.of(TownsteadFeatureAvailability.CAREERS) : Set.of();
            }
        };
    }

    /**
     * The need whose world switch a {@code needs.*} reading depends on (1.8.2). Saturation travels with
     * hunger, quenched with thirst, fatigue and collapse with energy; {@code needs.gated} is about thirst.
     */
    static Set<String> needsFor(TownsteadQuery query) {
        if (query.source() != TownsteadQuery.Source.VILLAGER || query.path().size() < 2
                || !query.path().get(0).equals("needs")) {
            return Set.of();
        }
        return switch (query.path().get(1)) {
            case "hunger", "saturation", "hungerExhaustion" -> Set.of(TownsteadNeedLevelView.HUNGER);
            // needs.gated is itself the question "is thirst simulated", so it depends on no switch.
            case "thirst", "quenched", "thirstExhaustion" -> Set.of(TownsteadNeedLevelView.THIRST);
            case "fatigue", "energy", "collapsed" -> Set.of(TownsteadNeedLevelView.ENERGY);
            case "temperature", "bodyTemperature" -> Set.of(TownsteadNeedLevelView.TEMPERATURE);
            case "levels" -> query.path().size() >= 3
                    ? TownsteadNeedLevelView.canonicalNeed(query.path().get(2)).map(Set::of).orElse(Set.of())
                    : Set.of();
            default -> Set.of();
        };
    }

    /**
     * A need this objective reads that Townstead is not simulating for its subject (1.8.2): thirst without a
     * thirst mod, temperature without a temperature mod, a need switched off. Such a reading never moves, so the
     * objective pauses with the reason instead of waiting forever; empty when the subject is not loaded, when
     * structured needs cannot be read, or when every need it reads is simulated.
     */
    static Optional<Component> needNotSimulated(Set<String> needs, @Nullable Entity subject) {
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (needs.isEmpty() || subject == null || !bridge.has(TownsteadCapability.READ_NEED_LEVELS)) {
            return Optional.empty();
        }
        Optional<TownsteadNeedsView> view = bridge.needs(subject);
        if (view.isEmpty()) {
            return Optional.empty();
        }
        for (String need : needs) {
            Optional<TownsteadNeedLevelView> level = view.get().level(need);
            if (level.isPresent() && !level.get().enabled()) {
                return Optional.of(Component.translatable("mcaquests.objective.townstead.need_not_simulated",
                        TownsteadFeatureAvailability.needName(need), McaCompat.getVillagerDisplayName(subject)));
            }
        }
        return Optional.empty();
    }

    /** Scratch key holding the game time a hold objective was last polled. */
    private static final String K_POLL_AT = "poll_at";

    /**
     * How much time a hold objective may credit for this poll, and stamps the clock for the next one.
     *
     * <p>The hold objectives used to credit a flat twenty ticks per poll, which is only the truth while
     * {@code townsteadPollIntervalTicks} is at its default of twenty. At the top of its range a
     * thirty-second hold wanted thirty real minutes, and {@code reset_on_false} made it near-unfinishable.
     * Measuring the gap is what {@code schedule_streak} already did.
     *
     * <p>The first poll credits one interval rather than nothing, so a hold starts moving immediately, and
     * the gap is capped at four intervals so a server that skipped ticks — or a world rolled back — cannot
     * hand over a hold for free.
     */
    static long elapsedSincePoll(ObjectiveProgress progress, long now, int intervalTicks) {
        long interval = Math.max(1L, intervalTicks);
        CompoundTag extra = progress.extra();
        boolean first = !extra.contains(K_POLL_AT);
        long since = first ? interval : Math.min(Math.max(0L, now - extra.getLong(K_POLL_AT)), interval * 4L);
        extra.putLong(K_POLL_AT, now);
        return since;
    }

    /**
     * The villager a query is about, once its quest is active. Returns {@code null} for a global source
     * (nothing to resolve) and for a target that cannot be found, which the caller turns into the
     * query's {@code missing} answer rather than into a comparison against a default.
     */
    @Nullable
    static Entity subjectEntity(TownsteadQuery query, ServerPlayer player, ActiveQuest quest,
                                ObjectiveProgress progress, ServerLevel level) {
        if (query.source().isGlobal()) {
            return null;
        }
        return TownsteadTargetResolver
                .resolveForObjective(query.target(), player, quest, progress, level)
                .orElse(null);
    }
}
