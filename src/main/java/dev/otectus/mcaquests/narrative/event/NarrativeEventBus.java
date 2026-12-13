package dev.otectus.mcaquests.narrative.event;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.api.event.NarrativeEventPublishedEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

/**
 * Bounded, idempotent, loop-safe narrative event bus.
 * Guards against duplicate bursts, recursive feedback loops, and cross-mod event cascades.
 */
public final class NarrativeEventBus {

    public static final int MAX_QUEUE_CAPACITY = 512;
    public static final int MAX_RECURSION_DEPTH = 4;
    public static final int MAX_CORRELATION_HOPS = 12;
    private static final int DEDUPE_RING_CAP = 1024;
    private static final int CORRELATION_CAP = 512;

    public enum PublishOutcome {
        QUEUED,
        DEDUPLICATED,
        REJECTED_RECURSION,
        REJECTED_LOOP,
        DROPPED_BACKPRESSURE,
        EXPIRED
    }

    private record Subscription(ResourceLocation id, NarrativeEventFilter filter,
                                BiConsumer<MinecraftServer, NarrativeEvent> listener) {
    }

    private static final List<Subscription> SUBSCRIPTIONS = new CopyOnWriteArrayList<>();
    private static final Deque<NarrativeEvent> PENDING = new ArrayDeque<>();
    private static final Map<String, Long> RECENT_DEDUPE = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > DEDUPE_RING_CAP;
        }
    };
    private static final Map<UUID, Integer> CORRELATION_HOPS = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Integer> eldest) {
            return size() > CORRELATION_CAP;
        }
    };
    private static final Map<UUID, Set<String>> CORRELATION_SIGNATURES = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Set<String>> eldest) {
            return size() > CORRELATION_CAP;
        }
    };
    private static final List<NarrativeEvent> RECENT_HISTORY = new ArrayList<>();
    private static final int RECENT_HISTORY_CAP = 128;

    private static final ThreadLocal<Integer> DISPATCH_DEPTH = ThreadLocal.withInitial(() -> 0);

    private static final AtomicLong PUBLISHED_COUNT = new AtomicLong();
    private static final AtomicLong DEDUPED_COUNT = new AtomicLong();
    private static final AtomicLong DROPPED_BACKPRESSURE = new AtomicLong();
    private static final AtomicLong REJECTED_LOOPS = new AtomicLong();
    private static final AtomicLong PROCESSED_COUNT = new AtomicLong();

    private NarrativeEventBus() {
    }

    public static void subscribe(ResourceLocation id, NarrativeEventFilter filter,
                                 BiConsumer<MinecraftServer, NarrativeEvent> listener) {
        if (id == null || filter == null || listener == null) {
            throw new IllegalArgumentException("Subscription arguments must be non-null");
        }
        SUBSCRIPTIONS.removeIf(s -> s.id().equals(id));
        SUBSCRIPTIONS.add(new Subscription(id, filter, listener));
    }

    public static void unsubscribe(ResourceLocation id) {
        if (id != null) {
            SUBSCRIPTIONS.removeIf(s -> s.id().equals(id));
        }
    }

    public static synchronized PublishOutcome publish(@Nullable MinecraftServer server, NarrativeEvent event) {
        if (event == null || event.typeId() == null) {
            return PublishOutcome.EXPIRED;
        }
        long now = server != null ? server.overworld().getGameTime() : event.gameTime();
        if (event.isExpiredAt(now)) {
            return PublishOutcome.EXPIRED;
        }
        if (DISPATCH_DEPTH.get() >= MAX_RECURSION_DEPTH) {
            REJECTED_LOOPS.incrementAndGet();
            McaQuests.LOGGER.warn("[MCA: Quests] Suppressed recursive narrative event '{}' from '{}' at depth {}",
                    event.typeId(), event.sourceModId(), DISPATCH_DEPTH.get());
            return PublishOutcome.REJECTED_RECURSION;
        }
        // Loop/cycle protection across correlated chains.
        int hops = CORRELATION_HOPS.getOrDefault(event.correlationId(), 0) + 1;
        if (hops > MAX_CORRELATION_HOPS) {
            REJECTED_LOOPS.incrementAndGet();
            McaQuests.LOGGER.warn("[MCA: Quests] Suppressed narrative event '{}' exceeding max correlation hops ({})",
                    event.typeId(), MAX_CORRELATION_HOPS);
            return PublishOutcome.REJECTED_LOOP;
        }
        String sig = event.sourceModId() + "|" + event.typeId();
        Set<String> seenSigs = CORRELATION_SIGNATURES.computeIfAbsent(
                event.correlationId(), k -> ConcurrentHashMap.newKeySet());
        if (event.causeEventId() != null && !seenSigs.add(sig)) {
            REJECTED_LOOPS.incrementAndGet();
            McaQuests.LOGGER.debug("[MCA: Quests] Broke feedback cycle for '{}' in correlation {}",
                    sig, event.correlationId());
            return PublishOutcome.REJECTED_LOOP;
        }
        seenSigs.add(sig);

        // Deduplication within event type's dedupe window.
        if (!event.dedupeKey().isEmpty()) {
            long window = NarrativeEventTypes.get(event.typeId())
                    .map(NarrativeEventType::dedupeWindowTicks)
                    .orElse(600L);
            String dk = event.typeId() + "|" + event.dedupeKey();
            Long prevTick = RECENT_DEDUPE.get(dk);
            if (prevTick != null && (now - prevTick) >= 0L && (now - prevTick) < window) {
                DEDUPED_COUNT.incrementAndGet();
                return PublishOutcome.DEDUPLICATED;
            }
            RECENT_DEDUPE.put(dk, now);
        }

        // Backpressure check.
        if (PENDING.size() >= MAX_QUEUE_CAPACITY) {
            if (event.authoritative() && dropLowestPriorityNonAuthoritative()) {
                // Made room for authoritative external event.
            } else {
                DROPPED_BACKPRESSURE.incrementAndGet();
                return PublishOutcome.DROPPED_BACKPRESSURE;
            }
        }

        CORRELATION_HOPS.put(event.correlationId(), hops);
        PENDING.addLast(event);
        PUBLISHED_COUNT.incrementAndGet();
        if (server != null && NarrativeEventTypes.get(event.typeId())
                .map(NarrativeEventType::persistAcrossReload).orElse(false)) {
            NarrativeEventSavedData.get(server).enqueue(event);
        }
        return PublishOutcome.QUEUED;
    }

    private static boolean dropLowestPriorityNonAuthoritative() {
        var it = PENDING.iterator();
        while (it.hasNext()) {
            if (!it.next().authoritative()) {
                it.remove();
                DROPPED_BACKPRESSURE.incrementAndGet();
                return true;
            }
        }
        return false;
    }

    /** Restores persisted durable events after a world reload (idempotent). */
    public static synchronized void restorePending(MinecraftServer server) {
        NarrativeEventSavedData saved = NarrativeEventSavedData.get(server);
        long now = server.overworld().getGameTime();
        for (NarrativeEvent event : saved.drainExpiredAndSnapshot(now)) {
            if (!PENDING.stream().anyMatch(p -> p.eventId().equals(event.eventId()))) {
                PENDING.addLast(event);
            }
        }
    }

    /** Drains up to {@code maxEvents} on the server thread within the caller's tick budget. */
    public static int drainBudget(@Nullable MinecraftServer server, int maxEvents) {
        if (maxEvents <= 0) {
            return 0;
        }
        int processed = 0;
        while (processed < maxEvents) {
            NarrativeEvent next;
            synchronized (NarrativeEventBus.class) {
                next = PENDING.pollFirst();
            }
            if (next == null) {
                break;
            }
            long now = server != null ? server.overworld().getGameTime() : next.gameTime();
            if (next.isExpiredAt(now)) {
                if (server != null) NarrativeEventSavedData.get(server).remove(next.eventId());
                continue;
            }
            dispatchOne(server, next);
            if (server != null) {
                NarrativeEventSavedData.get(server).remove(next.eventId());
            }
            processed++;
        }
        return processed;
    }

    private static void dispatchOne(@Nullable MinecraftServer server, NarrativeEvent event) {
        int depth = DISPATCH_DEPTH.get();
        DISPATCH_DEPTH.set(depth + 1);
        try {
            synchronized (NarrativeEventBus.class) {
                RECENT_HISTORY.add(event);
                while (RECENT_HISTORY.size() > RECENT_HISTORY_CAP) {
                    RECENT_HISTORY.remove(0);
                }
            }
            PROCESSED_COUNT.incrementAndGet();
            for (Subscription sub : SUBSCRIPTIONS) {
                if (!sub.filter().matches(event)) {
                    continue;
                }
                try {
                    sub.listener().accept(server, event);
                } catch (Throwable t) {
                    McaQuests.LOGGER.error("[MCA: Quests] Narrative event listener '{}' threw on '{}'",
                            sub.id(), event.typeId(), t);
                }
            }
            if (server != null) {
                var view = new dev.otectus.mcaquests.api.narrative.NarrativeEventView(
                        event.eventId(), event.typeId(), event.schemaVersion(), event.sourceModId(),
                        event.authoritative(), event.gameTime(), event.dimension(), event.settlementId(),
                        event.factionId(), event.pos(), event.actorNpcs(), event.subjectPlayers(),
                        event.payload(), event.correlationId(), event.causeEventId());
                MinecraftForge.EVENT_BUS.post(new NarrativeEventPublishedEvent(view));
            }
        } finally {
            DISPATCH_DEPTH.set(depth);
        }
    }

    public static synchronized int pendingCount() {
        return PENDING.size();
    }

    public static synchronized List<NarrativeEvent> recentEvents() {
        return List.copyOf(RECENT_HISTORY);
    }

    public static Stats stats() {
        return new Stats(
                PUBLISHED_COUNT.get(),
                PROCESSED_COUNT.get(),
                DEDUPED_COUNT.get(),
                DROPPED_BACKPRESSURE.get(),
                REJECTED_LOOPS.get(),
                pendingCount());
    }

    /** Clears transient queue and telemetry (server stop / test isolation). */
    public static synchronized void resetForTest() {
        PENDING.clear();
        RECENT_DEDUPE.clear();
        CORRELATION_HOPS.clear();
        CORRELATION_SIGNATURES.clear();
        RECENT_HISTORY.clear();
        PUBLISHED_COUNT.set(0);
        PROCESSED_COUNT.set(0);
        DEDUPED_COUNT.set(0);
        DROPPED_BACKPRESSURE.set(0);
        REJECTED_LOOPS.set(0);
    }

    public record Stats(long published, long processed, long deduplicated,
                        long droppedBackpressure, long rejectedLoops, int pending) {
    }
}
