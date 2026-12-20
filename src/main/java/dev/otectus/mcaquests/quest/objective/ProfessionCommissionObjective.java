package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.profession.ItemPropertyRequirement;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Artisan/professional commission objective supporting vanilla items plus extensible item quality,
 * condition, maker provenance, and companion-mod attributes evaluated via {@link ItemPropertyRequirement}.
 */
public record ProfessionCommissionObjective(
        ItemTarget target,
        int count,
        ItemPropertyRequirement propertyRequirement,
        String professionCategory,
        boolean consume,
        Optional<SourceHint> source) implements QuestObjective {

    public static final MapCodec<ProfessionCommissionObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ItemTarget.MAP_CODEC.forGetter(ProfessionCommissionObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1)
                    .forGetter(ProfessionCommissionObjective::count),
            StrictCodecs.strictOptional(ItemPropertyRequirement.CODEC, "requirements", ItemPropertyRequirement.NONE)
                    .forGetter(ProfessionCommissionObjective::propertyRequirement),
            StrictCodecs.strictOptional(Codec.STRING, "profession_category", "")
                    .forGetter(ProfessionCommissionObjective::professionCategory),
            StrictCodecs.strictOptional(Codec.BOOL, "consume", true).forGetter(ProfessionCommissionObjective::consume),
            SourceHint.FIELD.forGetter(ProfessionCommissionObjective::source)
    ).apply(instance, ProfessionCommissionObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.PROFESSION_COMMISSION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.profession_commission", count, target.describe());
    }

    @Override
    public ItemStack icon() {
        return target.icon();
    }

    @Override
    public int required() {
        return count;
    }

    /** Non-mutating item eligibility predicate shared with {@code ObjectiveSettlementPlan}. */
    public boolean matchesCandidate(@javax.annotation.Nullable ServerPlayer player, ItemStack stack) {
        if (stack == null || stack.isEmpty() || !target.matches(stack)) {
            return false;
        }
        boolean checkProps = McaQuestsConfig.COMMON.enableProfessionCommissions.get();
        if (!checkProps) {
            return true;
        }
        return propertyRequirement.matches(stack,
                player == null ? null : player.getUUID(),
                player == null ? "" : player.getGameProfile().getName());
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        if (player == null) {
            return 0;
        }
        int total = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (consume && !InventoryTransfer.isDefaultSourceSlot(i)) {
                continue;
            }
            ItemStack stack = inv.getItem(i);
            if (matchesCandidate(player, stack)) {
                total += stack.getCount();
                if (total >= count) {
                    return count;
                }
            }
        }
        return total;
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return current(player, progress) >= count;
    }

    @Override
    public void consumeOnTurnIn(ServerPlayer player, ObjectiveProgress progress) {
        if (!consume || player == null) {
            return;
        }
        int remaining = count;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            if (!InventoryTransfer.isDefaultSourceSlot(i)) {
                continue;
            }
            ItemStack stack = inv.getItem(i);
            if (matchesCandidate(player, stack)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
    }

    @Override
    public Optional<GuidanceTarget> guidance(ServerPlayer player, ActiveQuest active,
                                             ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        source.ifPresent(hint ->
                hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }
}
