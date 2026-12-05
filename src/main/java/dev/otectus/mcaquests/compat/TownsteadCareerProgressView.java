package dev.otectus.mcaquests.compat;

/**
 * Where one villager or player stands in one named Townstead career (1.8.2), read from that career's own
 * stored progress whether or not it is the career they practise now.
 *
 * @param careerId       the canonical career id the progress is stored under
 * @param tier           1-based rank in this career
 * @param xpToday        experience earned in this career today, against its daily cap
 * @param xpToNextTier   experience still needed for the next rank, zero at the top
 * @param lastTierUpTick game time of the last rank gained
 */
public record TownsteadCareerProgressView(String careerId, int xp, int tier, int maxTier, int xpToday,
                                          int xpToNextTier, long lastTierUpTick) {

    public TownsteadCareerProgressView {
        careerId = careerId == null ? "" : careerId;
    }

    public boolean atMaxTier() {
        return tier >= maxTier;
    }
}
