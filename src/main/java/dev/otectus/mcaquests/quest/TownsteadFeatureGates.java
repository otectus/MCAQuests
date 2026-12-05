package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.Blocker;
import dev.otectus.mcaquests.compat.TownsteadNeedLevelView;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.ProjectPhase;
import dev.otectus.mcaquests.project.objective.ProjectObjective;
import dev.otectus.mcaquests.project.objective.TownsteadProjectObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.TownsteadObjective;
import dev.otectus.mcaquests.quest.situation.SituationDefinition;
import dev.otectus.mcaquests.quest.situation.SituationIds;
import dev.otectus.mcaquests.quest.situation.trigger.TownsteadNeedTrigger;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Whether a whole definition can be offered in this world, given the Townstead systems it needs (1.8.2).
 *
 * <p>The objective-level answer is {@code TownsteadObjective#featureBlocker}; this walks a definition so the
 * offer filters, the project sponsor check and the situation opener all ask the same question. Only the
 * objectives -- what the player would have to <em>do</em> -- gate an offer. A reward whose system is off does
 * not withhold the quest: the card says the reward will not be given, and the turn-in reports it.
 *
 * <p>Nothing here is persisted. A world that switches a system back on offers the content again on the next
 * menu, and every accepted copy resumes from where it paused.
 */
public final class TownsteadFeatureGates {

    private TownsteadFeatureGates() {
    }

    /** The first switched-off system or need any objective of this quest depends on. */
    public static Optional<Blocker> forQuest(QuestDefinition def) {
        return forObjectives(def.objectives());
    }

    static Optional<Blocker> forObjectives(List<QuestObjective> objectives) {
        for (QuestObjective objective : objectives) {
            if (objective instanceof TownsteadObjective townstead) {
                Optional<Blocker> blocker = townstead.featureBlocker();
                if (blocker.isPresent()) {
                    return blocker;
                }
            }
        }
        return Optional.empty();
    }

    /** The first switched-off system or need any phase of this project depends on. */
    public static Optional<Blocker> forProject(ProjectDefinition def) {
        for (ProjectPhase phase : def.phases()) {
            for (ProjectObjective objective : phase.objectives()) {
                if (objective instanceof TownsteadProjectObjective townstead) {
                    Optional<Blocker> blocker = townstead.featureBlocker();
                    if (blocker.isPresent()) {
                        return blocker;
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * What stops a situation from opening in this world: the system its trigger watches, then anything its
     * offer's objectives need. A situation about a profession tier in a world without careers would otherwise
     * open on stale data and offer a quest that could never be finished.
     */
    public static Optional<Blocker> forSituation(SituationDefinition def) {
        Optional<Blocker> trigger = TownsteadFeatureAvailability.blocker(triggerSystems(def), triggerNeeds(def));
        if (trigger.isPresent()) {
            return trigger;
        }
        return forQuest(def.offer().toQuestDefinition(SituationIds.syntheticId(def.id()), def.enabled(), Optional.empty()));
    }

    static Set<String> triggerSystems(SituationDefinition def) {
        return switch (def.trigger().signalType()) {
            case TOWNSTEAD_PROFESSION_TIER -> Set.of(TownsteadFeatureAvailability.CAREERS);
            case TOWNSTEAD_SPIRIT -> Set.of(TownsteadFeatureAvailability.SPIRIT);
            case TOWNSTEAD_CALENDAR_TRANSITION -> Set.of(TownsteadFeatureAvailability.CALENDAR);
            case TOWNSTEAD_SCHEDULE_DISRUPTION -> Set.of(TownsteadFeatureAvailability.SHIFTS);
            default -> Set.of();
        };
    }

    static Set<String> triggerNeeds(SituationDefinition def) {
        return switch (def.trigger().signalType()) {
            // A collapse is Townstead's exhaustion state, read off energy.
            case TOWNSTEAD_COLLAPSE -> Set.of(TownsteadNeedLevelView.ENERGY);
            case TOWNSTEAD_NEED -> def.trigger() instanceof TownsteadNeedTrigger need
                    ? TownsteadNeedLevelView.canonicalNeed(need.need()).map(Set::of).orElse(Set.of())
                    : Set.of();
            default -> Set.of();
        };
    }
}
