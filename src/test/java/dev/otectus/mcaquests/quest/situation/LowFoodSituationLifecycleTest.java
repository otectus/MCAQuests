package dev.otectus.mcaquests.quest.situation;

import dev.otectus.mcaquests.compat.FoodStorageFixture;
import dev.otectus.mcaquests.compat.VillageFoodReading;
import dev.otectus.mcaquests.network.SituationToastS2CPacket;
import dev.otectus.mcaquests.quest.situation.state.SituationInstance;
import dev.otectus.mcaquests.quest.situation.state.SituationSavedData;
import dev.otectus.mcaquests.quest.situation.state.SituationStatus;
import dev.otectus.mcaquests.quest.situation.state.TownsteadSignalStateSavedData;
import dev.otectus.mcaquests.quest.situation.trigger.LowFoodTrigger;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.otectus.mcaquests.compat.FoodStorageFixture.bread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server-side situation lifecycle for {@code low_food} (2.0.5): detector, trigger matching, the
 * open/throttle core with the shipped famine_relief numbers (duration 24,000, cooldown 72,000),
 * expiry, recovery clearing, persistence of the evidence tag, the pre-2.0.5 repair, and the toast
 * packet's wire shape. The send itself needs a live server and is covered by the packaged checks.
 */
class LowFoodSituationLifecycleTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static final ResourceLocation FAMINE = ResourceLocation.fromNamespaceAndPath("mcaquests", "famine_relief");
    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final int DURATION = 24_000;
    private static final int COOLDOWN = 72_000;
    private static final long INTERVAL = 200L;
    private static final BlockPos A = new BlockPos(0, 64, 0);

    /** One village on a dedicated server, scanned every 200 ticks. */
    private static final class World {
        final TownsteadSignalStateSavedData signals = new TownsteadSignalStateSavedData();
        SituationSavedData situations = new SituationSavedData();
        final LowFoodTrigger trigger = new LowFoodTrigger(16);
        final FoodStorageFixture storage = new FoodStorageFixture();
        final List<SituationInstance> opened = new ArrayList<>();
        long tick = 10_000L;
        int clears;
        int expiries;

        World(int food) {
            storage.lectern(1, new BlockPos(0, 64, 4));
            storage.chest(1, A).setItem(0, food == 0 ? ItemStack.EMPTY : bread(food));
            storage.chest(1, new BlockPos(4, 64, 0));
            storage.chest(1, new BlockPos(8, 64, 0));
            storage.chest(1, new BlockPos(12, 64, 0));
        }

        void food(int count) {
            storage.blockEntityAt(A).setItem(0, count == 0 ? ItemStack.EMPTY : bread(count));
        }

        /** SituationDetectors.scanLowFood + SituationManager.onSignal + SituationManager.tick, minus the server. */
        void scan() {
            tick += INTERVAL;
            VillageFoodReading reading = storage.read();
            SituationDetectors.FoodObservation obs = SituationDetectors.observeLowFood(signals, "1", reading,
                    List.of(trigger.threshold()), tick, SituationDetectors.continuityTicks(INTERVAL));
            if (obs.signals()) {
                TriggerSignal signal = TriggerSignal.lowFood(null, 1, obs.currentFood(), obs.previousFood());
                if (trigger.matches(signal)) {
                    UUID id = UUID.randomUUID();
                    Optional<SituationInstance> open = SituationManager.tryOpen(situations, FAMINE, DURATION, COOLDOWN,
                            OVERWORLD, 1, null, null, tick, 3, 0L, id, 1L);
                    open.ifPresent(instance -> {
                        instance.setEvidence(SituationInstance.EVIDENCE_FOOD_WATCH);
                        opened.add(instance);
                    });
                }
            }
            for (SituationInstance instance : List.copyOf(situations.allInstances())) {
                if (!instance.isOpen()) {
                    continue;
                }
                boolean expired = instance.isExpiredAt(tick);
                boolean cleared = !expired && reading.stableFood().isPresent()
                        && reading.stableFood().getAsInt() > trigger.threshold();
                switch (SituationManager.tickDecision(true, expired, cleared)) {
                    case EXPIRE -> { expiries++; situations.removeInstance(instance.instanceId()); }
                    case CLEAR -> { clears++; situations.removeInstance(instance.instanceId()); }
                    case NONE -> { }
                }
            }
        }

        void scans(int n) {
            for (int i = 0; i < n; i++) {
                scan();
            }
        }

        void restart() {
            situations = SituationSavedData.load(situations.save(new CompoundTag(), RegistryAccess.EMPTY),
                    RegistryAccess.EMPTY);
        }
    }

    @Test
    @DisplayName("no storage, empty storage and the tax queue never open a famine")
    void zeroFalseOpenings() {
        World empty = new World(0);
        empty.scans(1_000);
        empty.storage.buffer().add(bread(32));
        empty.scans(10);
        empty.storage.buffer().clear();
        empty.scans(1_000);
        assertEquals(0, empty.opened.size());

        World partial = new World(32);
        partial.scan();
        partial.storage.unload(A);
        partial.scans(1_000);
        assertEquals(0, partial.opened.size());
    }

    @Test
    @DisplayName("a sustained 32 -> 16 drop opens once, stays silent while low past cooldown, clears on restock, recurs later")
    void oneOpeningPerEpisode() {
        World w = new World(32);
        w.scans(5);
        w.food(16);
        w.scans(2);
        assertEquals(1, w.opened.size(), "one eligible opening");
        assertEquals(SituationInstance.EVIDENCE_FOOD_WATCH, w.opened.get(0).evidence());

        w.scans((DURATION + COOLDOWN) / (int) INTERVAL + 100); // past expiry and cooldown, still low
        assertEquals(1, w.opened.size(), "silence while low beyond the cooldown");
        assertEquals(1, w.expiries);

        w.food(48);
        w.scans(3);
        w.food(4);
        w.scans(3);
        assertEquals(2, w.opened.size(), "a later valid recurrence after cooldown");
        w.food(48);
        w.scans(1);
        assertEquals(1, w.clears, "a verified restock clears the open famine");
    }

    @Test
    @DisplayName("restart mid-situation keeps the instance and its evidence, and does not reopen")
    void restartKeepsInstance() {
        World w = new World(32);
        w.scan();
        w.food(0);
        w.scans(2);
        w.restart();
        SituationInstance reloaded = w.situations.allInstances().iterator().next();
        assertEquals(SituationInstance.EVIDENCE_FOOD_WATCH, reloaded.evidence());
        w.scans(50);
        assertEquals(1, w.opened.size());
    }

    @Test
    @DisplayName("pre-2.0.5 famines are retired only where storage proves them unfounded")
    void legacyRepairNeedsProof() {
        SituationInstance legacy = new SituationInstance(UUID.randomUUID(), FAMINE, OVERWORLD, 1, null, null,
                0L, DURATION, 1L, SituationStatus.OPEN);
        FoodStorageFixture none = new FoodStorageFixture();
        assertTrue(SituationManager.isUnfoundedLegacyFamine(legacy, none.read()), "no granary: unfounded");

        World low = new World(4);
        assertFalse(SituationManager.isUnfoundedLegacyFamine(legacy, low.storage.read()), "really low: kept");
        assertFalse(SituationManager.isUnfoundedLegacyFamine(legacy, VillageFoodReading.unavailable("x")),
                "cannot see: kept");

        SituationInstance current = SituationInstance.load(legacy.save());
        current.setEvidence(SituationInstance.EVIDENCE_FOOD_WATCH);
        SituationInstance roundTrip = SituationInstance.load(current.save());
        assertFalse(SituationManager.isUnfoundedLegacyFamine(roundTrip, none.read()), "2.0.5 openings are never repaired");
    }

    @Test
    @DisplayName("the toast payload carries the instance and definition ids (protocol 26)")
    void toastPacketRoundTrip() {
        UUID id = UUID.randomUUID();
        SituationToastS2CPacket sent = new SituationToastS2CPacket(Component.literal("Empty Granaries"), id, FAMINE);
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        SituationToastS2CPacket.STREAM_CODEC.encode(buf, sent);
        SituationToastS2CPacket received = SituationToastS2CPacket.STREAM_CODEC.decode(buf);
        assertEquals(id, received.instanceId());
        assertEquals(FAMINE, received.defId());
        assertEquals("Empty Granaries", received.title().getString());
        assertEquals(0, buf.readableBytes());
    }

    @Test
    @DisplayName("trace rate limit: an unchanged outcome logs once per window, a change logs at once")
    void traceRateLimit() {
        assertTrue(SituationTrace.shouldLog("k", "UPDATE", 0L));
        assertFalse(SituationTrace.shouldLog("k", "UPDATE", 200L));
        assertTrue(SituationTrace.shouldLog("k", "PENDING", 400L));
        assertTrue(SituationTrace.shouldLog("k", "PENDING", 400L + SituationTrace.REPEAT_TICKS));
    }
}
