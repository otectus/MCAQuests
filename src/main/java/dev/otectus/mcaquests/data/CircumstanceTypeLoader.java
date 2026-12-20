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
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reloads persistent circumstance type definitions from {@code data/<ns>/mcaquests/circumstances/*.json}.
 */
public final class CircumstanceTypeLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/circumstances";
    @Nullable
    private final NarrativeReloadBatch batch;

    public CircumstanceTypeLoader() {
        this(null);
    }

    CircumstanceTypeLoader(@Nullable NarrativeReloadBatch batch) {
        super(GSON, DIRECTORY);
        this.batch = batch;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        NarrativeReloadBatch.CircumstanceStage stage = parseStage(files, manager);
        if (batch != null) {
            batch.submitCircumstances(stage);
            return;
        }
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, CircumstanceTypeDefinition> loaded = new LinkedHashMap<>(stage.loaded());
        List<String> errors = new ArrayList<>(stage.parseErrors());
        List<String> warnings = new ArrayList<>(stage.parseWarnings());
        List<Diagnostic> diagnostics = new ArrayList<>(stage.diagnostics());

        int prior = errors.size();
        Set<ResourceLocation> invalid = NarrativeContentValidator.validateCircumstanceTypesStructured(
                loaded, stage.sources(), errors, warnings, diagnostics);
        errors.subList(prior, errors.size()).forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }
        invalid.forEach(loaded::remove);
        warnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        CircumstanceTypeRegistry.replaceAll(loaded);
        McaQuests.LOGGER.info("Loaded {} circumstance type(s) with {} error(s), {} warning(s).",
                loaded.size(), errors.size(), warnings.size());
    }

    static NarrativeReloadBatch.CircumstanceStage parseStage(Map<ResourceLocation, JsonElement> files,
                                                             @Nullable ResourceManager manager) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        Map<ResourceLocation, CircumstanceTypeDefinition> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        Set<ResourceLocation> failedParseIds = new LinkedHashSet<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            String pack = manager == null ? "unknown" : UnavailableContent.sourceOf(manager, DIRECTORY, fileId);
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                String msg = "Circumstance '" + fileId + "': " + newerFormat.get();
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "circumstance", fileId, "", newerFormat.get()));
                failedParseIds.add(fileId);
                continue;
            }
            String[] failure = new String[1];
            Optional<CircumstanceTypeDefinition> parsed = StrictCodecs.parse(
                    CircumstanceTypeDefinition.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                String msg = "Circumstance '" + fileId + "': " + failure[0];
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "circumstance", fileId, "", failure[0] == null ? "parse failure" : failure[0]));
                failedParseIds.add(fileId);
                continue;
            }
            CircumstanceTypeDefinition def = parsed.get();
            if (loaded.containsKey(def.id())) {
                String msg = "Duplicate circumstance id '" + def.id() + "' (from " + fileId + ")";
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR,
                        pack, "circumstance", def.id(), "id", "duplicate circumstance id from " + fileId));
                continue;
            }
            loaded.put(def.id(), def);
            if (manager != null) {
                sources.put(def.id(), pack);
            }
        }
        return new NarrativeReloadBatch.CircumstanceStage(loaded, sources, failedParseIds, errors, warnings, diagnostics);
    }
}
