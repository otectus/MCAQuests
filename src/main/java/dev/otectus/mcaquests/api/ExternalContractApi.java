package dev.otectus.mcaquests.api;

import dev.otectus.mcaquests.quest.external.ExternalContracts;
import dev.otectus.mcaquests.state.ExternalContractLedger;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The external-contract contract (version {@value #CONTRACT_VERSION}, MCA: Quests 1.9.1): another mod (MCA: Kingdoms'
 * realm jobs) offers work as a real quest in the player's journal, MCA: Quests tracks it and takes the goods, and the owner
 * pays from its own funds.
 *
 * <ul>
 *   <li><b>Instance-bound objectives.</b> {@link #start} files one quest copy per {@code (consumer, binding)} with the
 *   owner's own title, item deliveries and reward lines, frozen at start (a datapack never reinterprets it), given by a
 *   loaded MCA villager near the player. Starting the same binding again is {@code DUPLICATE}.</li>
 *   <li><b>Physical delivery receipts.</b> Each hand-over (the Deliver button, MCA's Gift, the final turn-in) consumes the
 *   goods and writes one receipt in the same player file as the inventory change; {@link #deliveries} returns only receipts
 *   a save has been read back holding. The owner credits exactly those goods, then {@link #acknowledgeDelivery}.</li>
 *   <li><b>Completion.</b> Completing at the giver writes MCA: Quests' ordinary completion receipt (read through
 *   {@link McaQuestsApi#readCompletionReceipts}) with {@code institutionalBinding = "external:<consumer>|<binding>"}.</li>
 *   <li><b>Treasury-backed reward progress.</b> Reward lines grant nothing in MCA: Quests; the owner reports each line's
 *   state with {@link #rewardProgress} ({@code reserved}, {@code payable}, {@code paid}, {@code waiting}, {@code failed}).</li>
 *   <li><b>Consumer rename.</b> {@link #adoptConsumer} hands a legacy consumer's unacknowledged institutional and external
 *   completion receipts to its new name, once per player; both names stay valid for acknowledgement.</li>
 * </ul>
 *
 * <p>Map-shaped inputs (as {@link McaQuestsApi#publishExternalMapPoints}) so a mod can call this by reflection without
 * linking any MCA: Quests type: a delivery is {@code {item: "ns:id", count: int}}; a reward line is
 * {@code {label: <text JSON>, amount: long, unit: <text JSON>}} where text JSON is {@code {"text": ...}} or
 * {@code {"translate": ..., "with": [...]}}. Server thread only; every method is total.
 */
public final class ExternalContractApi {
    public static final int CONTRACT_VERSION = 1;

    private ExternalContractApi() {
    }

    public static int contractVersion() {
        return CONTRACT_VERSION;
    }

    /** {@code status}: {@code STARTED}, {@code DUPLICATE}, {@code ACTIVE}, {@code COMPLETED}, {@code ABANDONED}, {@code FAILED}, {@code CANCELLED}, {@code UNKNOWN}, {@code REFUSED}, {@code ERROR}. */
    public record Result(String status, Optional<UUID> instance, String detail) { }

    public record DeliveryReceipt(UUID receiptId, String binding, UUID instance, int objective, ResourceLocation item, int count, long gameTime) { }

    static Result result(ExternalContracts.Outcome outcome) {
        return new Result(outcome.status().name(), outcome.instance(), outcome.detail());
    }

    public static Result start(ServerPlayer player, String consumer, String binding, UUID giver, String titleJson,
                               List<?> deliveries, List<?> rewards) {
        try {
            if (player == null || consumer == null || binding == null || giver == null
                    || titleJson == null || deliveries == null || rewards == null) {
                return new Result("REFUSED", Optional.empty(), "missing argument");
            }
            List<ExternalContracts.Delivery> items = new ArrayList<>();
            for (Object raw : deliveries) {
                if (!(raw instanceof Map<?, ?> map)) return new Result("REFUSED", Optional.empty(), "delivery must be a map");
                ResourceLocation item = ResourceLocation.tryParse(String.valueOf(map.get("item")));
                if (item == null || !(map.get("count") instanceof Number count)) return new Result("REFUSED", Optional.empty(), "invalid delivery");
                items.add(new ExternalContracts.Delivery(item, count.intValue()));
            }
            List<ExternalContracts.RewardLine> lines = new ArrayList<>();
            for (Object raw : rewards) {
                if (!(raw instanceof Map<?, ?> map) || !(map.get("label") instanceof String label)) return new Result("REFUSED", Optional.empty(), "invalid reward line");
                long amount = map.get("amount") instanceof Number n ? n.longValue() : 0L;
                String unit = map.get("unit") instanceof String u ? u : "";
                lines.add(new ExternalContracts.RewardLine(label, amount, unit));
            }
            return result(ExternalContracts.start(player, new ExternalContracts.Spec(consumer, binding, giver, titleJson, items, lines)));
        } catch (RuntimeException failure) {
            return new Result("ERROR", Optional.empty(), failure.toString());
        }
    }

    public static Result status(ServerPlayer player, String consumer, String binding) {
        return result(ExternalContracts.status(player, consumer, binding));
    }

    public static Result cancel(ServerPlayer player, String consumer, String binding) {
        return result(ExternalContracts.cancel(player, consumer, binding));
    }

    public static List<DeliveryReceipt> deliveries(ServerPlayer player, String consumer, int limit) {
        List<DeliveryReceipt> out = new ArrayList<>();
        for (ExternalContractLedger.Delivery d : ExternalContracts.deliveries(player, consumer, limit))
            out.add(new DeliveryReceipt(d.receiptId(), d.binding(), d.instance(), d.objective(), d.item(), d.count(), d.gameTime()));
        return out;
    }

    public static boolean acknowledgeDelivery(ServerPlayer player, String consumer, UUID receiptId) {
        return ExternalContracts.acknowledge(player, consumer, receiptId);
    }

    public static boolean rewardProgress(ServerPlayer player, String consumer, String binding, int index, String state) {
        return ExternalContracts.rewardProgress(player, consumer, binding, index, state);
    }

    /** Hands {@code from}'s unacknowledged institutional and external completion receipts to {@code to}; returns how many. */
    public static int adoptConsumer(ServerPlayer player, ResourceLocation from, ResourceLocation to) {
        if (player == null || from == null || to == null) return 0;
        return QuestCapabilities.get(player).map(d -> d.adoptCompletionConsumer(from, to, player.serverLevel().getGameTime())).orElse(0);
    }
}
