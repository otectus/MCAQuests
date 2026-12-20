package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.api.integration.SocialActivityProvider;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Extends an informal social invitation via registered {@link SocialActivityProvider}s (or stores
 * the invitation flag when playing standalone).
 */
public record SocialInvitationReward(String activityType, String messageKey) implements QuestReward {

    public static final MapCodec<SocialInvitationReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("activity_type").forGetter(SocialInvitationReward::activityType),
            StrictCodecs.strictOptional(Codec.STRING, "message_key", "mcaquests.reward.social_invitation")
                    .forGetter(SocialInvitationReward::messageKey)
    ).apply(instance, SocialInvitationReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.SOCIAL_INVITATION;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.social_invitation", activityType);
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
        boolean external = !IntegrationContracts.socialProviders().isEmpty();
        RewardEconomyGuard.runGuarded(player, context, "social_invite:" + activityType, external, () -> {
            boolean delegated = false;
            for (SocialActivityProvider provider : IntegrationContracts.socialProviders()) {
                if (provider.scheduleInvitation(player, context.giverUuid(), activityType, 200L)) {
                    delegated = true;
                }
            }
            QuestCapabilities.get(player).ifPresent(data -> data.addKnowledgeFlag("invited:" + activityType));
            if (!delegated) {
                player.sendSystemMessage(Component.translatable(messageKey, activityType));
            }
        });
    }
}
