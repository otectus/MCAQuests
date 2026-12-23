package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.compat.VillageFoodReading.Status;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static dev.otectus.mcaquests.compat.FoodStorageFixture.bread;
import static dev.otectus.mcaquests.compat.FoodStorageFixture.emeralds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Storage reads behind the {@code low_food} detector and pantry orders (2.0.5), on real chest block
 * states, block entities and item stacks. Every case that cannot see the whole store must say so
 * rather than return a subtotal.
 */
class VillageFoodReaderTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final BlockPos A = new BlockPos(0, 64, 0);
    private static final BlockPos B = new BlockPos(4, 64, 0);
    private static final BlockPos C = new BlockPos(8, 64, 0);
    private static final BlockPos D = new BlockPos(12, 64, 0);

    private static FoodStorageFixture fourChests() {
        FoodStorageFixture f = new FoodStorageFixture();
        f.lectern(1, new BlockPos(0, 64, 4));
        f.chest(1, A).setItem(0, bread(32));
        f.chest(1, B);
        f.chest(1, C);
        f.chest(1, D);
        return f;
    }

    @Test
    @DisplayName("no storage building is confirmed absence, a failed lookup is unavailable")
    void absenceIsNotUnavailability() {
        assertEquals(Status.ABSENT, new FoodStorageFixture().read().status());
        VillageFoodReading failed = VillageFoodReader.read(new FoodStorageFixture(), null, List.of());
        assertEquals(Status.UNAVAILABLE, failed.status());
        VillageFoodReading unbound = VillageFoodReader.read(new FoodStorageFixture(),
                List.of(new VillageFoodReader.StorageBuilding(1, null)), List.of());
        assertEquals(Status.UNAVAILABLE, unbound.status());
        assertTrue(failed.stableFood().isEmpty());
        assertTrue(unbound.stableFood().isEmpty());
    }

    @Test
    @DisplayName("a storage building with only a lectern has no food store")
    void lecternOnlyIsAbsent() {
        FoodStorageFixture f = new FoodStorageFixture();
        f.lectern(1, A);
        VillageFoodReading reading = f.read();
        assertEquals(Status.ABSENT, reading.status());
        assertEquals("no_storage_containers", reading.reason());
    }

    @Test
    @DisplayName("four readable chests are a complete reading; the lectern is ignored")
    void fourChestsComplete() {
        VillageFoodReading reading = fourChests().read();
        assertEquals(Status.COMPLETE, reading.status());
        assertEquals(32, reading.physicalFood());
        assertEquals(4, reading.expectedContainers());
        assertEquals(4, reading.readContainers());
        assertEquals(OptionalInt.of(32), reading.stableFood());
    }

    @Test
    @DisplayName("empty and emerald-only storage is a real, complete zero")
    void emeraldOnlyIsCompleteZero() {
        FoodStorageFixture f = fourChests();
        f.blockEntityAt(A).setItem(0, emeralds(64));
        VillageFoodReading reading = f.read();
        assertEquals(Status.COMPLETE, reading.status());
        assertEquals(0, reading.physicalFood());
    }

    @Test
    @DisplayName("an unloaded chunk, a broken chest or a missing block entity is partial, never a subtotal")
    void unreadableContainersArePartial() {
        FoodStorageFixture unloaded = fourChests();
        unloaded.unload(A);
        assertEquals(Status.PARTIAL, unloaded.read().status());
        assertEquals("unloaded_chunk", unloaded.read().reason());
        assertTrue(unloaded.read().stableFood().isEmpty(), "32 -> 0 from an unread chest is not a famine");

        FoodStorageFixture broken = fourChests();
        broken.breakBlock(A);
        assertEquals(Status.PARTIAL, broken.read().status());
        assertEquals("container_replaced", broken.read().reason());

        FoodStorageFixture noEntity = fourChests();
        noEntity.dropBlockEntity(A);
        assertEquals(Status.PARTIAL, noEntity.read().status());
        assertEquals("missing_block_entity", noEntity.read().reason());
    }

    @Test
    @DisplayName("a double chest is read once per half, whichever half MCA recorded")
    void doubleChestCountedOncePerHalf() {
        FoodStorageFixture both = new FoodStorageFixture();
        ChestBlockEntity[] halves = both.doubleChest(1, A, true);
        halves[0].setItem(0, bread(10));
        halves[1].setItem(0, bread(22));
        VillageFoodReading reading = both.read();
        assertEquals(Status.COMPLETE, reading.status());
        assertEquals(32, reading.physicalFood());
        assertEquals(2, reading.readContainers());

        FoodStorageFixture oneRecorded = new FoodStorageFixture();
        ChestBlockEntity[] h = oneRecorded.doubleChest(1, A, false);
        h[1].setItem(0, bread(32)); // MCA's tax delivery fills the combined inventory, including this half
        VillageFoodReading partnerRead = oneRecorded.read();
        assertEquals(Status.COMPLETE, partnerRead.status());
        assertEquals(32, partnerRead.physicalFood());
        assertEquals(2, partnerRead.expectedContainers());
    }

    @Test
    @DisplayName("a split double chest (partner unloaded, missing or mismatched) is partial")
    void splitDoubleChestIsPartial() {
        FoodStorageFixture unloaded = new FoodStorageFixture();
        ChestBlockEntity[] h = unloaded.doubleChest(1, A, false);
        unloaded.unload(h[1].getBlockPos());
        assertEquals("partner_unloaded", unloaded.read().reason());

        FoodStorageFixture mismatched = new FoodStorageFixture();
        ChestBlockEntity[] m = mismatched.doubleChest(1, A, false);
        mismatched.place(1, m[1].getBlockPos(), Blocks.CHEST.defaultBlockState(), false); // a single chest now
        assertEquals("partner_mismatch", mismatched.read().reason());

        FoodStorageFixture missing = new FoodStorageFixture();
        ChestBlockEntity[] n = missing.doubleChest(1, A, false);
        missing.dropBlockEntity(n[1].getBlockPos());
        assertEquals("partner_missing_block_entity", missing.read().reason());
    }

    @Test
    @DisplayName("queued tax food is reported beside the stores, never added to them")
    void taxQueueIsSeparate() {
        FoodStorageFixture f = fourChests();
        f.blockEntityAt(A).setItem(0, ItemStack.EMPTY);
        f.buffer().add(bread(32));
        VillageFoodReading reading = f.read();
        assertEquals(Status.COMPLETE, reading.status());
        assertEquals(0, reading.physicalFood());
        assertEquals(32, reading.queuedFood());

        FoodStorageFixture noStorage = new FoodStorageFixture();
        noStorage.buffer().add(bread(32));
        assertEquals(Status.ABSENT, noStorage.read().status(), "a queue is not a granary");
    }

    @Test
    @DisplayName("containers MCA records for other reasons, and unrelated blocks, are not scanned")
    void unrelatedContainersIgnored() {
        FoodStorageFixture f = fourChests();
        BlockPos barrel = new BlockPos(20, 64, 0);
        f.barrel(1, barrel, true).setItem(0, bread(64)); // recorded, holds food, but not a storage container
        f.record(1, Blocks.FURNACE, new BlockPos(24, 64, 0));
        assertEquals(32, f.read().physicalFood());
        assertEquals(4, f.read().expectedContainers());
    }

    @Test
    @DisplayName("the storage fingerprint is stable, and changes with the buildings or containers")
    void fingerprintTracksStorageIdentity() {
        FoodStorageFixture f = fourChests();
        long first = f.read().fingerprint();
        f.blockEntityAt(B).setItem(3, bread(5));
        assertEquals(first, f.read().fingerprint(), "contents are not identity");

        FoodStorageFixture moved = fourChests();
        moved.chest(1, new BlockPos(16, 64, 0));
        assertNotEquals(first, moved.read().fingerprint());

        FoodStorageFixture renumbered = new FoodStorageFixture();
        renumbered.lectern(2, new BlockPos(0, 64, 4));
        renumbered.chest(2, A).setItem(0, bread(32));
        renumbered.chest(2, B);
        renumbered.chest(2, C);
        renumbered.chest(2, D);
        assertNotEquals(first, renumbered.read().fingerprint(), "a replaced building is other storage");
    }

    @Test
    @DisplayName("reading a chest with an unrolled loot table counts nothing and rolls nothing")
    void lootChestIsNotUnpacked() {
        FoodStorageFixture f = fourChests();
        ChestBlockEntity loot = f.blockEntityAt(B);
        loot.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                ResourceLocation.withDefaultNamespace("chests/village/village_plains_house")), 7L);
        VillageFoodReading reading = f.read();
        assertEquals(Status.COMPLETE, reading.status());
        assertEquals(32, reading.physicalFood());
        assertTrue(loot.getLootTable() != null, "the loot table must still be pending");
    }

    @Test
    @DisplayName("edible items count by stack size; non-food does not")
    void foodSemantics() {
        assertEquals(3L, VillageFoodReader.edibleCount(new ItemStack(Items.ROTTEN_FLESH, 3)));
        assertEquals(5L, VillageFoodReader.edibleCount(new ItemStack(Items.GOLDEN_CARROT, 5)));
        assertEquals(0L, VillageFoodReader.edibleCount(new ItemStack(Items.WHEAT, 64)));
        assertEquals(0L, VillageFoodReader.edibleCount(ItemStack.EMPTY));
        assertFalse(VillageFoodReader.isStorageContainer(Blocks.LECTERN));
        assertTrue(VillageFoodReader.isStorageContainer(Blocks.TRAPPED_CHEST));
    }
}
