package dev.otectus.mcaquests.narrative.npc;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Bounded persistent record of a villager's autonomous attempt to resolve or react to a circumstance.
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

    public boolean isDueAt(long now) {
        return !completed && (now - startedTick) >= durationTicks;
    }

    public void markCompleted(boolean succeeded, long now) {
        this.completed = true;
        this.succeeded = succeeded;
        this.completedTick = now;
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
        return e;
    }
}
