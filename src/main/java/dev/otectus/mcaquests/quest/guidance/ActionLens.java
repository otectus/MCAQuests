package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.CrimeBridge;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.TurnInMode;
import dev.otectus.mcaquests.quest.delivery.DeliveryLedger;
import dev.otectus.mcaquests.quest.objective.BreakBlockObjective;
import dev.otectus.mcaquests.quest.objective.BuildNearLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendLocationObjective;
import dev.otectus.mcaquests.quest.objective.DefendVillagerObjective;
import dev.otectus.mcaquests.quest.objective.DeliverToVillagerObjective;
import dev.otectus.mcaquests.quest.objective.EscortEntityObjective;
import dev.otectus.mcaquests.quest.objective.HealEntityObjective;
import dev.otectus.mcaquests.quest.objective.InteractBlockObjective;
import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.quest.objective.ItemDeliveryObjective;
import dev.otectus.mcaquests.quest.objective.KillEntityObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.ObjectiveSupport;
import dev.otectus.mcaquests.quest.objective.PlaceBlockObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.TalkToProfessionObjective;
import dev.otectus.mcaquests.quest.objective.TameAnimalObjective;
import dev.otectus.mcaquests.quest.objective.TradeWithVillagerObjective;
import dev.otectus.mcaquests.quest.objective.VillagerTargeted;
import dev.otectus.mcaquests.quest.objective.WorkOutcome;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Answers "would this count?" about the villager, creature or block a player is looking at (1.9.0).
 *
 * <p>Every answer is produced by the test the credit path itself applies: the distinct-person set and
 * destination rule of a conversation objective, {@link QuestManager#canTurnInAt} for a hand-in,
 * {@link BuildNearLocationObjective#preview} for a placement. Nothing here is a second copy of a rule,
 * and nothing here changes anything: no progress is written, no target bound, no goods moved.
 *
 * <p>An answer about something that has not happened yet is an expectation. A protection mod, another
 * mod's change to the placement, or the world moving on can still refuse the real event, which is
 * judged again when it happens; so a projected placement reads "expected to count", never "will count".
 *
 * <p>The looked-at thing is checked against every task the player has, the followed one first. A
 * villager who does not count for the followed quest but does for another is reported for the other,
 * so the lens never calls relevant work irrelevant only because it belongs to a different quest.
 *
 * <p>The player may only ask about something loaded, in their own dimension and within
 * {@code guidanceInspectDistance}; the sender's entity id or block position is a claim that is checked,
 * so the lens cannot be used to learn about a villager somewhere else.
 */
public final class ActionLens {

    private ActionLens() {
    }

    /** What the lens concluded. On the wire by ordinal; append only. */
    public enum Verdict {
        /** Nothing the player is doing concerns this. */
        UNRELATED,
        /** Acting on this now counts. */
        COUNTS,
        /** Acting on this is expected to count, when the action is something that has not happened yet. */
        EXPECTED,
        /** This already counted and will not count again. */
        ALREADY,
        /** This is the right subject, and something is still missing. */
        NOT_YET,
        /** This does not count, and why. */
        NO,
        /** The subject of a task, with nothing to do to it directly. */
        SUBJECT;

        private static final Verdict[] VALUES = values();

        public static Verdict byOrdinal(int ordinal) {
            return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : UNRELATED;
        }

        /** How much an answer is worth showing when several tasks have one. Higher wins. */
        int weight() {
            return switch (this) {
                case COUNTS, EXPECTED -> 5;
                case NOT_YET -> 4;
                case ALREADY -> 3;
                case SUBJECT -> 2;
                case NO -> 1;
                default -> 0;
            };
        }
    }

    /**
     * One answer.
     *
     * @param headline the answer in a line: "Talk to Mira: counts toward Library Restoration"
     * @param lines    at most three more lines: what is missing, which way to move
     */
    public record Result(Verdict verdict, Component headline, List<Component> lines) {

        public static final Result UNRELATED = new Result(Verdict.UNRELATED,
                Component.translatable("mcaquests.lens.unrelated"), List.of());

        public Result {
            lines = lines.size() > 3 ? List.copyOf(lines.subList(0, 3)) : List.copyOf(lines);
        }

        static Result of(Verdict verdict, Component headline, Component... lines) {
            return new Result(verdict, headline, List.of(lines));
        }
    }

    private static Component t(String key, Object... args) {
        return Component.translatable(key, args);
    }

    /** How far away a target may be and still be asked about. */
    public static double reach() {
        try {
            return McaQuestsConfig.COMMON.guidanceInspectDistance.get();
        } catch (RuntimeException noConfig) {
            return 12.0D;
        }
    }

    // ---------------------------------------------------------------------------------- entities

    /** What {@code target} is to the player's tasks. */
    public static Result inspectEntity(ServerPlayer player, Entity target) {
        if (!(player.level() instanceof ServerLevel level) || target.level() != level || !target.isAlive()
                || target.distanceToSqr(player) > reach() * reach()) {
            return Result.UNRELATED;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return Result.UNRELATED;
        }
        Result best = Result.UNRELATED;
        ActiveQuest focused = data.trackedQuest().orElse(null);
        for (ActiveQuest active : ordered(data.active(), focused)) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            if (QuestManager.executionGate(player, def, active).isPresent()) {
                continue; // a paused quest counts nothing; it is not described as though it did
            }
            Component title = def.title(active.textResolver(player));
            best = better(best, entityFor(player, level, active, def, title, target, active == focused));
        }
        best = better(best, dev.otectus.mcaquests.project.ProjectGuides.inspectEntity(player, level, target));
        return best;
    }

    private static Result entityFor(ServerPlayer player, ServerLevel level, ActiveQuest active,
                                    QuestDefinition def, Component title, Entity target, boolean focused) {
        Result best = Result.UNRELATED;
        Component name = target instanceof LivingEntity living && McaCompat.isMcaVillager(living)
                ? McaCompat.getVillagerDisplayName(living) : target.getDisplayName();
        boolean villager = McaCompat.isMcaVillager(target);
        if (villager && def.turnIn().mode() != TurnInMode.SELF_COMPLETE && QuestManager.isComplete(player, def, active)) {
            if (QuestManager.canTurnInAt(active, def, target)) {
                best = better(best, CrimeBridge.refusesService(player, target)
                        ? Result.of(Verdict.NOT_YET, t("mcaquests.lens.hand_in", name, title),
                        t("mcaquests.guide.blocker.crime_refused"))
                        : Result.of(Verdict.COUNTS, t("mcaquests.lens.hand_in", name, title)));
            } else if (focused) {
                best = better(best, Result.of(Verdict.NO, t("mcaquests.lens.hand_in.no", name, title),
                        t("mcaquests.lens.hand_in.who", TurnInCandidates.who(active, def))));
            }
        }
        List<QuestObjective> objectives = def.objectives();
        java.util.Set<Integer> visible = dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                .visibleObjectiveIndices(player, def, active);
        for (int i = 0; i < objectives.size(); i++) {
            if (!visible.contains(i) || dev.otectus.mcaquests.quest.JourneyActivation.waiting(def, active, i)) {
                continue;
            }
            QuestObjective objective = objectives.get(i);
            ObjectiveProgress progress = active.progress(i);
            if (objective.isSatisfied(player, progress)
                    || objective.unavailableReason(player, active, progress, level).isPresent()) {
                continue;
            }
            best = better(best, objectiveEntity(player, level, active, def, i, title, objective, progress, target,
                    name, villager, focused));
        }
        return best;
    }

    private static Result objectiveEntity(ServerPlayer player, ServerLevel level, ActiveQuest active,
                                          QuestDefinition def, int index, Component title, QuestObjective objective,
                                          ObjectiveProgress progress, Entity target, Component name,
                                          boolean villager, boolean focused) {
        if (objective instanceof TalkToProfessionObjective talk && villager) {
            ResourceLocation profession = McaCompat.getProfessionId(target).orElse(null);
            if (!talk.matches(profession)) {
                return focused ? Result.of(Verdict.NO, t("mcaquests.lens.talk.wrong_profession", name,
                        DisplayNames.name(talk.profession()), title)) : Result.UNRELATED;
            }
            if (progress.hasTalkedTo(target.getUUID())) {
                return Result.of(Verdict.ALREADY, t("mcaquests.lens.talk.already", name, title));
            }
            if (!talk.acceptsPlace(player, active, level, target)) {
                return Result.of(Verdict.NO, t("mcaquests.lens.talk.wrong_place", name, title));
            }
            return Result.of(Verdict.COUNTS, t("mcaquests.lens.talk.counts", name, title),
                    t("mcaquests.lens.talk.progress", Math.min(progress.count(), talk.count()), talk.count()));
        }
        if (objective instanceof DeliverToVillagerObjective delivery && target instanceof LivingEntity living
                && villager) {
            if (!ObjectiveSupport.matchesLocked(delivery.recipient(), living, player, active, progress, level)) {
                return focused ? Result.of(Verdict.NO, t("mcaquests.lens.deliver.wrong_recipient", name,
                        ObjectiveSupport.describeLocked(delivery.recipient(), player, active, progress, level)))
                        : Result.UNRELATED;
            }
            boolean proof = DeliveryLedger.isProofOnly(delivery);
            int owed = proof ? delivery.itemCount()
                    : Math.max(0, delivery.itemCount() - DeliveryLedger.units(delivery, progress));
            int missing = Math.max(0, owed - ObjectiveSupport.countMatching(player, delivery.item()));
            return missing > 0
                    ? Result.of(Verdict.NOT_YET, t("mcaquests.lens.deliver.recipient", name, title),
                    t("mcaquests.guide.supply.missing", missing, delivery.item().describe()))
                    : Result.of(Verdict.COUNTS, t(proof ? "mcaquests.lens.deliver.show" : "mcaquests.lens.deliver.ready",
                    name, owed, delivery.item().describe()), t("mcaquests.lens.deliver.how"));
        }
        if (objective instanceof ItemDeliveryObjective delivery && target instanceof LivingEntity living
                && dev.otectus.mcaquests.quest.delivery.DeliveryRecipientResolver.authorizes(
                        delivery, player, active, def, progress, living, level)) {
            boolean proof = BuiltinGuides.proofOnly(delivery);
            int owed = proof ? delivery.count() : delivery.outstandingUnits(progress);
            int carried = InventoryTransfer.countIn(player.getInventory(),
                    proof ? null : InventoryTransfer.defaultSourceSlots(player.getInventory()),
                    stack -> stack.is(delivery.item()));
            if (!proof) {
                int purse = dev.otectus.mcaquests.compat.NumismaticPurseBridge.availableUnits(player, delivery.item());
                carried = (int) Math.min(Integer.MAX_VALUE, (long) carried + purse);
            }
            int missing = Math.max(0, owed - carried);
            return missing > 0
                    ? Result.of(Verdict.NOT_YET, t("mcaquests.lens.deliver.recipient", name, title),
                    t("mcaquests.guide.supply.missing", missing, delivery.item().getDescription()))
                    : Result.of(Verdict.COUNTS, t(proof ? "mcaquests.lens.deliver.show" : "mcaquests.lens.deliver.ready",
                    name, owed, delivery.item().getDescription()), t("mcaquests.lens.deliver.how"));
        }
        if (objective instanceof TradeWithVillagerObjective trade && target instanceof LivingEntity living
                && villager) {
            boolean accepted = trade.villager().isPresent()
                    ? ObjectiveSupport.matchesLocked(trade.villager().get(), living, player, active, progress, level)
                    : trade.matchesProfession(McaCompat.getProfessionId(living).orElse(null));
            if (accepted) {
                return Result.of(Verdict.COUNTS, t("mcaquests.lens.trade.counts", name, title),
                        t("mcaquests.guide.trade_with_villager.counts"));
            }
            return focused ? Result.of(Verdict.NO, t("mcaquests.lens.trade.no", name, title)) : Result.UNRELATED;
        }
        if (objective instanceof HealEntityObjective heal && target instanceof LivingEntity living
                && ObjectiveSupport.matchesLocked(heal.villager(), living, player, active, progress, level)) {
            if (living.getMaxHealth() > 0.0F && living.getHealth() / living.getMaxHealth() >= heal.belowHealthFraction()) {
                return Result.of(Verdict.NOT_YET, t("mcaquests.lens.subject", name, title),
                        t("mcaquests.guide.blocker.not_hurt", name,
                                (int) Math.round(heal.belowHealthFraction() * 100.0D)));
            }
            if (ObjectiveSupport.countMatching(player, heal.item()) <= 0) {
                return Result.of(Verdict.NOT_YET, t("mcaquests.lens.subject", name, title),
                        t("mcaquests.guide.blocker.no_remedy", heal.item().describe()));
            }
            return Result.of(Verdict.COUNTS, t("mcaquests.lens.heal.counts", name, heal.item().describe()));
        }
        if (objective instanceof EscortEntityObjective || objective instanceof DefendVillagerObjective
                || objective instanceof dev.otectus.mcaquests.quest.objective.ProtectEntityObjective
                || objective instanceof dev.otectus.mcaquests.quest.objective.CureVillagerObjective
                || objective instanceof dev.otectus.mcaquests.quest.objective.FindMissingRelativeObjective) {
            VillagerTargeted targeted = (VillagerTargeted) objective;
            if (target instanceof LivingEntity living
                    && ObjectiveSupport.matchesLocked(targeted.targetSelector(), living, player, active, progress, level)) {
                return Result.of(Verdict.SUBJECT, t("mcaquests.lens.subject", name, title),
                        ObjectiveGuides.profile(objective).instruction());
            }
        }
        if (target instanceof LivingEntity foe) {
            if (objective instanceof KillEntityObjective kill && kill.matches(target)) {
                return Result.of(Verdict.EXPECTED, t("mcaquests.lens.defeat.counts", name, title));
            }
            if (objective instanceof DefendLocationObjective defend) {
                WorkOutcome outcome = defend.preview(player, active, progress, foe);
                if (outcome.credited()) {
                    return Result.of(Verdict.EXPECTED, t("mcaquests.lens.defeat.counts", name, title));
                }
                if (outcome.reason() == WorkOutcome.Reason.OUTSIDE_AREA) {
                    if (ObjectiveGuides.effectiveReveal(def.guidanceMeta(), index) == GuidanceMeta.Reveal.STANDARD) {
                        return Result.of(Verdict.NO, t("mcaquests.lens.defeat.outside", name, outcome.blocksOutside()),
                                t("mcaquests.guide.defend_location.counts"));
                    }
                    return Result.of(Verdict.NO, t("mcaquests.work.unavailable", title),
                            t("mcaquests.guide.defend_location.counts"));
                }
            }
            if (objective instanceof DefendVillagerObjective defend && ObjectiveSupport.isHostile(foe)
                    && defend.threat().matches(foe)) {
                Optional<LivingEntity> defended = defend.highlightTarget(player, active, progress, level);
                if (defended.isPresent()) {
                    return ObjectiveSupport.withinRadius(foe, defended.get(), defend.radius())
                            ? Result.of(Verdict.EXPECTED, t("mcaquests.lens.defeat.counts", name, title))
                            : Result.of(Verdict.NO, t("mcaquests.lens.defeat.far", name, defend.radius()));
                }
            }
            if (objective instanceof TameAnimalObjective tame && tame.animal().matches(target)) {
                return target instanceof TamableAnimal animal && animal.isTame()
                        ? Result.of(Verdict.NO, t("mcaquests.lens.tame.owned", name))
                        : Result.of(Verdict.EXPECTED, t("mcaquests.lens.tame.counts", name, title));
            }
        }
        return Result.UNRELATED;
    }

    // ---------------------------------------------------------------------------------- blocks

    /**
     * What the block the player is pointing at is to their tasks.
     *
     * @param clicked the block under the crosshair
     * @param face    the face the crosshair is on, which says where a placement would go
     */
    public static Result inspectBlock(ServerPlayer player, BlockPos clicked, Direction face) {
        if (!(player.level() instanceof ServerLevel level) || !level.isLoaded(clicked)
                || clicked.distToCenterSqr(player.position()) > reach() * reach()) {
            return Result.UNRELATED;
        }
        PlayerQuestData data = QuestCapabilities.get(player).orElse(null);
        if (data == null) {
            return Result.UNRELATED;
        }
        BlockState standing = level.getBlockState(clicked);
        ItemStack held = player.getMainHandItem();
        // Where a block held now would land: in the clicked block when that can be replaced (tall
        // grass, snow), otherwise against the face. The real event is judged at whatever position the
        // placement actually takes; this is only the likeliest one.
        BlockState placing = held.getItem() instanceof BlockItem blockItem ? blockItem.getBlock().defaultBlockState() : null;
        BlockPos landing = standing.canBeReplaced() ? clicked : clicked.relative(face);
        ResourceLocation dimension = level.dimension().location();
        Result best = Result.UNRELATED;
        ActiveQuest focused = data.trackedQuest().orElse(null);
        for (ActiveQuest active : ordered(data.active(), focused)) {
            QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
            if (base == null) {
                continue;
            }
            QuestDefinition def = active.resolve(base);
            if (QuestManager.executionGate(player, def, active).isPresent()) {
                continue;
            }
            Component title = def.title(active.textResolver(player));
            List<QuestObjective> objectives = def.objectives();
            java.util.Set<Integer> visible = dev.otectus.mcaquests.narrative.graph.QuestGraphEngine
                    .visibleObjectiveIndices(player, def, active);
            for (int i = 0; i < objectives.size(); i++) {
                if (!visible.contains(i)
                        || dev.otectus.mcaquests.quest.JourneyActivation.waiting(def, active, i)) {
                    continue;
                }
                QuestObjective objective = objectives.get(i);
                ObjectiveProgress progress = active.progress(i);
                if (objective.isSatisfied(player, progress)
                        || objective.unavailableReason(player, active, progress, level).isPresent()) {
                    continue;
                }
                best = better(best, objectiveBlock(player, active, def, i, title, objective, progress, standing,
                        placing, landing, dimension, active == focused));
            }
        }
        best = better(best, dev.otectus.mcaquests.project.ProjectGuides.inspectBlock(player, level, placing, landing));
        return best;
    }

    private static Result objectiveBlock(ServerPlayer player, ActiveQuest active, QuestDefinition def, int index,
                                         Component title, QuestObjective objective, ObjectiveProgress progress,
                                         BlockState standing, BlockState placing, BlockPos landing,
                                         ResourceLocation dimension, boolean focused) {
        if (objective instanceof BuildNearLocationObjective build) {
            if (placing == null || !build.block().matches(placing)) {
                return focused ? Result.of(Verdict.NO, t("mcaquests.lens.place.wrong_block", title),
                        t("mcaquests.lens.place.accepted", build.block().describe())) : Result.UNRELATED;
            }
            WorkOutcome outcome = build.preview(player, active, progress, placing, landing, dimension);
            Component block = placing.getBlock().getName();
            if (outcome.credited()) {
                return Result.of(Verdict.EXPECTED, t("mcaquests.lens.place.expected", block, title),
                        t("mcaquests.lens.place.inside_new"));
            }
            return switch (outcome.reason()) {
                case OUTSIDE_AREA -> ObjectiveGuides.effectiveReveal(def.guidanceMeta(), index) == GuidanceMeta.Reveal.STANDARD
                        ? Result.of(Verdict.NO, t("mcaquests.lens.place.outside", outcome.blocksOutside()),
                                t("mcaquests.lens.place.move"))
                        : Result.of(Verdict.NO, t("mcaquests.work.unavailable", title),
                                t("mcaquests.lens.place.move"));
                case ALREADY_COUNTED -> Result.of(Verdict.ALREADY, t("mcaquests.lens.place.already", title));
                case WRONG_DIMENSION -> Result.of(Verdict.NO, t("mcaquests.guide.blocker.last.dimension"));
                case DESTINATION_PENDING -> Result.of(Verdict.NOT_YET, t("mcaquests.work.pending", title));
                default -> Result.of(Verdict.NOT_YET, t("mcaquests.work.unavailable", title));
            };
        }
        if (objective instanceof PlaceBlockObjective place && placing != null && place.matches(placing)) {
            return Result.of(Verdict.EXPECTED, t("mcaquests.lens.place.expected", placing.getBlock().getName(), title));
        }
        if (objective instanceof BreakBlockObjective breaking && breaking.matches(standing)) {
            return Result.of(Verdict.EXPECTED, t("mcaquests.lens.break.expected", standing.getBlock().getName(), title),
                    t("mcaquests.guide.break_block.counts"));
        }
        if (objective instanceof InteractBlockObjective interact && interact.matches(standing)) {
            return Result.of(Verdict.EXPECTED, t("mcaquests.lens.interact.expected", standing.getBlock().getName(), title));
        }
        return Result.UNRELATED;
    }

    // ---------------------------------------------------------------------------------- shared

    /** The followed quest first, then the rest in log order. */
    private static List<ActiveQuest> ordered(List<ActiveQuest> active, ActiveQuest focused) {
        if (focused == null) {
            return active;
        }
        List<ActiveQuest> ordered = new ArrayList<>(active.size());
        ordered.add(focused);
        for (ActiveQuest quest : active) {
            if (quest != focused) {
                ordered.add(quest);
            }
        }
        return ordered;
    }

    /** The more useful of two answers; the earlier one wins a tie, which is the followed task's. */
    public static Result better(Result current, Result candidate) {
        return candidate.verdict().weight() > current.verdict().weight() ? candidate : current;
    }
}
