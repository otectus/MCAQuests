package dev.otectus.mcaquests.api;

import com.mojang.serialization.MapCodec;
import dev.otectus.mcaquests.event.QuestEventHandlers;
import dev.otectus.mcaquests.quest.condition.ConditionTypes;
import dev.otectus.mcaquests.quest.condition.QuestCondition;
import dev.otectus.mcaquests.quest.condition.QuestConditionType;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjectiveType;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.QuestRewardType;
import dev.otectus.mcaquests.quest.reward.RewardTypes;
import dev.otectus.mcaquests.state.CompletionReceiptDurability;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.UUID;

/**
 * Public registration API for MCA: Quests add-ons (spec section 28).
 *
 * <p>Register your own objective / reward / condition types during your mod's setup
 * (e.g. {@code FMLCommonSetupEvent.enqueueWork}) using your own namespace for {@code id}; the JSON
 * {@code "type"} field then dispatches to your {@link MapCodec}. To react to quest progress, subscribe
 * to the events in {@code dev.otectus.mcaquests.api.event} on the Forge event bus.
 */
public final class McaQuestsApi {

    private McaQuestsApi() {
    }

    public static <T extends QuestObjective> QuestObjectiveType<T> registerObjective(ResourceLocation id, MapCodec<T> codec) {
        return ObjectiveTypes.register(id, codec);
    }

    /**
     * Registers how an objective type is explained to the player (1.9.0): the verb, what its counter
     * counts, how the task is done and what counts, and any live detail. Without one, an add-on
     * objective is shown through the legacy adapter: its description, the place its {@code guidance}
     * method returns, and a plain statement that its description is all the mod can say about what
     * counts. A provider is read-only and is caught at the boundary if it throws.
     */
    public static <T extends QuestObjective> void registerObjectiveGuide(QuestObjectiveType<T> type,
            dev.otectus.mcaquests.api.guide.ObjectiveGuideProvider<? super T> provider) {
        dev.otectus.mcaquests.quest.guidance.ObjectiveGuides.register(type, provider);
    }

    /**
     * Words a villager's answer to a player's question about a quest in that villager's own voice
     * (1.9.0). The facts are the guide's; a resolver chooses the words. See {@link QuestHintResolver}.
     */
    public static void registerHintResolver(String id, QuestHintResolver resolver) {
        QuestDialogueHooks.addHintResolver(id, resolver);
    }

    public static <T extends QuestReward> QuestRewardType<T> registerReward(ResourceLocation id, MapCodec<T> codec) {
        return RewardTypes.register(id, codec);
    }

    public static <T extends QuestCondition> QuestConditionType<T> registerCondition(ResourceLocation id, MapCodec<T> codec) {
        return ConditionTypes.register(id, codec);
    }

    /**
     * Signals that {@code player} genuinely held a conversation with {@code villager}, advancing every
     * matching {@code talk_to_profession} objective (quest and project) by one.
     *
     * <p>For MCA: Conversations, which knows about real dialogue that MCA: Quests' own empty-hand
     * interaction hook cannot see. Safe to call for a conversation the interaction hook also observed:
     * credit is deduped by villager UUID, so the same villager never counts twice for one objective.
     * Server-side only.
     */
    public static void notifyVillagerConversation(ServerPlayer player, Entity villager) {
        QuestEventHandlers.creditConversation(player, villager);
    }

    /**
     * Returns up to {@code limit} oldest durable completion receipts this loaded player has not yet
     * delivered to {@code consumerId}. Reads never scan offline player files. A consumer must durably
     * accept a receipt under {@link QuestCompletionReceipt#receiptId()} before acknowledging it here.
     *
     * <p>The call opportunistically retries the provider's player-file durability fence for a completion
     * whose first save failed. This call also subscribes the consumer for future completions; receipts
     * freeze the consumers active at completion, so a later installation cannot claim older quest work.
     * Polling renews a short lease. If every consumer stops polling, normal quest completion stops
     * producing receipts and cannot be blocked by an unused outbox. Limits are 1..64. Call on the
     * logical server thread.
     */
    public static List<QuestCompletionReceipt> readCompletionReceipts(ServerPlayer player,
                                                                      ResourceLocation consumerId,
                                                                      int limit) {
        if (player == null || consumerId == null) throw new NullPointerException("player and consumerId");
        requireServerThread(player);
        if (limit < 1 || limit > 64) throw new IllegalArgumentException("limit must be between 1 and 64");
        return QuestCapabilities.get(player).map(data -> {
            CompletionReceiptDurability.flushPending(player, data);
            return data.readCompletionReceipts(consumerId, limit, player.serverLevel().getGameTime());
        }).orElseGet(List::of);
    }

    /**
     * Durably acknowledges one receipt after {@code consumerId} has durably accepted it. The exact
     * provider epoch and receipt id prevent an acknowledgement from crossing a restored/replaced source.
     * Returns false for an unknown receipt, an epoch mismatch, an unavailable capability, or when the
     * acknowledgement could not be confirmed in the on-disk player NBT. Retrying is safe.
     * Fully acknowledged receipts may be retired early under capacity pressure; a bounded 512-entry
     * tombstone window keeps those acknowledgement retries idempotent until their original retention
     * deadline (oldest tombstones are reclaimed first if that separate bound is reached).
     */
    public static boolean acknowledgeCompletionReceipt(ServerPlayer player, ResourceLocation consumerId,
                                                        UUID providerEpoch, UUID receiptId) {
        if (player == null || consumerId == null || providerEpoch == null || receiptId == null) {
            throw new NullPointerException("completion receipt acknowledgement argument");
        }
        requireServerThread(player);
        return QuestCapabilities.get(player).map(data -> {
            boolean alreadyAcknowledged = data.completionReceiptWasAcknowledged(consumerId, receiptId);
            if (!data.acknowledgeCompletionReceipt(consumerId, providerEpoch, receiptId)) return false;
            if (alreadyAcknowledged) return true;
            CompletionReceiptDurability.ResourceLocationAck key =
                    new CompletionReceiptDurability.ResourceLocationAck(consumerId, providerEpoch, receiptId);
            if (CompletionReceiptDurability.flushAcknowledgement(player, key)) return true;
            data.rollbackCompletionReceiptAcknowledgement(consumerId, receiptId, false);
            return false;
        }).orElse(false);
    }

    /**
     * Human-readable provider health for diagnostics: {@code ready}, {@code pending_save}, {@code full},
     * {@code corrupt}, {@code future_schema:N}, or {@code unavailable}. This call also retries a pending
     * save fence and never scans offline data.
     */
    public static String completionReceiptStatus(ServerPlayer player) {
        if (player == null) throw new NullPointerException("player");
        requireServerThread(player);
        return QuestCapabilities.get(player).map(data -> {
            CompletionReceiptDurability.flushPending(player, data);
            return data.completionReceiptStatus();
        }).orElse("unavailable");
    }

    private static void requireServerThread(ServerPlayer player) {
        if (player.getServer() == null || !player.getServer().isSameThread()) {
            throw new IllegalStateException("completion receipt API requires server thread");
        }
    }
}
