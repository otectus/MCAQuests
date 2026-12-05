package dev.otectus.mcaquests.api;

import com.mojang.serialization.Codec;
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
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraftforge.network.PacketDistributor;
import dev.otectus.mcaquests.network.ExternalMapPointsS2CPacket;
import dev.otectus.mcaquests.network.QuestNetwork;

/**
 * Public registration API for MCA: Quests add-ons (spec section 28).
 *
 * <p>Register your own objective / reward / condition types during your mod's setup
 * (e.g. {@code FMLCommonSetupEvent.enqueueWork}) using your own namespace for {@code id}; the JSON
 * {@code "type"} field then dispatches to your {@link Codec}. To react to quest progress, subscribe
 * to the events in {@code dev.otectus.mcaquests.api.event} on the Forge event bus.
 */
public final class McaQuestsApi {

    /**
     * The completion-receipt consumer MCA: Kingdoms polls as, and whose live lease institutional
     * completion requires. Kingdoms reads {@link #institutionalCompletionConsumer()} rather than spelling
     * the id itself, so the two mods cannot name different consumers again, as they briefly did across
     * Kingdoms' 0.1.1 rename.
     */
    public static final ResourceLocation INSTITUTIONAL_COMPLETION_CONSUMER =
            new ResourceLocation(dev.otectus.mcaquests.compat.KingdomIntegration.MOD_ID, "regional_civic_network");

    private McaQuestsApi() {
    }

    /**
     * Publishes a complete, already viewer-filtered atlas snapshot for one integration (1.7.0). Each
     * entry is a map with {@code key}, {@code dimension}, {@code label}, {@code kind} ({@code "site"} or
     * {@code "route"}), {@code x}/{@code y}/{@code z} and {@code approximate}/{@code lastKnown}; the
     * map-shaped input lets an integration call this by reflection without linking any MCA: Quests type.
     * Every field is validated before it is networked, at most {@link ExternalMapPointsS2CPacket#MAX_POINTS}
     * points are accepted, and the call must be made on the server thread. An empty list clears the
     * owner's points for that player.
     *
     * @throws IllegalArgumentException for a malformed owner, entry or oversize snapshot
     */
    public static void publishExternalMapPoints(ServerPlayer player, String owner, List<?> encoded) {
        if (player == null || owner == null || encoded == null) {
            throw new NullPointerException("external map snapshot");
        }
        if (player.getServer() == null || !player.getServer().isSameThread()) {
            throw new IllegalStateException("external map publication requires server thread");
        }
        if (!owner.matches("[a-z0-9_.-]{1,64}") || encoded.size() > ExternalMapPointsS2CPacket.MAX_POINTS) {
            throw new IllegalArgumentException("invalid external map snapshot");
        }
        List<ExternalMapPoint> points = new ArrayList<>(encoded.size());
        for (Object raw : encoded) {
            if (!(raw instanceof Map<?, ?> value)) {
                throw new IllegalArgumentException("map point must be a map");
            }
            String key = string(value, "key", 160);
            String dimension = string(value, "dimension", 128);
            String label = string(value, "label", 128);
            String kind = string(value, "kind", 32);
            ExternalMapPoint.Kind pointKind = switch (kind) {
                case "site" -> ExternalMapPoint.Kind.SITE;
                case "route" -> ExternalMapPoint.Kind.ROUTE;
                default -> throw new IllegalArgumentException("invalid kind");
            };
            BlockPos position = new BlockPos(number(value, "x"), number(value, "y"), number(value, "z"));
            points.add(new ExternalMapPoint(key, ExternalMapPoint.dimension(dimension), position, label,
                    pointKind, bool(value, "approximate"), bool(value, "lastKnown")));
        }
        QuestNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new ExternalMapPointsS2CPacket(owner, points));
    }

    private static String string(Map<?, ?> map, String key, int max) {
        Object value = map.get(key);
        if (!(value instanceof String text) || text.length() > max) {
            throw new IllegalArgumentException("invalid " + key);
        }
        return text;
    }

    private static int number(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("invalid " + key);
        }
        double raw = number.doubleValue();
        if (!Double.isFinite(raw) || raw < Integer.MIN_VALUE || raw > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("invalid " + key);
        }
        return number.intValue();
    }

    private static boolean bool(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Boolean flag)) {
            throw new IllegalArgumentException("invalid " + key);
        }
        return flag;
    }

    public static <T extends QuestObjective> QuestObjectiveType<T> registerObjective(ResourceLocation id, Codec<T> codec) {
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

    public static <T extends QuestReward> QuestRewardType<T> registerReward(ResourceLocation id, Codec<T> codec) {
        return RewardTypes.register(id, codec);
    }

    public static <T extends QuestCondition> QuestConditionType<T> registerCondition(ResourceLocation id, Codec<T> codec) {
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

    /**
     * The institutional consumer for the Kingdoms installed here: {@link #INSTITUTIONAL_COMPLETION_CONSUMER},
     * or {@code ultima_kingdoms:regional_civic_network} while the pre-rename Ultima Kingdoms jar is the one
     * installed, because that jar polls under its own namespace. Accepted for one release.
     */
    public static ResourceLocation institutionalCompletionConsumer() {
        return new ResourceLocation(dev.otectus.mcaquests.compat.KingdomIntegration.namespace(),
                INSTITUTIONAL_COMPLETION_CONSUMER.getPath());
    }

    /**
     * Renews the one receipt lease required by institutional completion without invoking a player save.
     * Kingdoms calls this synchronously from its validation boundary so the native completion preflight
     * can prove the intended consumer is in the frozen receipt cohort. A pending save, full/corrupt
     * outbox, unavailable capability, or consumer-capacity failure returns false.
     */
    public static boolean renewInstitutionalCompletionConsumer(ServerPlayer player) {
        if (player == null) throw new NullPointerException("player");
        requireServerThread(player);
        return QuestCapabilities.get(player).map(data -> {
            long now = player.serverLevel().getGameTime();
            try {
                ResourceLocation consumer = institutionalCompletionConsumer();
                data.readCompletionReceipts(consumer, 8, now);
                return "ready".equals(data.completionReceiptStatus())
                        && data.hasActiveCompletionReceiptConsumer(consumer, now);
            } catch (RuntimeException failure) {
                return false;
            }
        }).orElse(false);
    }

    private static void requireServerThread(ServerPlayer player) {
        if (player.getServer() == null || !player.getServer().isSameThread()) {
            throw new IllegalStateException("completion receipt API requires server thread");
        }
    }

    /**
     * Opens MCA: Quests' native offer UI for a trusted server-side commission service, drawing only from
     * {@code allowedQuestIds}. The set may contain at most 32 existing template ids. This does not accept a
     * quest or bypass its giver, conditions, chain, cooldown, capacity, target, or acceptance revalidation.
     * Returns false when the caller is off-thread or the player cannot currently interact with the giver.
     */
    public static boolean openCommissionMenu(ServerPlayer player, Entity giver,
                                             Set<ResourceLocation> allowedQuestIds) {
        if (player == null || giver == null || allowedQuestIds == null) {
            throw new NullPointerException("commission menu argument");
        }
        if (allowedQuestIds.isEmpty() || allowedQuestIds.size() > 32) {
            throw new IllegalArgumentException("allowedQuestIds must contain between 1 and 32 ids");
        }
        Set<ResourceLocation> scope = Set.copyOf(allowedQuestIds);
        return dev.otectus.mcaquests.quest.QuestManager.openCommissionMenu(player, giver, scope);
    }

    /**
     * Opens the native UI for paid institutional work owned by one opaque Kingdoms contract UUID.
     * Institutional definitions are excluded from ordinary menus and fail closed if Kingdoms' validation
     * or durable acceptance callback is absent. The binding is persisted through completion receipts.
     */
    public static boolean openInstitutionalCommissionMenu(ServerPlayer player, Entity giver,
                                                          Set<ResourceLocation> allowedQuestIds,
                                                          String binding) {
        if (player == null || giver == null || allowedQuestIds == null || binding == null) {
            throw new NullPointerException("institutional commission menu argument");
        }
        if (allowedQuestIds.isEmpty() || allowedQuestIds.size() > 32) {
            throw new IllegalArgumentException("allowedQuestIds must contain between 1 and 32 ids");
        }
        if (!dev.otectus.mcaquests.quest.InstitutionalCommissionBridge.validBinding(binding)) {
            throw new IllegalArgumentException("binding must be one canonical UUID");
        }
        return dev.otectus.mcaquests.quest.QuestManager.openInstitutionalCommissionMenu(
                player, giver, Set.copyOf(allowedQuestIds), binding);
    }
}
