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
import dev.otectus.mcaquests.narrative.profession.ProfessionCategory;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategoryRegistry;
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

/**
 * Reloads profession category mappings from {@code data/<ns>/mcaquests/profession_categories/*.json}.
 */
public final class ProfessionCategoryLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/profession_categories";
    @Nullable
    private final NarrativeReloadBatch batch;

    public ProfessionCategoryLoader() {
        this(null);
    }

    ProfessionCategoryLoader(@Nullable NarrativeReloadBatch batch) {
        super(GSON, DIRECTORY);
        this.batch = batch;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        NarrativeReloadBatch.ProfessionStage stage = parseStage(files, manager);
        if (batch != null) {
            batch.submitProfessions(stage);
            return;
        }
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        if (strict && !stage.parseErrors().isEmpty()) {
            throw new QuestValidationException(stage.parseErrors().get(stage.parseErrors().size() - 1));
        }
        ProfessionCategoryRegistry.setCategories(stage.loaded());
        McaQuests.LOGGER.info("Loaded {} profession category definition(s) with {} error(s).",
                stage.loaded().size(), stage.parseErrors().size());
    }

    static NarrativeReloadBatch.ProfessionStage parseStage(Map<ResourceLocation, JsonElement> files,
                                                           @Nullable ResourceManager manager) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        Map<ResourceLocation, ProfessionCategory> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            String pack = manager == null ? "unknown" : UnavailableContent.sourceOf(manager, DIRECTORY, fileId);
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                String msg = "Profession category '" + fileId + "': " + newerFormat.get();
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "profession_category", fileId, "", newerFormat.get()));
                continue;
            }
            String[] failure = new String[1];
            Optional<ProfessionCategory> parsed = StrictCodecs.parse(
                    ProfessionCategory.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                String msg = "Profession category '" + fileId + "': " + failure[0];
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "profession_category", fileId, "", failure[0] == null ? "parse failure" : failure[0]));
                continue;
            }
            ProfessionCategory cat = parsed.get();
            if (loaded.containsKey(cat.id())) {
                String msg = "Duplicate profession category id '" + cat.id() + "' (from " + fileId + ")";
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR,
                        pack, "profession_category", cat.id(), "id", "duplicate profession category id from " + fileId));
                continue;
            }
            loaded.put(cat.id(), cat);
            if (manager != null) {
                sources.put(cat.id(), pack);
            }
        }
        return new NarrativeReloadBatch.ProfessionStage(loaded, sources, errors, diagnostics);
    }
}
