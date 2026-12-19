package dev.otectus.mcaquests.quest.guidance;

import java.util.Set;
import java.util.UUID;
import java.util.LinkedHashSet;

/**
 * The players whose guidance is known to be out of date, coalesced.
 *
 * <p>Guidance used to be recomputed only by the once-a-second pass, so accepting a quest could leave
 * the player without a destination for most of a second — long enough to look broken on a button
 * press. Marking instead of recomputing is what makes that immediate without making it expensive: a
 * turn-in that finishes a chain and starts the next one marks the same player three times and is
 * recomputed once, at the end of the tick.
 *
 * <p>A set of ids rather than of players, because the mutation and the recompute are separated by the
 * rest of the tick and the player may have logged out in between — the drain resolves ids against the
 * live player list and simply skips the ones that are gone. Concurrent because objective handlers can
 * mark from any thread the server dispatches them on.
 */
public final class GuidanceDirtySet {

    private final Set<UUID> marked = new LinkedHashSet<>();

    /** Notes that {@code playerId}'s destinations may have changed. Repeats cost nothing. */
    public synchronized void mark(UUID playerId) {
        if (playerId != null) {
            marked.add(playerId);
        }
    }

    /** Snapshot under the same lock as mark. Journal pushes still consume the entire snapshot. */
    public synchronized Set<UUID> drain() {
        if (marked.isEmpty()) return Set.of();
        Set<UUID> batch = new LinkedHashSet<>(marked);
        marked.clear();
        return batch;
    }

    /** FIFO keeps repeated changes from moving an already waiting player to the back. */
    public synchronized UUID poll() {
        if (marked.isEmpty()) return null;
        var entries = marked.iterator();
        UUID id = entries.next();
        entries.remove();
        return id;
    }

    public synchronized int size() {
        return marked.size();
    }

    /** Whether anything is waiting, so the common tick can return without allocating. */
    public synchronized boolean isEmpty() {
        return marked.isEmpty();
    }
}
