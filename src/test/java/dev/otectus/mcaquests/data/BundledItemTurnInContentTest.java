package dev.otectus.mcaquests.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaquests.compat.iceandfire.IceAndFireRegistryManifest;
import dev.otectus.mcaquests.quest.BundledObjectiveMigrations;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DeliveryDestination;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ObtainItemObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestPaths;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reviewed 1.8.0 hand-in table, asserted against the files that ship (1.8.0).
 *
 * <p>Every request this release corrected is listed here with the exchange it now makes: which goods,
 * how many, and whether they are taken. Every deliberate exception — a possession objective kept as
 * possession, a crafting milestone the player keeps, a show-only proof — is listed too, so a later edit
 * that turns one into the other has to change this table and say why. Each file is decoded through the
 * real quest codec; nothing here is a pasted copy of the content.
 */
class BundledItemTurnInContentTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    /** A fixed-item request that is now a consuming item_delivery at {@code index}. */
    private record Delivery(String file, int index, String item, int count, boolean hinted) {
    }

    private static final List<Delivery> REPLACED = List.of(
            new Delivery("armorer/coal_for_winter.json", 0, "minecraft:coal", 24, false),
            new Delivery("butcher/fresh_cuts.json", 0, "minecraft:beef", 12, false),
            new Delivery("chains/jobless_friendship/1_errand.json", 0, "minecraft:apple", 6, false),
            new Delivery("chains/jobless_friendship/2b_understanding.json", 0, "minecraft:sweet_berries", 4, true),
            new Delivery("chains/librarian_knowledge/1_ink.json", 0, "minecraft:ink_sac", 4, false),
            new Delivery("chains/librarian_knowledge/2_lost_book.json", 0, "minecraft:book", 3, false),
            new Delivery("farmer/sow_before_the_rain.json", 0, "minecraft:wheat_seeds", 16, false),
            new Delivery("fisherman/a_taste_of_the_sea.json", 0, "minecraft:pufferfish", 2, false),
            new Delivery("leatherworker/rabbit_run.json", 0, "minecraft:rabbit_hide", 6, false),
            new Delivery("librarian/ink_and_quill.json", 0, "minecraft:ink_sac", 4, false),
            new Delivery("mason/clay_works.json", 0, "minecraft:clay_ball", 16, false),
            new Delivery("relations/honored_envoy.json", 0, "minecraft:paper", 8, false),
            new Delivery("shepherd/spin_a_yarn.json", 0, "minecraft:string", 16, false),
            new Delivery("unemployed/berry_picking.json", 0, "minecraft:sweet_berries", 12, true),
            new Delivery("unemployed/egg_hunt.json", 0, "minecraft:egg", 6, false),
            new Delivery("unemployed/kindling.json", 0, "minecraft:stick", 16, false),
            // Reviewed (plan 5.6): the wart is handed over at this stage; nothing later in the chain uses it.
            new Delivery("chains/remedy_embers_and_wart.json", 1, "minecraft:nether_wart", 6, true));

    /** Work kept at its index, with a consuming hand-in of the same goods appended after it. */
    private record Paired(String file, Class<? extends QuestObjective> activity, int activityIndex,
                          int deliveryIndex, String item, int count) {
    }

    private static final List<Paired> PAIRED = List.of(
            new Paired("armorer/forge_ahead.json", CraftItemObjective.class, 0, 1, "minecraft:shield", 2),
            new Paired("fletcher/a_fine_bow.json", CraftItemObjective.class, 0, 1, "minecraft:bow", 1),
            new Paired("leatherworker/cobblers_apprentice.json", CraftItemObjective.class, 0, 1,
                    "minecraft:leather_boots", 1),
            new Paired("shepherd/warm_blankets.json", CraftItemObjective.class, 0, 1, "minecraft:white_carpet", 6),
            new Paired("toolsmith/a_proper_kit.json", CraftItemObjective.class, 0, 1, "minecraft:iron_pickaxe", 1),
            new Paired("toolsmith/sharp_and_ready.json", CraftItemObjective.class, 0, 1, "minecraft:iron_axe", 1),
            new Paired("fisherman/rain_catch.json", FishItemObjective.class, 0, 1, "minecraft:salmon", 5),
            new Paired("fisherman/salmon_run.json", FishItemObjective.class, 0, 1, "minecraft:salmon", 5),
            new Paired("fisherman/storm_catch.json", FishItemObjective.class, 0, 1, "minecraft:cod", 4),
            // Reviewed (plan 5.6): the honey blocks are part of the stock received ("bottles and blocks
            // both"); the eight bottles stay an explicit hand-in and are not charged twice.
            new Paired("relations/honey_for_the_healer.json", CraftItemObjective.class, 1, 3, "minecraft:honey_block", 4),
            // Reviewed (plan 5.6): the shelf of blank books is received; the paper transfer and the
            // placed lecterns are unchanged.
            new Paired("townstead/townstead_commission_ink_and_index.json", CraftItemObjective.class, 0, 3,
                    "minecraft:book", 12));

    /** Possession objectives kept on purpose: the player keeps these goods (plan 5.6). */
    private record Kept(String file, int index, String what) {
    }

    private static final List<Kept> KEPT_POSSESSION = List.of(
            new Kept("adventurer/drowned_ledger.json", 2, "item minecraft:prismarine_crystals"),
            new Kept("chains/remedy_gold_against_ash.json", 1, "item minecraft:fermented_spider_eye"),
            new Kept("chains/remedy_gold_against_ash.json", 2, "item minecraft:gunpowder"));

    /** Crafting and fishing milestones kept on purpose, with no hand-in (plan 5.6). */
    private static final List<Kept> KEPT_ACTIVITY = List.of(
            new Kept("adventurer/echoes_below.json", 1, "item minecraft:recovery_compass"),
            new Kept("adventurer/relic_beneath_the_well.json", 1, "item minecraft:decorated_pot"),
            new Kept("adventurer/trial_by_fire.json", 2, "item minecraft:diamond_sword"),
            new Kept("chains/remedy_gold_against_ash.json", 0, "item minecraft:golden_apple"),
            new Kept("townstead/townstead_commission_iron_sings.json", 0, "item minecraft:anvil"),
            new Kept("townstead/townstead_commission_salt_and_lanterns.json", 0, "item minecraft:cod"),
            new Kept("townstead/deep_water_days.json", 0, "tag mcaquests:harbor_catch"),
            new Kept("townstead/townstead_harbor_working_tide.json", 0, "item minecraft:cod"),
            new Kept("townstead/townstead_harbor_working_tide.json", 1, "item minecraft:salmon"));

    @Test
    @DisplayName("every corrected fixed-item request now takes exactly the goods it names")
    void fixedItemRequestsAreConsumingDeliveries() {
        for (Delivery expected : REPLACED) {
            QuestDefinition def = BundledQuests.load(expected.file());
            QuestObjective objective = def.objectives().get(expected.index());
            ItemDeliveryObjective delivery = assertInstanceOf(ItemDeliveryObjective.class, objective,
                    expected.file() + " objective " + expected.index());
            assertEquals(expected.item(), BuiltInRegistries.ITEM.getKey(delivery.item()).toString(), expected.file());
            assertEquals(expected.count(), delivery.count(), expected.file());
            assertTrue(delivery.consume(), expected.file() + " must take the goods");
            assertEquals(DeliveryDestination.CONSUMED, delivery.destination(), expected.file());
            assertEquals(expected.hinted(), delivery.source().isPresent(),
                    expected.file() + " keeps its source hint exactly as it had one");
            assertFalse(DeliveryLedger.isProofOnly(delivery), expected.file());
            assertTrue(BundledObjectiveMigrations.entry(def.id()).isPresent(),
                    def.id() + " changed shape, so a held 1.7.1 copy needs a reviewed upgrade");
        }
    }

    @Test
    @DisplayName("the flower request keeps its tag and becomes a consuming hand-in to the giver")
    void flowerRequestIsATagDelivery() {
        QuestDefinition def = BundledQuests.load("unemployed/a_splash_of_color.json");
        assertEquals(1, def.objectives().size());
        DeliverToVillagerObjective flowers = assertInstanceOf(DeliverToVillagerObjective.class, def.objectives().get(0));
        assertEquals(VillagerTarget.Mode.SELF, flowers.recipient().mode(), "self is the quest giver");
        assertTrue(flowers.item().item().isEmpty(), "no single flower stands in for the tag");
        assertEquals(ResourceLocation.withDefaultNamespace("small_flowers"),
                flowers.item().tag().orElseThrow().location());
        assertEquals(8, flowers.itemCount());
        assertTrue(flowers.consume());
        assertTrue(flowers.destination().isEmpty());
        assertFalse(DeliveryLedger.isProofOnly(flowers));
        assertEquals("deliver_to_villager:#minecraft:small_flowers", DeliveryLedger.fingerprintOf(flowers));
    }

    @Test
    @DisplayName("crafted and caught goods keep the work and append one consuming hand-in")
    void activityRequestsKeepTheWorkAndAddTheHandIn() {
        for (Paired expected : PAIRED) {
            QuestDefinition def = BundledQuests.load(expected.file());
            QuestObjective activity = def.objectives().get(expected.activityIndex());
            assertInstanceOf(expected.activity(), activity, expected.file() + " keeps its activity objective");
            assertEquals(expected.count(), activity.required(), expected.file());
            assertEquals(expected.deliveryIndex(), def.objectives().size() - 1,
                    expected.file() + ": the hand-in is appended, never inserted");
            ItemDeliveryObjective delivery = assertInstanceOf(ItemDeliveryObjective.class,
                    def.objectives().get(expected.deliveryIndex()), expected.file());
            assertEquals(expected.item(), BuiltInRegistries.ITEM.getKey(delivery.item()).toString(), expected.file());
            assertEquals(expected.count(), delivery.count(), expected.file());
            assertTrue(delivery.consume() && !delivery.destination().isTransfer(), expected.file());
        }
    }

    @Test
    @DisplayName("the fisherman template appends its hand-in from the same frozen values")
    void fishermanTemplateAppendsTheSameCatch() {
        JsonObject json = BundledQuests.json(BundledQuests.QUESTS.resolve("templates/fisherman_catch.json"));
        JsonArray objectives = json.getAsJsonObject("template").getAsJsonArray("objectives");
        assertEquals(2, objectives.size());
        JsonObject fish = objectives.get(0).getAsJsonObject();
        JsonObject delivery = objectives.get(1).getAsJsonObject();
        assertEquals("mcaquests:fish_item", fish.get("type").getAsString());
        assertEquals("mcaquests:item_delivery", delivery.get("type").getAsString());
        assertEquals(fish.get("item"), delivery.get("item"), "the same {catch}");
        assertEquals(fish.get("count"), delivery.get("count"), "the same {count}");
        assertTrue(delivery.get("consume").getAsBoolean());
        assertTrue(json.getAsJsonArray("objectives") == null || json.getAsJsonArray("objectives").isEmpty(),
                "no unrelated top-level objective was added");
    }

    @Test
    @DisplayName("possession objectives kept on purpose are still possession, and their goods stay")
    void reviewedPossessionIsKept() {
        for (Kept kept : KEPT_POSSESSION) {
            QuestObjective objective = BundledQuests.load(kept.file()).objectives().get(kept.index());
            ObtainItemObjective obtain = assertInstanceOf(ObtainItemObjective.class, objective, kept.file());
            assertEquals(kept.what(), obtain.target().item().map(item -> "item " + BuiltInRegistries.ITEM.getKey(item))
                    .orElseGet(() -> "tag " + obtain.target().tag().orElseThrow().location()), kept.file());
        }
    }

    @Test
    @DisplayName("crafting and fishing milestones kept on purpose have no hand-in for their goods")
    void reviewedMilestonesAreKept() {
        for (Kept kept : KEPT_ACTIVITY) {
            QuestDefinition def = BundledQuests.load(kept.file());
            QuestObjective objective = def.objectives().get(kept.index());
            assertTrue(objective instanceof CraftItemObjective || objective instanceof FishItemObjective, kept.file());
            String what = kept.what();
            for (QuestObjective other : def.objectives()) {
                if (other instanceof ItemDeliveryObjective delivery && delivery.consume()) {
                    assertFalse(what.equals("item " + BuiltInRegistries.ITEM.getKey(delivery.item())),
                            kept.file() + " was reviewed as a milestone; its goods are not handed over");
                }
            }
        }
        // The Trial by Fire's payment is its blaze rods, which it still takes.
        QuestDefinition trial = BundledQuests.load("adventurer/trial_by_fire.json");
        DeliverToVillagerObjective rods = assertInstanceOf(DeliverToVillagerObjective.class, trial.objectives().get(3));
        assertTrue(rods.consume());
        assertEquals(4, rods.itemCount());
    }

    /**
     * A crafting milestone whose materials 1.7.1 also asked to see: {@code kept} is the 1.7.1 JSON of every
     * objective that stays, in order, and {@code removed} the possession line 1.8.0 drops.
     */
    private record Shortened(String file, List<String> kept, String removed, int removedCount) {
    }

    private static final List<Shortened> SHORTENED = List.of(
            // A recovery compass takes eight echo shards, and the four the quest asked to see were checked
            // live at turn-in: a player who crafted first needed twelve.
            new Shortened("adventurer/echoes_below.json", List.of(
                    "{\"type\":\"mcaquests:enter_structure\",\"structure\":\"minecraft:ancient_city\"}",
                    "{\"type\":\"mcaquests:craft_item\",\"item\":\"minecraft:recovery_compass\",\"count\":1}"),
                    "item minecraft:echo_shard", 4),
            // "Find two pieces and make something whole out of them": a pot made from the two sherds used
            // them up, and the quest still wanted to see two.
            new Shortened("adventurer/relic_beneath_the_well.json", List.of(
                    "{\"type\":\"mcaquests:enter_structure\",\"structure_tag\":\"mcaquests:trail_ruins\"}",
                    "{\"type\":\"mcaquests:craft_item\",\"item\":\"minecraft:decorated_pot\",\"count\":1}"),
                    "tag mcaquests:pottery_sherds", 2));

    @Test
    @DisplayName("Echoes Below and the Relic ask for the crafted item, not its materials a second time")
    void craftedMilestonesNoLongerAskForTheirMaterials() {
        for (Shortened expected : SHORTENED) {
            QuestDefinition def = BundledQuests.load(expected.file());
            assertEquals(expected.kept().stream().map(json -> BundledObjectiveMigrations.fingerprint(json).orElseThrow())
                            .toList(), dev.otectus.mcaquests.quest.QuestDrift.fingerprints(def),
                    expected.file() + " ships exactly its 1.7.1 objectives without the possession line");
            assertTrue(def.objectives().stream().noneMatch(ObtainItemObjective.class::isInstance),
                    expected.file() + ": possession is checked at turn-in, after the craft has used the materials");
            assertInstanceOf(CraftItemObjective.class, def.objectives().get(def.objectives().size() - 1), expected.file());

            BundledObjectiveMigrations.Entry entry = BundledObjectiveMigrations.entry(def.id()).orElseThrow(
                    () -> new AssertionError(def.id() + " lost an objective, so a held 1.7.1 copy needs a reviewed upgrade"));
            assertEquals(expected.kept().size() + 1, entry.shipped171(), expected.file());
            assertTrue(entry.replacements().isEmpty() && !entry.appends(), expected.file());
            assertEquals(1, entry.removals().size(), expected.file());
            BundledObjectiveMigrations.Removal removal = entry.removals().get(0);
            assertEquals(1, removal.index(), expected.file() + ": the line between the visit and the craft");
            ObtainItemObjective removed = assertInstanceOf(ObtainItemObjective.class,
                    dev.otectus.mcaquests.quest.objective.ObjectiveTypes.CODEC
                            .parse(com.mojang.serialization.JsonOps.INSTANCE,
                                    com.google.gson.JsonParser.parseString(removal.before()))
                            .result().orElseThrow(), expected.file());
            assertEquals(expected.removed(), removed.target().item().map(item -> "item " + BuiltInRegistries.ITEM.getKey(item))
                    .orElseGet(() -> "tag " + removed.target().tag().orElseThrow().location()), expected.file());
            assertEquals(expected.removedCount(), removed.count(), expected.file());
            assertTrue(removed.source().isPresent(), expected.file() + ": the 1.7.1 line carried its source hint");
        }
    }

    @Test
    @DisplayName("the Accolade's iron sword stays a show-only proof")
    void theAccoladeIsStillAProof() {
        QuestDefinition accolade = BundledQuests.loadPath(
                "src/main/resources/compatpacks/capitals_court/data/mcaquests/mcaquests/quests/compat/capitals/the_accolade.json");
        DeliverToVillagerObjective sword = assertInstanceOf(DeliverToVillagerObjective.class, accolade.objectives().get(1));
        assertFalse(sword.consume());
        assertTrue(DeliveryLedger.isProofOnly(sword), "consume:false with no destination is shown, not given");
    }

    @Test
    @DisplayName("the Ice and Fire orders hand their armour over, every piece, with the verified ids")
    void iceAndFireOrdersAreDeliveries() {
        Path pack = TestPaths.of("src/main/resources/compatpacks/iafce_quests/data/mcaquests/mcaquests/quests/compat/iceandfire");
        List<String> barding = new ArrayList<>();
        IceAndFireRegistryManifest.NETHERITE_DRAGON_ARMOR.forEach(id -> barding.add(id.toString()));
        checkIceAndFire(pack.resolve("netherite_hippogryph_armor.json"),
                List.of(IceAndFireRegistryManifest.NETHERITE_HIPPOGRYPH_ARMOR.toString()));
        checkIceAndFire(pack.resolve("netherite_dragon_armor.json"), barding);
    }

    private static void checkIceAndFire(Path file, List<String> items) {
        JsonObject json = BundledQuests.json(file);
        JsonArray objectives = json.getAsJsonArray("objectives");
        assertEquals(items.size(), objectives.size(), file.toString());
        List<String> found = new ArrayList<>();
        for (int i = 0; i < objectives.size(); i++) {
            JsonElement raw = objectives.get(i);
            JsonObject objective = raw.getAsJsonObject();
            assertEquals("mcaquests:item_delivery", objective.get("type").getAsString(), file + " objective " + i);
            assertEquals(1, objective.get("count").getAsInt());
            assertTrue(objective.get("consume").getAsBoolean());
            assertFalse(objective.has("destination"), "no inventory transfer to a rider or creature is invented");
            found.add(objective.get("item").getAsString());
            // The real codec reads every other field; the item itself needs Ice and Fire's registry.
            QuestObjective parsed = dev.otectus.mcaquests.quest.objective.ObjectiveTypes.CODEC
                    .parse(com.mojang.serialization.JsonOps.INSTANCE, BuiltinPackParsesTest.structuralObjective(file, raw))
                    .result().orElseThrow(() -> new AssertionError(file + " objective did not parse"));
            assertInstanceOf(ItemDeliveryObjective.class, parsed);
        }
        assertEquals(items.stream().sorted().toList(), found.stream().sorted().toList(), file.toString());
    }

    @Test
    @DisplayName("every reviewed upgrade names a quest that ships the shape it upgrades to")
    void reviewedUpgradesMatchTheShippedFiles() {
        for (ResourceLocation id : BundledObjectiveMigrations.questIds()) {
            if (id.getPath().startsWith("compat/iceandfire/")) {
                continue; // needs Ice and Fire's registry; its JSON is checked against the files above
            }
            BundledObjectiveMigrations.Entry entry = BundledObjectiveMigrations.entry(id).orElseThrow();
            QuestDefinition def = findShipped(id);
            List<String> shipped = dev.otectus.mcaquests.quest.QuestDrift.fingerprints(def);
            for (BundledObjectiveMigrations.Replacement replacement : entry.replacements()) {
                assertEquals(shipped.get(replacement.index()),
                        BundledObjectiveMigrations.fingerprint(replacement.after()).orElseThrow(),
                        id + ": the reviewed 1.8.0 objective is the one that ships");
                QuestObjective before = dev.otectus.mcaquests.quest.objective.ObjectiveTypes.CODEC
                        .parse(com.mojang.serialization.JsonOps.INSTANCE,
                                com.google.gson.JsonParser.parseString(replacement.before()))
                        .result().orElseThrow();
                ObtainItemObjective obtain = assertInstanceOf(ObtainItemObjective.class, before, id.toString());
                QuestObjective after = def.objectives().get(replacement.index());
                assertEquals(obtain.count(), after.required(), id + ": the quantity did not change");
                if (after instanceof ItemDeliveryObjective delivery) {
                    assertEquals(Optional.of(delivery.item()), obtain.target().item(), id + ": the goods did not change");
                    assertEquals(delivery.source(), obtain.source(), id + ": the source hint did not change");
                } else {
                    DeliverToVillagerObjective deliver = assertInstanceOf(DeliverToVillagerObjective.class, after);
                    assertEquals(deliver.item().tag(), obtain.target().tag(), id + ": the accepted tag did not change");
                }
            }
            for (BundledObjectiveMigrations.Removal removal : entry.removals()) {
                assertFalse(shipped.contains(BundledObjectiveMigrations.fingerprint(removal.before()).orElseThrow()),
                        id + ": the removed objective no longer ships");
            }
            if (entry.removes()) {
                assertEquals(entry.shipped180(), def.objectives().size(), id + ": only the reviewed positions were removed");
            }
            // A template's objectives exist only once its values are frozen; fishermanTemplateAppendsTheSameCatch
            // and the migration test resolve it.
            if (entry.appends() && def.template().isEmpty()) {
                assertEquals(entry.shipped171() + entry.appendCount(), def.objectives().size(), id.toString());
                if (entry.appended() != null) {
                    for (int i = 0; i < entry.appendCount(); i++) {
                        assertEquals(shipped.get(entry.shipped171() + i),
                                BundledObjectiveMigrations.fingerprint(entry.appended().get(i)).orElseThrow(), id.toString());
                    }
                }
            }
        }
    }

    private static QuestDefinition findShipped(ResourceLocation id) {
        try (java.util.stream.Stream<Path> files = java.nio.file.Files.walk(BundledQuests.QUESTS)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject json = BundledQuests.json(file);
                if (id.toString().equals(json.get("id").getAsString())) {
                    return BundledQuests.parse(file, json);
                }
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        throw new AssertionError("no shipped quest " + id);
    }

    @Test
    @DisplayName("a pack source names this mod's own content only when it really is")
    void bundledSourcesAreRecognised() {
        assertTrue(BuiltinPack.isBundledSource("mod/mcaquests"), "NeoForge 1.21.1");
        assertTrue(BuiltinPack.isBundledSource("mod:mcaquests"), "Forge 1.20.1");
        assertTrue(BuiltinPack.isBundledSource("mod/somelib,mcaquests"), "a jar shared by several mods");
        assertTrue(BuiltinPack.isBundledSource("mcaquests/iafce_quests"), "an embedded compat pack");
        // What a production Forge 1.20.1 server actually reports: the jar's own file name, renamed or not.
        assertTrue(BuiltinPack.isBundledSource("mcaquests-1.8.0.jar", "mcaquests-1.8.0.jar"));
        assertTrue(BuiltinPack.isBundledSource("MCA Quests (renamed).jar", "MCA Quests (renamed).jar"));
        assertFalse(BuiltinPack.isBundledSource("another-mod-1.0.jar", "mcaquests-1.8.0.jar"));
        assertFalse(BuiltinPack.isBundledSource("mcaquests-1.8.0.jar", null), "unknown jar name: not guessed");
        assertFalse(BuiltinPack.isBundledSource("file/my_quests.zip"), "a datapack overriding the id");
        assertFalse(BuiltinPack.isBundledSource("mod/mcaquestsplus"));
        assertFalse(BuiltinPack.isBundledSource("vanilla"));
        assertFalse(BuiltinPack.isBundledSource(null));
    }
}
