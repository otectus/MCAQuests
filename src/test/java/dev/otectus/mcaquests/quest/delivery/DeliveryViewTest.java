package dev.otectus.mcaquests.quest.delivery;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryViewTest {
    private static DeliveryView proof(int shown, int held, boolean live) {
        return new DeliveryView(ResourceLocation.tryParse("test:proof"), null, 0, Component.literal("book"),
                shown, 1, held, Component.literal("resident"), null, true, false, true, null, live);
    }

    @Test
    void showingNeedsAcknowledgementWhileInventoryProofTracksPossession() {
        assertFalse(proof(0, 1, false).satisfied());
        assertTrue(proof(1, 0, false).satisfied());
        assertTrue(proof(0, 1, true).withReason(null).satisfied());
        assertFalse(proof(0, 0, true).satisfied());
    }
}
