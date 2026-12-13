package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventFilter;
import dev.otectus.mcaquests.narrative.event.NarrativeEventSavedData;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NarrativeEventBusTest {

    private static final ResourceLocation SUB_A = ResourceLocation.fromNamespaceAndPath("mcaquests", "test_sub_a");
    private static final ResourceLocation SUB_CYCLE = ResourceLocation.fromNamespaceAndPath("mcaquests", "test_sub_cycle");

    @BeforeEach
    void setup() {
        NarrativeEventTypes.bootstrap();
        NarrativeEventBus.resetForTest();
    }

    @AfterEach
    void teardown() {
        NarrativeEventBus.unsubscribe(SUB_A);
        NarrativeEventBus.unsubscribe(SUB_CYCLE);
        NarrativeEventBus.resetForTest();
    }

    @Test
    @DisplayName("deduplicates repeated events within window and drains within budget")
    void dedupeAndBudget() {
        AtomicInteger seen = new AtomicInteger();
        NarrativeEventBus.subscribe(SUB_A, NarrativeEventFilter.ofType(NarrativeEventTypes.TRADE_DISRUPTED.id()),
                (srv, ev) -> seen.incrementAndGet());

        NarrativeEvent e1 = NarrativeEvent.builder(NarrativeEventTypes.TRADE_DISRUPTED.id())
                .gameTime(100L).dedupeKey("route-1").build();
        NarrativeEvent e2 = NarrativeEvent.builder(NarrativeEventTypes.TRADE_DISRUPTED.id())
                .gameTime(150L).dedupeKey("route-1").build();
        NarrativeEvent e3 = NarrativeEvent.builder(NarrativeEventTypes.TRADE_DISRUPTED.id())
                .gameTime(150L).dedupeKey("route-2").build();

        assertEquals(NarrativeEventBus.PublishOutcome.QUEUED, NarrativeEventBus.publish(null, e1));
        assertEquals(NarrativeEventBus.PublishOutcome.DEDUPLICATED, NarrativeEventBus.publish(null, e2));
        assertEquals(NarrativeEventBus.PublishOutcome.QUEUED, NarrativeEventBus.publish(null, e3));

        assertEquals(1, NarrativeEventBus.drainBudget(null, 1));
        assertEquals(1, seen.get());
        assertEquals(1, NarrativeEventBus.drainBudget(null, 5));
        assertEquals(2, seen.get());
    }

    @Test
    @DisplayName("blocks recursive event cascades and cross-mod correlation cycles")
    void breaksRecursiveAndCorrelatedLoops() {
        AtomicInteger dispatched = new AtomicInteger();
        NarrativeEventBus.subscribe(SUB_CYCLE, NarrativeEventFilter.any(), (srv, ev) -> {
            dispatched.incrementAndGet();
            NarrativeEvent follow = NarrativeEvent.builder(NarrativeEventTypes.SETTLEMENT_SHORTAGE.id())
                    .sourceModId("testmod")
                    .gameTime(ev.gameTime() + 1)
                    .correlationId(ev.correlationId())
                    .causeEventId(ev.eventId())
                    .build();
            NarrativeEventBus.publish(null, follow);
        });

        UUID corr = UUID.randomUUID();
        NarrativeEvent root = NarrativeEvent.builder(NarrativeEventTypes.SETTLEMENT_SHORTAGE.id())
                .sourceModId("testmod")
                .gameTime(10L)
                .correlationId(corr)
                .build();

        assertEquals(NarrativeEventBus.PublishOutcome.QUEUED, NarrativeEventBus.publish(null, root));
        // Drain cycles; cycle detector stops after first re-emission of same (sourceMod, type) in correlation.
        for (int i = 0; i < 10; i++) {
            NarrativeEventBus.drainBudget(null, 10);
        }
        assertTrue(dispatched.get() <= 2, "Cycle detector must stop ping-pong loops quickly, saw " + dispatched.get());
        assertTrue(NarrativeEventBus.stats().rejectedLoops() >= 1);
    }

    @Test
    @DisplayName("NarrativeEventSavedData round-trips pending events cleanly")
    void savedDataRoundTrip() {
        NarrativeEvent ev = NarrativeEvent.builder(NarrativeEventTypes.ARTIFACT_DISCOVERED.id())
                .sourceModId("rpg_lore")
                .gameTime(500L)
                .settlementId(4)
                .put("lore_id", "rpg_lore:ancient_tome")
                .build();
        NarrativeEventSavedData data = new NarrativeEventSavedData();
        data.enqueue(ev);

        NarrativeEventSavedData reloaded = NarrativeEventSavedData.load(data.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertEquals(1, reloaded.size());
        NarrativeEvent restored = reloaded.drainExpiredAndSnapshot(600L).get(0);
        assertEquals(ev.eventId(), restored.eventId());
        assertEquals("rpg_lore:ancient_tome", restored.payload().get("lore_id"));
    }
}
