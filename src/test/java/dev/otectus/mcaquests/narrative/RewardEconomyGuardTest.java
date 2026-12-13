package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.reward.RewardEconomyGuard;
import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardEconomyGuardTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    @DisplayName("player quest data idempotency tokens, recognition, apprenticeships, and agreements round-trip")
    void progressionAndTokenPersistence() {
        PlayerQuestData data = new PlayerQuestData();
        assertTrue(data.markRewardTokenPaid("inst-1:recognition:blacksmith"));
        assertFalse(data.markRewardTokenPaid("inst-1:recognition:blacksmith"));

        assertEquals(25, data.addProfessionRecognition("blacksmith", 25));
        data.grantApprenticeship("blacksmith", "journeyman");
        data.addTradeAgreement("oakvale_iron_charter");
        data.addKnowledgeFlag("secret_forge_formula");

        PlayerQuestData reloaded = new PlayerQuestData();
        reloaded.load(data.save());

        assertFalse(reloaded.markRewardTokenPaid("inst-1:recognition:blacksmith"));
        assertEquals(25, reloaded.professionRecognitionScore("blacksmith"));
        assertTrue(reloaded.hasApprenticeship("blacksmith"));
        assertEquals("journeyman", reloaded.apprenticeships().get("blacksmith"));
        assertTrue(reloaded.hasTradeAgreement("oakvale_iron_charter"));
        assertTrue(reloaded.hasKnowledgeFlag("secret_forge_formula"));
    }

    @Test
    @DisplayName("guard returns non-negative bounds cleanly with null entity")
    void clampSafeWithNullGiver() {
        assertEquals(15, RewardEconomyGuard.clampRealisticAmount(15, null, "currency"));
        assertEquals(0, RewardEconomyGuard.clampRealisticAmount(-5, null, "currency"));
    }
}
