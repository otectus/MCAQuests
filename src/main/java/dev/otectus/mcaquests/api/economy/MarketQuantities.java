package dev.otectus.mcaquests.api.economy;

/**
 * Four distinct settlement market quantities plus reserve bounds read from an {@code EconomyMarketContract}
 * provider (Runecraft §05 / Six-Loaf invariants).
 *
 * @param physicalStock      goods currently on shelves (excludes carts in transit)
 * @param exportableSurplus  physicalStock minus protected local reserves and outbound export bookings, floored at 0
 * @param uncoveredDemand    target reserve minus current usable stock and committed inbound shipments, floored at 0
 * @param committedMoney     currency currently locked in escrow against open orders and accepted shares
 * @param protectedReserve   protected local floor that exports and festivals must never dip below
 * @param targetReserve      full restoration threshold (hysteresis restore target, e.g. 24)
 */
public record MarketQuantities(
        int physicalStock,
        int exportableSurplus,
        int uncoveredDemand,
        long committedMoney,
        int protectedReserve,
        int targetReserve) {

    public static final MarketQuantities EMPTY = new MarketQuantities(0, 0, 0, 0L, 0, 24);

    public MarketQuantities {
        physicalStock = Math.max(0, physicalStock);
        exportableSurplus = Math.max(0, exportableSurplus);
        uncoveredDemand = Math.max(0, uncoveredDemand);
        committedMoney = Math.max(0L, committedMoney);
        protectedReserve = Math.max(0, protectedReserve);
        targetReserve = Math.max(protectedReserve, targetReserve);
    }

    /** True only when exporting {@code quantity} leaves {@link #protectedReserve} intact and fits surplus. */
    public boolean canExport(int quantity) {
        return quantity > 0
                && exportableSurplus >= quantity
                && (physicalStock - quantity) >= protectedReserve;
    }

    /** True when the settlement is in food/supply scarcity relative to protected reserves. */
    public boolean isScarcity() {
        return physicalStock <= protectedReserve || uncoveredDemand > 0;
    }
}
