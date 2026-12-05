package dev.otectus.mcaquests.project.data;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.data.GraphCycles;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.ProjectPhase;
import dev.otectus.mcaquests.project.ProjectScope;
import dev.otectus.mcaquests.project.SharedReward;
import dev.otectus.mcaquests.project.SharedRewardTarget;
import dev.otectus.mcaquests.quest.reward.CommandReward;
import dev.otectus.mcaquests.quest.reward.UnlockReward;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Cross-project semantic validation, run after all projects parse (spec 0.4.0). The dispatch codecs
 * already reject unknown scope/objective/reward type ids and malformed numbers; this adds the checks a
 * codec cannot see. Hard problems are reported as {@code Project '<id>': <reason>.}; advisory findings
 * are prefixed {@code Warning — } so they show in {@code /mcaquests project validate} without tripping
 * strict mode.
 */
public final class ProjectValidator {

    public static final String WARNING_PREFIX = "Warning — ";

    private ProjectValidator() {
    }

    public static boolean isWarning(String message) {
        return message.startsWith(WARNING_PREFIX);
    }

    public static void validate(Map<ResourceLocation, ProjectDefinition> loaded, List<String> errors) {
        validate(loaded, java.util.Set.of(), errors);
    }

    /**
     * As {@link #validate(Map, List)}, knowing which projects were left out because the optional mod they
     * need is not installed. A link to one of those is intentional, not dangling.
     */
    public static void validate(Map<ResourceLocation, ProjectDefinition> loaded,
                                java.util.Set<ResourceLocation> excluded, List<String> errors) {
        boolean mcaLoaded = ModList.get() != null && ModList.get().isLoaded("mca");
        boolean allowCommands = McaQuestsConfig.COMMON.allowProjectCommandRewards.get();

        for (ProjectDefinition def : List.copyOf(loaded.values())) {
            ResourceLocation id = def.id();

            if (def.phases().isEmpty()) {
                errors.add(error(id, "has no phases; a project needs at least one phase"));
                continue;
            }

            if (def.scopeType().requiresMcaData() && !mcaLoaded) {
                errors.add(warn(id, "scope " + def.scopeType().lower()
                        + " depends on MCA village/family data, which is not available here; it will never become available"));
            }

            if (def.scopeType() == ProjectScope.PROFESSION && def.scope().professions().isEmpty()
                    && def.sponsor().professions().isEmpty()) {
                errors.add(warn(id, "profession scope with no scope.professions and no sponsor.professions; "
                        + "every profession in the village will share one pool"));
            }

            // follow-up must resolve.
            def.followUp().ifPresent(target -> validateLink(def, target, "follow_up", loaded, excluded, errors));

            List<ProjectPhase> updatedPhases = null;
            for (int i = 0; i < def.phases().size(); i++) {
                ProjectPhase original = def.phase(i);
                ProjectPhase validated = validatePhase(def, i, errors, allowCommands);
                if (validated != original) {
                    if (updatedPhases == null) {
                        updatedPhases = new ArrayList<>(def.phases());
                    }
                    updatedPhases.set(i, validated);
                }
                for (SharedReward reward : validated.rewards()) {
                    if (reward.reward() instanceof UnlockReward unlock) {
                        validateLink(def, unlock.target(), "phase '" + validated.keyOr(i) + "' unlock",
                                loaded, excluded, errors);
                    }
                }
            }
            if (updatedPhases != null) {
                loaded.put(id, def.withPhases(updatedPhases));
            }
        }

        // Circular follow-up across projects.
        GraphCycles.findCycle(buildFollowUpGraph(loaded)).ifPresent(cycle ->
                errors.add("Projects contain a circular follow_up reference: " + describeCycle(cycle)));
    }

    private static ProjectPhase validatePhase(ProjectDefinition def, int index, List<String> errors,
                                              boolean allowCommands) {
        ResourceLocation id = def.id();
        ProjectPhase phase = def.phase(index);
        String key = phase.keyOr(index);
        boolean lastPhase = index == def.phases().size() - 1;

        if (phase.objectives().isEmpty() && !lastPhase) {
            errors.add(warn(id, "phase '" + key + "' has no objectives, so it completes instantly and is skipped"));
        }

        // Project objectives are held to the same standard as quest objectives now. They had no
        // validation hook at all, which mattered more here than on the quest side: an unfinishable quest
        // strands one player, an unfinishable project phase strands a whole village.
        for (int i = 0; i < phase.objectives().size(); i++) {
            phase.objectives().get(i).validate(id, key, i, errors);
        }
        // Guidance metadata (1.9.0): a mistake costs guidance, never the project, so invalid guidance is
        // surfaced as validation warnings and stripped so the phase falls back cleanly to built-in guidance.
        if (phase.guidance().isPresent()) {
            List<String> guidanceWarnings = new ArrayList<>();
            List<String> problems = dev.otectus.mcaquests.data.GuidanceValidator.validatePhase(
                    "Project '" + id + "' phase '" + key + "':", phase.guidance().get(),
                    phase.objectives().size(), guidanceWarnings);
            for (String problem : problems) {
                errors.add(WARNING_PREFIX + problem + " The guidance block is ignored.");
            }
            for (String warning : guidanceWarnings) {
                errors.add(WARNING_PREFIX + warning);
            }
            if (!problems.isEmpty()) {
                phase = phase.withGuidance(java.util.Optional.empty());
            }
        }

        for (SharedReward reward : phase.rewards()) {
            if (!allowCommands && reward.reward() instanceof CommandReward) {
                errors.add(warn(id, "phase '" + key
                        + "' uses a command reward but allowProjectCommandRewards is disabled; it will be skipped at grant"));
            }
            if (reward.target() == SharedRewardTarget.SPONSOR_VILLAGE
                    && (def.scopeType() == ProjectScope.PLAYER || def.scopeType() == ProjectScope.VILLAGER)) {
                errors.add(warn(id, "phase '" + key + "' reward target 'sponsor_village' has no village in "
                        + def.scopeType().lower() + " scope"));
            }
            if ((reward.target() == SharedRewardTarget.TOP_CONTRIBUTOR
                    || reward.target() == SharedRewardTarget.CONTRIBUTORS)
                    && phase.objectives().isEmpty()) {
                errors.add(warn(id, "phase '" + key + "' reward target '" + reward.target().name().toLowerCase()
                        + "' but the phase has no objectives, so there are no contributors"));
            }
        }
        return phase;
    }

    static void validateLink(ProjectDefinition source, ResourceLocation targetId, String kind,
                             Map<ResourceLocation, ProjectDefinition> loaded, List<String> errors) {
        validateLink(source, targetId, kind, loaded, java.util.Set.of(), errors);
    }

    static void validateLink(ProjectDefinition source, ResourceLocation targetId, String kind,
                             Map<ResourceLocation, ProjectDefinition> loaded, java.util.Set<ResourceLocation> excluded,
                             List<String> errors) {
        ProjectDefinition target = loaded.get(targetId);
        if (target == null && excluded.contains(targetId)) {
            return; // a project for an optional mod this installation does not have; seeded once it does
        }
        if (target == null) {
            errors.add(error(source.id(), kind + " references unknown project '" + targetId + "'"));
        } else if (!target.enabled()) {
            errors.add(error(source.id(), kind + " references disabled project '" + targetId + "'"));
        } else if (target.scopeType() != source.scopeType()) {
            errors.add(error(source.id(), kind + " references project '" + targetId
                    + "' with incompatible scope " + target.scopeType().lower()
                    + "; linked projects must share the " + source.scopeType().lower() + " scope"));
        }
    }

    private static Map<ResourceLocation, List<ResourceLocation>> buildFollowUpGraph(
            Map<ResourceLocation, ProjectDefinition> loaded) {
        Map<ResourceLocation, List<ResourceLocation>> graph = new LinkedHashMap<>();
        for (ProjectDefinition def : List.copyOf(loaded.values())) {
            graph.put(def.id(), def.followUp().filter(loaded::containsKey).map(List::of).orElse(List.of()));
        }
        return graph;
    }

    private static String describeCycle(List<ResourceLocation> cycle) {
        return String.join(" -> ", cycle.stream().map(ResourceLocation::toString).toList());
    }

    private static String error(ResourceLocation id, String reason) {
        return "Project '" + id + "': " + reason + ".";
    }

    private static String warn(ResourceLocation id, String reason) {
        return WARNING_PREFIX + "Project '" + id + "': " + reason + ".";
    }
}
