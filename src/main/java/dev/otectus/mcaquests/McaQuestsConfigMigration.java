package dev.otectus.mcaquests;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * One-time repair of a {@code mcaquests-common.toml} written by a release whose spec nested most of
 * its sections under {@code [rewards]} / {@code [rewards.rewards]} and duplicated {@code compat}
 * segments (up to {@code [rewards.rewards.compat.compat.compat.townstead]}).
 *
 * <p>Called from the mod constructor before registering {@code COMMON_SPEC}, so existing server
 * overrides are relocated to their canonical top-level tables before the config loader validates and
 * corrects the file. A backup of the pre-migration file is preserved at {@code mcaquests-common.toml.bak}.
 */
public final class McaQuestsConfigMigration {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Appended to the config file's name for the copy kept of the file as it was before migration. */
    static final String BACKUP_SUFFIX = ".bak";

    private static final List<String> REWARDS = List.of("rewards");
    private static final List<String> COMPAT = List.of("compat");

    /** The two tables that belong directly under {@code [rewards]}; found there, they stay there. */
    private static final Map<String, List<String>> SECTIONS_OF_REWARDS = Map.of(
            "currency", List.of("rewards", "currency"),
            "reputation", List.of("rewards", "reputation"));

    private record StrayContainer(List<String> path, List<String> target, Map<String, List<String>> overrides) {
        List<String> destinationOf(String child) {
            return overrides.getOrDefault(child, append(target, child));
        }
    }

    /**
     * Ordered oldest-era to newest-era so if a file somehow contains entries from multiple legacy eras,
     * the newer era's values (which were actively read) are applied last and win:
     * <ul>
     *   <li>1.4.x single-{@code rewards} era ({@code rewards.*}, {@code rewards.compat.*},
     *       {@code rewards.compat.compat.*})</li>
     *   <li>1.5.x–1.7.0 double-{@code rewards} era ({@code rewards.rewards.*},
     *       {@code rewards.rewards.compat.*}, {@code rewards.rewards.compat.compat.*})</li>
     *   <li>1.7.1–2.0.5 triple-{@code compat} era ({@code rewards.rewards.compat.compat.compat.*})</li>
     * </ul>
     */
    private static final List<StrayContainer> STRAY_CONTAINERS = List.of(
            new StrayContainer(List.of("rewards", "compat", "compat"), COMPAT, Map.of()),
            new StrayContainer(List.of("rewards", "compat"), COMPAT, Map.of()),
            new StrayContainer(REWARDS, List.of(), SECTIONS_OF_REWARDS),
            new StrayContainer(List.of("rewards", "rewards", "compat", "compat"), COMPAT, Map.of()),
            new StrayContainer(List.of("rewards", "rewards", "compat", "compat", "compat"), COMPAT, Map.of()),
            new StrayContainer(List.of("rewards", "rewards", "compat"), COMPAT, Map.of()),
            new StrayContainer(List.of("rewards", "rewards"), List.of(), SECTIONS_OF_REWARDS));

    /** Deepest first, so emptying a nested container lets its parent be pruned in the same pass. */
    private static final List<StrayContainer> PRUNE_ORDER = STRAY_CONTAINERS.stream()
            .sorted(Comparator.comparingInt((StrayContainer container) -> container.path().size()).reversed())
            .toList();

    /** One table to move: where it is, where it belongs. */
    record Move(List<String> source, List<String> target) {
        @Override
        public String toString() {
            return String.join(".", source) + " -> " + String.join(".", target);
        }
    }

    private McaQuestsConfigMigration() {
    }

    /**
     * Moves every stray section of {@code file} to its canonical path, if the file has any.
     *
     * @param file the common config file; need not exist, in which case nothing happens
     * @return whether the file was rewritten
     */
    public static boolean migrateCommon(Path file) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try (CommentedFileConfig config = CommentedFileConfig.builder(file, TomlFormat.instance())
                .sync().preserveInsertionOrder().writingMode(WritingMode.REPLACE).build()) {
            config.load();
            if (plan(config).isEmpty()) {
                return false;
            }
            Path backup = backupPath(file);
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            List<Move> moves = relocate(config);
            config.save();
            LOGGER.info("[MCA: Quests] {} kept its settings under [rewards], where an earlier release put them; "
                            + "moved {} section(s) to where CONFIG.md documents them ({}). The file as it was is "
                            + "kept beside it as {}.",
                    file.getFileName(), moves.size(), joined(moves), backup.getFileName());
            for (StrayContainer container : STRAY_CONTAINERS) {
                if (!container.path().equals(REWARDS)
                        && config.get(container.path()) instanceof CommentedConfig remaining) {
                    LOGGER.warn("[MCA: Quests] [{}] still holds {}, which belongs to no known section; the config "
                            + "loader will drop it.", String.join(".", container.path()), remaining.valueMap().keySet());
                }
            }
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[MCA: Quests] Could not migrate {} from its legacy layout. The config loader will reset "
                    + "the sections it cannot place to their defaults and keep its own backup; please report "
                    + "this with the file attached.", file, e);
            return false;
        }
    }

    static Path backupPath(Path file) {
        return file.resolveSibling(file.getFileName() + BACKUP_SUFFIX);
    }

    /**
     * Every table that sits in a stray container and belongs somewhere else, in the order it would be
     * moved. Reads only; an empty plan means the file is already in the documented layout.
     */
    static List<Move> plan(UnmodifiableConfig root) {
        List<Move> moves = new ArrayList<>();
        for (StrayContainer container : STRAY_CONTAINERS) {
            if (!(root.get(container.path()) instanceof UnmodifiableConfig stray)) {
                continue;
            }
            for (Map.Entry<String, Object> entry : stray.valueMap().entrySet()) {
                String name = entry.getKey();
                List<String> source = append(container.path(), name);
                List<String> target = container.destinationOf(name);
                if (entry.getValue() instanceof UnmodifiableConfig
                        && !isStrayContainer(source)
                        && !source.equals(target)) {
                    moves.add(new Move(source, target));
                }
            }
        }
        return moves;
    }

    /**
     * Carries out {@link #plan} on {@code root}, then prunes the containers left empty. Package-private
     * so the rule can be exercised on an in-memory config.
     */
    static List<Move> relocate(CommentedConfig root) {
        List<Move> moves = plan(root);
        for (Move move : moves) {
            CommentedConfig table = root.get(move.source());
            if (table != null) {
                mergeInto(root, move.target(), table);
                root.remove(move.source());
            }
        }
        for (StrayContainer container : PRUNE_ORDER) {
            if (root.get(container.path()) instanceof CommentedConfig stray && stray.isEmpty()) {
                root.remove(container.path());
            }
        }
        return moves;
    }

    private static void mergeInto(CommentedConfig root, List<String> target, CommentedConfig table) {
        if (root.get(target) instanceof CommentedConfig existing) {
            for (Map.Entry<String, Object> entry : table.valueMap().entrySet()) {
                List<String> key = List.of(entry.getKey());
                Object value = entry.getValue();
                if (value instanceof CommentedConfig subTable && existing.get(key) instanceof CommentedConfig) {
                    mergeInto(existing, key, subTable);
                } else {
                    existing.set(key, value);
                }
                String comment = table.getComment(key);
                if (comment != null) {
                    existing.setComment(key, comment);
                }
            }
        } else {
            root.set(target, table);
        }
    }

    private static boolean isStrayContainer(List<String> path) {
        return STRAY_CONTAINERS.stream().anyMatch(container -> container.path().equals(path));
    }

    private static String joined(List<Move> moves) {
        return String.join(", ", moves.stream().map(Move::toString).toList());
    }

    private static List<String> append(List<String> path, String name) {
        List<String> result = new ArrayList<>(path);
        result.add(name);
        return List.copyOf(result);
    }
}
