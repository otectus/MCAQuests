package dev.otectus.mcaquests.quest.objective;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.guidance.GuidanceKind;
import dev.otectus.mcaquests.quest.guidance.GuidanceTarget;
import dev.otectus.mcaquests.quest.target.LocationAnchor;
import dev.otectus.mcaquests.quest.target.VillagerTarget;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Community / social participation objective (festivals, tavern gatherings, family visits, celebrations).
 */
public record SocialActivityObjective(
        String activityTag,
        int count,
        Optional<VillagerTarget> host,
        Optional<LocationAnchor> location) implements QuestObjective {

    public static final MapCodec<SocialActivityObjective> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            StrictCodecs.strictOptional(Codec.STRING, "activity_tag", "gathering").forGetter(SocialActivityObjective::activityTag),
            StrictCodecs.strictOptional(ExtraCodecs.POSITIVE_INT, "count", 1).forGetter(SocialActivityObjective::count),
            StrictCodecs.strictOptional(VillagerTarget.CODEC, "host").forGetter(SocialActivityObjective::host),
            StrictCodecs.strictOptional(LocationAnchor.CODEC, "location").forGetter(SocialActivityObjective::location)
    ).apply(instance, SocialActivityObjective::new));

    @Override
    public QuestObjectiveType<?> type() {
        return ObjectiveTypes.SOCIAL_ACTIVITY;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.objective.social_activity", count, activityTag);
    }

    @Override
    public boolean isEventDriven() {
        return true;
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

    public boolean matchesVillager(Entity villager, ServerPlayer player, ActiveQuest active, ServerLevel level) {
        if (host.isEmpty()) {
            return McaCompat.isMcaVillager(villager);
        }
        return host.get().resolve(player, active, level).map(target -> target.equals(villager)).orElse(false);
    }

    @Override
    public Optional<GuidanceTarget> guidance(ServerPlayer player, ActiveQuest active,
                                             ObjectiveProgress progress, ServerLevel level) {
        if (isSatisfied(player, progress)) {
            return Optional.empty();
        }
        if (location.isPresent()) {
            Optional<GuidanceTarget> anchorTarget = ObjectiveSupport.anchorGuidance(
                    location.get(), player, active, level, 12);
            if (anchorTarget.isPresent()) {
                return anchorTarget;
            }
        }
        if (host.isPresent()) {
            var resolved = host.get().resolve(player, active, level, progress.targetUuid());
            if (resolved.isPresent()) {
                return Optional.of(GuidanceTarget.ofEntity(resolved.get(), GuidanceKind.VILLAGER,
                        McaCompat.getVillagerDisplayName(resolved.get())));
            }
            return ObjectiveSupport.lastKnownWhereabouts(player, active, progress, level);
        }
        return Optional.of(GuidanceTarget.instruction(level.dimension(),
                Component.translatable("mcaquests.guide.social_activity.instruction", activityTag)));
    }

    @Override
    public void validate(ResourceLocation questId, int index, java.util.List<String> errors) {
        if (activityTag.isBlank()) {
            errors.add("Quest '" + questId + "': objective[" + index + "] social_activity requires non-blank activity_tag");
        }
    }
}
