package dev.otectus.mcaquests.quest.external;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestDrift;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.guidance.GuidanceService;
import dev.otectus.mcaquests.quest.reward.ExternalReward;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.CompletionReceiptDurability;
import dev.otectus.mcaquests.state.ExternalContractLedger;
import dev.otectus.mcaquests.state.KnownPlaces;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * External contracts (1.9.1): a quest another mod offers for its own work, bound to that mod's id for the work, with
 * objectives and reward lines it states, and paid by it. Each contract is a real quest copy in the player's journal,
 * filed under the never-offered placeholder {@value #BASE} and carrying its own concrete definition frozen at start;
 * MCA: Quests tracks it, takes the delivered goods (consumed, never placed anywhere), writes a delivery receipt for
 * every hand-over in the same player file as the inventory change, and completes it at the giver like any quest. The
 * owner reads deliveries and completion receipts, pays from its own funds, and reports each reward line's state, which
 * the journal shows. See {@code api/ExternalContractApi}.
 */
public final class ExternalContracts {
    private ExternalContracts() {
    }

    public static final ResourceLocation BASE = ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "external/contract");
    public static final int MAX_OBJECTIVES = 6;
    public static final int MAX_REWARDS = 6;
    static final int MAX_SNAPSHOT_CHARS = 131_072;
    static final double GIVER_REACH = 32.0D;

    public enum Status { STARTED, DUPLICATE, ACTIVE, COMPLETED, ABANDONED, FAILED, CANCELLED, UNKNOWN, REFUSED, ERROR }

    public record Delivery(ResourceLocation item, int count) { }

    public record RewardLine(String labelJson, long amount, String unitJson) { }

    public record Spec(String consumer, String binding, UUID giver, String titleJson, List<Delivery> deliveries, List<RewardLine> rewards) {
        public Spec {
            deliveries = deliveries == null ? List.of() : List.copyOf(deliveries);
            rewards = rewards == null ? List.of() : List.copyOf(rewards);
        }
    }

    public record Outcome(Status status, Optional<UUID> instance, String detail) { }

    public record Snapshot(String json, String fingerprint) { }

    public static boolean isExternalDefinition(ResourceLocation id) {
        return id != null && id.getNamespace().equals(McaQuests.MOD_ID) && id.getPath().startsWith("external/");
    }

    public static boolean validId(@Nullable String value, int max) {
        return value != null && !value.isEmpty() && value.length() <= max && value.matches("[a-z0-9_.:/-]+");
    }

    /** External consumers also feed completion receipt cohorts, which require canonical {@code namespace:path} ids. */
    public static boolean validConsumer(@Nullable String consumer) {
        if (!validId(consumer, 48)) return false;
        ResourceLocation parsed = ResourceLocation.tryParse(consumer);
        return parsed != null && parsed.toString().equals(consumer);
    }

    /** Stable persisted JSON and SHA-256 fingerprint for a frozen external contract definition. */
    public static Optional<Snapshot> snapshot(QuestDefinition definition) {
        Optional<JsonElement> encoded = QuestDefinition.CODEC.encodeStart(JsonOps.INSTANCE, definition).result();
        if (encoded.isEmpty()) return Optional.empty();
        String json = encoded.get().toString();
        if (json.length() > MAX_SNAPSHOT_CHARS) return Optional.empty();
        return Optional.of(new Snapshot(json, sha256(json)));
    }

    /** Restores a frozen external definition only when its JSON still matches {@code fingerprint}. */
    public static Optional<QuestDefinition> decodeSnapshot(String json, String fingerprint) {
        if (json == null || fingerprint == null || json.length() > MAX_SNAPSHOT_CHARS
                || !sha256(json).equals(fingerprint)) {
            return Optional.empty();
        }
        try {
            return QuestDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result();
        } catch (RuntimeException malformed) {
            return Optional.empty();
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    static Optional<ActiveQuest> find(PlayerQuestData data, String consumer, String binding) {
        return data.active().stream().filter(a -> a.isExternal() && a.externalConsumer().equals(consumer) && a.externalBinding().equals(binding)).findFirst();
    }

    /** Starts the contract for this player at a loaded MCA villager within reach, once per binding. */
    public static Outcome start(ServerPlayer player, Spec spec) {
        if (player == null || spec == null || player.getServer() == null || !player.getServer().isSameThread())
            return new Outcome(Status.REFUSED, Optional.empty(), "server thread required");
        if (!validConsumer(spec.consumer()) || !validId(spec.binding(), 64) || spec.giver() == null)
            return new Outcome(Status.REFUSED, Optional.empty(), "invalid consumer or binding");
        if (spec.deliveries().isEmpty() || spec.deliveries().size() > MAX_OBJECTIVES || spec.rewards().size() > MAX_REWARDS)
            return new Outcome(Status.REFUSED, Optional.empty(), "between 1 and 6 deliveries and at most 6 rewards");
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) return new Outcome(Status.ERROR, Optional.empty(), "no quest data");
        Optional<ActiveQuest> existing = find(data, spec.consumer(), spec.binding());
        if (existing.isPresent()) return new Outcome(Status.DUPLICATE, existing.get().instanceIfPresent(), "already started");
        Optional<String> ended = data.externalContracts().outcome(spec.consumer(), spec.binding());
        if (ended.isPresent()) return new Outcome(Status.REFUSED, Optional.empty(), "already " + ended.get());
        ServerLevel level = player.serverLevel();
        Entity giver = level.getEntity(spec.giver());
        if (giver == null || !giver.isAlive() || !McaCompat.isMcaVillager(giver) || giver.distanceToSqr(player) > GIVER_REACH * GIVER_REACH)
            return new Outcome(Status.REFUSED, Optional.empty(), "the giver must be a loaded MCA villager near the player");
        if (data.active().stream().anyMatch(a -> a.isExternal() && a.villagerUuid().equals(spec.giver())))
            return new Outcome(Status.REFUSED, Optional.empty(), "this villager already holds one of the player's contracts");
        QuestDefinition base = QuestDefinitions.resolve(BASE).orElse(null);
        if (base == null) return new Outcome(Status.ERROR, Optional.empty(), "placeholder definition missing");
        QuestDefinition concrete = concrete(base, spec).orElse(null);
        if (concrete == null) return new Outcome(Status.REFUSED, Optional.empty(), "the contract's terms do not form a valid quest");
        long now = level.getGameTime();
        OptionalInt villageId = dev.otectus.mcaquests.quest.reputation.QuestReputation.resolve(giver)
                .map(community -> OptionalInt.of(community.villageId())).orElseGet(OptionalInt::empty);
        ActiveQuest active = ActiveQuest.create(BASE, giver.getUUID(), McaCompat.getVillagerDisplayName(giver),
                McaCompat.getProfessionId(giver).orElse(null), level.dimension().location(), now, OptionalLong.of(level.getDayTime()),
                villageId, concrete.objectives().size(), null, null);
        Optional<UUID> instance = active.bindExternal(spec.consumer(), spec.binding(), concrete);
        if (instance.isEmpty()) return new Outcome(Status.ERROR, Optional.empty(), "the contract could not be frozen");
        QuestDrift.capture(active, concrete);
        data.add(active);
        if (McaQuestsConfig.COMMON.autoTrackNewQuests.get()) {
            GuidanceService.noteAccepted(player, active);
        }
        if (McaQuestsConfig.COMMON.guidanceRememberWhereabouts.get()) {
            data.knownPlaces().observe(giver.getUUID(), active.villagerName().getString(),
                    level.dimension().location(), giver.blockPosition(), now, KnownPlaces.Source.ACCEPTED);
        }
        QuestManager.syncLog(player);
        player.sendSystemMessage(Component.translatableWithFallback("mcaquests.external.started", "New contract in your journal: %s",
                concrete.title(dev.otectus.mcaquests.quest.template.PlaceholderResolver.forPlayer(player))));
        return new Outcome(Status.STARTED, instance, "");
    }

    /** The placeholder with the contract's own title, deliveries and reward lines (parsed through the quest codec). */
    static Optional<QuestDefinition> concrete(QuestDefinition base, Spec spec) {
        Optional<JsonElement> encoded = QuestDefinition.CODEC.encodeStart(JsonOps.INSTANCE, base).result();
        if (encoded.isEmpty() || !encoded.get().isJsonObject()) return Optional.empty();
        try {
            JsonObject json = encoded.get().getAsJsonObject().deepCopy();
            json.add("title", JsonParser.parseString(spec.titleJson()));
            JsonArray objectives = new JsonArray();
            for (Delivery d : spec.deliveries()) {
                if (d.item() == null || !BuiltInRegistries.ITEM.containsKey(d.item())) return Optional.empty();
                Item item = BuiltInRegistries.ITEM.get(d.item());
                if (item == null || item == Items.AIR || d.count() <= 0 || d.count() > 4096) return Optional.empty();
                JsonObject o = new JsonObject();
                o.addProperty("type", "mcaquests:item_delivery");
                o.addProperty("item", d.item().toString());
                o.addProperty("count", d.count());
                o.addProperty("consume", true);
                objectives.add(o);
            }
            json.add("objectives", objectives);
            JsonArray rewards = new JsonArray();
            for (RewardLine r : spec.rewards()) {
                JsonObject o = new JsonObject();
                o.addProperty("type", "mcaquests:external_reward");
                o.add("label", JsonParser.parseString(r.labelJson()));
                o.addProperty("amount", r.amount());
                o.add("unit", JsonParser.parseString(r.unitJson() == null || r.unitJson().isEmpty() ? "{\"text\":\"\"}" : r.unitJson()));
                o.addProperty("state", "reserved");
                rewards.add(o);
            }
            json.add("rewards", rewards);
            return QuestDefinition.CODEC.parse(JsonOps.INSTANCE, json).result();
        } catch (RuntimeException malformed) {
            return Optional.empty();
        }
    }

    /** A hand-over took {@code count} of {@code item} for objective {@code index}: one receipt (inside the delivery commit). */
    public static void delivered(ServerPlayer player, ActiveQuest active, int index, Item item, int count) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (data == null || id == null) return;
        if (!data.externalContracts().canAppend()) {
            McaQuests.LOGGER.error("[MCA: Quests] External contract delivery receipts for {} are full; {} x{} for {} is recorded in the quest only",
                    player.getScoreboardName(), id, count, active.externalBinding());
            return;
        }
        data.externalContracts().append(active.externalConsumer(), active.externalBinding(), active.instance(), index, id, count,
                player.serverLevel().getGameTime());
    }

    /** The contract was completed (inside the completion, before receipts are written). */
    public static void completed(ServerPlayer player, PlayerQuestData data, ActiveQuest active) {
        data.externalContracts().outcome(active.externalConsumer(), active.externalBinding(), "completed");
    }

    /** Durable delivery receipts for the consumer (forces and verifies the player's save first). */
    public static List<ExternalContractLedger.Delivery> deliveries(ServerPlayer player, String consumer, int limit) {
        if (player == null || consumer == null || consumer.isEmpty()) return List.of();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) return List.of();
        CompletionReceiptDurability.flushExternalDeliveries(player, data);
        return data.externalContracts().read(consumer, Math.max(1, Math.min(64, limit)));
    }

    public static boolean acknowledge(ServerPlayer player, String consumer, UUID receiptId) {
        if (player == null || consumer == null || receiptId == null) return false;
        return QuestCapabilities.get(player).map(d -> d.externalContracts().acknowledge(consumer, receiptId)).orElse(false);
    }

    /** Where a contract stands for this player, with its delivered units per objective while active. */
    public static Outcome status(ServerPlayer player, String consumer, String binding) {
        if (player == null || consumer == null || binding == null) return new Outcome(Status.REFUSED, Optional.empty(), "invalid arguments");
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) return new Outcome(Status.ERROR, Optional.empty(), "no quest data");
        Optional<ActiveQuest> active = find(data, consumer, binding);
        if (active.isPresent()) return new Outcome(Status.ACTIVE, active.get().instanceIfPresent(), "");
        return data.externalContracts().outcome(consumer, binding).map(s -> new Outcome(switch (s) {
            case "completed" -> Status.COMPLETED;
            case "abandoned" -> Status.ABANDONED;
            case "failed" -> Status.FAILED;
            case "cancelled" -> Status.CANCELLED;
            default -> Status.UNKNOWN;
        }, Optional.<UUID>empty(), s)).orElse(new Outcome(Status.UNKNOWN, Optional.empty(), ""));
    }

    /** The owner withdraws an active contract (its goods delivered so far stay delivered). */
    public static Outcome cancel(ServerPlayer player, String consumer, String binding) {
        if (player == null || consumer == null || binding == null) return new Outcome(Status.REFUSED, Optional.empty(), "invalid arguments");
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) return new Outcome(Status.ERROR, Optional.empty(), "no quest data");
        Optional<ActiveQuest> active = find(data, consumer, binding);
        if (active.isEmpty()) return status(player, consumer, binding);
        data.externalContracts().outcome(consumer, binding, "cancelled");
        data.remove(active.get());
        QuestManager.syncLog(player);
        player.sendSystemMessage(Component.translatableWithFallback("mcaquests.external.cancelled", "A contract was withdrawn by the one who offered it."));
        return new Outcome(Status.CANCELLED, active.get().instanceIfPresent(), "");
    }

    /**
     * The owner reports one reward line's state ({@code reserved}, {@code payable}, {@code paid}, {@code waiting},
     * {@code failed}). While the contract is active the journal's line changes; after it, the player is told.
     */
    public static boolean rewardProgress(ServerPlayer player, String consumer, String binding, int index, String state) {
        if (player == null || consumer == null || binding == null || !ExternalReward.STATES.contains(state)) return false;
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) return false;
        Optional<ActiveQuest> active = find(data, consumer, binding);
        if (active.isPresent()) {
            QuestDefinition base = QuestDefinitions.resolve(BASE).orElse(null);
            if (base == null) return false;
            QuestDefinition current = active.get().resolve(base);
            List<QuestReward> rewards = new ArrayList<>(current.rewards());
            if (index < 0 || index >= rewards.size() || !(rewards.get(index) instanceof ExternalReward line)) return false;
            rewards.set(index, line.withState(state));
            Optional<QuestDefinition> next = withRewards(current, rewards);
            if (next.isEmpty() || !active.get().replaceExternalDefinition(next.get())) return false;
            QuestManager.syncLog(player);
            return true;
        }
        if (data.externalContracts().outcome(consumer, binding).isEmpty()) return false;
        player.sendSystemMessage(Component.translatableWithFallback("mcaquests.external.reward_state",
                "A contract's reward is now: %s", Component.translatableWithFallback("mcaquests.reward.external.state." + state, state)));
        return true;
    }

    static Optional<QuestDefinition> withRewards(QuestDefinition def, List<QuestReward> rewards) {
        Optional<JsonElement> encoded = QuestDefinition.CODEC.encodeStart(JsonOps.INSTANCE, def).result();
        if (encoded.isEmpty() || !encoded.get().isJsonObject()) return Optional.empty();
        JsonObject json = encoded.get().getAsJsonObject().deepCopy();
        JsonArray list = new JsonArray();
        for (QuestReward r : rewards) {
            if (!(r instanceof ExternalReward e)) return Optional.empty();
            ExternalReward.CODEC.codec().encodeStart(JsonOps.INSTANCE, e).result().ifPresent(el -> {
                JsonObject o = el.getAsJsonObject();
                o.addProperty("type", "mcaquests:external_reward");
                list.add(o);
            });
        }
        json.add("rewards", list);
        return QuestDefinition.CODEC.parse(JsonOps.INSTANCE, json).result();
    }
}
