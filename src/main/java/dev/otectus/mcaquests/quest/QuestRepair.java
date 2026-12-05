package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.delivery.DeliveryService;
import dev.otectus.mcaquests.quest.objective.AreaObjective;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.BreedAnimalsObjective;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.CraftItemObjective;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.FishItemObjective;
import dev.otectus.mcaquests.quest.objective.HealEntityObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.ReachLocationObjective;
import dev.otectus.mcaquests.quest.objective.TalkToProfessionObjective;
import dev.otectus.mcaquests.quest.objective.TameAnimalObjective;
import dev.otectus.mcaquests.quest.objective.TradeWithVillagerObjective;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.quest.target.FrozenLocation;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.LocationSearch;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Operator inspection and repair of one <em>accepted</em> quest copy (1.8.1).
 *
 * <p>{@code /mcaquests debug quest} explains why a quest is or is not <em>offered</em>; nothing could
 * explain why a quest a player already holds is not advancing. {@link #inspect} answers that for one copy
 * — its identity and definition fingerprints, every objective's progress units and contribution history,
 * outstanding deliveries, each destination's binding, world, provenance and geometry, the last refusal,
 * and the copy's availability and suspended time.
 *
 * <p>{@link #preview} and {@link #apply} repair one copy, one objective at a time, by an operation an
 * operator names and has seen previewed:
 * <ul>
 *   <li>{@code rebind <objective> giver|here} — re-choose a village or building destination from the
 *       giver's current state, or bind it to where the operator stands;</li>
 *   <li>{@code legacy-dimension <objective> <dimension>} — give the positions an objective recorded before
 *       1.8.1, with no world, the world the operator has established they were in;</li>
 *   <li>{@code credit <objective> <amount>} — explicit, bounded compensation for counted work the server
 *       refused, which never completes the quest or grants a reward by itself.</li>
 * </ul>
 * A confirm is refused unless the same operator previewed the same operation on the same copy within
 * five minutes and nothing about the copy has changed since. Deliveries, rewards, history and projects
 * are never touched, nothing is scanned out of the world and awarded, and every repair is written to the
 * copy's own repair log and the server log with who, when, what changed and why.
 */
public final class QuestRepair {

    private QuestRepair() {
    }

    /** How long a preview stays good for a confirm. */
    static final long PREVIEW_TTL_MILLIS = 5L * 60L * 1000L;

    private record Preview(String token, long at) {
    }

    private static final Map<String, Preview> PREVIEWS = new HashMap<>();

    // ---------------------------------------------------------------------------------------------
    // Finding one copy
    // ---------------------------------------------------------------------------------------------

    /** A copy found by its instance id, an unambiguous prefix of it, or a quest id held exactly once. */
    public record Found(@Nullable ActiveQuest active, String problem) {
        public boolean found() {
            return active != null;
        }
    }

    public static Found find(ServerPlayer player, String id) {
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.active().isEmpty()) {
            return new Found(null, player.getScoreboardName() + " holds no quests.");
        }
        String needle = id.toLowerCase(Locale.ROOT);
        List<ActiveQuest> byInstance = new ArrayList<>();
        for (ActiveQuest active : data.active()) {
            if (active.instance().toString().startsWith(needle)) {
                byInstance.add(active);
            }
        }
        if (byInstance.size() == 1 && needle.length() >= 4) {
            return new Found(byInstance.get(0), "");
        }
        if (byInstance.size() > 1) {
            return new Found(null, "'" + id + "' matches " + byInstance.size() + " copies; give more of the instance id.");
        }
        ResourceLocation questId = ResourceLocation.tryParse(id);
        if (questId != null) {
            List<ActiveQuest> byQuest = data.active().stream().filter(a -> a.questId().equals(questId)).toList();
            if (byQuest.size() == 1) {
                return new Found(byQuest.get(0), "");
            }
            if (byQuest.size() > 1) {
                return new Found(null, player.getScoreboardName() + " holds " + byQuest.size() + " copies of '"
                        + questId + "'; name one by its instance id (/mcaquests debug active "
                        + player.getScoreboardName() + ").");
            }
        }
        return new Found(null, "No copy matching '" + id + "' (an instance id, a unique prefix of one, or a quest id).");
    }

    /** One line per copy, for {@code /mcaquests debug active <player>}. */
    public static List<Component> list(ServerPlayer player) {
        List<Component> out = new ArrayList<>();
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null || data.active().isEmpty()) {
            out.add(Component.literal(player.getScoreboardName() + " holds no quests."));
            return out;
        }
        for (ActiveQuest active : data.active()) {
            out.add(Component.literal(active.instance() + "  " + active.questId() + "  giver " + active.villagerUuid()));
        }
        out.add(Component.literal("Inspect one with /mcaquests debug active " + player.getScoreboardName() + " <instance>"));
        return out;
    }

    // ---------------------------------------------------------------------------------------------
    // Inspection
    // ---------------------------------------------------------------------------------------------

    public static List<Component> inspect(ServerPlayer player, ActiveQuest active) {
        List<Component> out = new ArrayList<>();
        Optional<QuestDefinition> base = QuestDefinitions.resolve(active.questId());
        out.add(Component.literal("Copy " + active.instance() + " of " + active.questId()));
        Entity giver = giver(player, active);
        out.add(Component.literal("  giver " + active.villagerName().getString() + " (" + active.villagerUuid() + ") — "
                + (giver != null ? "loaded in " + giver.level().dimension().location() : "not loaded (not evidence of death)")
                + "; accepted in " + active.dimension() + (active.villageId().isPresent()
                        ? ", giver's village id " + active.villageId().getAsInt() : "")));
        out.add(Component.literal("  definition source: " + QuestRegistry.sourceOf(active.questId()).orElse("(unknown)")
                + "; network protocol " + dev.otectus.mcaquests.network.QuestNetwork.protocolVersion()
                + " (a connected client always matches it)"));
        if (base.isEmpty()) {
            out.add(Component.literal("  definition NOT LOADED — the copy keeps its progress and waits for it."));
            return out;
        }
        QuestDefinition def = active.resolve(base.get());
        List<String> accepted = active.objectiveFingerprints();
        List<String> current = QuestDrift.fingerprints(def);
        out.add(Component.literal("  fingerprints accepted " + accepted + " / current " + current
                + (QuestDrift.compatible(accepted, current) ? " — compatible" : " — DRIFTED (paused until rebase)")));
        if (!active.contentMigrations().isEmpty()) {
            out.add(Component.literal("  reviewed upgrades applied: " + active.contentMigrations()));
        }
        QuestManager.suspensionReason(player, def, active).ifPresent(reason ->
                out.add(Component.literal("  PAUSED: ").append(reason)));
        out.add(Component.literal("  suspended time " + active.suspendedTicks() + " ticks"
                + (active.situationSuspendedTicks() > 0 ? " (" + active.situationSuspendedTicks() + " from its situation)" : "")
                + active.transactionFault().map(f -> "; transfer held: " + f).orElse("")));
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            inspectObjective(player, active, i, objectives.get(i), out);
        }
        for (String line : active.repairLog()) {
            out.add(Component.literal("  repair: " + line));
        }
        return out;
    }

    private static void inspectObjective(ServerPlayer player, ActiveQuest active, int index, QuestObjective objective,
                                         List<Component> out) {
        ObjectiveProgress progress = active.progress(index);
        ServerLevel level = player.serverLevel();
        out.add(Component.literal("  [" + index + "] " + objective.type().id() + " " + objective.current(player, progress)
                + "/" + objective.required() + (objective.isSatisfied(player, progress) ? " done" : "")
                + " (count " + progress.count() + ")"));
        objective.unavailableReason(player, active, progress, level).ifPresent(reason ->
                out.add(Component.literal("      unavailable: ").append(reason)));
        if (progress.visitedCount() > 0) {
            out.add(Component.literal("      positions: " + progress.visitedCountsByDimension()
                    + (progress.legacyVisitedCount() > 0 ? ", " + progress.legacyVisitedCount()
                    + " legacy with no world (refused in every world until assigned with legacy-dimension)" : "")));
        }
        int placed = BreakBlockObjective.placedCount(progress);
        int legacyPlaced = BreakBlockObjective.legacyPlacedCount(progress);
        if (placed + legacyPlaced > 0) {
            out.add(Component.literal("      self-placed memory: " + placed + " with a world, " + legacyPlaced + " legacy"));
        }
        if (progress.targetUuid() != null) {
            out.add(Component.literal("      bound villager " + progress.targetUuid() + " — "
                    + (level.getEntity(progress.targetUuid()) != null ? "loaded here" : "not loaded here")));
        }
        DeliveryService.Obligation.of(objective, index).ifPresent(obligation ->
                out.add(Component.literal("      delivered " + DeliveryLedger.units(objective, progress) + " of "
                        + objective.required() + "; ledger " + (DeliveryLedger.present(progress) ? "present" : "absent"))));
        for (LocationAnchor anchor : QuestManager.acceptedAnchors(objective)) {
            describeBinding(player, active, index, objective, anchor, out);
        }
    }

    private static void describeBinding(ServerPlayer player, ActiveQuest active, int index, QuestObjective objective,
                                        LocationAnchor anchor, List<Component> out) {
        LocationAnchor.Binding binding = anchor.binding(player, active);
        String selection = anchor.type() == LocationAnchor.Type.NEAREST_VILLAGE
                ? ", selection radius " + anchor.effectiveNearestRadius() : "";
        out.add(Component.literal("      destination " + anchor.type().name().toLowerCase(Locale.ROOT)
                + " [" + anchor.fingerprint() + "]: " + binding.status() + selection));
        LocationSearch search = active.locationSearch(anchor.fingerprint());
        if (search != null) {
            out.add(Component.literal("      search from " + search.origin().toShortString() + " in " + search.dimension()
                    + (search.missed() ? ", last found nothing within the radius at " + search.missedAt() : ", running")));
        }
        binding.location().ifPresent(location -> {
            int radius = objective instanceof AreaObjective area ? area.radius()
                    : objective instanceof ReachLocationObjective reach ? reach.radius() : 0;
            ObjectiveArea geometry = ObjectiveArea.of(anchor.type(), location, radius);
            out.add(Component.literal("      at " + location.pos().toShortString() + " in " + location.dimension()
                    + ", provenance " + location.effectiveProvenance(anchor.type()).name().toLowerCase(Locale.ROOT)
                    + (location.approximate() ? " (approximate locator position)" : "")
                    + location.villageId().stream().mapToObj(id -> ", MCA village " + id).findFirst().orElse("")
                    + (radius > 0 ? "; work radius " + radius + ", measured "
                    + geometry.metric().name().toLowerCase(Locale.ROOT) : "")));
        });
        dev.otectus.mcaquests.event.QuestWorkFeedback.lastRejection(player.getUUID(), active.instance(), index)
                .ifPresent(rejection -> out.add(Component.literal("      last refusal: "
                        + rejection.reason().name().toLowerCase(Locale.ROOT)
                        + (rejection.blocksOutside() > 0 ? " (" + rejection.blocksOutside() + " block(s) outside)" : "")
                        + " at game time " + rejection.gameTime())));
    }

    @Nullable
    private static Entity giver(ServerPlayer player, ActiveQuest active) {
        if (player.getServer() == null) {
            return null;
        }
        for (ServerLevel level : player.getServer().getAllLevels()) {
            Entity found = level.getEntity(active.villagerUuid());
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------
    // Repair
    // ---------------------------------------------------------------------------------------------

    /** One named repair. {@code argument} is "giver"/"here", a dimension id, or an amount. */
    public record Operation(String name, int objective, String argument) {
        String signature() {
            return name + " " + objective + " " + argument;
        }
    }

    /** What an operation would change, without changing anything; records the preview for a confirm. */
    public static List<Component> preview(String operator, @Nullable ServerPlayer operatorPlayer, ServerPlayer player,
                                          ActiveQuest active, Operation operation) {
        List<Component> out = new ArrayList<>();
        Plan plan = plan(operatorPlayer, player, active, operation);
        out.add(Component.literal("Repair preview for " + active.instance() + " (" + active.questId() + "), "
                + operation.signature() + ":"));
        out.add(Component.literal("  " + plan.description()));
        if (!plan.possible()) {
            return out;
        }
        PREVIEWS.put(previewKey(operator, active, operation), new Preview(token(active), System.currentTimeMillis()));
        out.add(Component.literal("  Nothing has changed yet. Within five minutes, append 'confirm' (and optionally a "
                + "reason) to apply exactly this."));
        return out;
    }

    /** Applies an operation previewed by the same operator, if the copy has not changed since. */
    public static Component apply(String operator, @Nullable ServerPlayer operatorPlayer, ServerPlayer player,
                                  ActiveQuest active, Operation operation, String reason) {
        Preview preview = PREVIEWS.remove(previewKey(operator, active, operation));
        if (preview == null || System.currentTimeMillis() - preview.at() > PREVIEW_TTL_MILLIS) {
            return Component.literal("Refused: preview this exact repair first (it is good for five minutes).");
        }
        if (!preview.token().equals(token(active))) {
            return Component.literal("Refused: the copy changed since the preview. Preview it again.");
        }
        Plan plan = plan(operatorPlayer, player, active, operation);
        if (!plan.possible()) {
            return Component.literal("Refused: " + plan.description());
        }
        plan.apply().run();
        String line = Instant.now() + " " + operator + " " + operation.signature() + ": " + plan.description()
                + (reason.isBlank() ? "" : " — reason: " + reason);
        active.recordRepair(line);
        McaQuests.LOGGER.info("[MCA: Quests] Repaired {}'s copy {} of '{}': {}", player.getScoreboardName(),
                active.instance(), active.questId(), line);
        QuestManager.settleProgress(player);
        return Component.literal("Applied: " + plan.description());
    }

    private record Plan(boolean possible, String description, Runnable apply) {
        static Plan refuse(String why) {
            return new Plan(false, why, () -> {
            });
        }
    }

    private static Plan plan(@Nullable ServerPlayer operatorPlayer, ServerPlayer player, ActiveQuest active,
                             Operation operation) {
        Optional<QuestDefinition> base = QuestDefinitions.resolve(active.questId());
        if (base.isEmpty()) {
            return Plan.refuse("the quest's definition is not loaded.");
        }
        QuestDefinition def = active.resolve(base.get());
        if (operation.objective() < 0 || operation.objective() >= def.objectives().size()) {
            return Plan.refuse("objective " + operation.objective() + " does not exist (0.." + (def.objectives().size() - 1) + ").");
        }
        QuestObjective objective = def.objectives().get(operation.objective());
        ObjectiveProgress progress = active.progress(operation.objective());
        return switch (operation.name()) {
            case "rebind" -> planRebind(operatorPlayer, player, active, objective, operation);
            case "legacy-dimension" -> planLegacyDimension(player, progress, operation);
            case "credit" -> planCredit(player, objective, progress, operation);
            default -> Plan.refuse("unknown operation '" + operation.name() + "'.");
        };
    }

    private static Plan planRebind(@Nullable ServerPlayer operatorPlayer, ServerPlayer player, ActiveQuest active,
                                   QuestObjective objective, Operation operation) {
        if (!(objective instanceof AreaObjective) && !(objective instanceof ReachLocationObjective)
                && !(objective instanceof BreedAnimalsObjective) && !(objective instanceof TameAnimalObjective)) {
            return Plan.refuse("objective " + operation.objective() + " has no destination this can rebind "
                    + "(an escort fixes its own; use /mcaquests escort release).");
        }
        List<LocationAnchor> anchors = QuestManager.acceptedAnchors(objective);
        if (anchors.isEmpty() || !anchors.get(0).freezes()) {
            return Plan.refuse("its destination is read live (a giver, villager, bed, workstation or coordinates); "
                    + "there is no binding to change.");
        }
        LocationAnchor anchor = anchors.get(0);
        String key = anchor.fingerprint();
        FrozenLocation old = active.frozenLocation(key);
        FrozenLocation candidate;
        if ("here".equals(operation.argument())) {
            if (operatorPlayer == null) {
                return Plan.refuse("'here' needs an operator standing in the world.");
            }
            ServerLevel level = operatorPlayer.serverLevel();
            BlockPos at = operatorPlayer.blockPosition();
            OptionalInt village = McaCompat.findNearestVillageId(level, at, 32);
            candidate = FrozenLocation.live(at, level.dimension().location(), village,
                    FrozenLocation.Provenance.POSITION);
        } else if ("giver".equals(operation.argument())) {
            Entity giver = giver(player, active);
            if (giver == null || !(giver.level() instanceof ServerLevel level)) {
                return Plan.refuse("the giver is not loaded, so nothing can be chosen from them; stand at the "
                        + "intended place and use 'here' instead.");
            }
            Optional<FrozenLocation> chosen = switch (anchor.type()) {
                case HOME_VILLAGE -> McaCompat.getHomeVillageId(giver).stream().boxed().findFirst()
                        .flatMap(id -> McaCompat.villageCenter(level, id)
                                .map(center -> FrozenLocation.village(center, level.dimension().location(), id)));
                case NEAREST_VILLAGE -> {
                    OptionalInt id = McaCompat.findNearestVillageId(level, giver.blockPosition(), anchor.effectiveNearestRadius());
                    yield id.isEmpty() ? Optional.empty() : McaCompat.villageCenter(level, id.getAsInt())
                            .map(center -> FrozenLocation.village(center, level.dimension().location(), id.getAsInt()));
                }
                default -> anchor.choose(player, giver, level);
            };
            if (chosen.isEmpty()) {
                return Plan.refuse("MCA has no candidate for that destination near the giver right now; stand at "
                        + "the intended place and use 'here' instead.");
            }
            candidate = chosen.get();
        } else {
            return Plan.refuse("rebind takes 'giver' or 'here'.");
        }
        String description = "destination [" + key + "] " + describe(old) + " -> " + describe(candidate)
                + "; progress, deliveries and rewards are untouched";
        FrozenLocation chosen = candidate;
        return new Plan(true, description, () -> active.rebindLocation(key, chosen));
    }

    private static Plan planLegacyDimension(ServerPlayer player, ObjectiveProgress progress, Operation operation) {
        ResourceLocation dimension = ResourceLocation.tryParse(operation.argument());
        if (dimension == null || player.getServer() == null
                || player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) == null) {
            return Plan.refuse("'" + operation.argument() + "' is not a loaded dimension.");
        }
        int visited = progress.legacyVisitedCount();
        int placed = BreakBlockObjective.legacyPlacedCount(progress);
        if (visited + placed == 0) {
            return Plan.refuse("objective " + operation.objective() + " has no legacy positions; nothing to assign.");
        }
        return new Plan(true, visited + " counted position(s) and " + placed + " self-placed position(s) recorded "
                + "before 1.8.1 are assigned to " + dimension + "; the count is unchanged", () -> {
                    progress.assignLegacyVisited(dimension);
                    BreakBlockObjective.assignLegacyPlaced(progress, dimension);
                });
    }

    private static Plan planCredit(ServerPlayer player, QuestObjective objective, ObjectiveProgress progress,
                                   Operation operation) {
        if (!creditable(objective)) {
            return Plan.refuse("objective " + operation.objective() + " is not counted work (possession, deliveries, "
                    + "time and arrival are never credited by hand).");
        }
        int amount;
        try {
            amount = Integer.parseInt(operation.argument());
        } catch (NumberFormatException notANumber) {
            return Plan.refuse("credit takes a whole number.");
        }
        int remaining = objective.required() - Math.min(progress.count(), objective.required());
        if (amount < 1 || amount > remaining) {
            return Plan.refuse("credit must be between 1 and the " + remaining + " still needed.");
        }
        return new Plan(true, "objective " + operation.objective() + " count " + progress.count() + " -> "
                + (progress.count() + amount) + "; nothing is completed or rewarded by this, the player still "
                + "turns the quest in", () -> progress.add(amount));
    }

    /** The counted, event-driven objectives a bounded manual credit can apply to. */
    static boolean creditable(QuestObjective objective) {
        return objective instanceof BuildNearLocationObjective || objective instanceof PlaceBlockObjective
                || objective instanceof BreakBlockObjective || objective instanceof DefendLocationObjective
                || objective instanceof DefendVillagerObjective || objective instanceof KillEntityObjective
                || objective instanceof CraftItemObjective || objective instanceof FishItemObjective
                || objective instanceof BreedAnimalsObjective || objective instanceof TameAnimalObjective
                || objective instanceof HealEntityObjective || objective instanceof TalkToProfessionObjective
                || objective instanceof TradeWithVillagerObjective;
    }

    private static String describe(@Nullable FrozenLocation location) {
        if (location == null) {
            return "(unbound)";
        }
        return location.pos().toShortString() + " in " + location.dimension()
                + location.villageId().stream().mapToObj(id -> " (MCA village " + id + ")").findFirst().orElse("");
    }

    /** A digest of everything a repair reads, so a confirm can tell the copy has not moved since. */
    static String token(ActiveQuest active) {
        StringBuilder state = new StringBuilder(active.instance().toString());
        state.append(active.objectiveFingerprints());
        for (ObjectiveProgress progress : active.allProgress()) {
            state.append('|').append(progress.save());
        }
        active.frozenLocations().forEach((key, location) -> state.append('|').append(key).append('=').append(location.save()));
        state.append('|').append(active.repairLog().size());
        return DefinitionFingerprint.hash(state.toString());
    }

    private static String previewKey(String operator, ActiveQuest active, Operation operation) {
        return operator + "|" + active.instance() + "|" + operation.signature();
    }

    public static void clearSessionState() {
        PREVIEWS.clear();
    }
}
