package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceCategory;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceManager;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceSavedData;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceScope;
import dev.otectus.mcaquests.narrative.circumstance.CircumstanceStatus;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircumstanceManagerTest {

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation FOOD_SHORTAGE = ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage");
    private static final ResourceLocation BRIDGE_DAMAGED = ResourceLocation.fromNamespaceAndPath("mcaquests", "damaged_infrastructure");

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static CircumstanceManager.OpenSpec spec(ResourceLocation type, CircumstanceProvenance prov,
                                                     int villageId, String extKey) {
        return new CircumstanceManager.OpenSpec(
                type, CircumstanceCategory.FOOD_SUPPLY, prov, CircumstanceScope.SETTLEMENT,
                OVERWORLD, OptionalInt.of(villageId), null, null, new BlockPos(10, 64, 10),
                45, 50, 24000L, 12000L, "mcaquests", extKey, UUID.randomUUID());
    }

    @Test
    @DisplayName("circumstances deduplicate by external key and settlement/type, and respect caps")
    void deduplicationAndCaps() {
        CircumstanceSavedData data = new CircumstanceSavedData();
        Optional<Circumstance> first = CircumstanceManager.openOrUpdatePure(
                data, null, spec(FOOD_SHORTAGE, CircumstanceProvenance.OBSERVED_WORLD, 7, "ext-1"),
                100L, 10, 2);
        assertTrue(first.isPresent());

        // Same externalKey updates existing instead of creating duplicate
        Optional<Circumstance> dupExt = CircumstanceManager.openOrUpdatePure(
                data, null, spec(FOOD_SHORTAGE, CircumstanceProvenance.OBSERVED_WORLD, 7, "ext-1"),
                120L, 10, 2);
        assertTrue(dupExt.isPresent());
        assertEquals(first.get().id(), dupExt.get().id());
        assertEquals(1, data.liveCount());

        // Second distinct type in same settlement succeeds up to cap 2
        assertTrue(CircumstanceManager.openOrUpdatePure(
                data, null, spec(BRIDGE_DAMAGED, CircumstanceProvenance.GENERATED_NARRATIVE, 7, ""),
                130L, 10, 2).isPresent());
        assertEquals(2, data.liveForSettlement(OVERWORLD, 7).size());

        // Third distinct type in settlement 7 hits per-settlement cap
        assertFalse(CircumstanceManager.openOrUpdatePure(
                data, null, spec(ResourceLocation.fromNamespaceAndPath("mcaquests", "crime"), CircumstanceProvenance.GENERATED_NARRATIVE, 7, ""),
                140L, 10, 2).isPresent());
    }

    @Test
    @DisplayName("contradiction evaluator blocks contradicting generated circumstances")
    void contradictionCheckBlocksFictionalConflict() {
        ResourceLocation guardedType = ResourceLocation.fromNamespaceAndPath("mcaquests",
                "guarded_test_" + UUID.randomUUID().toString().substring(0, 6));
        CircumstanceManager.registerContradictionEvaluator((server, spec) ->
                spec.typeId().equals(guardedType) && spec.provenance() == CircumstanceProvenance.GENERATED_NARRATIVE
                        ? Optional.of("surplus_verified") : Optional.empty());

        CircumstanceSavedData data = new CircumstanceSavedData();
        assertTrue(CircumstanceManager.openOrUpdatePure(
                data, null, spec(guardedType, CircumstanceProvenance.GENERATED_NARRATIVE, 5, ""),
                100L, 10, 5).isEmpty());
        assertTrue(CircumstanceManager.openOrUpdatePure(
                data, null, spec(guardedType, CircumstanceProvenance.EXTERNAL_SIMULATION, 5, "auth-1"),
                100L, 10, 5).isPresent());
    }

    @Test
    @DisplayName("circumstance NBT round-trip preserves indices, unreadable entries, and prunes old terminal records")
    void persistenceAndPruning() {
        CircumstanceSavedData data = new CircumstanceSavedData();
        Circumstance live = CircumstanceManager.openOrUpdatePure(
                data, null, spec(FOOD_SHORTAGE, CircumstanceProvenance.OBSERVED_WORLD, 3, "key-a"),
                100L, 10, 5).orElseThrow();
        UUID npc = live.affectedNpcs().iterator().next();
        live.applyDelta(50, 10, 5, 200L);
        live.markTerminal(CircumstanceStatus.RESOLVED, "supplied", 200L);
        data.markUpdated(live);

        CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        ListTag entries = saved.getList("entries", net.minecraft.nbt.Tag.TAG_COMPOUND);
        CompoundTag corrupt = new CompoundTag();
        corrupt.putString("garbage", "preserve_me");
        entries.add(corrupt);

        CircumstanceSavedData reloaded = CircumstanceSavedData.load(saved);
        assertEquals(1, reloaded.unreadableCount());
        assertTrue(reloaded.findByExternalKey("key-a").isPresent());
        assertEquals("supplied", reloaded.get(live.id()).orElseThrow().resolvedOutcome());
        assertTrue(reloaded.liveForNpc(npc).isEmpty(), "terminal circumstance not returned as live");

        int pruned = reloaded.pruneTerminal(200L + CircumstanceSavedData.TERMINAL_RETENTION_TICKS + 1L);
        assertEquals(1, pruned);
        assertTrue(reloaded.get(live.id()).isEmpty());
    }
}
