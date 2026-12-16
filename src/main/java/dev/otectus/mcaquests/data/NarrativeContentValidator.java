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
            validateSingleQuest(def, errors, warnings);
        }
    }

    /**
     * Validates one quest definition for emergent graphs, Runecraft v2 economic bindings, deputy
     * policies, mentor fallback paths, causal chronicle grounding, empty commodity tags, and
     * buyback arbitrage safety.
     */
    public static void validateSingleQuest(QuestDefinition def, List<String> errors, List<String> warnings) {
        if (def == null) {
            return;
        }
        var meta = def.narrativeMetaOrNone();
        var v2 = meta.v2();

        // 1. Runecraft v2 economic order checks
        if (v2.economicBinding().isPresent()) {
            var eb = v2.economicBinding().get();
            if (eb.commodityTag() == null || eb.commodityTag().isBlank()) {
                errors.add("Quest '" + def.id() + "' has economic_binding without a commodity_tag");
            } else if (eb.commodityTag().startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(eb.commodityTag().substring(1));
                if (tagId == null) {
                    errors.add("Quest '" + def.id() + "' has invalid commodity_tag '" + eb.commodityTag() + "'");
                } else {
                    var itemTag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tagId);
                    dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                            dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, Optional.of(itemTag))
                            .ifPresent(msg -> warnings.add("Quest '" + def.id() + "': " + msg.getString()));
                }
            }
            if (def.workForm() == dev.otectus.mcaquests.quest.WorkForm.WORLD_OPPORTUNITY) {
                if (v2.receiverPolicy().isEmpty() || v2.receiverPolicy().get().deputyFallback().isBlank()) {
                    errors.add("Quest '" + def.id() + "' world_opportunity economic order is missing receiver_policy.deputy_fallback");
                }
            }
            if (dev.otectus.mcaquests.narrative.economy.ArbitrageGuard.isEnabled()) {
                for (var obj : def.objectives()) {
                    if (obj instanceof dev.otectus.mcaquests.quest.objective.CraftCommissionObjective craft) {
                        long cost = craft.upfrontQuote().totalQuotedPrice();
                        long payout = (long) eb.unitPayoutDirect() * Math.max(1, obj.required());
                        if (cost > 0 && payout > cost * 3L) {
                            warnings.add("Quest '" + def.id() + "' payout (" + payout
                                    + ") far exceeds quoted commission cost (" + cost + ")");
                        }
                    }
                }
            }
        }

        // 2. Mentor-taught skills require a solo/book fallback learning path (Runecraft §11)
        if (v2.mentorTaught() && (v2.fallbackLearningPath() == null || v2.fallbackLearningPath().isBlank())) {
            errors.add("Quest '" + def.id() + "' is mentor_taught=true without a fallback_learning_path");
        }

        // 3. Chronicle causal citation must cite an origin cause ID or explicitly resolve from context (Runecraft §14)
        if (v2.chronicle().isPresent()) {
            var ch = v2.chronicle().get();
            if (!ch.citedCauseId().isBlank() && ch.citedCauseId().equals("ungrounded")) {
                errors.add("Quest '" + def.id() + "' chronicle references ungrounded cause");
            }
            if (ch.citedCauseFromContext() && (v2.cause().isEmpty() || v2.cause().get().category().isBlank())
                    && meta.circumstanceCategory().isBlank()) {
                errors.add("Quest '" + def.id() + "' requests cited_cause_from_context without defining cause.category or circumstance_category");
            }
        }

        // 4. Narrative graph cycles, reachability, choices
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        if (graphOpt.isEmpty()) {
            return;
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

    /** Explicit buyback arbitrage validator helper for datapacks & trade loops. */
    public static boolean validateBuybackArbitrage(
            ResourceLocation questId,
            long basePurchasePrice,
            long proposedBuybackPrice,
            int craftYieldMultiplier,
            boolean fromOriginSettlement,
            boolean subsidizedOrFreeQuestItem,
            boolean explicitSmugglingRoute,
            List<String> errors) {
        var result = dev.otectus.mcaquests.narrative.economy.ArbitrageGuard.auditResale(
                basePurchasePrice, proposedBuybackPrice, craftYieldMultiplier,
                fromOriginSettlement, subsidizedOrFreeQuestItem, explicitSmugglingRoute);
        if (!result.allowed()) {
            errors.add("Quest '" + questId + "' creates buyback arbitrage loop: " + result.reason());
            return false;
        }
        return true;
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
