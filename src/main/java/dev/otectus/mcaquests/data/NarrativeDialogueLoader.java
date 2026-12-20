package dev.otectus.mcaquests.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Category;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Diagnostic;
import dev.otectus.mcaquests.data.NarrativeValidationResult.Severity;
import dev.otectus.mcaquests.narrative.dialogue.DialogueTemplateDefinition;
import dev.otectus.mcaquests.narrative.dialogue.NarrativeDialogueRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reloads role- and knowledge-scoped narrative dialogue templates from
 * {@code data/<ns>/mcaquests/narrative_dialogue/*.json}.
 */
public final class NarrativeDialogueLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/narrative_dialogue";
    @Nullable
    private final NarrativeReloadBatch batch;

    public NarrativeDialogueLoader() {
        this(null);
    }

    NarrativeDialogueLoader(@Nullable NarrativeReloadBatch batch) {
        super(GSON, DIRECTORY);
        this.batch = batch;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        NarrativeReloadBatch.DialogueStage stage = parseStage(files, manager);
        if (batch != null) {
            batch.submitDialogues(stage);
            return;
        }
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, DialogueTemplateDefinition> loaded = new LinkedHashMap<>(stage.loaded());
        List<String> errors = new ArrayList<>(stage.parseErrors());
        List<String> warnings = new ArrayList<>(stage.parseWarnings());
        List<Diagnostic> diagnostics = new ArrayList<>(stage.diagnostics());

        int prior = errors.size();
        Set<ResourceLocation> invalid = NarrativeContentValidator.validateDialoguesStructured(
                loaded, stage.sources(), errors, warnings, diagnostics);
        errors.subList(prior, errors.size()).forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }
        invalid.forEach(loaded::remove);
        warnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        NarrativeDialogueRegistry.setTemplates(loaded);
        McaQuests.LOGGER.info("Loaded {} narrative dialogue template(s) with {} error(s), {} warning(s).",
                loaded.size(), errors.size(), warnings.size());
    }

    static NarrativeReloadBatch.DialogueStage parseStage(Map<ResourceLocation, JsonElement> files,
                                                         @Nullable ResourceManager manager) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        Map<ResourceLocation, DialogueTemplateDefinition> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            String pack = manager == null ? "unknown" : UnavailableContent.sourceOf(manager, DIRECTORY, fileId);
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                String msg = "Dialogue template '" + fileId + "': " + newerFormat.get();
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "narrative_dialogue", fileId, "", newerFormat.get()));
                continue;
            }
            String[] failure = new String[1];
            Optional<DialogueTemplateDefinition> parsed = StrictCodecs.parse(
                    DialogueTemplateDefinition.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                String msg = "Dialogue template '" + fileId + "': " + failure[0];
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "narrative_dialogue", fileId, "", failure[0] == null ? "parse failure" : failure[0]));
                continue;
            }
            DialogueTemplateDefinition def = parsed.get();
            if (loaded.containsKey(def.id())) {
                String msg = "Duplicate dialogue template id '" + def.id() + "' (from " + fileId + ")";
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR,
                        pack, "narrative_dialogue", def.id(), "id", "duplicate dialogue template id from " + fileId));
                continue;
            }
            loaded.put(def.id(), def);
            if (manager != null) {
                sources.put(def.id(), pack);
            }
        }
        return new NarrativeReloadBatch.DialogueStage(loaded, sources, errors, warnings, diagnostics);
    }
}
