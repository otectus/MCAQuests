package dev.otectus.mcaquests.project;

import com.mojang.serialization.Codec;
import dev.otectus.mcaquests.data.StrictCodecs;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.project.objective.ProjectObjective;
import dev.otectus.mcaquests.project.objective.ProjectObjectiveTypes;
import dev.otectus.mcaquests.quest.QuestText;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One stage of a {@link ProjectDefinition}. Phases run in order: a phase is only entered once every
 * earlier phase is complete (and its optional {@code unlock} condition passes). Reuses the existing
 * objective/reward/condition systems — only the container and the shared progress model are new.
 *
 * <ul>
 *   <li>{@code key} — author label for dialogue/display/debug (e.g. {@code "gather_stone"}).</li>
 *   <li>{@code dialogue} — sponsor lines keyed by state name. A project has exactly two states a
 *       sponsor can be spoken to in: {@code offer} before it has begun and {@code in_progress} once it
 *       has. There is deliberately no {@code ready} or {@code complete} line — a phase advances the
 *       moment its objectives are met, so "ready" never lasts long enough to say anything in, and a
 *       finished project leaves the menu rather than standing there being finished at you. This list
 *       named all four until 1.4.3, which promised two lines that nothing would ever ask for.</li>
 *   <li>{@code objectives} — shared {@link ProjectObjective}s for this phase.</li>
 *   <li>{@code rewards} — {@link SharedReward}s granted when the phase completes.</li>
 *   <li>{@code unlock} — an extra condition gating entry into this phase, beyond "prior phase done".</li>
 * </ul>
 */
public record ProjectPhase(Optional<String> key,
                           Map<String, QuestText> dialogue,
                           List<ProjectObjective> objectives,
                           List<SharedReward> rewards,
                           Optional<QuestCondition> unlock,
                           Optional<dev.otectus.mcaquests.quest.guidance.GuidanceMeta> guidance) {

    /** The 1.8 shape: a phase with no authored guidance block. */
    public ProjectPhase(Optional<String> key, Map<String, QuestText> dialogue, List<ProjectObjective> objectives,
                        List<SharedReward> rewards, Optional<QuestCondition> unlock) {
        this(key, dialogue, objectives, rewards, unlock, Optional.empty());
    }

    /** The authored guidance block, or the empty one when the pack wrote none. */
    public dev.otectus.mcaquests.quest.guidance.GuidanceMeta guidanceMeta() {
        return guidance.orElse(dev.otectus.mcaquests.quest.guidance.GuidanceMeta.NONE);
    }

    /** Returns a copy of this phase with its guidance block replaced or stripped. */
    public ProjectPhase withGuidance(Optional<dev.otectus.mcaquests.quest.guidance.GuidanceMeta> guidance) {
        return new ProjectPhase(key, dialogue, objectives, rewards, unlock, guidance);
    }

    public static final Codec<ProjectPhase> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "key").forGetter(ProjectPhase::key),
            StrictCodecs.strictOptional(Codec.unboundedMap(Codec.STRING, QuestText.CODEC), "dialogue", Map.of()).forGetter(ProjectPhase::dialogue),
            StrictCodecs.strictOptional(ProjectObjectiveTypes.CODEC.listOf(), "objectives", List.of()).forGetter(ProjectPhase::objectives),
            StrictCodecs.strictOptional(SharedReward.CODEC.listOf(), "rewards", List.of()).forGetter(ProjectPhase::rewards),
            StrictCodecs.strictOptional(ConditionTypes.CODEC, "unlock").forGetter(ProjectPhase::unlock),
            // Guidance metadata (1.9.0), outside every objective so it never moves a phase fingerprint.
            dev.otectus.mcaquests.quest.guidance.GuidanceMeta.lenientField("guidance")
                    .forGetter(ProjectPhase::guidance)
    ).apply(instance, ProjectPhase::new));

    public String keyOr(int index) {
        return key.orElse("phase_" + index);
    }

    /** Resolves a dialogue line for {@code state}, or {@code fallback} if this phase omits it. */
    public Component dialogueOr(String state, @Nullable Component fallback) {
        QuestText line = dialogue.get(state);
        if (line == null) {
            return fallback == null ? Component.empty() : fallback;
        }
        return line.resolve();
    }
}
