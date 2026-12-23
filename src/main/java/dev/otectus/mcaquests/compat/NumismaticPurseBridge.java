package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.OptionalLong;

/**
 * Reflection-only bridge to Numismatic Overhaul's player purse ({@code CurrencyHolderAttacher}), used when a
 * modpack (such as Runecraft RPG via Runecraft Core) moves picked-up coins directly out of the inventory and into
 * the purse. Zero static references to {@code tallestred.numismaticoverhaul.*}; server-safe and test-seamed.
 */
public final class NumismaticPurseBridge {

    public static final String MOD_ID = "numismaticoverhaul";
    public static final long BRONZE_PER_BRONZE = 1L;
    public static final long BRONZE_PER_SILVER = 100L;
    public static final long BRONZE_PER_GOLD = 10_000L;

    /** Pure seam so unit tests can exercise purse counting, debiting, and rollback without Forge/Numismatic jars. */
    public interface Backend {
        long balance(Player player);

        boolean modify(Player player, long deltaBronze, boolean silent);

        default OptionalLong unitBronzeValue(Item item) {
            return NumismaticPurseBridge.unitBronzeValue(BuiltInRegistries.ITEM.getKey(item));
        }
    }

    @Nullable
    private static volatile Backend testBackend;
    private static volatile boolean reflectionResolved;
    @Nullable
    private static volatile Backend resolvedOps;
    private static volatile boolean errorLogged;

    private NumismaticPurseBridge() {
    }

    public static void setBackendForTest(@Nullable Backend backend) {
        testBackend = backend;
    }

    /** Exact copper/bronze value of one plain coin item of {@code id}, or empty if not a Numismatic coin. */
    public static OptionalLong unitBronzeValue(@Nullable ResourceLocation id) {
        if (id == null || !MOD_ID.equals(id.getNamespace())) {
            return OptionalLong.empty();
        }
        return switch (id.getPath()) {
            case "bronze_coin" -> OptionalLong.of(BRONZE_PER_BRONZE);
            case "silver_coin" -> OptionalLong.of(BRONZE_PER_SILVER);
            case "gold_coin" -> OptionalLong.of(BRONZE_PER_GOLD);
            default -> OptionalLong.empty();
        };
    }

    /** Exact bronze value of one plain unit of {@code item}, or empty when {@code item} is not a purse coin. */
    public static OptionalLong unitBronzeValue(@Nullable Item item) {
        if (item == null) {
            return OptionalLong.empty();
        }
        Backend seam = testBackend;
        if (seam != null) {
            return seam.unitBronzeValue(item);
        }
        return unitBronzeValue(BuiltInRegistries.ITEM.getKey(item));
    }

    public static boolean isCoinItem(@Nullable Item item) {
        return unitBronzeValue(item).isPresent();
    }

    public static boolean isAvailable() {
        if (testBackend != null) {
            return true;
        }
        return ensureHandles();
    }

    /** How many whole plain units of {@code item} the player can pay out of their purse (clamped to int max). */
    public static int availableUnits(@Nullable Player player, @Nullable Item item) {
        if (player == null || item == null) {
            return 0;
        }
        OptionalLong unit = unitBronzeValue(item);
        if (unit.isEmpty()) {
            return 0;
        }
        long bronze = balance(player);
        if (bronze <= 0L) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, bronze / unit.getAsLong());
    }

    /** Current purse balance in bronze units (0 if absent or unreadable). */
    public static long balance(@Nullable Player player) {
        if (player == null) {
            return 0L;
        }
        Backend seam = testBackend;
        if (seam != null) {
            return Math.max(0L, seam.balance(player));
        }
        if (!ensureHandles() || resolvedOps == null) {
            return 0L;
        }
        return Math.max(0L, resolvedOps.balance(player));
    }

    /** Debits {@code bronze} from the player's purse (showing Numismatic's delta toast). */
    public static boolean debit(@Nullable Player player, long bronze) {
        if (player == null || bronze < 0L) {
            return false;
        }
        if (bronze == 0L) {
            return true;
        }
        if (balance(player) < bronze) {
            return false;
        }
        return applyDelta(player, -bronze, false);
    }

    /** Silently restores {@code bronze} to the player's purse during a transaction rollback. */
    public static boolean refundSilent(@Nullable Player player, long bronze) {
        if (player == null || bronze < 0L) {
            return false;
        }
        if (bronze == 0L) {
            return true;
        }
        return applyDelta(player, bronze, true);
    }

    private static boolean applyDelta(Player player, long deltaBronze, boolean silent) {
        Backend seam = testBackend;
        if (seam != null) {
            return seam.modify(player, deltaBronze, silent);
        }
        if (!ensureHandles() || resolvedOps == null) {
            return false;
        }
        return resolvedOps.modify(player, deltaBronze, silent);
    }

    private static boolean ensureHandles() {
        if (reflectionResolved) {
            return resolvedOps != null;
        }
        synchronized (NumismaticPurseBridge.class) {
            if (reflectionResolved) {
                return resolvedOps != null;
            }
            ModList mods = ModList.get();
            if (mods == null) {
                return false; // Forge not initialized yet (e.g. unit test bootstrap)
            }
            reflectionResolved = true;
            if (!mods.isLoaded(MOD_ID)) {
                return false;
            }
            resolvedOps = resolveAgainst(NumismaticPurseBridge.class.getClassLoader());
            if (resolvedOps == null) {
                logOnce("Numismatic Overhaul detected but CurrencyHolder reflection binding failed",
                        new IllegalStateException("No compatible Numismatic Overhaul CurrencyHolder API found"));
                return false;
            }
            return true;
        }
    }

    /**
     * Resolves a {@link Backend} against {@code loader}. Package-private so unit tests can probe
     * real jars inside isolated {@code URLClassLoader}s (MQ-013 parity with NeoForge).
     */
    @Nullable
    static Backend resolveAgainst(ClassLoader loader) {
        try {
            Class<?> attacherClass = Class.forName(
                    "tallestred.numismaticoverhaul.cap.CurrencyHolderAttacher", false, loader);
            Class<?> holderClass = Class.forName(
                    "tallestred.numismaticoverhaul.cap.CurrencyHolder", false, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle rawUnwrap = lookup.findStatic(attacherClass, "getExampleHolderUnwrap",
                    MethodType.methodType(holderClass, Entity.class));
            MethodHandle unwrap = rawUnwrap.asType(MethodType.methodType(Object.class, Player.class));
            MethodHandle rawGet = lookup.findVirtual(holderClass, "getValue", MethodType.methodType(long.class));
            MethodHandle getValue = rawGet.asType(MethodType.methodType(long.class, Object.class));
            MethodHandle rawMod = lookup.findVirtual(holderClass, "modify",
                    MethodType.methodType(void.class, long.class));
            MethodHandle modify = rawMod.asType(MethodType.methodType(void.class, Object.class, long.class));
            MethodHandle silentModify = null;
            try {
                MethodHandle rawSilent = lookup.findVirtual(holderClass, "silentModify",
                        MethodType.methodType(void.class, long.class));
                silentModify = rawSilent.asType(MethodType.methodType(void.class, Object.class, long.class));
            } catch (NoSuchMethodException | IllegalAccessException ignored) {
                silentModify = null;
            }
            MethodHandle finalSilent = silentModify;
            return new Backend() {
                @Override
                public long balance(Player player) {
                    try {
                        Object holder = unwrap.invoke(player);
                        return holder == null ? 0L : Math.max(0L, (long) getValue.invoke(holder));
                    } catch (Throwable t) {
                        logOnce("Failed to read Numismatic Overhaul purse balance", t);
                        return 0L;
                    }
                }

                @Override
                public boolean modify(Player player, long deltaBronze, boolean silent) {
                    try {
                        Object holder = unwrap.invoke(player);
                        if (holder == null) {
                            return false;
                        }
                        MethodHandle target = (silent && finalSilent != null) ? finalSilent : modify;
                        target.invoke(holder, deltaBronze);
                        return true;
                    } catch (Throwable t) {
                        logOnce("Failed to update Numismatic Overhaul purse balance", t);
                        return false;
                    }
                }
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void logOnce(String message, Throwable error) {
        if (!errorLogged) {
            errorLogged = true;
            McaQuests.LOGGER.warn("[MCA: Quests] " + message, error);
        }
    }
}
