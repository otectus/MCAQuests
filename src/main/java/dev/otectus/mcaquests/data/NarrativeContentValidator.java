package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.narrative.circumstance.CircumstanceEscalationRule;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reload-time and offline validator for emergent narrative datapack definitions:
 * quest branching graphs (cycle detection, reachability, objective bounds),
 * circumstance escalation rules, story archetypes, and dialogue templates.
 */
public final class NarrativeContentValidator {

    private static volatile List<String> lastErrors = List.of();
    private static volatile List<String> lastWarnings = List.of();

    private NarrativeContentValidator() {
    }

    public static List<String> lastErrors() {
        return lastErrors;
    }

    public static List<String> lastWarnings() {
        return lastWarnings;
    }

    public static void recordLastValidation(List<String> errors, List<String> warnings) {
        lastErrors = Collections.unmodifiableList(new ArrayList<>(errors));
        lastWarnings = Collections.unmodifiableList(new ArrayList<>(warnings));
    }

    public static void validateQuests(Map<ResourceLocation, QuestDefinition> quests,
                                      List<String> errors, List<String> warnings) {
        for (QuestDefinition def : quests.values()) {
            Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
            if (graphOpt.isEmpty()) {
                continue;
            }
            QuestGraphDefinition graph = graphOpt.get();
            List<String> graphErrors = graph.validate(def.objectives().size());
            for (String err : graphErrors) {
                errors.add("Quest '" + def.id() + "' narrative graph: " + err);
            }
            for (QuestGraphNode node : graph.nodes()) {
                Set<String> choiceIds = new HashSet<>();
                for (NarrativeChoice ch : node.choices()) {
                    if (ch.choiceId().isBlank()) {
                        errors.add("Quest '" + def.id() + "' node '" + node.nodeId() + "' has blank choice id");
                    } else if (!choiceIds.add(ch.choiceId())) {
                        errors.add("Quest '" + def.id() + "' node '" + node.nodeId()
                                + "' has duplicate choice id '" + ch.choiceId() + "'");
                    }
                    if (ch.labelKey().isBlank()) {
                        warnings.add("Quest '" + def.id() + "' choice '" + ch.choiceId() + "' has blank label_key");
                    }
                }
            }
        }
    }

    public static void validateCircumstanceTypes(Map<ResourceLocation, CircumstanceTypeDefinition> types,
                                                 List<String> errors, List<String> warnings) {
        for (CircumstanceTypeDefinition def : types.values()) {
            if (def.defaultDurationTicks() < 0) {
                errors.add("Circumstance '" + def.id() + "' has negative default_duration_ticks");
            }
            if (def.cooldownTicks() < 0) {
                errors.add("Circumstance '" + def.id() + "' has negative cooldown_ticks");
            }
            for (CircumstanceEscalationRule rule : def.escalationRules()) {
                if (rule.toStage() <= rule.fromStage()) {
                    errors.add("Circumstance '" + def.id() + "' escalation rule does not advance stage ("
                            + rule.fromStage() + " -> " + rule.toStage() + ")");
                }
                if (rule.toStage() > def.maxStage()) {
                    warnings.add("Circumstance '" + def.id() + "' escalation toStage "
                            + rule.toStage() + " exceeds max_stage " + def.maxStage());
                }
            }
        }
    }

    public static void validateArchetypes(Map<ResourceLocation, StoryArchetypeDefinition> archetypes,
                                          Map<ResourceLocation, CircumstanceTypeDefinition> circumstances,
                                          Map<ResourceLocation, QuestDefinition> quests,
                                          List<String> errors, List<String> warnings) {
        for (StoryArchetypeDefinition def : archetypes.values()) {
            if (def.minSeverity() > def.maxSeverity()) {
                errors.add("Archetype '" + def.id() + "' has min_severity > max_severity ("
                        + def.minSeverity() + " > " + def.maxSeverity() + ")");
            }
            if (def.opportunities().isEmpty()) {
                errors.add("Archetype '" + def.id() + "' defines zero opportunities");
                continue;
            }
            Set<String> approaches = new HashSet<>();
            for (StoryArchetypeDefinition.OpportunityBlueprint bp : def.opportunities()) {
                if (bp.approachId().isBlank()) {
                    errors.add("Archetype '" + def.id() + "' has opportunity with blank approach");
                } else if (!approaches.add(bp.approachId())) {
                    errors.add("Archetype '" + def.id() + "' has duplicate approach '" + bp.approachId() + "'");
                }
                if (!quests.isEmpty() && !quests.containsKey(bp.questDefinitionId()) && def.requiredCapabilities().isEmpty()) {
                    warnings.add("Archetype '" + def.id() + "' approach '" + bp.approachId()
                            + "' references missing quest '" + bp.questDefinitionId() + "'");
                }
            }
            if (!circumstances.isEmpty()) {
                for (ResourceLocation circId : def.triggerCircumstanceTypes()) {
                    if (!circumstances.containsKey(circId)) {
                        warnings.add("Archetype '" + def.id()
                                + "' references unknown trigger_circumstance '" + circId + "'");
                    }
                }
            }
        }
    }

    public static void validateDialogues(Map<ResourceLocation, DialogueTemplateDefinition> templates,
                                         List<String> errors, List<String> warnings) {
        for (DialogueTemplateDefinition def : templates.values()) {
            if (def.lineKey() == null || def.lineKey().isBlank()) {
                errors.add("Dialogue template '" + def.id() + "' has blank line_key");
            }
            if (def.rumorFrameKey() == null || def.rumorFrameKey().isBlank()) {
                warnings.add("Dialogue template '" + def.id() + "' has blank rumor_frame_key");
            }
        }
    }
}
