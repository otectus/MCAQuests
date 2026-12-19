package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when the village's recognised storage has held at least so much of an item for a stretch (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_stock",
 *   "scope": "accepted_village",
 *   "item": "minecraft:bread",
 *   "minimum_count": 32,
 *   "hold_ticks": 1200,
 *   "reset_on_false": true
 * }
 * }</pre>
 *
 * <p><b>An observation, not a donation.</b> Nothing is taken and nothing proves new production: the count is
 * Townstead's own count of the village's recognised storage -- which already handles double chests and wrapped
 * containers -- and whoever stocked it, stocked it. Handing goods over is {@code item_delivery}'s job, on MCA:
 * Quests' own transaction path.
 *
 * <p><b>Zero is not evidence.</b> Townstead answers zero for an empty store, for storage that is not loaded and for
 * an error alike, and reports nothing about how much of the village it could see. So a reading at or over the
 * minimum advances the hold; a reading under it but above zero, taken while the village's centre is loaded, is a
 * real shortfall and resets the hold when {@code reset_on_false} says so; and a zero, or any reading from a village
 * that is not loaded, pauses the hold rather than manufacturing an empty larder.
 *
 * <p>Item and tag ids only. A potion, a dyed or enchanted stack, anything told apart by its components is counted
 * under its item id like any other stack of that item, because Townstead publishes no exact-product count.
 */
public record TownsteadStockObjective(String scope, Optional<ResourceLocation> item, Optional<ResourceLocation> tag,
                                      int minimumCount, int holdTicks, boolean resetOnFalse)
        implements PollingObjective, TownsteadObjective {

    public static final String SCOPE_ACCEPTED_VILLAGE = "accepted_village";
    private static final int TICKS_PER_SECOND = 20;
    /** {@code progress.extra()}: the last count read, for the card. */
    static final String K_LAST = "townstead_stock_last";

    private static final MapCodec<TownsteadStockObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(Codec.STRING, "scope", SCOPE_ACCEPTED_VILLAGE)
                            .forGetter(TownsteadStockObjective::scope),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "item").forGetter(TownsteadStockObjective::item),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "tag").forGetter(TownsteadStockObjective::tag),
                    ExtraCodecs.POSITIVE_INT.fieldOf("minimum_count").forGetter(TownsteadStockObjective::minimumCount),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "hold_ticks", 20)
                            .forGetter(TownsteadStockObjective::holdTicks),
                    StrictCodecs.strictOptional(Codec.BOOL, "reset_on_false", true)
                            .forGetter(TownsteadStockObjective::resetOnFalse)
            ).apply(instance, TownsteadStockObjective::new));

    public static final Codec<TownsteadStockObjective> CODEC =
            BASE.flatXmap(TownsteadStockObjective::validate, DataResult::success).codec();

    private static DataResult<TownsteadStockObjective> validate(TownsteadStockObjective o) {
        if (!SCOPE_ACCEPTED_VILLAGE.equals(o.scope)) {
            return DataResult.error(() -> "townstead_stock 'scope' must be '" + SCOPE_ACCEPTED_VILLAGE + "'; '" + o.scope
                    + "' is not a scope Townstead can count");
        }
        if (o.item.isPresent() == o.tag.isPresent()) {
            return DataResult.error(() -> "townstead_stock takes exactly one of 'item' or 'tag'");
        }
        return DataResult.success(o);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_STOCK;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_STOCK);
    }

    /** Recognised storage is Townstead's work system's. */
    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.WORK);
    }

    @Override
    public int required() {
        return 1 + (holdTicks - 1) / TICKS_PER_SECOND;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return isSatisfied(player, progress) ? required() : (int) (progress.elapsedTicks() / TICKS_PER_SECOND);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.elapsedTicks() >= holdTicks;
    }

    @Override
    public Optional<net.minecraft.network.chat.Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                                            ObjectiveProgress progress, ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        return TownsteadVillageRef.accepted(active).isPresent() ? Optional.empty()
                : Optional.of(Component.translatable("mcaquests.objective.townstead.village_unknown"));
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        if (isSatisfied(player, progress)) {
            return false; // latched
        }
        Optional<TownsteadVillageRef> village = TownsteadVillageRef.accepted(quest);
        ServerLevel level = village.map(v -> v.level(player.getServer())).orElse(null);
        if (level == null) {
            return false;
        }
        long previous = progress.lastHoldSample;
        progress.pauseHold();
        OptionalInt count = TownsteadBridge.Holder.get().stockCount(level, village.get().villageId(),
                item.orElseGet(() -> tag.orElseThrow()), tag.isPresent());
        if (count.isEmpty()) {
            return false;
        }
        progress.extra().putInt(K_LAST, count.getAsInt());
        if (count.getAsInt() >= minimumCount) {
            progress.lastHoldSample = previous;
            progress.addElapsed(TownsteadObjectives.elapsedSincePoll(progress, level.getGameTime(),
                McaQuestsConfig.COMMON.townsteadPollIntervalTicks.get()));
            return true;
        }
        // Below the minimum: a real shortfall only when something was counted and the village was there to count.
        if (count.getAsInt() > 0 && villageLoaded(level, village.get()) && resetOnFalse && progress.elapsedTicks() > 0L) {
            progress.resetElapsed();
            return true;
        }
        return false;
    }

    /** Whether the village's centre chunk is loaded, which is the least a shortfall reading needs to mean anything. */
    private static boolean villageLoaded(ServerLevel level, TownsteadVillageRef village) {
        Object handle = McaHandles.village(level, village.villageId());
        BlockPos centre = handle == null ? null : McaHandles.villageCenter(handle);
        return centre != null && level.hasChunkAt(centre);
    }

    /** A hold takes real time, so there is never anything free to withhold. */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false;
    }

    @Override
    public Component describe() {
        Component what = item.map(TownsteadNames::item).orElseGet(() -> TownsteadNames.itemTag(tag.orElseThrow()));
        return Component.translatable("mcaquests.objective.townstead_stock", minimumCount, what,
                1 + (holdTicks - 1) / TICKS_PER_SECOND);
    }
}
