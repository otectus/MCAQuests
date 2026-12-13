package dev.otectus.mcaquests.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.quest.IntegrationRequirements;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.reward.HeartsReward;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Datapack reload listener that loads quest JSON from {@code data/<ns>/mcaquests/quests/**.json}
 * (spec section 10). Reloads with {@code /reload}. A malformed quest is logged and skipped; it never
 * crashes the server unless {@code strictJsonValidation} is enabled (spec sections 10, 26).
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class QuestDataLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    private static final String DIRECTORY = "mcaquests/quests";

    public QuestDataLoader() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new QuestDataLoader());
        event.addListener(new CircumstanceTypeLoader());
        event.addListener(new ProfessionCategoryLoader());
        event.addListener(new StoryArchetypeLoader());
        event.addListener(new NarrativeDialogueLoader());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        // enableDefaultQuestPack: an owner who wants only their own content gets only their
        // own content. A datapack that overrides a bundled file keeps its override.
        Map<ResourceLocation, JsonElement> unfiltered = files;
        files = BuiltinPack.filter(files, manager, DIRECTORY);
        // What the switch skipped, by file id and declared id, so a copy a player still holds can say it is
        // paused because the built-in content is off rather than blaming an optional mod (1.8.0).
        java.util.Set<ResourceLocation> switchedOff = new java.util.LinkedHashSet<>();
        if (files != unfiltered) {
            for (Map.Entry<ResourceLocation, JsonElement> entry : unfiltered.entrySet()) {
                if (!files.containsKey(entry.getKey())) {
                    switchedOff.add(entry.getKey());
                    declaredId(entry.getValue()).ifPresent(switchedOff::add);
                }
            }
        }
        boolean strict = McaQuestsConfig.COMMON.strictJsonValidation.get();
        Map<ResourceLocation, QuestDefinition> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> quarantined = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Map<ResourceLocation, ResourceLocation> fileOf = new LinkedHashMap<>();
        Map<String, Integer> absentMods = new java.util.TreeMap<>();
        UnavailableContent.Collector unavailable = new UnavailableContent.Collector(UnavailableContent.Kind.QUEST);

        for (Map.Entry<ResourceLocation, JsonElement> entry : files.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            // The message is captured before it is reported: a quest that could not be parsed is
            // quarantined under the namespace its error blamed, which is what lets the quest log tell
            // a player "this needs content from X" instead of "unknown quest". See QuestRegistry.
            String[] failure = new String[1];
            Optional<String> newerFormat = FormatVersion.refusal(entry.getValue());
            newerFormat.ifPresent(message -> failure[0] = message);
            Optional<QuestDefinition> parsed = newerFormat.isPresent() ? Optional.empty()
                    : StrictCodecs.parse(QuestDefinition.CODEC, JsonOps.INSTANCE, entry.getValue(),
                            message -> failure[0] = message);
            if (parsed.isEmpty()) {
                Optional<QuestCondition> parsedConditions = parseConditions(entry.getValue());
                Optional<IntegrationRequirements.Unavailable> missingCap = parsedConditions
                        .flatMap(IntegrationRequirements::unavailable);
                if (missingCap.isPresent()) {
                    ResourceLocation declared = declaredId(entry.getValue()).orElse(fileId);
                    unavailable.add(declared, missingCap.get(),
                            UnavailableContent.sourceOf(manager, DIRECTORY, fileId),
                            parseTitle(entry.getValue(), declared));
                    quarantined.remove(fileId);
                    quarantined.remove(declared);
                    continue;
                }
                // Content for an optional mod that is not installed is excluded, not malformed (1.7.0);
                // anything else that failed to parse is an error, as it always was.
                boolean absentMod = OptionalModNamespaces.excludedForAbsentMod(failure[0], absentMods);
                if (!absentMod && failure[0] != null) {
                    recordError(errors, strict, "Quest '" + fileId + "': " + failure[0]);
                }
                String namespace = absentMod ? OptionalModNamespaces.absentOptionalNamespace(failure[0])
                        : offendingNamespace(failure[0]);
                quarantined.put(fileId, namespace);
                // Datapacks may declare an id different from the resource path. Active saves refer
                // to that declared id, so retain both names for suspension diagnostics.
                declaredId(entry.getValue()).ifPresent(id -> quarantined.put(id, namespace));
                logQuarantine(fileId, namespace);
                continue;
            }
            QuestDefinition def = parsed.get();
            if (loaded.containsKey(def.id())) {
                recordError(errors, strict, "Duplicate quest id '" + def.id() + "' (from " + fileId + ")");
                continue;
            }
            warnOnHeartsRange(def);
            loaded.put(def.id(), def);
            fileOf.put(def.id(), fileId);
        }

        // Content for an optional mod this installation cannot play is kept out of the registry
        // entirely, not loaded and then hidden: nothing offers, assigns or chains into it. A copy a
        // player already accepted finds its descriptor and shows as paused (IntegrationRequirements).
        // This is a supported outcome, never a validation error, strict mode included.
        Map<ResourceLocation, QuestDefinition> excluded = new LinkedHashMap<>();
        loaded.values().removeIf(def -> IntegrationRequirements.unavailable(def).map(why -> {
            unavailable.add(def.id(), why, UnavailableContent.sourceOf(manager, DIRECTORY, fileOf.get(def.id())),
                    def.titleOverride().map(text -> text.resolve()).orElseGet(() -> net.minecraft.network.chat.Component.translatable(def.titleKey())));
            excluded.put(def.id(), def);
            return true;
        }).orElse(false));

        // Everything above this point reported through recordError, which logs as it goes. The
        // validators below append straight to the list, so their findings were counted in the summary
        // line and never printed — a real error reading as an unexplained "with 1 error(s)".
        int alreadyLogged = errors.size();
        QuestChainValidator.validate(loaded, excluded, errors, warnings);
        TemplateValidator.validate(loaded, errors);
        FailureValidator.validate(loaded, errors);
        ObjectiveValidator.validate(loaded, errors, warnings);
        NarrativeContentValidator.validateQuests(loaded, errors, warnings);
        GuidanceValidator.validate(loaded, warnings);
        AgeEligibilityValidator.validate(loaded, warnings);
        warnOnRewardless(loaded, warnings);
        warnOnProjectOnlyRewards(loaded, warnings);
        // An error since 1.7.0 (a warning outside strict mode from 1.4.3): outside strict mode the quest
        // is skipped at load rather than offered for a relative who may not exist.
        TargetGateValidator.enforce(loaded, errors, warnings, strict);
        errors.subList(alreadyLogged, errors.size())
                .forEach(e -> McaQuests.LOGGER.error("[MCA: Quests] {}", e));
        if (strict && !errors.isEmpty()) {
            throw new QuestValidationException(errors.get(errors.size() - 1));
        }

        loaded.keySet().forEach(quarantined::remove);
        excluded.keySet().forEach(quarantined::remove);
        unavailable.publish();
        OptionalModNamespaces.report("quest", absentMods);
        // Which pack won each file, once per reload: a bundled upgrade must not be applied to a quest a
        // datapack has overridden under the same id (1.8.0, BundledObjectiveMigrations).
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        if (manager != null) {
            loaded.keySet().forEach(id -> sources.put(id, UnavailableContent.sourceOf(manager, DIRECTORY, fileOf.get(id))));
        }
        loaded.keySet().forEach(switchedOff::remove);
        QuestRegistry.replaceAll(loaded, errors, warnings, quarantined, sources, switchedOff);
        warnings.stream()
                .filter(w -> !isSuppressedBundledAnyRelativeWarning(w, fileOf, manager))
                .forEach(w -> McaQuests.LOGGER.warn("[MCA: Quests] {}", w));
        McaQuests.LOGGER.info("Loaded {} MCA quest(s) with {} error(s), {} warning(s).",
                loaded.size(), errors.size(), warnings.size());
    }

    private static Optional<QuestCondition> parseConditions(JsonElement element) {
        if (!element.isJsonObject()) {
            return Optional.empty();
        }
        JsonElement conds = element.getAsJsonObject().get("conditions");
        if (conds == null || conds.isJsonNull()) {
            return Optional.empty();
        }
        return ConditionTypes.CODEC.parse(JsonOps.INSTANCE, conds).result();
    }

    private static Component parseTitle(JsonElement element, ResourceLocation id) {
        if (element.isJsonObject()) {
            JsonElement title = element.getAsJsonObject().get("title");
            if (title != null && !title.isJsonNull()) {
                try {
                    Component parsed = Component.Serializer.fromJson(title, RegistryAccess.EMPTY);
                    if (parsed != null) {
                        return parsed;
                    }
                } catch (RuntimeException ignored) {
                    // Fall back to the conventional title key.
                }
            }
        }
        return Component.translatable("mcaquests.quest." + id.getPath().replace('/', '.') + ".title");
    }

    private static boolean isSuppressedBundledAnyRelativeWarning(String warning, Map<ResourceLocation, ResourceLocation> fileOf,
                                                                 ResourceManager manager) {
        if (McaQuestsConfig.COMMON.debugLogging.get() || !warning.contains("targets 'any' relative")
                || !warning.startsWith("Quest '")) {
            return false;
        }
        int end = warning.indexOf("': ", 7);
        if (end <= 7) {
            return false;
        }
        ResourceLocation questId = ResourceLocation.tryParse(warning.substring(7, end));
        ResourceLocation fileId = questId == null ? null : fileOf.get(questId);
        if (fileId == null) {
            return false;
        }
        return BuiltinPack.isBundledSource(UnavailableContent.sourceOf(manager, DIRECTORY, fileId));
    }

    /**
     * The first {@code namespace:path} in a codec error message, which for a quest that named content
     * from an uninstalled mod is that mod's namespace.
     *
     * <p>A regex over an error string is a heuristic and is treated as one: it is bounded (the two
     * character classes are exactly what a {@code ResourceLocation} allows, so it cannot run away over
     * a long message), it words a diagnostic and decides only whether a known optional mod's content
     * is excluded rather than an error, and finding nothing is a normal outcome that yields the empty
     * string rather than a guess.
     */
    private static String offendingNamespace(String message) {
        return OptionalModNamespaces.namespaceIn(message);
    }

    private static Optional<ResourceLocation> declaredId(JsonElement json) {
        if (!json.isJsonObject()) return Optional.empty();
        JsonElement id = json.getAsJsonObject().get("id");
        if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isString()) {
            return Optional.empty();
        }
        return Optional.ofNullable(ResourceLocation.tryParse(id.getAsString()));
    }

    /**
     * One WARN per quarantined quest, and only when asked for. A pack that deliberately ships content
     * for a mod the owner has not installed is a supported setup, not a fault, so the default install
     * should not fill its log with it every reload -- but the owner debugging "why is this quest not
     * appearing" needs exactly this line, so it defaults on and can be switched off.
     */
    private static void logQuarantine(ResourceLocation fileId, String namespace) {
        if (!McaQuestsConfig.COMMON.logMissingOptionalContent.get()) {
            return;
        }
        McaQuests.LOGGER.warn("[MCA: Quests] Quest '{}' could not be loaded and is quarantined{}. Any "
                + "copy a player has already accepted is paused rather than lost, and a reload once the "
                + "content is present restores it.",
                fileId, namespace.isEmpty() ? "" : " (content from '" + namespace + "')");
    }

    private static void recordError(List<String> errors, boolean strict, String message) {
        errors.add(message);
        McaQuests.LOGGER.error("[MCA: Quests] {}", message);
        if (strict) {
            throw new QuestValidationException(message);
        }
    }

    /**
     * Non-fatal (1.7.0): a quest that pays nothing on completion — no rewards, no template rewards, no
     * reputation — is legal, and sometimes meant (a chain step whose payoff is the next stage), but far
     * more often a forgotten block, so the author hears about it.
     */
    static void warnOnRewardless(Map<ResourceLocation, QuestDefinition> quests, List<String> warnings) {
        for (QuestDefinition def : quests.values()) {
            boolean templateRewards = def.template()
                    .map(template -> template.rewards().isJsonArray() && !template.rewards().getAsJsonArray().isEmpty())
                    .orElse(false);
            if (def.rewards().isEmpty() && !templateRewards && def.reputation().isEmpty()) {
                warnings.add("Quest '" + def.id() + "' pays nothing on completion (no rewards, no template "
                        + "rewards, no reputation). Intended for a chain step; otherwise add a rewards block.");
            }
        }
    }

    /**
     * Non-fatal (1.7.1): {@code unlock} and {@code hearts_with_participants} are project rewards. Both parse
     * in a quest, because every reward shares one codec, and both then pay nothing there: their work is done
     * by the project reward distributor, which a quest turn-in never reaches. The author hears about it
     * rather than shipping a reward line that silently does nothing.
     */
    static void warnOnProjectOnlyRewards(Map<ResourceLocation, QuestDefinition> quests, List<String> warnings) {
        for (QuestDefinition def : quests.values()) {
            List<dev.otectus.mcaquests.quest.reward.QuestReward> rewards = def.rewards();
            for (int i = 0; i < rewards.size(); i++) {
                dev.otectus.mcaquests.quest.reward.QuestReward reward = rewards.get(i);
                if (reward instanceof dev.otectus.mcaquests.quest.reward.UnlockReward
                        || reward instanceof dev.otectus.mcaquests.quest.reward.HeartsWithParticipantsReward) {
                    warnings.add("Quest '" + def.id() + "' reward " + i + " ('" + reward.type().id()
                            + "') is a project reward and pays nothing in a quest. Use it in a project's "
                            + "shared rewards, or use 'mcaquests:hearts' for hearts with the giver.");
                }
            }
        }
    }

    /** Non-fatal: warn when a hearts reward exceeds the configured clamp (it will be capped at grant). */
    private static void warnOnHeartsRange(QuestDefinition def) {
        int max = McaQuestsConfig.COMMON.maxHeartsReward.get();
        def.rewards().stream()
                .filter(r -> r instanceof HeartsReward)
                .map(r -> ((HeartsReward) r).amount())
                .filter(amount -> amount > max)
                .forEach(amount -> McaQuests.LOGGER.warn(
                        "[MCA: Quests] Quest '{}' hearts reward {} exceeds maxHeartsReward {}; it will be clamped.",
                        def.id(), amount, max));
    }
}
