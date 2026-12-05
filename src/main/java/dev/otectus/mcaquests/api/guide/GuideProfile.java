package dev.otectus.mcaquests.api.guide;

import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * What an objective asks for, said without a world to look at (1.9.0).
 *
 * <p>The half of a guide that depends only on the objective as written: the verb, what its counter
 * counts and whether that number can fall, how the task is done, and what does and does not count.
 * Because it needs no player and no level, every shipped definition can be checked for a useful
 * profile in a unit test, and an objective with no known location still has an answer.
 *
 * @param instruction how the task is done, in a sentence; never empty
 * @param counts      what counts and what does not; at least one line
 * @param spatial     whether the task happens at a place the mod could in principle name. False for a
 *                    task done anywhere, such as crafting, whose missing location is not a gap
 */
public record GuideProfile(GuideVerb verb, ProgressUnit unit, ProgressKind kind, Component instruction,
                           List<Component> counts, boolean spatial) {

    public GuideProfile {
        verb = verb == null ? GuideVerb.DO : verb;
        unit = unit == null ? ProgressUnit.STEPS : unit;
        kind = kind == null ? ProgressKind.ACCUMULATED : kind;
        instruction = instruction == null ? Component.empty() : instruction;
        counts = counts == null ? List.of() : List.copyOf(counts);
    }

    /** A task that happens somewhere. */
    public static GuideProfile at(GuideVerb verb, ProgressUnit unit, ProgressKind kind,
                                  Component instruction, Component... counts) {
        return new GuideProfile(verb, unit, kind, instruction, List.of(counts), true);
    }

    /** A task that can be done anywhere. */
    public static GuideProfile anywhere(GuideVerb verb, ProgressUnit unit, ProgressKind kind,
                                        Component instruction, Component... counts) {
        return new GuideProfile(verb, unit, kind, instruction, List.of(counts), false);
    }
}
