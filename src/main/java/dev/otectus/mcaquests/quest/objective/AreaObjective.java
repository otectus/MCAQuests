package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A personal objective whose work counts inside an area around a {@link LocationAnchor} (1.8.1):
 * {@code build_near_location} and {@code defend_location}.
 *
 * <p>Projects have explained their build areas since 1.7.0; personal objectives had a marker and a
 * sentence, and nothing that said the marker was the centre of a 12-block circle, measured on the
 * ground, counting each position once. This is what lets the quest log state the rule the server
 * applies and the player outline the area it applies to. Internal: not part of the add-on API.
 */
public interface AreaObjective {

    LocationAnchor location();

    int radius();

    /** "Place 8 Stone Bricks", "Defeat 8 Zombies": the work, as the start of a rule line. */
    Component workLine();

    /** True for placement work, which has the unique-position and after-acceptance rules. */
    default boolean placesBlocks() {
        return false;
    }

    /** The bound area, when there is one. */
    default Optional<ObjectiveArea> area(ServerPlayer player, ActiveQuest active) {
        return location().area(player, active, radius());
    }

    /**
     * The rule the server applies, in words the quest log shows under the objective: how far, measured
     * how, from what; what counts once; in which world; and whether the centre is only an estimate.
     * Status lines replace the geometry while the destination is still being found or is unknown.
     */
    default List<Component> rules(ServerPlayer player, ActiveQuest active) {
        List<Component> lines = new ArrayList<>();
        LocationAnchor.Binding binding = location().binding(player, active);
        if (!binding.isBound()) {
            lines.add(Component.translatable(switch (binding.status()) {
                case PENDING -> "mcaquests.rule.destination.searching";
                case UNBOUND -> "mcaquests.rule.destination.unbound";
                case NOT_FOUND -> "mcaquests.rule.destination.not_found";
                default -> "mcaquests.rule.destination.unavailable";
            }, workLine(), active.villagerName()));
            return lines;
        }
        FrozenLocation bound = binding.location().get();
        ObjectiveArea area = ObjectiveArea.of(location().type(), bound, radius());
        String suffix = placesBlocks() ? "place" : "defend";
        if (area.metric() == ObjectiveArea.Metric.HORIZONTAL) {
            lines.add(Component.translatable("mcaquests.rule.area.horizontal." + suffix, workLine(), radius()));
        } else {
            lines.add(Component.translatable("mcaquests.rule.area.sphere." + suffix, workLine(), radius(),
                    location().describe()));
        }
        if (area.approximate()) {
            lines.add(Component.translatable("mcaquests.rule.area.approximate"));
        }
        if (!player.level().dimension().location().equals(area.dimension())) {
            lines.add(Component.translatable("mcaquests.rule.area.dimension", DisplayNames.name(area.dimension())));
        }
        return lines;
    }
}
