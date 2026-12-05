package dev.otectus.mcaquests.quest;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.data.BuiltinPack;
import dev.otectus.mcaquests.data.QuestRegistry;
import dev.otectus.mcaquests.state.ActiveQuest;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reviewed corrections to bundled objectives that a held copy can simply continue under, with all of
 * its progress (1.8.1).
 *
 * <p>The sibling of {@link BundledObjectiveMigrations}. That one upgrades requests whose meaning changed
 * — a possession check that became a hand-in starts again with nothing paid. These are corrections that
 * widen what was always meant: Torch the Dark asked for "torches" and accepted only the standing torch
 * block, while a torch on a wall is {@code minecraft:wall_torch}. Its objective now names the
 * {@code mcaquests:ordinary_torches} tag (standing and wall torches, nothing else), and a copy accepted
 * with the old selector keeps its count and its counted positions.
 *
 * <p>The same safeguards as the 1.8.0 upgrade: the loaded definition must come from this mod itself, a
 * datapack's own definition under the same id is left to the ordinary drift protection, and a copy is
 * upgraded only when its saved fingerprints are exactly the reviewed old objective at the listed
 * position and match the current definition everywhere else. Fingerprints are derived through the real
 * codec from the JSON below. A copy matching nothing listed keeps the drift pause, with one log line.
 * Applied once, and marked, from {@link ActiveQuest#resolve}.
 */
public final class BundledCompatibleMigrations {

    /** One reviewed position: the objective the earlier release shipped there and the one shipped now. */
    public record Entry(ResourceLocation questId, int index, String before, String after, String mark) {
    }

    /** What happened to a copy, for the tests and the one log line per outcome. */
    public enum Result {
        NOT_LISTED, CURRENT, UPGRADED, UNRECOGNIZED
    }

    public static final String ORDINARY_TORCHES_1_8_1 = "1.8.1/ordinary-torches";

    private static final Map<ResourceLocation, List<Entry>> ENTRIES = new LinkedHashMap<>();

    static {
        // Torch the Dark: a torch on a wall is minecraft:wall_torch. The tag is exactly the two ordinary
        // torch blocks; soul and redstone torches are not ordinary torches and still do not count.
        put(new Entry(ResourceLocation.fromNamespaceAndPath(McaQuests.MOD_ID, "guard_torch_the_dark"), 0,
                "{\"type\":\"mcaquests:build_near_location\",\"block\":\"minecraft:torch\","
                        + "\"location\":{\"anchor\":\"home_village\"},\"radius\":24,\"count\":12}",
                "{\"type\":\"mcaquests:build_near_location\",\"tag\":\"mcaquests:ordinary_torches\","
                        + "\"location\":{\"anchor\":\"home_village\"},\"radius\":24,\"count\":12}",
                ORDINARY_TORCHES_1_8_1));
    }

    private BundledCompatibleMigrations() {
    }

    private static void put(Entry entry) {
        ENTRIES.computeIfAbsent(entry.questId(), ignored -> new ArrayList<>()).add(entry);
    }

    /** The reviewed entries for a quest id. */
    public static List<Entry> entries(ResourceLocation questId) {
        return ENTRIES.getOrDefault(questId, List.of());
    }

    /** Every reviewed quest id, for the content tests. */
    public static Set<ResourceLocation> questIds() {
        return java.util.Collections.unmodifiableSet(ENTRIES.keySet());
    }

    /** Upgrades {@code active} if it matches a reviewed entry. Never throws. */
    public static Result reconcile(ActiveQuest active, QuestDefinition resolved) {
        List<Entry> entries = ENTRIES.get(active.questId());
        if (entries == null) {
            return Result.NOT_LISTED;
        }
        try {
            Result result = Result.NOT_LISTED;
            for (Entry entry : entries) {
                if (active.hasContentMigration(entry.mark())) {
                    continue;
                }
                result = decide(active, entry, resolved);
            }
            return result;
        } catch (RuntimeException | LinkageError failure) {
            if (REPORTED.add(active.questId() + " threw")) {
                McaQuests.LOGGER.error("[MCA: Quests] Could not check a held copy of '{}' against its 1.8.1 "
                        + "correction; it is left as it was", active.questId(), failure);
            }
            return Result.UNRECOGNIZED;
        }
    }

    private static Result decide(ActiveQuest active, Entry entry, QuestDefinition resolved) {
        List<String> accepted = active.objectiveFingerprints();
        List<String> current = QuestDrift.fingerprints(resolved);
        if (accepted.isEmpty() || QuestDrift.compatible(accepted, current)) {
            return Result.CURRENT; // nothing recorded yet, or already reads the current definition
        }
        String source = QuestRegistry.sourceOf(active.questId()).orElse(null);
        if (!BuiltinPack.isBundledSource(source)) {
            return unrecognized(active, "its definition comes from '" + source
                    + "', not from MCA: Quests itself, so the bundled correction does not apply");
        }
        Optional<String> before = BundledObjectiveMigrations.fingerprint(entry.before());
        Optional<String> after = BundledObjectiveMigrations.fingerprint(entry.after());
        int index = entry.index();
        if (before.isEmpty() || after.isEmpty()) {
            return unrecognized(active, "its reviewed objective " + index + " cannot be read here");
        }
        if (index >= current.size() || !after.get().equals(current.get(index))) {
            return unrecognized(active, "the loaded definition is not the one 1.8.1 ships at objective " + index);
        }
        if (index >= accepted.size() || !before.get().equals(accepted.get(index))) {
            return unrecognized(active, "its saved objective " + index + " is not the reviewed earlier one");
        }
        List<String> upgraded = new ArrayList<>(accepted);
        upgraded.set(index, current.get(index));
        if (!QuestDrift.compatible(upgraded, current)) {
            return unrecognized(active, "another of its objectives changed as well");
        }
        active.setObjectiveFingerprints(upgraded);
        active.addContentMigration(entry.mark());
        if (REPORTED.add(active.questId() + " upgraded")) {
            McaQuests.LOGGER.info("[MCA: Quests] Upgraded a held copy of '{}' to its corrected 1.8.1 objective "
                    + "{}; its progress is kept. (Logged once per quest.)", active.questId(), index);
        }
        return Result.UPGRADED;
    }

    private static Result unrecognized(ActiveQuest active, String why) {
        if (REPORTED.add(active.questId() + " unrecognized " + why)) {
            McaQuests.LOGGER.warn("[MCA: Quests] A held copy of '{}' was not given its 1.8.1 correction: {}. "
                    + "It keeps the usual protection and stays paused as 'definition changed'; an operator can "
                    + "review it with /mcaquests quest rebase <player> {}", active.questId(), why, active.questId());
        }
        return Result.UNRECOGNIZED;
    }

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
}
