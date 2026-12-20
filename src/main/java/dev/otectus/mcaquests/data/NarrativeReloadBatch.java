package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Category;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Diagnostic;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Severity;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueRegistry;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategory;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategoryRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Coordinates one datapack reload across all five quest/narrative loaders so cross-references are
 * validated strictly against the staged candidate sets (never the old live registries) and swaps
 * are applied atomically on the server thread without mid-swap callbacks (MED-09, MED-10, HV-04).
 */
public final class NarrativeReloadBatch {

    public record QuestStage(
            Map<ResourceLocation, QuestDefinition> loaded,
            Map<ResourceLocation, ResourceLocation> fileOf,
            Map<ResourceLocation, String> sources,
            Map<ResourceLocation, QuestDefinition> excluded,
            Map<ResourceLocation, String> quarantined,
            Set<ResourceLocation> switchedOff,
            Set<ResourceLocation> failedParseIds,
            Map<String, Integer> absentMods,
            UnavailableContent.Collector unavailable,
            List<String> parseErrors,
            List<String> parseWarnings,
            List<Diagnostic> diagnostics,
            @Nullable ResourceManager manager) {
    }

    public record CircumstanceStage(
            Map<ResourceLocation, CircumstanceTypeDefinition> loaded,
            Map<ResourceLocation, String> sources,
            Set<ResourceLocation> failedParseIds,
            List<String> parseErrors,
            List<String> parseWarnings,
            List<Diagnostic> diagnostics) {
    }

    public record ProfessionStage(
            Map<ResourceLocation, ProfessionCategory> loaded,
            Map<ResourceLocation, String> sources,
            List<String> parseErrors,
            List<Diagnostic> diagnostics) {
    }

    public record ArchetypeStage(
            Map<ResourceLocation, StoryArchetypeDefinition> loaded,
            Map<ResourceLocation, String> sources,
            List<String> parseErrors,
            List<String> parseWarnings,
            List<Diagnostic> diagnostics) {
    }

    public record DialogueStage(
            Map<ResourceLocation, DialogueTemplateDefinition> loaded,
            Map<ResourceLocation, String> sources,
            List<String> parseErrors,
            List<String> parseWarnings,
            List<Diagnostic> diagnostics) {
    }

    @Nullable private QuestStage quests;
    @Nullable private CircumstanceStage circumstances;
    @Nullable private ProfessionStage professions;
    @Nullable private ArchetypeStage archetypes;
    @Nullable private DialogueStage dialogues;

    public synchronized void submitQuests(QuestStage stage) {
        if (this.quests != null) {
            clearStages();
        }
        this.quests = stage;
        maybeCommit();
    }

    public synchronized void submitCircumstances(CircumstanceStage stage) {
        if (this.circumstances != null) {
            clearStages();
        }
        this.circumstances = stage;
        maybeCommit();
    }

    public synchronized void submitProfessions(ProfessionStage stage) {
        if (this.professions != null) {
            clearStages();
        }
        this.professions = stage;
        maybeCommit();
    }

    public synchronized void submitArchetypes(ArchetypeStage stage) {
        if (this.archetypes != null) {
            clearStages();
        }
        this.archetypes = stage;
        maybeCommit();
    }

    public synchronized void submitDialogues(DialogueStage stage) {
        if (this.dialogues != null) {
            clearStages();
        }
        this.dialogues = stage;
        maybeCommit();
    }

    private void clearStages() {
        quests = null;
        circumstances = null;
        professions = null;
        archetypes = null;
        dialogues = null;
    }

    private void maybeCommit() {
        if (quests == null || circumstances == null || professions == null
                || archetypes == null || dialogues == null) {
            return;
        }
        QuestStage q = quests;
        CircumstanceStage c = circumstances;
        ProfessionStage p = professions;
        ArchetypeStage a = archetypes;
        DialogueStage d = dialogues;
        clearStages();
        commitAll(q, c, p, a, d, McaQuestsConfig.COMMON.strictJsonValidation.get());
    }

    /**
     * Validates all five staged candidate sets together, quarantining invalid owners and affected
     * required references in lenient mode or aborting cleanly before any swap in strict mode.
     */
    public static NarrativeValidationResult commitAll(
            QuestStage q,
            CircumstanceStage c,
            ProfessionStage p,
            ArchetypeStage a,
            DialogueStage d,
            boolean strict) {
        List<Diagnostic> allDiagnostics = new ArrayList<>();
        allDiagnostics.addAll(q.diagnostics());
        allDiagnostics.addAll(c.diagnostics());
        allDiagnostics.addAll(p.diagnostics());
        allDiagnostics.addAll(a.diagnostics());
        allDiagnostics.addAll(d.diagnostics());

        // 1. Validate candidate quests
        Map<ResourceLocation, QuestDefinition> candidateQuests = new LinkedHashMap<>(q.loaded());
        Map<ResourceLocation, String> quarantined = new LinkedHashMap<>(q.quarantined());
        Set<ResourceLocation> switchedOff = new LinkedHashSet<>(q.switchedOff());
        List<String> questErrors = new ArrayList<>(q.parseErrors());
        List<String> questWarnings = new ArrayList<>(q.parseWarnings());
        Set<ResourceLocation> failedQuests = new LinkedHashSet<>(q.failedParseIds());

        int priorQuestErrors = questErrors.size();
        Set<ResourceLocation> beforeValidators = new LinkedHashSet<>(candidateQuests.keySet());
        QuestChainValidator.validate(candidateQuests, q.excluded(), questErrors, questWarnings);
        TemplateValidator.validate(candidateQuests, questErrors);
        FailureValidator.validate(candidateQuests, questErrors);
        ObjectiveValidator.validate(candidateQuests, questErrors, questWarnings);
        Set<ResourceLocation> invalidNarrativeQuests = NarrativeContentValidator.validateQuestsStructured(
                candidateQuests, q.sources(), questErrors, questWarnings, allDiagnostics);
        GuidanceValidator.validate(candidateQuests, questWarnings);
        AgeEligibilityValidator.validate(candidateQuests, questWarnings);
        QuestDataLoader.warnOnRewardless(candidateQuests, questWarnings);
        QuestDataLoader.warnOnProjectOnlyRewards(candidateQuests, questWarnings);
        // Run TargetGateValidator in lenient-safe mode here; strict decision happens once below across all 5 sets.
        TargetGateValidator.enforce(candidateQuests, questErrors, questWarnings, false);

        for (ResourceLocation id : beforeValidators) {
            if (!candidateQuests.containsKey(id)) {
                failedQuests.add(id);
                quarantineInvalidQuest(id, q.fileOf().get(id), quarantined);
            }
        }
        // MED-09: lenient mode quarantines quests whose narrative graph / v2 checks failed!
        for (ResourceLocation badQuestId : invalidNarrativeQuests) {
            failedQuests.add(badQuestId);
            if (!strict) {
                candidateQuests.remove(badQuestId);
                quarantineInvalidQuest(badQuestId, q.fileOf().get(badQuestId), quarantined);
            }
        }
        for (int i = priorQuestErrors; i < questErrors.size(); i++) {
            String errMsg = questErrors.get(i);
            McaQuests.LOGGER.error("[MCA: Quests] {}", errMsg);
        }
        // Mirror legacy validator errors (chain/template/failure/objective/target-gate) that didn't already emit a Diagnostic
        addLegacyQuestDiagnostics(questErrors.subList(priorQuestErrors, questErrors.size()), allDiagnostics);

        // 2. Validate candidate circumstances
        Map<ResourceLocation, CircumstanceTypeDefinition> candidateCircs = new LinkedHashMap<>(c.loaded());
        List<String> circErrors = new ArrayList<>(c.parseErrors());
        List<String> circWarnings = new ArrayList<>(c.parseWarnings());
        int priorCircErrors = circErrors.size();
        Set<ResourceLocation> invalidCircs = NarrativeContentValidator.validateCircumstanceTypesStructured(
                candidateCircs, c.sources(), circErrors, circWarnings, allDiagnostics);
        Set<ResourceLocation> failedCircs = new LinkedHashSet<>(c.failedParseIds());
        failedCircs.addAll(invalidCircs);
        if (!strict) {
            invalidCircs.forEach(candidateCircs::remove);
        }
        circErrors.subList(priorCircErrors, circErrors.size())
                .forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));

        // 3. Validate candidate dialogues
        Map<ResourceLocation, DialogueTemplateDefinition> candidateDialogues = new LinkedHashMap<>(d.loaded());
        List<String> dialogueErrors = new ArrayList<>(d.parseErrors());
        List<String> dialogueWarnings = new ArrayList<>(d.parseWarnings());
        int priorDialogueErrors = dialogueErrors.size();
        Set<ResourceLocation> invalidDialogues = NarrativeContentValidator.validateDialoguesStructured(
                candidateDialogues, d.sources(), dialogueErrors, dialogueWarnings, allDiagnostics);
        if (!strict) {
            invalidDialogues.forEach(candidateDialogues::remove);
        }
        dialogueErrors.subList(priorDialogueErrors, dialogueErrors.size())
                .forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));

        // 4. Validate candidate archetypes against SURVIVING candidate quests & circumstances (never live registries!)
        Map<ResourceLocation, StoryArchetypeDefinition> candidateArchetypes = new LinkedHashMap<>(a.loaded());
        List<String> archErrors = new ArrayList<>(a.parseErrors());
        List<String> archWarnings = new ArrayList<>(a.parseWarnings());
        int priorArchErrors = archErrors.size();
        Set<ResourceLocation> invalidArchetypes = NarrativeContentValidator.validateArchetypesStructured(
                candidateArchetypes,
                candidateCircs,
                candidateQuests,
                q.excluded().keySet(),
                switchedOff,
                failedQuests,
                failedCircs,
                true,
                a.sources(),
                archErrors,
                archWarnings,
                allDiagnostics);
        if (!strict) {
            invalidArchetypes.forEach(candidateArchetypes::remove);
        }
        archErrors.subList(priorArchErrors, archErrors.size())
                .forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));

        List<String> allErrors = new ArrayList<>();
        allErrors.addAll(questErrors);
        allErrors.addAll(circErrors);
        allErrors.addAll(p.parseErrors());
        allErrors.addAll(archErrors);
        allErrors.addAll(dialogueErrors);

        List<String> allWarnings = new ArrayList<>();
        allWarnings.addAll(questWarnings);
        allWarnings.addAll(circWarnings);
        allWarnings.addAll(archWarnings);
        allWarnings.addAll(dialogueWarnings);

        candidateQuests.keySet().forEach(quarantined::remove);
        q.excluded().keySet().forEach(quarantined::remove);
        candidateQuests.keySet().forEach(switchedOff::remove);

        int optionalAbsentCount = q.excluded().size()
                + (int) allDiagnostics.stream().filter(diag -> diag.category() == Category.OPTIONAL_ABSENCE).count();
        int disabledBuiltinCount = switchedOff.size();

        NarrativeValidationResult result = new NarrativeValidationResult(
                allDiagnostics,
                candidateQuests.size(),
                candidateCircs.size(),
                p.loaded().size(),
                candidateArchetypes.size(),
                candidateDialogues.size(),
                quarantined.size(),
                optionalAbsentCount,
                disabledBuiltinCount);
        NarrativeValidationResult.recordLastResult(result);

        if (strict && !allErrors.isEmpty()) {
            // Leave ALL five live registries completely untouched (MED-09).
            throw new QuestValidationException(allErrors.get(0));
        }

        // 5. Publish atomically on the server thread with zero callbacks between swaps.
        q.unavailable().publish();
        OptionalModNamespaces.report("quest", q.absentMods());

        Map<ResourceLocation, String> survivingSources = new LinkedHashMap<>();
        candidateQuests.keySet().forEach(id -> {
            String src = q.sources().get(id);
            if (src != null) {
                survivingSources.put(id, src);
            }
        });

        CircumstanceTypeRegistry.replaceAll(candidateCircs);
        ProfessionCategoryRegistry.setCategories(p.loaded());
        NarrativeDialogueRegistry.setTemplates(candidateDialogues);
        QuestRegistry.replaceAll(candidateQuests, questErrors, questWarnings, quarantined, survivingSources, switchedOff);
        StoryArchetypeRegistry.replaceAll(candidateArchetypes);
        NarrativeContentValidator.recordLastValidation(allErrors, allWarnings);

        questWarnings.stream()
                .filter(w -> !QuestDataLoader.isSuppressedBundledAnyRelativeWarning(w, q.fileOf(), q.manager()))
                .forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        circWarnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        archWarnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        dialogueWarnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));

        McaQuests.LOGGER.info(
                "Loaded {} quest(s), {} circumstance(s), {} profession category(ies), {} archetype(s), {} dialogue(s) "
                        + "with {} error(s), {} warning(s), {} quarantined.",
                candidateQuests.size(), candidateCircs.size(), p.loaded().size(),
                candidateArchetypes.size(), candidateDialogues.size(),
                allErrors.size(), allWarnings.size(), quarantined.size());
        return result;
    }

    /**
     * Standalone single-loader publication for tests calling {@code new QuestDataLoader().apply(...)}.
     * Uses the identical quest validation, graph quarantine, and strict-mode rollback contract.
     */
    public static NarrativeValidationResult publishQuestsStandalone(QuestStage q, boolean strict) {
        List<Diagnostic> allDiagnostics = new ArrayList<>(q.diagnostics());
        Map<ResourceLocation, QuestDefinition> candidateQuests = new LinkedHashMap<>(q.loaded());
        Map<ResourceLocation, String> quarantined = new LinkedHashMap<>(q.quarantined());
        Set<ResourceLocation> switchedOff = new LinkedHashSet<>(q.switchedOff());
        List<String> errors = new ArrayList<>(q.parseErrors());
        List<String> warnings = new ArrayList<>(q.parseWarnings());

        int priorErrors = errors.size();
        Set<ResourceLocation> beforeValidators = new LinkedHashSet<>(candidateQuests.keySet());
        QuestChainValidator.validate(candidateQuests, q.excluded(), errors, warnings);
        TemplateValidator.validate(candidateQuests, errors);
        FailureValidator.validate(candidateQuests, errors);
        ObjectiveValidator.validate(candidateQuests, errors, warnings);
        Set<ResourceLocation> invalidNarrativeQuests = NarrativeContentValidator.validateQuestsStructured(
                candidateQuests, q.sources(), errors, warnings, allDiagnostics);
        GuidanceValidator.validate(candidateQuests, warnings);
        AgeEligibilityValidator.validate(candidateQuests, warnings);
        QuestDataLoader.warnOnRewardless(candidateQuests, warnings);
        QuestDataLoader.warnOnProjectOnlyRewards(candidateQuests, warnings);
        TargetGateValidator.enforce(candidateQuests, errors, warnings, false);

        for (ResourceLocation id : beforeValidators) {
            if (!candidateQuests.containsKey(id)) {
                quarantineInvalidQuest(id, q.fileOf().get(id), quarantined);
            }
        }
        for (ResourceLocation badQuestId : invalidNarrativeQuests) {
            if (!strict) {
                candidateQuests.remove(badQuestId);
                quarantineInvalidQuest(badQuestId, q.fileOf().get(badQuestId), quarantined);
            }
        }
        errors.subList(priorErrors, errors.size())
                .forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        addLegacyQuestDiagnostics(errors.subList(priorErrors, errors.size()), allDiagnostics);

        candidateQuests.keySet().forEach(quarantined::remove);
        q.excluded().keySet().forEach(quarantined::remove);
        candidateQuests.keySet().forEach(switchedOff::remove);

        NarrativeValidationResult result = new NarrativeValidationResult(
                allDiagnostics,
                candidateQuests.size(),
                CircumstanceTypeRegistry.size(),
                ProfessionCategoryRegistry.size(),
                StoryArchetypeRegistry.size(),
                NarrativeDialogueRegistry.size(),
                quarantined.size(),
                q.excluded().size(),
                switchedOff.size());
        NarrativeValidationResult.recordLastResult(result);

        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }

        q.unavailable().publish();
        OptionalModNamespaces.report("quest", q.absentMods());
        Map<ResourceLocation, String> survivingSources = new LinkedHashMap<>();
        candidateQuests.keySet().forEach(id -> {
            String src = q.sources().get(id);
            if (src != null) {
                survivingSources.put(id, src);
            }
        });
        QuestRegistry.replaceAll(candidateQuests, errors, warnings, quarantined, survivingSources, switchedOff);
        warnings.stream()
                .filter(w -> !QuestDataLoader.isSuppressedBundledAnyRelativeWarning(w, q.fileOf(), q.manager()))
                .forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        McaQuests.LOGGER.info("Loaded {} MCA quest(s) with {} error(s), {} warning(s).",
                candidateQuests.size(), errors.size(), warnings.size());
        return result;
    }

    private static void quarantineInvalidQuest(ResourceLocation id, @Nullable ResourceLocation fileId,
                                               Map<ResourceLocation, String> quarantined) {
        quarantined.putIfAbsent(id, "");
        if (fileId != null) {
            quarantined.putIfAbsent(fileId, "");
        }
    }

    private static void addLegacyQuestDiagnostics(List<String> newErrors, List<Diagnostic> out) {
        for (String msg : newErrors) {
            // Structured narrative errors already begin with "[ERROR] [" and are already in `out`.
            if (msg.startsWith("[ERROR] [")) {
                continue;
            }
            out.add(new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR,
                    "unknown", "quest", null, "", msg));
        }
    }
}
