package dev.otectus.mcaquests.api.integration;

import dev.otectus.mcaquests.api.narrative.NarrativeEventView;
import net.minecraft.resources.ResourceLocation;

/**
 * Contract for external mods participating in the versioned narrative event bus.
 */
public interface NarrativeEventPublisher {

    String publisherId();

    default void onEventDispatched(NarrativeEventView event) {
    }

    default boolean acceptsType(ResourceLocation typeId) {
        return false;
    }
}
