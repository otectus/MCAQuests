package dev.otectus.mcaquests.narrative.graph;

import dev.otectus.mcaquests.state.PlayerQuestData;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies durable split world/personal delayed consequences across offline delivery, restarts,
 * queue saturation, same-tick retry, and duplicate login (HIGH-10 / T1.6 / Q14).
 */
class OfflineConsequenceTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static DelayedConsequenceSavedData.Entry entry(UUID id, UUID player, long dueTick,
                                                           String knowledge, String msg) {
        return new DelayedConsequenceSavedData.Entry(
                id, player, ResourceLocation.fromNamespaceAndPath("test", "branch"),
                UUID.randomUUID(), OptionalInt.of(1), ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                dueTick, new NarrativeConsequenceSpec(100L, "resolved", 10, -5, "civic", 5, "", knowledge, msg));
    }

    @Test
    @DisplayName("offline player receives personal knowledge once after world phase + server restart + duplicate login")
    void offlineDeliveryAcrossRestartAndDuplicateLogin() {
        UUID player = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        DelayedConsequenceSavedData store = new DelayedConsequenceSavedData();
        assertTrue(store.trySchedule(entry(id, player, 500L, "secret_truce", "msg.truce")));

        List<DelayedConsequenceSavedData.Entry> due = store.selectDueForWorld(500L, 16);
        assertEquals(1, due.size());
        assertTrue(store.markWorldApplying(id));
        assertFalse(store.markWorldApplying(id), "same-tick retry must not re-enter APPLYING");
        store.markWorldDone(id);

        assertTrue(store.selectDueForWorld(600L, 16).isEmpty());
        assertEquals(1, store.pendingPersonalFor(player).size());

        DelayedConsequenceSavedData reloaded = DelayedConsequenceSavedData.load(
                store.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertTrue(reloaded.selectDueForWorld(700L, 16).isEmpty(), "world phase must not replay after restart");
        List<DelayedConsequenceSavedData.Entry> waiting = reloaded.pendingPersonalFor(player);
        assertEquals(1, waiting.size());
        assertEquals(DelayedConsequenceSavedData.WorldState.DONE, waiting.get(0).worldState());

        PlayerQuestData playerData = new PlayerQuestData();
        AtomicInteger notifications = new AtomicInteger();
        assertTrue(QuestGraphEngine.deliverPersonalToData(playerData, reloaded, waiting.get(0),
                notifications::incrementAndGet));
        assertTrue(playerData.hasKnowledgeFlag("secret_truce"));
        assertTrue(playerData.hasConsequenceReceipt(id));
        assertEquals(1, notifications.get());
        assertEquals(0, reloaded.size());
        assertTrue(reloaded.pendingPersonalFor(player).isEmpty());

        DelayedConsequenceSavedData olderWorld = DelayedConsequenceSavedData.load(
                store.save(new CompoundTag(), RegistryAccess.EMPTY));
        PlayerQuestData reloadedPlayer = new PlayerQuestData();
        reloadedPlayer.load(playerData.save());
        assertFalse(QuestGraphEngine.deliverPersonalToData(reloadedPlayer, olderWorld,
                olderWorld.pendingPersonalFor(player).get(0), notifications::incrementAndGet));
        assertEquals(1, notifications.get(), "duplicate login against older world store must not replay notification");
        assertEquals(0, olderWorld.size(), "world store still cleans up acknowledged personal row");
    }

    @Test
    @DisplayName("interrupted APPLYING world entry reloads into REVIEW and never auto-replays")
    void interruptedApplyingBecomesReview() {
        UUID player = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        DelayedConsequenceSavedData store = new DelayedConsequenceSavedData();
        store.trySchedule(entry(id, player, 100L, "flag_a", ""));
        assertTrue(store.markWorldApplying(id));

        DelayedConsequenceSavedData afterCrash = DelayedConsequenceSavedData.load(
                store.save(new CompoundTag(), RegistryAccess.EMPTY));
        assertEquals(DelayedConsequenceSavedData.WorldState.REVIEW, afterCrash.get(id).orElseThrow().worldState());
        assertTrue(afterCrash.selectDueForWorld(9999L, 16).isEmpty(),
                "REVIEW entries must never re-run world effects automatically");
    }

    @Test
    @DisplayName("queue saturation at 1024 refuses new entries without evicting the earliest and bounds batches at 16")
    void queueSaturationAndBatchBound() {
        UUID player = UUID.randomUUID();
        DelayedConsequenceSavedData store = new DelayedConsequenceSavedData();
        UUID earliestId = UUID.randomUUID();
        assertTrue(store.trySchedule(entry(earliestId, player, 10L, "flag_0", "")));
        for (int i = 1; i < DelayedConsequenceSavedData.MAX_PENDING; i++) {
            assertTrue(store.trySchedule(entry(UUID.randomUUID(), player, 10L + i, "flag_" + i, "")));
        }
        assertFalse(store.canSchedule(1));
        assertFalse(store.trySchedule(entry(UUID.randomUUID(), player, 9999L, "overflow", "")),
                "saturated queue must refuse rather than evict entry 0");
        assertTrue(store.get(earliestId).isPresent(), "earliest entry must never be evicted");
        assertEquals(DelayedConsequenceSavedData.MAX_BATCH, store.selectDueForWorld(100_000L, 100).size(),
                "due selection must cap at 16 records per delegate call");
    }

    @Test
    @DisplayName("consequence_receipts pins live entry IDs during pruning and omits key when empty")
    void receiptPinningAndEmptyOmission() {
        PlayerQuestData data = new PlayerQuestData();
        assertFalse(data.save().contains("consequence_receipts"));

        UUID pinnedLive = UUID.randomUUID();
        data.recordConsequenceReceipt(pinnedLive);
        for (int i = 0; i < PlayerQuestData.SOFT_MAX_CONSEQUENCE_RECEIPTS + 10; i++) {
            data.recordConsequenceReceipt(UUID.randomUUID());
        }
        data.pruneConsequenceReceipts(Set.of(pinnedLive));
        assertTrue(data.hasConsequenceReceipt(pinnedLive), "live world entry receipt must stay pinned");
        assertEquals(PlayerQuestData.SOFT_MAX_CONSEQUENCE_RECEIPTS, data.consequenceReceipts().size());
    }
}
