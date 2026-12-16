package dev.otectus.mcaquests.api.economy;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * Single-owner, durable economic settlement receipt (Runecraft §04 / §16).
 *
 * <p>Only the designated order owner creates and persists a {@code DeliverySettledReceipt} inside one
 * two-phase commit. Quest trackers, Chronicle entries, Notice Boards, and Villager memories consume it
 * strictly as read-only observers and never mint a second payout.
 */
public record DeliverySettledReceipt(
        int schema,
        String eventId,
        String kind,
        String causeId,
        String orderId,
        int orderRevision,
        String settlementId,
        long businessDay,
        String actorId,
        String makerId,
        String courierId,
        String payeeId,
        String receiverId,
        int quantity,
        String unit,
        long amountPaid,
        int stockAfter,
        int uncoveredAfter,
        String visibility,
        int publicQuantityReceived,
        int publicUncoveredAfter) {

    public static final int CURRENT_SCHEMA = 1;
    public static final String KIND_DELIVERY_SETTLED = "delivery_settled";

    public DeliverySettledReceipt {
        schema = schema <= 0 ? CURRENT_SCHEMA : schema;
        eventId = nonNull(eventId);
        kind = kind == null || kind.isBlank() ? KIND_DELIVERY_SETTLED : kind;
        causeId = nonNull(causeId);
        orderId = nonNull(orderId);
        orderRevision = Math.max(1, orderRevision);
        settlementId = nonNull(settlementId);
        businessDay = Math.max(0L, businessDay);
        actorId = nonNull(actorId);
        makerId = makerId == null || makerId.isBlank() ? actorId : makerId;
        courierId = courierId == null || courierId.isBlank() ? actorId : courierId;
        payeeId = payeeId == null || payeeId.isBlank() ? actorId : payeeId;
        receiverId = nonNull(receiverId);
        quantity = Math.max(0, quantity);
        unit = unit == null || unit.isBlank() ? "unit" : unit;
        amountPaid = Math.max(0L, amountPaid);
        stockAfter = Math.max(0, stockAfter);
        uncoveredAfter = Math.max(0, uncoveredAfter);
        visibility = visibility == null || visibility.isBlank() ? "participants" : visibility;
        publicQuantityReceived = Math.max(0, publicQuantityReceived);
        publicUncoveredAfter = Math.max(0, publicUncoveredAfter);
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("schema", schema);
        root.addProperty("eventId", eventId);
        root.addProperty("kind", kind);
        root.addProperty("causeId", causeId);
        root.addProperty("orderId", orderId);
        root.addProperty("orderRevision", orderRevision);
        root.addProperty("settlementId", settlementId);
        root.addProperty("businessDay", businessDay);
        root.addProperty("actorId", actorId);
        root.addProperty("makerId", makerId);
        root.addProperty("courierId", courierId);
        root.addProperty("payeeId", payeeId);
        root.addProperty("receiverId", receiverId);
        root.addProperty("quantity", quantity);
        root.addProperty("unit", unit);
        root.addProperty("amountPaid", amountPaid);
        root.addProperty("stockAfter", stockAfter);
        root.addProperty("uncoveredAfter", uncoveredAfter);
        root.addProperty("visibility", visibility);
        JsonObject pub = new JsonObject();
        pub.addProperty("quantityReceived", publicQuantityReceived);
        pub.addProperty("uncoveredAfter", publicUncoveredAfter);
        root.add("publicSummary", pub);
        return root;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", schema);
        tag.putString("eventId", eventId);
        tag.putString("kind", kind);
        tag.putString("causeId", causeId);
        tag.putString("orderId", orderId);
        tag.putInt("orderRevision", orderRevision);
        tag.putString("settlementId", settlementId);
        tag.putLong("businessDay", businessDay);
        tag.putString("actorId", actorId);
        tag.putString("makerId", makerId);
        tag.putString("courierId", courierId);
        tag.putString("payeeId", payeeId);
        tag.putString("receiverId", receiverId);
        tag.putInt("quantity", quantity);
        tag.putString("unit", unit);
        tag.putLong("amountPaid", amountPaid);
        tag.putInt("stockAfter", stockAfter);
        tag.putInt("uncoveredAfter", uncoveredAfter);
        tag.putString("visibility", visibility);
        CompoundTag pub = new CompoundTag();
        pub.putInt("quantityReceived", publicQuantityReceived);
        pub.putInt("uncoveredAfter", publicUncoveredAfter);
        tag.put("publicSummary", pub);
        return tag;
    }

    @Nullable
    public static DeliverySettledReceipt load(CompoundTag tag) {
        if (tag == null || !tag.contains("eventId", Tag.TAG_STRING)) {
            return null;
        }
        CompoundTag pub = tag.getCompound("publicSummary");
        int qty = tag.getInt("quantity");
        int unc = tag.getInt("uncoveredAfter");
        return new DeliverySettledReceipt(
                tag.contains("schema", Tag.TAG_INT) ? tag.getInt("schema") : CURRENT_SCHEMA,
                tag.getString("eventId"),
                tag.getString("kind"),
                tag.getString("causeId"),
                tag.getString("orderId"),
                tag.getInt("orderRevision"),
                tag.getString("settlementId"),
                tag.getLong("businessDay"),
                tag.getString("actorId"),
                tag.getString("makerId"),
                tag.getString("courierId"),
                tag.getString("payeeId"),
                tag.getString("receiverId"),
                qty,
                tag.getString("unit"),
                tag.getLong("amountPaid"),
                tag.getInt("stockAfter"),
                unc,
                tag.getString("visibility"),
                pub.contains("quantityReceived", Tag.TAG_INT) ? pub.getInt("quantityReceived") : qty,
                pub.contains("uncoveredAfter", Tag.TAG_INT) ? pub.getInt("uncoveredAfter") : unc
        );
    }

    private static String nonNull(String s) {
        return Objects.requireNonNullElse(s, "");
    }
}
