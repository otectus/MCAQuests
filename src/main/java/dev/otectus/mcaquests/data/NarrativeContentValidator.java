package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.data.NarrativeValidationResult.Category;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Diagnostic;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Severity;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceEscalationRule;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.graph.NarrativeChoice;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import dev.otectus.mcaquests.network.QuestWireLimits;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reload-time and offline validator for emergent narrative datapack definitions:
 * quest branching graphs (bounded IDs, iterative cycle detection, reachability, objective bounds),
 * circumstance escalation rules, story archetypes, and dialogue templates (MED-09, MED-10, HV-04).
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
     * Validates all candidate quests and returns the IDs of definitions that produced one or more
     * hard errors so lenient reloads can quarantine them before publication (MED-09, MED-10, HV-04).
     */
    public static Set<ResourceLocation> validateQuestsStructured(
            Map<ResourceLocation, QuestDefinition> quests,
            Map<ResourceLocation, String> sources,
            List<String> errors,
            List<String> warnings,
            List<Diagnostic> diagnostics) {
        Set<ResourceLocation> invalidIds = new LinkedHashSet<>();
        for (QuestDefinition def : quests.values()) {
            String pack = packOf(sources, def.id());
            List<Diagnostic> local = new ArrayList<>();
            validateSingleQuestStructured(def, pack, local);
            boolean hasHardError = false;
            for (Diagnostic d : local) {
                diagnostics.add(d);
                if (d.severity() == Severity.ERROR) {
                    hasHardError = true;
                    errors.add(d.formatLine());
                } else if (d.severity() == Severity.WARNING) {
                    warnings.add(d.formatLine());
                }
            }
            if (hasHardError) {
                invalidIds.add(def.id());
            }
        }
        return invalidIds;
    }

    /**
     * Validates one quest definition for emergent graphs, Runecraft v2 economic bindings, deputy
     * policies, mentor fallback paths, causal chronicle grounding, wire identifier limits, empty
     * commodity tags, and buyback arbitrage safety.
     */
    public static void validateSingleQuest(QuestDefinition def, List<String> errors, List<String> warnings) {
        if (def == null) {
            return;
        }
        List<Diagnostic> local = new ArrayList<>();
        validateSingleQuestStructured(def, "unknown", local);
        for (Diagnostic d : local) {
            if (d.severity() == Severity.ERROR) {
                errors.add("Quest '" + def.id() + "' (" + d.fieldPath() + "): " + d.reason());
            } else if (d.severity() == Severity.WARNING) {
                warnings.add("Quest '" + def.id() + "' (" + d.fieldPath() + "): " + d.reason());
            }
        }
    }

    public static void validateSingleQuestStructured(QuestDefinition def, String sourcePack,
                                                     List<Diagnostic> out) {
        if (def == null) {
            return;
        }
        var meta = def.narrativeMetaOrNone();
        var v2 = meta.v2();

        // 0. Producer wire limits (MED-10)
        if (!QuestWireLimits.isValidOptionalString(meta.circumstanceCategory(), QuestWireLimits.MAX_CATEGORY_CHARS)) {
            out.add(err(sourcePack, "quest", def.id(), "narrative.circumstance_category",
                    "exceeds " + QuestWireLimits.MAX_CATEGORY_CHARS + " UTF-16 code units"));
        }
        if (!QuestWireLimits.isValidOptionalString(meta.ownership(), QuestWireLimits.MAX_OWNERSHIP_CHARS)) {
            out.add(err(sourcePack, "quest", def.id(), "narrative.ownership",
                    "exceeds " + QuestWireLimits.MAX_OWNERSHIP_CHARS + " UTF-16 code units"));
        }
        if (!QuestWireLimits.isValidOptionalString(meta.discoveryChannel(), QuestWireLimits.MAX_CHANNEL_CHARS)) {
            out.add(err(sourcePack, "quest", def.id(), "narrative.discovery_channel",
                    "exceeds " + QuestWireLimits.MAX_CHANNEL_CHARS + " UTF-16 code units"));
        }
        if (!QuestWireLimits.isValidOptionalString(v2.ownershipMode(), QuestWireLimits.MAX_OWNERSHIP_CHARS)) {
            out.add(err(sourcePack, "quest", def.id(), "ownership_mode",
                    "exceeds " + QuestWireLimits.MAX_OWNERSHIP_CHARS + " UTF-16 code units"));
        }
        for (int i = 0; i < v2.channels().size(); i++) {
            if (!QuestWireLimits.isValidOptionalString(v2.channels().get(i), QuestWireLimits.MAX_CHANNEL_CHARS)) {
                out.add(err(sourcePack, "quest", def.id(), "channels[" + i + "]",
                        "exceeds " + QuestWireLimits.MAX_CHANNEL_CHARS + " UTF-16 code units"));
            }
        }

        // 1. Runecraft v2 economic order checks
        if (v2.economicBinding().isPresent()) {
            var eb = v2.economicBinding().get();
            if (eb.commodityTag() == null || eb.commodityTag().isBlank()) {
                out.add(err(sourcePack, "quest", def.id(), "economic_binding.commodity_tag",
                        "economic_binding is missing a commodity_tag"));
            } else if (eb.commodityTag().startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(eb.commodityTag().substring(1));
                if (tagId == null) {
                    out.add(err(sourcePack, "quest", def.id(), "economic_binding.commodity_tag",
                            "invalid commodity_tag '" + eb.commodityTag() + "'"));
                } else {
                    var itemTag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tagId);
                    dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                            dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, Optional.of(itemTag))
                            .ifPresent(msg -> out.add(warn(sourcePack, "quest", def.id(),
                                    "economic_binding.commodity_tag", msg.getString())));
                }
            }
            if (def.workForm() == dev.otectus.mcaquests.quest.WorkForm.WORLD_OPPORTUNITY) {
                if (v2.receiverPolicy().isEmpty() || v2.receiverPolicy().get().deputyFallback().isBlank()) {
                    out.add(err(sourcePack, "quest", def.id(), "receiver_policy.deputy_fallback",
                            "world_opportunity economic order is missing receiver_policy.deputy_fallback"));
                }
            }
            if (dev.otectus.mcaquests.narrative.economy.ArbitrageGuard.isEnabled()) {
                for (var obj : def.objectives()) {
                    if (obj instanceof dev.otectus.mcaquests.quest.objective.CraftCommissionObjective craft) {
                        long cost = craft.upfrontQuote().totalQuotedPrice();
                        long payout = (long) eb.unitPayoutDirect() * Math.max(1, obj.required());
                        if (cost > 0 && payout > cost * 3L) {
                            out.add(warn(sourcePack, "quest", def.id(), "economic_binding.unit_payout_direct",
                                    "payout (" + payout + ") far exceeds quoted commission cost (" + cost + ")"));
                        }
                    }
                }
            }
        }

        // 2. Mentor-taught skills require a solo/book fallback learning path (Runecraft §11)
        if (v2.mentorTaught() && (v2.fallbackLearningPath() == null || v2.fallbackLearningPath().isBlank())) {
            out.add(err(sourcePack, "quest", def.id(), "fallback_learning_path",
                    "mentor_taught=true requires a fallback_learning_path"));
        }

        // 3. Chronicle causal citation must cite an origin cause ID or explicitly resolve from context (Runecraft §14)
        if (v2.chronicle().isPresent()) {
            var ch = v2.chronicle().get();
            if (!ch.citedCauseId().isBlank() && ch.citedCauseId().equals("ungrounded")) {
                out.add(err(sourcePack, "quest", def.id(), "chronicle.cited_cause_id",
                        "chronicle references ungrounded cause"));
            }
            if (ch.citedCauseFromContext() && (v2.cause().isEmpty() || v2.cause().get().category().isBlank())
                    && meta.circumstanceCategory().isBlank()) {
                out.add(err(sourcePack, "quest", def.id(), "chronicle.cited_cause_from_context",
                        "requests cited_cause_from_context without defining cause.category or circumstance_category"));
            }
        }

        // 4. Narrative graph structural integrity, bounded IDs, iterative cycle check, reachability
        Optional<QuestGraphDefinition> graphOpt = def.narrativeMeta().flatMap(QuestNarrativeMeta::graph);
        if (graphOpt.isEmpty()) {
            return;
        }
        QuestGraphDefinition graph = graphOpt.get();
        for (QuestGraphDefinition.GraphIssue issue : graph.validateDetailed(def.objectives().size())) {
            out.add(err(sourcePack, "quest", def.id(), issue.fieldPath(), issue.reason()));
        }
        for (int nIdx = 0; nIdx < graph.nodes().size(); nIdx++) {
            QuestGraphNode node = graph.nodes().get(nIdx);
            for (int cIdx = 0; cIdx < node.choices().size(); cIdx++) {
                NarrativeChoice ch = node.choices().get(cIdx);
                if (ch.labelKey() == null || ch.labelKey().isBlank()) {
                    out.add(warn(sourcePack, "quest", def.id(),
                            "narrative.graph.nodes[" + nIdx + "].choices[" + cIdx + "].label_key",
                            "choice '" + ch.choiceId() + "' has blank label_key"));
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
        validateCircumstanceTypesStructured(types, Map.of(), errors, warnings, new ArrayList<>());
    }

    public static Set<ResourceLocation> validateCircumstanceTypesStructured(
            Map<ResourceLocation, CircumstanceTypeDefinition> types,
            Map<ResourceLocation, String> sources,
            List<String> errors,
            List<String> warnings,
            List<Diagnostic> diagnostics) {
        Set<ResourceLocation> invalidIds = new LinkedHashSet<>();
        for (CircumstanceTypeDefinition def : types.values()) {
            String pack = packOf(sources, def.id());
            boolean bad = false;
            if (!QuestWireLimits.isValidOptionalString(
                    def.category().serializedName(), QuestWireLimits.MAX_CATEGORY_CHARS)) {
                Diagnostic d = err(pack, "circumstance", def.id(), "category",
                        "exceeds " + QuestWireLimits.MAX_CATEGORY_CHARS + " UTF-16 code units");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            if (def.defaultDurationTicks() < 0) {
                Diagnostic d = err(pack, "circumstance", def.id(), "default_duration_ticks",
                        "negative default_duration_ticks");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            if (def.cooldownTicks() < 0) {
                Diagnostic d = err(pack, "circumstance", def.id(), "cooldown_ticks",
                        "negative cooldown_ticks");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            for (int i = 0; i < def.escalationRules().size(); i++) {
                CircumstanceEscalationRule rule = def.escalationRules().get(i);
                if (rule.toStage() <= rule.fromStage()) {
                    Diagnostic d = err(pack, "circumstance", def.id(), "escalation_rules[" + i + "]",
                            "escalation rule does not advance stage (" + rule.fromStage() + " -> " + rule.toStage() + ")");
                    diagnostics.add(d);
                    errors.add(d.formatLine());
                    bad = true;
                }
                if (rule.toStage() > def.maxStage()) {
                    Diagnostic d = warn(pack, "circumstance", def.id(), "escalation_rules[" + i + "].to_stage",
                            "escalation toStage " + rule.toStage() + " exceeds max_stage " + def.maxStage());
                    diagnostics.add(d);
                    warnings.add(d.formatLine());
                }
            }
            if (bad) {
                invalidIds.add(def.id());
            }
        }
        return invalidIds;
    }

    public static void validateArchetypes(Map<ResourceLocation, StoryArchetypeDefinition> archetypes,
                                          Map<ResourceLocation, CircumstanceTypeDefinition> circumstances,
                                          Map<ResourceLocation, QuestDefinition> quests,
                                          List<String> errors, List<String> warnings) {
        validateArchetypesStructured(archetypes, circumstances, quests,
                Set.of(), Set.of(), Set.of(), Set.of(), false, Map.of(), errors, warnings, new ArrayList<>());
    }

    /**
     * Validates story archetypes strictly against the surviving candidate quests and circumstances
     * (never against the old live registries). Optional-mod absences and disabled built-ins are
     * classified separately as INFO rather than errors (MED-09, MED-10, HV-04).
     */
    public static Set<ResourceLocation> validateArchetypesStructured(
            Map<ResourceLocation, StoryArchetypeDefinition> archetypes,
            Map<ResourceLocation, CircumstanceTypeDefinition> circumstances,
            Map<ResourceLocation, QuestDefinition> quests,
            Set<ResourceLocation> optionalExcludedQuests,
            Set<ResourceLocation> switchedOffQuests,
            Set<ResourceLocation> failedQuests,
            Set<ResourceLocation> failedCircumstances,
            boolean enforceCandidateQuestRefs,
            Map<ResourceLocation, String> sources,
            List<String> errors,
            List<String> warnings,
            List<Diagnostic> diagnostics) {
        Set<ResourceLocation> invalidIds = new LinkedHashSet<>();
        for (StoryArchetypeDefinition def : archetypes.values()) {
            String pack = packOf(sources, def.id());
            boolean bad = false;
            if (def.minSeverity() > def.maxSeverity()) {
                Diagnostic d = err(pack, "story_archetype", def.id(), "min_severity",
                        "min_severity > max_severity (" + def.minSeverity() + " > " + def.maxSeverity() + ")");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            if (def.cooldownTicks() < 0) {
                Diagnostic d = err(pack, "story_archetype", def.id(), "cooldown_ticks",
                        "negative cooldown_ticks (" + def.cooldownTicks() + ")");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            if (def.opportunities().isEmpty()) {
                Diagnostic d = err(pack, "story_archetype", def.id(), "opportunities",
                        "defines zero opportunities");
                diagnostics.add(d);
                errors.add(d.formatLine());
                invalidIds.add(def.id());
                continue;
            }
            Set<String> approaches = new HashSet<>();
            for (int i = 0; i < def.opportunities().size(); i++) {
                StoryArchetypeDefinition.OpportunityBlueprint bp = def.opportunities().get(i);
                String bpPath = "opportunities[" + i + "]";
                if (bp.approachId() == null || bp.approachId().isBlank()) {
                    Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".approach",
                            "opportunity has blank approach");
                    diagnostics.add(d);
                    errors.add(d.formatLine());
                    bad = true;
                } else {
                    if (bp.approachId().length() > QuestWireLimits.MAX_APPROACH_ID_CHARS) {
                        Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".approach",
                                "approach exceeds " + QuestWireLimits.MAX_APPROACH_ID_CHARS + " UTF-16 code units");
                        diagnostics.add(d);
                        errors.add(d.formatLine());
                        bad = true;
                    }
                    if (!approaches.add(bp.approachId())) {
                        Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".approach",
                                "duplicate approach '" + bp.approachId() + "'");
                        diagnostics.add(d);
                        errors.add(d.formatLine());
                        bad = true;
                    }
                }
                if (!QuestWireLimits.isValidOptionalString(bp.ownership(), QuestWireLimits.MAX_OWNERSHIP_CHARS)) {
                    Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".ownership",
                            "exceeds " + QuestWireLimits.MAX_OWNERSHIP_CHARS + " UTF-16 code units");
                    diagnostics.add(d);
                    errors.add(d.formatLine());
                    bad = true;
                }
                if (!QuestWireLimits.isValidOptionalString(bp.discoveryChannel(), QuestWireLimits.MAX_CHANNEL_CHARS)) {
                    Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".discovery_channel",
                            "exceeds " + QuestWireLimits.MAX_CHANNEL_CHARS + " UTF-16 code units");
                    diagnostics.add(d);
                    errors.add(d.formatLine());
                    bad = true;
                }

                ResourceLocation qid = bp.questDefinitionId();
                if (!quests.containsKey(qid)) {
                    if (optionalExcludedQuests.contains(qid) || !def.requiredCapabilities().isEmpty()) {
                        diagnostics.add(new Diagnostic(Severity.INFO, Category.OPTIONAL_ABSENCE, pack,
                                "story_archetype", def.id(), bpPath + ".quest",
                                "references optional-mod quest '" + qid + "' which is unavailable"));
                    } else if (switchedOffQuests.contains(qid)) {
                        diagnostics.add(new Diagnostic(Severity.INFO, Category.DISABLED_BUILTIN, pack,
                                "story_archetype", def.id(), bpPath + ".quest",
                                "references disabled built-in quest '" + qid + "'"));
                    } else if (failedQuests.contains(qid)) {
                        Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".quest",
                                "references quarantined/invalid quest '" + qid + "'");
                        diagnostics.add(d);
                        errors.add(d.formatLine());
                        bad = true;
                    } else if (enforceCandidateQuestRefs) {
                        Diagnostic d = err(pack, "story_archetype", def.id(), bpPath + ".quest",
                                "references missing quest '" + qid + "'");
                        diagnostics.add(d);
                        errors.add(d.formatLine());
                        bad = true;
                    } else if (!quests.isEmpty()) {
                        Diagnostic d = warn(pack, "story_archetype", def.id(), bpPath + ".quest",
                                "approach '" + bp.approachId() + "' references missing quest '" + qid + "'");
                        diagnostics.add(d);
                        warnings.add(d.formatLine());
                    }
                }
            }
            for (int i = 0; i < def.triggerCircumstanceTypes().size(); i++) {
                ResourceLocation circId = def.triggerCircumstanceTypes().get(i);
                if (failedCircumstances.contains(circId)) {
                    Diagnostic d = err(pack, "story_archetype", def.id(), "trigger_circumstances[" + i + "]",
                            "references invalid circumstance '" + circId + "'");
                    diagnostics.add(d);
                    errors.add(d.formatLine());
                    bad = true;
                } else if (!circumstances.isEmpty() && !circumstances.containsKey(circId)) {
                    Diagnostic d = warn(pack, "story_archetype", def.id(), "trigger_circumstances[" + i + "]",
                            "references unknown trigger_circumstance '" + circId + "'");
                    diagnostics.add(d);
                    warnings.add(d.formatLine());
                }
            }
            if (bad) {
                invalidIds.add(def.id());
            }
        }
        return invalidIds;
    }

    public static void validateDialogues(Map<ResourceLocation, DialogueTemplateDefinition> templates,
                                         List<String> errors, List<String> warnings) {
        validateDialoguesStructured(templates, Map.of(), errors, warnings, new ArrayList<>());
    }

    public static Set<ResourceLocation> validateDialoguesStructured(
            Map<ResourceLocation, DialogueTemplateDefinition> templates,
            Map<ResourceLocation, String> sources,
            List<String> errors,
            List<String> warnings,
            List<Diagnostic> diagnostics) {
        Set<ResourceLocation> invalidIds = new LinkedHashSet<>();
        for (DialogueTemplateDefinition def : templates.values()) {
            String pack = packOf(sources, def.id());
            boolean bad = false;
            if (def.lineKey() == null || def.lineKey().isBlank()) {
                Diagnostic d = err(pack, "narrative_dialogue", def.id(), "line_key", "blank line_key");
                diagnostics.add(d);
                errors.add(d.formatLine());
                bad = true;
            }
            if (def.rumorFrameKey() == null || def.rumorFrameKey().isBlank()) {
                Diagnostic d = warn(pack, "narrative_dialogue", def.id(), "rumor_frame_key", "blank rumor_frame_key");
                diagnostics.add(d);
                warnings.add(d.formatLine());
            }
            if (bad) {
                invalidIds.add(def.id());
            }
        }
        return invalidIds;
    }

    private static String packOf(Map<ResourceLocation, String> sources, ResourceLocation id) {
        if (sources == null || id == null) {
            return "unknown";
        }
        String src = sources.get(id);
        return (src == null || src.isBlank() || "?".equals(src)) ? "unknown" : src;
    }

    private static Diagnostic err(String pack, String kind, ResourceLocation id, String path, String reason) {
        return new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR, pack, kind, id, path, reason);
    }

    private static Diagnostic warn(String pack, String kind, ResourceLocation id, String path, String reason) {
        return new Diagnostic(Severity.WARNING, Category.WARNING, pack, kind, id, path, reason);
    }
}
