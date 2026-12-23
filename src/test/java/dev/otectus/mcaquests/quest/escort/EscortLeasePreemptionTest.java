package dev.otectus.mcaquests.quest.escort;

import net.minecraft.world.entity.npc.Villager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link EscortMovement} publishes {@code mcaquests:escort} PersistentData while active,
 * clears it on release, and yields whenever {@code mcacrime:detained} is set (XM-007).
 */
class EscortLeasePreemptionTest {

    @AfterEach
    void clearAll() {
        EscortMovement.clearAll();
    }

    @Test
    @DisplayName("mcaquests:escort marker publishes, clears on release, and yields to mcacrime:detained")
    void escortMarkerAndDetentionPreemption() throws Exception {
        Villager villager = allocateVillager();

        assertFalse(EscortMovement.isDetained(villager));
        assertFalse(villager.getPersistentData().getBoolean(EscortMovement.ESCORT_LEASE_KEY));

        EscortMovement.markEscorting(villager);
        assertTrue(villager.getPersistentData().getBoolean(EscortMovement.ESCORT_LEASE_KEY),
                "active escort must publish mcaquests:escort");

        // Crime detention preempts escort and clears the marker cleanly on release.
        villager.getPersistentData().putBoolean(EscortMovement.CRIME_DETAINED_KEY, true);
        assertTrue(EscortMovement.isDetained(villager));
        EscortMovement.releaseEntity(villager);
        assertFalse(villager.getPersistentData().contains(EscortMovement.ESCORT_LEASE_KEY),
                "releaseEntity must clear mcaquests:escort");

        // Cannot re-mark while mcacrime:detained is active.
        EscortMovement.markEscorting(villager);
        assertFalse(villager.getPersistentData().getBoolean(EscortMovement.ESCORT_LEASE_KEY),
                "markEscorting must yield while mcacrime:detained is true");

        // Once detention clears, escort marker can be published again.
        villager.getPersistentData().remove(EscortMovement.CRIME_DETAINED_KEY);
        assertFalse(EscortMovement.isDetained(villager));
        EscortMovement.markEscorting(villager);
        assertTrue(villager.getPersistentData().getBoolean(EscortMovement.ESCORT_LEASE_KEY));
        EscortMovement.clearEscorting(villager);
        assertFalse(villager.getPersistentData().contains(EscortMovement.ESCORT_LEASE_KEY));
    }

    private static Villager allocateVillager() throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        return (Villager) unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(theUnsafe.get(null), Villager.class);
    }
}
