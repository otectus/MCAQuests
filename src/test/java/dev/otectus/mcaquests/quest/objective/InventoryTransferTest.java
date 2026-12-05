package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InventoryTransferTest {
    static { TestBootstrap.ensureBootstrapped(); }

    @Test
    void sharedSourceCannotPayTwoObjectivesWithOneStack() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8));
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 6, null));
        assertFalse(plan.reserve(Items.BREAD, 6, null));
        assertFalse(plan.commit());
        assertEquals(8, source.getItem(0).getCount());
    }

    @Test
    void destinationsShareCapacityAcrossTheWholeQuest() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8),
                new ItemStack(Items.CARROT, 8));
        SimpleContainer destination = new SimpleContainer(1);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));
        assertFalse(plan.reserve(Items.CARROT, 8, destination));
        assertFalse(plan.commit());
        assertTrue(destination.isEmpty());
        assertEquals(8, source.getItem(0).getCount());
        assertEquals(8, source.getItem(1).getCount());
    }

    @Test
    void handoverPreservesNamesAndNeverMergesDifferentStackData() {
        ItemStack named = new ItemStack(Items.BREAD, 3);
        named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Family recipe"));
        SimpleContainer source = new SimpleContainer(named);
        SimpleContainer destination = new SimpleContainer(new ItemStack(Items.BREAD, 60), ItemStack.EMPTY);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 3, destination));
        assertTrue(plan.commit());
        assertTrue(source.isEmpty());
        assertEquals(60, destination.getItem(0).getCount());
        assertEquals(3, destination.getItem(1).getCount());
        assertEquals("Family recipe", destination.getItem(1).getHoverName().getString());
        assertFalse(plan.commit(), "a transaction can only commit once");
    }

    @Test
    void tagStylePayloadCanTransferMultipleMatchingItems() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.OAK_LOG, 3),
                new ItemStack(Items.BIRCH_LOG, 4));
        SimpleContainer destination = new SimpleContainer(2);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(stack -> stack.is(Items.OAK_LOG) || stack.is(Items.BIRCH_LOG), 6, destination));
        assertTrue(plan.commit());
        assertEquals(1, source.getItem(1).getCount());
        assertEquals(3, destination.getItem(0).getCount());
        assertEquals(3, destination.getItem(1).getCount());
    }

    @Test
    void stalePlanDoesNotOverwriteAnInventoryChange() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8));
        SimpleContainer destination = new SimpleContainer(1);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));
        destination.setItem(0, new ItemStack(Items.DIAMOND));
        assertFalse(plan.commit());
        assertEquals(8, source.getItem(0).getCount());
        assertTrue(destination.getItem(0).is(Items.DIAMOND));
    }

    @Test
    void throwingContainerListenerRestoresBothInventories() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8));
        SimpleContainer destination = new SimpleContainer(1);
        destination.addListener(ignored -> { throw new IllegalStateException("broken inventory listener"); });
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));
        assertFalse(plan.commit());
        assertEquals(InventoryTransfer.Outcome.RESTORED, plan.outcome());
        assertEquals(8, source.getItem(0).getCount());
        assertTrue(destination.isEmpty());
    }

    // ------------------------------------------------------------------ 1.8.0: verified writes

    /** A container that accepts {@code setItem} without complaint and keeps what it had. */
    private static final class IgnoringContainer extends SimpleContainer {
        private IgnoringContainer(ItemStack... contents) {
            super(contents); // the constructor fills its slots directly, not through setItem
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            // Silently refuses, the way an inventory with its own rules can.
        }
    }

    private static SimpleContainer ignoringWrites(ItemStack... contents) {
        return new IgnoringContainer(contents);
    }

    @Test
    void aSourceThatIgnoresTheDebitIsNotAPaidHandOver() {
        SimpleContainer source = ignoringWrites(new ItemStack(Items.EGG, 10));
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.EGG, 6, null));

        assertFalse(plan.commit(), "a write that did not land is not a payment");
        assertEquals(InventoryTransfer.Outcome.RESTORED, plan.outcome());
        assertEquals(10, source.getItem(0).getCount(), "and nothing was lost");
        assertTrue(plan.failureDetail().contains("slot 0"), plan.failureDetail());
    }

    @Test
    void aDestinationThatDropsTheInsertIsRolledBack() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8));
        SimpleContainer destination = ignoringWrites(ItemStack.EMPTY);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));

        assertFalse(plan.commit());
        assertEquals(InventoryTransfer.Outcome.RESTORED, plan.outcome());
        assertEquals(8, source.getItem(0).getCount(), "the player's goods came back");
        assertTrue(destination.isEmpty());
    }

    @Test
    void aListenerThatPutsTheOldStackBackIsCaught() {
        ItemStack original = new ItemStack(Items.BREAD, 8);
        SimpleContainer source = new SimpleContainer(original.copy());
        boolean[] restoredOnce = {false};
        source.addListener(container -> {
            if (!restoredOnce[0] && container.getItem(0).isEmpty()) {
                restoredOnce[0] = true;
                container.setItem(0, original.copy()); // a third-party "undo" that would duplicate the goods
            }
        });
        SimpleContainer destination = new SimpleContainer(1);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));

        assertFalse(plan.commit(), "the goods would have been in two places");
        assertEquals(InventoryTransfer.Outcome.RESTORED, plan.outcome());
        assertEquals(8, source.getItem(0).getCount());
        assertTrue(destination.isEmpty(), "the copy in the destination was taken back out");
    }

    @Test
    void aRollbackThatCannotBeVerifiedIsAmbiguousAndNeverThrows() {
        // The source takes the debit once and refuses every later write, including the rollback; the
        // destination's listener throws on insert, so the hand-over has to be undone.
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8)) {
            private int writes;

            @Override
            public void setItem(int slot, ItemStack stack) {
                if (writes++ == 0) {
                    super.setItem(slot, stack);
                }
            }
        };
        SimpleContainer destination = new SimpleContainer(1);
        destination.addListener(ignored -> { throw new IllegalStateException("broken inventory listener"); });
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.BREAD, 8, destination));

        assertFalse(plan.commit(), "an ambiguous hand-over is never a paid one");
        assertEquals(InventoryTransfer.Outcome.AMBIGUOUS, plan.outcome());
        assertTrue(plan.failureDetail().contains("rollback left"), plan.failureDetail());
        assertFalse(InventoryTransfer.isCommitting(), "a failed hand-over does not lock out later ones");
    }

    @Test
    void outcomesNameTheRefusals() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 8));
        InventoryTransfer.Plan stale = new InventoryTransfer.Plan(source);
        assertTrue(stale.reserve(Items.BREAD, 2, null));
        source.setItem(0, new ItemStack(Items.BREAD, 7));
        assertFalse(stale.commit());
        assertEquals(InventoryTransfer.Outcome.REFUSED, stale.outcome(), "changed after planning: nothing written");
        assertEquals(7, source.getItem(0).getCount());

        InventoryTransfer.Plan once = new InventoryTransfer.Plan(source);
        assertTrue(once.reserve(Items.BREAD, 2, null));
        assertTrue(once.commit());
        assertEquals(InventoryTransfer.Outcome.COMMITTED, once.outcome());
        assertFalse(once.commit());
        assertEquals(InventoryTransfer.Outcome.COMMITTED, once.outcome(), "a second commit changes nothing");
        assertEquals(5, source.getItem(0).getCount());
    }

    @Test
    void namedEnchantedAndDamagedGoodsKeepTheirDataThroughATransferAndARollback() {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Oathkeeper"));
        sword.setDamageValue(37);
        SimpleContainer source = new SimpleContainer(sword.copy());
        SimpleContainer destination = new SimpleContainer(1);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertTrue(plan.reserve(Items.IRON_SWORD, 1, destination));
        assertTrue(plan.commit());
        assertTrue(ItemStack.matches(sword, destination.getItem(0)), "the name and the damage moved with it");

        SimpleContainer back = new SimpleContainer(sword.copy());
        SimpleContainer refusing = ignoringWrites(ItemStack.EMPTY);
        InventoryTransfer.Plan failed = new InventoryTransfer.Plan(back);
        assertTrue(failed.reserve(Items.IRON_SWORD, 1, refusing));
        assertFalse(failed.commit());
        assertTrue(ItemStack.matches(sword, back.getItem(0)), "a rollback restores the stack exactly");
    }

    @Test
    void customSlotRestrictionsAndStackLimitsAreRespected() {
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.BREAD, 12));
        SimpleContainer destination = new SimpleContainer(2) {
            @Override public int getMaxStackSize() { return 4; }
            @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 1; }
        };
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source);
        assertFalse(plan.reserve(Items.BREAD, 5, destination));
        assertFalse(plan.commit());
        assertEquals(12, source.getItem(0).getCount());
        InventoryTransfer.Plan valid = new InventoryTransfer.Plan(source);
        assertTrue(valid.reserve(Items.BREAD, 4, destination));
        assertTrue(valid.commit());
        assertTrue(destination.getItem(0).isEmpty());
        assertEquals(4, destination.getItem(1).getCount());
    }
}
