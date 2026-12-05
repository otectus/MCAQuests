package dev.otectus.mcaquests.compat;

import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Townstead's answer to "may this person use this capability for this faction" (1.8.2), with its reason.
 * The reason is kept even when the answer is yes, so a condition can say why somebody was or was not
 * entitled rather than only that they were not.
 *
 * @param grantingBond the bond -- an office, a membership -- that gave the capability, when one did
 */
public record TownsteadAuthorityView(boolean allowed, ResourceLocation reason, Optional<ResourceLocation> grantingBond) {

    public TownsteadAuthorityView {
        grantingBond = grantingBond == null ? Optional.empty() : grantingBond;
    }
}
