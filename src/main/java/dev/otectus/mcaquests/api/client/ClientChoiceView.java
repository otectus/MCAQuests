package dev.otectus.mcaquests.api.client;

import net.minecraft.network.chat.Component;

/**
 * Immutable client-side read-only view of a pending branching choice on an active quest (2.0.0).
 */
public record ClientChoiceView(
        String choiceId,
        Component label,
        Component tooltip,
        boolean available,
        Component unavailableReason) {
}
