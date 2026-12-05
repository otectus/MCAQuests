package dev.otectus.mcaquests.api.guide;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * The facts behind a villager's answer to a question about a quest (1.9.0), for an add-on that wants
 * to put the answer in a villager's own voice.
 *
 * <p>Read-only, and already filtered: every fact here is one the server was prepared to tell this
 * player, taken from the same {@link ObjectiveGuide} the tracker and the journal show. A resolver may
 * choose words, order and tone. It must not add a person, a place, a quantity or a rule that is not
 * among these facts, and it has no way to learn one: nothing withheld from the player is in here.
 *
 * @param objectiveKey the stable key of the objective the answer is about; empty for a whole-quest
 *                     answer such as a hand-in or a pause
 * @param facts        the answer as separate statements, most important first; never empty
 */
public record QuestHintContext(HintQuestion question, ResourceLocation questId, String objectiveKey,
                               GuideVerb verb, ExecutionStatus execution, LocationState location,
                               List<Component> facts) {

    public QuestHintContext {
        facts = List.copyOf(facts);
    }
}
