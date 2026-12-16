package dev.otectus.mcaquests.narrative.simulation;

import dev.otectus.mcaquests.McaQuestsConfig;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Monotonic business-day and period clock stored in Overworld {@link SavedData} (Runecraft §17).
 *
 * <p>Immune to {@code /time set} backward rewinds (never replays yesterday's wages or expirations),
 * advances scheduled boundaries once per sleep, and respects empty-server civic pause defaults.
 */
public final class BusinessClockSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_business_clock";
    public static final int SCHEMA_VERSION = 1;
    public static final long TICKS_PER_DAY = 24000L;
    public static final long TICKS_PER_PERIOD = 6000L;
    public static final SavedData.Factory<BusinessClockSavedData> FACTORY =
            new SavedData.Factory<>(BusinessClockSavedData::new, BusinessClockSavedData::load, null);

    private long processedBusinessPeriods = 0L;
    private long currentBusinessDay = 1L;
    private long lastObservedDayTime = -1L;
    private long lastObservedGameTime = -1L;
    private long lastSleepGameTime = -1L;
    private long periodAccumulatorTicks = 0L;
    private long dayAccumulatorTicks = 0L;

    public static BusinessClockSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public long processedBusinessPeriods() {
        return processedBusinessPeriods;
    }

    public long currentBusinessDay() {
        return currentBusinessDay;
    }

    public long lastObservedDayTime() {
        return lastObservedDayTime;
    }

    public long lastObservedGameTime() {
        return lastObservedGameTime;
    }

    /** Advances monotonic business time safely; rewinds never decrement or replay periods. */
    public synchronized int advanceTick(long dayTime, long gameTime, int onlinePlayers, boolean pauseWhenEmpty) {
        if (lastObservedDayTime < 0L) {
            lastObservedDayTime = Math.max(0L, dayTime);
            lastObservedGameTime = Math.max(0L, gameTime);
            setDirty();
            return 0;
        }
        if (pauseWhenEmpty && onlinePlayers <= 0) {
            lastObservedGameTime = Math.max(lastObservedGameTime, gameTime);
            lastObservedDayTime = Math.max(0L, dayTime);
            setDirty();
            return 0;
        }

        long delta;
        if (dayTime < lastObservedDayTime) {
            // Backward /time set rewind detected: realign cursor without replaying or reverting periods.
            delta = 0L;
        } else {
            delta = Math.min(dayTime - lastObservedDayTime, TICKS_PER_DAY * 7L);
        }
        lastObservedDayTime = Math.max(0L, dayTime);
        lastObservedGameTime = Math.max(lastObservedGameTime, gameTime);

        if (delta <= 0L) {
            setDirty();
            return 0;
        }

        periodAccumulatorTicks += delta;
        dayAccumulatorTicks += delta;
        int newlyProcessedPeriods = 0;
        while (periodAccumulatorTicks >= TICKS_PER_PERIOD) {
            periodAccumulatorTicks -= TICKS_PER_PERIOD;
            processedBusinessPeriods++;
            newlyProcessedPeriods++;
        }
        while (dayAccumulatorTicks >= TICKS_PER_DAY) {
            dayAccumulatorTicks -= TICKS_PER_DAY;
            currentBusinessDay++;
        }
        setDirty();
        return newlyProcessedPeriods;
    }

    /** Convenience overload reading server configuration for empty-server pause. */
    public int advanceTick(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        var overworld = server.overworld();
        return advanceTick(
                overworld.getDayTime(),
                overworld.getGameTime(),
                server.getPlayerCount(),
                McaQuestsConfig.COMMON.pauseCivicSimulationWhenEmpty.get());
    }

    /** Advances exactly one scheduled business day boundary on sleep completion (never duplicates on same tick). */
    public synchronized boolean onSleepFinished(long newDayTime, long gameTime) {
        if (lastSleepGameTime == gameTime) {
            return false;
        }
        lastSleepGameTime = gameTime;
        lastObservedDayTime = Math.max(0L, newDayTime);
        lastObservedGameTime = Math.max(lastObservedGameTime, gameTime);
        processedBusinessPeriods += 4L;
        currentBusinessDay++;
        periodAccumulatorTicks = 0L;
        dayAccumulatorTicks = 0L;
        setDirty();
        return true;
    }

    /** World deadlines expire by business day / monotonic period (protects against monopoly by absent players). */
    public boolean isWorldDeadlineExpired(long deadlineBusinessDay) {
        return deadlineBusinessDay > 0L && currentBusinessDay >= deadlineBusinessDay;
    }

    /** Personal stories run on a personal grace clock that pauses when the player is absent. */
    public boolean isPersonalGraceClockPaused(boolean playerPresent) {
        return !playerPresent;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        tag.putLong("processed_periods", processedBusinessPeriods);
        tag.putLong("business_day", currentBusinessDay);
        tag.putLong("last_day_time", lastObservedDayTime);
        tag.putLong("last_game_time", lastObservedGameTime);
        tag.putLong("last_sleep_game_time", lastSleepGameTime);
        tag.putLong("period_acc", periodAccumulatorTicks);
        tag.putLong("day_acc", dayAccumulatorTicks);
        return tag;
    }

    public static BusinessClockSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static BusinessClockSavedData load(CompoundTag tag) {
        BusinessClockSavedData data = new BusinessClockSavedData();
        data.processedBusinessPeriods = Math.max(0L, tag.getLong("processed_periods"));
        data.currentBusinessDay = Math.max(1L, tag.contains("business_day", Tag.TAG_LONG) ? tag.getLong("business_day") : 1L);
        data.lastObservedDayTime = tag.contains("last_day_time", Tag.TAG_LONG) ? tag.getLong("last_day_time") : -1L;
        data.lastObservedGameTime = tag.contains("last_game_time", Tag.TAG_LONG) ? tag.getLong("last_game_time") : -1L;
        data.lastSleepGameTime = tag.contains("last_sleep_game_time", Tag.TAG_LONG) ? tag.getLong("last_sleep_game_time") : -1L;
        data.periodAccumulatorTicks = Math.max(0L, tag.getLong("period_acc"));
        data.dayAccumulatorTicks = Math.max(0L, tag.getLong("day_acc"));
        return data;
    }
}
