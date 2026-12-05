package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.compat.TownsteadBridge;
import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadFeatureAvailability;
import dev.otectus.mcaquests.compat.TownsteadMutationResult;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.quest.TownsteadCareers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.Set;

/**
 * Awards Townstead career experience to the <em>player</em> who completed the quest (1.8.2).
 *
 * <pre>{@code
 * { "type": "mcaquests:townstead_player_career_xp", "career": "minecraft:farmer", "amount": 40 }
 * }</pre>
 *
 * <p>Townstead keeps one career profile shape for villagers and players, and its experience award accepts
 * either; this is the only Townstead mutation MCA: Quests extends to players. Needs, skills and reactions stay
 * villager-only, because Townstead's need writes require an MCA villager.
 *
 * <p>The daily cap applies, as it does to villager experience, unless the pack asks to skip it <em>and</em> the
 * server allows uncapped experience ({@code compat.townstead.allowUncappedProfessionXp}).
 */
public record TownsteadPlayerCareerXpReward(String career, int amount, boolean respectDailyCap) implements TownsteadReward {

    public static final MapCodec<TownsteadPlayerCareerXpReward> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Codec.STRING.fieldOf("career").forGetter(TownsteadPlayerCareerXpReward::career),
                    ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(TownsteadPlayerCareerXpReward::amount),
                    StrictCodecs.strictOptional(Codec.BOOL, "respect_daily_cap", true)
                            .forGetter(TownsteadPlayerCareerXpReward::respectDailyCap)
            ).apply(instance, TownsteadPlayerCareerXpReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.TOWNSTEAD_PLAYER_CAREER_XP;
    }

    /** Not a villager selector at all: the subject is always the player being paid. */
    @Override
    public TownsteadTarget target() {
        return TownsteadTarget.GIVER;
    }

    @Override
    public TownsteadCapability capability() {
        return TownsteadCapability.AWARD_PROFESSION_XP;
    }

    @Override
    public boolean enabledByConfig() {
        return McaQuestsConfig.COMMON.townsteadProfessionXpRewardsEnabled.get();
    }

    @Override
    public Set<String> requiredSystems() {
        return Set.of(TownsteadFeatureAvailability.CAREERS);
    }

    @Override
    public Optional<Entity> resolveTarget(ServerPlayer player, @Nullable Entity villager) {
        return Optional.of(player);
    }

    @Override
    public boolean canApply(ServerPlayer player, @Nullable Entity villager) {
        return TownsteadReward.super.canApply(player, villager)
                && TownsteadBridge.Holder.get().has(TownsteadCapability.READ_CAREERS);
    }

    @Override
    public TownsteadMutationResult apply(ServerPlayer player, Entity subject) {
        boolean respectCap = respectDailyCap || !McaQuestsConfig.COMMON.townsteadAllowUncappedProfessionXp.get();
        return TownsteadBridge.Holder.get().awardPlayerCareerXp(player, TownsteadCareers.canonical(career), amount,
                respectCap);
    }

    @Override
    public Component describe() {
        return describeWithAvailability(Component.translatable("mcaquests.reward.townstead_player_career_xp", amount,
                TownsteadCareers.name(career)));
    }
}
