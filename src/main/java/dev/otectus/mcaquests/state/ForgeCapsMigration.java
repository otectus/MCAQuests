package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-shot import of 1.20.1 Forge player quest data on world upgrade (spec section 15.3).
 *
 * <p>Tries live {@code <uuid>.dat} then backup {@code <uuid>.dat_old} into isolated scratch
 * candidates before committing to the live attachment. Precedence is {@code IMPORTED > FAILED > ABSENT}:
 * any read or decode failure keeps the import unresolved and retryable on subsequent logins instead
 * of caching an erroneous {@code ABSENT} outcome or partially mutating the player's attachment.
 */
@EventBusSubscriber(modid = McaQuests.MOD_ID)
public final class ForgeCapsMigration {

    private static final Set<UUID> CHECKED_THIS_SESSION = ConcurrentHashMap.newKeySet();

    /** What looking for the legacy blob in a player file established. */
    enum Outcome {
        /** Legacy data was found, validated in scratch state, and adopted into the attachment. */
        IMPORTED,
        /** All candidates were inspected cleanly and carried no legacy quest data. */
        ABSENT,
        /** At least one candidate failed to read or decode, so whether legacy data exists remains open. */
        FAILED
    }

    private ForgeCapsMigration() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        try {
            PlayerQuestData data = player.getData(QuestAttachments.PLAYER_QUESTS);
            if (!data.isEmpty() || data.migratedFromForge()) {
                return; // NeoForge-era data (or a prior import, or quarantined root) already exists; never overwrite it.
            }
            MinecraftServer server = player.getServer();
            if (server == null || CHECKED_THIS_SESSION.contains(player.getUUID())) {
                return;
            }
            Outcome outcome = importLegacyData(
                    server.getWorldPath(LevelResource.PLAYER_DATA_DIR),
                    player.getUUID(),
                    data,
                    server.registryAccess());
            if (outcome != Outcome.FAILED) {
                // Only IMPORTED or confirmed ABSENT settles the session check; FAILED stays retryable.
                CHECKED_THIS_SESSION.add(player.getUUID());
            } else {
                McaQuests.LOGGER.warn("[MCA: Quests] Legacy Forge import for {} remains unresolved (FAILED); "
                        + "will retry on next login once player files are repaired.", player.getUUID());
            }
        } catch (Throwable t) {
            McaQuests.LOGGER.error("[MCA: Quests] Failed to import legacy Forge quest data for {}; "
                    + "continuing with empty quest state and leaving import retryable.", event.getEntity().getUUID(), t);
        }
    }

    /** The session cache is only valid for the world it was built against. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CHECKED_THIS_SESSION.clear();
    }

    static Outcome importLegacyData(Path playerDataDir, UUID uuid, PlayerQuestData data) {
        return importLegacyData(playerDataDir, uuid, data,
                ServerRegistries.provider().orElse(RegistryAccess.EMPTY));
    }

    /**
     * Looks for {@code uuid}'s legacy quest blob in {@code playerDataDir}, trying the live
     * {@code <uuid>.dat} first and vanilla's {@code <uuid>.dat_old} backup second into separate
     * scratch instances. Never merges partial candidates and never mutates {@code data} on failure.
     *
     * <p>Precedence: {@link Outcome#IMPORTED} wins over everything; otherwise any {@link Outcome#FAILED}
     * wins over {@link Outcome#ABSENT} so a corrupt candidate plus a missing/rewritten sibling stays
     * retryable after operator repair.
     */
    static Outcome importLegacyData(Path playerDataDir, UUID uuid, PlayerQuestData data,
                                    HolderLookup.Provider registries) {
        Path live = playerDataDir.resolve(uuid + ".dat");
        Path backup = playerDataDir.resolve(uuid + ".dat_old");

        PlayerQuestData liveScratch = new PlayerQuestData();
        Outcome fromLive;
        try {
            fromLive = readLegacyBlob(live, uuid, liveScratch, registries);
        } catch (Throwable t) {
            fromLive = Outcome.FAILED;
            McaQuests.LOGGER.error("[MCA: Quests] Could not read {} while looking for 1.20.1 Forge quest "
                            + "data for {}; trying the {} backup instead.",
                    live.getFileName(), uuid, backup.getFileName(), t);
        }
        if (fromLive == Outcome.IMPORTED) {
            data.adoptFrom(liveScratch, true);
            data.markMigratedFromForge();
            return Outcome.IMPORTED;
        }

        PlayerQuestData backupScratch = new PlayerQuestData();
        Outcome fromBackup;
        try {
            fromBackup = readLegacyBlob(backup, uuid, backupScratch, registries);
        } catch (Throwable t) {
            fromBackup = Outcome.FAILED;
            McaQuests.LOGGER.error("[MCA: Quests] Could not read {} while looking for 1.20.1 Forge quest "
                            + "data for {}; import remains unresolved and will retry on next login.",
                    backup.getFileName(), uuid, t);
        }
        if (fromBackup == Outcome.IMPORTED) {
            data.adoptFrom(backupScratch, true);
            data.markMigratedFromForge();
            return Outcome.IMPORTED;
        }
        if (fromLive == Outcome.FAILED || fromBackup == Outcome.FAILED) {
            return Outcome.FAILED;
        }
        return Outcome.ABSENT;
    }

    /** Reads one raw player file into an isolated scratch target. */
    private static Outcome readLegacyBlob(Path file, UUID uuid, PlayerQuestData scratch,
                                          HolderLookup.Provider registries) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Outcome.ABSENT;
        }
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        CandidateResult result = decodeFromForgeCaps(root, scratch, registries);
        if (result == CandidateResult.ABSENT) {
            return Outcome.ABSENT;
        }
        if (result == CandidateResult.FAILED) {
            McaQuests.LOGGER.error("[MCA: Quests] Legacy Forge quest blob in {} for {} failed validation/decode; "
                    + "leaving live attachment untouched.", file.getFileName(), uuid);
            return Outcome.FAILED;
        }
        McaQuests.LOGGER.info("[MCA: Quests] Imported 1.20.1 Forge quest data (ForgeCaps -> attachment) "
                + "for player {} from {}", uuid, file.getFileName());
        return Outcome.IMPORTED;
    }

    private enum CandidateResult { IMPORTED, ABSENT, FAILED }

    private static CandidateResult decodeFromForgeCaps(CompoundTag playerFileRoot, PlayerQuestData target,
                                                       HolderLookup.Provider registries) {
        if (playerFileRoot == null || !playerFileRoot.contains("ForgeCaps", Tag.TAG_COMPOUND)) {
            return CandidateResult.ABSENT;
        }
        CompoundTag caps = playerFileRoot.getCompound("ForgeCaps");
        String key = QuestAttachments.ID.toString();
        if (!caps.contains(key)) {
            return CandidateResult.ABSENT;
        }
        if (!caps.contains(key, Tag.TAG_COMPOUND)) {
            return CandidateResult.FAILED;
        }
        int legacyDataVersion = playerFileRoot.contains("DataVersion", Tag.TAG_INT)
                ? playerFileRoot.getInt("DataVersion")
                : -1;
        PlayerQuestData scratch = new PlayerQuestData();
        if (!scratch.loadLegacyForgeChecked(registries, caps.getCompound(key), legacyDataVersion)) {
            return CandidateResult.FAILED;
        }
        target.adoptFrom(scratch, true);
        target.markMigratedFromForge();
        return CandidateResult.IMPORTED;
    }

    static boolean importFromForgeCaps(CompoundTag playerFileRoot, PlayerQuestData data) {
        return importFromForgeCaps(playerFileRoot, data,
                ServerRegistries.provider().orElse(RegistryAccess.EMPTY));
    }

    /**
     * Loads the legacy {@code ForgeCaps -> mcaquests:player_quests} tag from a raw player-file root into
     * a scratch instance and atomically adopts it into {@code data} on success. Never partially mutates
     * {@code data} on malformed/unsupported input.
     *
     * @return true when legacy data was found, validated, and imported
     */
    static boolean importFromForgeCaps(CompoundTag playerFileRoot, PlayerQuestData data,
                                       HolderLookup.Provider registries) {
        return decodeFromForgeCaps(playerFileRoot, data, registries) == CandidateResult.IMPORTED;
    }
}
