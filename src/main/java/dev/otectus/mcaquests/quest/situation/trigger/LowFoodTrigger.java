package dev.otectus.mcaquests.quest.situation.trigger;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.quest.situation.SituationSignalType;
import dev.otectus.mcaquests.quest.situation.SituationTrigger;
import dev.otectus.mcaquests.quest.situation.SituationTriggerType;
import dev.otectus.mcaquests.quest.situation.SituationTriggerTypes;
import dev.otectus.mcaquests.quest.situation.TriggerSignal;

/**
 * Opens when a village's stored food drops from above {@code threshold} edible items to at or below it
 * (a famine signal; the reading comes from the containers of MCA's {@code storage} buildings, see
 * {@code McaCompat.readVillageFood}, and the drop is confirmed by {@code SituationDetectors}).
 */
public record LowFoodTrigger(int threshold) implements SituationTrigger {

    public static final MapCodec<LowFoodTrigger> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.INT, "threshold", 16).forGetter(LowFoodTrigger::threshold)
    ).apply(instance, LowFoodTrigger::new));

    @Override
    public SituationTriggerType<?> type() {
        return SituationTriggerTypes.LOW_FOOD;
    }

    @Override
    public SituationSignalType signalType() {
        return SituationSignalType.LOW_FOOD;
    }

    /**
     * Matches only a confirmed crossing: the signal's food is at or below {@code threshold} and the
     * reading it fell from was above it. A signal without that previous reading is a bare count, which
     * cannot tell a famine from a village that was always low or a store that could not be seen, so it
     * never matches (2.0.5; it matched unconditionally before).
     */
    @Override
    public boolean matches(TriggerSignal signal) {
        if (signal.magnitude() > threshold) {
            return false;
        }
        return signal.signalContext()
                .filter(ctx -> ctx.tierBefore().isPresent())
                .map(ctx -> ctx.tierBefore().getAsInt() > threshold)
                .orElse(false);
    }
}
