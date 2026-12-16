package dev.otectus.mcaquests.narrative.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Write-ahead transfer journal entry persisted BEFORE inventory/currency mutation (Runecraft §16).
 * On load, distinguish outstanding payouts from uncommitted withdrawals and terminal entries.
 */
public record PendingTransferJournal(
        UUID journalId,
        String orderId,
        UUID playerUuid,
        String clientActionNonce,
        String makerId,
        String courierId,
        String payeeId,
        String receiverId,
        int quantity,
        long owedCoins,
        CompoundTag itemsSnapshot,
        Phase phase,
        long createdTick) {

    public enum Phase {
        PREPARED("prepared"),
        ITEMS_WITHDRAWN("items_withdrawn"),
        PAYOUT_DUE("payout_due"),
        COINS_PAID("coins_paid"),
        REFUNDED("refunded");

        private final String serializedName;

        Phase(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static Phase byName(String raw) {
            for (Phase p : values()) {
                if (p.serializedName.equalsIgnoreCase(raw)) {
                    return p;
                }
            }
            return PREPARED;
        }
    }

    public PendingTransferJournal withPhase(Phase next) {
        return new PendingTransferJournal(journalId, orderId, playerUuid, clientActionNonce,
                makerId, courierId, payeeId, receiverId, quantity, owedCoins,
                itemsSnapshot.copy(), next, createdTick);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("journal_id", journalId);
        tag.putString("order_id", orderId);
        tag.putUUID("player_uuid", playerUuid);
        tag.putString("nonce", clientActionNonce);
        tag.putString("maker_id", makerId);
        tag.putString("courier_id", courierId);
        tag.putString("payee_id", payeeId);
        tag.putString("receiver_id", receiverId);
        tag.putInt("quantity", quantity);
        tag.putLong("owed_coins", owedCoins);
        tag.put("items_snapshot", itemsSnapshot.copy());
        tag.putString("phase", phase.serializedName());
        tag.putLong("created_tick", createdTick);
        return tag;
    }

    @Nullable
    public static PendingTransferJournal load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("journal_id") || !tag.hasUUID("player_uuid")) {
            return null;
        }
        return new PendingTransferJournal(
                tag.getUUID("journal_id"),
                tag.getString("order_id"),
                tag.getUUID("player_uuid"),
                tag.getString("nonce"),
                tag.getString("maker_id"),
                tag.getString("courier_id"),
                tag.getString("payee_id"),
                tag.getString("receiver_id"),
                tag.getInt("quantity"),
                tag.getLong("owed_coins"),
                tag.contains("items_snapshot", Tag.TAG_COMPOUND) ? tag.getCompound("items_snapshot").copy() : new CompoundTag(),
                Phase.byName(tag.getString("phase")),
                tag.getLong("created_tick"));
    }
}
