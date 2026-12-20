package dev.otectus.mcaquests.narrative.npc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Bounded persistent record of a villager's autonomous attempt to resolve or react to a circumstance.
 *
 * <p>Persists {@code elapsed_eligible}, {@code last_sample}, and {@code was_loaded} alongside legacy
 * {@code started} and {@code duration} so off-screen time policies ({@code pause_unloaded},
 * {@code elapsed_capped}, {@code full_realtime}) accrue strictly distinct eligible time (MED-13).
 */
public final class NpcEndeavor {

    private final UUID endeavorId;
    private final UUID npcUuid;
    private final UUID circumstanceId;
    private final ResourceLocation archetypeId;
    private final String approachId;
    private final SimulationMode simulationMode;
    private final ResourceLocation dimension;
    private final OptionalInt settlementId;
    private final long startedTick;
    private final long durationTicks;
    private final double successChance;
    private final String outcomeTag;
    private final int severityDelta;
    private boolean completed;
    private boolean succeeded;
    private long completedTick;

    // MED-13 eligible-time tracking
    private long elapsedEligible;
    private long lastSampleTick;
    private boolean wasLoaded;
    private boolean sampled;
    private boolean legacyNeedsSeed;

    public NpcEndeavor(UUID endeavorId,
                       UUID npcUuid,
                       UUID circumstanceId,
                       ResourceLocation archetypeId,
                       String approachId,
                       SimulationMode simulationMode,
                       ResourceLocation dimension,
                       OptionalInt settlementId,
                       long startedTick,
                       long durationTicks,
                       double successChance,
                       String outcomeTag,
                       int severityDelta) {
        this.endeavorId = endeavorId;
        this.npcUuid = npcUuid;
        this.circumstanceId = circumstanceId;
        this.archetypeId = archetypeId;
        this.approachId = approachId == null ? "" : approachId;
        this.simulationMode = simulationMode == null ? SimulationMode.ABSTRACT_OFFSCREEN : simulationMode;
        this.dimension = dimension;
        this.settlementId = settlementId == null ? OptionalInt.empty() : settlementId;
        this.startedTick = startedTick;
        this.durationTicks = Math.max(200L, durationTicks);
        this.successChance = Math.max(0.0, Math.min(1.0, successChance));
        this.outcomeTag = outcomeTag == null ? "autonomous_resolution" : outcomeTag;
        this.severityDelta = severityDelta;
        this.elapsedEligible = 0L;
        this.lastSampleTick = startedTick;
        this.wasLoaded = false;
        this.sampled = false;
        this.legacyNeedsSeed = false;
    }

    public UUID endeavorId() { return endeavorId; }
    public UUID npcUuid() { return npcUuid; }
    public UUID circumstanceId() { return circumstanceId; }
    public ResourceLocation archetypeId() { return archetypeId; }
    public String approachId() { return approachId; }
    public SimulationMode simulationMode() { return simulationMode; }
    public ResourceLocation dimension() { return dimension; }
    public OptionalInt settlementId() { return settlementId; }
    public long startedTick() { return startedTick; }
    public long durationTicks() { return durationTicks; }
    public double successChance() { return successChance; }
    public String outcomeTag() { return outcomeTag; }
    public int severityDelta() { return severityDelta; }
    public boolean isCompleted() { return completed; }
    public boolean succeeded() { return succeeded; }
    public long completedTick() { return completedTick; }
    public long elapsedEligible() { return elapsedEligible; }
    public long lastSampleTick() { return lastSampleTick; }
    public boolean wasLoaded() { return wasLoaded; }

    /** Initializes eligible-time sampling at creation time for freshly spawned endeavors. */
    public void initializeSampling(long now, boolean currentlyLoaded) {
        this.elapsedEligible = 0L;
        this.lastSampleTick = now;
        this.wasLoaded = currentlyLoaded;
        this.sampled = true;
        this.legacyNeedsSeed = false;
    }

    /**
     * Advances eligible elapsed ticks according to the validated off-screen time policy without
     * ever force-loading chunks or fabricating unloaded history (MED-13).
     */
    public boolean advanceSample(long now, boolean currentlyLoaded,
                                 NpcAutonomyEngine.OffscreenTimeMode mode,
                                 boolean offscreenSimulationEnabled,
                                 long autonomyIntervalTicks) {
        if (completed) {
            return false;
        }
        if (simulationMode == SimulationMode.PHYSICAL_DELEGATED) {
            // Physically delegated tasks remain on their owning path; track sample cleanly and rebase on rollback.
            boolean changed = !sampled || now != lastSampleTick || wasLoaded != currentlyLoaded;
            if (now < lastSampleTick) {
                lastSampleTick = now;
            } else {
                long delta = now - lastSampleTick;
                elapsedEligible = saturatingAdd(elapsedEligible, delta);
                lastSampleTick = now;
            }
            wasLoaded = currentlyLoaded;
            sampled = true;
            legacyNeedsSeed = false;
            return changed;
        }

        long interval = Math.max(1L, autonomyIntervalTicks);

        // One-time legacy migration for active records loaded from pre-2.0.3 saves.
        if (legacyNeedsSeed) {
            legacyNeedsSeed = false;
            sampled = true;
            long age = Math.max(0L, now - startedTick);
            if (!offscreenSimulationEnabled) {
                elapsedEligible = 0L;
            } else {
                elapsedEligible = switch (mode) {
                    case PAUSE_UNLOADED -> 0L; // never fabricate prior loaded history
                    case ELAPSED_CAPPED -> Math.min(age, interval);
                    case FULL_REALTIME -> Math.min(age, durationTicks);
                };
            }
            lastSampleTick = now;
            wasLoaded = currentlyLoaded;
            return true;
        }

        if (!sampled) {
            sampled = true;
            lastSampleTick = startedTick;
        }

        // Backwards clock: rebase sample without accruing negative or spurious time.
        if (now < lastSampleTick) {
            lastSampleTick = now;
            wasLoaded = currentlyLoaded;
            return true;
        }

        long delta = now - lastSampleTick;
        boolean prevLoaded = wasLoaded;
        long accrued = 0L;
        if (offscreenSimulationEnabled && delta > 0L) {
            accrued = switch (mode) {
                case PAUSE_UNLOADED -> (prevLoaded && currentlyLoaded) ? delta : 0L;
                case ELAPSED_CAPPED -> Math.min(delta, interval);
                case FULL_REALTIME -> delta;
            };
        }
        if (accrued > 0L) {
            elapsedEligible = saturatingAdd(elapsedEligible, accrued);
        }
        lastSampleTick = now;
        wasLoaded = currentlyLoaded;
        return accrued > 0L || delta > 0L || prevLoaded != currentlyLoaded;
    }

    public boolean isDueAt(long now) {
        if (completed) {
            return false;
        }
        if (simulationMode == SimulationMode.PHYSICAL_DELEGATED) {
            return (now - startedTick) >= durationTicks;
        }
        if (sampled) {
            return elapsedEligible >= durationTicks;
        }
        return (now - startedTick) >= durationTicks;
    }

    public void markCompleted(boolean succeeded, long now) {
        this.completed = true;
        this.succeeded = succeeded;
        this.completedTick = now;
    }

    private static long saturatingAdd(long a, long b) {
        if (b <= 0L) {
            return a;
        }
        return Long.MAX_VALUE - a <= b ? Long.MAX_VALUE : a + b;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("endeavor_id", endeavorId);
        tag.putUUID("npc", npcUuid);
        tag.putUUID("circumstance", circumstanceId);
        tag.putString("archetype", archetypeId.toString());
        tag.putString("approach", approachId);
        tag.putString("mode", simulationMode.serializedName());
        tag.putString("dimension", dimension.toString());
        if (settlementId.isPresent()) tag.putInt("settlement", settlementId.getAsInt());
        tag.putLong("started", startedTick);
        tag.putLong("duration", durationTicks);
        tag.putDouble("success_chance", successChance);
        tag.putString("outcome", outcomeTag);
        tag.putInt("severity_delta", severityDelta);
        tag.putBoolean("completed", completed);
        tag.putBoolean("succeeded", succeeded);
        tag.putLong("completed_tick", completedTick);
        tag.putLong("elapsed_eligible", elapsedEligible);
        tag.putLong("last_sample", lastSampleTick);
        tag.putByte("was_loaded", (byte) (wasLoaded ? 1 : 0));
        return tag;
    }

    @Nullable
    public static NpcEndeavor load(CompoundTag tag) {
        if (!tag.hasUUID("endeavor_id") || !tag.hasUUID("npc") || !tag.hasUUID("circumstance")) {
            return null;
        }
        ResourceLocation arch = ResourceLocation.tryParse(tag.getString("archetype"));
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (arch == null || dim == null) {
            return null;
        }
        NpcEndeavor e = new NpcEndeavor(
                tag.getUUID("endeavor_id"),
                tag.getUUID("npc"),
                tag.getUUID("circumstance"),
                arch,
                tag.getString("approach"),
                SimulationMode.byName(tag.getString("mode")),
                dim,
                tag.contains("settlement", Tag.TAG_INT) ? OptionalInt.of(tag.getInt("settlement")) : OptionalInt.empty(),
                tag.getLong("started"),
                tag.getLong("duration"),
                tag.getDouble("success_chance"),
                tag.getString("outcome"),
                tag.getInt("severity_delta"));
        e.completed = tag.getBoolean("completed");
        e.succeeded = tag.getBoolean("succeeded");
        e.completedTick = tag.getLong("completed_tick");
        if (tag.contains("elapsed_eligible", Tag.TAG_LONG) && tag.contains("last_sample", Tag.TAG_LONG)) {
            e.elapsedEligible = Math.max(0L, tag.getLong("elapsed_eligible"));
            e.lastSampleTick = tag.getLong("last_sample");
            e.wasLoaded = tag.getByte("was_loaded") != 0;
            e.sampled = true;
            e.legacyNeedsSeed = false;
        } else if (!e.completed) {
            e.elapsedEligible = 0L;
            e.lastSampleTick = e.startedTick;
            e.wasLoaded = false;
            e.sampled = false;
            e.legacyNeedsSeed = true;
        }
        return e;
    }
}
