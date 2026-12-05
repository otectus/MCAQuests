package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.data.RegistryEntryCodec;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.server.level.ServerLevel;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;

/**
 * "Bring me N of an item." Completion is the player holding {@code count} of {@code item} <em>plus</em>
 * whatever they have already deposited: items are consumed (if {@code consume}) at turn-in
 * (spec sections 14, 19), but a player may also hand them over early through the Deliver action or
 * MCA's Gift, and those units are never charged again.
 *
 * <p>An optional {@code destination} sends the goods somewhere instead of destroying them — see
 * {@link DeliveryDestination}. That transfer is <b>exact-once and atomic</b>: capacity is measured
 * before anything moves, the player is only charged once the goods are actually in, and a marker is
 * written so a second turn-in cannot repeat it.
 */
public record ItemDeliveryObjective(Item item, int count, boolean consume,
                                    DeliveryDestination destination,
                                    Optional<SourceHint> source) implements QuestObjective {

    /**
     * The shape before {@code source} existed. See the note on the two-argument form below: adding a
     * record component breaks every caller of the canonical constructor, and there is no reason to
     * make an add-on pay that for a field whose absence means what it always meant.
     */
    public ItemDeliveryObjective(Item item, int count, boolean consume,
                                 DeliveryDestination destination) {
        this(item, count, consume, destination, Optional.empty());
    }

    /**
     * The shape this objective had before destinations existed, kept so an add-on that constructs one
     * in code still compiles. Adding a record component is a source break for every caller of the
     * canonical constructor, and there was no reason to make anyone pay it: no destination means the
     * historical behaviour, which is exactly what {@link DeliveryDestination#CONSUMED} is.
     */
    public ItemDeliveryObjective(Item item, int count, boolean consume) {
        this(item, count, consume, DeliveryDestination.CONSUMED);
    }

    public static final MapCodec<ItemDeliveryObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            RegistryEntryCodec.of(BuiltInRegistries.ITEM).fieldOf("item").forGetter(ItemDeliveryObjective::item),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(ItemDeliveryObjective::count),
            StrictCodecs.strictOptional(Codec.BOOL, "consume", true).forGetter(ItemDeliveryObjective::consume),
            StrictCodecs.strictOptional(DeliveryDestination.CODEC, "destination",
                    DeliveryDestination.CONSUMED).forGetter(ItemDeliveryObjective::destination),
            SourceHint.FIELD.forGetter(ItemDeliveryObjective::source)
    ).apply(instance, ItemDeliveryObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.ITEM_DELIVERY;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.item_delivery", count, item.getDescription());
    }

    /**
     * Where the goods can be got if the pack said, and otherwise where they are going.
     *
     * <p>A delivery has a place even when nobody has told it where the goods come from: the person
     * waiting for them. That was missed in the first cut of guidance, which treated "carry 24 wheat to
     * Gabrijel" as an objective with no location at all — and since deliveries are most of what this
     * mod asks for, the marker was usually absent, which read as a broken feature rather than an
     * honest silence.
     *
     * <p>It does not claim to say where wheat is. Nothing can: there is no index of wheat, and the
     * whole design of {@link SourceHint} is that a guess would send the player somewhere confidently
     * wrong. What it does say is where this quest wants them to end up, which is a true and useful
     * answer to "where next" — and for a village errand the fields are usually within sight of the
     * villager anyway.
     *
     * <p>This is a <em>marker</em>, not an outline. The giver is still not highlighted until the quest
     * is actually ready to hand in: a glowing villager means "go and interact with this person now",
     * and that is not yet true while the player is still gathering.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> hinted =
                source.flatMap(hint -> hint.guidance(player, active, progress, level));
        if (hinted.isPresent()) {
            return hinted;
        }
        return recipient(active, level).map(villager -> dev.otectus.mcaquests.quest.guidance.GuidanceTarget.ofEntity(
                villager, dev.otectus.mcaquests.quest.guidance.GuidanceKind.VILLAGER,
                dev.otectus.mcaquests.compat.McaCompat.getVillagerDisplayName(villager)));
    }

    /** The villager the goods are for: the giver, who is who an item delivery is always handed to. */
    private java.util.Optional<net.minecraft.world.entity.LivingEntity> recipient(ActiveQuest active,
                                                                                 ServerLevel level) {
        return level.getEntity(active.villagerUuid()) instanceof net.minecraft.world.entity.LivingEntity giver
                && dev.otectus.mcaquests.compat.McaCompat.isMcaVillager(giver)
                ? java.util.Optional.of(giver) : java.util.Optional.empty();
    }

    @Override
    public void validate(net.minecraft.resources.ResourceLocation questId, int index,
                         java.util.List<String> errors) {
        source.ifPresent(hint ->
                hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }

    @Override
    public int required() {
        return count;
    }

    /**
     * Deposits plus carried goods, capped at the requirement.
     *
     * <p>Deposits come first because they are already gone: a player who handed over four of six rods
     * and is carrying two has satisfied this objective, and counting only their inventory would ask
     * them to find four more.
     */
    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(deliveredUnits(progress) + countCarried(player), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        if (isProof()) {
            // A proof objective takes nothing, so it has no deposits and keeps its original meaning:
            // are you carrying all of them right now?
            return countCarried(player) >= count;
        }
        return deliveredUnits(progress) + countCarried(player) >= count;
    }

    /** True when this delivery only asks to be shown the goods: nothing is taken and nothing moves. */
    private boolean isProof() {
        return !consume && !destination.isTransfer();
    }

    /** How many units of this delivery the player has already handed over and will not pay for again. */
    public int deliveredUnits(ObjectiveProgress progress) {
        return DeliveryLedger.units(this, progress);
    }

    /** Units still owed after the ledger: what turn-in still has to take from the player. */
    public int outstandingUnits(ObjectiveProgress progress) {
        return Math.max(0, count - deliveredUnits(progress));
    }

    /**
     * True when the goods have somewhere to go. Checked before the turn-in is committed, so a villager
     * with a full inventory refuses the hand-over instead of swallowing the items into nowhere.
     */
    public boolean canDeliver(ServerPlayer player, @Nullable Entity giver) {
        return DeliveryService.canTransferOutstanding(player, this, new ObjectiveProgress(), giver);
    }

    /** As {@link #canDeliver}, for a partly-paid objective: only the outstanding units need room. */
    public boolean canDeliver(ServerPlayer player, @Nullable Entity giver, ObjectiveProgress progress) {
        return DeliveryService.canTransferOutstanding(player, this, progress, giver);
    }

    /** Why the hand-over was refused, for the player. */
    public Component refusalReason(ServerPlayer player, @Nullable Entity giver) {
        return destination.resolveContainer(player, giver).isEmpty()
                ? Component.translatable("mcaquests.message.delivery_no_target")
                : Component.translatable("mcaquests.message.delivery_full", item.getDescription());
    }

    /**
     * Destroys the goods, for the default {@code consume} destination. A transfer destination is
     * handled by {@link #deliver} instead, because it needs to know which villager is receiving and
     * this signature does not carry one.
     *
     * <p>Takes only what is still outstanding, and only from the slots the delivery policy allows:
     * the hotbar and the main inventory. A quest for a diamond chestplate does not get to take the one
     * the player is wearing, any more than the Deliver button does.
     */
    @Override
    public void consumeOnTurnIn(ServerPlayer player, ObjectiveProgress progress) {
        if (consume && !destination.isTransfer()) {
            take(player, outstandingUnits(progress));
        }
    }

    /**
     * Moves the outstanding goods from the player into the destination, exactly once.
     *
     * <p>Retained for add-ons, and now a call into {@link DeliveryService}: the preflight, the source
     * snapshot, the single commit and the ledger write are the same ones the menu and Gift use, so an
     * add-on cannot charge a player twice for a delivery they have partly paid. The quest manager still
     * plans every delivery of a turn-in together in one transaction.
     */
    public void deliver(ServerPlayer player, @Nullable Entity giver, ObjectiveProgress progress) {
        DeliveryService.transferOutstanding(player, this, progress, giver);
    }

    /** Removes up to {@code wanted} of the item from the player, returning how many were actually taken. */
    private int take(ServerPlayer player, int wanted) {
        int remaining = wanted;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize() && remaining > 0; slot++) {
            if (!InventoryTransfer.isDefaultSourceSlot(slot)) {
                continue; // worn armour and the offhand are held positions, not stock
            }
            ItemStack stack = inv.getItem(slot);
            if (stack.is(item)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        if (remaining > 0) {
            var unit = dev.otectus.mcaquests.compat.NumismaticPurseBridge.unitBronzeValue(item);
            if (unit.isPresent()) {
                int purseTake = Math.min(remaining,
                        dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, item));
                if (purseTake > 0 && dev.otectus.mcaquests.compat.NumismaticPurseBridge.debit(
                        player, (long) purseTake * unit.getAsLong())) {
                    remaining -= purseTake;
                }
            }
        }
        return wanted - remaining;
    }

    /**
     * The goods the player has that count towards this delivery.
     *
     * <p>Counted under the same slot policy the hand-over will debit: an item the player is wearing or
     * holding in their offhand is not stock this quest may spend, and counting it would promise a
     * turn-in that the transaction then refuses. The objective reads as short until the item is in the
     * pack, which is something the player can see and fix.
     *
     * <p>A proof delivery is the exception, because it debits nothing at all. "Show me two crossbows"
     * is answered by two crossbows anywhere on the player, exactly as the Deliver action's proof
     * acknowledgement counts them.
     */
    private int countCarried(ServerPlayer player) {
        int physical = InventoryTransfer.countIn(player.getInventory(),
                isProof() ? null : InventoryTransfer.defaultSourceSlots(player.getInventory()),
                stack -> stack.is(item));
        int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, item);
        return (int) Math.min(Integer.MAX_VALUE, (long) physical + purse);
    }

    @Override
    public ItemStack icon() {
        return new ItemStack(item);
    }

}
