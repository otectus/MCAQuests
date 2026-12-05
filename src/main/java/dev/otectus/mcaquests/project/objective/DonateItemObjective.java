package dev.otectus.mcaquests.project.objective;

import dev.otectus.mcaquests.data.StrictCodecs;


import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * "Donate N of an item into the project pool." Unlike the quest {@code item_delivery} (possession,
 * consumed only at final turn-in), a donation is consumed <em>immediately</em> at the sponsor click and
 * banked into shared progress — so a shared pool can never double-count two players each merely holding
 * the items.
 */
public record DonateItemObjective(ItemTarget target, int count, int perPlayerCap) implements ProjectObjective {

    public static final MapCodec<DonateItemObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ItemTarget.MAP_CODEC.forGetter(DonateItemObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(DonateItemObjective::count),
            StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "per_player_cap", 0).forGetter(DonateItemObjective::perPlayerCap)
    ).apply(instance, DonateItemObjective::new));

    @Override
    public ProjectObjectiveType<?> type() {
        return ProjectObjectiveTypes.DONATE_ITEM;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.donate_item", count, target.describe());
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public void validate(net.minecraft.resources.ResourceLocation projectId, String phaseKey, int index,
                         java.util.List<String> errors) {
        if (target.item().isEmpty() && target.tag().isEmpty()) {
            errors.add("Project '" + projectId + "': phase '" + phaseKey + "' objective[" + index
                    + "] donate_item target must specify 'item' or 'tag'.");
        } else if (target.item().isPresent() && target.tag().isPresent()) {
            errors.add("Project '" + projectId + "': phase '" + phaseKey + "' objective[" + index
                    + "] donate_item target cannot specify both 'item' and 'tag'.");
        }
    }

    @Override
    public boolean isAvailable(net.minecraft.server.level.ServerLevel level,
                               dev.otectus.mcaquests.project.state.ProjectState state) {
        return !dev.otectus.mcaquests.quest.target.TagAvailability.isDefinitelyEmpty(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, target.tag());
    }

    @Override
    public boolean isEventDriven() {
        return false;
    }

    @Override
    public boolean isContribution() {
        return true;
    }

    @Override
    public int perPlayerCap() {
        return perPlayerCap;
    }

    @Override
    public int contribute(ServerPlayer player, SharedObjectiveProgress progress, int effectiveCap) {
        int remaining = count - progress.count();
        if (remaining <= 0) {
            return 0;
        }
        if (effectiveCap > 0) {
            remaining = Math.min(remaining, effectiveCap - progress.contributionOf(player.getUUID()));
        }
        if (remaining <= 0) {
            return 0;
        }
        int take = Math.min(remaining, countInInventory(player));
        if (take <= 0) {
            return 0;
        }
        consume(player, take);
        progress.add(take);
        progress.addContribution(player.getUUID(), take);
        return take;
    }

    private int countInInventory(ServerPlayer player) {
        int found = 0;
        Inventory inv = player.getInventory();
        int stockLimit = Math.min(Inventory.INVENTORY_SIZE, inv.getContainerSize());
        for (int slot = 0; slot < stockLimit; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (target.matches(stack)
                    && dev.otectus.mcaquests.quest.objective.InventoryTransfer.isPlain(stack)
                    && !stack.isDamaged()) {
                found += stack.getCount();
            }
        }
        if (target.item().isPresent() && target.tag().isEmpty()) {
            int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, target.item().get());
            return (int) Math.min(Integer.MAX_VALUE, (long) found + purse);
        }
        return found;
    }

    private void consume(ServerPlayer player, int amount) {
        int remaining = amount;
        boolean changed = false;
        Inventory inv = player.getInventory();
        int stockLimit = Math.min(Inventory.INVENTORY_SIZE, inv.getContainerSize());
        for (int slot = 0; slot < stockLimit && remaining > 0; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (target.matches(stack)
                    && dev.otectus.mcaquests.quest.objective.InventoryTransfer.isPlain(stack)
                    && !stack.isDamaged()) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
                changed = true;
            }
        }
        if (changed) {
            inv.setChanged();
        }
        if (remaining > 0 && target.item().isPresent() && target.tag().isEmpty()) {
            var coinItem = target.item().get();
            var unit = dev.otectus.mcaquests.compat.NumismaticPurseBridge.unitBronzeValue(coinItem);
            if (unit.isPresent()) {
                int purseTake = Math.min(remaining,
                        dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, coinItem));
                if (purseTake > 0) {
                    dev.otectus.mcaquests.compat.NumismaticPurseBridge.debit(
                            player, (long) purseTake * unit.getAsLong());
                }
            }
        }
    }
}
