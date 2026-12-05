package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Last-known whereabouts and used portals are bounded, honest and per save (1.9.0). */
class KnownPlacesTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation NETHER = ResourceLocation.withDefaultNamespace("the_nether");

    @Test
    @DisplayName("a villager standing still costs no writes; one who moved is re-recorded")
    void observeThreshold() {
        KnownPlaces places = new KnownPlaces();
        UUID rowan = UUID.randomUUID();
        assertTrue(places.observe(rowan, "Rowan", OVERWORLD, new BlockPos(10, 64, 10), 0L, KnownPlaces.Source.SEEN));
        assertFalse(places.observe(rowan, "Rowan", OVERWORLD, new BlockPos(11, 64, 10), 20L, KnownPlaces.Source.SEEN));
        assertTrue(places.observe(rowan, "Rowan", OVERWORLD, new BlockPos(40, 64, 10), 40L, KnownPlaces.Source.SEEN));
        assertEquals(new BlockPos(40, 64, 10), places.person(rowan).orElseThrow().pos());
    }

    @Test
    @DisplayName("the record is bounded, oldest dropped first")
    void bounded() {
        KnownPlaces places = new KnownPlaces();
        UUID first = UUID.randomUUID();
        places.observe(first, "first", OVERWORLD, BlockPos.ZERO, 0L, KnownPlaces.Source.ACCEPTED);
        for (int i = 0; i < KnownPlaces.MAX_PEOPLE; i++) {
            places.observe(UUID.randomUUID(), "v" + i, OVERWORLD, new BlockPos(i * 100, 64, 0), i, KnownPlaces.Source.SEEN);
        }
        assertEquals(KnownPlaces.MAX_PEOPLE, places.peopleCount());
        assertTrue(places.person(first).isEmpty());
    }

    @Test
    @DisplayName("a portal used twice is one portal; the nearest one into a dimension is offered")
    void portals() {
        KnownPlaces places = new KnownPlaces();
        places.recordPortal(OVERWORLD, new BlockPos(0, 64, 0), NETHER, new BlockPos(0, 70, 0), 0L);
        places.recordPortal(OVERWORLD, new BlockPos(2, 64, 1), NETHER, new BlockPos(0, 70, 0), 5L);
        places.recordPortal(OVERWORLD, new BlockPos(800, 64, 0), NETHER, new BlockPos(100, 70, 0), 9L);
        assertEquals(2, places.portals().size());
        assertEquals(new BlockPos(2, 64, 1),
                places.portal(OVERWORLD, NETHER, new BlockPos(5, 64, 5)).orElseThrow().fromPos());
        assertTrue(places.portal(NETHER, OVERWORLD, BlockPos.ZERO).isEmpty(),
                "the way back is only known once it has been used");
    }

    @Test
    @DisplayName("readings expire, and round-trip through the save")
    void expireAndSave() {
        KnownPlaces places = new KnownPlaces();
        UUID rowan = UUID.randomUUID();
        places.observe(rowan, "Rowan", OVERWORLD, new BlockPos(1, 2, 3), 100L, KnownPlaces.Source.ACCEPTED);
        places.recordPortal(OVERWORLD, BlockPos.ZERO, NETHER, BlockPos.ZERO, 100L);
        CompoundTag tag = places.save();

        KnownPlaces loaded = new KnownPlaces();
        loaded.load(tag);
        assertEquals(KnownPlaces.Source.ACCEPTED, loaded.person(rowan).orElseThrow().source());
        assertEquals(1, loaded.portals().size());

        assertFalse(loaded.expire(200L, 0L), "zero keeps everything");
        assertTrue(loaded.expire(100L + 24000L * 2, 24000L));
        assertTrue(loaded.isEmpty());
    }

    @Test
    @DisplayName("a newer save shape is left unread rather than misread")
    void newerVersion() {
        CompoundTag tag = new KnownPlaces().save();
        tag.putInt("v", KnownPlaces.VERSION + 1);
        KnownPlaces loaded = new KnownPlaces();
        loaded.load(tag);
        assertTrue(loaded.isEmpty());
    }
}
