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
import net.minecraft.core.registries.BuiltInRegistries;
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
 * Redeem calmly surrendered hostile characters into village life using the configured redemption
 * offering. Credited once per atomic redemption transaction from {@code CharacterRedeemedEvent},
 * preserving canonical character UUID identity across actor retirement.
 */
public record RedeemCharacterObjective(
        Optional<EntityTarget> target,
        int count,
        List<String> archetypes,
        Optional<LocationAnchor> near,
        int radius,
        Optional<SourceHint> source) implements QuestObjective {

    public RedeemCharacterObjective {
        archetypes = normalizeList(archetypes);
    }

    public RedeemCharacterObjective(int count, List<String> archetypes) {
        this(Optional.empty(), count, archetypes, Optional.empty(), 48, Optional.empty());
    }

    public static final MapCodec<RedeemCharacterObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(EntityTarget.MAP_CODEC.codec(), "target")
                    .forGetter(RedeemCharacterObjective::target),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1)
                    .forGetter(RedeemCharacterObjective::count),
            StrictCodecs.strictOptional(Codec.STRING.listOf(), "archetypes", List.of())
                    .forGetter(RedeemCharacterObjective::archetypes),
            StrictCodecs.strictOptional(LocationAnchor.CODEC, "near")
                    .forGetter(RedeemCharacterObjective::near),
            StrictCodecs.strictOptional(Codec.intRange(1, 128), "radius", 48)
                    .forGetter(RedeemCharacterObjective::radius),
            SourceHint.FIELD.forGetter(RedeemCharacterObjective::source)
    ).apply(instance, RedeemCharacterObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.REDEEM_CHARACTER;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.redeem_character", count, describeTarget());
    }

    public Component describeTarget() {
        if (target.isPresent()) {
            EntityTarget et = target.get();
            if (et.entity().isPresent() || et.tag().isPresent() || et.unresolved().isPresent()) {
                return et.describe();
            }
        }
        if (!archetypes.isEmpty()) {
            return Component.translatable(MobCompatArchetype.fromId(archetypes.get(0)).defaultRoleKey());
        }
        return Component.translatable("mcaquests.target.mobcompat.surrendered_outlaw");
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
        if (target.isPresent()) {
            Optional<Component> missing = target.get().unresolved()
                    .map(id -> CompatRegistry.get().describeMissing(id))
                    .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unofferable(
                            RegistryKind.ENTITY, target.get().tag()));
            if (missing.isPresent()) {
                return missing;
            }
        }
        return near.flatMap(anchor -> anchor.unofferableReason(context));
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active,
                                                 ObjectiveProgress progress, ServerLevel level) {
        if (!MobCompatBridge.isSurrenderIntegrationAvailable()) {
            return Optional.of(Component.translatable("mcaquests.objective.unavailable.mobcompat_surrender"));
        }
        if (target.isPresent()) {
            return target.get().unresolved()
                    .map(id -> CompatRegistry.get().describeMissing(id))
                    .or(() -> dev.otectus.mcaquests.quest.target.TagAvailability.unavailable(
                            RegistryKind.ENTITY, target.get().tag()));
        }
        return Optional.empty();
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

    public boolean matches(@Nullable LivingEntity formerActor, String formerAdapter, String formerActorType) {
        if (target.isPresent()) {
            EntityTarget et = target.get();
            if (et.isUnresolved()) {
                return false;
            }
            if (et.entity().isPresent() || et.tag().isPresent()) {
                if (formerActor != null) {
                    if (!et.matches(formerActor)) {
                        return false;
                    }
                } else if (et.entity().isPresent()) {
                    ResourceLocation expectedKey = BuiltInRegistries.ENTITY_TYPE.getKey(et.entity().get());
                    if (!String.valueOf(expectedKey).equalsIgnoreCase(formerActorType)) {
                        return false;
                    }
                } else {
                    return false;
                }
            }
        }
        if (!archetypes.isEmpty()) {
            MobCompatArchetype arch = MobCompatArchetype.classify(formerAdapter, formerActorType, "hostile");
            return containsIgnoreCase(archetypes, arch.id());
        }
        return true;
    }

    /**
     * Attempts to credit one redemption transaction onto {@code progress}, deduplicating by
     * {@code canonicalUuid}, {@code formerActorUuid}, and {@code transactionId} and locking
     * single-target objectives onto {@code canonicalUuid}.
     */
    public boolean creditRedemption(ServerPlayer player,
                                    ActiveQuest active,
                                    ObjectiveProgress progress,
                                    @Nullable LivingEntity formerActor,
                                    LivingEntity redeemedPerson,
                                    UUID canonicalUuid,
                                    @Nullable UUID formerActorUuid,
                                    String formerAdapter,
                                    String formerActorType,
                                    @Nullable UUID transactionId) {
        if (progress.count() >= count || !matches(formerActor, formerAdapter, formerActorType)) {
            return false;
        }
        if (near.isPresent()) {
            LocationAnchor.Binding binding = near.get().binding(player, active);
            if (!binding.isBound()) {
                return false;
            }
            ObjectiveArea.Evaluation eval = ObjectiveArea.of(near.get().type(), binding.location().get(), radius)
                    .evaluatePoint(redeemedPerson.level().dimension().location(),
                            redeemedPerson.getX(), redeemedPerson.getY(), redeemedPerson.getZ());
            if (eval.verdict() != ObjectiveArea.Verdict.INSIDE) {
                return false;
            }
        }
        if (!MobCompatObjectiveDedupe.tryClaim(progress, canonicalUuid, formerActorUuid, transactionId)) {
            return false;
        }
        if (progress.targetUuid() == null && count == 1) {
            progress.setTargetUuid(canonicalUuid);
        }
        progress.add(1);
        MobCompatObjectiveDedupe.recordResolution(progress, "redeem");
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
