package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideContext;
import dev.otectus.mcaquests.api.guide.GuideProfile;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.ObjectiveGuideProvider;
import dev.otectus.mcaquests.api.guide.ObservationQuality;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.api.guide.ProgressUnit;
import dev.otectus.mcaquests.api.guide.TargetRole;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjectiveType;
import dev.otectus.mcaquests.quest.objective.VillagerTargeted;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds the {@link ObjectiveGuide} for one objective: the registry of providers, the legacy adapter
 * for objective types that have none, and the steps every guide goes through whoever provides it.
 *
 * <p>Every guide is built the same way, so no objective type can skip a step:
 *
 * <ol>
 *   <li>the provider's static {@link GuideProfile}: verb, unit, instruction, what counts;</li>
 *   <li>the objective's own progress, and whether it is done or cannot be read;</li>
 *   <li>its {@link QuestObjective#guidance} target, which is the hook every objective already had, and
 *       what is known about where when it returns nothing: a search running, deferred, or missed;</li>
 *   <li>the provider's live half;</li>
 *   <li>the pack author's {@link GuidanceMeta}: hints, a suggested source when there is no place yet,
 *       and how much of the place may be revealed.</li>
 * </ol>
 *
 * <p>A provider that throws is caught here, reported once per objective type, and the guide falls
 * back to what the earlier steps established. A broken add-on costs its own detail and nothing else.
 */
public final class ObjectiveGuides {

    private static final Map<ResourceLocation, ObjectiveGuideProvider<?>> PROVIDERS = new ConcurrentHashMap<>();
    /** Objective types whose provider has already been reported as failing, so the log is not flooded. */
    private static final Set<ResourceLocation> REPORTED = ConcurrentHashMap.newKeySet();
    /**
     * Profiles already worked out, per objective instance. A profile depends on the objective alone, and
     * an objective is immutable and shared by every copy of its quest, so each is built once rather than
     * once per pass per player. Keyed by identity, so a lookup does not hash the objective's contents;
     * emptied when the catalogue is reloaded, and when templated copies, which carry objectives of their
     * own, have filled it past {@link #PROFILE_LIMIT}.
     */
    private static final Map<QuestObjective, GuideProfile> PROFILES =
            java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    private static final int PROFILE_LIMIT = 8192;
    private static volatile int profilesGeneration = Integer.MIN_VALUE;

    /** How wide the grid is that a {@link GuidanceMeta.Reveal#REGION} place is rounded to. */
    static final int REGION_GRID = 96;

    private ObjectiveGuides() {
    }

    /** Registers the provider for an objective type. A later registration replaces an earlier one. */
    public static <T extends QuestObjective> void register(QuestObjectiveType<T> type,
                                                           ObjectiveGuideProvider<? super T> provider) {
        if (type == null || provider == null) {
            throw new IllegalArgumentException("an objective guide needs a type and a provider");
        }
        PROVIDERS.put(type.id(), provider);
        PROFILES.clear();
    }

    /** Whether {@code type} has a provider of its own rather than the legacy adapter. */
    public static boolean hasProvider(QuestObjectiveType<?> type) {
        BuiltinGuides.bootstrap();
        return PROVIDERS.containsKey(type.id());
    }

    /**
     * What an objective asks for, from the objective alone: no player, no world.
     *
     * <p>What a missing location falls back to, and what the content tests check for every shipped
     * definition.
     */
    public static GuideProfile profile(QuestObjective objective) {
        BuiltinGuides.bootstrap();
        int generation = dev.otectus.mcaquests.data.QuestRegistry.generation();
        if (generation != profilesGeneration || PROFILES.size() > PROFILE_LIMIT) {
            PROFILES.clear();
            profilesGeneration = generation;
        }
        GuideProfile cached = PROFILES.get(objective);
        if (cached != null) {
            return cached;
        }
        GuideProfile built = computeProfile(objective);
        PROFILES.put(objective, built);
        return built;
    }

    private static GuideProfile computeProfile(QuestObjective objective) {
        ObjectiveGuideProvider<QuestObjective> provider = providerFor(objective);
        if (provider != null) {
            try {
                GuideProfile profile = provider.profile(objective);
                if (profile != null && !profile.instruction().getString().isEmpty()) {
                    return profile;
                }
            } catch (Throwable failure) {
                report(objective, failure);
            }
        }
        return legacyProfile(objective);
    }

    /**
     * The profile of an objective type nobody has explained: its description, and an honest statement
     * that the description is all that is known. It promises nothing about what counts.
     */
    static GuideProfile legacyProfile(QuestObjective objective) {
        return GuideProfile.at(GuideVerb.DO, ProgressUnit.STEPS,
                objective.isEventDriven() ? ProgressKind.ACCUMULATED : ProgressKind.POSSESSION,
                objective.describe(),
                Component.translatable("mcaquests.guide.legacy.counts"));
    }

    @SuppressWarnings("unchecked")
    private static ObjectiveGuideProvider<QuestObjective> providerFor(QuestObjective objective) {
        QuestObjectiveType<?> type = objective.type();
        return type == null ? null : (ObjectiveGuideProvider<QuestObjective>) PROVIDERS.get(type.id());
    }

    /** The stable key of the objective at {@code index}: the authored one, or the type and the index. */
    public static String key(GuidanceMeta meta, int index, QuestObjective objective) {
        return meta.forObjective(index).map(GuidanceMeta.Entry::key).orElseGet(() -> {
            QuestObjectiveType<?> type = objective.type();
            return (type == null ? "objective" : type.id().getPath()) + "#" + index;
        });
    }

    /**
     * What one objective reads at one moment: its count, whether it is done, and why it cannot be read.
     *
     * <p>Taken once per guidance pass by the planner, which needs all three for every objective to
     * choose one, and handed to {@link #build(GuideContext, Reading)} so the guide is not made from a
     * second reading of the same inventory a moment later. A delivery row counts the player's inventory
     * to answer each of them, so reading twice was most of what a delivery's guide cost.
     *
     * @param failure what an objective threw while being read, reported once per type when its guide
     *                is built; the reading then says not done and readable, as {@link #build} always did
     */
    public record Reading(int current, boolean satisfied, Optional<Component> unavailable,
                          @javax.annotation.Nullable RuntimeException failure) {

        /** Reads the objective {@code context} names. Never throws. */
        public static Reading of(GuideContext context) {
            QuestObjective objective = context.objective();
            ObjectiveProgress progress = context.progress();
            int current;
            boolean satisfied;
            RuntimeException failed = null;
            try {
                current = objective.current(context.player(), progress);
                satisfied = objective.isSatisfied(context.player(), progress);
            } catch (RuntimeException failure) {
                failed = failure;
                current = 0;
                satisfied = false;
            }
            Optional<Component> unavailable = Optional.empty();
            if (!satisfied) {
                try {
                    unavailable = objective.unavailableReason(context.player(), context.active(), progress,
                            context.level());
                } catch (RuntimeException failure) {
                    failed = failed == null ? failure : failed;
                }
            }
            return new Reading(current, satisfied, unavailable, failed);
        }

        /** Whether the objective cannot be worked on now: unreadable, or its reading failed. */
        public boolean blocked() {
            return !satisfied && (unavailable.isPresent() || failure != null);
        }
    }

    /** Builds the guide for the objective {@code context} names, reading it first. Never throws. */
    public static ObjectiveGuide build(GuideContext context) {
        return build(context, Reading.of(context));
    }

    /**
     * Builds the guide for the objective {@code context} names from a reading already taken in the same
     * pass. Never throws.
     *
     * <p>The guide's summary is the objective's own description with its people and places resolved,
     * which can mean walking a villager's family tree. Only the detail page and the answers to "Ask
     * about this quest" show it, and both ask with {@link GuideContext#detail()} set; the per-second
     * pass, which shows the next action instead, uses the plain description.
     */
    public static ObjectiveGuide build(GuideContext context, Reading reading) {
        BuiltinGuides.bootstrap();
        QuestObjective objective = context.objective();
        ObjectiveProgress progress = context.progress();
        GuidanceMeta meta = context.definition().guidanceMeta();
        ObjectiveGuideProvider<QuestObjective> provider = providerFor(objective);
        GuideProfile profile = profile(objective);

        ObjectiveGuide.Builder guide = ObjectiveGuide.builder(key(meta, context.index(), objective), context.index())
                .verb(profile.verb())
                .unit(profile.unit(), profile.kind())
                .instruction(profile.instruction())
                .summary(context.detail() ? safeDescribe(context) : objective.describe())
                .observation(ObservationQuality.CURRENT);
        profile.counts().forEach(guide::counts);

        if (reading.failure() != null) {
            report(objective, reading.failure());
        }
        guide.progress(reading.current(), Math.max(0, objective.required()));
        if (reading.satisfied()) {
            return guide.execution(ExecutionStatus.COMPLETE).location(LocationState.NONE).build();
        }

        Optional<Component> unavailable = reading.unavailable();
        if (unavailable.isPresent()) {
            // What it reads cannot be read. Nothing is pointed at: a marker on something that cannot
            // count would be a marker on a hole.
            boolean lost = objective instanceof VillagerTargeted targeted
                    && ObjectiveSupport.boundTargetLost(targeted.targetSelector(), context.active(), progress,
                    context.level()).isPresent();
            return guide.execution(lost ? ExecutionStatus.LOST : ExecutionStatus.UNAVAILABLE)
                    .verb(GuideVerb.WAIT)
                    .observation(ObservationQuality.UNKNOWN)
                    .blocker(unavailable.get())
                    .instruction(Component.translatable(lost ? "mcaquests.guide.lost.how"
                            : "mcaquests.guide.unavailable.how"))
                    .build();
        }

        Optional<GuidanceTarget> target = Optional.empty();
        try {
            target = objective.guidance(context.player(), context.active(), progress, context.level());
        } catch (RuntimeException failure) {
            report(objective, failure);
        }
        applyTarget(guide, target, profile, progress);

        if (provider != null) {
            try {
                provider.enrich(context, objective, guide);
            } catch (Throwable failure) {
                report(objective, failure);
            }
        }
        applyMeta(context, meta, guide, profile);
        return guide.build();
    }

    private static Component safeDescribe(GuideContext context) {
        try {
            return context.objective().describe(context.player(), context.active(), context.progress(),
                    context.level());
        } catch (RuntimeException failure) {
            return context.objective().describe();
        }
    }

    /**
     * Sets the place and what is known about it.
     *
     * <p>An absent target is not one state. A task done anywhere has no place and needs none; a spatial
     * one with none is searching, waiting for the search queue, or has looked and found nothing nearby,
     * and each is said in its own words rather than left as a blank row.
     */
    static void applyTarget(ObjectiveGuide.Builder guide, Optional<GuidanceTarget> target, GuideProfile profile,
                            ObjectiveProgress progress) {
        if (target.isPresent()) {
            GuidanceTarget place = target.get();
            guide.target(place).location(stateOf(place));
            if (place.lastKnown()) {
                guide.observation(ObservationQuality.AGED);
            } else if (place.approximate()) {
                guide.observation(ObservationQuality.CACHED);
            }
            return;
        }
        guide.noTarget();
        Optional<LocateCache.State> search = LocateCache.pending(progress);
        if (search.isPresent()) {
            switch (search.get()) {
                case SEARCHING -> guide.location(LocationState.SEARCHING)
                        .blocker(Component.translatable("mcaquests.guide.search.searching"));
                case DEFERRED, FAILED -> guide.location(LocationState.DEFERRED)
                        .blocker(Component.translatable("mcaquests.guide.search.deferred"));
                default -> guide.location(LocationState.UNKNOWN)
                        .blocker(Component.translatable("mcaquests.guide.search.miss"));
            }
            return;
        }
        guide.location(profile.spatial() ? LocationState.UNKNOWN : LocationState.NONE);
    }

    /** What a target's own flags say about how well its place is known. */
    public static LocationState stateOf(GuidanceTarget target) {
        if (target.kind() == GuidanceKind.INSTRUCTION) {
            return LocationState.UNKNOWN;
        }
        if (target.lastKnown()) {
            return LocationState.LAST_KNOWN;
        }
        if (target.approximate()) {
            return LocationState.APPROXIMATE;
        }
        return target.entityId().isPresent() ? LocationState.LIVE : LocationState.FIXED;
    }

    /**
     * Applies the pack author's guidance: hints, a suggested source when the objective has no place of
     * its own yet, and the reveal level.
     */
    private static void applyMeta(GuideContext context, GuidanceMeta meta, ObjectiveGuide.Builder guide,
                                  GuideProfile profile) {
        Optional<GuidanceMeta.Entry> authored = meta.forObjective(context.index());
        GuidanceMeta.Reveal reveal = effectiveReveal(meta, context.index());
        if (authored.isPresent()) {
            GuidanceMeta.Entry entry = authored.get();
            var resolver = context.active().textResolver(context.player());
            entry.hints().stream().limit(GuidanceMeta.MAX_HINTS)
                    .forEach(hint -> guide.hint(hint.resolve(resolver)));
            if (guide.target().isEmpty() && reveal != GuidanceMeta.Reveal.WITHHELD) {
                for (GuidanceMeta.Source source : entry.sources()) {
                    Optional<GuidanceTarget> suggested = Optional.empty();
                    try {
                        suggested = source.source().guidance(context.player(), context.active(),
                                context.progress(), context.level());
                    } catch (RuntimeException failure) {
                        report(context.objective(), failure);
                    }
                    if (suggested.isPresent()) {
                        applyTarget(guide, suggested, profile, context.progress());
                        guide.role(suggested.get().kind() == GuidanceKind.PORTAL
                                ? TargetRole.TRAVEL_LEG : TargetRole.SUGGESTED_SOURCE);
                        break;
                    }
                }
            }
        }
        applyReveal(guide, reveal);
    }

    /**
     * How much of objective {@code index}'s place may be revealed: what the pack wrote, capped by the
     * server's {@code guidanceMostExplicitReveal}. Personal quests and village projects both answer from
     * here, and so does every outline, so no surface can show more than the guide does.
     */
    public static GuidanceMeta.Reveal effectiveReveal(GuidanceMeta meta, int index) {
        return meta.forObjective(index).map(GuidanceMeta.Entry::reveal).orElse(GuidanceMeta.Reveal.STANDARD)
                .cappedBy(mostExplicitReveal());
    }

    /**
     * Applies a reveal level to a guide's place. Withheld sends no place at all; region sends one rounded
     * to a wide grid with no entity to follow. A guide with no place is left as it is.
     */
    public static void applyReveal(ObjectiveGuide.Builder guide, GuidanceMeta.Reveal reveal) {
        if (guide.target().isEmpty()) {
            return;
        }
        if (reveal == GuidanceMeta.Reveal.WITHHELD) {
            // Not sent at all. A client preset cannot ask for what the server never put on the wire.
            guide.noTarget().location(LocationState.WITHHELD).role(TargetRole.SEARCH_REGION);
        } else if (reveal == GuidanceMeta.Reveal.REGION) {
            GuidanceTarget exact = guide.target().get();
            if (exact.kind() != GuidanceKind.INSTRUCTION) {
                guide.target(coarse(exact)).location(LocationState.APPROXIMATE).role(TargetRole.SEARCH_REGION);
            }
        }
    }

    /**
     * A place rounded to a wide grid and stripped of anything that would let a client follow it: no
     * entity id, an approximate flag, and an arrival radius as wide as the rounding.
     */
    static GuidanceTarget coarse(GuidanceTarget exact) {
        BlockPos pos = exact.pos();
        BlockPos rounded = new BlockPos(Math.floorDiv(pos.getX(), REGION_GRID) * REGION_GRID + REGION_GRID / 2,
                pos.getY(), Math.floorDiv(pos.getZ(), REGION_GRID) * REGION_GRID + REGION_GRID / 2);
        return new GuidanceTarget(exact.kind() == GuidanceKind.VILLAGER ? GuidanceKind.LOCATION : exact.kind(),
                java.util.OptionalInt.empty(), rounded, exact.dimension(), exact.label(), REGION_GRID, true,
                exact.lastKnown(), 0.0F, true);
    }

    public static GuidanceMeta.Reveal mostExplicitReveal() {
        try {
            return McaQuestsConfig.COMMON.guidanceMostExplicitReveal.get();
        } catch (RuntimeException noConfig) {
            return GuidanceMeta.Reveal.STANDARD; // a unit test: the shipped default
        }
    }

    private static void report(QuestObjective objective, Throwable failure) {
        QuestObjectiveType<?> type = objective.type();
        ResourceLocation id = type == null ? ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "unknown") : type.id();
        if (REPORTED.add(id)) {
            McaQuests.LOGGER.warn("[MCA: Quests] the guide for objective type '{}' failed; its basic "
                    + "description is shown instead. Reported once per type.", id, failure);
        }
    }

    /** Test seam: forgets which types have been reported. */
    static void resetReports() {
        REPORTED.clear();
    }
}
