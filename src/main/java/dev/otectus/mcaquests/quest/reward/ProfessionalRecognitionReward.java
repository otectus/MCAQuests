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
 * Grants persistent recognition points within a profession category (artisan, merchant, farmer, etc.).
 */
public record ProfessionalRecognitionReward(String categoryId, int amount) implements QuestReward {

    public static final MapCodec<ProfessionalRecognitionReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("category").forGetter(ProfessionalRecognitionReward::categoryId),
            StrictCodecs.strictOptional(Codec.INT, "amount", 10).forGetter(ProfessionalRecognitionReward::amount)
    ).apply(instance, ProfessionalRecognitionReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.PROFESSIONAL_RECOGNITION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.professional_recognition", amount, categoryId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        grant(player, villager, new RewardContext(
                villager != null ? villager.getUUID() : player.getUUID(),
                Component.empty(), player.level().dimension().location(),
                java.util.OptionalInt.empty(), net.minecraft.resources.ResourceLocation.tryParse("mcaquests:direct")));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        if (!RewardEconomyGuard.claimOnce(player, context, "recognition:" + categoryId)) {
            return;
        }
        int adjusted = RewardEconomyGuard.clampRealisticAmount(amount, villager, "recognition");
        QuestCapabilities.get(player).ifPresent(data -> data.addProfessionRecognition(categoryId, adjusted));
    }
}
