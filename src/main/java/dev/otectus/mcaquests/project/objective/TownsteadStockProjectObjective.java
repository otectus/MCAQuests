package dev.otectus.mcaquests.project.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.mca.McaHandles;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.TownsteadNames;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * A project phase that finishes when the village's recognised storage has held enough of an item for a stretch
 * (1.8.2): the project twin of {@code townstead_stock}, on the same terms.
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_stock_project", "item": "minecraft:bread", "minimum_count": 24,
 *   "hold_ticks": 2400 }
 * }</pre>
 *
 * <p>Observed, never taken, never a donation: Townstead counts the village's recognised storage, whoever stocked
 * it. Progress is the observed time in seconds. A reading at or over the minimum advances it; a reading under it
 * but above zero, taken while the village's centre is loaded, resets it when {@code reset_on_false} says so; a
 * zero or a reading from a village that is not loaded leaves it where it was, because Townstead reports nothing
 * about how much of the village it could see.
 */
public record TownsteadStockProjectObjective(Optional<ResourceLocation> item, Optional<ResourceLocation> tag,
                                             int minimumCount, int holdTicks, boolean resetOnFalse)
        implements TownsteadProjectObjective {

    private static final int TICKS_PER_SECOND = 20;
    /** {@code progress.extra()}: game time of the last reading, and the last count. */
    static final String K_LAST_AT = "townstead_stock_at";
    static final String K_LAST = "townstead_stock_last";

    private static final MapCodec<TownsteadStockProjectObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "item").forGetter(TownsteadStockProjectObjective::item),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "tag").forGetter(TownsteadStockProjectObjective::tag),
                    ExtraCodecs.POSITIVE_INT.fieldOf("minimum_count").forGetter(TownsteadStockProjectObjective::minimumCount),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "hold_ticks", 20)
                            .forGetter(TownsteadStockProjectObjective::holdTicks),
                    StrictCodecs.strictOptional(Codec.BOOL, "reset_on_false", true)
                            .forGetter(TownsteadStockProjectObjective::resetOnFalse)
            ).apply(instance, TownsteadStockProjectObjective::new));

    public static final Codec<TownsteadStockProjectObjective> CODEC = BASE.flatXmap(o -> o.item().isPresent() != o.tag().isPresent()
            ? DataResult.success(o)
            : DataResult.error(() -> "townstead_stock_project takes exactly one of 'item' or 'tag'"), DataResult::success).codec();

    @Override
    public ProjectObjectiveType<?> type() {
        return ProjectObjectiveTypes.TOWNSTEAD_STOCK;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_STOCK);
    }

    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.WORK);
    }

    @Override
    public int required() {
        return Math.max(1, holdTicks / TICKS_PER_SECOND);
    }

    @Override
    public boolean poll(MinecraftServer server, ServerLevel level, ProjectDefinition definition, ProjectState state,
                        SharedObjectiveProgress progress) {
        if (isSatisfied(progress) || state.villageId().isEmpty()
                || !level.dimension().location().equals(state.anchorDimension())) {
            return false;
        }
        long now = level.getGameTime();
        long last = progress.extra().contains(K_LAST_AT) ? progress.extra().getLong(K_LAST_AT) : now;
        progress.extra().putLong(K_LAST_AT, now);
        // The same bound on credited time the quest holds use: never more than a few sweeps' worth at once.
        long elapsed = Math.max(0L, Math.min(now - last, 20L * 60L));
        OptionalInt count = TownsteadBridge.Holder.get().stockCount(level, state.villageId().getAsInt(),
                item.orElseGet(() -> tag.orElseThrow()), tag.isPresent());
        if (count.isEmpty()) {
            return false;
        }
        progress.extra().putInt(K_LAST, count.getAsInt());
        int seconds = progress.count();
        if (count.getAsInt() >= minimumCount) {
            int next = Math.min(required(), seconds + (int) (elapsed / TICKS_PER_SECOND));
            if (next == seconds) {
                return false;
            }
            progress.setCount(next);
            return true;
        }
        if (count.getAsInt() > 0 && resetOnFalse && seconds > 0 && centreLoaded(level, state.villageId().getAsInt())) {
            progress.setCount(0);
            return true;
        }
        return false;
    }

    private static boolean centreLoaded(ServerLevel level, int villageId) {
        Object village = McaHandles.village(level, villageId);
        BlockPos centre = village == null ? null : McaHandles.villageCenter(village);
        return centre != null && level.hasChunkAt(centre);
    }

    @Override
    public Component describe() {
        Component what = item.map(TownsteadNames::item).orElseGet(() -> TownsteadNames.itemTag(tag.orElseThrow()));
        return Component.translatable("mcaquests.project.objective.townstead_stock", minimumCount, what,
                Math.max(1, holdTicks / TICKS_PER_SECOND));
    }

    @Override
    public List<Component> explain(ProjectObjectiveContext context) {
        List<Component> lines = new ArrayList<>(blockerLines());
        lines.add(Component.translatable("mcaquests.project.help.stock.rule"));
        if (context.progress().extra().contains(K_LAST)) {
            lines.add(Component.translatable("mcaquests.project.help.stock.last",
                    context.progress().extra().getInt(K_LAST)));
        }
        if (context.state() != null && context.level() != null && context.state().villageId().isPresent()) {
            McaCompat.villageName(context.level(), context.state().villageId().getAsInt())
                    .ifPresent(name -> lines.add(Component.translatable("mcaquests.project.help.stock.where", name)));
        }
        return lines;
    }
}
