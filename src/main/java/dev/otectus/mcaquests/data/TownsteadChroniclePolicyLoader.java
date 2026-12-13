package dev.otectus.mcaquests.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.quest.townstead.TownsteadChroniclePolicy;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Datapack reload listener for {@link TownsteadChroniclePolicy}, loaded from
 * {@code data/<ns>/mcaquests/townstead_chronicles/*.json} (1.8.2). Follows {@code VoiceLoader}: the
 * {@code enableDefaultQuestPack} filter applies, and a malformed policy is dropped with an error unless
 * {@code strictJsonValidation} says otherwise.
 */
@Mod.EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class TownsteadChroniclePolicyLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    private static final String DIRECTORY = "mcaquests/townstead_chronicles";

    public TownsteadChroniclePolicyLoader() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new TownsteadChroniclePolicyLoader());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, TownsteadChroniclePolicy> loaded = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            var refusal = FormatVersion.refusal(entry.getValue());
            if (refusal.isPresent()) {
                String error = "Townstead chronicle policy '" + fileId + "': " + refusal.get();
                McaQuests.LOGGER.error("[MCA: Quests] {}", error);
                if (strict) {
                    throw new QuestValidationException(error);
                }
                continue;
            }
            StrictCodecs.parse(TownsteadChroniclePolicy.CODEC, JsonOps.INSTANCE, entry.getValue(), message -> {
                String error = "Townstead chronicle policy '" + fileId + "': " + message;
                McaQuests.LOGGER.error("[MCA: Quests] {}", error);
                if (strict) {
                    throw new QuestValidationException(error);
                }
            }).ifPresent(policy -> loaded.put(fileId, policy));
        }
        TownsteadChroniclePolicy.replaceAll(loaded);
        McaQuests.LOGGER.debug("Loaded {} Townstead chronicle polic(ies).", loaded.size());
    }
}
