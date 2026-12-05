package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.event.QuestProgressEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.function.Consumer;

/**
 * Optional reflective listeners for mods that harvest crops or fell trees without firing vanilla
 * {@code BlockEvent.BreakEvent} (RightClickHarvest and TreeChop).
 *
 * <p>Uses pure reflection behind {@link ModList} checks so zero third-party types appear in compiled bytecode.
 */
public final class HarvestAndChopCompat {

    private static volatile boolean initialized;

    private HarvestAndChopCompat() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        ModList mods = ModList.get();
        if (mods == null) {
            return;
        }
        if (mods.isLoaded("rightclickharvest")) {
            registerRightClickHarvest();
        }
        if (mods.isLoaded("treechop")) {
            registerTreeChop();
        }
    }

    private static void registerRightClickHarvest() {
        try {
            ClassLoader loader = HarvestAndChopCompat.class.getClassLoader();
            Class<?> eventClass = loadFirstAvailable(loader,
                    "io.github.jamalam360.rightclickharvest.neoforge.RightClickHarvestNeoForgeEvents$AfterHarvest",
                    "io.github.jamalam360.rightclickharvest.forge.RightClickHarvestForgeEvents$AfterHarvest",
                    "io.github.jamalam360.rightclickharvest.RightClickHarvestEvents$AfterHarvest");
            Class<?> contextClass = Class.forName(
                    "io.github.jamalam360.rightclickharvest.HarvestContext", false, loader);
            Method getContext = eventClass.getMethod("getContext");
            Method playerMethod = contextClass.getMethod("player");
            Method blockMethod = contextClass.getMethod("block");

            subscribe(eventClass, event -> {
                try {
                    Object ctx = getContext.invoke(event);
                    if (ctx == null) {
                        return;
                    }
                    Object p = playerMethod.invoke(ctx);
                    Object b = blockMethod.invoke(ctx);
                    if (p instanceof ServerPlayer player && !(player instanceof FakePlayer)
                            && player.level() instanceof ServerLevel level && b instanceof Block block) {
                        QuestProgressEvents.creditBreakBlock(player, level, null, block.defaultBlockState());
                    }
                } catch (Throwable ignored) {
                    // Fail safe on event callback.
                }
            });
            McaQuests.LOGGER.info("[MCA: Quests] RightClickHarvest integration: listening to AfterHarvest for break_block quests.");
        } catch (Throwable t) {
            McaQuests.LOGGER.warn("[MCA: Quests] RightClickHarvest detected but AfterHarvest listener could not bind.", t);
        }
    }

    private static Class<?> loadFirstAvailable(ClassLoader loader, String... names) throws ClassNotFoundException {
        ClassNotFoundException last = null;
        for (String name : names) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException missing) {
                last = missing;
            }
        }
        throw last != null ? last : new ClassNotFoundException("No event class candidate supplied");
    }

    private static void registerTreeChop() {
        try {
            ClassLoader loader = HarvestAndChopCompat.class.getClassLoader();
            Class<?> beforeFellClass = Class.forName("ht.treechop.api.ChopEvent$BeforeFellEvent", false, loader);
            Class<?> fellDataImmutable = Class.forName("ht.treechop.api.FellDataImmutable", false, loader);
            Class<?> treeDataImmutable = Class.forName("ht.treechop.api.TreeDataImmutable", false, loader);
            Method getPlayer = beforeFellClass.getMethod("getPlayer");
            Method getLevel = beforeFellClass.getMethod("getLevel");
            Method getFellData = beforeFellClass.getMethod("getFellData");
            Method getTree = fellDataImmutable.getMethod("getTree");
            Method getLogBlocksOrEmpty = treeDataImmutable.getMethod("getLogBlocksOrEmpty");

            Class<?> choppedEntityClass = null;
            Method getOriginalState = null;
            try {
                choppedEntityClass = Class.forName("ht.treechop.common.block.ChoppedLogBlock$MyEntity", false, loader);
                getOriginalState = choppedEntityClass.getMethod("getOriginalState");
            } catch (Throwable ignored) {
                // Fall back to level.getBlockState(pos) if internal ChoppedLogBlock entity shape differs.
            }
            final Class<?> finalEntityClass = choppedEntityClass;
            final Method finalGetOriginalState = getOriginalState;

            subscribe(beforeFellClass, event -> {
                try {
                    Object p = getPlayer.invoke(event);
                    Object lvl = getLevel.invoke(event);
                    if (!(p instanceof ServerPlayer player) || (player instanceof FakePlayer)
                            || !(lvl instanceof ServerLevel level)) {
                        return;
                    }
                    Object fellData = getFellData.invoke(event);
                    Object tree = fellData == null ? null : getTree.invoke(fellData);
                    Object logs = tree == null ? null : getLogBlocksOrEmpty.invoke(tree);
                    if (!(logs instanceof Collection<?> positions)) {
                        return;
                    }
                    for (Object rawPos : positions) {
                        if (!(rawPos instanceof BlockPos logPos)) {
                            continue;
                        }
                        BlockState state = resolveTreeChopState(level, logPos, finalEntityClass, finalGetOriginalState);
                        if (state != null) {
                            QuestProgressEvents.creditBreakBlock(player, level, logPos, state);
                        }
                    }
                } catch (Throwable ignored) {
                    // Fail safe on event callback.
                }
            });
            McaQuests.LOGGER.info("[MCA: Quests] TreeChop integration: listening to BeforeFellEvent for break_block quests.");
        } catch (Throwable t) {
            McaQuests.LOGGER.warn("[MCA: Quests] TreeChop detected but BeforeFellEvent listener could not bind.", t);
        }
    }

    @Nullable
    private static BlockState resolveTreeChopState(Level level, BlockPos pos, @Nullable Class<?> choppedEntityClass,
                                                   @Nullable Method getOriginalState) {
        if (choppedEntityClass != null && getOriginalState != null) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && choppedEntityClass.isInstance(be)) {
                try {
                    Object orig = getOriginalState.invoke(be);
                    if (orig instanceof BlockState state) {
                        return state;
                    }
                } catch (Throwable ignored) {
                    // Fall through to level block state.
                }
            }
        }
        return level.getBlockState(pos);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Event> void subscribe(Class<?> rawEventClass, Consumer<Object> handler) {
        Class<T> eventClass = (Class<T>) rawEventClass.asSubclass(Event.class);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, eventClass, handler::accept);
    }
}
