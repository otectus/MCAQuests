package dev.otectus.mcaquests.quest.delivery;

import dev.otectus.mcaquests.quest.objective.CraftCommissionObjective;
import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.ProfessionCommissionObjective;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies unified single-transaction objective settlement across deliveries and commissions
 * (HIGH-07 / T1.5 / Q11).
 */
class CommissionSettlementTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static IntSet slots(int... indices) {
        IntSet set = new IntOpenHashSet();
        for (int i : indices) {
            set.add(i);
        }
        return set;
    }

    @Test
    @DisplayName("two matching commission rows cannot both spend a single item unit")
    void twoRowsCannotSpendOneUnit() {
        SimpleContainer inv = new SimpleContainer(new ItemStack(Items.IRON_SWORD, 1));
        ItemDeliveryObjective d0 = new ItemDeliveryObjective(Items.IRON_SWORD, 1, true);
        ItemDeliveryObjective d1 = new ItemDeliveryObjective(Items.IRON_SWORD, 1, true);

        List<ObjectiveSettlementPlan.RowDemand> demands = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, d0, 1,
                        s -> s.is(Items.IRON_SWORD), null, false, false, true, false, null, slots(0), s -> null),
                new ObjectiveSettlementPlan.RowDemand(1, ObjectiveSettlementPlan.RowKind.PROFESSION_COMMISSION, d1, 1,
                        s -> s.is(Items.IRON_SWORD), null, false, false, true, false, null, slots(0), s -> null)
        );
        ObjectiveSettlementPlan plan = ObjectiveSettlementPlan.planForDemands(inv, null, List.of(0, 1), demands, null);
        assertFalse(plan.isPlanned(), "one unit must never satisfy two consuming commission rows");
        assertFalse(plan.commit());
        assertEquals(1, inv.getItem(0).getCount(), "refused settlement must leave inventory untouched");
    }

    @Test
    @DisplayName("overlapping broad and narrow predicates reassign deterministically to cover both rows")
    void broadAndNarrowPredicatesReassign() {
        // Broad predicate appears FIRST (index 0) and matches slot 0 (oak) and slot 1 (birch).
        // Narrow predicate appears SECOND (index 1) and matches ONLY slot 0 (oak).
        SimpleContainer inv = new SimpleContainer(new ItemStack(Items.OAK_LOG, 1), new ItemStack(Items.BIRCH_LOG, 1));
        ItemDeliveryObjective dummy = new ItemDeliveryObjective(Items.OAK_LOG, 1, true);

        List<ObjectiveSettlementPlan.RowDemand> demands = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.PROFESSION_COMMISSION, dummy, 1,
                        s -> s.is(Items.OAK_LOG) || s.is(Items.BIRCH_LOG),
                        null, false, false, false, false, null, slots(0, 1), s -> null),
                new ObjectiveSettlementPlan.RowDemand(1, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, dummy, 1,
                        s -> s.is(Items.OAK_LOG),
                        null, false, false, true, false, null, slots(0, 1), s -> null)
        );
        ObjectiveSettlementPlan plan = ObjectiveSettlementPlan.planForDemands(inv, null, List.of(0, 1), demands, null);
        assertTrue(plan.isPlanned(), "broad + narrow overlap must succeed when distinct units cover both");
        assertTrue(plan.commit());
        assertEquals(InventoryTransfer.Outcome.COMMITTED, plan.outcome());
        assertTrue(inv.isEmpty());
    }

    @Test
    @DisplayName("two heirloom commissions cannot claim the same artifact UUID even if duplicated across slots")
    void heirloomArtifactUuidIsClaimedAtMostOnce() {
        UUID duplicateUuid = UUID.randomUUID();
        UUID secondUuid = UUID.randomUUID();
        ItemStack swordA = new ItemStack(Items.DIAMOND_SWORD, 1);
        ItemStack swordClone = new ItemStack(Items.DIAMOND_SWORD, 1);
        swordA.getOrCreateTag().putUUID("test_artifact", duplicateUuid);
        swordClone.getOrCreateTag().putUUID("test_artifact", duplicateUuid);

        SimpleContainer dupInv = new SimpleContainer(swordA, swordClone);
        ItemDeliveryObjective dummy = new ItemDeliveryObjective(Items.DIAMOND_SWORD, 1, true);
        java.util.function.Function<ItemStack, UUID> extractor = s ->
                s.hasTag() && s.getTag().hasUUID("test_artifact") ? s.getTag().getUUID("test_artifact") : null;

        List<ObjectiveSettlementPlan.RowDemand> demands = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, dummy, 1,
                        s -> s.is(Items.DIAMOND_SWORD), null, false, true, true, false, null, slots(0, 1), extractor),
                new ObjectiveSettlementPlan.RowDemand(1, ObjectiveSettlementPlan.RowKind.CRAFT_COMMISSION, dummy, 1,
                        s -> s.is(Items.DIAMOND_SWORD), null, false, true, true, false, null, slots(0, 1), extractor)
        );
        assertFalse(ObjectiveSettlementPlan.planForDemands(dupInv, null, List.of(0, 1), demands, null).isPlanned(),
                "duplicate artifact UUID across two slots must not satisfy two heirloom commissions");

        ItemStack swordB = new ItemStack(Items.DIAMOND_SWORD, 1);
        swordB.getOrCreateTag().putUUID("test_artifact", secondUuid);
        SimpleContainer genuineInv = new SimpleContainer(swordA.copy(), swordB);
        ObjectiveSettlementPlan okPlan = ObjectiveSettlementPlan.planForDemands(
                genuineInv, null, List.of(0, 1), demands, null);
        assertTrue(okPlan.isPlanned(), "two distinct artifact UUIDs satisfy both heirloom commissions");
        assertTrue(okPlan.commit());
        assertTrue(genuineInv.isEmpty());
    }

    @Test
    @DisplayName("offhand slot is excluded by default slot policy and partial destination capacity refuses cleanly")
    void offhandExcludedAndPartialDestinationRefused() {
        SimpleContainer inv = new SimpleContainer(Inventory.SLOT_OFFHAND + 1);
        inv.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.WHEAT, 4));
        IntSet mainSlots = new IntOpenHashSet();
        for (int s = 0; s < Inventory.INVENTORY_SIZE; s++) {
            mainSlots.add(s);
        }
        ItemDeliveryObjective delivery = new ItemDeliveryObjective(Items.WHEAT, 4, true);

        List<ObjectiveSettlementPlan.RowDemand> offhandDemand = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.ITEM_DELIVERY, delivery, 4,
                        s -> s.is(Items.WHEAT), Items.WHEAT, false, false, true, true, null, mainSlots, s -> null)
        );
        assertFalse(ObjectiveSettlementPlan.planForDemands(inv, null, List.of(0), offhandDemand, null).isPlanned(),
                "items sitting only in offhand must not satisfy default-slot consuming rows");

        // Move wheat into slot 0, but destination only has room for 2 (1 slot with 62 wheat already in it).
        inv.setItem(0, new ItemStack(Items.WHEAT, 4));
        SimpleContainer partialDest = new SimpleContainer(1);
        partialDest.setItem(0, new ItemStack(Items.WHEAT, 62));

        List<ObjectiveSettlementPlan.RowDemand> partialDemand = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.ITEM_DELIVERY, delivery, 4,
                        s -> s.is(Items.WHEAT), Items.WHEAT, false, false, true, true, partialDest, mainSlots, s -> null)
        );
        ObjectiveSettlementPlan refused = ObjectiveSettlementPlan.planForDemands(
                inv, null, List.of(0), partialDemand, null);
        assertFalse(refused.isPlanned(), "destination accepting only 2 of 4 must refuse cleanly");
        assertEquals(delivery, refused.refusedDestination());
        assertEquals(4, inv.getItem(0).getCount());
        assertEquals(62, partialDest.getItem(0).getCount());
    }

    @Test
    @DisplayName("slot mutation or revalidator failure between plan and commit refuses with zero charge")
    void commitRevalidatesSlotsAndExternalState() {
        SimpleContainer inv = new SimpleContainer(new ItemStack(Items.IRON_INGOT, 3));
        ItemDeliveryObjective delivery = new ItemDeliveryObjective(Items.IRON_INGOT, 3, true);
        List<ObjectiveSettlementPlan.RowDemand> demands = List.of(
                new ObjectiveSettlementPlan.RowDemand(0, ObjectiveSettlementPlan.RowKind.ITEM_DELIVERY, delivery, 3,
                        s -> s.is(Items.IRON_INGOT), Items.IRON_INGOT, false, false, true, true, null, slots(0), s -> null)
        );

        // Case 1: inventory changes between plan and commit.
        ObjectiveSettlementPlan plan1 = ObjectiveSettlementPlan.planForDemands(inv, null, List.of(0), demands, () -> true);
        assertTrue(plan1.isPlanned());
        inv.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        assertFalse(plan1.commit());
        assertEquals(InventoryTransfer.Outcome.REFUSED, plan1.outcome());
        assertEquals(2, inv.getItem(0).getCount());

        // Case 2: receiver/state revalidator fails at commit time.
        inv.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        AtomicBoolean receiverValid = new AtomicBoolean(true);
        ObjectiveSettlementPlan plan2 = ObjectiveSettlementPlan.planForDemands(
                inv, null, List.of(0), demands, receiverValid::get);
        assertTrue(plan2.isPlanned());
        receiverValid.set(false);
        assertFalse(plan2.commit());
        assertEquals(InventoryTransfer.Outcome.REFUSED, plan2.outcome());
        assertEquals(3, inv.getItem(0).getCount());
    }

    @Test
    @DisplayName("ActiveQuest settled_rows round-trips through NBT and is omitted when empty")
    void settledRowsRoundTripAndOmittedWhenEmpty() {
        ActiveQuest clean = new ActiveQuest(new ResourceLocation("test", "comm"),
                UUID.randomUUID(), Component.literal("Rowan"), null,
                new ResourceLocation("minecraft", "overworld"), 10L, List.of(), null, null);
        assertFalse(clean.save().contains("settled_rows"), "empty settled_rows must not write NBT noise");

        UUID receipt = UUID.randomUUID();
        clean.recordSettledRow(2, 3, receipt);
        ActiveQuest reloaded = ActiveQuest.load(clean.save());
        assertEquals(3, reloaded.settledUnits(2));
        assertTrue(reloaded.hasSettledRow(2));
        assertEquals(receipt, reloaded.settledRow(2).orElseThrow().receipt());
        assertEquals(0, reloaded.settledUnits(0));
    }
}
