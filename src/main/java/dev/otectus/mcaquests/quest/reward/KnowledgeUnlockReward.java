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
 * Unlocks a persistent narrative knowledge flag (enabling future opportunities, recipes, or dialogue).
 */
public record KnowledgeUnlockReward(String flagId, String descriptionKey) implements QuestReward {

    public static final MapCodec<KnowledgeUnlockReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("flag").forGetter(KnowledgeUnlockReward::flagId),
            StrictCodecs.strictOptional(Codec.STRING, "description_key", "mcaquests.reward.knowledge_unlock")
                    .forGetter(KnowledgeUnlockReward::descriptionKey)
    ).apply(instance, KnowledgeUnlockReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.KNOWLEDGE_UNLOCK;
    }

    @Override
    public Component describe() {
        return Component.translatable(descriptionKey, flagId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        QuestCapabilities.get(player).ifPresent(data -> data.addKnowledgeFlag(flagId));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        if (!RewardEconomyGuard.claimOnce(player, context, "knowledge:" + flagId)) {
            return;
        }
        grant(player, villager);
    }
}
