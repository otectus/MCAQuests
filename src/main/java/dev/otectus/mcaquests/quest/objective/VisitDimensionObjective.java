package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Enter a specified dimension (spec section 14). Checked on a throttled player tick; sticky once visited. */
public record VisitDimensionObjective(ResourceLocation dimension) implements QuestObjective {

    public static final MapCodec<VisitDimensionObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("dimension").forGetter(VisitDimensionObjective::dimension)
    ).apply(instance, VisitDimensionObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.VISIT_DIMENSION;
    }

    @Override
    public java.util.Optional<Component> unofferableReason(
            dev.otectus.mcaquests.quest.condition.QuestContext context) {
        if (context.level().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) == null) {
            return java.util.Optional.of(Component.translatable("mcaquests.unofferable.unknown_place",
                    DisplayNames.name(dimension)));
        }
        return java.util.Optional.empty();
    }

    @Override
    public java.util.Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                           ObjectiveProgress progress, ServerLevel level) {
        if (level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) == null) {
            return java.util.Optional.of(Component.translatable("mcaquests.objective.unavailable.unknown_place",
                    DisplayNames.name(dimension)));
        }
        return java.util.Optional.empty();
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.visit_dimension", DisplayNames.name(dimension));
    }

    /**
     * The way in, from wherever the player is standing — not the dimension itself.
     *
     * <p>This is the case the plan's example was drawn from: a quest that says "go to the Nether"
     * pointed at nothing at all, and a player who did not already know to build a portal had no way
     * to act on it. So the marker is the nearest lit portal <em>in the dimension the player is in</em>,
     * and it stops the instant they step through, because the objective is satisfied and this returns
     * empty. Nothing is left behind pointing at the overworld.
     *
     * <p>Nothing is drawn when there is no portal in range. The mod will not mark open ground and
     * call it a route.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        ResourceKey<Level> destination = ResourceKey.create(Registries.DIMENSION, dimension);
        // One route answer, shared with a dimension-qualified source (1.9.0). When there is no leg to
        // point at this used to return nothing at all, so "go to the End" was silent where "kill an
        // enderman in the End" at least said to find a stronghold. It now says what is known: a search
        // running, no known way, or a dimension the mod cannot route to.
        dev.otectus.mcaquests.quest.guidance.Portals.Route route = dev.otectus.mcaquests.quest.guidance.Portals
                .route(level, player.blockPosition(), destination,
                        dev.otectus.mcaquests.state.QuestCapabilities.get(player)
                                .map(data -> data.knownPlaces()).orElse(null));
        java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> leg = route.target(level, ARRIVE_RADIUS);
        return leg.isPresent() ? leg : java.util.Optional.of(
                dev.otectus.mcaquests.quest.guidance.GuidanceTarget.instruction(level.dimension(), route.explanation()));
    }

    /** How close counts as standing at the portal. */
    private static final int ARRIVE_RADIUS = 8;

    @Override
    public int required() {
        return 1;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), 1);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= 1;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    public boolean matches(ServerPlayer player) {
        return player.level().dimension().location().equals(dimension);
    }
}
