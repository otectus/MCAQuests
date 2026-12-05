package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;


import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.target.ItemTarget;
import net.minecraft.network.chat.Component;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Possess a number of matching items (spec section 14). Possession-based like {@code item_delivery}
 * but never consumed — completion is computed live from the inventory.
 */
public record ObtainItemObjective(ItemTarget target, int count,
                                  Optional<SourceHint> source) implements QuestObjective {

    /**
     * The shape this objective had before {@code source} existed, kept so an add-on that builds
     * one in code still compiles. Adding a record component is a source break for every caller of
     * the canonical constructor, and no source hint means what it has always meant: no marker.
     */
    public ObtainItemObjective(ItemTarget target, int count) {
        this(target, count, Optional.empty());
    }

    public static final MapCodec<ObtainItemObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ItemTarget.MAP_CODEC.forGetter(ObtainItemObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(ObtainItemObjective::count),
            SourceHint.FIELD.forGetter(ObtainItemObjective::source)
    ).apply(instance, ObtainItemObjective::new));

    /**
     * Never offered while the target's tag is bound and empty, and paused — progress kept — if it empties
     * after acceptance (1.8.1, {@code TagAvailability}). An exact id is unaffected.
     */
    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unofferableReason(
            dev.otectus.mcaquests.quest.condition.QuestContext context) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, target.tag());
    }

    @Override
    public java.util.Optional<net.minecraft.network.chat.Component> unavailableReason(
            net.minecraft.server.level.ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
            net.minecraft.server.level.ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                dev.otectus.mcaquests.quest.template.RegistryKind.ITEM, target.tag());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.OBTAIN_ITEM;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.obtain_item", count, target.describe());
    }

    /**
     * Where the thing this asks for can actually be got, when the pack said.
     *
     * <p>Nothing is inferred. There is no index of where eight prismarine crystals are, and a guess
     * would send the player somewhere confidently wrong — which is worse than sending them nowhere,
     * because they would go. So an objective with no {@code source} draws no marker and the quest
     * text carries the whole instruction, exactly as it always did. See {@link SourceHint}.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }

    @Override
    public void validate(ResourceLocation questId, int index, java.util.List<String> errors) {
        source.ifPresent(hint ->
                hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(countInInventory(player), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return countInInventory(player) >= count;
    }

    private int countInInventory(ServerPlayer player) {
        int found = 0;
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (target.matches(stack)) {
                found += stack.getCount();
            }
        }
        if (target.item().isPresent() && target.tag().isEmpty()) {
            int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, target.item().get());
            return (int) Math.min(Integer.MAX_VALUE, (long) found + purse);
        }
        return found;
    }

    @Override
    public ItemStack icon() {
        return target.icon();
    }

}
