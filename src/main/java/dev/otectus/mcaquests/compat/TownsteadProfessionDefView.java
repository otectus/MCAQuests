package dev.otectus.mcaquests.compat;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

/**
 * One registered Townstead career definition (1.8.2): its canonical id, the ids that alias it, its display
 * name and its rank names. Lets a quest name a career by any of its spellings and still bind the one
 * career Townstead stores progress under -- without a hard-coded vanilla conversion table, and without
 * merging two mods' careers that happen to share a path.
 *
 * <p><b>Rank names are already resolved text.</b> Townstead 0.8's API hands them over as strings in the
 * server's language, not as translatable components, so a non-English client sees the server's words.
 * Callers keep the numeric rank beside the name for exactly that reason.
 *
 * @param id         the canonical career id, namespace preserved
 * @param aliases    every other id that resolves to this career
 * @param levelNames one name per rank, rank one first; may be empty
 * @param track      the career's progression, empty when it has none
 */
public record TownsteadProfessionDefView(String id, Component displayName, List<String> aliases,
                                         List<String> levelNames, boolean hidden,
                                         Optional<TownsteadProfessionTrackView> track) {

    public TownsteadProfessionDefView {
        aliases = List.copyOf(aliases);
        levelNames = List.copyOf(levelNames);
        track = track == null ? Optional.empty() : track;
    }

    /** The name of one rank, when Townstead named it. */
    public Optional<String> rankName(int rank) {
        return rank >= 1 && rank <= levelNames.size() && !levelNames.get(rank - 1).isBlank()
                ? Optional.of(levelNames.get(rank - 1)) : Optional.empty();
    }

    /** True when {@code careerId} is this career or one of its aliases. */
    public boolean answersTo(String careerId) {
        return id.equals(careerId) || aliases.contains(careerId);
    }
}
