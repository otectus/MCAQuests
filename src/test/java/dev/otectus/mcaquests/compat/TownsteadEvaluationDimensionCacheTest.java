package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link TownsteadEvaluation} isolates cached village spirits and buildings by dimension,
 * so village ID 0 or {@code BlockPos.ZERO} in two dimensions never alias (MQ-011).
 */
class TownsteadEvaluationDimensionCacheTest {

    @AfterEach
    void resetBridge() {
        TownsteadBridge.Holder.set(NoopTownsteadBridge.INSTANCE);
    }

    @Test
    @DisplayName("same villageId and BlockPos across Overworld and Nether cache distinct spirit and building views")
    void separatesSpiritAndBuildingCachesByDimension() throws Exception {
        AtomicInteger spiritReads = new AtomicInteger();
        AtomicInteger buildingReads = new AtomicInteger();
        TownsteadBridge fake = (TownsteadBridge) Proxy.newProxyInstance(
                TownsteadBridge.class.getClassLoader(),
                new Class<?>[] { TownsteadBridge.class },
                (proxy, method, args) -> {
                    if ("spiritForVillage".equals(method.getName())) {
                        spiritReads.incrementAndGet();
                        ServerLevel lvl = (ServerLevel) args[0];
                        int vid = (Integer) args[1];
                        String primary = lvl.dimension().equals(Level.OVERWORLD) ? "pastoral" : "infernal";
                        return Optional.of(new TownsteadSpiritView(vid, Map.of(primary, 10), 10, 1, 1, "focused", primary, ""));
                    }
                    if ("buildingAt".equals(method.getName())) {
                        buildingReads.incrementAndGet();
                        ServerLevel lvl = (ServerLevel) args[0];
                        String type = lvl.dimension().equals(Level.OVERWORLD) ? "dock_l1" : "forge_l1";
                        return Optional.of(new TownsteadBuildingView(1, 0, type, 20, 0, 64, 0, 0, 60, 0, 5, 68, 5));
                    }
                    return method.invoke(NoopTownsteadBridge.INSTANCE, args);
                });
        TownsteadBridge.Holder.set(fake);

        ServerLevel overworld = stubLevel(Level.OVERWORLD);
        ServerLevel nether = stubLevel(Level.NETHER);

        TownsteadEvaluation eval = new TownsteadEvaluation();
        var owSpirit = eval.spirit(overworld, 0);
        var netherSpirit = eval.spirit(nether, 0);
        assertTrue(owSpirit.isPresent());
        assertTrue(netherSpirit.isPresent());
        assertEquals("pastoral", owSpirit.get().primaryId());
        assertEquals("infernal", netherSpirit.get().primaryId());
        assertEquals(2, spiritReads.get(), "distinct dimensions must miss cache independently");

        // Repeat queries hit cache without extra bridge reads.
        assertEquals("pastoral", eval.spirit(overworld, 0).orElseThrow().primaryId());
        assertEquals("infernal", eval.spirit(nether, 0).orElseThrow().primaryId());
        assertEquals(2, spiritReads.get(), "repeat reads within pass must hit dimension-keyed cache");

        var owBuilding = eval.buildingAt(overworld, BlockPos.ZERO);
        var netherBuilding = eval.buildingAt(nether, BlockPos.ZERO);
        assertEquals("dock_l1", owBuilding.orElseThrow().type());
        assertEquals("forge_l1", netherBuilding.orElseThrow().type());
        assertEquals(2, buildingReads.get());

        assertEquals("dock_l1", eval.buildingAt(overworld, BlockPos.ZERO).orElseThrow().type());
        assertEquals("forge_l1", eval.buildingAt(nether, BlockPos.ZERO).orElseThrow().type());
        assertEquals(2, buildingReads.get());
    }

    private static ServerLevel stubLevel(ResourceKey<Level> dimension) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeType.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        ServerLevel level = (ServerLevel) unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(theUnsafe.get(null), ServerLevel.class);
        Field dimField = Level.class.getDeclaredField("dimension");
        dimField.setAccessible(true);
        dimField.set(level, dimension);
        return level;
    }
}
