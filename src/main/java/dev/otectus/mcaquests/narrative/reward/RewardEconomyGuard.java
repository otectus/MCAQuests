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
 * giver wealth, recording payment tokens only after verified execution so failed providers never
 * falsely report paid on retry (HIGH-09).
 */
public final class RewardEconomyGuard {

    /** Execution status observed during a guarded reward row invocation. */
    public enum ExecutionOutcome {
        APPLIED,
        ALREADY_PAID,
        UNPAID,
        UNCERTAIN_EXTERNAL
    }

    /** Thrown when a guarded provider/reward cleanly refuses before causing any external side effect. */
    public static final class UnpaidRewardException extends RuntimeException {
        public UnpaidRewardException(String message) {
            super(message);
        }

        public UnpaidRewardException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final ThreadLocal<ExecutionOutcome> LAST_OUTCOME = new ThreadLocal<>();

    private RewardEconomyGuard() {
    }

    /** Clears and initializes per-row outcome observation before running a reward grant. */
    public static void beginRowObservation() {
        LAST_OUTCOME.set(null);
    }

    /** Reads and clears the observed guard outcome for the active row execution. */
    @Nullable
    public static ExecutionOutcome endRowObservation() {
        ExecutionOutcome outcome = LAST_OUTCOME.get();
        LAST_OUTCOME.remove();
        return outcome;
    }

    public static void reportRowOutcome(ExecutionOutcome outcome) {
        if (LAST_OUTCOME.get() == null || outcome == ExecutionOutcome.UNCERTAIN_EXTERNAL
                || outcome == ExecutionOutcome.UNPAID) {
            LAST_OUTCOME.set(outcome);
        }
    }

    /** Read-only check against persisted legacy {@code reward_tokens} without mutating state. */
    public static boolean isAlreadyPaid(@Nullable ServerPlayer player,
                                        @Nullable QuestReward.RewardContext context,
                                        String rewardKind) {
        if (player == null || context == null || context.instance().isEmpty()) {
            return false;
        }
        String token = context.instance().get() + ":" + rewardKind;
        return QuestCapabilities.get(player)
                .map(data -> data.hasRewardTokenPaid(token))
                .orElse(false);
    }

    /** Persists the legacy instance+kind token ONLY after verified success. */
    public static void markPaid(@Nullable ServerPlayer player,
                                @Nullable QuestReward.RewardContext context,
                                String rewardKind) {
        if (player == null || context == null || context.instance().isEmpty()) {
            return;
        }
        String token = context.instance().get() + ":" + rewardKind;
        QuestCapabilities.get(player).ifPresent(data -> data.markRewardTokenPaid(token));
    }

    /**
     * Runs {@code effect} once per instance/kind, checking read-only dedup state before running and
     * recording the token only after {@code effect} succeeds.
     *
     * @param externalSideEffect true when {@code effect} invokes an external provider whose exception
     *                           leaves external side effects indeterminate ({@code REVIEW}).
     */
    public static ExecutionOutcome runGuarded(@Nullable ServerPlayer player,
                                              @Nullable QuestReward.RewardContext context,
                                              String rewardKind,
                                              boolean externalSideEffect,
                                              Runnable effect) {
        if (isAlreadyPaid(player, context, rewardKind)) {
            reportRowOutcome(ExecutionOutcome.ALREADY_PAID);
            return ExecutionOutcome.ALREADY_PAID;
        }
        try {
            effect.run();
            markPaid(player, context, rewardKind);
            reportRowOutcome(ExecutionOutcome.APPLIED);
            return ExecutionOutcome.APPLIED;
        } catch (UnpaidRewardException unpaid) {
            reportRowOutcome(ExecutionOutcome.UNPAID);
            throw unpaid;
        } catch (Throwable failure) {
            reportRowOutcome(externalSideEffect
                    ? ExecutionOutcome.UNCERTAIN_EXTERNAL
                    : ExecutionOutcome.UNPAID);
            throw failure;
        }
    }

    /**
     * Legacy compatibility entry point: checks membership before any eviction and marks paid.
     * Internal reward implementations should prefer {@link #runGuarded} so failed grants never
     * pre-mark a token as paid.
     */
    public static boolean claimOnce(ServerPlayer player, QuestReward.RewardContext context, String rewardKind) {
        if (player == null || context == null || context.instance().isEmpty()) {
            return true;
        }
        String token = context.instance().get() + ":" + rewardKind;
        boolean claimed = QuestCapabilities.get(player)
                .map(data -> data.markRewardTokenPaid(token))
                .orElse(true);
        if (!claimed) {
            reportRowOutcome(ExecutionOutcome.ALREADY_PAID);
        }
        return claimed;
    }

    /**
     * Bounds a numerical payout (currency, recognition points, etc.) based on giver profession tier
     * when {@code enforceRewardRealism} is enabled.
     */
    public static int clampRealisticAmount(int requested, @Nullable Entity giver, String rewardKind) {
        if (requested <= 0 || giver == null || !McaQuestsConfig.COMMON.enforceRewardRealism.get()) {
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
