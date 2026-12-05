package dev.otectus.mcaquests.quest.reward;

import dev.otectus.mcaquests.compat.TownsteadCapability;
import dev.otectus.mcaquests.compat.TownsteadMutationResult;
import dev.otectus.mcaquests.compat.TownsteadMutationResult.Reason;
import dev.otectus.mcaquests.compat.TownsteadTarget;
import dev.otectus.mcaquests.support.FakeTownstead;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A Townstead reward that does not land in full says so, in words, and only a failure a later attempt could fix is
 * held for an operator (1.8.2).
 */
class TownsteadRewardOutcomeTest {

    static {
        TestBootstrap.ensureBootstrapped();
        TestConfig.ensureCommonLoaded();
    }

    private final TownsteadProfessionXpReward reward =
            new TownsteadProfessionXpReward(TownsteadTarget.GIVER, "minecraft:farmer", 120, true);

    @BeforeEach
    void setUp() {
        FakeTownstead.install(EnumSet.allOf(TownsteadCapability.class));
    }

    @AfterEach
    void tearDown() {
        FakeTownstead.uninstall();
    }

    private String key(TownsteadMutationResult result) {
        Component message = reward.outcomeMessage(null, result, Optional.empty());
        return ((TranslatableContents) message.getContents()).getKey();
    }

    @Test
    @DisplayName("each outcome has its own sentence; a cap reports what landed out of what was asked")
    void sentences() {
        assertEquals("mcaquests.reward.townstead.outcome.capped", key(TownsteadMutationResult.xp(120, 40, 0, 40, 1, 1)));
        Map<Reason, String> expected = Map.of(
                Reason.DAILY_CAP, "daily_cap", Reason.AT_LIMIT, "at_limit", Reason.POLICY_DENIED, "policy",
                Reason.PREREQUISITES_UNMET, "prerequisites", Reason.FEATURE_GATED, "gated",
                Reason.TARGET_MISSING, "held_missing", Reason.INTERNAL_ERROR, "held_error",
                Reason.INVALID_VALUE, "invalid", Reason.SYSTEM_DISABLED, "not_given");
        expected.forEach((reason, suffix) -> assertEquals("mcaquests.reward.townstead.outcome." + suffix,
                key(TownsteadMutationResult.failed(reason)), reason.name()));
    }

    @Test
    @DisplayName("only a missing target or a provider error is retryable; a cap and a refusal are not debts")
    void retryable() {
        assertTrue(TownsteadMutationResult.failed(Reason.TARGET_MISSING).transientFailure());
        assertTrue(TownsteadMutationResult.failed(Reason.INTERNAL_ERROR).transientFailure());
        for (Reason reason : new Reason[]{Reason.DAILY_CAP, Reason.POLICY_DENIED, Reason.SYSTEM_DISABLED,
                Reason.AT_LIMIT, Reason.INVALID_VALUE, Reason.PREREQUISITES_UNMET, Reason.FEATURE_GATED}) {
            assertFalse(TownsteadMutationResult.failed(reason).transientFailure(), reason.name());
        }
        assertFalse(TownsteadMutationResult.xp(120, 40, 0, 40, 1, 1).transientFailure());
    }

    @Test
    @DisplayName("experience and skills need careers; reactions need reactions; needs need their own switch")
    void systems() {
        assertEquals(java.util.Set.of("careers"), reward.requiredSystems());
        assertEquals(java.util.Set.of("reactions"), new TownsteadReactionReward(TownsteadTarget.GIVER,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("townstead", "cheer"), "complete").requiredSystems());
        assertFalse(new TownsteadReactionReward(TownsteadTarget.GIVER,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("townstead", "cheer"), "complete").reportsOutcome(),
                "a flourish that did not play is not worth a message");
    }
}
