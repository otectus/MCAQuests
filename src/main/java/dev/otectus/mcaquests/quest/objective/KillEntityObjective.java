package dev.otectus.mcaquests.quest.objective;

import dev.otectus.mcaquests.data.StrictCodecs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.EntityTarget;
import net.minecraft.network.chat.Component;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

/** Kill (or optionally pacify/redeem non-lethally) a number of matching entities (spec section 14). */
public record KillEntityObjective(EntityTarget target, int count,
                                  Optional<SourceHint> source,
                                  Optional<Boolean> allowNonLethal,
                                  List<String> excludeEntityTags) implements QuestObjective {

    /**
     * The shape this objective had before {@code source} existed, kept so an add-on that builds
     * one in code still compiles. Adding a record component is a source break for every caller of
     * the canonical constructor, and no source hint means what it has always meant: no marker.
     */
    public KillEntityObjective(EntityTarget target, int count) {
        this(target, count, Optional.empty(), Optional.empty(), List.of());
    }

    /** Shape with {@code source} before {@code allowNonLethal} existed. */
    public KillEntityObjective(EntityTarget target, int count, Optional<SourceHint> source) {
        this(target, count, source, Optional.empty(), List.of());
    }

    /** Shape with {@code allowNonLethal} before {@code excludeEntityTags} existed. */
    public KillEntityObjective(EntityTarget target, int count, Optional<SourceHint> source,
                               Optional<Boolean> allowNonLethal) {
        this(target, count, source, allowNonLethal, List.of());
    }

    public static final Codec<KillEntityObjective> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EntityTarget.MAP_CODEC.forGetter(KillEntityObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(KillEntityObjective::count),
            SourceHint.FIELD.forGetter(KillEntityObjective::source),
            StrictCodecs.strictOptional(Codec.BOOL, "allow_non_lethal").forGetter(KillEntityObjective::allowNonLethal),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "exclude_entity_tags", List.of())
                    .forGetter(KillEntityObjective::excludeEntityTags)
    ).apply(instance, KillEntityObjective::new));

    /** Whether surrender/redemption satisfies this objective in place of a lethal kill. */
    public boolean acceptsNonLethal() {
        return allowNonLethal.orElseGet(MobCompatBridge::nonLethalCountsForEliminationEnabled);
    }

    /** Credits one lethal kill, preventing double-counting of previously pacified MobCompat characters. */
    public boolean creditKill(ObjectiveProgress progress, Entity killed) {
        if (progress.count() >= count || !matches(killed)) {
            return false;
        }
        if (MobCompatBridge.isCharacterActor(killed) || MobCompatBridge.isSurrenderedOrRetaliating(killed)) {
            UUID canonicalUuid = MobCompatBridge.resolvePersistentVillagerUuid(killed);
            if (!MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, killed.getUUID(), null)) {
                return false;
            }
        }
        progress.add(1);
        MobCompatObjectiveDedupe.recordResolution(progress, "kill");
        return true;
    }

    /** Credits one non-lethal surrender or redemption if enabled and not already claimed. */
    public boolean creditNonLethal(ObjectiveProgress progress,
                                   Entity foe,
                                   @Nullable UUID canonicalUuid,
                                   @Nullable UUID actorUuid,
                                   String resolutionKind) {
        if (progress.count() >= count || !acceptsNonLethal() || !matches(foe)) {
            return false;
        }
        if (!MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, actorUuid, null)) {
            return false;
        }
        progress.add(1);
        MobCompatObjectiveDedupe.recordResolution(progress, resolutionKind);
        return true;
    }

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.KILL_ENTITY;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.kill_entity", count, target.describe());
    }

    /**
     * Where the thing this asks for can actually be got, when the pack said.
     *
     * <p>Nothing is inferred. There is no index of where eight prismarine crystals are, and a guess
     * would send the player somewhere confidently wrong — which is worse than sending them nowhere,
     * because they would go. So an objective with no {@code source} draws no marker and the quest
     * text carries the whole instruction, exactly as it always did. See {@link SourceHint}.
     */
    @Override
    public java.util.Optional<dev.otectus.mcaquests.quest.guidance.GuidanceTarget> guidance(
            ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return java.util.Optional.empty();
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        source.ifPresent(hint ->
                hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
        if (excludeEntityTags.stream().anyMatch(String::isBlank)) {
            errors.add("Quest '" + questId + "': objective[" + index + "] exclude_entity_tags has a blank tag.");
        }
    }

    /**
     * A creature this world has never heard of cannot be hunted, so the quest is never offered.
     *
     * <p>Since 1.5.4 an unknown entity id survives the parse ({@link EntityTarget}), which is what
     * makes this check necessary and what makes it enough: the definition loads, the objective says
     * plainly which mod's content is missing, and the pair of answers below keeps such a quest out of
     * the offer pool while suspending — never failing — any copy already accepted.
     */
    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        return target.unresolved().map(id -> CompatRegistry.get().describeMissing(id))
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                        dev.otectus.mcaquests.quest.template.RegistryKind.ENTITY, target.tag()));
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        // A tag bound and empty is as impossible as a missing entity id, and pauses the same way (1.8.1).
        return target.unresolved().map(id -> CompatRegistry.get().describeMissing(id))
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                        dev.otectus.mcaquests.quest.template.RegistryKind.ENTITY, target.tag()));
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    public boolean matches(Entity killed) {
        return target.matches(killed) && countsWith(killed.getTags());
    }

    /**
     * Whether a target carrying these entity tags (the {@code /tag} kind, saved with the entity) counts. A pack uses
     * this to keep a world hunt from being paid by a summoned copy that some other mod or script has marked.
     */
    public boolean countsWith(Set<String> entityTags) {
        return excludeEntityTags.isEmpty() || Collections.disjoint(entityTags, excludeEntityTags);
    }
}
