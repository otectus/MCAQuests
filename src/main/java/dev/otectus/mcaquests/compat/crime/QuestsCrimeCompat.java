package dev.otectus.mcaquests.compat.crime;

import dev.otectus.mcacrime.api.McaCrimeApi;
import dev.otectus.mcacrime.crime.Band;
import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.compat.CrimeBridge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;

import java.util.Locale;
import java.util.Optional;

/**
 * The MCA: Crime half of the bridge — the only classes in this mod that name a {@code mcacrime} type
 * live in this package (1.7.1).
 *
 * <p>Loaded by name from {@link CrimeBridge#init()} after {@code ModList} confirms the mod is installed,
 * and never referenced from anywhere else, so a server without MCA: Crime never asks a classloader for
 * any of the imports above; {@code NoCrimeStaticLinkTest} enforces that by scanning the compiled output.
 * Compiled against Crime's vendored compile-only API jar, so only its published surface can be named.
 *
 * <p>Every query fails safe: an exception is a "no" (not wanted, not jailed), never a crash in an offer
 * pass or a progress tick.
 */
public final class QuestsCrimeCompat implements CrimeBridge.CrimeQueries {

    /** Supported McaCrimeApi generations: v1 (0.7.x–0.9.x) and v2 (1.0.x, binary-compatible additive surface). */
    static final int MIN_SUPPORTED_API_VERSION = 1;
    static final int MAX_SUPPORTED_API_VERSION = 2;

    private QuestsCrimeCompat() {
    }

    static boolean isSupportedApiVersion(int version) {
        return version >= MIN_SUPPORTED_API_VERSION && version <= MAX_SUPPORTED_API_VERSION;
    }

    /** Sole entry point from {@link CrimeBridge#init()}: checks API generation, probes entrypoints, and installs the facade. */
    public static void register() {
        int apiVersion = McaCrimeApi.getApiVersion();
        if (!isSupportedApiVersion(apiVersion)) {
            throw new IllegalStateException("McaCrimeApi reported unsupported API v" + apiVersion
                    + " (supported: v" + MIN_SUPPORTED_API_VERSION + "..v" + MAX_SUPPORTED_API_VERSION + ")");
        }
        boolean hasIsWanted = probeMethod("isWanted");
        boolean hasBand = probeMethod("getBand");
        boolean hasHeat = probeMethod("getHeat");
        boolean hasSentence = probeMethod("sentence");
        boolean wanted = hasIsWanted && hasBand && hasHeat;
        boolean custody = hasSentence;
        if (!wanted && !custody) {
            throw new IllegalStateException("McaCrimeApi did not expose wanted or custody methods");
        }
        MinecraftForge.EVENT_BUS.register(new QuestsCrimeEvents());
        CrimeBridge.setQueries(new QuestsCrimeCompat(), wanted, custody);
        McaQuests.LOGGER.info("[MCA: Quests] MCA: Crime integration: registered (api=v{}, wanted={}, custody={}).",
                apiVersion, wanted, custody);
    }

    private static boolean probeMethod(String name) {
        try {
            McaCrimeApi.class.getMethod(name, ServerPlayer.class);
            return true;
        } catch (NoSuchMethodException | LinkageError missing) {
            return false;
        }
    }

    @Override
    public boolean isWanted(ServerPlayer player) {
        try {
            return McaCrimeApi.isWanted(player);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Crime isWanted failed; defaulting false", t);
            return false;
        }
    }

    @Override
    public Optional<String> band(ServerPlayer player) {
        try {
            Band band = McaCrimeApi.getBand(player);
            if (band == null) {
                return Optional.empty();
            }
            // Crime's internal names are colours; players and packs see the legal words.
            return Optional.of(switch (band.name().toUpperCase(Locale.ROOT)) {
                case "BLUE" -> "lawful";
                case "GREY" -> "neutral";
                case "RED" -> "outlaw";
                default -> band.name().toLowerCase(Locale.ROOT);
            });
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Crime getBand failed; defaulting empty", t);
            return Optional.empty();
        }
    }

    @Override
    public long heat(ServerPlayer player) {
        try {
            return McaCrimeApi.getHeat(player);
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Crime getHeat failed; defaulting 0", t);
            return 0L;
        }
    }

    @Override
    public boolean isJailed(ServerPlayer player) {
        try {
            // The event subscriber is the fast path; the sentence read covers a player jailed before this
            // server session started, when no event was seen.
            return QuestsCrimeEvents.isJailed(player.getUUID()) || McaCrimeApi.sentence(player).isPresent();
        } catch (Throwable t) {
            McaQuests.LOGGER.debug("[MCA: Quests] Crime sentence read failed; defaulting false", t);
            return false;
        }
    }
}
