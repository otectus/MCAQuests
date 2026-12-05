package dev.otectus.mcaquests.quest.guidance;

import dev.otectus.mcaquests.api.guide.LocationState;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.DisplayNames;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.TurnInMode;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.KnownPlaces;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Who a finished quest can be handed to, and where they are (1.9.0).
 *
 * <p>The answer comes from {@link QuestManager#canTurnInAt}, the predicate the hand-in itself uses, for
 * every turn-in mode. Before 1.9.0 guidance searched nearby villagers only for {@code any_villager};
 * for every other mode it asked whether the <em>original giver</em> was loaded and acceptable, so a
 * {@code specified_profession} quest standing next to three villagers who could take it, a
 * {@code same_profession} quest whose giver was at home in another village, and an
 * {@code original_giver} quest allowed to fall back to a colleague were all told nothing.
 *
 * <p>A candidate is a villager the hand-in will accept. When none is loaded, the giver's last recorded
 * position is offered as exactly that, a last-known place; and when there is no record either, the
 * answer is a sentence naming who can take it, with no place at all.
 */
public final class TurnInCandidates {

    /** How far to look for somebody who can take a hand-in. */
    static final double RADIUS = 48.0D;
    private static final int LAST_KNOWN_ARRIVE_RADIUS = 16;

    private TurnInCandidates() {
    }

    /**
     * Where a hand-in can happen.
     *
     * @param villager the loaded villager to walk to, when there is one
     * @param who      who can take it, in words, for a sentence
     */
    public record HandIn(Optional<LivingEntity> villager, Optional<GuidanceTarget> target,
                         LocationState location, Component who, boolean originalGiver) {
    }

    /** Where {@code active} can be handed in right now. Meaningless for a self-completing quest. */
    public static HandIn locate(ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                ServerLevel level, @Nullable KnownPlaces known) {
        Component who = who(active, def);
        Entity giver = level.getEntity(active.villagerUuid());
        if (def.turnIn().mode() == TurnInMode.ORIGINAL_GIVER) {
            if (giver instanceof LivingEntity living && living.isAlive()
                    && QuestManager.canTurnInAt(active, def, living)) {
                return new HandIn(Optional.of(living), Optional.of(GuidanceTarget.ofEntity(living,
                        GuidanceKind.VILLAGER, active.villagerName())), LocationState.LIVE,
                        active.villagerName(), true);
            }
            Optional<LivingEntity> other = nearest(player, active, def, level);
            if (other.isPresent()) {
                LivingEntity villager = other.get();
                Component name = McaCompat.getVillagerDisplayName(villager);
                return new HandIn(other, Optional.of(GuidanceTarget.ofEntity(villager, GuidanceKind.VILLAGER,
                        name)), LocationState.LIVE, name, false);
            }
        } else {
            Optional<LivingEntity> other = nearest(player, active, def, level);
            if (other.isPresent()) {
                LivingEntity villager = other.get();
                boolean isOriginal = villager.getUUID().equals(active.villagerUuid());
                Component name = isOriginal ? active.villagerName() : McaCompat.getVillagerDisplayName(villager);
                return new HandIn(other, Optional.of(GuidanceTarget.ofEntity(villager, GuidanceKind.VILLAGER,
                        name)), LocationState.LIVE, name, isOriginal);
            }
            if (giver instanceof LivingEntity living && living.isAlive()
                    && QuestManager.canTurnInAt(active, def, living)) {
                return new HandIn(Optional.of(living), Optional.of(GuidanceTarget.ofEntity(living,
                        GuidanceKind.VILLAGER, active.villagerName())), LocationState.LIVE,
                        active.villagerName(), true);
            }
        }
        // Nobody loaded can take it. Where the giver was last read is the best lead, and it is
        // labelled as a last-known place, never as where they are.
        if (known != null && giverCanTakeIt(def)) {
            Optional<KnownPlaces.Person> seen = known.person(active.villagerUuid());
            if (seen.isPresent()) {
                KnownPlaces.Person person = seen.get();
                ResourceKey<net.minecraft.world.level.Level> dimension =
                        ResourceKey.create(Registries.DIMENSION, person.dimension());
                GuidanceTarget target = GuidanceTarget.ofPos(person.pos(), dimension, GuidanceKind.VILLAGER,
                        active.villagerName(), LAST_KNOWN_ARRIVE_RADIUS, false).asLastKnown();
                return new HandIn(Optional.empty(), Optional.of(target), LocationState.LAST_KNOWN, who, true);
            }
        }
        return new HandIn(Optional.empty(), Optional.empty(), LocationState.UNKNOWN, who, false);
    }

    /** The nearest loaded villager, within {@link #RADIUS}, the hand-in will accept. */
    static Optional<LivingEntity> nearest(ServerPlayer player, ActiveQuest active, QuestDefinition def,
                                          ServerLevel level) {
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(RADIUS),
                entity -> entity.isAlive() && McaCompat.isMcaVillager(entity)
                        && QuestManager.canTurnInAt(active, def, entity));
        return candidates.stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)));
    }

    /** Whether the original giver is somebody this quest can be handed to at all. */
    private static boolean giverCanTakeIt(QuestDefinition def) {
        TurnInMode mode = def.turnIn().mode();
        return mode == TurnInMode.ORIGINAL_GIVER || mode == TurnInMode.SAME_PROFESSION
                || mode == TurnInMode.ANY_VILLAGER;
    }

    /** Who can take the hand-in, as a phrase: a name, a profession, or anybody. */
    public static Component who(ActiveQuest active, QuestDefinition def) {
        return switch (def.turnIn().mode()) {
            case ANY_VILLAGER -> Component.translatable("mcaquests.guidance.turnin.any_villager");
            case SPECIFIED_PROFESSION -> professions(def.turnIn().professions());
            case SAME_PROFESSION -> active.villagerProfession() == null ? active.villagerName()
                    : Component.translatable("mcaquests.guide.turnin.same_profession", active.villagerName(),
                    DisplayNames.name(active.villagerProfession()));
            default -> active.villagerName();
        };
    }

    private static Component professions(List<ResourceLocation> professions) {
        MutableComponent list = Component.empty();
        for (int i = 0; i < professions.size(); i++) {
            if (i > 0) {
                list.append(Component.literal(", "));
            }
            list.append(DisplayNames.name(professions.get(i)));
        }
        return Component.translatable("mcaquests.guide.turnin.any_of", list);
    }
}
