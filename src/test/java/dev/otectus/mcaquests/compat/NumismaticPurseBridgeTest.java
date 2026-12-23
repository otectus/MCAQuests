package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.quest.objective.InventoryTransfer;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link NumismaticPurseBridge} counting, partial inventory + purse reservation,
 * destination stack synthesis, and transaction rollback without requiring Numismatic Overhaul installed.
 */
class NumismaticPurseBridgeTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void clearSeam() {
        NumismaticPurseBridge.setBackendForTest(null);
    }

    private static ServerPlayer inventoryOnlyPlayer() throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field access = unsafeType.getDeclaredField("theUnsafe");
        access.setAccessible(true);
        ServerPlayer player = (ServerPlayer) unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(access.get(null), ServerPlayer.class);
        player.setUUID(UUID.randomUUID());
        Field inventory = Player.class.getDeclaredField("inventory");
        inventory.setAccessible(true);
        inventory.set(player, new Inventory(player));
        return player;
    }

    private static NumismaticPurseBridge.Backend coinBackend(AtomicLong balance, AtomicBoolean failModify) {
        return new NumismaticPurseBridge.Backend() {
            @Override
            public long balance(Player player) {
                return balance.get();
            }

            @Override
            public boolean modify(Player player, long deltaBronze, boolean silent) {
                if (failModify.get()) {
                    return false;
                }
                balance.addAndGet(deltaBronze);
                return true;
            }

            @Override
            public OptionalLong unitBronzeValue(Item item) {
                if (item == Items.COPPER_INGOT) return OptionalLong.of(NumismaticPurseBridge.BRONZE_PER_BRONZE);
                if (item == Items.IRON_NUGGET) return OptionalLong.of(NumismaticPurseBridge.BRONZE_PER_SILVER);
                if (item == Items.GOLD_INGOT) return OptionalLong.of(NumismaticPurseBridge.BRONZE_PER_GOLD);
                return OptionalLong.empty();
            }
        };
    }

    @Test
    @DisplayName("coin values map cleanly across bronze, silver, gold denominations and ignore non-coins")
    void coinValuesAndAvailableUnits() throws Exception {
        assertEquals(1L, NumismaticPurseBridge.unitBronzeValue(
                ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "bronze_coin")).orElseThrow());
        assertEquals(100L, NumismaticPurseBridge.unitBronzeValue(
                ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "silver_coin")).orElseThrow());
        assertEquals(10_000L, NumismaticPurseBridge.unitBronzeValue(
                ResourceLocation.fromNamespaceAndPath("numismaticoverhaul", "gold_coin")).orElseThrow());
        assertTrue(NumismaticPurseBridge.unitBronzeValue(
                ResourceLocation.fromNamespaceAndPath("minecraft", "emerald")).isEmpty());

        AtomicLong balance = new AtomicLong(250L);
        NumismaticPurseBridge.setBackendForTest(coinBackend(balance, new AtomicBoolean(false)));
        ServerPlayer player = inventoryOnlyPlayer();

        assertEquals(250, NumismaticPurseBridge.availableUnits(player, Items.COPPER_INGOT));
        assertEquals(2, NumismaticPurseBridge.availableUnits(player, Items.IRON_NUGGET));
        assertEquals(0, NumismaticPurseBridge.availableUnits(player, Items.GOLD_INGOT));
        assertEquals(0, NumismaticPurseBridge.availableUnits(player, Items.BREAD));
    }

    @Test
    @DisplayName("InventoryTransfer.Plan spends physical coins first and fills remainder from the purse into destination")
    void partialPhysicalAndPurseReservationWithDestinationSynthesis() throws Exception {
        AtomicLong balance = new AtomicLong(450L); // 4.5 silver coins
        NumismaticPurseBridge.setBackendForTest(coinBackend(balance, new AtomicBoolean(false)));
        ServerPlayer player = inventoryOnlyPlayer();

        SimpleContainer source = new SimpleContainer(new ItemStack(Items.IRON_NUGGET, 2));
        SimpleContainer destination = new SimpleContainer(2);

        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source, player);
        assertTrue(plan.reserve(null, Items.IRON_NUGGET, stack -> stack.is(Items.IRON_NUGGET), 5, destination, true));
        assertTrue(plan.commit());
        assertEquals(InventoryTransfer.Outcome.COMMITTED, plan.outcome());
        assertTrue(source.isEmpty());
        assertEquals(5, destination.getItem(0).getCount());
        assertEquals(Items.IRON_NUGGET, destination.getItem(0).getItem());
        assertEquals(150L, balance.get(), "only the remaining 3 coins (300 bronze) should be debited");
    }

    @Test
    @DisplayName("failed commit restores physical inventory and refunds debited purse balance silently")
    void rollbackRestoresPurseBalanceOnFailure() throws Exception {
        AtomicLong balance = new AtomicLong(500L);
        AtomicBoolean sawSilentRefund = new AtomicBoolean();
        NumismaticPurseBridge.setBackendForTest(new NumismaticPurseBridge.Backend() {
            @Override
            public long balance(Player player) {
                return balance.get();
            }

            @Override
            public boolean modify(Player player, long deltaBronze, boolean silent) {
                if (deltaBronze > 0L && silent) {
                    sawSilentRefund.set(true);
                }
                balance.addAndGet(deltaBronze);
                return true;
            }

            @Override
            public OptionalLong unitBronzeValue(Item item) {
                return item == Items.IRON_NUGGET ? OptionalLong.of(100L) : OptionalLong.empty();
            }
        });

        ServerPlayer player = inventoryOnlyPlayer();
        SimpleContainer source = new SimpleContainer(new ItemStack(Items.IRON_NUGGET, 2));
        SimpleContainer destination = new SimpleContainer(1);
        destination.addListener(ignored -> {
            throw new IllegalStateException("simulated villager inventory rejection");
        });

        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(source, player);
        assertTrue(plan.reserve(null, Items.IRON_NUGGET, stack -> stack.is(Items.IRON_NUGGET), 5, destination, true));
        assertFalse(plan.commit());
        assertEquals(InventoryTransfer.Outcome.RESTORED, plan.outcome());
        assertEquals(2, source.getItem(0).getCount(), "physical stack must be restored");
        assertTrue(destination.isEmpty(), "destination must be restored");
        assertTrue(sawSilentRefund.get(), "rollback must silently refund the debited purse balance");
        assertEquals(500L, balance.get(), "purse balance must return to exact pre-commit total");
    }

    @Test
    @DisplayName("resolveAgainst rejects an empty ClassLoader and binds Numismatic 4.0.0 & 2.0.1 jars when supplied")
    void resolveAgainstKnownLayoutsAndOptionalRealJars() throws Exception {
        ClassLoader empty = new URLClassLoader(new URL[0], NumismaticPurseBridgeTest.class.getClassLoader());
        assertEquals(null, NumismaticPurseBridge.resolveAgainst(empty),
                "empty ClassLoader must not resolve a fake purse backend");

        String jar4Prop = System.getProperty("numismaticJar4", "");
        if (!jar4Prop.isBlank()) {
            Path jar4 = Path.of(jar4Prop);
            Assumptions.assumeTrue(Files.isRegularFile(jar4), "numismaticJar4 missing: " + jar4);
            try (URLClassLoader loader = new URLClassLoader(new URL[]{jar4.toUri().toURL()},
                    NumismaticPurseBridgeTest.class.getClassLoader())) {
                NumismaticPurseBridge.Backend resolved = NumismaticPurseBridge.resolveAgainst(loader);
                assertTrue(resolved != null, "Expected notsosig 4.0.0 backend for " + jar4);
            }
        }

        String jar2Prop = System.getProperty("numismaticJar2", "");
        if (!jar2Prop.isBlank()) {
            Path jar2 = Path.of(jar2Prop);
            Assumptions.assumeTrue(Files.isRegularFile(jar2), "numismaticJar2 missing: " + jar2);
            try (URLClassLoader loader = new URLClassLoader(new URL[]{jar2.toUri().toURL()},
                    NumismaticPurseBridgeTest.class.getClassLoader())) {
                NumismaticPurseBridge.Backend resolved = NumismaticPurseBridge.resolveAgainst(loader);
                assertTrue(resolved != null, "Expected tallestred 2.0.1 backend for " + jar2);
            }
        }
    }

    @Test
    @DisplayName("16-coin purse-only market bells delivery transfers full coin stack into villager inventory")
    void sixteenCoinPurseOnlyTransferIntoVillagerInventory() throws Exception {
        AtomicLong balance = new AtomicLong(2_000L); // 20 silver coins in purse, 0 in physical inventory
        NumismaticPurseBridge.setBackendForTest(coinBackend(balance, new AtomicBoolean(false)));
        ServerPlayer player = inventoryOnlyPlayer();

        SimpleContainer villagerInventory = new SimpleContainer(8);
        InventoryTransfer.Plan plan = new InventoryTransfer.Plan(player.getInventory(), player);
        assertTrue(plan.reserve(InventoryTransfer.defaultSourceSlots(player.getInventory()),
                Items.IRON_NUGGET, stack -> stack.is(Items.IRON_NUGGET), 16, villagerInventory, true));
        assertTrue(plan.commit());
        assertEquals(InventoryTransfer.Outcome.COMMITTED, plan.outcome());
        assertEquals(16, villagerInventory.getItem(0).getCount());
        assertEquals(Items.IRON_NUGGET, villagerInventory.getItem(0).getItem());
        assertEquals(400L, balance.get(), "exact 16 silver (1600 bronze) should be debited from purse");
    }
}
