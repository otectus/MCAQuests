package dev.otectus.mcaquests.project.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.project.ProjectDefinition;
import dev.otectus.mcaquests.project.state.ProjectState;
import dev.otectus.mcaquests.project.state.SharedObjectiveProgress;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A project phase that finishes when the village's own workers have done enough of a kind of work (1.8.2).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_work_project", "profession": "minecraft:farmer", "count": 40,
 *   "unit": "work_events" }
 * }</pre>
 *
 * <p>The project twin of {@code townstead_work_completed}: counted from Townstead's work report, one unit per
 * report, for work done by residents of the project's village -- its world and its id together -- while the
 * phase is open. A project is one shared record, so each piece of work counts once however many players are
 * watching; the players who sponsored it are not credited as contributors, because the residents did the work.
 */
public record TownsteadWorkProjectObjective(Optional<String> profession, Optional<String> verb,
                                            Optional<ResourceLocation> object, int count, String unit,
                                            List<String> systems) implements TownsteadEventProjectObjective {

    private static final MapCodec<TownsteadWorkProjectObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(Codec.STRING, "profession")
                            .forGetter(TownsteadWorkProjectObjective::profession),
                    StrictCodecs.strictOptional(Codec.STRING, "verb").forGetter(TownsteadWorkProjectObjective::verb),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "object")
                            .forGetter(TownsteadWorkProjectObjective::object),
                    ExtraCodecs.POSITIVE_INT.fieldOf("count").forGetter(TownsteadWorkProjectObjective::count),
                    StrictCodecs.strictOptional(Codec.STRING, "unit", "work_events")
                            .forGetter(TownsteadWorkProjectObjective::unit),
                    StrictCodecs.strictOptional(Codec.STRING.listOf(), "systems", List.of())
                            .forGetter(TownsteadWorkProjectObjective::systems)
            ).apply(instance, TownsteadWorkProjectObjective::new));

    public static final Codec<TownsteadWorkProjectObjective> CODEC = BASE.flatXmap(o -> "work_events".equals(o.unit())
            ? DataResult.success(o)
            : DataResult.error(() -> "townstead_work_project 'unit' must be 'work_events': Townstead's work report "
                    + "carries no verified item quantity"), DataResult::success).codec();

    public TownsteadWorkProjectObjective {
        systems = List.copyOf(systems);
    }

    @Override
    public ProjectObjectiveType<?> type() {
        return ProjectObjectiveTypes.TOWNSTEAD_WORK;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.OBSERVE_WORK);
    }

    @Override
    public Set<String> requiredSystems() {
        Set<String> out = new LinkedHashSet<>();
        out.add(TownsteadFeatureAvailability.WORK);
        out.addAll(systems);
        return Set.copyOf(out);
    }

    @Override
    public int required() {
        return count;
    }

    /** Credited by events; there is nothing to look at. */
    @Override
    public boolean poll(MinecraftServer server, ServerLevel level, ProjectDefinition definition, ProjectState state,
                        SharedObjectiveProgress progress) {
        return false;
    }

    @Override
    public boolean onTownsteadEvent(MinecraftServer server, ProjectDefinition definition, ProjectState state,
                                    SharedObjectiveProgress progress, TownsteadEventFact fact) {
        if (!(fact instanceof TownsteadEventFact.Work work) || state.villageId().isEmpty()
                || work.homeVillage().isEmpty() || work.homeVillage().getAsInt() != state.villageId().getAsInt()
                || !state.anchorDimension().equals(work.dimension()) || isSatisfied(progress)) {
            return false;
        }
        if (profession.isPresent() && !TownsteadCareers.same(profession.get(), work.careerId())) {
            return false;
        }
        if (verb.isPresent() && !dev.otectus.mcaquests.quest.objective.TownsteadWorkCompletedObjective
                .sameId(verb.get(), work.verb())) {
            return false;
        }
        if (object.isPresent() && !work.object().map(object.get()::equals).orElse(false)) {
            return false;
        }
        progress.add(1);
        return true;
    }

    @Override
    public Component describe() {
        Component kind = profession.<Component>map(TownsteadCareers::name)
                .orElseGet(() -> Component.translatable("mcaquests.objective.townstead_work.any_trade"));
        return Component.translatable("mcaquests.project.objective.townstead_work", count, kind);
    }

    @Override
    public List<Component> explain(ProjectObjectiveContext context) {
        List<Component> lines = new ArrayList<>(blockerLines());
        Component village = context.state() != null && context.level() != null && context.state().villageId().isPresent()
                ? McaCompat.villageName(context.level(), context.state().villageId().getAsInt())
                        .<Component>map(Component::literal)
                        .orElseGet(() -> Component.translatable("mcaquests.project.help.this_village"))
                : Component.translatable("mcaquests.project.help.this_village");
        lines.add(Component.translatable("mcaquests.project.help.work.rule", village));
        lines.add(Component.translatable("mcaquests.project.help.work.unit"));
        return lines;
    }
}
