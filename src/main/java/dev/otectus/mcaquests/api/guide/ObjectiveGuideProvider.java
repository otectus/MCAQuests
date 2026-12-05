package dev.otectus.mcaquests.api.guide;

import dev.otectus.mcaquests.quest.objective.QuestObjective;

/**
 * Explains one objective type to the player (1.9.0).
 *
 * <p>Registered per type with {@code McaQuestsApi.registerObjectiveGuide}. An objective type with no
 * provider still gets a guide: the legacy adapter states its description, uses whatever
 * {@link QuestObjective#guidance} returns as a suggestion, and claims nothing else about what counts.
 *
 * <p>A provider has two halves. {@link #profile} is static and must work with no world, because it is
 * what a missing location falls back to and what the content tests check. {@link #enrich} is the live
 * half: the framework has already filled the builder from the profile, the objective's own progress,
 * its availability and its {@code guidance} target, and the provider refines that with what only a
 * running server knows. Both are read-only; see {@link GuideContext}.
 *
 * <p>A provider that throws is caught at the boundary, logged once, and replaced by the legacy answer
 * for that objective.
 */
public interface ObjectiveGuideProvider<T extends QuestObjective> {

    /**
     * What this objective asks for, from the objective alone.
     *
     * <p>Asked once per objective and remembered until the next datapack reload, or until a provider is
     * registered or replaced, so the answer must depend on nothing but {@code objective}. Anything that
     * changes while the server runs belongs in {@link #enrich}.
     */
    GuideProfile profile(T objective);

    /** Refines {@code guide} with live facts. The default adds nothing. */
    default void enrich(GuideContext context, T objective, ObjectiveGuide.Builder guide) {
    }
}
