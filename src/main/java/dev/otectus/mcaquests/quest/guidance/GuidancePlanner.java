package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideContext;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.TurnInMode;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.VillagerTargeted;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Chooses the next action for one accepted quest (1.9.0).
 *
 * <p>The order of decisions is the order a player would ask the questions in:
 *
 * <ol>
 *   <li><b>Can anything about this quest count right now?</b> A changed definition, a held transfer, a
 *       commission whose terms moved or a capital the quest needs stop every objective at once
 *       ({@link QuestManager#executionGate}). Such a quest is paused: it says why, keeps its progress,
 *       and points nowhere, because work done at a marker would not be counted.</li>
 *   <li><b>Which objective?</b> The one the player selected, while it is unfinished. Otherwise the
 *       pack's {@code navigation_order}, when it wrote one. Otherwise the first unfinished objective
 *       that can name a place, which is what guidance did before 1.9.0, and failing that the first
 *       unfinished objective, with its explanation in place of a destination.</li>
 *   <li><b>Nothing left to do?</b> Then the hand-in, to whoever the turn-in rule accepts; or, when
 *       every row reads done and the quest still is not, the shortfall the rows share.</li>
 * </ol>
 *
 * <p>Choosing an objective to <em>recommend</em> never changes what counts. Credit is parallel: an
 * objective later in the order is credited the moment its own rule is met, whether or not it is the
 * one being pointed at.
 */
public final class GuidancePlanner {

    private GuidancePlanner() {
    }

    /**
     * One quest's answer.
     *
     * @param objectives every objective's guide when detail was asked for; otherwise only the ones the
     *                   choice needed to look at
     * @param villager   the villager to outline: the escortee, the recipient, whoever takes the hand-in
     * @param currents   every objective's current count, in order, for telling the player what just counted
     * @param notes      whole-quest lines for the detail page
     */
    public record Plan(TaskGuide task, List<ObjectiveGuide> objectives, Optional<LivingEntity> villager,
                       int[] currents, List<Component> notes, ActiveQuest quest,
                       @Nullable QuestDefinition definition) {
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(key, args);
    }

    /**
     * The player's MCA name for one pass: read the first time a quest's text needs it, then remembered for
     * the rest of the pass. Most passes never read it. Asking MCA for the name of a player it has not met
     * yet makes it build and register that player's save data, which was most of the cost of a new
     * player's first guidance pass.
     */
    public static java.util.function.Supplier<String> playerName(ServerPlayer player) {
        return new java.util.function.Supplier<>() {
            private String name;

            @Override
            public String get() {
                if (name == null) {
                    name = dev.otectus.mcaquests.compat.McaCompat.getPlayerName(player);
                }
                return name;
            }
        };
    }

    /** Whether {@code key} names an objective of this accepted copy. */
    public static boolean hasObjectiveKey(ActiveQuest quest, String key) {
        return QuestDefinitions.resolve(quest.questId()).map(quest::resolve)
                .map(def -> indexOfKey(def, key) >= 0).orElse(false);
    }

    /** The index of the objective with this stable key, or -1. */
    public static int indexOfKey(QuestDefinition def, String key) {
        if (key == null || key.isEmpty()) {
            return -1;
        }
        GuidanceMeta meta = def.guidanceMeta();
        List<QuestObjective> objectives = def.objectives();
        for (int i = 0; i < objectives.size(); i++) {
            if (ObjectiveGuides.key(meta, i, objectives.get(i)).equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The order to recommend objectives in: the pack's {@code navigation_order} first, then every
     * objective it did not name, as declared.
     */
    static List<Integer> order(QuestDefinition def) {
        return order(def.guidanceMeta(), def.objectives().size());
    }

    /**
     * The recommended order of {@code count} objectives under {@code meta}: its {@code navigation_order}
     * first, then the rest as declared. Shared with village project phases.
     */
    public static List<Integer> order(GuidanceMeta meta, int count) {
        List<Integer> order = new ArrayList<>(count);
        for (String key : meta.navigationOrder()) {
            int index = meta.indexOfKey(key);
            if (index >= 0 && index < count && !order.contains(index)) {
                order.add(index);
            }
        }
        for (int i = 0; i < count; i++) {
            if (!order.contains(i)) {
                order.add(i);
            }
        }
        return order;
    }

    /**
     * Plans one quest.
     *
     * @param selectedKey the objective the player chose to follow within this quest, or empty
     * @param detail      whether to build every objective's guide, for the detail page
     * @param mcaName     the player's MCA name, from {@link #playerName}: shared by every quest of one pass
     *                    and read only if a title uses it
     */
    public static Plan plan(ServerPlayer player, ServerLevel level, PlayerQuestData data, ActiveQuest active,
                            String selectedKey, boolean detail, java.util.function.Supplier<String> mcaName) {
        String instanceKey = QuestManager.logInstanceKey(active);
        QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
        if (base == null) {
            // The definition is not loaded: a missing optional mod, a pack switched off. Still the
            // player's quest, paused and named, never a blank.
            Component why = QuestManager.compatSuspensionSubject(active.questId())
                    .<Component>map(subject -> t("mcaquests.guide.paused.needs", subject))
                    .orElseGet(() -> t("mcaquests.guide.paused.definition_missing"));
            TaskGuide task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(),
                    active.villagerUuid(), Component.literal(active.questId().toString()), GuideVerb.PAUSED,
                    ExecutionStatus.PAUSED, LocationState.NONE, why,
                    Optional.of(t("mcaquests.guide.paused.kept")), Optional.empty(), false);
            return new Plan(task, List.of(), Optional.empty(), new int[0], List.of(why), active, null);
        }
        QuestDefinition def = active.resolve(base);
        Component title = def.title(active.textResolver(mcaName));
        List<QuestObjective> objectives = def.objectives();
        int count = objectives.size();
        java.util.Set<Integer> visibleIndices = new java.util.LinkedHashSet<>(
                dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                        .visibleObjectiveIndices(player, def, active));
        visibleIndices.removeIf(i -> dev.otectus.mcaquests.quest.JourneyActivation.waiting(def, active, i));
        ObjectiveGuide[] guides = new ObjectiveGuide[count];
        // Every objective is read once per pass, here; the guides below are built from these readings
        // rather than from a second look at the same inventory and the same world.
        ObjectiveGuides.Reading[] readings = new ObjectiveGuides.Reading[count];
        boolean[] satisfied = new boolean[count];
        boolean[] unavailable = new boolean[count];
        int[] currents = new int[count];
        for (int i = 0; i < count; i++) {
            if (!visibleIndices.contains(i)) {
                satisfied[i] = true;
                continue;
            }
            readings[i] = ObjectiveGuides.Reading.of(context(player, level, active, def, i, detail));
            satisfied[i] = readings[i].satisfied();
            currents[i] = readings[i].current();
            unavailable[i] = readings[i].blocked();
        }
        List<Component> notes = new ArrayList<>();

        Optional<Component> gate = QuestManager.executionGate(player, def, active);
        if (gate.isPresent()) {
            notes.add(gate.get());
            notes.add(t("mcaquests.guide.paused.kept"));
            List<ObjectiveGuide> listed = new ArrayList<>();
            if (detail) {
                for (int i = 0; i < count; i++) {
                    if (!visibleIndices.contains(i)) continue;
                    ObjectiveGuide built = build(player, level, active, def, i, true, readings[i]);
                    listed.add(built.complete() ? built : built.toBuilder().noTarget()
                            .execution(ExecutionStatus.PAUSED).build());
                }
            }
            TaskGuide task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(),
                    active.villagerUuid(), title, GuideVerb.PAUSED, ExecutionStatus.PAUSED, LocationState.NONE,
                    gate.get(), Optional.of(t("mcaquests.guide.paused.kept")), Optional.empty(), false);
            return new Plan(task, listed, Optional.empty(), currents, notes, active, def);
        }

        List<Integer> order = order(def).stream().filter(visibleIndices::contains).toList();
        boolean authoredOrder = !def.guidanceMeta().navigationOrder().isEmpty();
        int chosen = -1;
        int selected = indexOfKey(def, selectedKey);
        if (selected >= 0 && visibleIndices.contains(selected) && !satisfied[selected]) {
            chosen = selected; // the player's own choice, kept even when it has nowhere to point
        }
        if (chosen < 0) {
            int firstOpen = -1;
            for (int index : order) {
                if (satisfied[index] || unavailable[index]) {
                    continue;
                }
                if (firstOpen < 0) {
                    firstOpen = index;
                }
                if (authoredOrder) {
                    break; // the pack said which comes first; it is taken at its word
                }
                guides[index] = build(player, level, active, def, index, detail, readings[index]);
                if (guides[index].target().isPresent()) {
                    chosen = index;
                    break;
                }
            }
            if (chosen < 0) {
                chosen = firstOpen;
            }
        }
        if (chosen < 0) {
            // Nothing can be worked on. An objective waiting on something unreadable explains itself.
            for (int index : order) {
                if (unavailable[index]) {
                    chosen = index;
                    break;
                }
            }
        }
        if (detail) {
            for (int i = 0; i < count; i++) {
                if (visibleIndices.contains(i) && guides[i] == null) {
                    guides[i] = build(player, level, active, def, i, true, readings[i]);
                }
            }
        }

        if (chosen >= 0) {
            if (guides[chosen] == null) {
                guides[chosen] = build(player, level, active, def, chosen, detail, readings[chosen]);
            }
            ObjectiveGuide guide = guides[chosen];
            if (guide.after().isEmpty()) {
                Optional<Component> next = nextStep(def, active, order, chosen, satisfied, unavailable);
                if (next.isPresent()) {
                    guide = guide.toBuilder().after(next.get()).build();
                    guides[chosen] = guide;
                }
            }
            TaskGuide task = TaskGuide.of(TaskGuide.Kind.QUEST, instanceKey, active.questId(),
                    active.villagerUuid(), title, guide);
            return new Plan(task, listOf(guides), villagerFor(player, level, active, def, objectives.get(chosen),
                    chosen, guide), currents, notes, active, def);
        }

        // Every objective is done. Is the quest?
        TaskGuide task;
        Optional<LivingEntity> villager = Optional.empty();
        if (QuestManager.isComplete(player, def, active)) {
            if (def.turnIn().mode() == TurnInMode.SELF_COMPLETE) {
                task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(), active.villagerUuid(),
                        title, GuideVerb.WAIT, ExecutionStatus.WAITING, LocationState.NONE,
                        t("mcaquests.guide.self_complete"), Optional.empty(), Optional.empty(), true);
            } else {
                TurnInCandidates.HandIn handIn = TurnInCandidates.locate(player, active, def, level,
                        data == null ? null : data.knownPlaces());
                GuidanceMeta.Reveal reveal = ObjectiveGuides.mostExplicitReveal();
                villager = reveal == GuidanceMeta.Reveal.STANDARD ? handIn.villager() : Optional.empty();
                LocationState locationState = switch (reveal) {
                    case WITHHELD -> (handIn.location() == LocationState.LIVE
                            || handIn.location() == LocationState.LAST_KNOWN)
                            ? LocationState.WITHHELD : handIn.location();
                    case REGION -> handIn.location() == LocationState.LIVE
                            ? LocationState.APPROXIMATE : handIn.location();
                    case STANDARD -> handIn.location();
                };
                Optional<GuidanceTarget> cappedTarget = switch (reveal) {
                    case WITHHELD -> Optional.empty();
                    case REGION -> handIn.target().map(target -> target.kind() == GuidanceKind.INSTRUCTION
                            ? target : ObjectiveGuides.coarse(target));
                    case STANDARD -> handIn.target();
                };
                Optional<Component> detailLine = switch (locationState) {
                    case LAST_KNOWN -> Optional.of(t("mcaquests.guide.blocker.last_known", handIn.who()));
                    case UNKNOWN -> Optional.of(t("mcaquests.guide.blocker.nobody_nearby", handIn.who()));
                    default -> Optional.empty();
                };
                if (villager.isPresent() && CrimeBridge.refusesService(player, villager.get())) {
                    detailLine = Optional.of(t("mcaquests.guide.blocker.crime_refused"));
                }
                detailLine.ifPresent(notes::add);
                task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(), active.villagerUuid(),
                        title, GuideVerb.RETURN, ExecutionStatus.ACTIONABLE, locationState,
                        t(villager.isPresent() ? "mcaquests.guide.hand_in.here" : "mcaquests.guide.hand_in.return",
                                handIn.who()),
                        detailLine, cappedTarget, true);
            }
        } else {
            // Each row is satisfied on its own and the quest is not: the rows are spending the same
            // goods. Say how much they need together, with the numbers the hand-over will use.
            List<QuestManager.ItemDeficit> deficits = QuestManager.aggregateDeficits(player, def, active);
            if (!deficits.isEmpty()) {
                QuestManager.ItemDeficit first = deficits.get(0);
                Component item = first.item().getDescription();
                Component shared = t("mcaquests.guide.blocker.shared_stock", first.needed(), item,
                        first.deliverable());
                deficits.forEach(deficit -> notes.add(t("mcaquests.guide.blocker.shared_stock",
                        deficit.needed(), deficit.item().getDescription(), deficit.deliverable())));
                task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(), active.villagerUuid(),
                        title, GuideVerb.GATHER, ExecutionStatus.BLOCKED, LocationState.NONE,
                        t("mcaquests.guide.gather.missing", first.missing(), item), Optional.of(shared),
                        Optional.empty(), false);
            } else {
                task = TaskGuide.state(TaskGuide.Kind.QUEST, instanceKey, active.questId(), active.villagerUuid(),
                        title, GuideVerb.WAIT, ExecutionStatus.WAITING, LocationState.NONE,
                        t("mcaquests.guide.finishing"), Optional.empty(), Optional.empty(), false);
            }
        }
        return new Plan(task, listOf(guides), villager, currents, notes, active, def);
    }

    private static GuideContext context(ServerPlayer player, ServerLevel level, ActiveQuest active,
                                        QuestDefinition def, int index, boolean detail) {
        return new GuideContext(player, level, active, def, index, def.objectives().get(index),
                active.progress(index), detail);
    }

    private static ObjectiveGuide build(ServerPlayer player, ServerLevel level, ActiveQuest active,
                                        QuestDefinition def, int index, boolean detail,
                                        ObjectiveGuides.Reading reading) {
        return ObjectiveGuides.build(context(player, level, active, def, index, detail), reading);
    }

    private static List<ObjectiveGuide> listOf(ObjectiveGuide[] guides) {
        List<ObjectiveGuide> list = new ArrayList<>(guides.length);
        for (ObjectiveGuide guide : guides) {
            if (guide != null) {
                list.add(guide);
            }
        }
        return list;
    }

    /**
     * What follows the chosen objective: the next unfinished one in the recommended order, or the
     * hand-in. A preview only; nothing about it is required to happen in that order.
     */
    private static Optional<Component> nextStep(QuestDefinition def, ActiveQuest active, List<Integer> order,
                                                int chosen, boolean[] satisfied, boolean[] unavailable) {
        boolean past = false;
        for (int index : order) {
            if (index == chosen) {
                past = true;
                continue;
            }
            if (past && !satisfied[index] && !unavailable[index]) {
                return Optional.of(t("mcaquests.guide.after.then", def.objectives().get(index).describe()));
            }
        }
        for (int index : order) {
            if (index != chosen && !satisfied[index] && !unavailable[index]) {
                return Optional.of(t("mcaquests.guide.after.also", def.objectives().get(index).describe()));
            }
        }
        if (def.turnIn().mode() == TurnInMode.SELF_COMPLETE) {
            return Optional.empty();
        }
        return Optional.of(t("mcaquests.guide.after.return", TurnInCandidates.who(active, def)));
    }

    /**
     * The villager to outline for an objective: the one it names, or the one its place is standing on.
     * An escort outlines the escortee while its marker stands on the destination, which is why this is
     * not simply "whoever the target is".
     */
    private static Optional<LivingEntity> villagerFor(ServerPlayer player, ServerLevel level, ActiveQuest active,
                                                      QuestDefinition def, QuestObjective objective, int index,
                                                      ObjectiveGuide guide) {
        if (guide.complete() || !guide.actionable() && guide.execution() != ExecutionStatus.WAITING) {
            return Optional.empty();
        }
        if (ObjectiveGuides.effectiveReveal(def.guidanceMeta(), index) != GuidanceMeta.Reveal.STANDARD) {
            // An outline shows exactly who and, through walls, where: the very thing a withheld or
            // region-only place keeps back. The guide still names the task; nothing glows.
            return Optional.empty();
        }
        if (guide.verb() == GuideVerb.GATHER) {
            return Optional.empty(); // still preparing: the person the goods are for is not yet the errand
        }
        if (objective instanceof VillagerTargeted targeted) {
            Optional<LivingEntity> named = targeted.highlightTarget(player, active, active.progress(index), level);
            if (named.isPresent()) {
                return named;
            }
        }
        if (guide.target().isPresent() && guide.target().get().entityId().isPresent()) {
            Entity entity = level.getEntity(guide.target().get().entityId().getAsInt());
            if (entity instanceof LivingEntity living) {
                return Optional.of(living);
            }
        }
        return Optional.empty();
    }
}
