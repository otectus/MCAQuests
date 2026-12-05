package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.condition.QuestContext;
import dev.otectus.mcaquests.quest.target.TownsteadTargetResolver;
import dev.otectus.mcaquests.quest.townstead.TownsteadEventFact;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Complete when villagers have held enough conversations <em>with each other</em> after the quest was accepted
 * (1.8.2).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_villager_conversation", "target": "village_any", "count": 5 }
 * }</pre>
 *
 * <p>Counted from Townstead's report that two villagers finished a conversation, optionally narrowed by its
 * {@code topic} and {@code outcome}. It is never a player's conversation: talking to a villager is
 * {@code talk_to_profession}'s, credited through MCA: Quests' own conversation service, and no ambient chatter
 * between villagers can satisfy it. {@code village_any} counts a conversation when at least one side lives in the
 * village the quest was accepted in; any other target binds one villager at acceptance, who must take part.
 */
public record TownsteadVillagerConversationObjective(TownsteadTarget target, Optional<ResourceLocation> topic,
                                                     Optional<String> outcome, int count)
        implements TownsteadEventObjective {

    private static final MapCodec<TownsteadVillagerConversationObjective> BASE = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    StrictCodecs.strictOptional(TownsteadTarget.CODEC, "target", TownsteadTarget.VILLAGE_ANY)
                            .forGetter(TownsteadVillagerConversationObjective::target),
                    StrictCodecs.strictOptional(ResourceLocation.CODEC, "topic")
                            .forGetter(TownsteadVillagerConversationObjective::topic),
                    StrictCodecs.strictOptional(Codec.STRING, "outcome")
                            .forGetter(TownsteadVillagerConversationObjective::outcome),
                    ExtraCodecs.POSITIVE_INT.fieldOf("count").forGetter(TownsteadVillagerConversationObjective::count)
            ).apply(instance, TownsteadVillagerConversationObjective::new));

    public static final Codec<TownsteadVillagerConversationObjective> CODEC = BASE.flatXmap(o -> o.target() == TownsteadTarget.RECIPIENT
            ? DataResult.<TownsteadVillagerConversationObjective>error(
                    () -> "townstead_villager_conversation 'target' cannot be 'recipient'")
            : DataResult.success(o), DataResult::success).codec();

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.TOWNSTEAD_VILLAGER_CONVERSATION;
    }

    @Override
    public Set<TownsteadCapability> requiredCapabilities() {
        return Set.of(TownsteadCapability.OBSERVE_CONVERSATIONS);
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
        if (!(fact instanceof TownsteadEventFact.Conversation talk) || progress.count() >= count) {
            return false;
        }
        if (topic.isPresent() && !topic.get().equals(talk.topic())) {
            return false;
        }
        if (outcome.isPresent() && !outcome.get().toLowerCase(Locale.ROOT).equals(talk.outcome().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (target == TownsteadTarget.VILLAGE_ANY) {
            Optional<TownsteadVillageRef> village = TownsteadVillageRef.accepted(active);
            if (village.isEmpty()) {
                return false;
            }
            boolean resident = (talk.initiatorVillage().isPresent()
                    && village.get().is(talk.dimension(), talk.initiatorVillage().getAsInt()))
                    || (talk.responderVillage().isPresent()
                    && village.get().is(talk.dimension(), talk.responderVillage().getAsInt()));
            if (!resident) {
                return false;
            }
        } else {
            UUID bound = progress.targetUuid();
            if (bound == null && player.level() instanceof ServerLevel level) {
                freezeBaseline(player, active, progress, level);
                bound = progress.targetUuid();
            }
            if (bound == null || !talk.involves(bound)) {
                return false;
            }
        }
        progress.add(1);
        return true;
    }

    @Override
    public boolean isTriviallySatisfied(QuestContext context) {
        return false;
    }

    @Override
    public Component describe() {
        return Component.translatable(target == TownsteadTarget.VILLAGE_ANY
                ? "mcaquests.objective.townstead_villager_conversation.village"
                : "mcaquests.objective.townstead_villager_conversation.villager", count);
    }
}
