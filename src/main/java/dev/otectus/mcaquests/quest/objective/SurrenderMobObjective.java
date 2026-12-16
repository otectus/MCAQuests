package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.CompatRegistry;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatArchetype;
import dev.otectus.mcaquests.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.EntityTarget;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.ObjectiveArea;
import dev.otectus.mcaquests.quest.target.SourceHint;
import dev.otectus.mcaquests.quest.template.RegistryKind;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Force matching hostile characters bridged by {@code mcamobcompat} to enter calm surrender
 * through combat pressure (disarming blow or low-health yield). Credited once per character
 * from {@code CharacterSurrenderedEvent} when {@code initialSurrender == true} and attributed
 * to the acting player.
 */
public record SurrenderMobObjective(
        EntityTarget target,
        int count,
        List<String> archetypes,
        Optional<LocationAnchor> near,
        int radius,
        Optional<SourceHint> source) implements QuestObjective {

    public SurrenderMobObjective {
        archetypes = normalizeList(archetypes);
    }

    public SurrenderMobObjective(EntityTarget target, int count) {
        this(target, count, List.of(), Optional.empty(), 32, Optional.empty());
    }

    public static final MapCodec<SurrenderMobObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            EntityTarget.MAP_CODEC.forGetter(SurrenderMobObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(SurrenderMobObjective::count),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "archetypes", List.of())
                    .forGetter(SurrenderMobObjective::archetypes),
            StrictCodecs.strictOptional(LocationAnchor.CODEC, "near").forGetter(SurrenderMobObjective::near),
            StrictCodecs.strictOptional(Codec.intRange(1, 128), "radius", 32).forGetter(SurrenderMobObjective::radius),
            SourceHint.FIELD.forGetter(SurrenderMobObjective::source)
    ).apply(instance, SurrenderMobObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.SURRENDER_MOB;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.surrender_mob", count, describeTarget());
    }

    public Component describeTarget() {
        if (target.entity().isPresent() || target.tag().isPresent() || target.unresolved().isPresent()) {
            return target.describe();
        }
        if (!archetypes.isEmpty()) {
            return Component.translatable(MobCompatArchetype.fromId(archetypes.get(0)).defaultRoleKey());
        }
        return Component.translatable("mcaquests.target.mobcompat.hostile_outlaw");
    }

    @Override
    public Optional<GuidanceTarget> guidance(ServerPlayer player, ActiveQuest active,
                                             ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        if (near.isPresent()) {
            return ObjectiveSupport.anchorGuidance(near.get(), player, active, level, radius);
        }
        return source.flatMap(hint -> hint.guidance(player, active, progress, level));
    }

    @Override
    public void validate(ResourceLocation questId, int index, List<String> errors) {
        near.ifPresent(anchor -> anchor.validate("Quest '" + questId + "': objective[" + index + "] near", errors));
        source.ifPresent(hint -> hint.validate("Quest '" + questId + "': objective[" + index + "]", errors));
    }

    @Override
    public Optional<Component> unofferableReason(QuestContext context) {
        if (!MobCompatBridge.isSurrenderIntegrationAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.unavailable.mobcompat_surrender"));
        }
        return target.unresolved().map(id -> CompatRegistry.get().describeMissing(id))
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                        RegistryKind.ENTITY, target.tag()))
                .or(() -> near.flatMap(anchor -> anchor.unofferableReason(context)));
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        if (!MobCompatBridge.isSurrenderIntegrationAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.unavailable.mobcompat_surrender"));
        }
        return target.unresolved().map(id -> CompatRegistry.get().describeMissing(id))
                .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                        RegistryKind.ENTITY, target.tag()));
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

    public boolean matches(LivingEntity actor, String adapter, String actorType) {
        if (target.isUnresolved()) {
            return false;
        }
        boolean hasEntityOrTag = target.entity().isPresent() || target.tag().isPresent();
        if (hasEntityOrTag && !target.matches(actor)) {
            return false;
        }
        if (!archetypes.isEmpty()) {
            MobCompatArchetype arch = MobCompatArchetype.classify(adapter, actorType, "hostile");
            return containsIgnoreCase(archetypes, arch.id());
        }
        return hasEntityOrTag || !adapter.isBlank() || !actorType.isBlank();
    }

    /**
     * Attempts to credit one calm surrender onto {@code progress}, validating area constraints
     * and claiming both {@code canonicalUuid} and {@code actor.getUUID()} to prevent replays.
     */
    public boolean creditSurrender(ServerPlayer player,
                                   ActiveQuest active,
                                   ObjectiveProgress progress,
                                   LivingEntity actor,
                                   @Nullable UUID canonicalUuid,
                                   String adapter,
                                   String actorType) {
        if (progress.count() >= count || !matches(actor, adapter, actorType)) {
            return false;
        }
        if (near.isPresent()) {
            LocationAnchor.Binding binding = near.get().binding(player, active);
            if (!binding.isBound()) {
                return false;
            }
            ObjectiveArea.Evaluation eval = ObjectiveArea.of(near.get().type(), binding.location().get(), radius)
                    .evaluatePoint(actor.level().dimension().location(), actor.getX(), actor.getY(), actor.getZ());
            if (eval.verdict() != ObjectiveArea.Verdict.INSIDE) {
                return false;
            }
        }
        if (!MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, actor.getUUID(), null)) {
            return false;
        }
        progress.add(1);
        MobCompatObjectiveDedupe.recordResolution(progress, "surrender");
        return true;
    }

    private static List<String> normalizeList(@Nullable List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return input.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    private static boolean containsIgnoreCase(List<String> list, @Nullable String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String norm = value.trim().toLowerCase(Locale.ROOT);
        for (String item : list) {
            if (item.equals(norm)) {
                return true;
            }
        }
        return false;
    }
}
