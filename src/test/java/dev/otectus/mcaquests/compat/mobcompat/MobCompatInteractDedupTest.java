package dev.otectus.mcaquests.compat.mobcompat;

import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies 1-tick {@code (player, entityId, hand)} deduplication across
 * {@code EntityInteractSpecific} and {@code EntityInteract} in {@link MobCompatBehaviorHandler} (XM-002).
 */
class MobCompatInteractDedupTest {

    @AfterEach
    void clear() {
        MobCompatBehaviorHandler.clearInteractDedup();
    }

    @Test
    @DisplayName("same-tick duplicate click is suppressed while distinct entity, hand, or next tick passes")
    void deduplicatesWithinOneTick() {
        UUID player = UUID.randomUUID();
        assertTrue(MobCompatBehaviorHandler.claimInteract(player, 10, InteractionHand.MAIN_HAND, 500L));
        assertFalse(MobCompatBehaviorHandler.claimInteract(player, 10, InteractionHand.MAIN_HAND, 500L));
        assertTrue(MobCompatBehaviorHandler.claimInteract(player, 11, InteractionHand.MAIN_HAND, 500L));
        assertTrue(MobCompatBehaviorHandler.claimInteract(player, 10, InteractionHand.OFF_HAND, 500L));
        assertTrue(MobCompatBehaviorHandler.claimInteract(player, 10, InteractionHand.MAIN_HAND, 501L));

        MobCompatBehaviorHandler.forgetInteractPlayer(player);
        assertTrue(MobCompatBehaviorHandler.claimInteract(player, 10, InteractionHand.MAIN_HAND, 501L));
    }
}
