package dev.otectus.mcaquests.project;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.ObservationQuality;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.api.guide.ProgressUnit;
import dev.otectus.mcaquests.api.guide.TargetRole;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.UnavailableContent;
import dev.otectus.mcaquests.project.data.ProjectRegistry;
import dev.otectus.mcaquests.project.objective.DonateItemObjective;
import dev.otectus.mcaquests.project.objective.ProjectKillObjective;
import dev.otectus.mcaquests.project.objective.ProjectObjective;
import dev.otectus.mcaquests.project.objective.ProjectObjectiveContext;
import dev.otectus.mcaquests.project.objective.ProjectObjectiveStatus;
import dev.otectus.mcaquests.project.objective.ProjectPlaceBlockObjective;
import dev.otectus.mcaquests.project.objective.ProjectTalkObjective;
import dev.otectus.mcaquests.project.scope.ScopeGeometry;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceMeta;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.guidance.TaskGuide;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The next action for each village project a player takes part in (1.9.0), in the same shape a
 * personal quest's is, so a project can be followed, focused and inspected from the same places.
 *
 * <p>A project is the village's, not the player's. Following one assigns nothing to anybody; its
 * numbers are the shared total, with the player's own contribution and remaining allowance said
 * separately. The identity of a guide is the project <em>instance</em>, its scope and its current
 * phase: two villages restoring libraries are two tasks, and a guide for a phase that has since
 * advanced no longer matches anything.
 *
 * <p>What counts comes from the same code that credits it: {@link ProjectObjective#status} and
 * {@link ProjectObjective#explain} for every type, {@link ProjectManager#geometry} for the area, and
 * for conversations the profession match and residency test {@link ProjectManager#onProjectTalk}
 * applies. A villager shown as eligible is one who will count.
 */
public final class ProjectGuides {

    private ProjectGuides() {
    }

    /**
     * One project's answer.
     *
     * @param villager the villager to outline: the next person to talk to, or the sponsor to donate to
     */
    public record Plan(TaskGuide task, List<ObjectiveGuide> objectives, Optional<LivingEntity> villager,
                       List<Component> notes) {
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(key, args);
    }

    /**
     * Plans every project {@code player} takes part in.
     *
     * @param selectedKey   the followed project's instance key, or empty
     * @param selectedObjective the objective key followed within it, or empty
     * @param detailKey     the instance whose detail page is open, or empty
     */
    public static List<Plan> plans(ServerPlayer player, String selectedKey, String selectedObjective,
                                   String detailKey) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return List.of();
        }
        List<Plan> plans = new ArrayList<>();
        for (ProjectState state : ProjectManager.participating(player)) {
            String key = state.key().asString();
            try {
                plans.add(plan(server, player, state, key.equals(selectedKey) ? selectedObjective : "",
                        key.equals(detailKey)));
            } catch (RuntimeException failure) {
                // One project's guide failing must not take the others, or the quests, down with it.
                dev.otectus.mcaquests.McaQuests.LOGGER.debug("[MCA: Quests] could not guide project {}",
                        state.projectId(), failure);
            }
        }
        return plans;
    }

    private static Plan plan(MinecraftServer server, ServerPlayer player, ProjectState state,
                             String selectedObjective, boolean detail) {
        String instanceKey = state.key().asString();
        Optional<ProjectDefinition> loaded = ProjectRegistry.get(state.projectId());
        if (loaded.isEmpty() || state.currentPhase() < 0 || state.currentPhase() >= loaded.get().phaseCount()) {
            Component title = UnavailableContent.get(UnavailableContent.Kind.PROJECT, state.projectId())
                    .map(missing -> missing.title()).orElse(Component.literal(state.projectId().toString()));
            Component why = UnavailableContent.get(UnavailableContent.Kind.PROJECT, state.projectId())
                    .map(missing -> missing.why().reason())
                    .orElseGet(() -> t("mcaquests.guide.paused.definition_missing"));
            return new Plan(TaskGuide.state(TaskGuide.Kind.PROJECT, instanceKey, state.projectId(),
                    TaskGuide.NO_VILLAGER, title, GuideVerb.PAUSED, ExecutionStatus.PAUSED, LocationState.NONE,
                    why, Optional.of(t("mcaquests.guide.paused.kept")), Optional.empty(), false),
                    List.of(), Optional.empty(), List.of(why));
        }
        ProjectDefinition def = loaded.get();
        Component title = def.displayTitle();
        ServerLevel level = ProjectManager.levelOf(server, state);
        List<Component> notes = new ArrayList<>();
        Optional<Component> paused = ProjectManager.villageGone(server, state)
                ? Optional.of(t("mcaquests.project.paused.village_gone"))
                : ProjectDrift.drifted(state, def)
                ? Optional.of(t("mcaquests.project.paused.definition_changed"))
                : Optional.empty();
        if (paused.isPresent() || level == null) {
            Component why = paused.orElseGet(() -> t("mcaquests.guide.project.dimension_unloaded"));
            notes.add(why);
            return new Plan(TaskGuide.state(TaskGuide.Kind.PROJECT, instanceKey, state.projectId(),
                    TaskGuide.NO_VILLAGER, title, GuideVerb.PAUSED, ExecutionStatus.PAUSED, LocationState.NONE,
                    why, Optional.of(t("mcaquests.guide.paused.kept")), Optional.empty(), false),
                    List.of(), Optional.empty(), notes);
        }
        ProjectPhase phase = def.phase(state.currentPhase());
        GuidanceMeta meta = usable(phase);
        int count = Math.min(phase.objectives().size(), state.progressCount());
        ObjectiveGuide[] guides = new ObjectiveGuide[count];
        LivingEntity[] villagers = new LivingEntity[count];
        int chosen = -1;
        int selected = -1;
        for (int i = 0; i < count; i++) {
            guides[i] = guide(server, level, player, def, state, phase, meta, i, villagers);
            if (!selectedObjective.isEmpty() && guides[i].key().equals(selectedObjective) && !guides[i].complete()) {
                selected = i;
            }
        }
        if (selected >= 0) {
            chosen = selected;
        } else {
            List<Integer> order = dev.otectus.mcaquests.quest.guidance.GuidancePlanner.order(meta, count);
            if (!meta.navigationOrder().isEmpty()) {
                // The phase said which comes first; it is taken at its word, as a quest's order is.
                for (int i : order) {
                    if (chosen < 0 && !guides[i].complete() && guides[i].execution() != ExecutionStatus.UNAVAILABLE
                            && guides[i].execution() != ExecutionStatus.LOST) {
                        chosen = i;
                    }
                }
            }
            for (int i : order) {
                if (chosen < 0 && guides[i].actionable()) {
                    chosen = i;
                }
            }
            for (int i : order) {
                if (chosen < 0 && !guides[i].complete()) {
                    chosen = i;
                }
            }
        }
        List<ObjectiveGuide> listed = new ArrayList<>(count);
        for (ObjectiveGuide guide : guides) {
            listed.add(guide);
        }
        notes.add(t("mcaquests.guide.project.shared"));
        if (chosen < 0) {
            // Every objective of the phase is met; the phase advances on the next project poll.
            return new Plan(TaskGuide.state(TaskGuide.Kind.PROJECT, instanceKey, state.projectId(),
                    TaskGuide.NO_VILLAGER, title, GuideVerb.WAIT, ExecutionStatus.WAITING, LocationState.NONE,
                    t("mcaquests.guide.project.phase_done"), Optional.empty(), Optional.empty(), false),
                    detail ? listed : List.of(), Optional.empty(), notes);
        }
        TaskGuide task = TaskGuide.of(TaskGuide.Kind.PROJECT, instanceKey, state.projectId(),
                TaskGuide.NO_VILLAGER, title, guides[chosen]);
        return new Plan(task, detail ? listed : List.of(guides[chosen]),
                Optional.ofNullable(villagers[chosen]), notes);
    }

    /** A phase's guidance block when it can be applied safely; the load-time warning explained any other. */
    private static GuidanceMeta usable(ProjectPhase phase) {
        if (phase.guidance().isEmpty()) {
            return GuidanceMeta.NONE;
        }
        List<String> errors = new ArrayList<>();
        phase.guidance().get().validate("", phase.objectives().size(), errors, new ArrayList<>());
        return errors.isEmpty() ? phase.guidance().get() : GuidanceMeta.NONE;
    }

    private static ObjectiveGuide guide(MinecraftServer server, ServerLevel level, ServerPlayer player,
                                        ProjectDefinition def, ProjectState state, ProjectPhase phase,
                                        GuidanceMeta meta, int index, LivingEntity[] villagers) {
        ProjectObjective objective = phase.objectives().get(index);
        SharedObjectiveProgress progress = state.progress(index);
        ProjectObjectiveContext context = new ProjectObjectiveContext(server, level, def, state,
                state.currentPhase(), index, progress, player);
        String key = phase.keyOr(state.currentPhase()) + ":" + meta.forObjective(index)
                .map(GuidanceMeta.Entry::key).orElse(objective.type().id().getPath() + "#" + index);
        int required = objective.requiredFor(progress);
        int current = objective.current(progress);
        int mine = progress.contributionOf(player.getUUID());
        ObjectiveGuide.Builder guide = ObjectiveGuide.builder(key, index)
                .summary(objective.describe())
                .progress(current, required)
                .observation(ObservationQuality.CURRENT);
        ProjectObjectiveStatus status;
        try {
            status = objective.status(context);
            objective.explain(context).forEach(guide::counts);
        } catch (RuntimeException failure) {
            status = objective.isSatisfied(progress) ? ProjectObjectiveStatus.SATISFIED
                    : ProjectObjectiveStatus.IN_PROGRESS;
        }
        guide.execution(switch (status) {
            case SATISFIED -> ExecutionStatus.COMPLETE;
            case BLOCKED -> ExecutionStatus.BLOCKED;
            case UNAVAILABLE -> ExecutionStatus.UNAVAILABLE;
            case UNOBSERVED -> ExecutionStatus.WAITING;
            default -> ExecutionStatus.ACTIONABLE;
        });
        if (status == ProjectObjectiveStatus.UNOBSERVED) {
            guide.observation(ObservationQuality.UNKNOWN).blocker(t("mcaquests.guide.project.unobserved"));
        }
        // Three numbers that are easy to confuse, said apart: the village's, yours, and what you may still add.
        guide.supply(t("mcaquests.guide.project.village_progress", current, required));
        if (mine > 0) {
            guide.supply(t("mcaquests.guide.project.your_contribution", mine));
        }
        int cap = ProjectManager.contributionCap(objective);
        if (cap > 0 && (objective.isContribution() || objective.isEventDriven())) {
            guide.supply(t("mcaquests.guide.project.allowance", Math.max(0, cap - mine), cap));
        }
        meta.forObjective(index).ifPresent(entry -> entry.hints().stream().limit(GuidanceMeta.MAX_HINTS)
                .forEach(hint -> guide.hint(hint.resolve())));

        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, state.anchorDimension());
        boolean done = status == ProjectObjectiveStatus.SATISFIED;
        if (objective instanceof DonateItemObjective donate) {
            guide.verb(GuideVerb.DONATE).unit(ProgressUnit.ITEMS, ProgressKind.SHARED)
                    .instruction(t("mcaquests.guide.project.donate.how", donate.target().describe()));
            if (!done) {
                Entity sponsor = ProjectManager.resolveSponsor(server, state);
                if (sponsor instanceof LivingEntity living) {
                    villagers[index] = living;
                    guide.target(GuidanceTarget.ofEntity(living, GuidanceKind.VILLAGER,
                            McaCompat.getVillagerDisplayName(living))).location(LocationState.LIVE)
                            .role(TargetRole.ACTION_TARGET);
                    guide.person(t("mcaquests.guide.project.sponsor", McaCompat.getVillagerDisplayName(living)));
                } else {
                    scopeTarget(guide, level, state, dimension, 0, TargetRole.APPROACH);
                    guide.blocker(t("mcaquests.guide.project.sponsor_away"));
                }
                if (cap > 0 && mine >= cap) {
                    guide.execution(ExecutionStatus.BLOCKED).blocker(t("mcaquests.guide.project.capped"));
                }
            }
        } else if (objective instanceof ProjectPlaceBlockObjective place) {
            guide.verb(GuideVerb.BUILD).unit(ProgressUnit.PLACEMENTS, ProgressKind.SHARED)
                    .instruction(t("mcaquests.guide.project.place.how", place.target().describe()));
            if (!done) {
                scopeTarget(guide, level, state, dimension, place.borderMargin(), TargetRole.SUCCESS_REGION);
            }
        } else if (objective instanceof ProjectKillObjective kill) {
            guide.verb(GuideVerb.DEFEND).unit(ProgressUnit.DEFEATS, ProgressKind.SHARED)
                    .instruction(t("mcaquests.guide.project.kill.how", kill.target().describe()));
            if (!done) {
                scopeTarget(guide, level, state, dimension, kill.borderMargin(), TargetRole.SUCCESS_REGION);
            }
        } else if (objective instanceof ProjectTalkObjective talk) {
            guide.verb(GuideVerb.TALK).unit(ProgressUnit.PEOPLE, ProgressKind.SHARED);
            if (!done) {
                villagers[index] = talk(guide, level, player, state, dimension, talk, progress, current, required);
            } else {
                guide.instruction(t("mcaquests.guide.project.talk.how", required, DisplayNames.name(talk.profession())));
            }
        } else {
            // A Townstead condition of the village: observed, not performed.
            guide.verb(GuideVerb.HELP).unit(ProgressUnit.STEPS, ProgressKind.SHARED)
                    .instruction(t("mcaquests.guide.project.condition.how", objective.describe()));
            if (!done) {
                scopeTarget(guide, level, state, dimension, 0, TargetRole.SUCCESS_REGION);
            }
        }
        GuidanceMeta.Reveal reveal = dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.effectiveReveal(meta, index);
        if (!done && reveal != GuidanceMeta.Reveal.STANDARD) {
            // The phase's guidance block keeps this place back, or blurs it: the same rule personal
            // quests follow, so nothing exact is sent and nobody is outlined.
            villagers[index] = null;
            dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.applyReveal(guide, reveal);
        }
        if (done) {
            guide.noTarget().location(LocationState.NONE);
        }
        return guide.build();
    }

    /**
     * The roster for a conversation objective: who has counted, who nearby still can, and the next one.
     *
     * @return the next eligible villager, to outline, or null when none is loaded nearby
     */
    private static LivingEntity talk(ObjectiveGuide.Builder guide, ServerLevel level, ServerPlayer player,
                                     ProjectState state, ResourceKey<Level> dimension, ProjectTalkObjective talk,
                                     SharedObjectiveProgress progress, int current, int required) {
        Component profession = DisplayNames.name(talk.profession());
        guide.person(t("mcaquests.guide.people.counted", current, required, profession));
        List<LivingEntity> eligible = new ArrayList<>();
        if (player.level() == level) {
            eligible = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(64.0D),
                    entity -> entity.isAlive() && McaCompat.isMcaVillager(entity)
                            && !progress.hasTalkedTo(entity.getUUID())
                            && talk.matches(McaCompat.getProfessionId(entity).orElse(null))
                            && counts(level, state, entity));
            eligible.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)));
        }
        if (!eligible.isEmpty()) {
            MutableComponent names = Component.empty();
            for (int i = 0; i < Math.min(4, eligible.size()); i++) {
                if (i > 0) {
                    names.append(Component.literal(", "));
                }
                names.append(McaCompat.getVillagerDisplayName(eligible.get(i)));
            }
            guide.person(t("mcaquests.guide.people.eligible", names));
            LivingEntity next = eligible.get(0);
            Component name = McaCompat.getVillagerDisplayName(next);
            guide.target(GuidanceTarget.ofEntity(next, GuidanceKind.VILLAGER, name)).location(LocationState.LIVE)
                    .role(TargetRole.ACTION_TARGET)
                    .instruction(t("mcaquests.guide.talk.next", name, current, required));
            return next;
        }
        // Nobody eligible is loaded nearby. Said as that and no more: the count is not lowered, the
        // scope is not widened, and nobody who already counted is offered again.
        guide.instruction(t("mcaquests.guide.talk.find_another", profession))
                .blocker(t("mcaquests.guide.blocker.no_candidate", profession, current, required));
        scopeTarget(guide, level, state, dimension, ProjectManager.talkMargin(), TargetRole.APPROACH);
        return null;
    }

    /** The residency test a project conversation is credited by: a resident, or inside the village's reach. */
    private static boolean counts(ServerLevel level, ProjectState state, Entity villager) {
        OptionalInt home = McaCompat.getHomeVillageId(villager);
        return ProjectManager.talkCounts(state, home,
                new ProjectManager.EventSite(level, state, villager.blockPosition()));
    }

    /** Points a guide at the project's scope, drawn where its geometry is anchored. */
    private static void scopeTarget(ObjectiveGuide.Builder guide, ServerLevel level, ProjectState state,
                                    ResourceKey<Level> dimension, int margin, TargetRole role) {
        ScopeGeometry geometry = ProjectManager.geometry(level, state, margin);
        Component name = (state.villageId().isPresent()
                ? McaCompat.villageName(level, state.villageId().getAsInt()) : Optional.<String>empty())
                .<Component>map(Component::literal)
                .orElseGet(() -> t("mcaquests.project.help.this_village"));
        int reach = Math.max(16, geometry.radius() + geometry.margin());
        GuidanceTarget target = new GuidanceTarget(GuidanceKind.VILLAGE, java.util.OptionalInt.empty(),
                geometry.anchor(), dimension, name, reach, !geometry.exact(), false, 0.0F, true);
        guide.target(target).role(role)
                .location(geometry.exact() ? LocationState.FIXED : LocationState.APPROXIMATE);
    }

    // ---------------------------------------------------------------------------------- Action Lens

    /**
     * What a villager or creature is to the projects {@code player} takes part in: somebody whose
     * conversation would count, somebody who already counted, or a threat whose defeat would.
     */
    public static dev.otectus.mcaquests.quest.guidance.ActionLens.Result inspectEntity(
            ServerPlayer player, ServerLevel level, Entity target) {
        var best = dev.otectus.mcaquests.quest.guidance.ActionLens.Result.UNRELATED;
        MinecraftServer server = player.getServer();
        if (server == null) {
            return best;
        }
        for (ProjectState state : ProjectManager.participating(player)) {
            ProjectDefinition def = ProjectRegistry.get(state.projectId()).orElse(null);
            if (def == null || state.currentPhase() < 0 || state.currentPhase() >= def.phaseCount()
                    || ProjectManager.levelOf(server, state) != level || ProjectDrift.drifted(state, def)
                    || ProjectManager.villageGone(server, state)) {
                continue;
            }
            ProjectPhase phase = def.phase(state.currentPhase());
            Component title = def.displayTitle();
            for (int i = 0; i < Math.min(phase.objectives().size(), state.progressCount()); i++) {
                ProjectObjective objective = phase.objectives().get(i);
                SharedObjectiveProgress progress = state.progress(i);
                if (objective.isSatisfied(progress)) {
                    continue;
                }
                if (objective instanceof ProjectTalkObjective talk && McaCompat.isMcaVillager(target)
                        && talk.matches(McaCompat.getProfessionId(target).orElse(null))) {
                    Component name = McaCompat.getVillagerDisplayName(target);
                    var answer = progress.hasTalkedTo(target.getUUID())
                            ? lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.ALREADY,
                            t("mcaquests.lens.talk.already", name, title))
                            : !counts(level, state, target)
                            ? lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.NO,
                            t("mcaquests.lens.talk.wrong_place", name, title))
                            : lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.COUNTS,
                            t("mcaquests.lens.talk.counts", name, title),
                            t("mcaquests.lens.talk.progress", objective.current(progress),
                                    objective.requiredFor(progress)));
                    best = dev.otectus.mcaquests.quest.guidance.ActionLens.better(best, answer);
                } else if (objective instanceof ProjectKillObjective kill && kill.matches(target)) {
                    boolean inside = ProjectManager.inScopeAt(level, state, target.blockPosition(), kill.borderMargin());
                    best = dev.otectus.mcaquests.quest.guidance.ActionLens.better(best, inside
                            ? lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.EXPECTED,
                            t("mcaquests.lens.defeat.counts", target.getDisplayName(), title))
                            : lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.NO,
                            t("mcaquests.lens.defeat.outside", target.getDisplayName(),
                                    Math.max(1, ProjectManager.geometry(level, state, kill.borderMargin())
                                            .blocksOutside(target.blockPosition())))));
                }
            }
        }
        return best;
    }

    /**
     * Whether a block held now, landing at {@code landing}, is expected to count for a project the
     * player takes part in: material, area with the phase's margin, position not already credited, and
     * the player's own contribution allowance, in the order the credit path checks them.
     *
     * @param placing the block that would be placed, or null when the player holds none
     */
    public static dev.otectus.mcaquests.quest.guidance.ActionLens.Result inspectBlock(
            ServerPlayer player, ServerLevel level, @javax.annotation.Nullable net.minecraft.world.level.block.state.BlockState placing,
            net.minecraft.core.BlockPos landing) {
        var best = dev.otectus.mcaquests.quest.guidance.ActionLens.Result.UNRELATED;
        MinecraftServer server = player.getServer();
        if (server == null || placing == null) {
            return best;
        }
        for (ProjectState state : ProjectManager.participating(player)) {
            ProjectDefinition def = ProjectRegistry.get(state.projectId()).orElse(null);
            if (def == null || state.currentPhase() < 0 || state.currentPhase() >= def.phaseCount()
                    || ProjectManager.levelOf(server, state) != level || ProjectDrift.drifted(state, def)
                    || ProjectManager.villageGone(server, state)) {
                continue;
            }
            ProjectPhase phase = def.phase(state.currentPhase());
            Component title = def.displayTitle();
            for (int i = 0; i < Math.min(phase.objectives().size(), state.progressCount()); i++) {
                if (!(phase.objectives().get(i) instanceof ProjectPlaceBlockObjective place)
                        || !place.matches(placing) || place.isSatisfied(state.progress(i))) {
                    continue;
                }
                SharedObjectiveProgress progress = state.progress(i);
                int cap = ProjectManager.contributionCap(place);
                dev.otectus.mcaquests.quest.guidance.ActionLens.Result answer;
                if (!ProjectManager.inScopeAt(level, state, landing, place.borderMargin())) {
                    answer = lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.NO,
                            t("mcaquests.lens.place.outside", Math.max(1, ProjectManager
                                    .geometry(level, state, place.borderMargin()).blocksOutside(landing))),
                            t("mcaquests.lens.place.move"));
                } else if (cap > 0 && progress.contributionOf(player.getUUID()) >= cap) {
                    answer = lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.NOT_YET,
                            t("mcaquests.guide.project.capped"));
                } else if (progress.hasPlaced(landing)) {
                    answer = lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.ALREADY,
                            t("mcaquests.lens.place.already", title));
                } else {
                    answer = lens(dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict.EXPECTED,
                            t("mcaquests.lens.place.expected", placing.getBlock().getName(), title),
                            t("mcaquests.lens.place.inside_new"));
                }
                best = dev.otectus.mcaquests.quest.guidance.ActionLens.better(best, answer);
            }
        }
        return best;
    }

    private static dev.otectus.mcaquests.quest.guidance.ActionLens.Result lens(
            dev.otectus.mcaquests.quest.guidance.ActionLens.Verdict verdict, Component headline, Component... lines) {
        return new dev.otectus.mcaquests.quest.guidance.ActionLens.Result(verdict, headline, List.of(lines));
    }
}
