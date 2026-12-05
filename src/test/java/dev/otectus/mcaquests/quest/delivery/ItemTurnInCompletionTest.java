package dev.otectus.mcaquests.quest.delivery;

import dev.otectus.mcaquests.quest.BundledObjectiveMigrations;
import dev.otectus.mcaquests.quest.GiverSpec;
import dev.otectus.mcaquests.quest.OfferShaping;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.RepeatRule;
import dev.otectus.mcaquests.quest.TurnInSpec;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.reputation.QuestReputationBlock;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import dev.otectus.mcaquests.quest.template.ResolvedTemplate;
import dev.otectus.mcaquests.quest.template.ResolvedValue;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.BundledQuests;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
 * The final turn-in's item hand-over, run against the quests that actually ship (1.8.0).
 *
 * <p>This is the half of completion that decides what leaves the player's inventory: the delivery plan
 * {@code QuestManager.completeQuest} commits between claiming the reward slot and paying rewards, and the
 * ledger it then writes. The reported bug lived exactly here — Egg Hunt completed and kept its eggs,
 * because the shipped request was authored as possession and the plan had nothing to take. Rewards,
 * history and quest removal need a running server and are covered by the reliability fixture.
 */
class ItemTurnInCompletionTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final QuestDefinition EGG_HUNT = BundledQuests.load("unemployed/egg_hunt.json");

    private static ActiveQuest held(QuestDefinition def) {
        return held(def, null);
    }

    private static ActiveQuest held(QuestDefinition def, ResolvedTemplate template) {
        ActiveQuest active = ActiveQuest.create(def.id(), UUID.randomUUID(), Component.literal("Anna"),
                ResourceLocation.withDefaultNamespace("none"), ResourceLocation.withDefaultNamespace("overworld"),
                0L, def.objectives().size(), template);
        dev.otectus.mcaquests.quest.QuestDrift.capture(active, active.resolve(def));
        return active;
    }

    /** What one turn-in takes: plans, commits and records, exactly as completion does. */
    private static boolean turnIn(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, def, active, null);
        if (!plan.isPlanned() || !plan.commit()) {
            return false;
        }
        plan.creditLedger(active);
        return true;
    }

    private static boolean allSatisfied(ServerPlayer player, QuestDefinition def, ActiveQuest active) {
        for (int i = 0; i < def.objectives().size(); i++) {
            if (!def.objectives().get(i).isSatisfied(player, active.progress(i))) {
                return false;
            }
        }
        return true;
    }

    @Test
    @DisplayName("Egg Hunt with ten eggs takes exactly six and leaves four")
    void eggHuntTakesSixOfTen() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));

        assertTrue(allSatisfied(player, EGG_HUNT, active));
        assertTrue(turnIn(player, EGG_HUNT, active));
        assertEquals(4, player.getInventory().countItem(Items.EGG));
        ItemDeliveryObjective eggs = (ItemDeliveryObjective) EGG_HUNT.objectives().get(0);
        assertEquals(6, eggs.deliveredUnits(active.progress(0)), "the ledger records what moved");
        assertEquals(0, eggs.outstandingUnits(active.progress(0)));
    }

    @Test
    @DisplayName("the 1.7.1 Egg Hunt definition completed and kept every egg: the defect, reproduced")
    void the171DefinitionKeptTheEggs() {
        String before = BundledObjectiveMigrations.entry(EGG_HUNT.id()).orElseThrow().replacements().get(0).before();
        QuestObjective possession = ObjectiveTypes.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString(before)).result().orElseThrow();
        QuestDefinition old171 = withObjectives(EGG_HUNT.id(), List.of(possession));
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(old171);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));

        assertTrue(allSatisfied(player, old171, active), "possession of six eggs completed the 1.7.1 quest");
        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, old171, active, null);
        assertTrue(plan.charges().isEmpty(), "and its turn-in had nothing to take");
        assertTrue(turnIn(player, old171, active));
        assertEquals(10, player.getInventory().countItem(Items.EGG),
                "the reported symptom: a completed request that kept the goods it asked for");
    }

    @Test
    @DisplayName("exactly six eggs empties the stack")
    void exactlySixEmptiesTheStack() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        player.getInventory().setItem(4, new ItemStack(Items.EGG, 6));

        assertTrue(turnIn(player, EGG_HUNT, active));
        assertTrue(player.getInventory().getItem(4).isEmpty());
    }

    @Test
    @DisplayName("five eggs is not enough: nothing completes and nothing is taken")
    void fiveEggsTakeNothing() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 5));

        assertFalse(allSatisfied(player, EGG_HUNT, active));
        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, EGG_HUNT, active, null);
        assertFalse(plan.isPlanned());
        assertFalse(plan.commit());
        assertEquals(5, player.getInventory().countItem(Items.EGG));
        assertEquals(0, ((ItemDeliveryObjective) EGG_HUNT.objectives().get(0)).deliveredUnits(active.progress(0)));
    }

    @Test
    @DisplayName("six eggs split across the hotbar and the pack are paid once; nothing else is touched")
    void splitStacksArePaidOnce() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        player.getInventory().setItem(2, new ItemStack(Items.EGG, 2));
        player.getInventory().setItem(20, new ItemStack(Items.EGG, 4));
        player.getInventory().setItem(3, new ItemStack(Items.BREAD, 5));
        player.getInventory().setItem(21, new ItemStack(Items.WHEAT, 7));

        assertTrue(turnIn(player, EGG_HUNT, active));
        assertEquals(0, player.getInventory().countItem(Items.EGG));
        assertEquals(5, player.getInventory().getItem(3).getCount());
        assertEquals(7, player.getInventory().getItem(21).getCount());
    }

    @Test
    @DisplayName("two eggs handed over early, ten carried: the turn-in takes four more")
    void earlierDepositIsNotChargedAgain() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        ItemDeliveryObjective eggs = (ItemDeliveryObjective) EGG_HUNT.objectives().get(0);
        DeliveryLedger.credit(active.progress(0), DeliveryLedger.fingerprintOf(eggs), 2, 6);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));

        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, EGG_HUNT, active, null);
        assertEquals(4, plan.charges().get(0).units());
        assertTrue(turnIn(player, EGG_HUNT, active));
        assertEquals(6, player.getInventory().countItem(Items.EGG));
        assertEquals(6, eggs.deliveredUnits(active.progress(0)), "six in total, never eight");
    }

    @Test
    @DisplayName("all six already handed over: the turn-in takes nothing further")
    void fullyDepositedTakesNothing() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        ItemDeliveryObjective eggs = (ItemDeliveryObjective) EGG_HUNT.objectives().get(0);
        DeliveryLedger.credit(active.progress(0), DeliveryLedger.fingerprintOf(eggs), 6, 6);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 10));

        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, EGG_HUNT, active, null);
        assertTrue(plan.charges().isEmpty());
        assertTrue(turnIn(player, EGG_HUNT, active));
        assertEquals(10, player.getInventory().countItem(Items.EGG));
    }

    @Test
    @DisplayName("Ink and Quill takes its four ink sacs")
    void inkAndQuillTakesTheInk() {
        QuestDefinition ink = BundledQuests.load("librarian/ink_and_quill.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(ink);
        player.getInventory().setItem(0, new ItemStack(Items.INK_SAC, 9));

        assertTrue(turnIn(player, ink, active));
        assertEquals(5, player.getInventory().countItem(Items.INK_SAC));
    }

    @Test
    @DisplayName("a delivery quest that was always correct is charged exactly as before (control)")
    void unchangedDeliveryIsTheControl() {
        QuestDefinition control = BundledQuests.load("templates/librarian_knowledge.json");
        Map<String, ResolvedValue> values = new LinkedHashMap<>();
        values.put("supply", new ResolvedValue.IdValue(RegistryKind.ITEM, ResourceLocation.withDefaultNamespace("paper")));
        values.put("count", new ResolvedValue.IntValue(5));
        ActiveQuest active = held(control, new ResolvedTemplate(values));
        QuestDefinition resolved = active.resolve(control);
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        player.getInventory().setItem(0, new ItemStack(Items.PAPER, 12));

        assertTrue(turnIn(player, resolved, active));
        assertEquals(7, player.getInventory().countItem(Items.PAPER));
    }

    @Test
    @DisplayName("a crafting request needs the crafting and the goods, and takes one bow, once")
    void craftRequestNeedsTheWorkAndTheGoods() {
        QuestDefinition bow = BundledQuests.load("fletcher/a_fine_bow.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();

        // Owned or bought output alone does not complete it.
        ActiveQuest bought = held(bow);
        player.getInventory().setItem(0, new ItemStack(Items.BOW));
        assertFalse(bow.objectives().get(0).isSatisfied(player, bought.progress(0)));
        assertFalse(allSatisfied(player, bow, bought));

        // Crafting credit with the bow gone: the credit stays, the hand-in is outstanding.
        ActiveQuest crafted = held(bow);
        crafted.progress(0).setCount(1);
        player.getInventory().clearContent();
        assertTrue(bow.objectives().get(0).isSatisfied(player, crafted.progress(0)));
        assertFalse(bow.objectives().get(1).isSatisfied(player, crafted.progress(1)));

        // Crafting credit and the goods: one physical hand-in.
        player.getInventory().setItem(5, new ItemStack(Items.BOW));
        assertTrue(allSatisfied(player, bow, crafted));
        assertTrue(turnIn(player, bow, crafted));
        assertEquals(0, player.getInventory().countItem(Items.BOW));
        assertEquals(1, crafted.progress(0).count(), "the crafting credit is untouched by the hand-in");
        assertEquals(1, ((ItemDeliveryObjective) bow.objectives().get(1)).deliveredUnits(crafted.progress(1)));
    }

    @Test
    @DisplayName("a fishing request and the template both need the catch and the hand-in, from frozen values")
    void fishingNeedsTheCatchAndTheHandIn() {
        QuestDefinition salmon = BundledQuests.load("fisherman/salmon_run.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(salmon);
        player.getInventory().setItem(0, new ItemStack(Items.SALMON, 5));
        assertFalse(allSatisfied(player, salmon, active), "carrying salmon is not catching them");
        active.progress(0).setCount(5);
        assertTrue(allSatisfied(player, salmon, active));
        assertTrue(turnIn(player, salmon, active));
        assertEquals(0, player.getInventory().countItem(Items.SALMON));

        QuestDefinition template = BundledQuests.load("templates/fisherman_catch.json");
        for (Object[] combination : new Object[][]{{"cod", 2, Items.COD}, {"tropical_fish", 3, Items.TROPICAL_FISH}}) {
            Map<String, ResolvedValue> values = new LinkedHashMap<>();
            values.put("catch", new ResolvedValue.IdValue(RegistryKind.ITEM,
                    ResourceLocation.withDefaultNamespace((String) combination[0])));
            values.put("count", new ResolvedValue.IntValue((Integer) combination[1]));
            ActiveQuest copy = held(template, new ResolvedTemplate(values));
            QuestDefinition resolved = copy.resolve(template);
            Item item = (Item) combination[2];
            int count = (Integer) combination[1];
            assertEquals(2, resolved.objectives().size());
            ItemDeliveryObjective handIn = assertInstanceOf(ItemDeliveryObjective.class, resolved.objectives().get(1));
            assertEquals(item, handIn.item(), "the hand-in is the frozen catch");
            assertEquals(count, handIn.count(), "and the frozen count");
            assertEquals(count, resolved.objectives().get(0).required());

            ServerPlayer fisher = BundledQuests.inventoryOnlyPlayer();
            fisher.getInventory().setItem(0, new ItemStack(item, count + 2));
            copy.progress(0).setCount(count);
            assertTrue(allSatisfied(fisher, resolved, copy));
            assertTrue(turnIn(fisher, resolved, copy));
            assertEquals(2, fisher.getInventory().countItem(item), "only the frozen count is taken");
            assertEquals(handIn, copy.resolve(template).objectives().get(1), "reading again never rerolls");
        }
    }

    @Test
    @DisplayName("possession and milestone objectives keep their goods")
    void possessionAndMilestonesKeepTheGoods() {
        QuestDefinition ledger = BundledQuests.load("adventurer/drowned_ledger.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(ledger);
        player.getInventory().setItem(0, new ItemStack(Items.PRISMARINE_CRYSTALS, 8));
        DeliveryService.TurnInPlan plan = DeliveryService.planTurnIn(player, ledger, active, null);
        assertTrue(plan.charges().isEmpty(), "a possession objective owes no hand-in");
        assertTrue(turnIn(player, ledger, active));
        assertEquals(8, player.getInventory().countItem(Items.PRISMARINE_CRYSTALS));

        QuestDefinition trial = BundledQuests.load("adventurer/trial_by_fire.json");
        ActiveQuest trialCopy = held(trial);
        player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SWORD));
        assertTrue(DeliveryService.planTurnIn(player, trial, trialCopy, null).charges().isEmpty(),
                "the crafted blade is the player's; the rods are paid by explicit hand-in");
    }

    @Test
    @DisplayName("the Accolade's sword is shown, never taken, and never credited as a deposit")
    void accoladeSwordIsShown() {
        QuestDefinition accolade = BundledQuests.loadPath(
                "src/main/resources/compatpacks/capitals_court/data/mcaquests/mcaquests/quests/compat/capitals/the_accolade.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(accolade);
        player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
        DeliverToVillagerObjective sword = (DeliverToVillagerObjective) accolade.objectives().get(1);
        DeliveryLedger.acknowledgeProof(active.progress(1), DeliveryLedger.fingerprintOf(sword));

        assertTrue(DeliveryService.planTurnIn(player, accolade, active, null).charges().isEmpty());
        assertEquals(0, DeliveryLedger.units(sword, active.progress(1)), "a proof banks no units");
        assertEquals(1, player.getInventory().countItem(Items.IRON_SWORD));
    }

    @Test
    @DisplayName("worn or offhand goods do not pay a bulk turn-in; moving them into the pack does")
    void heldPositionsAreNotStock() {
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(EGG_HUNT);
        player.getInventory().setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.EGG, 6));

        assertFalse(EGG_HUNT.objectives().get(0).isSatisfied(player, active.progress(0)));
        assertFalse(DeliveryService.planTurnIn(player, EGG_HUNT, active, null).isPlanned());
        assertEquals(6, player.getInventory().getItem(Inventory.SLOT_OFFHAND).getCount());

        player.getInventory().setItem(Inventory.SLOT_OFFHAND, ItemStack.EMPTY);
        player.getInventory().setItem(9, new ItemStack(Items.EGG, 6));
        assertTrue(turnIn(player, EGG_HUNT, active));
        assertTrue(player.getInventory().getItem(9).isEmpty());
    }

    @Test
    @DisplayName("ordinary stock pays first; a named stack keeps its name and stays")
    void namedStockIsKept() {
        QuestDefinition ink = BundledQuests.load("librarian/ink_and_quill.json");
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(ink);
        ItemStack named = new ItemStack(Items.INK_SAC, 4);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Squid's last gift"));
        player.getInventory().setItem(0, named.copy());
        player.getInventory().setItem(1, new ItemStack(Items.INK_SAC, 4));

        assertTrue(turnIn(player, ink, active));
        assertTrue(ItemStack.matches(named, player.getInventory().getItem(0)), "the named stack is untouched");
        assertTrue(player.getInventory().getItem(1).isEmpty());
    }

    @Test
    @DisplayName("two consuming obligations for the same goods cannot spend one egg twice")
    void overlappingObligationsShareOneReservation() {
        QuestDefinition two = withObjectives(ResourceLocation.fromNamespaceAndPath("testpack", "two_egg_rows"),
                List.of(new ItemDeliveryObjective(Items.EGG, 6, true), new ItemDeliveryObjective(Items.EGG, 4, true)));
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        ActiveQuest active = held(two);
        player.getInventory().setItem(0, new ItemStack(Items.EGG, 8));

        assertFalse(DeliveryService.planTurnIn(player, two, active, null).isPlanned(),
                "eight eggs cannot pay six and four");
        assertEquals(8, player.getInventory().countItem(Items.EGG));
        player.getInventory().setItem(1, new ItemStack(Items.EGG, 2));
        assertTrue(turnIn(player, two, active));
        assertEquals(0, player.getInventory().countItem(Items.EGG));
    }

    @Test
    @DisplayName("an explicit destination takes the goods even with consume:false, and only once")
    void destinationWithoutConsumeStillTransfersOnce() {
        ItemDeliveryObjective toTheLarder = new ItemDeliveryObjective(Items.BREAD, 3, false,
                new dev.otectus.mcaquests.quest.objective.DeliveryDestination(
                        dev.otectus.mcaquests.quest.objective.DeliveryDestination.Kind.TOWNSTEAD_VILLAGER_INVENTORY,
                        dev.otectus.mcaquests.compat.TownsteadTarget.GIVER));
        assertFalse(DeliveryLedger.isProofOnly(toTheLarder), "a destination outranks consume:false");
        DeliveryService.Obligation obligation = DeliveryService.Obligation.of(toTheLarder, 0).orElseThrow();
        assertTrue(obligation.transfers());
        assertFalse(obligation.proofOnly());

        // The turn-in's own reservation, against a real container standing in for the villager's inventory
        // (a Townstead inventory cannot be resolved in a unit test).
        ServerPlayer player = BundledQuests.inventoryOnlyPlayer();
        player.getInventory().setItem(0, new ItemStack(Items.BREAD, 5));
        net.minecraft.world.SimpleContainer larder = new net.minecraft.world.SimpleContainer(4);
        ObjectiveProgress progress = new ObjectiveProgress();
        int owed = DeliveryLedger.outstanding(toTheLarder, progress);
        dev.otectus.mcaquests.quest.objective.InventoryTransfer.Plan plan =
                new dev.otectus.mcaquests.quest.objective.InventoryTransfer.Plan(player.getInventory());
        assertTrue(plan.reserve(dev.otectus.mcaquests.quest.objective.InventoryTransfer.defaultSourceSlots(
                player.getInventory()), obligation.matcher(), owed, larder));
        assertTrue(plan.commit());
        DeliveryLedger.credit(progress, obligation.fingerprint(), owed, 3);

        assertEquals(2, player.getInventory().countItem(Items.BREAD));
        assertEquals(3, larder.countItem(Items.BREAD), "moved into the destination, not destroyed");
        assertEquals(0, DeliveryLedger.outstanding(toTheLarder, progress), "and never owed again");
    }

    private static QuestDefinition withObjectives(ResourceLocation id, List<QuestObjective> objectives) {
        return new QuestDefinition(id, true, 1, Optional.empty(), Optional.empty(), RepeatRule.DEFAULT,
                new GiverSpec(List.of(), true, Integer.MIN_VALUE, Integer.MAX_VALUE), Map.of(),
                objectives, List.of(), TurnInSpec.DEFAULT, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), OfferShaping.NONE, QuestReputationBlock.NONE);
    }
}
