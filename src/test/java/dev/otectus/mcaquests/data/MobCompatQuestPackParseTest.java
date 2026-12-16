package dev.otectus.mcaquests.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.narrative.graph.QuestGraphDefinition;
import dev.otectus.mcaquests.narrative.graph.QuestGraphNode;
import dev.otectus.mcaquests.narrative.graph.QuestNarrativeMeta;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDifficulty;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.composite.AllOfCondition;
import dev.otectus.mcaquests.quest.condition.leaf.CompatCapabilityCondition;
import dev.otectus.mcaquests.quest.condition.leaf.MobCompatCharacterCondition;
import dev.otectus.mcaquests.quest.dialogue.VoiceLine;
import dev.otectus.mcaquests.quest.dialogue.VoicePool;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.RedeemCharacterObjective;
import dev.otectus.mcaquests.quest.objective.SurrenderMobObjective;
import dev.otectus.mcaquests.quest.reward.ItemPoolReward;
import dev.otectus.mcaquests.quest.reward.ItemReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.enchantment.Enchantment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validates the conditional {@code mobcompat_quests} pack through the real codecs, quest validators,
 * tiered gear rules, chain contiguity, voice pool shadowing rules, and all 4 locales.
 */
class MobCompatQuestPackParseTest {

    private static final Path PACK = Path.of("src/main/resources/compatpacks/mobcompat_quests");
    private static final Path LANG = Path.of("src/main/resources/assets/mcaquests/lang");
    private static final List<String> LOCALES = List.of("en_us", "es_es", "pt_br", "zh_cn");

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private static List<Path> filesUnder(String folder) {
        Path root = PACK.resolve("data/mcaquests/mcaquests").resolve(folder);
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JsonElement read(Path file) {
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T> T parse(Path file, com.mojang.serialization.Codec<T> codec) {
        DataResult<T> result = codec.parse(JsonOps.INSTANCE, read(file));
        return result.result().orElseThrow(() -> new AssertionError(file + " did not parse: "
                + result.error().map(DataResult.PartialResult::message).orElse("?")));
    }

    private static void collectKeys(JsonElement element, Set<String> into) {
        if (element instanceof JsonObject object) {
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                String k = entry.getKey();
                if ((k.equals("translate") || k.equals("description_key")
                        || k.equals("title_key") || k.equals("summary_key")
                        || k.equals("label_key") || k.equals("tooltip_key")
                        || k.equals("message_key"))
                        && entry.getValue().isJsonPrimitive()
                        && entry.getValue().getAsString().startsWith("mcaquests.")) {
                    into.add(entry.getValue().getAsString());
                } else {
                    collectKeys(entry.getValue(), into);
                }
            }
        } else if (element instanceof JsonArray array) {
            array.forEach(child -> collectKeys(child, into));
        }
    }

    private static Set<String> localeKeys(String locale) {
        return read(LANG.resolve(locale + ".json")).getAsJsonObject().keySet();
    }

    @Test
    @DisplayName("all 76 quests in mobcompat_quests parse and pass every validator cleanly")
    void everyQuestParsesAndValidates() {
        List<Path> files = filesUnder("quests");
        assertEquals(76, files.size(), "expected all 76 MobCompat quests");

        Map<ResourceLocation, QuestDefinition> loaded = new LinkedHashMap<>();
        for (Path file : files) {
            QuestDefinition def = parse(file, QuestDefinition.CODEC);
            loaded.put(def.id(), def);
            String pathStr = file.toString().replace('\\', '/');
            boolean villagerOffered = pathStr.contains("/surrender/")
                    || pathStr.contains("/redemption/")
                    || pathStr.contains("/branching/");

            QuestCondition root = def.conditions().orElseThrow(
                    () -> new AssertionError(def.id() + " must declare conditions"));
            if (!villagerOffered) {
                assertTrue(MobCompatCharacterCondition.isMobCompatTargeted(def),
                        def.id() + " must require mcaquests:mobcompat_character");
                assertTrue(hasCapabilityGate(root, "character_api"),
                        def.id() + " must gate on mcamobcompat:character_api capability");
            }
            boolean usesSurrenderMechanics = villagerOffered || pathStr.contains("/redeemed/")
                    || def.objectives().stream().anyMatch(o -> o instanceof SurrenderMobObjective
                            || o instanceof RedeemCharacterObjective);
            if (usesSurrenderMechanics) {
                assertTrue(hasCapabilityGate(root, "surrender_api"),
                        def.id() + " must gate on mcamobcompat:surrender_api capability");
            }
            def.narrativeMeta().flatMap(QuestNarrativeMeta::graph).ifPresent(graph -> {
                assertEquals(List.of(), graph.validate(def.objectives().size()),
                        def.id() + " graph errors");
                for (QuestGraphNode node : graph.nodes()) {
                    if (!node.completeDialogueKey().isBlank()) {
                        assertTrue(def.dialogue().containsKey(node.completeDialogueKey()),
                                def.id() + " missing dialogue key " + node.completeDialogueKey());
                    }
                }
            });
        }

        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        QuestChainValidator.validate(loaded, errors, warnings);
        TemplateValidator.validate(loaded, errors);
        FailureValidator.validate(loaded, errors);
        ObjectiveValidator.validate(loaded, errors, warnings);
        List<String> realErrors = errors.stream()
                .filter(error -> !error.contains("which is empty or unknown"))
                .toList();
        assertEquals(List.of(), realErrors, "MobCompat quest validation errors: " + realErrors);
    }

    @Test
    @DisplayName("all five MobCompat quest chains are contiguous")
    void chainsAreContiguous() {
        Map<String, List<QuestDefinition>> byChain = new LinkedHashMap<>();
        for (Path file : filesUnder("quests")) {
            QuestDefinition def = parse(file, QuestDefinition.CODEC);
            def.chain().ifPresent(chain ->
                    byChain.computeIfAbsent(chain.chain(), k -> new ArrayList<>()).add(def));
        }
        assertEquals(Set.of("illager_blood_oath", "coven_accord", "song_of_the_marsh",
                        "mountain_hall_oath", "second_chances"),
                byChain.keySet());
        byChain.forEach((chain, defs) -> {
            int expectedStages = "second_chances".equals(chain) ? 3 : 2;
            assertEquals(expectedStages, defs.size(), chain + " stage count");
            for (int s = 1; s <= expectedStages; s++) {
                int stage = s;
                assertTrue(defs.stream().anyMatch(d -> d.chain().orElseThrow().stage() == stage),
                        chain + " missing stage " + stage);
            }
        });
    }

    @Test
    @DisplayName("every MobCompat item reward follows the tiered gear policy")
    void tieredGearPolicyHolds() {
        List<String> problems = new ArrayList<>();
        for (Path file : filesUnder("quests")) {
            QuestDefinition def = parse(file, QuestDefinition.CODEC);
            checkRewards(def, def.rewards(), problems);
            def.narrativeMeta().flatMap(QuestNarrativeMeta::graph).ifPresent(graph ->
                    graph.nodes().forEach(node -> checkRewards(def, node.outcomeRewards(), problems)));
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @DisplayName("all four high-priority MobCompat voice pools parse cleanly with redeemed lines and no fallback")
    void voicePoolsParseAndDoNotShadowHumanFallbacks() {
        List<Path> files = filesUnder("dialogue");
        assertEquals(4, files.size(), "expected 4 VoicePool files for greeting/cooldown/locked/no_quests");
        Set<String> states = new TreeSet<>();
        for (Path file : files) {
            VoicePool pool = parse(file, VoicePool.CODEC);
            states.add(pool.state());
            assertTrue(pool.priority() > 0, file + " should have priority > 0 to override base voice lines");
            assertEquals(13, pool.lines().size(), file + " should include redeemed line + all 12 faction voices");
            assertTrue(pool.lines().get(0).when().orElse(null) instanceof MobCompatCharacterCondition mc
                            && mc.redeemed().equals(Optional.of(true)),
                    file + " index 0 should prioritize redeemed former outlaws");
            assertTrue(pool.lines().stream().noneMatch(VoiceLine::isFallback),
                    file + " must never contain an unconditioned fallback that would shadow human villagers");
        }
        assertEquals(Set.of("greeting", "cooldown", "locked", "no_quests"), states);
    }

    @Test
    @DisplayName("every translation key in mobcompat_quests and pack.mcmeta exists in all four locales")
    void allTranslationKeysExistAcrossFourLocales() {
        Set<String> keys = new TreeSet<>();
        collectKeys(read(PACK.resolve("pack.mcmeta")), keys);
        for (Path file : filesUnder("quests")) {
            collectKeys(read(file), keys);
        }
        for (Path file : filesUnder("dialogue")) {
            collectKeys(read(file), keys);
        }
        assertFalse(keys.isEmpty());
        for (String locale : LOCALES) {
            Set<String> available = localeKeys(locale);
            for (String key : keys) {
                assertTrue(available.contains(key), key + " is missing from " + locale + ".json");
            }
        }
    }

    private static boolean hasCapabilityGate(QuestCondition root, String capName) {
        if (root instanceof CompatCapabilityCondition cap) {
            return "mcamobcompat".equals(cap.provider()) && capName.equals(cap.capability()) && cap.present();
        }
        if (root instanceof AllOfCondition all) {
            return all.conditions().stream().anyMatch(c -> hasCapabilityGate(c, capName));
        }
        return false;
    }

    private static void checkRewards(QuestDefinition def, List<QuestReward> rewards, List<String> problems) {
        rewards.forEach(reward -> {
            if (reward instanceof ItemReward item) {
                checkEntry(def, item.item(), item.enchantments(), problems);
            } else if (reward instanceof ItemPoolReward pool) {
                pool.entries().forEach(entry -> BuiltInRegistries.ITEM.getOptional(entry.item())
                        .ifPresent(item -> checkEntry(def, item, entry.enchantments(), problems)));
            }
        });
    }

    private static void checkEntry(QuestDefinition def, Item item, Map<Enchantment, Integer> enchantments,
                                   List<String> problems) {
        if (def.repeat().type() == RepeatRule.RepeatType.REPEATABLE) {
            problems.add(def.id() + " gives " + item + " on a freely repeatable quest");
        }
        boolean easy = def.difficulty().orElse(QuestDifficulty.EASY) == QuestDifficulty.EASY;
        if (easy && (item instanceof TieredItem || item instanceof ArmorItem || item instanceof ShieldItem)) {
            problems.add(def.id() + " gives gear (" + item + ") on an easy quest");
        }
        if (enchantments.isEmpty()) {
            return;
        }
        if (easy || def.difficulty().orElse(QuestDifficulty.EASY) != QuestDifficulty.HARD
                || !(def.repeat().type() == RepeatRule.RepeatType.ONCE || def.repeat().cooldownTicks() >= 48000)) {
            problems.add(def.id() + " gives enchanted " + item + " outside hard once/long-cooldown tier");
        }
        enchantments.forEach((ench, lvl) -> {
            if (lvl > 1) {
                problems.add(def.id() + " asks for enchantment level " + lvl);
            }
        });
    }
}
