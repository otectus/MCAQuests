package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.compat.NumismaticPurseBridge;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Predicate;

/** Plans an entire hand-over before moving anything, preserving each stack's data. */
public final class InventoryTransfer {
    private InventoryTransfer() { }

    /**
     * True while a {@link Plan} is writing inventories on this thread.
     *
     * <p>Every write here happens on the server thread, and a {@link Container} write can run a
     * listener — MCA's villager inventory does — which is arbitrary third-party code that may reach
     * back into quest state. A second commit started from inside the first would plan against
     * half-written inventories and could debit the same physical stack twice, so it is refused.
     * Deliberately a plain field rather than a thread local: this is a server-thread invariant, and a
     * value that silently became per-thread would hide a threading bug rather than surface it.
     */
    private static boolean committing;

    /** True while an inventory hand-over is committing; a nested commit is refused rather than queued. */
    public static boolean isCommitting() {
        return committing;
    }

    /**
     * The slots a bulk delivery may take goods from: the hotbar and the main inventory, never worn
     * armour and never the offhand.
     *
     * <p>The offhand and the armour slots are <em>held</em> positions — a player wearing an enchanted
     * chestplate or keeping a shield up has expressed an intention about those items that "bring me six
     * iron" must not quietly override. They can still be delivered, but only by naming their slot
     * explicitly (which is what the Gift gesture does with the main hand).
     */
    public static IntSet defaultSourceSlots(Inventory inventory) {
        return sourceSlots(inventory, false, false);
    }

    /** {@link #defaultSourceSlots} plus whichever held positions the caller explicitly opted into. */
    public static IntSet sourceSlots(Inventory inventory, boolean includeOffhand, boolean includeArmour) {
        // Sized for every slot it can hold, so filling it does not rehash three times on every count.
        IntSet slots = new IntOpenHashSet(Inventory.INVENTORY_SIZE + 6);
        int size = inventory.getContainerSize();
        for (int slot = 0; slot < Math.min(Inventory.INVENTORY_SIZE, size); slot++) {
            slots.add(slot);
        }
        if (includeArmour) {
            for (int slot = Inventory.INVENTORY_SIZE; slot < Math.min(Inventory.SLOT_OFFHAND, size); slot++) {
                slots.add(slot);
            }
        }
        if (includeOffhand && Inventory.SLOT_OFFHAND < size) {
            slots.add(Inventory.SLOT_OFFHAND);
        }
        return slots;
    }

    /** The one-slot allowlist a held-item gesture authorizes. */
    public static IntSet singleSlot(int slot) {
        return slot < 0 ? IntSets.EMPTY_SET : IntSets.singleton(slot);
    }

    /** True for a slot the default policy would take goods from (hotbar or main inventory). */
    public static boolean isDefaultSourceSlot(int slot) {
        return slot >= 0 && slot < Inventory.INVENTORY_SIZE;
    }

    /**
     * How many matching items {@code slots} holds. The count the player is shown must come from the
     * same slot policy the hand-over will debit, or the screen promises stock the transaction refuses
     * to touch.
     */
    public static int countIn(Container source, @Nullable IntSet slots, Predicate<ItemStack> matches) {
        int found = 0;
        for (int slot = 0; slot < source.getContainerSize(); slot++) {
            if (slots != null && !slots.contains(slot)) {
                continue;
            }
            ItemStack stack = source.getItem(slot);
            if (!stack.isEmpty() && matches.test(stack)) {
                found += stack.getCount();
            }
        }
        return found;
    }

    /**
     * True for a stack with nothing about it a player would mind losing by accident: no custom name and
     * no enchantments. Damage deliberately does not count — a worn pillager crossbow is ordinary
     * stock, and refusing it is exactly the bug that made a two-crossbow delivery impossible to finish.
     *
     * <p>PORT: all three of those facts are data components in 1.21 rather than NBT tags, so the name
     * is {@link DataComponents#CUSTOM_NAME} and the enchantments are a component that is present but
     * empty on ordinary stock. Damage ({@link DataComponents#DAMAGE}) is deliberately not read at all.
     */
    public static boolean isPlain(ItemStack stack) {
        return !stack.has(DataComponents.CUSTOM_NAME)
                && stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty();
    }

    /**
     * What a {@link Plan#commit()} actually did, beyond the boolean it returns (1.8.0).
     *
     * <p>{@code false} from a commit used to mean only "nothing moved", and that was not always true: a
     * container can accept a write without throwing and then not hold what was written, and a listener
     * can put back the stack it was just told to remove. The outcome says which kind of {@code false}
     * a caller is holding, because the two failures are not handled alike. A {@link #RESTORED} plan left
     * every inventory as it found it and may simply be reported; an {@link #AMBIGUOUS} one may have
     * moved goods it could not put back, so nothing may be credited for it and it must not be retried
     * automatically.
     */
    public enum Outcome {
        /** Not committed yet. */
        PENDING,
        /** Every write landed and every inventory holds exactly what was planned. */
        COMMITTED,
        /** Refused before anything was written: invalid, reused, reentrant, or an inventory changed. */
        REFUSED,
        /** Something went wrong mid-write and every inventory was verified back to its snapshot. */
        RESTORED,
        /** Something went wrong mid-write and the snapshot could not be verified afterwards. */
        AMBIGUOUS
    }

    public static final class Plan {
        private final Container source;
        @Nullable
        private final Player purseOwner;
        private final Map<Container, Snapshot> inventories = new IdentityHashMap<>();
        private boolean valid = true;
        private boolean committed;
        private Outcome outcome = Outcome.PENDING;
        private String failureDetail = "";
        private long plannedPurseDebitBronze;
        private boolean purseDebited;

        public Plan(Container source) {
            this(source, null);
        }

        public Plan(Container source, @Nullable Player purseOwner) {
            this.source = source;
            this.purseOwner = purseOwner;
            snapshot(source);
        }

        /** What the last {@link #commit()} did; {@link Outcome#PENDING} until it has been called. */
        public Outcome outcome() {
            return outcome;
        }

        /**
         * A one-line description of why a commit did not land, for logs and the delivery diagnostic:
         * the first slot whose contents disagreed, or the exception a write threw. Empty otherwise.
         * Names an item and a count, never a stack's data.
         */
        public String failureDetail() {
            return failureDetail;
        }

        public boolean reserve(Item item, int count, @Nullable Container destination) {
            return reserve(stack -> stack.is(item), count, destination);
        }

        /** A null destination consumes the selected goods; otherwise they must all fit. */
        public boolean reserve(Predicate<ItemStack> matches, int count, @Nullable Container destination) {
            return reserve(null, matches, count, destination);
        }

        /**
         * As {@link #reserve(Predicate, int, Container)}, but only {@code slots} of the source may be
         * debited — the slots the player actually authorized.
         *
         * <p>This is what makes a Gift spend the stack in the player's hand and a menu delivery spend
         * the stacks the player picked. Reserving "any stack with this item id" instead would let a
         * player holding an ordinary crossbow pay with the named one two rows down, which is not what
         * they asked for and cannot be undone.
         *
         * <p>A {@code null} allowlist means the whole source, which is the historical behaviour of the
         * other two overloads. Slots are visited in ascending order either way, so a reservation is
         * deterministic and two overlapping requirements cannot both claim the same stack.
         */
        public boolean reserve(@Nullable IntSet slots, Predicate<ItemStack> matches, int count,
                               @Nullable Container destination) {
            return reserve(slots, null, matches, count, destination, false);
        }

        /**
         * As {@link #reserve(IntSet, Predicate, int, Container)}, with optional fallback to the player's
         * Numismatic Overhaul purse for plain coin deliveries once physical inventory stacks are exhausted.
         */
        public boolean reserve(@Nullable IntSet slots, @Nullable Item coinItem, Predicate<ItemStack> matches, int count,
                               @Nullable Container destination, boolean allowPurse) {
            if (!valid || committed || count < 0 || destination == source) {
                return valid = false;
            }
            Snapshot from = snapshot(source);
            Snapshot to = destination == null ? null : snapshot(destination);
            int remaining = count;
            for (int slot = 0; slot < from.planned.size(); slot++) {
                if (remaining <= 0) {
                    break;
                }
                ItemStack stack = from.planned.get(slot);
                if (stack.isEmpty() || (slots != null && !slots.contains(slot)) || !matches.test(stack)) {
                    continue;
                }
                int taken = Math.min(remaining, stack.getCount());
                ItemStack payload = stack.copy();
                payload.setCount(taken);
                if (to != null && insert(destination, to.planned, payload) != 0) {
                    return valid = false;
                }
                stack.shrink(taken);
                remaining -= taken;
            }
            if (remaining > 0 && allowPurse && purseOwner != null && coinItem != null) {
                OptionalLong unit = NumismaticPurseBridge.unitBronzeValue(coinItem);
                if (unit.isPresent()) {
                    long unitBronze = unit.getAsLong();
                    long availableBronze = Math.max(0L, NumismaticPurseBridge.balance(purseOwner) - plannedPurseDebitBronze);
                    long neededBronze = (long) remaining * unitBronze;
                    if (availableBronze >= neededBronze) {
                        if (to != null) {
                            int leftToMint = remaining;
                            int maxStack = Math.max(1, new ItemStack(coinItem).getMaxStackSize());
                            while (leftToMint > 0) {
                                int chunk = Math.min(leftToMint, maxStack);
                                if (insert(destination, to.planned, new ItemStack(coinItem, chunk)) != 0) {
                                    return valid = false;
                                }
                                leftToMint -= chunk;
                            }
                        }
                        plannedPurseDebitBronze = (Long.MAX_VALUE - plannedPurseDebitBronze < neededBronze)
                                ? Long.MAX_VALUE : plannedPurseDebitBronze + neededBronze;
                        remaining = 0;
                    }
                }
            }
            return valid = remaining == 0;
        }

        /**
         * Reserves {@code count} units from one exact source {@code slot}, simulating insertion into
         * {@code destination} when non-null. Used by {@code ObjectiveSettlementPlan} after solving
         * cross-row overlapping slot allocation.
         */
        public boolean reserveExactSlot(int slot, int count, @Nullable Container destination) {
            if (!valid || committed || count < 0 || destination == source) {
                return valid = false;
            }
            if (count == 0) {
                return true;
            }
            Snapshot from = snapshot(source);
            if (slot < 0 || slot >= from.planned.size()) {
                return valid = false;
            }
            ItemStack stack = from.planned.get(slot);
            if (stack.isEmpty() || stack.getCount() < count) {
                return valid = false;
            }
            Snapshot to = destination == null ? null : snapshot(destination);
            ItemStack payload = stack.copy();
            payload.setCount(count);
            if (to != null && insert(destination, to.planned, payload) != 0) {
                return valid = false;
            }
            stack.shrink(count);
            return true;
        }

        /**
         * Reserves {@code count} units of {@code coinItem} strictly from the player's Numismatic purse,
         * simulating destination insertion when non-null.
         */
        public boolean reservePurse(Item coinItem, int count, @Nullable Container destination) {
            if (!valid || committed || count < 0 || destination == source) {
                return valid = false;
            }
            if (count == 0) {
                return true;
            }
            if (purseOwner == null || coinItem == null) {
                return valid = false;
            }
            OptionalLong unit = NumismaticPurseBridge.unitBronzeValue(coinItem);
            if (unit.isEmpty()) {
                return valid = false;
            }
            long unitBronze = unit.getAsLong();
            long availableBronze = Math.max(0L, NumismaticPurseBridge.balance(purseOwner) - plannedPurseDebitBronze);
            long neededBronze = (long) count * unitBronze;
            if (availableBronze < neededBronze) {
                return valid = false;
            }
            Snapshot to = destination == null ? null : snapshot(destination);
            if (to != null) {
                int leftToMint = count;
                int maxStack = Math.max(1, new ItemStack(coinItem).getMaxStackSize());
                while (leftToMint > 0) {
                    int chunk = Math.min(leftToMint, maxStack);
                    if (insert(destination, to.planned, new ItemStack(coinItem, chunk)) != 0) {
                        return valid = false;
                    }
                    leftToMint -= chunk;
                }
            }
            plannedPurseDebitBronze = (Long.MAX_VALUE - plannedPurseDebitBronze < neededBronze)
                    ? Long.MAX_VALUE : plannedPurseDebitBronze + neededBronze;
            return true;
        }

        /**
         * Fails without mutation if any inventory changed after planning. Runs on the server thread.
         *
         * <p>Returns {@code true} only when the writes are verified: after every write and every
         * synchronous {@code setChanged} callback has run, each involved inventory must still be the
         * size it was and must hold, slot for slot, exactly what was planned — item, count and data
         * components (1.8.0). A container that ignores {@code setItem}, a destination that drops an
         * insert, or a listener that puts the old stack back is a failed hand-over, not a paid one.
         *
         * <p>A failure after the first write is rolled back to the snapshot and the rollback is itself
         * verified. {@link #outcome()} says which of the two it was; nothing here throws for it any more,
         * so a caller that only reads the boolean can still never credit a failed commit.
         */
        public boolean commit() {
            if (!valid || committed || committing) {
                // committing: a container listener has reentered from inside another hand-over. Its
                // snapshots were taken before that write and are no longer what is on the ground.
                if (outcome == Outcome.PENDING) {
                    outcome = Outcome.REFUSED;
                }
                return false;
            }
            for (Map.Entry<Container, Snapshot> entry : inventories.entrySet()) {
                if (firstDifference(entry.getKey(), entry.getValue().before) != null) {
                    outcome = Outcome.REFUSED;
                    return false;
                }
            }
            if (plannedPurseDebitBronze > 0L
                    && (purseOwner == null || NumismaticPurseBridge.balance(purseOwner) < plannedPurseDebitBronze)) {
                outcome = Outcome.REFUSED;
                return false;
            }
            committed = true;
            committing = true;
            try {
                if (plannedPurseDebitBronze > 0L) {
                    if (!NumismaticPurseBridge.debit(purseOwner, plannedPurseDebitBronze)) {
                        failureDetail = "Numismatic Overhaul purse debit failed";
                        outcome = Outcome.REFUSED;
                        valid = false;
                        return false;
                    }
                    purseDebited = true;
                }
                Throwable failure = null;
                try {
                    // Remove the player's goods before inserting them, including during inventory callbacks.
                    write(source, inventories.get(source));
                    inventories.forEach((container, snapshot) -> {
                        if (container != source) {
                            write(container, snapshot);
                        }
                    });
                    inventories.keySet().forEach(Container::setChanged);
                } catch (RuntimeException | LinkageError thrown) {
                    failure = thrown;
                }
                if (failure == null) {
                    String mismatch = firstMismatch(true);
                    if (mismatch == null) {
                        outcome = Outcome.COMMITTED;
                        return true;
                    }
                    failureDetail = "after the write, " + mismatch;
                } else {
                    failureDetail = "a write threw " + failure;
                }
                valid = false;
                boolean restored = restore(failure);
                outcome = restored ? Outcome.RESTORED : Outcome.AMBIGUOUS;
                if (!restored) {
                    String after = firstMismatch(false);
                    failureDetail = failureDetail + "; rollback left " + (after == null ? "an unreadable inventory" : after);
                }
                dev.otectus.mcaquests.McaQuests.LOGGER.error("[MCA: Quests] inventory hand-over failed ({}); "
                        + "{}; inventories involved: {}", failureDetail,
                        restored ? "every inventory was verified back to its snapshot"
                                : "the snapshot could NOT be verified afterwards, so nothing is credited for it",
                        describeContainers(), failure);
                return false;
            } finally {
                // Cleared on every path: a failed hand-over must not lock out every later delivery for
                // the rest of the session.
                committing = false;
            }
        }

        /**
         * Puts every slot that differs from its snapshot back, tells each inventory it changed, and
         * reports whether every inventory then verifiably matches the snapshot again.
         */
        private boolean restore(@Nullable Throwable failure) {
            for (Map.Entry<Container, Snapshot> entry : inventories.entrySet()) {
                Container container = entry.getKey();
                List<ItemStack> before = entry.getValue().before;
                for (int slot = 0; slot < before.size(); slot++) {
                    try {
                        if (!ItemStack.matches(container.getItem(slot), before.get(slot))) {
                            container.setItem(slot, before.get(slot).copy());
                        }
                    } catch (RuntimeException | LinkageError rollbackFailure) {
                        if (failure != null && rollbackFailure != failure) {
                            failure.addSuppressed(rollbackFailure);
                        }
                    }
                }
            }
            for (Container container : inventories.keySet()) {
                try {
                    container.setChanged();
                } catch (RuntimeException | LinkageError callbackFailure) {
                    if (failure != null && callbackFailure != failure) {
                        failure.addSuppressed(callbackFailure);
                    }
                }
            }
            return firstMismatch(false) == null
                    && (!purseDebited || NumismaticPurseBridge.refundSilent(purseOwner, plannedPurseDebitBronze));
        }

        /**
         * The first disagreement between every involved inventory and either the plan ({@code planned})
         * or the snapshot, in words; {@code null} when there is none. Every slot and the size are
         * compared, not only the slots that were written, so a callback that changed some other slot is
         * caught too.
         */
        @Nullable
        private String firstMismatch(boolean planned) {
            for (Map.Entry<Container, Snapshot> entry : inventories.entrySet()) {
                Snapshot snapshot = entry.getValue();
                String difference = firstDifference(entry.getKey(), planned ? snapshot.planned : snapshot.before);
                if (difference != null) {
                    return difference;
                }
            }
            return null;
        }

        private String describeContainers() {
            List<String> names = new ArrayList<>();
            for (Container container : inventories.keySet()) {
                names.add(container == source ? "source " + container.getClass().getName()
                        : "destination " + container.getClass().getName());
            }
            return String.join(", ", names);
        }

        private Snapshot snapshot(Container container) {
            return inventories.computeIfAbsent(container, Snapshot::new);
        }
    }

    /**
     * Where {@code container} disagrees with {@code expected}, or {@code null} when it holds exactly
     * that. Uses {@link ItemStack#matches}, which compares item, count and data components, so a renamed
     * or enchanted stack that came back as a plain one is a difference. A read that throws is reported
     * as one.
     */
    @Nullable
    private static String firstDifference(Container container, List<ItemStack> expected) {
        try {
            if (container.getContainerSize() != expected.size()) {
                return container.getClass().getSimpleName() + " has " + container.getContainerSize()
                        + " slots where " + expected.size() + " were expected";
            }
            for (int slot = 0; slot < expected.size(); slot++) {
                ItemStack actual = container.getItem(slot);
                if (!ItemStack.matches(actual, expected.get(slot))) {
                    return container.getClass().getSimpleName() + " slot " + slot + " holds " + summary(actual)
                            + " where " + summary(expected.get(slot)) + " was expected";
                }
            }
            return null;
        } catch (RuntimeException | LinkageError unreadable) {
            return container.getClass().getSimpleName() + " could not be read (" + unreadable + ")";
        }
    }

    /** An item and a count, never a stack's components: this ends up in logs and bug reports. */
    private static String summary(ItemStack stack) {
        if (stack.isEmpty()) {
            return "nothing";
        }
        return stack.getCount() + "x " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                + (stack.getComponentsPatch().isEmpty() ? "" : " (with data)");
    }

    private static final class Snapshot {
        private final List<ItemStack> before = new ArrayList<>();
        private final List<ItemStack> planned = new ArrayList<>();

        private Snapshot(Container container) {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                before.add(container.getItem(slot).copy());
                planned.add(container.getItem(slot).copy());
            }
        }
    }

    private static void write(Container container, Snapshot snapshot) {
        for (int slot = 0; slot < snapshot.planned.size(); slot++) {
            if (!ItemStack.matches(snapshot.before.get(slot), snapshot.planned.get(slot))) {
                container.setItem(slot, snapshot.planned.get(slot).copy());
            }
        }
    }

    private static int insert(Container container, List<ItemStack> contents, ItemStack payload) {
        int remaining = payload.getCount();
        // Fill matching stacks first, so multiple payload variants share capacity predictably.
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < contents.size() && remaining > 0; slot++) {
                ItemStack stack = contents.get(slot);
                if ((pass == 0) == stack.isEmpty() || !container.canPlaceItem(slot, payload)) {
                    continue;
                }
                if (!stack.isEmpty() && !ItemStack.isSameItemSameComponents(stack, payload)) {
                    continue;
                }
                int capacity = Math.min(container.getMaxStackSize(), payload.getMaxStackSize());
                int inserted = Math.min(remaining, Math.max(0, capacity - stack.getCount()));
                if (inserted <= 0) {
                    continue;
                }
                if (stack.isEmpty()) {
                    ItemStack placed = payload.copy();
                    placed.setCount(inserted);
                    contents.set(slot, placed);
                } else {
                    stack.grow(inserted);
                }
                remaining -= inserted;
            }
        }
        return remaining;
    }
}
