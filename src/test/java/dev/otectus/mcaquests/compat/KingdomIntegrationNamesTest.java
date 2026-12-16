package dev.otectus.mcaquests.compat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two name tables the reflective bridge resolves: MCA: Kingdoms as it ships since its 0.1.1 rename,
 * and Ultima Kingdoms before it. A typo in either table would fail the integration closed in silence, so
 * both are pinned here, class by class.
 */
class KingdomIntegrationNamesTest {

    @Test
    @DisplayName("the current generation names MCA: Kingdoms' renamed package and facades")
    void currentGeneration() {
        assertEquals(List.of(
                "dev.otectus.mcakingdoms.api.gating.KingdomGateApi",
                "dev.otectus.mcakingdoms.api.gating.KingdomContext",
                "dev.otectus.mcakingdoms.api.factions.KingdomsFactionsApi",
                "dev.otectus.mcakingdoms.api.factions.KingdomsFactionsService",
                "dev.otectus.mcakingdoms.api.factions.StandingScope",
                "dev.otectus.mcakingdoms.api.McaCommunityRef",
                "dev.otectus.mcakingdoms.api.factions.FactionStandingRequest",
                "dev.otectus.mcakingdoms.api.factions.FactionChangeCause",
                "dev.otectus.mcakingdoms.api.townstead.KingdomsTownsteadApi",
                "dev.otectus.mcakingdoms.api.townstead.TownsteadService",
                "dev.otectus.mcakingdoms.api.townstead.TownsteadBuildingView",
                "dev.otectus.mcakingdoms.api.townstead.BoundCivicBuilding",
                "dev.otectus.mcakingdoms.api.townstead.BuildingRecoveryPolicy",
                "dev.otectus.mcakingdoms.api.civic.InstitutionalCommissionApi"),
                KingdomIntegration.apiClassNames(false));
    }

    @Test
    @DisplayName("the legacy generation names Ultima Kingdoms exactly as it shipped")
    void legacyGeneration() {
        assertEquals(List.of(
                "com.ultimakingdoms.api.gating.KingdomGateApi",
                "com.ultimakingdoms.api.gating.KingdomContext",
                "com.ultimakingdoms.api.factions.UltimaFactionsApi",
                "com.ultimakingdoms.api.factions.UltimaFactionsService",
                "com.ultimakingdoms.api.factions.StandingScope",
                "com.ultimakingdoms.api.McaCommunityRef",
                "com.ultimakingdoms.api.factions.FactionStandingRequest",
                "com.ultimakingdoms.api.factions.FactionChangeCause",
                "com.ultimakingdoms.api.townstead.UltimaTownsteadApi",
                "com.ultimakingdoms.api.townstead.TownsteadService",
                "com.ultimakingdoms.api.townstead.TownsteadBuildingView",
                "com.ultimakingdoms.api.townstead.BoundCivicBuilding",
                "com.ultimakingdoms.api.townstead.BuildingRecoveryPolicy",
                "com.ultimakingdoms.api.civic.InstitutionalCommissionApi"),
                KingdomIntegration.apiClassNames(true));
    }

    @Test
    @DisplayName("without Kingdoms installed, names and the namespace fall back to the current generation")
    void absentKingdomsResolvesToCurrent() {
        assertFalse(KingdomIntegration.available());
        assertFalse(KingdomIntegration.legacyInstalled());
        assertEquals("mcakingdoms", KingdomIntegration.namespace());
        assertEquals("dev.otectus.mcakingdoms.api.civic.InstitutionalCommissionApi",
                KingdomIntegration.apiClass("civic.InstitutionalCommissionApi"));
        assertTrue(KingdomIntegration.isKingdomsModId("mcakingdoms"));
        assertTrue(KingdomIntegration.isKingdomsModId("ultima_kingdoms"));
        assertFalse(KingdomIntegration.isKingdomsModId("mcaquests"));
    }
}
