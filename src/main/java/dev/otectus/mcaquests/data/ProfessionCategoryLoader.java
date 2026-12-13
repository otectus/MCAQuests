package dev.otectus.mcaquests.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategory;
import dev.otectus.mcaquests.narrative.profession.ProfessionCategoryRegistry;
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
 * Reloads profession category mappings from {@code data/<ns>/mcaquests/profession_categories/*.json}.
 */
public final class ProfessionCategoryLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mcaquests/profession_categories";

    public ProfessionCategoryLoader() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, ProfessionCategory> loaded = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            if (newerFormat.isPresent()) {
                recordError(errors, strict, "Profession category '" + fileId + "': " + newerFormat.get());
                continue;
            }
            String[] failure = new String[1];
            Optional<ProfessionCategory> parsed = StrictCodecs.parse(
                    ProfessionCategory.CODEC, JsonOps.INSTANCE, entry.getValue(), msg -> failure[0] = msg);
            if (parsed.isEmpty()) {
                recordError(errors, strict, "Profession category '" + fileId + "': " + failure[0]);
                continue;
            }
            ProfessionCategory cat = parsed.get();
            if (loaded.containsKey(cat.id())) {
                recordError(errors, strict, "Duplicate profession category id '" + cat.id() + "' (from " + fileId + ")");
                continue;
            }
            loaded.put(cat.id(), cat);
        }

        ProfessionCategoryRegistry.setCategories(loaded);
        McaQuests.LOGGER.info("Loaded {} profession category definition(s) with {} error(s).",
                loaded.size(), errors.size());
    }

    private static void recordError(List<String> errors, boolean strict, String msg) {
        errors.add(msg);
        McaQuests.LOGGER.error("[MCA: Quests] {}", msg);
        if (strict) {
            throw new QuestValidationException(msg);
        }
    }
}
