package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadEvaluation;
import dev.otectus.mcaquests.compat.TownsteadProfessionTrackView;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.compat.TownsteadVillagerView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when a villager has advanced far enough in a Townstead profession (Townstead spec §5.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_profession_progress",
 *   "target": "giver",
 *   "profession": "minecraft:farmer",
 *   "xp_delta": 120,
 *   "require_current_profession": true
 * }
 * }</pre>
 *
 * <p>Exactly one of {@code xp_delta}, {@code target_xp} or {@code target_tier} says what "far enough"
 * means: a relative gain from where they started, an absolute total, or a tier reached.
 *
 * <p><b>A profession change pauses, it does not reset.</b> With
 * {@code require_current_profession} on, a villager who is retrained mid-quest stops accruing rather
 * than losing what they had — their old XP is still recorded against the old profession, and if they
 * return to it the objective picks up exactly where it stopped. Wiping progress because a player
 * experimented with a workstation would be a nasty surprise for something that takes in-game days.
 */
public record TownsteadProfessionProgressObjective(TownsteadTarget target,
                                                   Optional<String> profession,
                                                   OptionalInt xpDelta, OptionalInt targetXp,
                                                   OptionalInt targetTier,
                                                   boolean requireCurrentProfession)
        implements PollingObjective, TownsteadObjective {

    private static final String K_PATH = "profession.xp";
    /** {@code progress.extra()}: the profession this quest settled on, when it named none. */
    private static final String K_PROFESSION = "townstead_profession";

    /**
     * Split from {@link #CODEC} so the record type can be inferred: chaining flatXmap straight
     * onto RecordCodecBuilder.create leaves it with no target type to infer from.
     */
    private static final MapCodec<TownsteadProfessionProgressObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(TownsteadTarget.CODEC, "target", TownsteadTarget.GIVER)
                            .forGetter(TownsteadProfessionProgressObjective::target),
                    StrictCodecs.strictOptional(Codec.STRING, "profession")
                            .forGetter(TownsteadProfessionProgressObjective::profession),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "xp_delta")
                            .forGetter((TownsteadProfessionProgressObjective o) -> box(o.xpDelta())),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "target_xp")
                            .forGetter((TownsteadProfessionProgressObjective o) -> box(o.targetXp())),
                    StrictCodecs.strictOptional(ExtraCodecs.NON_NEGATIVE_INT, "target_tier")
                            .forGetter((TownsteadProfessionProgressObjective o) -> box(o.targetTier())),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_current_profession", true)
                            .forGetter(TownsteadProfessionProgressObjective::requireCurrentProfession)
            ).apply(instance, (target, profession, delta, xp, tier, requireCurrent) ->
                    new TownsteadProfessionProgressObjective(target, profession, unbox(delta), unbox(xp),
                            unbox(tier), requireCurrent)));

    /** Validated at parse time, so a contradictory goal fails the reload rather than a quest. */
    // mapCodec(...)...codec(), never create(...) chained: a Codec that is not a MapCodecCodec
    // makes DFU's dispatch look for the fields under a nested "value" key instead of inline
    // beside "type". See DispatchedCodecInlinesTest.
    public static final Codec<TownsteadProfessionProgressObjective> CODEC =
            BASE.flatXmap(TownsteadProfessionProgressObjective::validateGoal, DataResult::success).codec();

    private static DataResult<TownsteadProfessionProgressObjective> validateGoal(
            TownsteadProfessionProgressObjective objective) {
        int goals = (objective.xpDelta.isPresent() ? 1 : 0)
                + (objective.targetXp.isPresent() ? 1 : 0)
                + (objective.targetTier.isPresent() ? 1 : 0);
        if (goals == 0) {
            return DataResult.error(() -> "townstead_profession_progress needs one of 'xp_delta', "
                    + "'target_xp' or 'target_tier'");
        }
        if (goals > 1) {
            return DataResult.error(() -> "townstead_profession_progress takes exactly one of 'xp_delta', "
                    + "'target_xp' or 'target_tier'; they mean different things and cannot be combined");
        }
        return DataResult.success(objective);
    }

    private static Optional<Integer> box(OptionalInt value) {
        return value.isPresent() ? Optional.of(value.getAsInt()) : Optional.empty();
    }

    private static OptionalInt unbox(Optional<Integer> value) {
        return value.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }


    /** The resident whose profession track this is about. */
    @Override
    public java.util.Optional<net.minecraft.world.entity.Entity> townsteadSubject(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        return dev.otectus.mcaquests.quest.target.TownsteadTargetResolver
                .resolveForObjective(target, player, active, progress, level);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_PROFESSION_PROGRESS;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        // READ_PROFESSION_SPEC joined this set in 1.4.1. Without it we can read where a villager
        // stands but not whether their trade goes anywhere, and an objective that cannot tell the
        // difference is exactly what made 1.4.0's fisherman quests unwinnable.
        return Set.of(TownsteadCapability.READ_VILLAGER, TownsteadCapability.READ_PROFESSION,
                TownsteadCapability.READ_PROFESSION_SPEC);
    }

    /** Careers only advance while Townstead's careers system runs in this world (1.8.2). */
    @Override
    public Set<String> requiredSystems() {
        return Set.of(dev.otectus.mcaquests.compat.TownsteadFeatureAvailability.CAREERS);
    }

    // --- the bound career (1.8.2) ------------------------------------------------------------------
    //
    // Before 1.8.2 the goal was read off whatever career the villager practised at each poll: a named
    // farmer goal with require_current_profession=false could be met by butcher experience, and an absolute
    // goal with no named career followed the villager into any new trade. Now the career is bound, once, at
    // acceptance -- for every goal form -- and every reading is that career's own.

    /** {@code progress.extra()}: the canonical career this copy is bound to. */
    static final String K_CAREER = "townstead_career";
    /** {@code progress.extra()}: binding schema; absent on copies accepted before 1.8.2. */
    static final String K_BINDING = "townstead_career_binding";
    /** {@code progress.extra()}: how the career was bound -- declared, current, frozen, migrated. */
    static final String K_SOURCE = "townstead_career_source";
    static final int BINDING_VERSION = 2;

    /**
     * Binds the career this copy is about. An explicit {@code profession} is the declared career, canonical;
     * an implicit one is the career the subject practises now. Never re-binds a bound copy.
     */
    private void bindCareer(ObjectiveProgress progress, @Nullable Entity subject, String source) {
        if (progress.extra().getInt(K_BINDING) >= BINDING_VERSION && !progress.extra().getString(K_CAREER).isEmpty()) {
            return;
        }
        String career;
        if (profession.isPresent()) {
            career = TownsteadCareers.canonical(profession.get());
            source = "declared";
        } else {
            career = TownsteadCareers.current(subject, null).orElse("");
        }
        if (career.isEmpty()) {
            return; // nothing practised yet: bound on the first reading that has one
        }
        progress.extra().putString(K_CAREER, career);
        progress.extra().putInt(K_BINDING, BINDING_VERSION);
        progress.extra().putString(K_SOURCE, source);
        if (profession.isEmpty()) {
            // Kept for anything that still reads the 1.4-era key.
            progress.extra().putString(K_PROFESSION, career);
        }
    }

    /**
     * The career this copy is about, binding it when it can. A copy accepted before 1.8.2 is migrated once and
     * by evidence: a declared career is the career; a career frozen by the old code is kept; otherwise the
     * career is unresolved until the subject is next read, when the career they practise <em>then</em> is
     * bound -- once, logged, and never moved again -- because no record of the career at acceptance exists to
     * recover, and re-reading it on every poll is the defect being fixed.
     */
    Optional<String> boundCareer(ObjectiveProgress progress, @Nullable Entity subject) {
        String bound = progress.extra().getString(K_CAREER);
        if (!bound.isEmpty() && progress.extra().getInt(K_BINDING) >= BINDING_VERSION) {
            return Optional.of(bound);
        }
        if (profession.isPresent()) {
            bindCareer(progress, subject, "declared");
        } else {
            String frozen = progress.extra().getString(K_PROFESSION);
            if (!frozen.isEmpty()) {
                progress.extra().putString(K_CAREER, TownsteadCareers.canonical(frozen));
                progress.extra().putInt(K_BINDING, BINDING_VERSION);
                progress.extra().putString(K_SOURCE, "migrated_frozen");
            } else if (subject != null) {
                Optional<String> now = TownsteadCareers.current(subject, null);
                if (now.isPresent()) {
                    progress.extra().putString(K_CAREER, now.get());
                    progress.extra().putInt(K_BINDING, BINDING_VERSION);
                    progress.extra().putString(K_SOURCE, "migrated_current");
                    progress.extra().putString(K_PROFESSION, now.get());
                    dev.otectus.mcaquests.McaQuests.LOGGER.info("[MCA: Quests] A townstead_profession_progress "
                            + "objective accepted before 1.8.2 named no career and recorded none; it is now bound to "
                            + "'{}', the career its villager practises today, and will not follow them into another.",
                            now.get());
                }
            }
        }
        String after = progress.extra().getString(K_CAREER);
        return after.isEmpty() ? Optional.empty() : Optional.of(after);
    }

    /**
     * Suspends when the goal has become unreachable in the loaded registry — a datapack reload that
     * removed a profession track, most plainly. Progress and the frozen baseline are kept and the
     * deadline stops, exactly as for an absent capability, because the quest may become possible
     * again the moment the pack comes back.
     */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        Optional<Component> capability =
                TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (capability.isPresent()) {
            return capability;
        }
        Entity villager = resolve(player, active, progress, level);
        if (villager == null) {
            return Optional.empty(); // unloaded: the ordinary polling pause, not a track problem
        }
        Optional<String> career = boundCareer(progress, villager);
        if (career.isEmpty()) {
            return Optional.empty();
        }
        String trade = career.get();
        // A career a datapack removed or renamed: resolved through a genuine alias, or paused with its name.
        if (TownsteadCareers.careersReadable() && TownsteadCareers.definition(trade).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.career_missing",
                    TownsteadNames.profession(trade)));
        }
        TownsteadProfessionTrackView track = new TownsteadEvaluation().professionTrack(trade);
        if (!track.progressive()) {
            return Optional.of(Component.translatable(
                    "mcaquests.objective.townstead.track_missing", TownsteadNames.profession(trade)));
        }
        if (targetTier.isPresent() && !track.supportsTier(targetTier.getAsInt())) {
            return Optional.of(Component.translatable(
                    "mcaquests.objective.townstead.track_tier_unreachable",
                    TownsteadNames.profession(trade), targetTier.getAsInt()));
        }
        if (targetXp.isPresent() && targetXp.getAsInt() > track.maxXp()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.track_xp_unreachable",
                    TownsteadNames.profession(trade), targetXp.getAsInt()));
        }
        // A career Townstead 0.7.x can only read while it is practised.
        if (!TownsteadCareers.careersReadable() && !requireCurrentProfession
                && !TownsteadCareers.current(villager, null).map(trade::equals).orElse(false)) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.career_not_practised",
                    TownsteadNames.profession(trade)));
        }
        return Optional.empty();
    }

    @Override
    public int required() {
        if (xpDelta.isPresent()) {
            return xpDelta.getAsInt();
        }
        if (targetXp.isPresent()) {
            return targetXp.getAsInt();
        }
        return Math.max(1, targetTier.orElse(1));
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(required(), progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= required();
    }

    /**
     * Binds the subject, the career and -- for an XP delta -- that career's own starting XP, once, at
     * acceptance (1.8.2: for every goal form, not only {@code xp_delta}).
     */
    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                               ServerLevel level) {
        Entity villager = resolve(player, active, progress, level);
        if (villager == null) {
            return;
        }
        progress.setTargetUuid(villager.getUUID());
        bindCareer(progress, villager, "current");
        if (xpDelta.isEmpty() || TownsteadBaseline.isFrozen(progress)) {
            return;
        }
        Optional<String> career = boundCareer(progress, villager);
        if (career.isEmpty()) {
            return;
        }
        Optional<TownsteadCareers.Reading> reading = TownsteadCareers.read(villager, career.get(), null);
        if (reading.isEmpty()) {
            return; // the baseline is taken from the career's own reading, never from another career's
        }
        TownsteadBaseline.freeze(progress, "villager", K_PATH, villager.getUUID(), reading.get().xp(),
                level.getGameTime());
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        ServerLevel level = (ServerLevel) player.level();
        Entity villager = resolve(player, quest, progress, level);
        if (villager == null) {
            return false;
        }
        Optional<String> career = boundCareer(progress, villager);
        if (career.isEmpty()) {
            return false;
        }
        Optional<TownsteadCareers.Reading> reading = TownsteadCareers.read(villager, career.get(), null);
        if (reading.isEmpty()) {
            return false;
        }
        // require_current_profession pauses while another career is practised; it never redefines the career.
        if (requireCurrentProfession && !reading.get().practised()) {
            return false; // retrained: pause, keeping every point of what they already earned
        }
        if (xpDelta.isPresent() && !TownsteadBaseline.isFrozen(progress)) {
            freezeBaseline(player, quest, progress, level);
            return false;
        }

        int reached = reached(reading.get(), progress);
        if (reached <= progress.count()) {
            return false; // never walk progress backwards, whatever Townstead now reports
        }
        progress.setCount(Math.min(required(), reached));
        return true;
    }

    /** How far along the goal the bound career's reading puts them, in the units {@link #required()} counts in. */
    private int reached(TownsteadCareers.Reading reading, ObjectiveProgress progress) {
        if (targetTier.isPresent()) {
            return reading.tier();
        }
        if (targetXp.isPresent()) {
            return reading.xp();
        }
        OptionalDouble baseline = TownsteadBaseline.number(progress);
        return baseline.isEmpty() ? 0 : (int) Math.max(0, reading.xp() - baseline.getAsDouble());
    }

    /** The career this definition names, canonical, or empty for "whatever they practise". */
    private Optional<String> declaredCareer() {
        return profession.map(TownsteadCareers::canonical);
    }

    @Nullable
    private Entity resolve(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                           ServerLevel level) {
        return TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level)
                .orElse(null);
    }

    /**
     * Withholds the offer when it would be free money — and, since 1.4.1, when it would be a trap.
     *
     * <p>An unreachable goal is filtered here rather than by a condition alone so that a datapack
     * which forgets the {@code townstead_profession_track} gate still cannot ship an unwinnable quest.
     * Since 1.8.2 the subject is the one the objective will actually be about -- a quest about a related
     * villager no longer tests the giver's track -- and the career read is the bound one.
     */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        TownsteadEvaluation evaluation = context.mca().townstead();
        Entity subject = context.level() == null ? context.villager()
                : TownsteadTargetResolver.resolveForOffer(target, context.player(), context.villager(), context.level())
                        .orElse(null);
        if (subject == null) {
            return false; // the subject is not here to judge; unofferableReason decides whether it exists
        }
        String trade = declaredCareer().orElseGet(() -> TownsteadCareers.current(subject, evaluation).orElse(""));
        Optional<TownsteadCareers.Reading> reading = trade.isEmpty() ? Optional.empty()
                : TownsteadCareers.read(subject, trade, evaluation);
        if (!trade.isEmpty() && TownsteadEvaluation.has(TownsteadCapability.READ_PROFESSION_SPEC)) {
            TownsteadProfessionTrackView track = evaluation.professionTrack(trade);
            if (!track.progressive()) {
                return true;
            }
            if (targetTier.isPresent() && !track.supportsTier(targetTier.getAsInt())) {
                return true;
            }
            if (targetXp.isPresent() && targetXp.getAsInt() > track.maxXp()) {
                return true;
            }
            if (xpDelta.isPresent() && reading.isPresent()
                    && !track.supportsXpDelta(reading.get().xp(), xpDelta.getAsInt())) {
                return true;
            }
        }
        // An absolute goal a villager already meets really is free money, so withhold the offer. A
        // relative goal cannot be, because its baseline has not been taken yet.
        if (xpDelta.isPresent() || reading.isEmpty()) {
            return false;
        }
        if (requireCurrentProfession && !reading.get().practised()) {
            return false;
        }
        return targetTier.isPresent()
                ? reading.get().tier() >= targetTier.getAsInt()
                : reading.get().xp() >= targetXp.orElse(Integer.MAX_VALUE);
    }

    /**
     * The "_any" wordings take no trade argument at all. They used to be handed an empty string, which
     * a translator reading the file could only guess at and which showed as a trailing space.
     */
    @Override
    public Component describe() {
        String trade = profession.orElse("");
        if (targetTier.isPresent()) {
            return trade.isEmpty()
                    ? Component.translatable("mcaquests.objective.townstead_profession_tier_any",
                            TownsteadCareers.rank(null, targetTier.getAsInt()))
                    : Component.translatable("mcaquests.objective.townstead_profession_tier",
                            TownsteadCareers.rank(trade, targetTier.getAsInt()), TownsteadCareers.name(trade));
        }
        return trade.isEmpty()
                ? Component.translatable("mcaquests.objective.townstead_profession_xp_any", required())
                : Component.translatable("mcaquests.objective.townstead_profession_xp",
                        required(), TownsteadCareers.name(trade));
    }
}
