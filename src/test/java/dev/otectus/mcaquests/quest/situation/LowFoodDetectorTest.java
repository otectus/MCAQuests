package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.compat.FoodStorageFixture;
import dev.otectus.mcaquests.compat.VillageFoodReading;
import dev.otectus.mcaquests.quest.situation.SituationDetectors.FoodDecision;
import dev.otectus.mcaquests.quest.situation.SituationDetectors.FoodObservation;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalKeys;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static dev.otectus.mcaquests.compat.FoodStorageFixture.bread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The {@code low_food} ("Empty Granaries") detector (2.0.4; reworked 2.0.5), driven by real storage
 * reads from {@link FoodStorageFixture} and persisted through {@link TownsteadSignalStateSavedData}
 * save/load. Rows named "table" are the five fixtures from the 2.0.5 report.
 */
class LowFoodDetectorTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final List<Integer> T16 = List.of(16);
    private static final long INTERVAL = 200L;
    private static final long WINDOW = SituationDetectors.continuityTicks(INTERVAL);
    private static final String VILLAGE = "7";

    private static final BlockPos A = new BlockPos(0, 64, 0);
    private static final BlockPos B = new BlockPos(4, 64, 0);
    private static final BlockPos C = new BlockPos(8, 64, 0);
    private static final BlockPos D = new BlockPos(12, 64, 0);

    /** Scans one village every {@link #INTERVAL} ticks, counting signals. */
    private static final class Scanner {
        TownsteadSignalStateSavedData state = new TownsteadSignalStateSavedData();
        final String key;
        final List<Integer> thresholds;
        long tick = 1000L;
        int signals;

        Scanner(String key, List<Integer> thresholds) {
            this.key = key;
            this.thresholds = thresholds;
        }

        FoodObservation scan(VillageFoodReading reading) {
            tick += INTERVAL;
            FoodObservation obs = SituationDetectors.observeLowFood(state, key, reading, thresholds, tick, WINDOW);
            if (obs.signals()) {
                signals++;
            }
            return obs;
        }

        void restart() {
            state = TownsteadSignalStateSavedData.load(state.save(new CompoundTag(), RegistryAccess.EMPTY),
                    RegistryAccess.EMPTY);
        }
    }

    private static FoodStorageFixture fourChests(int breadInA) {
        FoodStorageFixture f = new FoodStorageFixture();
        f.lectern(1, new BlockPos(0, 64, 4));
        f.chest(1, A).setItem(0, bread(breadInA));
        f.chest(1, B);
        f.chest(1, C);
        f.chest(1, D);
        return f;
    }

    private static void setBread(FoodStorageFixture f, BlockPos pos, int count) {
        f.blockEntityAt(pos).setItem(0, count == 0 ? ItemStack.EMPTY : bread(count));
    }

    @Test
    @DisplayName("table 1: 32 food in one of four chests, then only the other three readable -> unknown, no shortage")
    void partialScanIsUnknown() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        assertEquals(FoodDecision.SEED, s.scan(f.read()).decision());
        f.unload(A);
        for (int i = 0; i < 5; i++) {
            assertEquals(FoodDecision.UNKNOWN, s.scan(f.read()).decision());
        }
        f.reload(A);
        assertEquals(FoodDecision.RESEED_GAP, s.scan(f.read()).decision(),
                "five unread scans outlast the continuity window, so the store is taken again");
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("table 2: stocked store -> unreadable -> different empty store under the same id seeds silently")
    void replacementStoreSeedsSilently() {
        Scanner s = new Scanner(VILLAGE, T16);
        s.scan(fourChests(32).read());
        assertEquals(FoodDecision.UNKNOWN, s.scan(VillageFoodReading.unavailable("village_manager_unbound")).decision());

        FoodStorageFixture replacement = new FoodStorageFixture();
        replacement.lectern(9, new BlockPos(100, 64, 4));
        replacement.chest(9, new BlockPos(100, 64, 0));
        assertEquals(FoodDecision.RESEED_STORAGE_CHANGED, s.scan(replacement.read()).decision());
        s.scan(replacement.read());
        s.scan(replacement.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("table 3: empty storage with the tax queue going 32 -> 0 never arms or fires")
    void taxQueueAloneNeverFires() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(0);
        f.buffer().add(bread(32));
        s.scan(f.read());
        s.scan(f.read());
        f.buffer().clear();
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(0, s.signals);

        // And a village with no storage building at all: the queue is not a granary.
        Scanner none = new Scanner("8", T16);
        FoodStorageFixture queueOnly = new FoodStorageFixture();
        queueOnly.buffer().add(bread(32));
        assertEquals(FoodDecision.ABSENT, none.scan(queueOnly.read()).decision());
        queueOnly.buffer().clear();
        assertEquals(FoodDecision.ABSENT, none.scan(queueOnly.read()).decision());
        assertEquals(0, none.signals);
    }

    @Test
    @DisplayName("table 4: food moving from the queue into a chest (total 32) is quiet")
    void queueToChestIsQuiet() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(0);
        f.buffer().add(bread(32));
        s.scan(f.read());
        f.buffer().clear();
        setBread(f, A, 32);
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("table 5: one readable store 32 -> 16 -> 0 opens once, then silence until recovery")
    void sustainedDropSignalsOnce() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        setBread(f, A, 16);
        assertEquals(FoodDecision.PENDING, s.scan(f.read()).decision());
        setBread(f, A, 0);
        FoodObservation fired = s.scan(f.read());
        assertEquals(FoodDecision.SIGNAL, fired.decision());
        assertEquals(32, fired.previousFood());
        assertEquals(0, fired.currentFood());
        for (int i = 0; i < 500; i++) { // ~100k ticks: well past the 72,000-tick cooldown
            s.scan(f.read());
        }
        assertEquals(1, s.signals, "silence while low, however long it lasts");

        setBread(f, A, 40); // verified restock re-arms
        s.scan(f.read());
        setBread(f, A, 10);
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(2, s.signals, "a later genuine drop is a new shortage");
    }

    @Test
    @DisplayName("a brief reshuffle (food taken out and put back) never fires")
    void reshuffleIsQuiet() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        setBread(f, A, 0);
        assertEquals(FoodDecision.PENDING, s.scan(f.read()).decision());
        setBread(f, A, 32);
        s.scan(f.read());
        setBread(f, A, 0);
        s.scan(f.read());
        setBread(f, A, 32);
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("an unknown scan between a crossing and its confirmation withdraws the crossing")
    void unknownWithdrawsPending() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        setBread(f, A, 0);
        assertEquals(FoodDecision.PENDING, s.scan(f.read()).decision());
        f.unload(B);
        assertEquals(FoodDecision.UNKNOWN, s.scan(f.read()).decision());
        f.reload(B);
        assertEquals(FoodDecision.PENDING, s.scan(f.read()).decision(), "confirmation starts again");
        assertEquals(FoodDecision.SIGNAL, s.scan(f.read()).decision());
        assertEquals(1, s.signals);
    }

    @Test
    @DisplayName("first join, travel and reconnect: a reading after a gap reseeds instead of comparing")
    void gapReseeds() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        setBread(f, A, 0);
        s.tick += WINDOW + 1; // the players were elsewhere; nobody watched the food go
        assertEquals(FoodDecision.RESEED_GAP, s.scan(f.read()).decision());
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("save and restart keep a valid watch: a real drop after restart still fires once")
    void persistsAcrossRestart() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        s.restart();
        assertNotNull(s.state.foodWatch(VILLAGE));
        setBread(f, A, 8);
        s.scan(f.read());
        s.restart(); // mid-confirmation
        s.scan(f.read());
        assertEquals(1, s.signals);
        s.restart();
        s.scan(f.read());
        assertEquals(1, s.signals, "and no replay after another restart");
    }

    @Test
    @DisplayName("first sighting of empty storage stays silent across scans and restarts")
    void emptyStorageNeverCriesWolf() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(0);
        assertEquals(FoodDecision.SEED, s.scan(f.read()).decision());
        s.scan(f.read());
        s.restart();
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("losing the granary drops the watch; a granary built later seeds fresh")
    void absenceForgetsWatch() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        f.removeBuilding(1);
        assertEquals(FoodDecision.ABSENT, s.scan(f.read()).decision());
        assertNull(s.state.foodWatch(VILLAGE));
        FoodStorageFixture rebuilt = fourChests(0);
        assertEquals(FoodDecision.SEED, s.scan(rebuilt.read()).decision());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("a chest added to the granary is new storage, not a drop")
    void reclassificationReseeds() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        f.chest(1, new BlockPos(16, 64, 0));
        setBread(f, A, 0);
        assertEquals(FoodDecision.RESEED_STORAGE_CHANGED, s.scan(f.read()).decision());
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("a broken chest still listed by MCA is unknown, not an empty chest")
    void brokenChestIsUnknown() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = fourChests(32);
        s.scan(f.read());
        f.breakBlock(A);
        s.scan(f.read());
        s.scan(f.read());
        f.dropBlockEntity(B);
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("a split double chest holding the food is unknown, not a drop")
    void splitDoubleChestIsUnknown() {
        Scanner s = new Scanner(VILLAGE, T16);
        FoodStorageFixture f = new FoodStorageFixture();
        ChestBlockEntity[] halves = f.doubleChest(1, A, false);
        halves[1].setItem(0, bread(32));
        f.chest(1, C);
        s.scan(f.read());
        f.unload(halves[1].getBlockPos());
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(0, s.signals);
    }

    @Test
    @DisplayName("multi-threshold packs: each downward crossing fires once")
    void multipleThresholds() {
        Scanner s = new Scanner(VILLAGE, List.of(16, 32));
        FoodStorageFixture f = fourChests(40);
        s.scan(f.read());
        setBread(f, A, 25);
        s.scan(f.read());
        FoodObservation first = s.scan(f.read());
        assertEquals(FoodDecision.SIGNAL, first.decision());
        assertEquals(40, first.previousFood());
        s.scan(f.read());
        setBread(f, A, 10);
        s.scan(f.read());
        FoodObservation second = s.scan(f.read());
        assertEquals(FoodDecision.SIGNAL, second.decision());
        assertEquals(25, second.previousFood());
        setBread(f, A, 2);
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(2, s.signals);
    }

    @Test
    @DisplayName("custom threshold: a pack's threshold 40 crosses at 40, not at 16")
    void customThreshold() {
        Scanner s = new Scanner(VILLAGE, List.of(40));
        FoodStorageFixture f = fourChests(64);
        s.scan(f.read());
        setBread(f, A, 40);
        s.scan(f.read());
        s.scan(f.read());
        assertEquals(1, s.signals);
    }

    @Test
    @DisplayName("two villages with the same numeric id in different dimensions are watched separately")
    void sameIdDifferentDimensions() {
        String overworld = TownsteadSignalKeys.village(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7);
        String nether = TownsteadSignalKeys.village(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"), 7);
        assertNotEquals(overworld, nether);

        TownsteadSignalStateSavedData shared = new TownsteadSignalStateSavedData();
        Scanner over = new Scanner(overworld, T16);
        Scanner under = new Scanner(nether, T16);
        over.state = shared;
        under.state = shared;
        FoodStorageFixture stocked = fourChests(32);
        FoodStorageFixture empty = new FoodStorageFixture();
        empty.chest(3, new BlockPos(50, 40, 50));
        over.scan(stocked.read());
        under.scan(empty.read());
        over.scan(stocked.read());
        under.scan(empty.read());
        under.scan(empty.read());
        assertEquals(0, over.signals + under.signals, "an empty nether store must not read as an overworld drop");
    }

    @Test
    @DisplayName("pre-2.0.5 food baselines are dropped on load; other readings survive")
    void legacyBaselinesDropped() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", 1);
        CompoundTag readings = new CompoundTag();
        readings.putInt("7|food", 32);
        readings.putInt("minecraft:the_nether|7|food", 40);
        readings.putInt("7|need|food", 1);
        readings.putInt("7|spirit", 3);
        tag.put("readings", readings);
        TownsteadSignalStateSavedData loaded = TownsteadSignalStateSavedData.load(tag, RegistryAccess.EMPTY);
        assertEquals(-1, loaded.lastReading("7|food", -1));
        assertEquals(-1, loaded.lastReading("minecraft:the_nether|7|food", -1));
        assertEquals(1, loaded.lastReading("7|need|food", -1));
        assertEquals(3, loaded.lastReading("7|spirit", -1));
        assertFalse(loaded.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("readings").contains("7|food"),
                "the repair is written back, so it runs once");

        // A 2.0.4 save that persisted a high baseline cannot make a 2.0.5 scan fire.
        Scanner s = new Scanner(VILLAGE, T16);
        s.state = loaded;
        FoodStorageFixture f = fourChests(0);
        assertEquals(FoodDecision.SEED, s.scan(f.read()).decision());
        s.scan(f.read());
        assertEquals(0, s.signals);
    }
}
