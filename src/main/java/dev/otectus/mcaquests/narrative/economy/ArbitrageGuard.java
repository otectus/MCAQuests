package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.McaQuestsConfig;

/**
 * Buyback, subsidy, and salvage arbitrage guard (Runecraft §05 / Six-Loaf economic hygiene).
 *
 * <p>Ensures a player cannot profit by buying or receiving subsidized goods from a settlement and
 * immediately selling them back into the same settlement or an emergency relief premium order, while
 * keeping honest inter-settlement distance trade and explicit smuggling viable.
 */
public final class ArbitrageGuard {

    public record AuditResult(boolean allowed, String reason, long safeMaxUnitPayout) {
        public static AuditResult ok(long payout) {
            return new AuditResult(true, "", payout);
        }

        public static AuditResult blocked(String reason, long safeMaxUnitPayout) {
            return new AuditResult(false, reason, safeMaxUnitPayout);
        }
    }

    private ArbitrageGuard() {
    }

    public static boolean isEnabled() {
        try {
            return McaQuestsConfig.COMMON.enableBuybackArbitrageGuard.get();
        } catch (IllegalStateException ignored) {
            // Standalone unit tests without loaded ForgeConfigSpec fall back to active protection.
            return true;
        }
    }

    public static AuditResult auditResale(long basePurchasePrice,
                                          long proposedBuybackPrice,
                                          int craftYieldMultiplier,
                                          boolean fromOriginSettlement,
                                          boolean subsidizedOrFreeQuestItem,
                                          boolean explicitSmugglingRoute) {
        if (!isEnabled()) {
            return AuditResult.ok(proposedBuybackPrice);
        }
        int safeYield = Math.max(1, craftYieldMultiplier);
        if (subsidizedOrFreeQuestItem && proposedBuybackPrice > 0L) {
            return AuditResult.blocked("subsidized_or_free_item_ineligible_for_premium_buyback", 0L);
        }
        if (fromOriginSettlement && !explicitSmugglingRoute) {
            long maxNonProfit = Math.max(0L, basePurchasePrice - 1L);
            if (proposedBuybackPrice * safeYield > maxNonProfit) {
                return AuditResult.blocked("same_settlement_buyback_arbitrage_loop",
                        Math.max(0L, maxNonProfit / safeYield));
            }
        }
        return AuditResult.ok(proposedBuybackPrice);
    }

    /**
     * Sanity check ensuring one ordinary shift of honest work remains able to afford a basic meal,
     * inn lodging, and work supplies without forcing players into exploits.
     */
    public static boolean supportsLivingWage(long shiftEarnings, long mealCost, long roomCost, long supplyCost) {
        return shiftEarnings >= Math.max(0L, mealCost) + Math.max(0L, roomCost) + Math.max(0L, supplyCost);
    }
}
