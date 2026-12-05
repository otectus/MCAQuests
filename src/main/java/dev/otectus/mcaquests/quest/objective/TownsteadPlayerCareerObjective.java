package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadCareerProgressView;
import dev.otectus.mcaquests.compat.TownsteadCareerView;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadProfessionTrackView;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import dev.otectus.mcaquests.quest.TownsteadNames;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Complete when the <em>player</em> has advanced far enough in a Townstead career (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_player_career",
 *   "career": "minecraft:farmer",
 *   "target_tier": 2,
 *   "require_acquired": false
 * }
 * }</pre>
 *
 * <p>Townstead 0.8 keeps a career profile for players in the same shape as for villagers. This is its own
 * type, not a new {@code target} on {@code townstead_profession_progress}: every existing selector there names
 * a villager, and widening it would change what packs written for villagers could match.
 *
 * <p>The career is named and bound once, canonical; the reading is that career's own stored progress, whether
 * the player practises it now or not. An XP delta is measured from the player's XP in that career at
 * acceptance. {@code require_acquired} additionally asks that the player has acquired the career, which is
 * Townstead's own "this is one of your careers" record, not merely a few points of experience in it.
 */
public record TownsteadPlayerCareerObjective(String career, OptionalInt xpDelta, OptionalInt targetXp,
                                             OptionalInt targetTier, boolean requireAcquired)
        implements PollingObjective, TownsteadObjective {

    private static final String K_PATH = "career.xp";
    static final String K_CAREER = TownsteadProfessionProgressObjective.K_CAREER;

    private static final MapCodec<TownsteadPlayerCareerObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Codec.STRING.fieldOf("career").forGetter(TownsteadPlayerCareerObjective::career),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "xp_delta")
                            .forGetter((TownsteadPlayerCareerObjective o) -> box(o.xpDelta())),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "target_xp")
                            .forGetter((TownsteadPlayerCareerObjective o) -> box(o.targetXp())),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "target_tier")
                            .forGetter((TownsteadPlayerCareerObjective o) -> box(o.targetTier())),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_acquired", false)
                            .forGetter(TownsteadPlayerCareerObjective::requireAcquired)
            ).apply(instance, (career, delta, xp, tier, acquired) -> new TownsteadPlayerCareerObjective(career,
                    unbox(delta), unbox(xp), unbox(tier), acquired)));

    // Validated on the MapCodec: see TownsteadProfessionProgressObjective for why it is never a Codec chained
    // off create(...).
    public static final MapCodec<TownsteadPlayerCareerObjective> CODEC =
            BASE.flatXmap(TownsteadPlayerCareerObjective::validateGoal, DataResult::success);

    private static DataResult<TownsteadPlayerCareerObjective> validateGoal(TownsteadPlayerCareerObjective objective) {
        int goals = (objective.xpDelta.isPresent() ? 1 : 0) + (objective.targetXp.isPresent() ? 1 : 0)
                + (objective.targetTier.isPresent() ? 1 : 0);
        if (objective.career.isBlank()) {
            return DataResult.error(() -> "townstead_player_career needs a 'career'");
        }
        if (goals != 1) {
            return DataResult.error(() -> "townstead_player_career takes exactly one of 'xp_delta', 'target_xp' "
                    + "or 'target_tier'");
        }
        return DataResult.success(objective);
    }

    private static Optional<Integer> box(OptionalInt value) {
        return value.isPresent() ? Optional.of(value.getAsInt()) : Optional.empty();
    }

    private static OptionalInt unbox(Optional<Integer> value) {
        return value.map(OptionalInt::of).orElseGet(OptionalInt::empty);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_PLAYER_CAREER;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_CAREERS, TownsteadCapability.READ_PROFESSION_SPEC);
    }

    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.CAREERS);
    }

    @Override
    public int required() {
        if (xpDelta.isPresent()) {
            return xpDelta.getAsInt();
        }
        return targetXp.isPresent() ? targetXp.getAsInt() : Math.max(1, targetTier.orElse(1));
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(required(), progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= required();
    }

    /** The canonical career, bound once; the declared name when Townstead cannot resolve it. */
    private String bound(ObjectiveProgress progress) {
        String bound = progress.extra().getString(K_CAREER);
        if (bound.isEmpty()) {
            bound = TownsteadCareers.canonical(career);
            progress.extra().putString(K_CAREER, bound);
        }
        return bound;
    }

    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        progress.setTargetUuid(player.getUUID());
        String bound = bound(progress);
        if (xpDelta.isEmpty() || TownsteadBaseline.isFrozen(progress)) {
            return;
        }
        // A career the player has never touched has no stored progress, which is zero experience in it.
        int xp = TownsteadBridge.Holder.get().careerProgress(player, bound).map(TownsteadCareerProgressView::xp).orElse(0);
        TownsteadBaseline.freeze(progress, "player", K_PATH, player.getUUID(), xp, level.getGameTime());
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        String bound = bound(progress);
        if (TownsteadCareers.definition(bound).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.career_missing",
                    TownsteadNames.profession(bound)));
        }
        TownsteadProfessionTrackView track = TownsteadBridge.Holder.get().professionTrack(bound);
        if (!track.progressive() || (targetTier.isPresent() && !track.supportsTier(targetTier.getAsInt()))
                || (targetXp.isPresent() && targetXp.getAsInt() > track.maxXp())) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.track_missing",
                    TownsteadNames.profession(bound)));
        }
        return Optional.empty();
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        String bound = bound(progress);
        TownsteadBridge bridge = TownsteadBridge.Holder.get();
        if (requireAcquired && !bridge.career(player).map(c -> c.acquiredCareers().contains(bound)).orElse(false)) {
            return false;
        }
        if (xpDelta.isPresent() && !TownsteadBaseline.isFrozen(progress)) {
            freezeBaseline(player, quest, progress, (ServerLevel) player.level());
            return false;
        }
        Optional<TownsteadCareerProgressView> reading = bridge.careerProgress(player, bound);
        int xp = reading.map(TownsteadCareerProgressView::xp).orElse(0);
        int tier = reading.map(TownsteadCareerProgressView::tier).orElse(0);
        int reached;
        if (targetTier.isPresent()) {
            reached = tier;
        } else if (targetXp.isPresent()) {
            reached = xp;
        } else {
            OptionalDouble baseline = TownsteadBaseline.number(progress);
            reached = baseline.isEmpty() ? 0 : (int) Math.max(0, xp - baseline.getAsDouble());
        }
        if (reached <= progress.count()) {
            return false;
        }
        progress.setCount(Math.min(required(), reached));
        return true;
    }

    /** An absolute goal the player already meets would be free; a delta's baseline is not taken yet. */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        if (xpDelta.isPresent()) {
            return false;
        }
        String bound = TownsteadCareers.canonical(career);
        Optional<TownsteadCareerProgressView> reading = TownsteadBridge.Holder.get().careerProgress(context.player(), bound);
        if (reading.isEmpty()) {
            return false;
        }
        if (requireAcquired && !TownsteadBridge.Holder.get().career(context.player())
                .map(TownsteadCareerView::acquiredCareers).map(set -> set.contains(bound)).orElse(false)) {
            return false;
        }
        return targetTier.isPresent() ? reading.get().tier() >= targetTier.getAsInt()
                : reading.get().xp() >= targetXp.orElse(Integer.MAX_VALUE);
    }

    @Override
    public Component describe() {
        Component name = TownsteadCareers.name(career);
        if (targetTier.isPresent()) {
            return Component.translatable("mcaquests.objective.townstead_player_career_tier",
                    TownsteadCareers.rank(career, targetTier.getAsInt()), name);
        }
        return Component.translatable("mcaquests.objective.townstead_player_career_xp", required(), name);
    }
}
