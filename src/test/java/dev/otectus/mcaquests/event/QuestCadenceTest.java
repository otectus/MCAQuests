package dev.otectus.mcaquests.event;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies periodic scan cadence, sentinel overflow safety, server scoping, and Townstead wakes (T1.2). */
class QuestCadenceTest {

    @BeforeEach
    @AfterEach
    void reset() {
        QuestProgressEvents.resetSchedulingState();
    }

    @Test
    @DisplayName("first sample at ticks 0, 1, and 23456 is immediately due despite Long.MIN_VALUE sentinel")
    void firstSampleNeverOverflowsSentinel() {
        assertTrue(QuestProgressEvents.due(0L, Long.MIN_VALUE, 200L));
        assertTrue(QuestProgressEvents.due(1L, Long.MIN_VALUE, 200L));
        assertTrue(QuestProgressEvents.due(23_456L, Long.MIN_VALUE, 200L));

        for (long firstTick : new long[]{0L, 1L, 23_456L}) {
            QuestProgressEvents.resetSchedulingState();
            Object server = new Object();
            assertTrue(QuestProgressEvents.tryAcquireSituationScan(server, firstTick, 200L),
                    "first situation scan must run at tick " + firstTick);
            assertTrue(QuestProgressEvents.tryAcquireProjectPoll(server, firstTick, 200L),
                    "first project poll must run at tick " + firstTick);
        }
    }

    @Test
    @DisplayName("20 players at the same tick trigger one scan per interval, clock rollback resets, and server switch resets")
    void serverScopedSingleDispatchAndRollback() {
        Object serverA = new Object();
        int ranAtTick0 = 0;
        for (int p = 0; p < 20; p++) {
            if (QuestProgressEvents.tryAcquireSituationScan(serverA, 0L, 200L)) {
                ranAtTick0++;
            }
        }
        assertEquals(1, ranAtTick0, "20 players must collapse to one scan per interval");
        assertFalse(QuestProgressEvents.tryAcquireSituationScan(serverA, 199L, 200L));
        assertTrue(QuestProgressEvents.tryAcquireSituationScan(serverA, 200L, 200L));

        // World time rollback treats the earlier tick as due and re-anchors.
        assertTrue(QuestProgressEvents.tryAcquireSituationScan(serverA, 50L, 200L));
        assertFalse(QuestProgressEvents.tryAcquireSituationScan(serverA, 100L, 200L));

        // Switching to a second server/world in the same JVM resets cadence immediately.
        Object serverB = new Object();
        assertTrue(QuestProgressEvents.tryAcquireSituationScan(serverB, 100L, 200L));
        assertTrue(QuestProgressEvents.tryAcquireProjectPoll(serverB, 100L, 200L));
    }

    @Test
    @DisplayName("premature Townstead wake is preserved until floor passes and cleared on logout/stop")
    void townsteadWakeRespectsFloorAndLifecycleCleanup() {
        UUID player = UUID.randomUUID();
        // First poll establishes baseline at tick 100.
        assertTrue(QuestProgressEvents.townsteadPollDue(player, 100L, 200L));
        assertFalse(QuestProgressEvents.townsteadPollDue(player, 102L, 200L));

        // Wake arrives at tick 102; evaluated at tick 103 (below 5-tick floor) -> must NOT run and NOT be consumed!
        QuestProgressEvents.wakeTownsteadPoll(player);
        assertFalse(QuestProgressEvents.townsteadPollDue(player, 103L, 200L));
        assertTrue(QuestProgressEvents.hasPendingTownsteadWake(player),
                "wake checked before the 5-tick floor must stay armed");

        // At tick 105 (5 ticks after 100) the armed wake fires and is consumed.
        assertTrue(QuestProgressEvents.townsteadPollDue(player, 105L, 200L));
        assertFalse(QuestProgressEvents.hasPendingTownsteadWake(player),
                "wake must be consumed once it actually executes");

        // Normal poll clears a pending wake too.
        QuestProgressEvents.wakeTownsteadPoll(player);
        assertTrue(QuestProgressEvents.townsteadPollDue(player, 305L, 200L));
        assertFalse(QuestProgressEvents.hasPendingTownsteadWake(player));

        // Logout clears pending wake and timestamp.
        QuestProgressEvents.wakeTownsteadPoll(player);
        assertTrue(QuestProgressEvents.hasPendingTownsteadWake(player));
        QuestProgressEvents.forgetTownsteadPlayerState(player);
        assertFalse(QuestProgressEvents.hasPendingTownsteadWake(player));
    }
}
