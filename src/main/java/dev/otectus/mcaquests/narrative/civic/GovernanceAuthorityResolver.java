package dev.otectus.mcaquests.narrative.civic;

import dev.otectus.mcaquests.compat.KingdomIntegration;
import dev.otectus.mcaquests.compat.capitals.CapitalsBinding;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * Single authoritative governance resolver across MCA: Capitals, MCA: Kingdoms, and standalone MCA
 * villages (Runecraft §13).
 *
 * <p>Rule: when both Capitals and Kingdoms are installed and Capitals governs this settlement while
 * Kingdoms defers governance, Capitals takes exclusive governance precedence so policies and taxes
 * are never double-applied.
 */
public final class GovernanceAuthorityResolver {

    public enum AuthoritySource {
        CAPITALS("mcacapitals"),
        KINGDOMS("mcakingdoms"),
        STANDALONE_VILLAGE("mca_village");

        private final String id;

        AuthoritySource(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public record Resolution(
            AuthoritySource authority,
            String governanceScopeId,
            boolean deferredByPeer) {
    }

    private GovernanceAuthorityResolver() {
    }

    public static Resolution resolve(
            boolean capitalsPresent,
            boolean capitalsClaimsSettlement,
            @Nullable String capitalScopeId,
            boolean kingdomsPresent,
            boolean kingdomsDefersGovernance,
            @Nullable String kingdomScopeId,
            String settlementFallbackId) {
        if (capitalsPresent && capitalsClaimsSettlement) {
            String scope = capitalScopeId != null && !capitalScopeId.isBlank() ? capitalScopeId : settlementFallbackId;
            return new Resolution(AuthoritySource.CAPITALS, scope, kingdomsPresent && kingdomsDefersGovernance);
        }
        if (kingdomsPresent && !kingdomsDefersGovernance && kingdomScopeId != null && !kingdomScopeId.isBlank()) {
            return new Resolution(AuthoritySource.KINGDOMS, kingdomScopeId, false);
        }
        return new Resolution(AuthoritySource.STANDALONE_VILLAGE,
                settlementFallbackId == null ? "" : settlementFallbackId, false);
    }

    public static boolean isCapitalsLoaded() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(CapitalsBinding.MOD_ID);
    }

    public static boolean isKingdomsLoaded() {
        ModList mods = ModList.get();
        return mods != null && (mods.isLoaded(KingdomIntegration.MOD_ID)
                || mods.isLoaded(KingdomIntegration.LEGACY_MOD_ID));
    }

    /** Standalone Native Warfare (D02) isolation: Quests never fabricates synthetic war states on its own. */
    public static boolean canActivateWarfareConsequences(boolean nativeWarfareLoaded, boolean externalBattleActive) {
        return nativeWarfareLoaded && externalBattleActive;
    }

    /**
     * D02 single-transfer conservation check: combines civilian ration and allied garrison
     * requisition into a single non-duplicating transfer capped by available storehouse stock.
     */
    public static int computeAuthorizedCombinedRationTransfer(int civicNeed, int garrisonNeed,
                                                             int physicalStock, int protectedReserve) {
        int availableAboveReserve = Math.max(0, physicalStock - Math.max(0, protectedReserve));
        int totalRequested = Math.max(0, civicNeed) + Math.max(0, garrisonNeed);
        return Math.min(availableAboveReserve, totalRequested);
    }
}
