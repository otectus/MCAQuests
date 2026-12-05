package dev.otectus.mcaquests.api.guide;

import dev.otectus.mcaquests.network.NetComponents;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Everything the mod can truthfully say about one objective, for one player, right now (1.9.0).
 *
 * <p>The tracker, the journal, the world marker, the map, a villager's directions and the Action Lens
 * all read this one record, so none of them decides for itself who counts, which item is accepted or
 * whether progress is possible. It answers the six questions a player has: what am I doing
 * ({@link #verb}, {@link #summary}), where ({@link #target}, {@link #role}, {@link #location}), what
 * counts ({@link #counts}), what do I need first ({@link #supplies}, {@link #blockers}), what happened
 * (progress, {@link #execution}) and what can I do if stuck ({@link #instruction}, {@link #hints}).
 *
 * <p>Three statuses are kept apart on purpose: {@link #execution} (can it be worked on),
 * {@link #location} (what is known about where) and {@link #observation} (how fresh the reading is).
 *
 * <p>Declarative only. A guide carries text and typed facts; it never carries a command or a callback,
 * so an add-on's provider cannot put anything executable on the wire.
 *
 * @param key         the objective's stable key within its quest: the authored guidance key when the
 *                    pack gave one, otherwise the type's path and the objective's index
 * @param index       the objective's position in the accepted definition
 * @param summary     the objective as the quest log states it
 * @param current     progress so far, in {@link #unit}
 * @param required    progress needed, in {@link #unit}; zero when the objective has no counter
 * @param instruction the one thing to do next, in a sentence
 * @param counts      what counts and what does not, at most {@link #MAX_LINES} lines
 * @param blockers    why it cannot be advanced or finished right now, when it cannot
 * @param supplies    what is carried, handed over and still owed, for an objective about goods
 * @param people      the people and places it concerns, with how certain each is
 * @param hints       the pack author's own hints, in order
 * @param after       what follows once this step is done, when that is known and may be told
 * @param target      where to go, when a place is known and may be told
 * @param role        what {@link #target} is to the task
 */
public record ObjectiveGuide(String key, int index, GuideVerb verb, Component summary,
                             ExecutionStatus execution, LocationState location,
                             ObservationQuality observation,
                             int current, int required, ProgressUnit unit, ProgressKind kind,
                             Component instruction, List<Component> counts, List<Component> blockers,
                             List<Component> supplies, List<Component> people, List<Component> hints,
                             Optional<Component> after, Optional<GuidanceTarget> target,
                             TargetRole role) {

    /** The most lines any one list carries; the rest are dropped rather than sent. */
    public static final int MAX_LINES = 8;
    /** The longest key the wire carries. */
    public static final int MAX_KEY = 64;

    public ObjectiveGuide {
        key = key == null ? "" : key.length() > MAX_KEY ? key.substring(0, MAX_KEY) : key;
        verb = verb == null ? GuideVerb.DO : verb;
        summary = summary == null ? Component.empty() : summary;
        execution = execution == null ? ExecutionStatus.ACTIONABLE : execution;
        location = location == null ? LocationState.NONE : location;
        observation = observation == null ? ObservationQuality.UNKNOWN : observation;
        current = Math.max(0, current);
        required = Math.max(0, required);
        unit = unit == null ? ProgressUnit.STEPS : unit;
        kind = kind == null ? ProgressKind.ACCUMULATED : kind;
        instruction = instruction == null ? Component.empty() : instruction;
        counts = bounded(counts);
        blockers = bounded(blockers);
        supplies = bounded(supplies);
        people = bounded(people);
        hints = bounded(hints);
        after = after == null ? Optional.empty() : after;
        target = target == null ? Optional.empty() : target;
        role = role == null ? TargetRole.ACTION_TARGET : role;
    }

    private static List<Component> bounded(List<Component> lines) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        return lines.size() > MAX_LINES ? List.copyOf(lines.subList(0, MAX_LINES)) : List.copyOf(lines);
    }

    /** True when this objective is finished. */
    public boolean complete() {
        return execution == ExecutionStatus.COMPLETE;
    }

    /** True when the player can do something about it now. */
    public boolean actionable() {
        return execution == ExecutionStatus.ACTIONABLE || execution == ExecutionStatus.BLOCKED;
    }

    /** True when it has a counter worth drawing. */
    public boolean counted() {
        return required > 0;
    }

    /** A builder seeded from this guide, for a caller that refines one field. */
    public Builder toBuilder() {
        Builder builder = new Builder(key, index).verb(verb).summary(summary).execution(execution)
                .location(location).observation(observation).progress(current, required)
                .unit(unit, kind).instruction(instruction).role(role);
        counts.forEach(builder::counts);
        blockers.forEach(builder::blocker);
        supplies.forEach(builder::supply);
        people.forEach(builder::person);
        hints.forEach(builder::hint);
        after.ifPresent(builder::after);
        target.ifPresent(builder::target);
        return builder;
    }

    public static Builder builder(String key, int index) {
        return new Builder(key, index);
    }

    public static void encode(RegistryFriendlyByteBuf buf, ObjectiveGuide guide) {
        buf.writeUtf(guide.key, MAX_KEY);
        buf.writeVarInt(guide.index);
        buf.writeVarInt(guide.verb.ordinal());
        NetComponents.write(buf, guide.summary);
        buf.writeVarInt(guide.execution.ordinal());
        buf.writeVarInt(guide.location.ordinal());
        buf.writeVarInt(guide.observation.ordinal());
        buf.writeVarInt(guide.current);
        buf.writeVarInt(guide.required);
        buf.writeVarInt(guide.unit.ordinal());
        buf.writeVarInt(guide.kind.ordinal());
        NetComponents.write(buf, guide.instruction);
        writeLines(buf, guide.counts);
        writeLines(buf, guide.blockers);
        writeLines(buf, guide.supplies);
        writeLines(buf, guide.people);
        writeLines(buf, guide.hints);
        buf.writeOptional(guide.after, NetComponents::write);
        buf.writeOptional(guide.target, (b, target) -> GuidanceTarget.encode((RegistryFriendlyByteBuf) b, target));
        buf.writeVarInt(guide.role.ordinal());
    }

    public static ObjectiveGuide decode(RegistryFriendlyByteBuf buf) {
        return new ObjectiveGuide(buf.readUtf(MAX_KEY), buf.readVarInt(),
                GuideVerb.byOrdinal(buf.readVarInt()), NetComponents.read(buf),
                ExecutionStatus.byOrdinal(buf.readVarInt()), LocationState.byOrdinal(buf.readVarInt()),
                ObservationQuality.byOrdinal(buf.readVarInt()), buf.readVarInt(), buf.readVarInt(),
                ProgressUnit.byOrdinal(buf.readVarInt()), ProgressKind.byOrdinal(buf.readVarInt()),
                NetComponents.read(buf), readLines(buf), readLines(buf), readLines(buf), readLines(buf),
                readLines(buf), buf.readOptional(NetComponents::read),
                buf.readOptional(b -> GuidanceTarget.decode((RegistryFriendlyByteBuf) b)), TargetRole.byOrdinal(buf.readVarInt()));
    }

    /** Writes at most {@link #MAX_LINES} lines; the constructor has already cut the list to that. */
    public static void writeLines(RegistryFriendlyByteBuf buf, List<Component> lines) {
        int size = Math.min(lines.size(), MAX_LINES);
        buf.writeVarInt(size);
        for (int i = 0; i < size; i++) {
            NetComponents.write(buf, lines.get(i));
        }
    }

    /** Reads a bounded list, refusing a length no honest sender produces. */
    public static List<Component> readLines(RegistryFriendlyByteBuf buf) {
        int size = buf.readVarInt();
        if (size < 0 || size > MAX_LINES) {
            throw new io.netty.handler.codec.DecoderException("guide line count out of bounds: " + size);
        }
        List<Component> lines = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            lines.add(NetComponents.read(buf));
        }
        return lines;
    }

    /** Assembles a guide. Every setter is optional; an unset field takes the record's safe default. */
    public static final class Builder {

        private final String key;
        private final int index;
        private GuideVerb verb = GuideVerb.DO;
        private Component summary = Component.empty();
        private ExecutionStatus execution = ExecutionStatus.ACTIONABLE;
        private LocationState location = LocationState.NONE;
        private ObservationQuality observation = ObservationQuality.UNKNOWN;
        private int current;
        private int required;
        private ProgressUnit unit = ProgressUnit.STEPS;
        private ProgressKind kind = ProgressKind.ACCUMULATED;
        private Component instruction = Component.empty();
        private final List<Component> counts = new ArrayList<>();
        private final List<Component> blockers = new ArrayList<>();
        private final List<Component> supplies = new ArrayList<>();
        private final List<Component> people = new ArrayList<>();
        private final List<Component> hints = new ArrayList<>();
        private Optional<Component> after = Optional.empty();
        private Optional<GuidanceTarget> target = Optional.empty();
        private TargetRole role = TargetRole.ACTION_TARGET;

        private Builder(String key, int index) {
            this.key = key;
            this.index = index;
        }

        public Builder verb(GuideVerb value) {
            verb = value;
            return this;
        }

        public Builder summary(Component value) {
            summary = value;
            return this;
        }

        public Builder execution(ExecutionStatus value) {
            execution = value;
            return this;
        }

        public Builder location(LocationState value) {
            location = value;
            return this;
        }

        public Builder observation(ObservationQuality value) {
            observation = value;
            return this;
        }

        public Builder progress(int currentValue, int requiredValue) {
            current = currentValue;
            required = requiredValue;
            return this;
        }

        public Builder unit(ProgressUnit unitValue, ProgressKind kindValue) {
            unit = unitValue;
            kind = kindValue;
            return this;
        }

        public Builder instruction(Component value) {
            instruction = value;
            return this;
        }

        /** Adds a "what counts" line. */
        public Builder counts(Component line) {
            counts.add(line);
            return this;
        }

        /** Adds a reason this cannot be advanced or finished right now. */
        public Builder blocker(Component line) {
            blockers.add(line);
            return this;
        }

        /** Adds a line about goods: carried, handed over, still owed. */
        public Builder supply(Component line) {
            supplies.add(line);
            return this;
        }

        /** Adds a line about a person or a place the objective concerns. */
        public Builder person(Component line) {
            people.add(line);
            return this;
        }

        /** Adds one of the pack author's hints. */
        public Builder hint(Component line) {
            hints.add(line);
            return this;
        }

        public Builder after(Component value) {
            after = Optional.ofNullable(value);
            return this;
        }

        public Builder target(GuidanceTarget value) {
            target = Optional.ofNullable(value);
            return this;
        }

        public Builder noTarget() {
            target = Optional.empty();
            return this;
        }

        public Builder role(TargetRole value) {
            role = value;
            return this;
        }

        public Builder clearSupplies() {
            supplies.clear();
            return this;
        }

        public GuideVerb verb() {
            return verb;
        }

        public ExecutionStatus execution() {
            return execution;
        }

        public LocationState location() {
            return location;
        }

        public Optional<GuidanceTarget> target() {
            return target;
        }

        public int current() {
            return current;
        }

        public int required() {
            return required;
        }

        public ObjectiveGuide build() {
            return new ObjectiveGuide(key, index, verb, summary, execution, location, observation,
                    current, required, unit, kind, instruction, counts, blockers, supplies, people,
                    hints, after, target, role);
        }
    }
}
