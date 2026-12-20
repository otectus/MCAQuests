package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.quest.reward.QuestReward;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * A quest reward (base or graph node outcome) that failed or was deferred during turn-in, held for
 * operator inspection or retry (1.7.0, hardened in 2.0.3).
 */
public record HeldQuestReward(ResourceLocation questId,
                              Optional<UUID> instance,
                              int rewardIndex,
                              String rewardType,
                              String fingerprint,
                              OptionalInt frozen,
                              long gameTime,
                              String error,
                              Optional<QuestReward.RewardContext> context,
                              Optional<String> frozenItem,
                              RewardGrantLedger.Source source,
                              String nodeId,
                              RewardGrantLedger.Status status,
                              String malformedReason) {

    /** Soft per-player capacity; completions check capacity beforehand rather than evicting old debt. */
    public static final int MAX_PER_PLAYER = 64;

    public HeldQuestReward {
        instance = instance == null ? Optional.empty() : instance;
        rewardType = rewardType == null ? "" : rewardType;
        fingerprint = fingerprint == null ? "" : fingerprint;
        frozen = frozen == null ? OptionalInt.empty() : frozen;
        error = error == null ? "" : error;
        context = context == null ? Optional.empty() : context;
        frozenItem = frozenItem == null ? Optional.empty() : frozenItem;
        source = source == null ? RewardGrantLedger.Source.BASE : source;
        nodeId = nodeId == null ? "" : nodeId;
        status = status == null ? RewardGrantLedger.Status.UNPAID : status;
        malformedReason = malformedReason == null ? "" : malformedReason;
    }

    /** The 1.7.0 shape, with no giver context or frozen currency item. */
    public HeldQuestReward(ResourceLocation questId, Optional<UUID> instance, int rewardIndex,
                           String rewardType, String fingerprint, OptionalInt frozen, long gameTime,
                           String error) {
        this(questId, instance, rewardIndex, rewardType, fingerprint, frozen, gameTime, error,
                Optional.empty(), Optional.empty(), RewardGrantLedger.Source.BASE, "",
                RewardGrantLedger.Status.UNPAID, "");
    }

    /** The 1.7.1 shape, with giver context and no frozen currency item snapshot. */
    public HeldQuestReward(ResourceLocation questId, Optional<UUID> instance, int rewardIndex,
                           String rewardType, String fingerprint, OptionalInt frozen, long gameTime,
                           String error, Optional<QuestReward.RewardContext> context) {
        this(questId, instance, rewardIndex, rewardType, fingerprint, frozen, gameTime, error,
                context, Optional.empty(), RewardGrantLedger.Source.BASE, "",
                RewardGrantLedger.Status.UNPAID, "");
    }

    /** The 1.8.2 shape, with frozen currency item snapshot and default base/unpaid locator. */
    public HeldQuestReward(ResourceLocation questId, Optional<UUID> instance, int rewardIndex,
                           String rewardType, String fingerprint, OptionalInt frozen, long gameTime,
                           String error, Optional<QuestReward.RewardContext> context,
                           Optional<String> frozenItem) {
        this(questId, instance, rewardIndex, rewardType, fingerprint, frozen, gameTime, error,
                context, frozenItem, RewardGrantLedger.Source.BASE, "",
                RewardGrantLedger.Status.UNPAID, "");
    }

    /** True when this record has a well-formed locator and non-negative index suitable for lookup. */
    public boolean hasValidLocator() {
        return malformedReason.isEmpty()
                && rewardIndex >= 0
                && (source == RewardGrantLedger.Source.BASE || !nodeId.isBlank());
    }

    /** True when this record represents an uncertain external failure requiring operator review. */
    public boolean requiresReview() {
        return status == RewardGrantLedger.Status.REVIEW || status == RewardGrantLedger.Status.APPLYING;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("quest", questId.toString());
        instance.ifPresent(id -> tag.putUUID("instance", id));
        tag.putInt("index", rewardIndex);
        tag.putString("type", rewardType);
        tag.putString("fingerprint", fingerprint);
        frozen.ifPresent(value -> tag.putInt("frozen", value));
        tag.putLong("time", gameTime);
        tag.putString("error", error);
        context.ifPresent(giver -> {
            CompoundTag saved = new CompoundTag();
            saved.putUUID("giver", giver.giverUuid());
            saved.putString("giver_name", Component.Serializer.toJson(giver.giverName()));
            saved.putString("dimension", giver.dimension().toString());
            giver.villageId().ifPresent(village -> saved.putInt("village", village));
            tag.put("context", saved);
        });
        frozenItem.ifPresent(item -> tag.putString("frozen_item", item));
        if (source != RewardGrantLedger.Source.BASE) {
            tag.putString("source", source.serializedName());
        }
        if (!nodeId.isEmpty()) {
            tag.putString("node", nodeId);
        }
        if (status != RewardGrantLedger.Status.UNPAID) {
            tag.putString("status", status.serializedName());
        }
        if (!malformedReason.isEmpty()) {
            tag.putString("malformed", malformedReason);
        }
        return tag;
    }

    public static Optional<HeldQuestReward> load(CompoundTag tag) {
        ResourceLocation quest = ResourceLocation.tryParse(tag.getString("quest"));
        if (quest == null) {
            return Optional.empty();
        }
        Optional<UUID> instance = tag.hasUUID("instance") ? Optional.of(tag.getUUID("instance")) : Optional.empty();
        Optional<String> frozenItem = tag.contains("frozen_item", Tag.TAG_STRING)
                ? Optional.of(tag.getString("frozen_item")) : Optional.empty();

        StringBuilder malformed = new StringBuilder();
        if (tag.contains("malformed", Tag.TAG_STRING) && !tag.getString("malformed").isEmpty()) {
            malformed.append(tag.getString("malformed"));
        }
        int index;
        if (!tag.contains("index", Tag.TAG_INT)) {
            index = -1;
            appendReason(malformed, "missing_or_invalid_index");
        } else {
            index = tag.getInt("index");
            if (index < 0) {
                appendReason(malformed, "negative_index:" + index);
            }
        }
        RewardGrantLedger.Source source = RewardGrantLedger.Source.BASE;
        if (tag.contains("source", Tag.TAG_STRING)) {
            String rawSource = tag.getString("source");
            RewardGrantLedger.Source parsed = RewardGrantLedger.Source.byName(rawSource);
            if (parsed == null) {
                appendReason(malformed, "invalid_source:" + rawSource);
            } else {
                source = parsed;
            }
        }
        String nodeId = tag.contains("node", Tag.TAG_STRING) ? tag.getString("node") : "";
        if (source == RewardGrantLedger.Source.NODE && nodeId.isBlank()) {
            appendReason(malformed, "missing_node_id");
        }
        RewardGrantLedger.Status status = RewardGrantLedger.Status.UNPAID;
        if (tag.contains("status", Tag.TAG_STRING)) {
            RewardGrantLedger.Status parsed = RewardGrantLedger.Status.byName(tag.getString("status"));
            if (parsed != null) {
                status = parsed == RewardGrantLedger.Status.APPLYING ? RewardGrantLedger.Status.REVIEW : parsed;
            } else {
                appendReason(malformed, "invalid_status:" + tag.getString("status"));
            }
        }
        return Optional.of(new HeldQuestReward(quest, instance,
                index, tag.getString("type"), tag.getString("fingerprint"),
                tag.contains("frozen", Tag.TAG_INT) ? OptionalInt.of(tag.getInt("frozen")) : OptionalInt.empty(),
                tag.getLong("time"), tag.getString("error"),
                loadContext(tag.getCompound("context"), quest, instance), frozenItem,
                source, nodeId, status, malformed.toString()));
    }

    private static void appendReason(StringBuilder sb, String reason) {
        if (!sb.isEmpty()) {
            sb.append(';');
        }
        sb.append(reason);
    }

    /** A saved context, or empty when there is none or it cannot be read; the reward stays retryable either way. */
    private static Optional<QuestReward.RewardContext> loadContext(CompoundTag saved, ResourceLocation quest,
                                                                   Optional<UUID> instance) {
        ResourceLocation dimension = ResourceLocation.tryParse(saved.getString("dimension"));
        if (!saved.hasUUID("giver") || dimension == null) {
            return Optional.empty();
        }
        Component name;
        try {
            name = Component.Serializer.fromJson(saved.getString("giver_name"));
        } catch (RuntimeException malformedName) {
            name = null;
        }
        return Optional.of(new QuestReward.RewardContext(saved.getUUID("giver"),
                name == null ? Component.literal(saved.getString("giver_name")) : name, dimension,
                saved.contains("village", Tag.TAG_INT) ? OptionalInt.of(saved.getInt("village")) : OptionalInt.empty(),
                quest, instance));
    }
}
