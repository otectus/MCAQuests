package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.QuestDialogueHooks;
import dev.otectus.mcaquests.api.guide.HintQuestion;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.QuestHintContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A villager's answers to a player's questions about a quest (1.9.0): where to go, what is needed,
 * how it is done, why something did not count, who can help, what comes next.
 *
 * <p>Each answer is assembled from the same guide the tracker and the journal show for that quest, so
 * a villager cannot say anything the rest of the interface would contradict, and cannot name a person
 * who is not known to be eligible. The facts are then handed to {@link QuestDialogueHooks#resolveHint}
 * so an add-on can put them in the villager's own voice; with none registered they are spoken plainly.
 *
 * <p>A quest that withholds its place answers "where" with its author's hints, one more each time the
 * player asks, and never with the place. Asking again is how an investigation escalates; an ordinary
 * errand gives its directions the first time.
 */
public final class QuestHints {

    /** How many times each player has asked where a clue-based objective is, so the hints escalate. */
    private static final Map<UUID, Map<String, Integer>> ASKED = new ConcurrentHashMap<>();

    private QuestHints() {
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(key, args);
    }

    /** The answer to {@code question} about {@code active}, in {@code villager}'s voice. */
    public static Component answer(ServerPlayer player, ServerLevel level, PlayerQuestData data,
                                   ActiveQuest active, @Nullable Entity villager, HintQuestion question) {
        String selected = data.selection().matches(active) ? data.selection().objectiveKey() : "";
        GuidancePlanner.Plan plan = GuidancePlanner.plan(player, level, data, active, selected, true,
                GuidancePlanner.playerName(player));
        TaskGuide task = plan.task();
        Optional<ObjectiveGuide> guide = plan.objectives().stream()
                .filter(candidate -> candidate.index() == task.objectiveIndex()).findFirst();
        List<Component> facts = new ArrayList<>();
        switch (question) {
            case WHERE -> where(player, task, guide, facts);
            case WHAT -> {
                facts.add(guide.map(ObjectiveGuide::summary).orElse(task.action()));
                guide.ifPresent(found -> found.supplies().stream().limit(2).forEach(facts::add));
            }
            case HOW -> {
                facts.add(task.action());
                guide.ifPresent(found -> found.counts().stream().limit(2).forEach(facts::add));
            }
            case WHY_NOT -> {
                List<Component> refused = ProgressLog.refusals(player.getUUID(), task.instanceKey(), 1);
                if (!refused.isEmpty()) {
                    facts.addAll(refused);
                }
                guide.ifPresent(found -> found.blockers().stream().limit(2).forEach(facts::add));
                plan.notes().stream().limit(1).forEach(facts::add);
                if (facts.isEmpty()) {
                    facts.add(t("mcaquests.hint.nothing_refused"));
                }
                guide.ifPresent(found -> found.counts().stream().limit(1).forEach(facts::add));
            }
            case WHO -> {
                guide.ifPresent(found -> found.people().stream().limit(3).forEach(facts::add));
                if (facts.isEmpty()) {
                    facts.add(plan.definition() == null ? task.action()
                            : t("mcaquests.hint.who.hand_in", TurnInCandidates.who(active, plan.definition())));
                }
            }
            default -> {
                facts.add(task.action());
                task.detail().ifPresent(facts::add);
                task.after().ifPresent(facts::add);
            }
        }
        if (facts.isEmpty()) {
            facts.add(task.action());
        }
        MutableComponent fallback = Component.empty();
        for (int i = 0; i < facts.size(); i++) {
            if (i > 0) {
                fallback.append(Component.literal(" "));
            }
            fallback.append(facts.get(i));
        }
        QuestHintContext context = new QuestHintContext(question, active.questId(), task.objectiveKey(),
                task.verb(), task.execution(), task.location(), facts);
        return QuestDialogueHooks.resolveHint(player, villager, context, fallback);
    }

    private static void where(ServerPlayer player, TaskGuide task, Optional<ObjectiveGuide> guide,
                              List<Component> facts) {
        if (task.location() == LocationState.WITHHELD
                || guide.map(found -> found.location() == LocationState.WITHHELD).orElse(false)) {
            // A clue-based objective: the hints are the directions, one more each time.
            List<Component> hints = guide.map(ObjectiveGuide::hints).orElse(List.of());
            if (hints.isEmpty()) {
                facts.add(t("mcaquests.hint.where.withheld"));
                return;
            }
            Map<String, Integer> asked = ASKED.computeIfAbsent(player.getUUID(), ignored -> new ConcurrentHashMap<>());
            int depth = Math.min(asked.merge(task.instanceKey() + "|" + task.objectiveKey(), 1, Integer::sum),
                    hints.size());
            for (int i = 0; i < depth; i++) {
                facts.add(hints.get(i));
            }
            return;
        }
        if (task.target().isPresent()) {
            GuidanceTarget target = task.target().get();
            if (target.kind() == GuidanceKind.INSTRUCTION) {
                facts.add(target.label());
            } else {
                facts.add(t(switch (task.location()) {
                    case LIVE -> "mcaquests.hint.where.live";
                    case LAST_KNOWN -> "mcaquests.hint.where.last_known";
                    case APPROXIMATE -> "mcaquests.hint.where.approximate";
                    default -> "mcaquests.hint.where.fixed";
                }, target.label(), dev.otectus.mcaquests.quest.DisplayNames.name(target.dimension().location())));
            }
        } else {
            facts.add(t(switch (task.location()) {
                case NONE -> "mcaquests.hint.where.anywhere";
                case SEARCHING -> "mcaquests.guide.search.searching";
                case DEFERRED -> "mcaquests.guide.search.deferred";
                case UNSUPPORTED -> "mcaquests.hint.where.unsupported";
                default -> "mcaquests.hint.where.unknown";
            }));
        }
        guide.ifPresent(found -> found.blockers().stream().limit(1).forEach(facts::add));
        guide.ifPresent(found -> found.hints().stream().limit(1).forEach(facts::add));
    }

    /** Forgets how often a player has asked: on logout. */
    public static void forget(UUID player) {
        ASKED.remove(player);
    }
}
