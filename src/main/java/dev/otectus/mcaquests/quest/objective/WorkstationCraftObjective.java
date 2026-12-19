package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.immersive.ImmersiveCraftingCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

import java.util.List;
import java.util.Optional;

/**
 * Finish work at an Immersive workstation: one credit for each piece the station reports as completed. Practice
 * runs, previews and work that is put down unfinished report nothing.
 */
public record WorkstationCraftObjective(String craft, int count, Optional<SourceHint> source) implements QuestObjective {

    public static final com.mojang.serialization.MapCodec<WorkstationCraftObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.flatXmap(WorkstationCraftObjective::known, WorkstationCraftObjective::known)
                    .fieldOf("craft").forGetter(WorkstationCraftObjective::craft),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(WorkstationCraftObjective::count),
            SourceHint.FIELD.forGetter(WorkstationCraftObjective::source)
    ).apply(instance, WorkstationCraftObjective::new));

    private static DataResult<String> known(String craft) {
        return ImmersiveCraftingCompat.CRAFTS.containsKey(craft) ? DataResult.success(craft)
                : DataResult.error(() -> "Unknown workstation craft: " + craft + "; one of " + ImmersiveCraftingCompat.CRAFTS.keySet());
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.WORKSTATION_CRAFT;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.workstation_craft." + craft, count);
    }

    /** Where such a station stands, when the pack said; see {@link SourceHint}. */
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
        source.ifPresent(hint -> hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return unsupported();
    }

    /** Paused, not failed, while the workstation's mod is missing. */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        return unsupported();
    }

    private Optional<Component> unsupported() {
        return ImmersiveCraftingCompat.reports(craft) ? Optional.empty()
                : Optional.of(Component.translatable("mcaquests.objective.unavailable.workstation"));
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
}
