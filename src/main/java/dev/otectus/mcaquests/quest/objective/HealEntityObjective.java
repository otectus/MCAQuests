package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Tend to a hurt villager by using a remedy item on them. Credited when the player right-clicks the
 * resolved villager (main hand) holding an item matching {@code item} while the villager's health is
 * below {@code below_health_fraction}. The item is consumed when {@code consume} is set. A tending, not
 * a measurement of health restored: see {@link #tend}.
 */
public record HealEntityObjective(VillagerTarget villager, ItemTarget item,
                                  double belowHealthFraction, int count, boolean consume) implements QuestObjective, VillagerTargeted {

    public static final MapCodec<HealEntityObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(VillagerTarget.CODEC, "villager", VillagerTarget.SELF).forGetter(HealEntityObjective::villager),
            ItemTarget.MAP_CODEC.forGetter(HealEntityObjective::item),
            StrictCodecs.strictOptional(Codec.doubleRange(0.0D, 1.0D), "below_health_fraction", 1.0D)
                    .forGetter(HealEntityObjective::belowHealthFraction),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(HealEntityObjective::count),
            StrictCodecs.strictOptional(Codec.BOOL, "consume", false).forGetter(HealEntityObjective::consume)
    ).apply(instance, HealEntityObjective::new));

    /**
     * Never offered while the item's tag is bound and empty, and paused — progress kept — if it empties
     * after acceptance (1.8.1, {@code TagAvailability}). An exact id is unaffected.
     */
    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unofferableReason(
            dev.otectus.mcaquests.quest.condition.QuestContext context) {
        // The villager gate first: a quest about nobody is never offered, whatever its item.
        return VillagerTargeted.super.unofferableReason(context)
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, item.tag()));
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unavailableReason(
            net.minecraft.server.level.ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
            net.minecraft.server.level.ServerLevel level) {
        // A lost villager first (VillagerTargeted), then an impossible tag.
        return VillagerTargeted.super.unavailableReason(player, active, progress, level)
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, item.tag()));
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.HEAL_ENTITY;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.heal_entity", villager.describe());
    }

    @Override
    public Component describe(ServerPlayer player, ActiveQuest active, ServerLevel level) {
        return Component.translatable("mcaquests.objective.heal_entity", villager.describeResolved(player, active, level));
    }

    @Override
    public Component describe(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                              ServerLevel level) {
        return Component.translatable("mcaquests.objective.heal_entity",
                ObjectiveSupport.describeLocked(villager, player, active, progress, level));
    }

    @Override
    public VillagerTarget targetSelector() {
        return villager;
    }

    @Override
    public Optional<LivingEntity> highlightTarget(ServerPlayer player, ActiveQuest active,
                                                  ObjectiveProgress progress, ServerLevel level) {
        return progress.count() >= count
                ? Optional.empty()
                : ObjectiveSupport.resolveLocked(villager, player, active, progress, level);
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    /** Credit a heal if the interacted {@code target} is the villager, hurt, and the held item matches. */
    public void onInteract(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                           LivingEntity target, ItemStack held, ServerLevel level) {
        tend(player, active, progress, target, held, InteractionHand.MAIN_HAND,
                McaCompat.getHealthFraction(target).orElse(1.0D), level, false);
    }

    /**
     * Credits one tending, or answers false (1.8.1).
     *
     * <p>{@code heal_entity} is a <b>tending</b> objective: it counts a remedy used on the bound villager
     * while they are hurt enough to need it. It does not heal anybody and does not measure health
     * restored — a healing spell or a potion thrown from afar is not tending and is not counted.
     *
     * <p>Everything is judged as the click found it: {@code held} is the stack that was in {@code hand},
     * and {@code healthAtClick} the villager's health then, before MCA's own handling of the same click
     * could change either. With {@code consume} the remedy is charged here, once, from that hand — only if
     * the same item is still there, so a remedy that MCA's own logic or anything else already took is
     * never charged a second time, and nothing is credited without the charge. {@code alreadyCharged}
     * says another quest has taken the remedy for this click; a consuming tending then does not count,
     * because one remedy pays for one tending. A creative player is not charged, as in vanilla.
     */
    public boolean tend(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, LivingEntity target,
                        ItemStack held, InteractionHand hand, double healthAtClick, ServerLevel level,
                        boolean alreadyCharged) {
        if (progress.count() >= count || !item.matches(held)) {
            return false;
        }
        if (!ObjectiveSupport.matchesLocked(villager, target, player, active, progress, level)) {
            return false;
        }
        if (!qualifiesForTending(healthAtClick, belowHealthFraction)) {
            return false;
        }
        if (consume) {
            if (alreadyCharged) {
                return false;
            }
            ItemStack inHand = player.getItemInHand(hand);
            if (inHand.isEmpty() || !item.matches(inHand)) {
                return false; // the remedy is no longer in hand to be charged: nothing to pay with
            }
            if (!player.getAbilities().instabuild) {
                inHand.shrink(1);
            }
        }
        progress.add(1);
        return true;
    }

    /**
     * Whether a villager at {@code fraction} of their health is hurt enough to be worth tending, given
     * the objective's {@code threshold}.
     *
     * <p>A villager at full health is never tended, whatever the threshold says. The default threshold
     * is {@code 1.0}, which read literally means "any health at or below full" — that is, every
     * villager, so a player could credit the objective by handing a remedy to somebody who was never
     * hurt. The default is meant to say "hurt at all", so full health is excluded outright and any
     * lower threshold keeps its plain meaning of "at or below this much health".
     *
     * <p>This is also why an unknown fraction does not credit: {@code McaCompat} answers {@code 1.0}
     * when it cannot read a villager's health, and full health is now the one value that never counts.
     */
    public static boolean qualifiesForTending(double fraction, double threshold) {
        return fraction < 1.0D && fraction <= threshold;
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        villager.validate("Quest '" + questId + "': objective[" + index + "] villager", errors);
    }
}
