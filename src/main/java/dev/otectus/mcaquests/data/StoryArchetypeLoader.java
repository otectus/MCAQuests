package dev.otectus.mcaquests.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeDefinition;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceTypeRegistry;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeDefinition;
import dev.otectus.mcaquests.narrative.director.StoryArchetypeRegistry;
import dev.otectus.mcaquests.quest.QuestDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reloads emergent story archetypes from {@code data/<ns>/mcaquests/story_archetypes/*.json}.
 */
public final class StoryArchetypeLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/story_archetypes";

    public StoryArchetypeLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, StoryArchetypeDefinition> loaded = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                recordError(errors, strict, "Story archetype '" + fileId + "': " + newerFormat.get());
                continue;
            }
            String[] failure = new String[1];
            Optional<StoryArchetypeDefinition> parsed = StrictCodecs.parse(
                    StoryArchetypeDefinition.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                recordError(errors, strict, "Story archetype '" + fileId + "': " + failure[0]);
                continue;
            }
            StoryArchetypeDefinition def = parsed.get();
            if (loaded.containsKey(def.id())) {
                recordError(errors, strict, "Duplicate story archetype id '" + def.id() + "' (from " + fileId + ")");
                continue;
            }
            loaded.put(def.id(), def);
        }

        Map<ResourceLocation, CircumstanceTypeDefinition> circs = new LinkedHashMap<>();
        CircumstanceTypeRegistry.all().forEach(c -> circs.put(c.id(), c));
        Map<ResourceLocation, QuestDefinition> quests = new LinkedHashMap<>();
        QuestRegistry.all().forEach(q -> quests.put(q.id(), q));

        int prior = errors.size();
        NarrativeContentValidator.validateArchetypes(loaded, circs, quests, errors, warnings);
        errors.subList(prior, errors.size()).forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }
        warnings.forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        NarrativeContentValidator.recordLastValidation(errors, warnings);
        StoryArchetypeRegistry.replaceAll(loaded);
        McaQuests.LOGGER.info("Loaded {} story archetype(s) with {} error(s), {} warning(s).",
                loaded.size(), errors.size(), warnings.size());
    }

    private static void recordError(List<String> errors, boolean strict, String msg) {
        errors.add(msg);
        McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
        if (strict) {
            throw new QuestValidationException(msg);
        }
    }
}
