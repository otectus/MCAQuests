package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.ResolvedValue;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A quest a player accepted under 1.7.1 meets its corrected 1.8.0 definition (1.8.0).
 *
 * <p>Without the reviewed upgrade, {@link QuestDrift} would pause every such copy as "definition changed"
 * the first time it was read. With it, a copy in the exact 1.7.1 shape is upgraded in place: the replaced
 * position starts with nothing paid, appended hand-ins start unpaid on fresh positions, and everything
 * else the copy carries is kept. Anything not in the reviewed shape — an override, a hand edit — keeps
 * the old protection. Each case below is one of the shapes the plan asks for: replacement, tag
 * conversion, append, template append, custom override, missing fingerprints, a genuine old deposit
 * and an already completed quest. The last group covers the removal that Echoes Below and The Relic
 * beneath the Well needed: a dropped position, with every later objective's progress moved up one place.
 */
class BundledObjectiveMigrationsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final String BUNDLED = "mod/mcaquests";

    @AfterEach
    void clearCatalogue() {
        QuestRegistry.replaceAllForTest(Map.of(), Map.of());
    }

    private static void install(String source, QuestDefinition... defs) {
        Map<ResourceLocation, QuestDefinition> loaded = new LinkedHashMap<>();
        Map<ResourceLocation, String> sources = new LinkedHashMap<>();
        for (QuestDefinition def : defs) {
            loaded.put(def.id(), def);
            sources.put(def.id(), source);
        }
        QuestRegistry.replaceAllForTest(loaded, sources);
    }

    private static ActiveQuest heldWith(QuestDefinition def, List<String> acceptedFingerprints,
                                        ResolvedTemplate template) {
        ActiveQuest active = ActiveQuest.create(def.id(), UUID.randomUUID(), Component.literal("Anna"),
                ResourceLocation.withDefaultNamespace("none"), ResourceLocation.withDefaultNamespace("overworld"),
                0L, Math.max(1, acceptedFingerprints.size()), template);
        active.setObjectiveFingerprints(acceptedFingerprints);
        return active;
    }

    private static String before(QuestDefinition def, int replacement) {
        return BundledObjectiveMigrations.entry(def.id()).orElseThrow().replacements().get(replacement).before();
    }

    private static String fp(String objectiveJson) {
        return BundledObjectiveMigrations.fingerprint(objectiveJson).orElseThrow();
    }

    @Test
    @DisplayName("a 1.7.1 Egg Hunt is upgraded, unpaid, and is not paused")
    void replacementUpgradesInPlace() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install(BUNDLED, egg);
        ActiveQuest held = heldWith(egg, List.of(fp(before(egg, 0))), null);
        UUID giver = held.villagerUuid();
        UUID instance = held.instance();
        long start = held.startGameTime();

        QuestDefinition resolved = held.resolve(egg);

        assertTrue(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(QuestDrift.fingerprints(resolved), held.objectiveFingerprints());
        assertFalse(QuestDrift.drifted(held, resolved), "a reviewed upgrade is not a definition change");
        QuestObjective eggs = resolved.objectives().get(0);
        assertTrue(DeliveryLedger.present(held.progress(0)), "a clean current-schema ledger");
        assertEquals(0, DeliveryLedger.units(eggs, held.progress(0)), "possession was never payment");
        assertEquals(6, DeliveryLedger.outstanding(eggs, held.progress(0)));
        assertEquals(giver, held.villagerUuid());
        assertEquals(instance, held.instance());
        assertEquals(start, held.startGameTime());
    }

    @Test
    @DisplayName("the upgrade is idempotent across reads, reloads, saves and restarts")
    void upgradeIsIdempotent() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install(BUNDLED, egg);
        ActiveQuest held = heldWith(egg, List.of(fp(before(egg, 0))), null);
        held.resolve(egg);
        ItemDeliveryObjective eggs = (ItemDeliveryObjective) egg.objectives().get(0);
        DeliveryLedger.credit(held.progress(0), DeliveryLedger.fingerprintOf(eggs), 2, 6); // a real deposit after

        held.resolve(egg);
        install(BUNDLED, egg); // a /reload: new generation, same content
        held.resolve(egg);
        ActiveQuest reloaded = ActiveQuest.load(held.save()); // a save and a restart
        reloaded.resolve(egg);

        assertEquals(2, DeliveryLedger.units(eggs, held.progress(0)), "the deposit made after the upgrade is kept");
        assertEquals(2, DeliveryLedger.units(eggs, reloaded.progress(0)));
        assertTrue(reloaded.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(held.objectiveFingerprints(), reloaded.objectiveFingerprints());
        assertFalse(QuestDrift.drifted(reloaded, reloaded.resolve(egg)));
    }

    @Test
    @DisplayName("the flower conversion starts with nothing delivered, whatever the old progress held")
    void tagConversionNeverMintsADonation() {
        QuestDefinition flowers = BundledQuests.load("unemployed/a_splash_of_color.json");
        install(BUNDLED, flowers);
        ActiveQuest held = heldWith(flowers, List.of(fp(before(flowers, 0))), null);
        held.progress(0).setCount(1); // read as a finished legacy hand-in by deliver_to_villager
        DeliverToVillagerObjective delivery = (DeliverToVillagerObjective) flowers.objectives().get(0);
        assertTrue(DeliveryLedger.legacySatisfied(delivery, held.progress(0)), "the hazard the plan names");

        QuestDefinition resolved = held.resolve(flowers);

        DeliverToVillagerObjective now = (DeliverToVillagerObjective) resolved.objectives().get(0);
        assertEquals(0, held.progress(0).count());
        assertEquals(0, DeliveryLedger.units(now, held.progress(0)));
        assertFalse(DeliveryLedger.proofAcknowledged(held.progress(0)));
        assertEquals(8, DeliveryLedger.outstanding(now, held.progress(0)));
    }

    @Test
    @DisplayName("an appended hand-in starts unpaid on a fresh position; the crafting credit survives")
    void appendKeepsTheWorkAndStartsTheHandInUnpaid() {
        QuestDefinition bow = BundledQuests.load("fletcher/a_fine_bow.json");
        install(BUNDLED, bow);
        List<String> shipped = QuestDrift.fingerprints(bow);
        ActiveQuest held = heldWith(bow, List.of(shipped.get(0)), null);
        held.progress(0).setCount(1);
        // Stale trailing progress at the new position: an old count and an old transfer marker.
        held.progress(1).setCount(3);
        held.progress(1).extra().putBoolean("delivered", true);

        QuestDefinition resolved = held.resolve(bow);

        assertEquals(1, held.progress(0).count(), "the crafting credit is kept");
        ItemDeliveryObjective handIn = (ItemDeliveryObjective) resolved.objectives().get(1);
        assertEquals(0, held.progress(1).count());
        assertEquals(0, handIn.deliveredUnits(held.progress(1)), "stale trailing progress is not payment");
        assertEquals(shipped, held.objectiveFingerprints());
        assertTrue(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
    }

    @Test
    @DisplayName("the fisherman template appends its hand-in from the frozen catch, and never rerolls")
    void templateAppendUsesTheFrozenValues() {
        QuestDefinition template = BundledQuests.load("templates/fisherman_catch.json");
        install(BUNDLED, template);
        Map<String, ResolvedValue> values = new LinkedHashMap<>();
        values.put("catch", new ResolvedValue.IdValue(RegistryKind.ITEM, ResourceLocation.withDefaultNamespace("cod")));
        values.put("count", new ResolvedValue.IntValue(2));
        ResolvedTemplate frozen = new ResolvedTemplate(values);
        // What a 1.7.1 copy recorded: the fingerprint of its one resolved fishing objective.
        ActiveQuest probe = heldWith(template, List.of(), frozen);
        String fishing = QuestDrift.fingerprints(probe.resolve(template)).get(0);
        ActiveQuest held = heldWith(template, List.of(fishing), frozen);
        held.progress(0).setCount(2);

        QuestDefinition resolved = held.resolve(template);

        assertEquals(2, held.progress(0).count(), "the catch already landed is kept");
        ItemDeliveryObjective handIn = assertInstanceOf(ItemDeliveryObjective.class, resolved.objectives().get(1));
        assertEquals(Items.COD, handIn.item());
        assertEquals(2, handIn.count());
        assertEquals(0, handIn.deliveredUnits(held.progress(1)));
        install(BUNDLED, template);
        ItemDeliveryObjective again = (ItemDeliveryObjective) held.resolve(template).objectives().get(1);
        assertEquals(Items.COD, again.item(), "a reload reads the same frozen values");
        assertEquals(2, again.count());
        assertFalse(QuestDrift.drifted(held, held.resolve(template)));
    }

    @Test
    @DisplayName("a datapack that overrides the quest keeps its own meaning: no forced upgrade")
    void overrideIsAuthoritative() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install("file/my_village_quests.zip", egg);
        ActiveQuest held = heldWith(egg, List.of(fp(before(egg, 0))), null);

        QuestDefinition resolved = held.resolve(egg);

        assertFalse(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertTrue(QuestDrift.drifted(held, resolved), "the ordinary drift protection still applies");
    }

    @Test
    @DisplayName("a saved shape nobody reviewed keeps the drift protection")
    void unrecognisedShapeStaysPaused() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install(BUNDLED, egg);
        String handEdited = "{\"type\":\"mcaquests:obtain_item\",\"item\":\"minecraft:egg\",\"count\":5}";
        ActiveQuest held = heldWith(egg, List.of(fp(handEdited)), null);

        QuestDefinition resolved = held.resolve(egg);

        assertFalse(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(BundledObjectiveMigrations.Result.UNRECOGNIZED,
                BundledObjectiveMigrations.reconcile(held, egg, resolved));
        assertTrue(QuestDrift.drifted(held, resolved));
    }

    @Test
    @DisplayName("the loaded definition must be the shipped 1.8.0 one, not some other edit under the id")
    void currentDefinitionMustBeTheShippedOne() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        QuestDefinition reworked = new QuestDefinition(egg.id(), true, 1, Optional.empty(), Optional.empty(),
                RepeatRule.DEFAULT, egg.giver(), Map.of(), List.of(new ItemDeliveryObjective(Items.EGG, 12, true)),
                List.of(), TurnInSpec.DEFAULT, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                OfferShaping.NONE, QuestReputationBlock.NONE);
        install(BUNDLED, reworked);
        ActiveQuest held = heldWith(reworked, List.of(fp(before(egg, 0))), null);

        QuestDefinition resolved = held.resolve(reworked);

        assertFalse(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertTrue(QuestDrift.drifted(held, resolved));
    }

    @Test
    @DisplayName("a copy saved before fingerprints gets clean delivery state, never invented payment")
    void legacyCopyGetsCleanState() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install(BUNDLED, egg);
        ActiveQuest held = heldWith(egg, List.of(), null);
        held.progress(0).extra().putBoolean("delivered", true); // a stale pre-1.6.5 transfer marker
        ItemDeliveryObjective eggs = (ItemDeliveryObjective) egg.objectives().get(0);
        assertTrue(DeliveryLedger.legacySatisfied(eggs, held.progress(0)), "the hazard: six units minted");

        QuestDefinition resolved = held.resolve(egg);

        assertEquals(0, DeliveryLedger.units(resolved.objectives().get(0), held.progress(0)));
        assertTrue(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertFalse(QuestDrift.drifted(held, resolved), "the established adoption policy still applies");
        assertEquals(QuestDrift.fingerprints(resolved), held.objectiveFingerprints());

        ActiveQuest untouched = heldWith(egg, List.of(), null);
        untouched.resolve(egg);
        assertFalse(untouched.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0),
                "a copy holding nothing at the changed position is left alone");
    }

    @Test
    @DisplayName("a genuine earlier deposit on an unchanged delivery survives the upgrade")
    void genuineDepositSurvives() {
        QuestDefinition honey = BundledQuests.load("relations/honey_for_the_healer.json");
        install(BUNDLED, honey);
        List<String> shipped = QuestDrift.fingerprints(honey);
        ActiveQuest held = heldWith(honey, shipped.subList(0, 3), null);
        DeliverToVillagerObjective bottles = (DeliverToVillagerObjective) honey.objectives().get(2);
        DeliveryLedger.credit(held.progress(2), DeliveryLedger.fingerprintOf(bottles), 3, 8);
        held.progress(0).setCount(2);
        held.progress(1).setCount(4);

        held.resolve(honey);

        assertEquals(3, DeliveryLedger.units(bottles, held.progress(2)), "three bottles already handed over");
        assertEquals(2, held.progress(0).count());
        assertEquals(4, held.progress(1).count());
        assertEquals(0, ((ItemDeliveryObjective) honey.objectives().get(3)).deliveredUnits(held.progress(3)));
        assertEquals(shipped, held.objectiveFingerprints());
    }

    @Test
    @DisplayName("an already completed quest is not reopened, re-billed or touched")
    void completedQuestsAreUntouched() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        install(BUNDLED, egg);
        PlayerQuestData data = new PlayerQuestData();
        UUID giver = UUID.randomUUID();
        data.history().recordCompletion(egg.id(), giver);
        ActiveQuest held = heldWith(egg, List.of(fp(before(egg, 0))), null);
        data.add(held);

        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());
        reloaded.active().forEach(active -> active.resolve(egg));

        assertEquals(1, reloaded.history().completionCount(egg.id()));
        assertEquals(1, reloaded.active().size());
        assertTrue(reloaded.active().get(0).hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
    }

    @Test
    @DisplayName("a replaced position in the middle keeps every other objective's progress")
    void middleReplacementKeepsTheRest() {
        QuestDefinition wart = BundledQuests.load("chains/remedy_embers_and_wart.json");
        install(BUNDLED, wart);
        List<String> shipped = QuestDrift.fingerprints(wart);
        List<String> accepted = new ArrayList<>(shipped);
        accepted.set(1, fp(before(wart, 0)));
        ActiveQuest held = heldWith(wart, accepted, null);
        held.progress(0).setCount(1);
        held.progress(2).setCount(4);

        held.resolve(wart);

        assertEquals(shipped, held.objectiveFingerprints());
        assertEquals(1, held.progress(0).count(), "the visit to the Nether is kept");
        assertEquals(4, held.progress(2).count(), "the blazes are kept");
        assertEquals(0, DeliveryLedger.units(wart.objectives().get(1), held.progress(1)));
    }

    @Test
    @DisplayName("an append nobody reviewed starts from fresh progress too, instead of stale trailing state")
    void anyAdoptedAppendStartsFresh() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("testpack", "grown");
        QuestObjective craft = new CraftItemObjective(new ItemTarget(Optional.of(Items.BOW), Optional.empty()), 1);
        QuestDefinition one = custom(id, List.of(craft));
        QuestDefinition two = custom(id, List.of(craft, new ItemDeliveryObjective(Items.BOW, 1, true)));
        ActiveQuest held = heldWith(one, QuestDrift.fingerprints(one), null);
        held.progress(0).setCount(1);
        ObjectiveProgress stale = held.progress(1);
        DeliveryLedger.credit(stale, "item_delivery:minecraft:arrow", 5, 5);

        assertFalse(QuestDrift.drifted(held, two));
        assertEquals(1, held.progress(0).count());
        assertTrue(held.progress(1).isEmpty(), "the old objective's ledger is not inherited");
        assertEquals(QuestDrift.fingerprints(two), held.objectiveFingerprints());
    }

    private static final List<String> SHORTENED = List.of("adventurer/echoes_below.json",
            "adventurer/relic_beneath_the_well.json");

    /** What a copy of a shortened quest was accepted with under 1.7.1: the removed objective back in place. */
    private static List<String> accepted171(QuestDefinition def) {
        List<String> accepted = new ArrayList<>(QuestDrift.fingerprints(def));
        for (BundledObjectiveMigrations.Removal removal : BundledObjectiveMigrations.entry(def.id()).orElseThrow().removals()) {
            accepted.add(removal.index(), fp(removal.before()));
        }
        return accepted;
    }

    @Test
    @DisplayName("a 1.7.1 Echoes Below or Relic drops the possession line and keeps the craft already made")
    void removalKeepsTheLaterProgress() {
        for (String file : SHORTENED) {
            QuestDefinition def = BundledQuests.load(file);
            install(BUNDLED, def);
            ActiveQuest held = heldWith(def, accepted171(def), null);
            held.progress(0).setCount(1); // the structure was entered
            held.progress(1).extra().putInt("structureX", 512); // the possession line's remembered destination
            held.progress(2).setCount(1); // the compass, or the pot, was crafted
            UUID instance = held.instance();
            long start = held.startGameTime();

            QuestDefinition resolved = held.resolve(def);

            assertTrue(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0), file);
            assertEquals(QuestDrift.fingerprints(resolved), held.objectiveFingerprints(), file);
            assertFalse(QuestDrift.drifted(held, resolved), file + ": a reviewed upgrade is not a definition change");
            assertEquals(2, held.allProgress().size(), file);
            assertEquals(1, held.progress(0).count(), file + ": the visit is kept");
            assertEquals(1, held.progress(1).count(), file + ": the craft moved up with its credit");
            assertFalse(held.progress(1).extra().contains("structureX"), file + ": nothing of the removed line is inherited");
            assertTrue(resolved.objectives().get(1).isSatisfied(null, held.progress(1)), file);
            assertEquals(instance, held.instance(), file);
            assertEquals(start, held.startGameTime(), file);
        }
    }

    @Test
    @DisplayName("a removal happens once: further reads, a reload and a restart never drop another position")
    void removalIsIdempotent() {
        QuestDefinition def = BundledQuests.load("adventurer/echoes_below.json");
        install(BUNDLED, def);
        ActiveQuest held = heldWith(def, accepted171(def), null);
        held.progress(0).setCount(1);
        held.progress(2).setCount(1);

        held.resolve(def);
        held.resolve(def);
        install(BUNDLED, def); // a /reload: new generation, same content
        held.resolve(def);
        ActiveQuest reloaded = ActiveQuest.load(held.save()); // a save and a restart
        install(BUNDLED, def);
        reloaded.resolve(def);

        for (ActiveQuest copy : List.of(held, reloaded)) {
            assertEquals(2, copy.allProgress().size());
            assertEquals(1, copy.progress(0).count());
            assertEquals(1, copy.progress(1).count());
            assertEquals(List.of(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0), List.copyOf(copy.contentMigrations()));
            assertFalse(QuestDrift.drifted(copy, copy.resolve(def)));
        }
    }

    @Test
    @DisplayName("a copy accepted with the shortened quest is left exactly as it is")
    void shortenedCopyIsCurrent() {
        QuestDefinition def = BundledQuests.load("adventurer/relic_beneath_the_well.json");
        install(BUNDLED, def);
        ActiveQuest held = heldWith(def, QuestDrift.fingerprints(def), null);
        held.progress(1).setCount(1);

        assertEquals(BundledObjectiveMigrations.Result.CURRENT, BundledObjectiveMigrations.reconcile(held, def, def));
        held.resolve(def);

        assertFalse(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(2, held.allProgress().size());
        assertEquals(1, held.progress(1).count());
    }

    @Test
    @DisplayName("a copy saved before fingerprints is realigned only when a later position holds something")
    void legacyRemovalRealignsOnlyWhatItMust() {
        QuestDefinition def = BundledQuests.load("adventurer/echoes_below.json");
        install(BUNDLED, def);
        ActiveQuest crafted = heldWith(def, List.of(), null);
        crafted.progress(0).setCount(1);
        crafted.progress(2).setCount(1); // three positions, as every copy saved before 1.7.0 has

        QuestDefinition resolved = crafted.resolve(def);

        assertTrue(crafted.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertFalse(QuestDrift.drifted(crafted, resolved), "the established adoption policy still applies");
        assertEquals(QuestDrift.fingerprints(resolved), crafted.objectiveFingerprints());
        assertEquals(1, crafted.progress(0).count());
        assertEquals(1, crafted.progress(1).count(), "the compass crafted before 1.7.0 is still crafted");

        ActiveQuest untouched = heldWith(def, List.of(), null);
        untouched.progress(0).setCount(1);
        untouched.progress(2); // three positions, nothing stored from the removed one on
        untouched.resolve(def);
        assertFalse(untouched.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0),
                "nothing to realign, so nothing is marked");
        assertEquals(1, untouched.progress(0).count());

        ActiveQuest fresh = heldWith(def, List.of(), null);
        fresh.progress(1).setCount(1); // two positions: accepted with the shortened quest a moment ago
        fresh.resolve(def);
        assertFalse(fresh.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(1, fresh.progress(1).count(), "a copy that never had the old shape is not shifted");
    }

    @Test
    @DisplayName("a removal needs the exact 1.7.1 shape and the shipped shortened quest, or nothing moves")
    void removalNeedsTheReviewedShapes() {
        QuestDefinition def = BundledQuests.load("adventurer/echoes_below.json");
        install(BUNDLED, def);
        List<String> handEdited = accepted171(def);
        handEdited.set(1, fp("{\"type\":\"mcaquests:obtain_item\",\"item\":\"minecraft:echo_shard\",\"count\":5}"));
        ActiveQuest edited = heldWith(def, handEdited, null);
        edited.progress(2).setCount(1);

        QuestDefinition resolved = edited.resolve(def);

        assertFalse(edited.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertTrue(QuestDrift.drifted(edited, resolved));
        assertEquals(3, edited.allProgress().size(), "nothing is moved for a shape nobody reviewed");
        assertEquals(1, edited.progress(2).count());

        // The quest loaded under the id is not the shortened one either: its craft asks for two compasses.
        QuestDefinition reworked = custom(def.id(), List.of(def.objectives().get(0),
                new CraftItemObjective(new ItemTarget(Optional.of(Items.RECOVERY_COMPASS), Optional.empty()), 2)));
        install(BUNDLED, reworked);
        ActiveQuest held = heldWith(reworked, accepted171(def), null);
        assertEquals(BundledObjectiveMigrations.Result.UNRECOGNIZED,
                BundledObjectiveMigrations.reconcile(held, reworked, reworked));
        assertEquals(3, held.allProgress().size());
    }

    @Test
    @DisplayName("a datapack that overrides a shortened quest keeps its own meaning")
    void removalLeavesAnOverrideAlone() {
        QuestDefinition def = BundledQuests.load("adventurer/relic_beneath_the_well.json");
        install("file/my_village_quests.zip", def);
        ActiveQuest held = heldWith(def, accepted171(def), null);
        held.progress(2).setCount(1);

        QuestDefinition resolved = held.resolve(def);

        assertFalse(held.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertTrue(QuestDrift.drifted(held, resolved), "the ordinary drift protection still applies");
        assertEquals(1, held.progress(2).count());
    }

    @Test
    @DisplayName("upgrade marks and a held hand-over survive a save")
    void newStateRoundTrips() {
        QuestDefinition egg = BundledQuests.load("unemployed/egg_hunt.json");
        ActiveQuest held = heldWith(egg, List.of(), null);
        held.addContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0);
        held.setTransactionFault("turn-in at game time 40: after the write, Inventory slot 3 holds 6x minecraft:egg");

        ActiveQuest reloaded = ActiveQuest.load(held.save());

        assertTrue(reloaded.hasContentMigration(BundledObjectiveMigrations.ITEM_HAND_INS_1_8_0));
        assertEquals(held.transactionFault(), reloaded.transactionFault());
        reloaded.setTransactionFault(null);
        assertTrue(ActiveQuest.load(reloaded.save()).transactionFault().isEmpty());
        assertFalse(ActiveQuest.load(heldWith(egg, List.of(), null).save()).save().contains("content_migrations"),
                "nothing is written for a copy that never needed it");
    }

    private static QuestDefinition custom(ResourceLocation id, List<QuestObjective> objectives) {
        return new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(), RepeatRule.DEFAULT,
                new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE), Map.of(),
                objectives, List.of(), TurnInSpec.DEFAULT, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE);
    }
}
