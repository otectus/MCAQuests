package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData;
import dev.otectus.mcaquests.quest.delivery.DeliveryResult;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.reward.CurrencyReward;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;

/**
 * Zero-menu spot delivery handler (Runecraft §03 / §07):
 * A player reading a notice or hearing a shortage can hand requested goods directly to the named
 * receiver (or predeclared deputy) via MCA's Gift action without accepting a quest beforehand.
 */
public final class SpotDeliveryBridge {

    private SpotDeliveryBridge() {
    }

    public static Optional<DeliveryService.Outcome> trySpotGiftDelivery(
            ServerPlayer player, LivingEntity recipient, ItemStack heldStack) {
        if (player == null || recipient == null || heldStack == null || heldStack.isEmpty()) {
            return Optional.empty();
        }
        if (!McaQuestsConfig.COMMON.enableZeroMenuSpotDelivery.get()) {
            return Optional.empty();
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return Optional.empty();
        }
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        long day = BusinessClockSavedData.get(server).currentBusinessDay();
        ledger.releaseExpiredReservations(server.overworld().getGameTime(), day);
        UUID rxUuid = recipient.getUUID();
        OrderSettlementLedger.OrderRecord matched = findSpotOrder(ledger, rxUuid, heldStack);
        if (matched == null || (!matched.isOpen() && day > matched.solvedElsewhereDay() + 1)) {
            return Optional.empty();
        }
        return deliver(player, matched, rxUuid.toString(), heldStack);
    }

    public static Optional<DeliveryService.Outcome> deliver(ServerPlayer player,
            OrderSettlementLedger.OrderRecord matched, String receiver, ItemStack heldStack) {
        MinecraftServer server = player.getServer();
        if (server == null || !matched.dimension().equals(player.level().dimension().location())
                || heldStack != player.getMainHandItem() || !matchesCommodity(matched.commodityKey(), heldStack)) {
            return Optional.empty();
        }
        OrderSettlementLedger ledger = OrderSettlementLedger.get(server);
        if (matched.unitPayoutDirect() > 0 && (dev.otectus.mcaquests.quest.reward.CurrencyProvider.currencyItem().isEmpty()
                || (matched.causeId().startsWith("pantry:") && !VillageEconomy.currencyAvailable()))) {
            player.sendSystemMessage(Component.translatable("mcaquests.commission.receipts_unavailable"));
            return Optional.of(DeliveryService.Outcome.of(DeliveryResult.STALE_REQUEST));
        }
        if (matched.isOpen() && matched.availableForPlayer(player.getUUID()) == 0) {
            player.sendSystemMessage(Component.translatable("mcaquests.board.unavailable"));
            return Optional.of(DeliveryService.Outcome.of(DeliveryResult.STALE_REQUEST));
        }
        if (!matched.isOpen() || matched.uncoveredDemand() <= 0) {
            // "The Late Arrival" (§07): leave items untouched and show the dated receipt naming solver.
            Component solver = supplier(server, matched.solvedElsewhereBy());
            player.sendSystemMessage(Component.translatable(
                    "mcaquests.spot.late_arrival_receipt",
                    solver,
                    Math.max(1L, matched.solvedElsewhereDay())));
            return Optional.of(new DeliveryService.Outcome(
                    DeliveryResult.ALREADY_DELIVERED, 0, matched.initialDemand(), matched.initialDemand()));
        }

        // Commit 1 unit directly from main hand inside single-owner ledger transaction.
        CompoundTag snapshot = (CompoundTag) heldStack.copyWithCount(1).save(server.registryAccess(), new CompoundTag());
        Component deliveredName = heldStack.getHoverName();
        long businessDay = BusinessClockSavedData.get(server).currentBusinessDay();
        long gameTime = server.overworld().getGameTime();
        String nonce = "spot:" + UUID.randomUUID();
        OrderSettlementLedger.CommitResult commit = ledger.commitPlayerDelivery(
                matched.orderId(),
                player.getUUID(),
                nonce,
                1,
                matched.revision(),
                businessDay,
                gameTime,
                player.getUUID().toString(),
                player.getUUID().toString(),
                player.getUUID().toString(),
                receiver,
                false,
                snapshot, () -> {
                    heldStack.shrink(1);
                    player.getInventory().setChanged();
                }, coins -> {
                    VillageEconomy.received(server, matched, 1);
                    if (coins > 0) CurrencyReward.payoutConfiguredCurrency(player, Math.toIntExact(coins));
                });

        if (!commit.committed()) {
            if (commit.alreadyClosed()) {
                Component solver = supplier(server, matched.solvedElsewhereBy());
                player.sendSystemMessage(Component.translatable(
                        "mcaquests.spot.late_arrival_receipt",
                        solver,
                        Math.max(1L, matched.solvedElsewhereDay())));
                return Optional.of(new DeliveryService.Outcome(
                        DeliveryResult.ALREADY_DELIVERED, 0, matched.initialDemand(), matched.initialDemand()));
            }
            return Optional.of(DeliveryService.Outcome.of(DeliveryResult.STALE_REQUEST));
        }

        if (commit.deduplicatedReplay()) return Optional.of(DeliveryService.Outcome.of(DeliveryResult.ALREADY_DELIVERED));
        DeliverySettledReceipt receipt = commit.receipt();
        if (receipt != null) {
            player.level().playSound(null, player.blockPosition(),
                    dev.otectus.mcaquests.sound.ModSounds.HAND_IN_SETTLED.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.0F);
            player.sendSystemMessage(Component.translatable(
                    "mcaquests.spot.settled",
                    receipt.quantity(),
                    deliveredName,
                    receipt.amountPaid(),
                    receipt.uncoveredAfter()));
        }
        int totalDelivered = Math.max(1, matched.initialDemand() - matched.uncoveredDemand());
        DeliveryResult res = matched.uncoveredDemand() <= 0
                ? DeliveryResult.DELIVERY_SATISFIED
                : DeliveryResult.DELIVERED_PARTIAL;
        return Optional.of(new DeliveryService.Outcome(res, 1, totalDelivered, matched.initialDemand()));
    }

    /** Reconcile only this player's own transfers. Unknown external journal formats stay pending. */
    public static void recoverOnLogin(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        var ledger = OrderSettlementLedger.get(server);
        ledger.recoverPendingTransfers(server, entry -> {
            if (!entry.playerUuid().equals(player.getUUID()) || !entry.clientActionNonce().startsWith("spot:")
                    || !entry.payeeId().equals(player.getUUID().toString())) return false;
            if (entry.phase() == PendingTransferJournal.Phase.PREPARED) return true;
            if (entry.phase() == PendingTransferJournal.Phase.PAYOUT_DUE || ledger.hasCommittedNonce(entry)) {
                if (entry.owedCoins() < 0 || entry.owedCoins() > Integer.MAX_VALUE || !VillageEconomy.currencyAvailable()) return false;
                CurrencyReward.payoutConfiguredCurrency(player, (int) entry.owedCoins());
                return true;
            }
            if (entry.phase() != PendingTransferJournal.Phase.ITEMS_WITHDRAWN) return false;
            var stack = ItemStack.parseOptional(server.registryAccess(), entry.itemsSnapshot());
            if (stack.isEmpty() || stack.getCount() != entry.quantity()) return false;
            dev.otectus.mcaquests.quest.reward.ItemRewardDelivery.grant(player, stack);
            return true;
        });
    }

    private static OrderSettlementLedger.OrderRecord findSpotOrder(
            OrderSettlementLedger ledger, UUID recipientUuid, ItemStack stack) {
        OrderSettlementLedger.OrderRecord closed = null;
        for (OrderSettlementLedger.OrderRecord rec : ledger.allOrders()) {
            if (!rec.allowZeroMenuSpotDelivery()) {
                continue;
            }
            boolean receiverMatch = recipientUuid.equals(rec.primaryReceiverId())
                    || recipientUuid.equals(rec.deputyReceiverId());
            if (!receiverMatch) {
                continue;
            }
            if (matchesCommodity(rec.commodityKey(), stack)) {
                if (rec.isOpen()) return rec;
                if (rec.solvedElsewhereDay() > 0) closed = rec;
            }
        }
        return closed;
    }

    public static Component supplier(MinecraftServer server, String actor) {
        if ("carrier".equals(actor)) return Component.translatable("mcaquests.board.carrier");
        try {
            var player = server.getPlayerList().getPlayer(UUID.fromString(actor));
            if (player != null) return player.getName();
        } catch (IllegalArgumentException ignored) {
            // External providers may use opaque actor keys.
        }
        return Component.translatable("mcaquests.board.supplier");
    }

    public static boolean matchesCommodity(String commodityKey, ItemStack stack) {
        if (commodityKey == null || commodityKey.isBlank() || stack == null || stack.isEmpty()) {
            return false;
        }
        String raw = commodityKey.startsWith("#") ? commodityKey.substring(1) : commodityKey;
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            return false;
        }
        if (commodityKey.startsWith("#")) {
            TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
            return stack.is(tag);
        }
        Item direct = BuiltInRegistries.ITEM.get(id);
        if (direct != null && BuiltInRegistries.ITEM.containsKey(id)) {
            return stack.is(direct);
        }
        // Also tolerate unprefixed tag ids authored as commodity_tag
        TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
        return stack.is(tag);
    }
}
