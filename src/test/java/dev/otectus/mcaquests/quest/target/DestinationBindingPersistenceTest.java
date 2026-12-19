package dev.otectus.mcaquests.quest.target;

import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Accepted destinations survive saves in their 1.8.1 shape, read 1.8.0 saves unchanged, and can be
 * enriched but never quietly moved (1.8.1).
 */
class DestinationBindingPersistenceTest {

    @Test
    void distinctSelectionRadiiDoNotShareAnAnchor() {
        var near = new LocationAnchor(LocationAnchor.Type.NEAREST_VILLAGE, Optional.of(48),
                Optional.empty(), Optional.empty());
        var far = new LocationAnchor(LocationAnchor.Type.NEAREST_VILLAGE, Optional.of(96),
                Optional.empty(), Optional.empty());
        assertFalse(near.fingerprint().equals(far.fingerprint()));
    }

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");

    private static ActiveQuest quest() {
        return ActiveQuest.create(ResourceLocation.fromNamespaceAndPath("mcaquests", "relations_repair_the_well"), UUID.randomUUID(),
                Component.literal("Harry"), ResourceLocation.withDefaultNamespace("mason"), OVERWORLD, 0L, 1, null);
    }

    @Test
    @DisplayName("provenance and the approximate flag round-trip; a 1.8.0 record loads as it did")
    void frozenLocationRoundTrip() {
        FrozenLocation vanilla = FrozenLocation.vanillaVillage(new BlockPos(-272, 0, 48), OVERWORLD);
        FrozenLocation loaded = FrozenLocation.load(vanilla.save());
        assertEquals(vanilla, loaded);
        assertTrue(loaded.approximate());

        FrozenLocation old = FrozenLocation.of(new BlockPos(-272, 0, 48), OVERWORLD); // how 1.7.x froze the fallback
        CompoundTag oldTag = old.save();
        assertFalse(oldTag.contains("provenance"));
        FrozenLocation reread = FrozenLocation.load(oldTag);
        assertEquals(Optional.empty(), reread.provenance());
        assertEquals(FrozenLocation.Provenance.VANILLA_VILLAGE,
                reread.effectiveProvenance(LocationAnchor.Type.NEAREST_VILLAGE), "inferred, never stored");
        assertEquals(FrozenLocation.Provenance.MCA_VILLAGE,
                FrozenLocation.load(FrozenLocation.village(BlockPos.ZERO, OVERWORLD, 4).save())
                        .effectiveProvenance(LocationAnchor.Type.HOME_VILLAGE));
    }

    @Test
    @DisplayName("an unknown provenance from a newer build reads as not recorded, never as an error")
    void unknownProvenance() {
        CompoundTag tag = FrozenLocation.vanillaVillage(BlockPos.ZERO, OVERWORLD).save();
        tag.putString("provenance", "SOMETHING_NEW");
        FrozenLocation loaded = FrozenLocation.load(tag);
        assertNotNull(loaded);
        assertEquals(Optional.empty(), loaded.provenance());
    }

    @Test
    @DisplayName("a binding can be enriched with its MCA village, and never moved by enriching")
    void enrichNeverRetargets() {
        ActiveQuest active = quest();
        FrozenLocation bound = FrozenLocation.vanillaVillage(new BlockPos(-272, 0, 48), OVERWORLD);
        active.freezeLocation("nearest_village", bound);
        assertTrue(active.enrichLocation("nearest_village", bound.withVillage(9)));
        assertEquals(OptionalInt.of(9), active.frozenLocation("nearest_village").villageId());
        assertFalse(active.enrichLocation("nearest_village",
                FrozenLocation.village(new BlockPos(500, 64, 500), OVERWORLD, 10)), "another village is not enrichment");
        assertEquals(new BlockPos(-272, 0, 48), active.frozenLocation("nearest_village").pos());
        active.freezeLocation("nearest_village", FrozenLocation.village(new BlockPos(1, 1, 1), OVERWORLD, 11));
        assertEquals(new BlockPos(-272, 0, 48), active.frozenLocation("nearest_village").pos(),
                "freezing again is ignored: a bound destination does not move");
    }

    @Test
    @DisplayName("a running search keeps its origin and world across a save, and ends when bound")
    void searchRoundTrip() {
        ActiveQuest active = quest();
        LocationSearch search = LocationSearch.start(new BlockPos(-280, 140, 40), OVERWORLD, 1200L);
        active.recordLocationSearch("nearest_village", search);
        ActiveQuest restarted = ActiveQuest.load(active.save());
        assertEquals(search, restarted.locationSearch("nearest_village"));
        restarted.freezeLocation("nearest_village", FrozenLocation.vanillaVillage(new BlockPos(-272, 0, 48), OVERWORLD));
        assertNull(restarted.locationSearch("nearest_village"));
        assertNull(ActiveQuest.load(restarted.save()).locationSearch("nearest_village"));
        LocationSearch missed = search.miss(7000L);
        assertTrue(missed.missed());
        assertEquals(missed, LocationSearch.load(missed.save()));
        assertNull(LocationSearch.load(new CompoundTag()));
    }

    @Test
    @DisplayName("a 1.7.x save with its vanilla fallback frozen under the old key loads with that record intact")
    void legacyFallbackRecordSurvives() {
        ActiveQuest active = quest();
        active.freezeLocation("nearest_village" + LocationAnchor.LEGACY_VANILLA_SUFFIX,
                FrozenLocation.of(new BlockPos(-272, 0, 48), OVERWORLD));
        ActiveQuest restarted = ActiveQuest.load(active.save());
        FrozenLocation legacy = restarted.frozenLocation("nearest_village/vanilla");
        assertNotNull(legacy, "the evidence binding() adopts is still there after an upgrade");
        assertEquals(new BlockPos(-272, 0, 48), legacy.pos());
        assertNull(restarted.frozenLocation("nearest_village"), "nothing is adopted before the quest is read");
    }

    @Test
    @DisplayName("the repair log is bounded and survives a save")
    void repairLog() {
        ActiveQuest active = quest();
        for (int i = 0; i < ActiveQuest.REPAIR_LOG_LIMIT + 3; i++) {
            active.recordRepair("repair " + i);
        }
        assertEquals(ActiveQuest.REPAIR_LOG_LIMIT, active.repairLog().size());
        assertEquals("repair 3", active.repairLog().get(0), "the oldest are dropped first");
        assertEquals(active.repairLog(), ActiveQuest.load(active.save()).repairLog());
    }
}
