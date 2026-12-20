package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.ProfessionSkillProvider;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Grants skill levels/training via {@link ProfessionSkillProvider}s (e.g. Runic Skills), falling
 * back cleanly to vanilla experience when no external skill provider handles the id.
 */
public record SkillTrainingReward(String skillId, int delta, int fallbackXp) implements QuestReward {

    public static final MapCodec<SkillTrainingReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("skill").forGetter(SkillTrainingReward::skillId),
            StrictCodecs.strictOptional(Codec.INT, "delta", 1).forGetter(SkillTrainingReward::delta),
            StrictCodecs.strictOptional(Codec.INT, "fallback_xp", 25).forGetter(SkillTrainingReward::fallbackXp)
    ).apply(instance, SkillTrainingReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.SKILL_TRAINING;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.skill_training", delta, skillId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        boolean granted = false;
        for (ProfessionSkillProvider provider : IntegrationContracts.skillProviders()) {
            if (provider.grantSkillXpOrLevels(player, skillId, delta)) {
                granted = true;
            }
        }
        if (!granted && fallbackXp > 0) {
            player.giveExperiencePoints(fallbackXp);
        }
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        boolean external = !IntegrationContracts.skillProviders().isEmpty();
        RewardEconomyGuard.runGuarded(player, context, "skill:" + skillId, external, () -> grant(player, villager));
    }
}
