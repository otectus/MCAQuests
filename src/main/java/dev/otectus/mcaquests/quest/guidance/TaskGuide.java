package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.network.NetComponents;
import dev.otectus.mcaquests.api.guide.ExecutionStatus;
import dev.otectus.mcaquests.api.guide.GuideVerb;
import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.api.guide.ObjectiveGuide;
import dev.otectus.mcaquests.api.guide.ProgressKind;
import dev.otectus.mcaquests.api.guide.ProgressUnit;
import dev.otectus.mcaquests.api.guide.TargetRole;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * The next action for one of a player's tasks: a quest they hold, or a village project they follow.
 *
 * <p>This is what {@link GuidanceSnapshot} carries for <em>every</em> task, whether or not it has a
 * place to point at. Before 1.9.0 a quest with no destination was simply absent from the snapshot, so
 * "search still running", "nothing authored", "person not loaded" and "no known route" all looked the
 * same from the client: a row with nothing under it. Here each of them is a task with an action line,
 * a status and, when one may be told, a place.
 *
 * <p>Deliberately a summary. The full per-objective detail (what counts, supplies, people, hints) is
 * sent only for the task a player has open ({@code GuideDetailS2CPacket}), so a player allowed a
 * thousand active quests is not sent a thousand detail pages every second.
 *
 * @param instanceKey  the task's identity: an accepted quest copy's log key, or a project's instance
 *                     key. Two copies of one quest, and two villages running one project, differ here
 * @param id           the quest or project definition
 * @param villagerUuid the quest's giver, or {@link #NO_VILLAGER} for a project
 * @param objectiveKey the stable key of the objective this action is about; empty for a hand-in or a
 *                     whole-task state such as a pause
 * @param objectiveIndex that objective's index, or -1
 * @param action       the next action, in a sentence: "Gather 4 more Bread"
 * @param detail       one more line when it helps: the reason, the rule, or what is in the way
 * @param after        what follows, when it is known and may be told: "Afterward: deliver to Rowan"
 * @param ready        every objective is done and the task is waiting to be handed in
 * @param reason       under recommendations, why this task was picked; empty otherwise
 */
public record TaskGuide(Kind kind, String instanceKey, ResourceLocation id, UUID villagerUuid,
                        Component title, String objectiveKey, int objectiveIndex, GuideVerb verb,
                        ExecutionStatus execution, LocationState location, Component action,
                        Optional<Component> detail, Optional<Component> after,
                        int current, int required, ProgressUnit unit, ProgressKind progressKind,
                        Optional<GuidanceTarget> target, TargetRole role, boolean ready,
                        Optional<Component> reason) {

    /** What sort of task a guide is about. On the wire by ordinal; append only. */
    public enum Kind {
        QUEST, PROJECT;

        private static final Kind[] VALUES = values();

        static Kind byOrdinal(int ordinal) {
            return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : QUEST;
        }
    }

    /** The giver slot of a task that has none. */
    public static final UUID NO_VILLAGER = new UUID(0L, 0L);
    private static final int MAX_KEY = 256;

    public TaskGuide {
        instanceKey = instanceKey == null ? "" : instanceKey;
        villagerUuid = villagerUuid == null ? NO_VILLAGER : villagerUuid;
        title = title == null ? Component.empty() : title;
        objectiveKey = objectiveKey == null ? "" : objectiveKey;
        verb = verb == null ? GuideVerb.DO : verb;
        execution = execution == null ? ExecutionStatus.ACTIONABLE : execution;
        location = location == null ? LocationState.NONE : location;
        action = action == null ? Component.empty() : action;
        detail = detail == null ? Optional.empty() : detail;
        after = after == null ? Optional.empty() : after;
        current = Math.max(0, current);
        required = Math.max(0, required);
        unit = unit == null ? ProgressUnit.STEPS : unit;
        progressKind = progressKind == null ? ProgressKind.ACCUMULATED : progressKind;
        target = target == null ? Optional.empty() : target;
        role = role == null ? TargetRole.ACTION_TARGET : role;
        reason = reason == null ? Optional.empty() : reason;
    }

    /** The summary of {@code guide}, the objective a task's next action turned out to be. */
    public static TaskGuide of(Kind kind, String instanceKey, ResourceLocation id, UUID villagerUuid,
                               Component title, ObjectiveGuide guide) {
        Optional<Component> detail = !guide.blockers().isEmpty() ? Optional.of(guide.blockers().get(0))
                : !guide.supplies().isEmpty() ? Optional.of(guide.supplies().get(0))
                : Optional.empty();
        return new TaskGuide(kind, instanceKey, id, villagerUuid, title, guide.key(), guide.index(),
                guide.verb(), guide.execution(), guide.location(), guide.instruction(), detail,
                guide.after(), guide.current(), guide.required(), guide.unit(), guide.kind(),
                guide.target(), guide.role(), false, Optional.empty());
    }

    /** A task-level state with no objective behind it: paused, ready to hand in, closing itself. */
    public static TaskGuide state(Kind kind, String instanceKey, ResourceLocation id, UUID villagerUuid,
                                  Component title, GuideVerb verb, ExecutionStatus execution,
                                  LocationState location, Component action, Optional<Component> detail,
                                  Optional<GuidanceTarget> target, boolean ready) {
        return new TaskGuide(kind, instanceKey, id, villagerUuid, title, "", -1, verb, execution,
                location, action, detail, Optional.empty(), 0, 0, ProgressUnit.STEPS, ProgressKind.ONCE,
                target, TargetRole.ACTION_TARGET, ready, Optional.empty());
    }

    /** The same task with no place attached, which is what guidance off and a withheld place send. */
    public TaskGuide withoutTarget() {
        return target.isEmpty() ? this : new TaskGuide(kind, instanceKey, id, villagerUuid, title,
                objectiveKey, objectiveIndex, verb, execution, location, action, detail, after, current,
                required, unit, progressKind, Optional.empty(), role, ready, reason);
    }

    /** The same task, saying why recommendations picked it. */
    public TaskGuide withReason(Component why) {
        return new TaskGuide(kind, instanceKey, id, villagerUuid, title, objectiveKey, objectiveIndex,
                verb, execution, location, action, detail, after, current, required, unit, progressKind,
                target, role, ready, Optional.ofNullable(why));
    }

    /** True when the player can usefully act on this now. */
    public boolean actionable() {
        return execution == ExecutionStatus.ACTIONABLE || execution == ExecutionStatus.BLOCKED;
    }

    /** True when there is a place a surface may draw: a target that is not a bare instruction. */
    public boolean drawable() {
        return target.isPresent() && target.get().kind() != GuidanceKind.INSTRUCTION;
    }

    /** This task's place as the record the marker, the map and the atlas read, when it has one. */
    public Optional<ActiveGuidance> spatial() {
        return target.map(place -> new ActiveGuidance(id, villagerUuid, place, instanceKey, objectiveKey,
                verb, role, kind));
    }

    public static void encode(RegistryFriendlyByteBuf buf, TaskGuide guide) {
        buf.writeVarInt(guide.kind.ordinal());
        buf.writeUtf(guide.instanceKey, MAX_KEY);
        buf.writeResourceLocation(guide.id);
        buf.writeUUID(guide.villagerUuid);
        NetComponents.write(buf, guide.title);
        buf.writeUtf(guide.objectiveKey, ObjectiveGuide.MAX_KEY);
        buf.writeVarInt(guide.objectiveIndex + 1);
        buf.writeVarInt(guide.verb.ordinal());
        buf.writeVarInt(guide.execution.ordinal());
        buf.writeVarInt(guide.location.ordinal());
        NetComponents.write(buf, guide.action);
        buf.writeOptional(guide.detail, NetComponents::write);
        buf.writeOptional(guide.after, NetComponents::write);
        buf.writeVarInt(guide.current);
        buf.writeVarInt(guide.required);
        buf.writeVarInt(guide.unit.ordinal());
        buf.writeVarInt(guide.progressKind.ordinal());
        buf.writeOptional(guide.target, (b, target) -> GuidanceTarget.encode((RegistryFriendlyByteBuf) b, target));
        buf.writeVarInt(guide.role.ordinal());
        buf.writeBoolean(guide.ready);
        buf.writeOptional(guide.reason, NetComponents::write);
    }

    public static TaskGuide decode(RegistryFriendlyByteBuf buf) {
        return new TaskGuide(Kind.byOrdinal(buf.readVarInt()), buf.readUtf(MAX_KEY),
                buf.readResourceLocation(), buf.readUUID(), NetComponents.read(buf),
                buf.readUtf(ObjectiveGuide.MAX_KEY), buf.readVarInt() - 1,
                GuideVerb.byOrdinal(buf.readVarInt()), ExecutionStatus.byOrdinal(buf.readVarInt()),
                LocationState.byOrdinal(buf.readVarInt()), NetComponents.read(buf),
                buf.readOptional(NetComponents::read),
                buf.readOptional(NetComponents::read), buf.readVarInt(), buf.readVarInt(),
                ProgressUnit.byOrdinal(buf.readVarInt()), ProgressKind.byOrdinal(buf.readVarInt()),
                buf.readOptional(b -> GuidanceTarget.decode((RegistryFriendlyByteBuf) b)), TargetRole.byOrdinal(buf.readVarInt()),
                buf.readBoolean(), buf.readOptional(NetComponents::read));
    }
}
