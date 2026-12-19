package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.guidance.GuidanceMeta;
import dev.otectus.mcaquests.quest.objective.BountifulBountiesObjective;
import dev.otectus.mcaquests.quest.objective.WorkstationCraftObjective;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObtainItemObjective;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.UseItemObjective;
import dev.otectus.mcaquests.quest.target.SourceHint;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Checks every quest's guidance at load (1.9.0): the authored {@code guidance} block, and the
 * {@code source} hints objectives already carry.
 *
 * <p>Nothing here can refuse a quest. Guidance never changes what counts, so a mistake in it only
 * ever costs guidance: a block that would bind a hint to the wrong objective, or to none, is dropped
 * and the quest loads with the mod's own guidance, and the reason is reported as a warning, which
 * {@code /mcaquests validate} lists. A quest with no guidance block at all is not a defect; the shipped
 * content is held to a stricter standard by its own tests.
 */
public final class GuidanceValidator {

    /** Vanilla structures that exist in one dimension only, for spotting a source that does not say which. */
    private static final Map<ResourceLocation, ResourceLocation> STRUCTURE_DIMENSIONS = Map.of(
            ResourceLocation.withDefaultNamespace("fortress"), ResourceLocation.withDefaultNamespace("the_nether"),
            ResourceLocation.withDefaultNamespace("bastion_remnant"), ResourceLocation.withDefaultNamespace("the_nether"),
            ResourceLocation.withDefaultNamespace("nether_fossil"), ResourceLocation.withDefaultNamespace("the_nether"),
            ResourceLocation.withDefaultNamespace("ruined_portal_nether"), ResourceLocation.withDefaultNamespace("the_nether"),
            ResourceLocation.withDefaultNamespace("end_city"), ResourceLocation.withDefaultNamespace("the_end"));

    private GuidanceValidator() {
    }

    /** Validates every loaded quest's guidance, dropping blocks that cannot be applied safely. */
    public static void validate(Map<ResourceLocation, QuestDefinition> loaded, List<String> warnings) {
        for (Map.Entry<ResourceLocation, QuestDefinition> entry : List.copyOf(loaded.entrySet())) {
            QuestDefinition def = entry.getValue();
            String prefix = "Quest '" + def.id() + "':";
            int objectiveCount = objectiveCount(def);
            if (def.guidance().isPresent()) {
                List<String> errors = new ArrayList<>();
                def.guidance().get().validate(prefix, objectiveCount, errors, warnings);
                if (!errors.isEmpty()) {
                    errors.forEach(error -> warnings.add(error + " The guidance block is ignored; the quest "
                            + "loads with the built-in guidance."));
                    loaded.put(entry.getKey(), def.withGuidance(Optional.empty()));
                }
            }
            List<QuestObjective> objectives = def.objectives();
            QuestDefinition current = loaded.get(entry.getKey());
            for (int i = 0; i < objectives.size(); i++) {
                int index = i;
                // A guidance block that names the dimension for this objective already gives guidance
                // the context the objective's own source lacks; changing the source itself would move
                // the drift fingerprint and pause every accepted copy.
                boolean covered = current.guidanceMeta().forObjective(i).map(guided -> guided.sources().stream()
                        .anyMatch(source -> source.source().dimension().isPresent())).orElse(false);
                if (!covered) {
                    sourceOf(objectives.get(i)).ifPresent(source ->
                            checkDimension(prefix + " objective[" + index + "] source", source, warnings));
                }
            }
            def.guidanceMeta().objectives().forEach(guided -> guided.sources().forEach(source ->
                    checkDimension(prefix + " guidance objective " + guided.objective() + " source '"
                            + source.key() + "'", source.source(), warnings)));
        }
    }

    /** Validates one project phase's guidance block against its objectives. */
    public static List<String> validatePhase(String prefix, GuidanceMeta meta, int objectiveCount,
                                             List<String> warnings) {
        List<String> errors = new ArrayList<>();
        meta.validate(prefix, objectiveCount, errors, warnings);
        // A phase's places are its own: the work area, the sponsor, the residents to talk to. Suggested
        // sources are a quest's way of pointing at somewhere else, and a phase never reads them.
        meta.objectives().stream().filter(entry -> !entry.sources().isEmpty()).forEach(entry -> warnings.add(prefix
                + " guidance objective " + entry.objective() + " lists \"sources\", which a project phase does not"
                + " use: its places are its own work area, sponsor and residents. They are ignored."));
        return errors;
    }

    /**
     * How many objectives a definition has as written: a template's own array when it is a template,
     * whose concrete objectives only exist once its variables are chosen.
     */
    static int objectiveCount(QuestDefinition def) {
        if (def.template().isPresent() && def.template().get().objectives() != null
                && def.template().get().objectives().isJsonArray()) {
            return def.template().get().objectives().getAsJsonArray().size();
        }
        return def.objectives().size();
    }

    /**
     * A source naming a structure that exists in one other dimension, without saying which. The
     * Nether Relay's fortress was such a source: the marker searched the Overworld for a Nether
     * fortress and found nothing, and the player was never told it was in the Nether.
     */
    static void checkDimension(String where, SourceHint source, List<String> warnings) {
        if (source.dimension().isPresent() || source.structure().isEmpty()) {
            return;
        }
        ResourceLocation home = STRUCTURE_DIMENSIONS.get(source.structure().get());
        if (home != null) {
            warnings.add(where + " names " + source.structure().get() + ", which is only found in " + home
                    + ", without a \"dimension\"; add \"dimension\": \"" + home + "\" so guidance routes the "
                    + "player there instead of searching their own world.");
        }
    }

    /** The authored {@code source} of an objective that has one. */
    public static Optional<SourceHint> sourceOf(QuestObjective objective) {
        if (objective instanceof ItemDeliveryObjective o) return o.source();
        if (objective instanceof ObtainItemObjective o) return o.source();
        if (objective instanceof CraftItemObjective o) return o.source();
        if (objective instanceof FishItemObjective o) return o.source();
        if (objective instanceof UseItemObjective o) return o.source();
        if (objective instanceof InteractBlockObjective o) return o.source();
        if (objective instanceof BreakBlockObjective o) return o.source();
        if (objective instanceof PlaceBlockObjective o) return o.source();
        if (objective instanceof KillEntityObjective o) return o.source();
        if (objective instanceof BountifulBountiesObjective o) return o.source();
        if (objective instanceof WorkstationCraftObjective o) return o.source();
        return Optional.empty();
    }
}
