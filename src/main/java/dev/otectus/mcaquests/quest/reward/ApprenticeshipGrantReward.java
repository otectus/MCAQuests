package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Grants formal apprenticeship or guild mentorship status within a profession category.
 */
public record ApprenticeshipGrantReward(String categoryId, String rank) implements QuestReward {

    public static final MapCodec<ApprenticeshipGrantReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("category").forGetter(ApprenticeshipGrantReward::categoryId),
            StrictCodecs.strictOptional(Codec.STRING, "rank", "apprentice").forGetter(ApprenticeshipGrantReward::rank)
    ).apply(instance, ApprenticeshipGrantReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.APPRENTICESHIP_GRANT;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.apprenticeship_grant", rank, categoryId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        QuestCapabilities.get(player).ifPresent(data -> data.grantApprenticeship(categoryId, rank));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        if (!RewardEconomyGuard.claimOnce(player, context, "apprenticeship:" + categoryId + ":" + rank)) {
            return;
        }
        grant(player, villager);
    }
}
