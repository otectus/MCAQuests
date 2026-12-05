package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Complete when villagers have enjoyed enough hangout visits after the quest was accepted (1.8.2).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_hangout_visit", "target": "village_any", "venue": "townstead:tavern", "count": 3 }
 * }</pre>
 *
 * <p>Counted from Townstead's report that a visit <em>ended successfully</em>. Setting out is not visiting, and a
 * visit cut short is not one either: only {@code success} counts. A visit is identified by Townstead's own visit
 * id and counted once, so a report delivered twice cannot count twice.
 *
 * <p>{@code target} {@code village_any} counts any resident of the village the quest was accepted in -- placed by
 * MCA's residency when the visitor is loaded, by Townstead's resident register when not, and never by loading a
 * chunk; any other target binds one villager at acceptance. {@code venue} narrows it to one venue type.
 */
public record TownsteadHangoutVisitObjective(TownsteadTarget target, Optional<ResourceLocation> venue, int count)
        implements TownsteadEventObjective {

    /** {@code progress.extra()}: visit ids already counted, newest last, bounded. */
    static final String K_VISITS = "townstead_hangout_visits";
    static final int MAX_REMEMBERED = 64;

    private static final MapCodec<TownsteadHangoutVisitObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(TownsteadTarget.CODEC, "target", TownsteadTarget.VILLAGE_ANY)
                            .forGetter(TownsteadHangoutVisitObjective::target),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "venue")
                            .forGetter(TownsteadHangoutVisitObjective::venue),
                    ExtraCodecs.POSITIVE_INT.fieldOf("count").forGetter(TownsteadHangoutVisitObjective::count)
            ).apply(instance, TownsteadHangoutVisitObjective::new));

    public static final Codec<TownsteadHangoutVisitObjective> CODEC = BASE.flatXmap(o -> o.target() == TownsteadTarget.RECIPIENT
            ? DataResult.<TownsteadHangoutVisitObjective>error(() -> "townstead_hangout_visit 'target' cannot be 'recipient'")
            : DataResult.success(o), DataResult::success).codec();

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_HANGOUT_VISIT;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.READ_HANGOUTS);
    }

    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.HANGOUTS);
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(count, progress.count());
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public void freezeBaseline(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress, ServerLevel level) {
        if (target != TownsteadTarget.VILLAGE_ANY && progress.targetUuid() == null) {
            TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level)
                    .ifPresent(villager -> progress.setTargetUuid(villager.getUUID()));
        }
    }

    @Override
    public Optional<Entity> townsteadSubject(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                             ServerLevel level) {
        return target == TownsteadTarget.VILLAGE_ANY ? Optional.empty()
                : TownsteadTargetResolver.resolveForObjective(target, player, active, progress, level);
    }

    @Override
    public Optional<Component> unavailableReason(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                                 ServerLevel level) {
        Optional<Component> base = TownsteadEventObjective.super.unavailableReason(player, active, progress, level);
        if (base.isPresent()) {
            return base;
        }
        if (target == TownsteadTarget.VILLAGE_ANY && TownsteadVillageRef.accepted(active).isEmpty()) {
            return Optional.of(Component.translatable("mcaquests.objective.townstead.village_unknown"));
        }
        return Optional.empty();
    }

    @Override
    public boolean onTownsteadEvent(ServerPlayer player, ActiveQuest active, ObjectiveProgress progress,
                                    TownsteadEventFact fact) {
        if (!(fact instanceof TownsteadEventFact.Hangout hangout) || !hangout.success() || progress.count() >= count) {
            return false;
        }
        if (venue.isPresent() && !venue.get().equals(hangout.visit().venue())) {
            return false;
        }
        if (target == TownsteadTarget.VILLAGE_ANY) {
            Optional<TownsteadVillageRef> village = TownsteadVillageRef.accepted(active);
            if (village.isEmpty() || hangout.homeVillage().isEmpty()
                    || !village.get().is(hangout.dimension(), hangout.homeVillage().getAsInt())) {
                return false;
            }
        } else {
            UUID bound = progress.targetUuid();
            if (bound == null && player.level() instanceof ServerLevel level) {
                freezeBaseline(player, active, progress, level);
                bound = progress.targetUuid();
            }
            if (bound == null || !bound.equals(hangout.visitor())) {
                return false;
            }
        }
        // Each visit once, whichever way its end was reported.
        String visitId = hangout.visit().visitId().toString();
        ListTag seen = progress.extra().getList(K_VISITS, Tag.TAG_STRING);
        for (int i = 0; i < seen.size(); i++) {
            if (seen.getString(i).equals(visitId)) {
                return false;
            }
        }
        seen.add(StringTag.valueOf(visitId));
        while (seen.size() > MAX_REMEMBERED) {
            seen.remove(0);
        }
        progress.extra().put(K_VISITS, seen);
        progress.add(1);
        return true;
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false;
    }

    @Override
    public Component describe() {
        Component where = venue.<Component>map(id -> Component.translatableWithFallback(
                        "townstead.hangout.venue." + id.getNamespace() + "." + id.getPath(), id.getPath().replace('_', ' ')))
                .orElseGet(() -> Component.translatable("mcaquests.objective.townstead_hangout.any_venue"));
        return Component.translatable(target == TownsteadTarget.VILLAGE_ANY
                        ? "mcaquests.objective.townstead_hangout_visit.village"
                        : "mcaquests.objective.townstead_hangout_visit.villager",
                count, where);
    }
}
