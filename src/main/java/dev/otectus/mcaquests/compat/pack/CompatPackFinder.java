package dev.otectus.mcaquests.compat.pack;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.CompatRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Mounts the {@link CompatPacks} whose requirements hold, as built-in server datapacks.
 *
 * <p>The repository source runs every time the server data repository is built — at world load and on
 * every {@code /reload} — so it re-probes first and decides again. That is what makes the answer
 * follow the installation rather than the moment the game started: a {@code /reload} after a config
 * change, or a world opened with a different mod set, mounts exactly what is usable now, and a pack
 * that stops being usable simply is not offered on the next build.
 *
 * <p>Mounted at {@link Pack.Position#BOTTOM} and marked built-in, so a datapack an owner installs still
 * wins: our content is a default to be overridden, not a claim on the path.
 */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = McaQuests.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class CompatPackFinder {

    /** Where the folders live inside the jar. */
    private static final String ROOT = "compatpacks";

    private CompatPackFinder() {
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        event.addRepositorySource(consumer -> {
            // Registry contents have frozen by the time a data repository is built, so this is the
            // first point at which "is that dragon actually registered?" has a true answer.
            CompatRegistry registry = CompatRegistry.get();
            registry.reprobeAll("pack_finder", null);

            IModFile modFile = ownModFile();
            if (modFile == null) {
                McaQuests.LOGGER.warn("[MCA: Quests] Could not find this mod's own file; no compat "
                        + "datapack can be mounted.");
                return;
            }
            for (ConditionalCompatPack pack : CompatPacks.all()) {
                if (!pack.isEnabled(registry)) {
                    McaQuests.LOGGER.debug("[MCA: Quests] Compat datapack '{}' is not needed on this "
                            + "installation; not mounting it.", pack.id());
                    continue;
                }
                mount(consumer, modFile, pack);
            }
        });
    }

    private static void mount(java.util.function.Consumer<Pack> consumer, IModFile modFile,
                              ConditionalCompatPack pack) {
        String packId = McaQuests.MOD_ID + "/" + pack.id();
        Path root = modFile.findResource(ROOT, pack.folder());
        Pack built = createPack(packId, pack.id(), root);
        if (built == null) {
            McaQuests.LOGGER.info("[MCA: Quests] Compat datapack '{}' has no readable pack.mcmeta at {}; "
                    + "skipping it.", packId, root);
            return;
        }
        consumer.accept(built);
        McaQuests.LOGGER.info("[MCA: Quests] Mounted compat datapack '{}'.", packId);
    }

    /** Kept separate from mod discovery so resource priority is exercised with a real repository. */
    static Pack createPack(String packId, String descriptionId, Path root) {
        // Built exactly the way NeoForge's own AddPackFindersEvent.addPackFinders builds one, minus
        // its KnownPack: that helper decides at event time, and this pack's answer is only true at
        // repository-build time. No known-pack entry, because the content a client is told to skip
        // syncing must be content it can be assumed to have, and this pack's presence depends on a
        // third mod.
        PackLocationInfo location = new PackLocationInfo(packId,
                Component.translatable("mcaquests.compatpack." + descriptionId),
                PackSource.BUILT_IN,
                Optional.empty());
        return Pack.readMetaAndCreate(location,
                BuiltInPackSource.fromName(path -> new PathPackResources(path, root)),
                PackType.SERVER_DATA,
                new PackSelectionConfig(true, Pack.Position.BOTTOM, false));
    }

    /** This mod's own jar (or classes directory in dev), or {@code null} if FML cannot name it. */
    private static IModFile ownModFile() {
        IModFileInfo info = ModList.get().getModFileById(McaQuests.MOD_ID);
        return info == null ? null : info.getFile();
    }
}
