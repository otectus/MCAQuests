package dev.otectus.mcaquests.narrative.reward;

import dev.otectus.mcaquests.McaQuestsConfig;
import dev.otectus.mcaquests.api.integration.EconomyAccountingProvider;
import dev.otectus.mcaquests.api.integration.IntegrationContracts;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.state.QuestCapabilities;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Safeguards quest rewards against duplicate instance payouts, economic inflation, and unrealistic
 * giver wealth (e.g. a struggling peasant gifting rare treasures), integrating cleanly with any
 * authoritative {@link EconomyAccountingProvider}.
 */
public final class RewardEconomyGuard {

    private RewardEconomyGuard() {
    }

    /**
     * Ensures a contextual reward keyed by {@code rewardKind} pays out at most once per quest instance.
     */
    public static boolean claimOnce(ServerPlayer player, QuestReward.RewardContext context, String rewardKind) {
        if (player == null || context == null || context.instance().isEmpty()) {
            return true;
        }
        String token = context.instance().get() + ":" + rewardKind;
        return QuestCapabilities.get(player)
                .map(data -> data.markRewardTokenPaid(token))
                .orElse(true);
    }

    /**
     * Bounds a numerical payout (currency, recognition points, etc.) based on giver profession tier
     * when {@code enforceRewardRealism} is enabled.
     */
    public static int clampRealisticAmount(int requested, @Nullable Entity giver, String rewardKind) {
        if (requested <= 0 || !McaQuestsConfig.COMMON.enforceRewardRealism.get() || giver == null) {
            return Math.max(0, requested);
        }
        Optional<ResourceLocation> profOpt = McaCompat.getProfessionId(giver);
        if (profOpt.isEmpty()) {
            return requested;
        }
        String prof = profOpt.get().getPath();
        int cap = requested;
        if ("currency".equals(rewardKind)) {
            if (prof.contains("farmer") || prof.contains("shepherd") || prof.contains("none")) {
                cap = 12;
            } else if (prof.contains("merchant") || prof.contains("armorer") || prof.contains("jeweler")) {
                cap = 64;
            } else {
                cap = 32;
            }
        } else if ("recognition".equals(rewardKind)) {
            cap = 50;
        }
        return Math.min(requested, cap);
    }

    /**
     * Records an economy reward payout through an authoritative provider when present.
     */
    public static void notifyExternalEconomyCredit(ServerPlayer player, String currencyId, long amount, String reason) {
        if (player == null || amount <= 0L) {
            return;
        }
        for (EconomyAccountingProvider provider : IntegrationContracts.economyProviders()) {
            provider.credit(player, currencyId, amount, reason);
        }
    }
}
