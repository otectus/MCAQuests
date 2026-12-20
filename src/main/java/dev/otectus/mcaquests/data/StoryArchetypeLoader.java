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
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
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
 * Reloads emergent story archetypes from {@code data/<ns>/mcaquests/story_archetypes/*.json}.
 */
public final class StoryArchetypeLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/story_archetypes";
    @Nullable
    private final NarrativeReloadBatch batch;

    public StoryArchetypeLoader() {
        this(null);
    }

    StoryArchetypeLoader(@Nullable NarrativeReloadBatch batch) {
        super(GSON, DIRECTORY);
        this.batch = batch;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        NarrativeReloadBatch.ArchetypeStage stage = parseStage(files, manager);
        if (batch != null) {
            batch.submitArchetypes(stage);
            return;
        }
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, StoryArchetypeDefinition> loaded = new LinkedHashMap<>(stage.loaded());
        List<String> errors = new ArrayList<>(stage.parseErrors());
        List<String> warnings = new ArrayList<>(stage.parseWarnings());
        List<Diagnostic> diagnostics = new ArrayList<>(stage.diagnostics());

        Map<ResourceLocation, CircumstanceTypeDefinition> circs = new LinkedHashMap<>();
        CircumstanceTypeRegistry.all().forEach(c -> circs.put(c.id(), c));
        Map<ResourceLocation, QuestDefinition> quests = new LinkedHashMap<>();
        QuestRegistry.all().forEach(q -> quests.put(q.id(), q));

        int prior = errors.size();
        Set<ResourceLocation> invalid = NarrativeContentValidator.validateArchetypesStructured(
                loaded, circs, quests, Set.of(), Set.of(), QuestRegistry.quarantined().keySet(), Set.of(),
                false, stage.sources(), errors, warnings, diagnostics);
        errors.subList(prior, errors.size()).forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }
        invalid.forEach(loaded::remove);
        warnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        NarrativeContentValidator.recordLastValidation(errors, warnings);
        StoryArchetypeRegistry.replaceAll(loaded);
        McaQuests.LOGGER.info("Loaded {} story archetype(s) with {} error(s), {} warning(s).",
                loaded.size(), errors.size(), warnings.size());
    }

    static NarrativeReloadBatch.ArchetypeStage parseStage(Map<ResourceLocation, JsonElement> files,
                                                          @Nullable ResourceManager manager) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        Map<ResourceLocation, StoryArchetypeDefinition> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            String pack = manager == null ? "unknown" : UnavailableContent.sourceOf(manager, DIRECTORY, fileId);
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                String msg = "Story archetype '" + fileId + "': " + newerFormat.get();
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "story_archetype", fileId, "", newerFormat.get()));
                continue;
            }
            String[] failure = new String[1];
            Optional<StoryArchetypeDefinition> parsed = StrictCodecs.parse(
                    StoryArchetypeDefinition.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                String msg = "Story archetype '" + fileId + "': " + failure[0];
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.SYNTAX_ERROR,
                        pack, "story_archetype", fileId, "", failure[0] == null ? "parse failure" : failure[0]));
                continue;
            }
            StoryArchetypeDefinition def = parsed.get();
            if (loaded.containsKey(def.id())) {
                String msg = "Duplicate story archetype id '" + def.id() + "' (from " + fileId + ")";
                errors.add(msg);
                McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
                diagnostics.add(new Diagnostic(Severity.ERROR, Category.VALIDATION_ERROR,
                        pack, "story_archetype", def.id(), "id", "duplicate story archetype id from " + fileId));
                continue;
            }
            loaded.put(def.id(), def);
            if (manager != null) {
                sources.put(def.id(), pack);
            }
        }
        return new NarrativeReloadBatch.ArchetypeStage(loaded, sources, errors, warnings, diagnostics);
    }
}
