package dev.otectus.mcaquests.quest.townstead;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Which MCA: Quests outcomes are recorded in Townstead's Chronicles, and under which story trigger (1.8.2).
 * Loaded from {@code data/<ns>/mcaquests/townstead_chronicles/*.json}:
 *
 * <pre>{@code
 * {
 *   "outcome": "quest_completed",
 *   "trigger": "mcaquests:quest_completed",
 *   "categories": ["townstead"],
 *   "magnitude": 1.0
 * }
 * }</pre>
 *
 * <p>The trigger key names a story template in Townstead's own format ({@code data/<ns>/chronicle_event/}, trigger
 * type {@code external}); the template decides the headline, who witnesses it, and how often one player can make
 * the news ({@code cooldown_days}). A key in the {@code townstead}, {@code minecraft} or {@code cd} namespace is
 * refused here, as Townstead refuses it. An outcome matches when it is the policy's kind, its definition is in
 * {@code ids} (when listed), in one of {@code categories} (when listed) and not in {@code exclude}. The first
 * matching policy, by file id, wins.
 */
public record TownsteadChroniclePolicy(Outcome outcome, String trigger, List<ResourceLocation> ids,
                                       List<String> categories, List<ResourceLocation> exclude, float magnitude) {

    /** What happened. */
    public enum Outcome {
        QUEST_COMPLETED, PROJECT_COMPLETED, SITUATION_RESOLVED;

        static final Codec<Outcome> CODEC = Codec.STRING.flatXmap(raw -> {
            for (Outcome outcome : values()) {
                if (outcome.name().equalsIgnoreCase(raw)) {
                    return DataResult.success(outcome);
                }
            }
            return DataResult.error(() -> "Unknown chronicle outcome '" + raw
                    + "'; expected quest_completed, project_completed or situation_resolved");
        }, outcome -> DataResult.success(outcome.name().toLowerCase(Locale.ROOT)));
    }

    private static final MapCodec<TownsteadChroniclePolicy> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Outcome.CODEC.fieldOf("outcome").forGetter(TownsteadChroniclePolicy::outcome),
                    Codec.STRING.fieldOf("trigger").forGetter(TownsteadChroniclePolicy::trigger),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC.listOf(), "ids", List.of())
                            .forGetter(TownsteadChroniclePolicy::ids),
                    StrictCodecs.strictOptional(Codec.STRING.listOf(), "categories", List.of())
                            .forGetter(TownsteadChroniclePolicy::categories),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC.listOf(), "exclude", List.of())
                            .forGetter(TownsteadChroniclePolicy::exclude),
                    StrictCodecs.strictOptional(Codec.floatRange(0f, 100f), "magnitude", 1.0f)
                            .forGetter(TownsteadChroniclePolicy::magnitude)
            ).apply(instance, TownsteadChroniclePolicy::new));

    public static final Codec<TownsteadChroniclePolicy> CODEC = BASE.flatXmap(TownsteadChroniclePolicy::validate,
            DataResult::success).codec();

    public TownsteadChroniclePolicy {
        ids = List.copyOf(ids);
        categories = List.copyOf(categories);
        exclude = List.copyOf(exclude);
    }

    private static DataResult<TownsteadChroniclePolicy> validate(TownsteadChroniclePolicy policy) {
        ResourceLocation key = ResourceLocation.tryParse(policy.trigger);
        if (key == null || policy.trigger.indexOf(':') <= 0) {
            return DataResult.error(() -> "townstead_chronicles 'trigger' must be a namespaced key, got '"
                    + policy.trigger + "'");
        }
        String namespace = key.getNamespace();
        if (namespace.equals("townstead") || namespace.equals("minecraft") || namespace.equals("cd")) {
            return DataResult.error(() -> "townstead_chronicles 'trigger' cannot be in the '" + namespace
                    + "' namespace; Townstead only accepts other mods' own keys");
        }
        return DataResult.success(policy);
    }

    /** True when an outcome of this kind, for this definition, is selected by this policy. */
    public boolean matches(Outcome kind, ResourceLocation definition, Optional<String> category) {
        if (kind != outcome || exclude.contains(definition)) {
            return false;
        }
        if (!ids.isEmpty() && !ids.contains(definition)) {
            return false;
        }
        return categories.isEmpty() || category.map(categories::contains).orElse(false);
    }

    // --- the loaded set ------------------------------------------------------------------------------

    private static volatile List<TownsteadChroniclePolicy> loaded = List.of();

    /** Replaces the loaded policies, in file-id order. */
    public static void replaceAll(Map<ResourceLocation, TownsteadChroniclePolicy> policies) {
        loaded = policies.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue).toList();
    }

    /** The first policy that selects this outcome. */
    public static Optional<TownsteadChroniclePolicy> select(Outcome kind, ResourceLocation definition,
                                                            Optional<String> category) {
        for (TownsteadChroniclePolicy policy : loaded) {
            if (policy.matches(kind, definition, category)) {
                return Optional.of(policy);
            }
        }
        return Optional.empty();
    }

    /** How many policies are loaded, for diagnostics. */
    public static int count() {
        return loaded.size();
    }
}
