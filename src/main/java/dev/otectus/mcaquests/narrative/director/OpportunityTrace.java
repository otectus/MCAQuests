package dev.otectus.mcaquests.narrative.director;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Bounded diagnostic ring buffer recording why candidate story archetypes and opportunities were
 * selected or rejected by {@link NarrativeDirector}.
 */
public final class OpportunityTrace {

    public static final int CAPACITY = 128;

    public record Entry(
            long gameTime,
            ResourceLocation archetypeId,
            UUID circumstanceId,
            OptionalInt settlementId,
            boolean accepted,
            String reason,
            double weight,
            List<NarrativeWeights.WeightFactor> breakdown) {
    }

    private static final List<Entry> RING = new ArrayList<>(CAPACITY);

    private OpportunityTrace() {
    }

    public static synchronized void record(Entry entry) {
        if (entry == null) return;
        RING.add(entry);
        while (RING.size() > CAPACITY) {
            RING.remove(0);
        }
    }

    public static synchronized List<Entry> recent(int limit) {
        if (RING.isEmpty() || limit <= 0) return List.of();
        int from = Math.max(0, RING.size() - limit);
        return List.copyOf(RING.subList(from, RING.size()));
    }

    public static synchronized void clear() {
        RING.clear();
    }
}
