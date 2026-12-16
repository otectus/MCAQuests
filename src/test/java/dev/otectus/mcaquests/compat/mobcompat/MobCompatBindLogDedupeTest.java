package dev.otectus.mcaquests.compat.mobcompat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link MobCompatBridge} logs its Mob Compatibility API bind summary once per state
 * transition rather than repeating identically on every reprobe.
 */
class MobCompatBindLogDedupeTest {

    @BeforeEach
    @AfterEach
    void resetState() {
        MobCompatBridge.resetBindLogForTest();
    }

    @Test
    void identicalReprobesDoNotRepeatBindLog() {
        assertFalse(MobCompatBridge.shouldLogBind(false, false, false));

        assertTrue(MobCompatBridge.shouldLogBind(true, true, true));
        assertFalse(MobCompatBridge.shouldLogBind(true, true, true));
        assertFalse(MobCompatBridge.shouldLogBind(true, true, true));

        // State transitions still log cleanly
        assertTrue(MobCompatBridge.shouldLogBind(true, true, false));
        assertFalse(MobCompatBridge.shouldLogBind(true, true, false));

        // Unbinding resets so a later rebind logs again
        assertFalse(MobCompatBridge.shouldLogBind(false, false, false));
        assertTrue(MobCompatBridge.shouldLogBind(true, true, false));
    }
}
