package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideContext;
import dev.otectus.mcaquests.api.guide.GuideProfile;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.api.guide.ProgressUnit;
import dev.otectus.mcaquests.api.guide.TargetRole;
import dev.otectus.mcaquests.quest.objective.ObjectiveTypes;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static dev.otectus.mcaquests.quest.guidance.BuiltinGuides.reg;
import static dev.otectus.mcaquests.quest.guidance.BuiltinGuides.t;

/**
 * The guides for the Townstead objective types.
 *
 * <p>A Townstead objective is rarely something the player does with their own hands: it is a state of
 * a resident or a village that the player brings about and Townstead reports. So these guides say what
 * is being measured, in which unit, whether it can reset, and that an unobserved reading is unknown
 * and never zero. They do not prescribe a recipe for a building or a formula for a village's spirit:
 * Townstead publishes results, not checklists, and a guide that invented one would be wrong on the
 * next Townstead release. Where a quest wants to tell the player how, its pack says so in a hint.
 *
 * <p>Whether Townstead and the capability an objective reads are present is already answered by the
 * objective's own {@code unavailableReason}, which the guide framework reports before any of this runs.
 */
final class TownsteadGuides {

    private TownsteadGuides() {
    }

    static void registerAll() {
        reg(ObjectiveTypes.TOWNSTEAD_STATE, o -> GuideProfile.at(GuideVerb.HELP, ProgressUnit.SECONDS,
                o.resetOnFalse() ? ProgressKind.MAINTAINED : ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.condition", o.describe()),
                t(o.resetOnFalse() ? "mcaquests.guide.townstead.counts.hold_reset"
                        : "mcaquests.guide.townstead.counts.hold_keep", Math.max(1, o.holdTicks() / 20)),
                t("mcaquests.guide.townstead.counts.observed")),
                TownsteadGuides::hold);

        reg(ObjectiveTypes.TOWNSTEAD_CHANGE, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.townstead.counts.change"));
            if (o.minimumFinal().isPresent() || o.maximumFinal().isPresent()) {
                counts.add(t("mcaquests.guide.townstead.counts.change_final"));
            }
            counts.add(t("mcaquests.guide.townstead.counts.unknown_not_zero"));
            return new GuideProfile(GuideVerb.HELP, ProgressUnit.POINTS, ProgressKind.MAINTAINED,
                    t("mcaquests.guide.townstead.how.condition", o.describe()), counts, true);
        });

        reg(ObjectiveTypes.TOWNSTEAD_PROFESSION_PROGRESS, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.townstead.counts.resident_xp"));
            if (o.requireCurrentProfession()) {
                counts.add(t("mcaquests.guide.townstead.counts.retrain_pauses"));
            }
            counts.add(t("mcaquests.guide.townstead.counts.work_earns"));
            return new GuideProfile(GuideVerb.HELP,
                    o.targetTier().isPresent() ? ProgressUnit.TIERS : ProgressUnit.XP, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.townstead.how.profession", o.describe()), counts, true);
        });

        reg(ObjectiveTypes.TOWNSTEAD_BUILDING_REGISTERED, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.townstead.counts.registered"));
            if (o.requireNewOrUpgraded()) {
                counts.add(t("mcaquests.guide.townstead.counts.new_or_upgraded"));
            }
            counts.add(t("mcaquests.guide.townstead.counts.no_checklist"));
            return new GuideProfile(GuideVerb.BUILD, ProgressUnit.BUILDINGS, ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.townstead.how.building", o.describe()), counts, true);
        }, (context, o, guide) -> {
            guide.role(TargetRole.SUCCESS_REGION);
            if (o.isSatisfied(context.player(), context.progress()) || !o.townsteadReady()) {
                return;
            }
            dev.otectus.mcaquests.quest.objective.TownsteadBuildingAssessment assessment =
                    dev.otectus.mcaquests.quest.objective.TownsteadBuildingAssessment.assess(
                            o, context.player(), context.active(), context.progress());
            switch (assessment.status()) {
                case MISSING_REGISTRATION -> assessment.explanation(o).ifPresent(line ->
                        guide.execution(ExecutionStatus.ACTIONABLE).supply(line));
                case INCOMPLETE_UNVERIFIED, UNLOADED_CHUNKS, INSUFFICIENT_TIER,
                        INSUFFICIENT_SIZE, PRE_EXISTING_UNCHANGED, WRONG_VILLAGE ->
                        assessment.explanation(o).ifPresent(line ->
                                guide.execution(ExecutionStatus.BLOCKED).blocker(line));
                case CENSUS_UNAVAILABLE, BASELINE_MISSING ->
                        assessment.explanation(o).ifPresent(line ->
                                guide.execution(ExecutionStatus.UNAVAILABLE).blocker(line));
                default -> assessment.explanation(o).ifPresent(guide::blocker);
            }
        });

        reg(ObjectiveTypes.TOWNSTEAD_SPIRIT_PROGRESS, o -> GuideProfile.at(GuideVerb.HELP,
                o.pointsDelta().isPresent() ? ProgressUnit.POINTS : ProgressUnit.TIERS, ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.spirit", o.describe()),
                t(o.pointsDelta().isPresent() ? "mcaquests.guide.townstead.counts.spirit_points"
                        : "mcaquests.guide.townstead.counts.spirit_tier"),
                t("mcaquests.guide.townstead.counts.spirit_source")),
                (context, o, guide) -> guide.role(TargetRole.SUCCESS_REGION));

        reg(ObjectiveTypes.TOWNSTEAD_HEALTHY_RESIDENTS, o -> GuideProfile.at(GuideVerb.HELP, ProgressUnit.SECONDS,
                ProgressKind.MAINTAINED,
                t("mcaquests.guide.townstead.how.condition", o.describe()),
                t("mcaquests.guide.townstead.counts.healthy", o.minimumObserved(),
                        (int) Math.round(o.minimumFraction() * 100.0D)),
                t("mcaquests.guide.townstead.counts.healthy_observed"),
                t("mcaquests.guide.townstead.counts.hold_reset", Math.max(1, o.holdTicks() / 20))),
                (context, o, guide) -> {
                    guide.role(TargetRole.SUCCESS_REGION);
                    hold(context, o, guide);
                });

        reg(ObjectiveTypes.TOWNSTEAD_SCHEDULE_STREAK, o -> GuideProfile.at(GuideVerb.WAIT, ProgressUnit.SHIFTS,
                ProgressKind.INTERVAL,
                t("mcaquests.guide.townstead.how.shifts", o.describe()),
                t("mcaquests.guide.townstead.counts.shift", (int) Math.round(o.minimumCoverage() * 100.0D)),
                t(o.resetOnMiss() ? "mcaquests.guide.townstead.counts.shift_reset"
                        : "mcaquests.guide.townstead.counts.shift_keep"),
                t("mcaquests.guide.townstead.counts.shift_unknown")),
                (context, o, guide) -> guide.execution(ExecutionStatus.WAITING));

        reg(ObjectiveTypes.TOWNSTEAD_WORK_COMPLETED, o -> GuideProfile.at(GuideVerb.WAIT, ProgressUnit.WORK,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.work", o.describe()),
                t("mcaquests.guide.townstead.counts.work"),
                t("mcaquests.guide.townstead.counts.work_whose")),
                (context, o, guide) -> guide.execution(ExecutionStatus.WAITING));

        reg(ObjectiveTypes.TOWNSTEAD_ORDER_CONFIGURED, o -> GuideProfile.at(GuideVerb.DO, ProgressUnit.STEPS,
                ProgressKind.ONCE,
                t("mcaquests.guide.townstead.how.order", o.describe()),
                t("mcaquests.guide.townstead.counts.order"),
                t(o.requireUnpaused() ? "mcaquests.guide.townstead.counts.order_unpaused"
                        : "mcaquests.guide.townstead.counts.order_any")),
                (context, o, guide) -> guide.role(TargetRole.SUCCESS_REGION));

        reg(ObjectiveTypes.TOWNSTEAD_STOCK, o -> GuideProfile.at(GuideVerb.HELP, ProgressUnit.SECONDS,
                o.resetOnFalse() ? ProgressKind.MAINTAINED : ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.stock", o.describe()),
                t("mcaquests.guide.townstead.counts.stock", o.minimumCount()),
                t("mcaquests.guide.townstead.counts.stock_zero"),
                t(o.resetOnFalse() ? "mcaquests.guide.townstead.counts.hold_reset"
                        : "mcaquests.guide.townstead.counts.hold_keep", Math.max(1, o.holdTicks() / 20))),
                (context, o, guide) -> {
                    guide.role(TargetRole.SUCCESS_REGION);
                    hold(context, o, guide);
                });

        reg(ObjectiveTypes.TOWNSTEAD_NEED_BAND, o -> GuideProfile.at(GuideVerb.HELP, ProgressUnit.SECONDS,
                o.resetOnFalse() ? ProgressKind.MAINTAINED : ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.condition", o.describe()),
                t("mcaquests.guide.townstead.counts.band"),
                t(o.resetOnFalse() ? "mcaquests.guide.townstead.counts.hold_reset"
                        : "mcaquests.guide.townstead.counts.hold_keep", Math.max(1, o.holdTicks() / 20)),
                t("mcaquests.guide.townstead.counts.observed")),
                TownsteadGuides::hold);

        reg(ObjectiveTypes.TOWNSTEAD_HANGOUT_VISIT, o -> GuideProfile.at(GuideVerb.WAIT, ProgressUnit.VISITS,
                ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.visits", o.describe()),
                t("mcaquests.guide.townstead.counts.visit"),
                t("mcaquests.guide.townstead.counts.after_accept")),
                (context, o, guide) -> guide.execution(ExecutionStatus.WAITING));

        reg(ObjectiveTypes.TOWNSTEAD_VILLAGER_CONVERSATION, o -> GuideProfile.at(GuideVerb.WAIT,
                ProgressUnit.CONVERSATIONS, ProgressKind.ACCUMULATED,
                t("mcaquests.guide.townstead.how.conversations", o.describe()),
                t("mcaquests.guide.townstead.counts.conversation"),
                t("mcaquests.guide.townstead.counts.after_accept")),
                (context, o, guide) -> guide.execution(ExecutionStatus.WAITING));

        reg(ObjectiveTypes.TOWNSTEAD_PLAYER_CAREER, o -> {
            List<Component> counts = new ArrayList<>();
            counts.add(t("mcaquests.guide.townstead.counts.player_career"));
            if (o.requireAcquired()) {
                counts.add(t("mcaquests.guide.townstead.counts.career_acquired"));
            }
            return new GuideProfile(GuideVerb.DO,
                    o.targetTier().isPresent() && o.xpDelta().isEmpty() && o.targetXp().isEmpty()
                            ? ProgressUnit.TIERS : ProgressUnit.XP,
                    ProgressKind.ACCUMULATED,
                    t("mcaquests.guide.townstead.how.player_career", o.describe()), counts, false);
        });
    }

    /**
     * A condition that has to hold for a time: whether the clock is running is the one live fact the
     * objective's own progress records without re-reading Townstead.
     */
    private static void hold(GuideContext context, QuestObjective objective, ObjectiveGuide.Builder guide) {
        long elapsed = context.progress().elapsedTicks();
        if (elapsed > 0L) {
            guide.execution(ExecutionStatus.WAITING)
                    .supply(t("mcaquests.guide.townstead.holding", guide.current(), guide.required()));
        } else {
            guide.supply(t("mcaquests.guide.townstead.not_holding"));
        }
    }
}
