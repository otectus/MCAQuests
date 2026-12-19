package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.PollingObjective;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadNeedLevelView;
import dev.otectus.mcaquests.compat.TownsteadNeedsView;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Complete when a villager's need has sat in one of the named bands for a stretch (1.8.2).
 *
 * <pre>{@code
 * {
 *   "type": "mcaquests:townstead_need_band",
 *   "target": "bound",
 *   "need": "townstead:temperature",
 *   "bands": ["comfortable"],
 *   "require_enabled": true,
 *   "hold_ticks": 600
 * }
 * }</pre>
 *
 * <p>Bands are Townstead's own words for where a reading sits, published with each need since 0.8.0. That is
 * what makes temperature quests honest: comfort is a band in the middle of the scale, so "too cold" and "too hot"
 * are both outside it, which a single "at least this much" threshold cannot say. Completion means the villager
 * was <em>observed</em> in band for {@code hold_ticks} -- a delivery may start their recovery, but pressing
 * Deliver is not recovering.
 *
 * <p>The need and its bands are checked when the datapack loads against what Townstead 0.8.0 publishes:
 * <ul>
 *   <li>{@code hunger}: well_fed, adequate, hungry, famished, starving</li>
 *   <li>{@code thirst}: quenched, hydrated, thirsty, parched, dehydrated</li>
 *   <li>{@code energy}: rested, alert, tired, drowsy, exhausted</li>
 *   <li>{@code temperature}: freezing, cold, chilly, comfortable, warm, hot, sweltering</li>
 * </ul>
 *
 * <p><b>A need Townstead is not simulating is unavailable, never satisfied.</b> Temperature is only simulated when
 * a temperature mod is installed, and any need can be switched off per world; with {@code require_enabled} on (the
 * default) such a reading pauses the objective with that reason. With it off, the reading is simply "not in band".
 */
public record TownsteadNeedBandObjective(TownsteadTarget target, String need, List<String> bands,
                                         boolean requireEnabled, int holdTicks, boolean resetOnFalse)
        implements PollingObjective, TownsteadObjective {

    private static final int TICKS_PER_SECOND = 20;

    /** Townstead 0.8.0's band words per need, worst last; what a definition is validated against. */
    public static final Map<String, List<String>> BANDS = Map.of(
            TownsteadNeedLevelView.HUNGER, List.of("well_fed", "adequate", "hungry", "famished", "starving"),
            TownsteadNeedLevelView.THIRST, List.of("quenched", "hydrated", "thirsty", "parched", "dehydrated"),
            TownsteadNeedLevelView.ENERGY, List.of("rested", "alert", "tired", "drowsy", "exhausted"),
            TownsteadNeedLevelView.TEMPERATURE,
            List.of("freezing", "cold", "chilly", "comfortable", "warm", "hot", "sweltering"));

    private static final MapCodec<TownsteadNeedBandObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(TownsteadTarget.CODEC, "target", TownsteadTarget.BOUND)
                            .forGetter(TownsteadNeedBandObjective::target),
                    Codec.STRING.fieldOf("need").forGetter(TownsteadNeedBandObjective::need),
                    Codec.STRING.listOf().fieldOf("bands").forGetter(TownsteadNeedBandObjective::bands),
                    StrictCodecs.strictOptional(Codec.BOOL, "require_enabled", true)
                            .forGetter(TownsteadNeedBandObjective::requireEnabled),
                    StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "hold_ticks", 20)
                            .forGetter(TownsteadNeedBandObjective::holdTicks),
                    StrictCodecs.strictOptional(Codec.BOOL, "reset_on_false", true)
                            .forGetter(TownsteadNeedBandObjective::resetOnFalse)
            ).apply(instance, TownsteadNeedBandObjective::new));

    public static final Codec<TownsteadNeedBandObjective> CODEC =
            BASE.flatXmap(TownsteadNeedBandObjective::validate, DataResult::success).codec();

    public TownsteadNeedBandObjective {
        need = TownsteadNeedLevelView.canonicalNeed(need).orElse(need == null ? "" : need);
        bands = bands.stream().map(band -> band.toLowerCase(Locale.ROOT)).toList();
    }

    private static DataResult<TownsteadNeedBandObjective> validate(TownsteadNeedBandObjective o) {
        List<String> known = BANDS.get(o.need);
        if (known == null) {
            return DataResult.error(() -> "townstead_need_band 'need' '" + o.need + "' is not a need Townstead publishes "
                    + "bands for; expected one of " + BANDS.keySet());
        }
        if (o.bands.isEmpty()) {
            return DataResult.error(() -> "townstead_need_band needs at least one band in 'bands'");
        }
        for (String band : o.bands) {
            if (!known.contains(band)) {
                return DataResult.error(() -> "townstead_need_band band '" + band + "' is not a band of " + o.need
                        + "; expected one of " + known);
            }
        }
        if (o.target == TownsteadTarget.VILLAGE_ANY || o.target == TownsteadTarget.RECIPIENT) {
            return DataResult.error(() -> "townstead_need_band is about one villager; 'target' cannot be '"
                    + o.target.id() + "'");
        }
        return DataResult.success(o);
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_NEED_BAND;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_NEED_LEVELS);
    }

    @Override
    public Set<String> requiredNeeds() {
        return Set.of(need);
    }

    @Override
    public int required() {
        return 1 + (holdTicks - 1) / TICKS_PER_SECOND;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return isSatisfied(player, progress) ? required() : (int) (progress.elapsedTicks() / TICKS_PER_SECOND);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.elapsedTicks() >= holdTicks;
    }

    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (progress.targetUuid() == null) {
            TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level)
                    .ifPresent(villager -> progress.setTargetUuid(villager.getUUID()));
        }
    }

    @Override
    public Optional<Entity> townsteadSubject(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                             ServerLevel level) {
        return TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level);
    }

    /** A need that is not simulated for this villager pauses the objective, with the reason. */
    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent() || !requireEnabled) {
            return base;
        }
        Entity villager = townsteadSubject(player, active, progress, level).orElse(null);
        if (villager == null) {
            return Optional.empty(); // unloaded: the ordinary polling pause
        }
        Optional<TownsteadNeedLevelView> level0 = reading(villager);
        if (level0.isPresent() && !level0.get().enabled()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.need_not_simulated",
                    TownsteadFeatureAvailability.needName(need), McaCompat.getVillagerDisplayName(villager)));
        }
        return Optional.empty();
    }

    @Override
    public boolean poll(ServerPlayer player, ActiveQuest quest, ObjectiveProgress progress) {
        if (isSatisfied(player, progress)) {
            return false; // latched
        }
        ServerLevel level = (ServerLevel) player.level();
        long previous = progress.lastHoldSample;
        progress.pauseHold();
        Entity villager = townsteadSubject(player, quest, progress, level).orElse(null);
        if (villager == null) {
            return false;
        }
        Optional<TownsteadNeedLevelView> reading = reading(villager);
        if (reading.isEmpty() || (!reading.get().enabled() && requireEnabled)) {
            return false; // unreadable or not simulated: neither progress nor a reset
        }
        boolean inBand = reading.get().enabled() && bands.contains(reading.get().band());
        if (!inBand) {
            if (resetOnFalse && progress.elapsedTicks() > 0L) {
                progress.resetElapsed();
                return true;
            }
            return false;
        }
        progress.lastHoldSample = previous;
        progress.addElapsed(TownsteadObjectives.elapsedSincePoll(progress, level.getGameTime(),
                McaQuestsConfig.COMMON.townsteadPollIntervalTicks.get()));
        return true;
    }

    private Optional<TownsteadNeedLevelView> reading(Entity villager) {
        return TownsteadBridge.Holder.get().needs(villager).flatMap((TownsteadNeedsView needs) -> needs.level(need));
    }

    /** A hold takes real time; nothing is free. */
    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false;
    }

    @Override
    public Component describe() {
        MutableComponent words = Component.empty();
        String path = need.substring(need.indexOf(':') + 1);
        for (int i = 0; i < bands.size(); i++) {
            if (i > 0) {
                words.append(Component.translatable("mcaquests.objective.townstead_need_band.or"));
            }
            String band = bands.get(i);
            words.append(Component.translatableWithFallback("mcaquests.townstead.band." + path + "." + band, band));
        }
        return Component.translatable("mcaquests.objective.townstead_need_band", TownsteadFeatureAvailability.needName(need),
                words, 1 + (holdTicks - 1) / TICKS_PER_SECOND);
    }
}
