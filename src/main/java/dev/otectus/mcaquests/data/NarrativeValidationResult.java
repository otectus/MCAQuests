package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic, pack-grouped validation and recovery report shared by datapack reloads and
 * {@code /mcaquests validate} (HV-04, MED-09, MED-10).
 */
public final class NarrativeValidationResult {

    public enum Severity {
        ERROR,
        WARNING,
        INFO
    }

    public enum Category {
        SYNTAX_ERROR,
        VALIDATION_ERROR,
        OPTIONAL_ABSENCE,
        DISABLED_BUILTIN,
        WARNING
    }

    public record Diagnostic(
            Severity severity,
            Category category,
            String sourcePack,
            String resourceKind,
            @Nullable ResourceLocation definitionId,
            String fieldPath,
            String reason) implements Comparable<Diagnostic> {

        private static final Comparator<Diagnostic> ORDER = Comparator
                .comparing((Diagnostic d) -> d.sourcePack == null ? "" : d.sourcePack)
                .thenComparing(d -> d.resourceKind == null ? "" : d.resourceKind)
                .thenComparing(d -> d.definitionId == null ? "" : d.definitionId.toString())
                .thenComparing(d -> d.fieldPath == null ? "" : d.fieldPath)
                .thenComparing(Diagnostic::severity)
                .thenComparing(Diagnostic::category)
                .thenComparing(d -> d.reason == null ? "" : d.reason);

        public Diagnostic {
            sourcePack = (sourcePack == null || sourcePack.isBlank()) ? "unknown" : sourcePack;
            resourceKind = (resourceKind == null || resourceKind.isBlank()) ? "content" : resourceKind;
            fieldPath = fieldPath == null ? "" : fieldPath;
            reason = reason == null ? "" : reason;
        }

        @Override
        public int compareTo(Diagnostic other) {
            return ORDER.compare(this, other);
        }

        public String formatLine() {
            StringBuilder sb = new StringBuilder();
            sb.append('[').append(severity.name()).append("] ")
                    .append('[').append(sourcePack).append("] ")
                    .append(resourceKind);
            if (definitionId != null) {
                sb.append(' ').append(definitionId);
            }
            if (!fieldPath.isEmpty()) {
                sb.append(" (").append(fieldPath).append(')');
            }
            sb.append(": ").append(reason);
            return sb.toString();
        }
    }

    public static final NarrativeValidationResult EMPTY = new NarrativeValidationResult(
            List.of(), 0, 0, 0, 0, 0, 0, 0, 0);

    private static volatile NarrativeValidationResult lastResult = EMPTY;

    private final List<Diagnostic> diagnostics;
    private final int loadedQuests;
    private final int loadedCircumstances;
    private final int loadedProfessions;
    private final int loadedArchetypes;
    private final int loadedDialogues;
    private final int quarantinedCount;
    private final int optionalAbsentCount;
    private final int disabledBuiltinCount;

    public NarrativeValidationResult(
            List<Diagnostic> diagnostics,
            int loadedQuests,
            int loadedCircumstances,
            int loadedProfessions,
            int loadedArchetypes,
            int loadedDialogues,
            int quarantinedCount,
            int optionalAbsentCount,
            int disabledBuiltinCount) {
        List<Diagnostic> sorted = new ArrayList<>(diagnostics);
        Collections.sort(sorted);
        this.diagnostics = Collections.unmodifiableList(sorted);
        this.loadedQuests = loadedQuests;
        this.loadedCircumstances = loadedCircumstances;
        this.loadedProfessions = loadedProfessions;
        this.loadedArchetypes = loadedArchetypes;
        this.loadedDialogues = loadedDialogues;
        this.quarantinedCount = quarantinedCount;
        this.optionalAbsentCount = optionalAbsentCount;
        this.disabledBuiltinCount = disabledBuiltinCount;
    }

    public static NarrativeValidationResult lastResult() {
        return lastResult;
    }

    public static void recordLastResult(NarrativeValidationResult result) {
        lastResult = result == null ? EMPTY : result;
    }

    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }

    public List<Diagnostic> errors() {
        return diagnostics.stream().filter(d -> d.severity() == Severity.ERROR).toList();
    }

    public List<Diagnostic> warnings() {
        return diagnostics.stream().filter(d -> d.severity() == Severity.WARNING).toList();
    }

    public List<Diagnostic> optionalAbsences() {
        return diagnostics.stream().filter(d -> d.category() == Category.OPTIONAL_ABSENCE).toList();
    }

    public List<Diagnostic> disabledBuiltins() {
        return diagnostics.stream().filter(d -> d.category() == Category.DISABLED_BUILTIN).toList();
    }

    public boolean hasErrors() {
        return diagnostics.stream().anyMatch(d -> d.severity() == Severity.ERROR);
    }

    public List<String> errorMessages() {
        return errors().stream().map(Diagnostic::formatLine).toList();
    }

    public List<String> warningMessages() {
        return warnings().stream().map(Diagnostic::formatLine).toList();
    }

    public int loadedQuests() {
        return loadedQuests;
    }

    public int loadedCircumstances() {
        return loadedCircumstances;
    }

    public int loadedProfessions() {
        return loadedProfessions;
    }

    public int loadedArchetypes() {
        return loadedArchetypes;
    }

    public int loadedDialogues() {
        return loadedDialogues;
    }

    public int quarantinedCount() {
        return quarantinedCount;
    }

    public int optionalAbsentCount() {
        return optionalAbsentCount;
    }

    public int disabledBuiltinCount() {
        return disabledBuiltinCount;
    }

    /** Groups diagnostics deterministically by source pack name. */
    public Map<String, List<Diagnostic>> groupedByPack() {
        Map<String, List<Diagnostic>> grouped = new LinkedHashMap<>();
        for (Diagnostic d : diagnostics) {
            grouped.computeIfAbsent(d.sourcePack(), k -> new ArrayList<>()).add(d);
        }
        return grouped;
    }

    /** Formats a deterministic operator summary suitable for both validate and reload commands. */
    public List<String> formatSummaryLines(int pausedLiveCopies) {
        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT,
                "Content summary: quests=%d circumstances=%d professions=%d archetypes=%d dialogues=%d "
                        + "| errors=%d warnings=%d quarantined=%d optional_absent=%d disabled_builtin=%d paused_copies=%d",
                loadedQuests, loadedCircumstances, loadedProfessions, loadedArchetypes, loadedDialogues,
                errors().size(), warnings().size(), quarantinedCount, optionalAbsentCount,
                disabledBuiltinCount, Math.max(0, pausedLiveCopies)));
        Map<String, List<Diagnostic>> byPack = groupedByPack();
        for (Map.Entry<String, List<Diagnostic>> entry : byPack.entrySet()) {
            long packErrors = entry.getValue().stream().filter(d -> d.severity() == Severity.ERROR).count();
            long packWarnings = entry.getValue().stream().filter(d -> d.severity() == Severity.WARNING).count();
            long packOptional = entry.getValue().stream().filter(d -> d.category() == Category.OPTIONAL_ABSENCE).count();
            long packDisabled = entry.getValue().stream().filter(d -> d.category() == Category.DISABLED_BUILTIN).count();
            if (packErrors == 0 && packWarnings == 0 && packOptional == 0 && packDisabled == 0) {
                continue;
            }
            lines.add(String.format(Locale.ROOT,
                    "Pack [%s]: errors=%d warnings=%d optional_absent=%d disabled_builtin=%d",
                    entry.getKey(), packErrors, packWarnings, packOptional, packDisabled));
        }
        return lines;
    }

    /** Counts how many active quest copies across online players are currently paused/quarantined. */
    public static int countPausedLiveCopies(@Nullable MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        int paused = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Optional<PlayerQuestData> dataOpt = QuestCapabilities.get(player);
            if (dataOpt.isEmpty()) {
                continue;
            }
            for (ActiveQuest aq : dataOpt.get().active()) {
                if (aq.isGraphQuarantined()) {
                    paused++;
                    continue;
                }
                Optional<QuestDefinition> defOpt = QuestRegistry.get(aq.questId());
                if (defOpt.isEmpty()) {
                    paused++;
                    continue;
                }
                if (aq.graphState() != null) {
                    Optional<QuestGraphDefinition> g = defOpt.get().narrativeMeta().flatMap(QuestNarrativeMeta::graph);
                    if (g.isEmpty() || g.get().node(aq.graphState().currentNodeId()).isEmpty()) {
                        paused++;
                    }
                }
            }
        }
        return paused;
    }
}
