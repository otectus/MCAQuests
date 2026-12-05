package dev.otectus.mcaquests.quest.objective;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Counted positions and the self-placed memory carry their world (1.8.1), and history written before
 * 1.8.1 — which has no world — is kept as conservative tombstones, never guessed into one.
 */
class DimensionContributionHistoryTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation NETHER = ResourceLocation.withDefaultNamespace("the_nether");
    private static final BlockPos SPOT = new BlockPos(10, 64, 10);

    @Test
    @DisplayName("the same coordinates in two worlds are two positions")
    void equalCoordinatesInTwoWorlds() {
        ObjectiveProgress progress = new ObjectiveProgress();
        assertTrue(progress.addVisited(OVERWORLD, SPOT));
        assertTrue(progress.addVisited(NETHER, SPOT), "a Nether placement is not the Overworld one");
        assertFalse(progress.addVisited(NETHER, SPOT));
        assertEquals(2, progress.visitedCount());
        assertEquals(Map.of(OVERWORLD.toString(), 1, NETHER.toString(), 1), progress.visitedCountsByDimension());
    }

    @Test
    @DisplayName("save and load round-trip, and loading twice changes nothing")
    void roundTripIsIdempotent() {
        ObjectiveProgress progress = new ObjectiveProgress(3);
        progress.addVisited(OVERWORLD, SPOT);
        progress.addVisited(NETHER, SPOT);
        CompoundTag once = progress.save();
        CompoundTag twice = ObjectiveProgress.load(once).save();
        assertEquals(once, twice);
        assertEquals(ObjectiveProgress.load(twice).save(), twice);
        assertFalse(once.contains("visited"), "new entries are never written as legacy tombstones");
    }

    @Test
    @DisplayName("a 1.7.1 position list loads as tombstones that refuse those coordinates everywhere")
    void legacyVisitedLoadsAsTombstones() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("count", 2);
        saved.putLongArray("visited", new long[]{SPOT.asLong(), SPOT.above().asLong()});
        ObjectiveProgress progress = ObjectiveProgress.load(saved);
        assertEquals(2, progress.count());
        assertEquals(2, progress.legacyVisitedCount());
        assertTrue(progress.hasVisited(OVERWORLD, SPOT));
        assertTrue(progress.hasVisited(NETHER, SPOT), "nothing says which world it was, so it refuses both");
        assertFalse(progress.addVisited(NETHER, SPOT));
        assertTrue(progress.addVisited(NETHER, SPOT.below()));
        CompoundTag resaved = progress.save();
        assertTrue(resaved.contains("visited"), "the tombstones are kept on save");
        assertTrue(resaved.contains("visited_dim"));
    }

    @Test
    @DisplayName("an operator can give legacy positions their world, once")
    void assignLegacyIsIdempotent() {
        CompoundTag saved = new CompoundTag();
        saved.putLongArray("visited", new long[]{SPOT.asLong()});
        ObjectiveProgress progress = ObjectiveProgress.load(saved);
        assertEquals(1, progress.assignLegacyVisited(OVERWORLD));
        assertEquals(0, progress.assignLegacyVisited(OVERWORLD));
        assertTrue(progress.hasVisited(OVERWORLD, SPOT));
        assertFalse(progress.hasVisited(NETHER, SPOT), "assigned: the Nether coordinates are free now");
        assertEquals(0, progress.legacyVisitedCount());
    }

    @Test
    @DisplayName("malformed entries never let a position count twice")
    void malformedEntries() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("count", 1);
        CompoundTag byDim = new CompoundTag();
        byDim.put("Not A World!", new LongArrayTag(new long[]{SPOT.asLong()}));
        byDim.putString(OVERWORLD.toString(), "not a list");
        saved.put("visited_dim", byDim);
        ObjectiveProgress progress = ObjectiveProgress.load(saved);
        assertEquals(1, progress.count());
        assertTrue(progress.hasVisited(NETHER, SPOT), "an unreadable world name is kept as a tombstone");
        assertFalse(progress.hasVisited(OVERWORLD, SPOT.above()), "a non-list entry is skipped");
    }

    @Test
    @DisplayName("an empty progress stays empty, and a count-only one serialises as it always did")
    void untouchedShapes() {
        assertTrue(new ObjectiveProgress().isEmpty());
        CompoundTag countOnly = new ObjectiveProgress(4).save();
        assertEquals(1, countOnly.size(), "only 'count'");
    }

    @Test
    @DisplayName("self-placed in the Overworld, a natural block mined at the same coordinates in the Nether counts")
    void placedMemoryIsPerWorld() {
        ObjectiveProgress progress = new ObjectiveProgress();
        BreakBlockObjective.rememberPlaced(progress, OVERWORLD, SPOT);
        assertFalse(BreakBlockObjective.consumePlaced(progress, NETHER, SPOT), "a Nether block was not placed by them");
        assertTrue(BreakBlockObjective.consumePlaced(progress, OVERWORLD, SPOT), "the Overworld one was");
        assertFalse(BreakBlockObjective.consumePlaced(progress, OVERWORLD, SPOT), "and is forgotten once broken");
    }

    @Test
    @DisplayName("a legacy self-placed entry suppresses one break in any world, then is gone")
    void legacyPlacedMemory() {
        ObjectiveProgress progress = new ObjectiveProgress();
        progress.extra().putLongArray("placed_by_player", new long[]{SPOT.asLong()});
        assertEquals(1, BreakBlockObjective.legacyPlacedCount(progress));
        assertTrue(BreakBlockObjective.consumePlaced(progress, NETHER, SPOT));
        assertFalse(BreakBlockObjective.consumePlaced(progress, OVERWORLD, SPOT));
    }

    @Test
    @DisplayName("the 512-position memory cap is kept, legacy entries forgotten first")
    void placedMemoryCap() {
        ObjectiveProgress progress = new ObjectiveProgress();
        long[] legacy = new long[10];
        for (int i = 0; i < legacy.length; i++) {
            legacy[i] = new BlockPos(-1000 - i, 0, 0).asLong();
        }
        progress.extra().putLongArray("placed_by_player", legacy);
        for (int i = 0; i < BreakBlockObjective.PLACED_MEMORY + 20; i++) {
            BreakBlockObjective.rememberPlaced(progress, i % 2 == 0 ? OVERWORLD : NETHER, new BlockPos(i, 64, 0));
        }
        assertEquals(0, BreakBlockObjective.legacyPlacedCount(progress), "the legacy entries were the oldest");
        assertEquals(BreakBlockObjective.PLACED_MEMORY, BreakBlockObjective.placedCount(progress));
        assertFalse(BreakBlockObjective.consumePlaced(progress, OVERWORLD, new BlockPos(0, 64, 0)), "oldest evicted");
        int newest = BreakBlockObjective.PLACED_MEMORY + 19;
        assertTrue(BreakBlockObjective.consumePlaced(progress, NETHER, new BlockPos(newest, 64, 0)));
    }

    @Test
    @DisplayName("legacy self-placed entries can be given their world, keeping order and cap")
    void assignLegacyPlaced() {
        ObjectiveProgress progress = new ObjectiveProgress();
        progress.extra().putLongArray("placed_by_player", new long[]{SPOT.asLong()});
        BreakBlockObjective.rememberPlaced(progress, NETHER, SPOT.above());
        assertEquals(1, BreakBlockObjective.assignLegacyPlaced(progress, OVERWORLD));
        assertEquals(0, BreakBlockObjective.assignLegacyPlaced(progress, OVERWORLD));
        assertFalse(BreakBlockObjective.consumePlaced(progress, NETHER, SPOT));
        assertTrue(BreakBlockObjective.consumePlaced(progress, OVERWORLD, SPOT));
        assertTrue(BreakBlockObjective.consumePlaced(progress, NETHER, SPOT.above()));
    }
}
