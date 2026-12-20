package dev.otectus.mcaquests.narrative;

import dev.otectus.mcaquests.narrative.circumstance.CircumstanceProvenance;
import dev.otectus.mcaquests.narrative.event.NarrativeEvent;
import dev.otectus.mcaquests.narrative.event.NarrativeEventBus;
import dev.otectus.mcaquests.narrative.event.NarrativeEventTypes;
import dev.otectus.mcaquests.narrative.opportunity.DiscoveryChannel;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityOwnership;
import dev.otectus.mcaquests.narrative.opportunity.OpportunityStatus;
import dev.otectus.mcaquests.network.S2CSyncWorldAffairsPacket;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic scalability & memory regression benchmarks validating Section 19 budgets across
 * large villager populations, event storms, extended multi-week lifetimes, and network wire sizes.
 */
class NarrativePerformanceBenchmarkTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void cleanup() {
        NarrativeEventBus.resetForTest();
    }

    @Test
    @DisplayName("500 villagers across 20 settlements, 5k events, 100 circs, 35-day compaction & packet size stay within budgets")
    void scalabilityAndBudgetBenchmarks() throws Exception {
        NarrativeEventBus.resetForTest();
        NarrativeSimulationHarness sim = new NarrativeSimulationHarness(777777L);

        // 1. Large villager population: 500 villagers across 20 settlements
        long t0 = System.nanoTime();
        String[] profs = {"minecraft:farmer", "minecraft:armorer", "minecraft:librarian", "mca:guard", "mca:trader"};
        for (int s = 1; s <= 20; s++) {
            for (int v = 0; v < 25; v++) {
                sim.spawnVirtualVillager(s, "Villager_" + s + "_" + v, profs[v % profs.length], "curious");
            }
        }
        double villagerSetupMs = (System.nanoTime() - t0) / 1_000_000.0;
        assertTrue(sim.profiles.size() == 500);
        assertTrue(villagerSetupMs < 2000.0, "500 villager derivation took too long: " + villagerSetupMs + " ms");

        // 2. High event volume storm (5,000 events -> bounded queue/dedupe/backpressure, no OOM or cascade)
        long t1 = System.nanoTime();
        for (int i = 0; i < 5000; i++) {
            NarrativeEventBus.publish(null, NarrativeEvent.builder(NarrativeEventTypes.SETTLEMENT_SHORTAGE.id())
                    .sourceModId("benchmark")
                    .gameTime(sim.gameTime() + i)
                    .settlementId(OptionalInt.of((i % 20) + 1))
                    .dedupeKey("storm:" + (i % 1500))
                    .build());
        }
        int drained = 0;
        for (int tick = 0; tick < 32; tick++) {
            drained += NarrativeEventBus.drainBudget(null, 32);
        }
        double eventBurstMs = (System.nanoTime() - t1) / 1_000_000.0;
        var busStats = NarrativeEventBus.stats();
        assertTrue(busStats.pending() <= 512, "Event queue must stay capped");
        assertTrue(eventBurstMs < 500.0, "Event burst exceeded time budget: " + eventBurstMs + " ms");

        // 3. 100 active circumstances across 20 settlements -> staggered evaluation tick latency
        List<ResourceLocation> circIds = new ArrayList<>(sim.circumstanceTypes.keySet());
        for (int i = 0; i < 100; i++) {
            sim.openCircumstance(circIds.get(i % circIds.size()), (i % 20) + 1,
                    CircumstanceProvenance.GENERATED_NARRATIVE, 45, 50, "bench:" + i);
        }
        long evalTotalNs = 0L;
        int evalCycles = 25;
        for (int c = 0; c < evalCycles; c++) {
            long start = System.nanoTime();
            sim.stepTicks(200L);
            evalTotalNs += (System.nanoTime() - start);
        }
        double avgCycleMs = (evalTotalNs / (double) evalCycles) / 1_000_000.0;
        assertTrue(avgCycleMs < 15.0, "Average staggered director cycle exceeded budget: " + avgCycleMs + " ms");

        // 4. Extended 35-day world lifetime + NBT persistence footprint check
        long t3 = System.nanoTime();
        sim.advanceDays(35, 1200L);
        double extendedSimMs = (System.nanoTime() - t3) / 1_000_000.0;
        var snap = sim.saveSnapshot();
        int totalNbtBytes = nbtSize(snap.circumstancesTag())
                + nbtSize(snap.opportunitiesTag())
                + nbtSize(snap.autonomyTag())
                + nbtSize(snap.profilesTag())
                + nbtSize(snap.historyTag());
        assertTrue(totalNbtBytes < 512_000, "Persisted narrative NBT grew unexpectedly large: " + totalNbtBytes + " B");

        // 5. Wire size for full-cap S2CSyncWorldAffairsPacket (32 circs, 48 opps, 48 chronicle records)
        List<S2CSyncWorldAffairsPacket.CircumstanceSummary> wc = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            wc.add(new S2CSyncWorldAffairsPacket.CircumstanceSummary(
                    UUID.randomUUID(), circIds.get(i % circIds.size()), "economy", "active",
                    NarrativeSimulationHarness.OVERWORLD, i, Component.literal("Settlement " + i),
                    50, 50, 1, Component.literal("Affair " + i), Component.literal("Description " + i)));
        }
        List<S2CSyncWorldAffairsPacket.OpportunitySummary> wo = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            wo.add(new S2CSyncWorldAffairsPacket.OpportunitySummary(
                    UUID.randomUUID(), UUID.randomUUID(),
                    ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer_wheat_request"),
                    Component.literal("Opportunity " + i), Component.literal("Context line"),
                    OpportunityOwnership.SHARED_COOPERATIVE.serializedName(),
                    DiscoveryChannel.NOTICEBOARD.serializedName(), false, OpportunityStatus.AVAILABLE.serializedName(),
                    NarrativeSimulationHarness.OVERWORLD, i, Component.literal("Settlement " + i),
                    50, 96000L, false, 0, 4, 1, true, ""));
        }
        List<S2CSyncWorldAffairsPacket.ChronicleSummary> wh = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            wh.add(new S2CSyncWorldAffairsPacket.ChronicleSummary(
                    UUID.randomUUID(), 24000L * (i + 1), NarrativeSimulationHarness.OVERWORLD, i,
                    Component.literal("Settlement " + i), "notable", "confirmed_fact", "economy",
                    Component.literal("Historical milestone summary line " + i), "mcaquests"));
        }
        RegistryFriendlyByteBuf pktBuf = TestRegistries.buffer();
        S2CSyncWorldAffairsPacket.STREAM_CODEC.encode(
                pktBuf, new S2CSyncWorldAffairsPacket(wc, wo, List.of(), wh));
        int packetBytes = pktBuf.readableBytes();
        assertTrue(packetBytes < 32_768, "Full WorldAffairs snapshot packet exceeded 32KB budget: " + packetBytes + " B");

        System.out.printf(
                "BENCHMARK_METRICS: villagers500=%.2fms | eventBurst5000=%.2fms (published=%d, dedup=%d, dropped=%d, drained=%d) "
                        + "| avgDirectorCycle=%.3fms | extended35Days=%.2fms | totalNbtBytes=%d | worldAffairsPacketBytes=%d%n",
                villagerSetupMs, eventBurstMs, busStats.published(), busStats.deduplicated(),
                busStats.droppedBackpressure(), drained, avgCycleMs, extendedSimMs, totalNbtBytes, packetBytes);
    }

    private static int nbtSize(CompoundTag tag) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            NbtIo.write(tag, dos);
        }
        return baos.size();
    }
}
