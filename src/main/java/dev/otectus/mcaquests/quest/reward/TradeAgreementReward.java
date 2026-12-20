package dev.otectus.mcaquests.quest.reward;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaquests.api.integration.CommerceContractProvider;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.data.StrictCodecs;
import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Establishes a trade agreement or supplier contract in player quest state and notifies any
 * loaded {@link CommerceContractProvider}.
 */
public record TradeAgreementReward(String agreementId, String partnerCategory) implements QuestReward {

    public static final MapCodec<TradeAgreementReward> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("agreement_id").forGetter(TradeAgreementReward::agreementId),
            StrictCodecs.strictOptional(Codec.STRING, "partner_category", "merchant")
                    .forGetter(TradeAgreementReward::partnerCategory)
    ).apply(instance, TradeAgreementReward::new));

    @Override
    public QuestRewardType<?> type() {
        return RewardTypes.TRADE_AGREEMENT;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaquests.reward.trade_agreement", agreementId);
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        QuestCapabilities.get(player).ifPresent(data -> data.addTradeAgreement(agreementId));
        java.util.UUID partnerId = villager != null ? villager.getUUID() : player.getUUID();
        for (CommerceContractProvider provider : IntegrationContracts.commerceProviders()) {
            provider.registerTradeAgreement(player, partnerId, agreementId);
        }
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager, RewardContext context) {
        boolean external = !IntegrationContracts.commerceProviders().isEmpty();
        RewardEconomyGuard.runGuarded(player, context, "trade_agreement:" + agreementId, external, () -> {
            QuestCapabilities.get(player).ifPresent(data -> data.addTradeAgreement(agreementId));
            java.util.UUID partnerId = villager != null ? villager.getUUID() : context.giverUuid();
            for (CommerceContractProvider provider : IntegrationContracts.commerceProviders()) {
                provider.registerTradeAgreement(player, partnerId, agreementId);
            }
        });
    }
}
