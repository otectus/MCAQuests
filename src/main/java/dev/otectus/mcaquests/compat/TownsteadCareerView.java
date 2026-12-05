package dev.otectus.mcaquests.compat;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A villager's or player's Townstead career profile (1.8.2): the vocation practised now, every career held
 * or acquired, the skills learned and the progress kept in each career. The same shape for villagers and
 * players, which is Townstead's design; MCA: Quests still only ever mutates a player's career XP, never a
 * player's needs.
 */
public record TownsteadCareerView(Optional<String> primaryVocation, Set<String> careerHistory,
                                  Set<String> acquiredCareers, Set<ResourceLocation> learnedSkills,
                                  long lastVocationChangeDay, List<TownsteadCareerProgressView> progress) {

    public TownsteadCareerView {
        primaryVocation = primaryVocation == null ? Optional.empty() : primaryVocation;
        careerHistory = Set.copyOf(careerHistory);
        acquiredCareers = Set.copyOf(acquiredCareers);
        learnedSkills = Set.copyOf(learnedSkills);
        progress = List.copyOf(progress);
    }

    /** The progress kept in one canonical career, if any is kept. */
    public Optional<TownsteadCareerProgressView> progressIn(String careerId) {
        for (TownsteadCareerProgressView entry : progress) {
            if (entry.careerId().equals(careerId)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    /** True when this career is the one practised now, held before or acquired. */
    public boolean knows(String careerId) {
        return primaryVocation.map(careerId::equals).orElse(false)
                || careerHistory.contains(careerId) || acquiredCareers.contains(careerId);
    }
}
