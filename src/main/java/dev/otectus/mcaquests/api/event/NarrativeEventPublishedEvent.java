package dev.otectus.mcaquests.api.event;

import dev.otectus.mcaquests.api.narrative.NarrativeEventView;
import net.minecraftforge.eventbus.api.Event;

/**
 * Fired on the server Forge event bus when a narrative event is dispatched by {@code NarrativeEventBus}.
 */
public class NarrativeEventPublishedEvent extends Event {

    private final NarrativeEventView event;

    public NarrativeEventPublishedEvent(NarrativeEventView event) {
        this.event = event;
    }

    public NarrativeEventView getEvent() {
        return event;
    }
}
