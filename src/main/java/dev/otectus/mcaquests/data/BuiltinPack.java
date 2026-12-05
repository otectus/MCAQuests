package dev.otectus.mcaquests.data;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.McaQuestsConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Honours {@code enableDefaultQuestPack}, the switch that turns off the content this mod ships with.
 *
 * <p>It was declared and documented from the first release — "Load the 165 built-in quests. Set false to
 * ship only your own datapack quests" — and read by absolutely nothing. A server owner who wanted only
 * their own content had no way to get it short of editing the jar. The quest, project, situation, title,
 * tier-ladder and voice-pool loaders each pass their files through {@link #filter} first.
 *
 * <h2>What "built-in" means</h2>
 *
 * <p>Not "in the {@code mcaquests} namespace": a datapack is allowed to <em>override</em> a bundled file
 * by putting its own version at the same path, and that override is the author's content, not ours. So the
 * test is which pack actually won the merge: the winning resource's source pack id, which
 * {@link #isBundledSource} recognises however the loader spells this mod's jar. That includes the
 * optional-mod packs embedded in the jar ({@code mcaquests/<id>}), which are content this mod ships too.
 *
 * <p>Until 1.8.0 the test looked for a {@code mod:mcaquests} pack id, which neither loader reports: Forge
 * 1.20.1 names a mod's resources after its jar file and NeoForge 1.21.1 names them {@code mod/mcaquests}.
 * Nothing was ever recognised as built-in, so turning the switch off dropped nothing.
 *
 * <p>A file whose source cannot be determined is <b>kept</b>. Silently dropping content because a
 * resource-pack implementation named itself unexpectedly would be a far worse failure than loading a
 * built-in the owner asked to be rid of.
 */
public final class BuiltinPack {

    /** A {@code mod:<modid>} pack id, the spelling this class once expected; still accepted. */
    private static final String MOD_SOURCE_PREFIX = "mod:";

    private BuiltinPack() {
    }

    /**
     * Whether a resource's source pack id names content this mod ships (1.8.0): the mod jar itself, or
     * one of the compat datapacks embedded in it ({@code CompatPackFinder} mounts those as
     * {@code mcaquests/<id>}).
     *
     * <p>A resource reports the id of the {@code PackResources} it came out of, and the loaders spell the
     * jar's differently. Forge 1.20.1 builds a mod's resources as {@code PathPackResources} named after the
     * jar's <em>file name</em> ({@code mcaquests-1.8.0.jar}, or whatever the file was renamed to), which is
     * why that name is looked up rather than guessed; NeoForge 1.21.1 names them {@code mod/<modid>}
     * (several mods sharing one file joined with commas). The {@code mod:<modid>} pack id is accepted too.
     * A datapack is named after itself and matches none of these.
     */
    public static boolean isBundledSource(@Nullable String sourcePackId) {
        return isBundledSource(sourcePackId, ownJarName());
    }

    /** As {@link #isBundledSource(String)}, with the jar's file name supplied rather than looked up. */
    static boolean isBundledSource(@Nullable String sourcePackId, @Nullable String ownJarName) {
        if (sourcePackId == null) {
            return false;
        }
        if (sourcePackId.startsWith(McaQuests.MOD_ID + "/")) {
            return true;
        }
        if (ownJarName != null && !ownJarName.isEmpty() && sourcePackId.equals(ownJarName)) {
            return true;
        }
        String mods;
        if (sourcePackId.startsWith(MOD_SOURCE_PREFIX)) {
            mods = sourcePackId.substring(MOD_SOURCE_PREFIX.length());
        } else if (sourcePackId.startsWith("mod/")) {
            mods = sourcePackId.substring("mod/".length());
        } else {
            return false;
        }
        for (String mod : mods.split(",")) {
            if (McaQuests.MOD_ID.equals(mod.trim())) {
                return true;
            }
        }
        return false;
    }

    /** The file this mod was loaded from, once known; never cached while the mod list cannot say. */
    @Nullable
    private static volatile String ownJarName;

    @Nullable
    private static String ownJarName() {
        String known = ownJarName;
        if (known != null) {
            return known;
        }
        try {
            net.neoforged.fml.ModList mods = net.neoforged.fml.ModList.get();
            var file = mods == null ? null : mods.getModFileById(McaQuests.MOD_ID);
            known = file == null ? null : file.getFile().getFileName();
        } catch (RuntimeException | LinkageError unavailable) {
            known = null;
        }
        if (known != null) {
            ownJarName = known;
        }
        return known;
    }

    /**
     * Drops this mod's own bundled definitions when {@code enableDefaultQuestPack} is off.
     *
     * <p>Returns {@code files} unchanged when the switch is on, which is the overwhelmingly common case
     * and costs nothing. Read at every datapack load, so a change takes effect at the next {@code /reload}
     * or restart.
     */
    public static <T> Map<ResourceLocation, T> filter(Map<ResourceLocation, T> files,
                                                      ResourceManager manager, String directory) {
        if (McaQuestsConfig.COMMON.enableDefaultQuestPack.get()) {
            return files;
        }
        return dropBundled(files, manager, directory, ownJarName());
    }

    /**
     * The filter with the switch off and the jar's file name supplied, which is what the tests drive
     * against real packs.
     *
     * <p>Says what it did every time it runs, dropped or not: an owner who turned the switch off should be
     * able to see that it took, and "skipped 0" is how a mis-recognised pack would show itself.
     */
    static <T> Map<ResourceLocation, T> dropBundled(Map<ResourceLocation, T> files,
                                                    @Nullable ResourceManager manager, String directory,
                                                    @Nullable String ownJarName) {
        Map<ResourceLocation, T> kept = new LinkedHashMap<>();
        int dropped = 0;
        int overrides = 0;
        for (Map.Entry<ResourceLocation, T> entry : files.entrySet()) {
            if ("mcaquests/quests".equals(directory)
                    && dev.otectus.mcaquests.quest.external.ExternalContracts.isExternalDefinition(entry.getKey())) {
                kept.put(entry.getKey(), entry.getValue());
                continue;
            }
            Origin origin = origin(manager, directory, entry.getKey(), ownJarName);
            if (origin == Origin.BUNDLED) {
                dropped++;
                continue;
            }
            if (origin == Origin.OVERRIDE) {
                overrides++;
            }
            kept.put(entry.getKey(), entry.getValue());
        }
        McaQuests.LOGGER.info("[MCA: Quests] enableDefaultQuestPack is off: skipped {} built-in {} definition(s); "
                        + "kept {} datapack override(s) of built-in files and {} other definition(s).",
                dropped, directory, overrides, kept.size() - overrides);
        return kept;
    }

    /** Where the file that won the merge for one definition came from. */
    enum Origin {
        /** This mod's jar or one of its embedded packs: skipped while the switch is off. */
        BUNDLED,
        /** A datapack's own version of a file this mod also ships: the author's, so kept. */
        OVERRIDE,
        /** Anything else, including a file whose source cannot be determined: kept. */
        OTHER
    }

    /**
     * Whether the winning resource behind this id came out of this mod.
     *
     * <p>{@code SimpleJsonResourceReloadListener} hands its subclasses a merged map with the file
     * extension already stripped, so the full path has to be rebuilt to ask the manager about it. The
     * winner is {@code getResource}'s answer, the top of the stack; the rest of the stack is consulted only
     * to tell an override of a built-in file from a datapack's own file, for the log line.
     */
    static Origin origin(@Nullable ResourceManager manager, String directory, ResourceLocation id,
                         @Nullable String ownJarName) {
        if (manager == null) {
            return Origin.OTHER;
        }
        ResourceLocation path = ResourceLocation.fromNamespaceAndPath(id.getNamespace(),
                directory + "/" + id.getPath() + ".json");
        Optional<Resource> winner = manager.getResource(path);
        if (winner.isEmpty()) {
            return Origin.OTHER;
        }
        if (isBundledSource(winner.get().sourcePackId(), ownJarName)) {
            return Origin.BUNDLED;
        }
        for (Resource candidate : manager.getResourceStack(path)) {
            if (isBundledSource(candidate.sourcePackId(), ownJarName)) {
                return Origin.OVERRIDE;
            }
        }
        return Origin.OTHER;
    }
}
