package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.api.McaQuestsApi;
import dev.otectus.mcaquests.api.QuestCompletionReceipt;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompletionReceiptOutboxTest {
    private static final ResourceLocation CONSUMER = new ResourceLocation("test", "guilds");
    private static final ResourceLocation AUDIT = new ResourceLocation("test", "audit");
    private static final UUID PLAYER = UUID.fromString("46b1509b-23ab-48d1-893b-e9f30fd72bc2");

    @BeforeAll
    static void bootstrap() {
        TestBootstrap.ensureBootstrapped();
    }

    @Test
    void institutionalCompletionRequiresItsExactActiveConsumerLease() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        ResourceLocation civic = new ResourceLocation("mcakingdoms", "regional_civic_network");
        assertEquals(civic, McaQuestsApi.INSTITUTIONAL_COMPLETION_CONSUMER);
        assertEquals(civic, McaQuestsApi.institutionalCompletionConsumer(),
                "with no Kingdoms installed the consumer is the current generation's");
        assertFalse(outbox.hasActiveConsumer(civic, 10L));
        outbox.read(AUDIT, 8, 10L);
        assertFalse(outbox.hasActiveConsumer(civic, 10L), "an unrelated subscriber is insufficient");
        outbox.read(civic, 8, 10L);
        assertTrue(outbox.hasActiveConsumer(civic, 10L));
        assertFalse(outbox.hasActiveConsumer(civic,
                10L + CompletionReceiptOutbox.SUBSCRIPTION_LEASE_TICKS + 1L));
    }

    @Test
    void receiptIsInvisibleUntilDurabilityFenceAndRoundTripsFrozenContext() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 9L);
        ActiveQuest quest = quest(10L);
        QuestCompletionReceipt captured = outbox.append(PLAYER, quest, 90L);

        assertEquals("pending_save", outbox.status());
        assertTrue(outbox.read(CONSUMER, 8, 90L).isEmpty(), "an in-memory completion is not delivery evidence");

        // A successful disk verification is the only in-process transition that publishes the receipt.
        outbox.markDurable(captured.receiptId());
        QuestCompletionReceipt visible = outbox.read(CONSUMER, 8, 90L).get(0);
        assertEquals(captured, visible);
        assertEquals(12, visible.acceptedVillageId().orElseThrow());
        assertEquals(new ResourceLocation("mcakingdoms", "madera"),
                visible.kingdomBinding().orElseThrow().kingdomId());
        assertEquals("guild_hall", visible.civicBuildingBinding().orElseThrow().family());

        // A receipt loaded from a player file has necessarily crossed that file's fence.
        CompletionReceiptOutbox restored = new CompletionReceiptOutbox();
        restored.load(outbox.save());
        assertEquals(List.of(captured), restored.read(CONSUMER, 8, 91L));
        assertEquals("ready", restored.status());
    }

    @Test
    void failedAcknowledgementRollsBackAndReplaysAfterRestart() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 9L);
        QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(receipt.receiptId());
        assertFalse(outbox.wasAcknowledged(CONSUMER, receipt.receiptId()));
        assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));

        // Models the API's response to a failed acknowledgement save/reread.
        outbox.rollbackAcknowledgement(CONSUMER, receipt.receiptId(), false);
        assertEquals(List.of(receipt), outbox.read(CONSUMER, 8, 90L));

        CompletionReceiptOutbox restored = new CompletionReceiptOutbox();
        restored.load(outbox.save());
        assertEquals(List.of(receipt), restored.read(CONSUMER, 8, 91L),
                "a failed ack must not strand the only durable evidence");
    }

    @Test
    void durableAcknowledgementSurvivesRestartAndOtherConsumerStillSeesReceipt() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 9L);
        outbox.read(AUDIT, 8, 9L);
        QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(receipt.receiptId());
        assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));

        CompletionReceiptOutbox restored = new CompletionReceiptOutbox();
        restored.load(outbox.save());
        assertTrue(restored.read(CONSUMER, 8, 91L).isEmpty());
        assertEquals(List.of(receipt), restored.read(AUDIT, 8, 91L));
    }

    @Test
    void expiredOrUnacknowledgedConsumerNeverLosesItsFrozenEvidence() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 9L);
        QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(receipt.receiptId());
        long longAfterRetention = 90L + CompletionReceiptOutbox.ACKNOWLEDGED_RETENTION_TICKS + 1L;

        assertTrue(outbox.canAppend(longAfterRetention));
        assertEquals(1, outbox.size(), "lease expiry cannot discard unacknowledged evidence");
        outbox.read(CONSUMER, 8, longAfterRetention);
        assertTrue(outbox.canAppend(longAfterRetention));
        assertEquals(1, outbox.size(), "a registered but absent consumer still owns its unacked evidence");

        assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));
        assertTrue(outbox.canAppend(longAfterRetention));
        assertEquals(0, outbox.size(), "fully acknowledged old evidence may be reclaimed");
    }

    @Test
    void futureAndCorruptSchemasArePreservedAndFailClosed() {
        CompoundTag future = new CompoundTag();
        future.putInt("schema", CompletionReceiptOutbox.SCHEMA + 1);
        future.putString("future_payload", "keep me");
        CompletionReceiptOutbox futureOutbox = new CompletionReceiptOutbox();
        futureOutbox.load(future);
        assertEquals("future_schema:" + (CompletionReceiptOutbox.SCHEMA + 1), futureOutbox.status());
        assertTrue(futureOutbox.shouldCapture(100L),
                "unknown future state must route completion through the failing preflight");
        assertFalse(futureOutbox.canAppend(100L));
        assertEquals(future, futureOutbox.save());

        CompoundTag corrupt = new CompoundTag();
        corrupt.putInt("schema", CompletionReceiptOutbox.SCHEMA);
        corrupt.putLong("revision", 1L); // revision without the required epoch
        CompletionReceiptOutbox corruptOutbox = new CompletionReceiptOutbox();
        corruptOutbox.load(corrupt);
        assertEquals("corrupt", corruptOutbox.status());
        assertFalse(corruptOutbox.shouldCapture(100L), "corrupt empty state owes no consumer evidence");
        assertFalse(corruptOutbox.canAppend(100L));
        assertEquals(corrupt, corruptOutbox.save());

        CompoundTag corruptWithConsumer = corrupt.copy();
        corruptWithConsumer.putString("consumers", "malformed but possibly subscribed");
        CompletionReceiptOutbox guarded = new CompletionReceiptOutbox();
        guarded.load(corruptWithConsumer);
        assertTrue(guarded.shouldCapture(100L),
                "unreadable consumer state must fail closed instead of allowing unreceipted completion");
        assertFalse(guarded.canAppend(100L));
    }

    @Test
    void unacknowledgedCapacityAppliesBackpressureWithoutEviction() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 99L);
        for (int i = 0; i < CompletionReceiptOutbox.MAX_RECEIPTS; i++) {
            outbox.read(CONSUMER, 8, i + 99L);
            QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(i + 1L), i + 100L);
            outbox.markDurable(receipt.receiptId());
        }

        assertEquals("full", outbox.status());
        long afterLease = CompletionReceiptOutbox.ACKNOWLEDGED_RETENTION_TICKS * 2L;
        assertFalse(outbox.shouldCapture(afterLease), "stopped consumer no longer opts future quests in");
        assertFalse(outbox.canAppend(afterLease));
        assertEquals(CompletionReceiptOutbox.MAX_RECEIPTS, outbox.size(),
                "an active intended consumer applies backpressure instead of losing evidence");
    }

    @Test
    void moreThanCapacityFullyAcknowledgedCompletionsKeepFlowingAndAckReplaySurvivesRestart() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        QuestCompletionReceipt first = null;
        for (int i = 0; i < CompletionReceiptOutbox.MAX_RECEIPTS + 32; i++) {
            long now = i + 100L;
            outbox.read(CONSUMER, 8, now);
            QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(i + 1L), now);
            if (first == null) first = receipt;
            outbox.markDurable(receipt.receiptId());
            assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));
        }

        assertEquals(CompletionReceiptOutbox.MAX_RECEIPTS, outbox.size());
        assertTrue(outbox.acknowledge(CONSUMER, first.providerEpoch(), first.receiptId()),
                "a pressure-retired receipt keeps an idempotent ack tombstone");
        assertFalse(outbox.acknowledge(AUDIT, first.providerEpoch(), first.receiptId()),
                "a consumer outside the frozen cohort cannot use the tombstone");
        assertFalse(outbox.acknowledge(CONSUMER, UUID.randomUUID(), first.receiptId()));

        CompletionReceiptOutbox restored = new CompletionReceiptOutbox();
        restored.load(outbox.save());
        assertTrue(restored.acknowledge(CONSUMER, first.providerEpoch(), first.receiptId()),
                "ack -> retire -> restart remains safely replayable");
        assertFalse(restored.acknowledge(AUDIT, first.providerEpoch(), first.receiptId()));
    }

    @Test
    void fullMixedQueueRetiresAcknowledgedEntryButNeverUnacknowledgedEvidence() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 99L);
        QuestCompletionReceipt unacknowledged = null;
        QuestCompletionReceipt acknowledged = null;
        for (int i = 0; i < CompletionReceiptOutbox.MAX_RECEIPTS; i++) {
            long now = i + 100L;
            outbox.read(CONSUMER, 8, now);
            QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(i + 1L), now);
            outbox.markDurable(receipt.receiptId());
            if (i == 0) unacknowledged = receipt;
            else {
                assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));
                if (acknowledged == null) acknowledged = receipt;
            }
        }

        assertTrue(outbox.canAppend(356L), "a fully acknowledged row makes pressure room");
        assertEquals(CompletionReceiptOutbox.MAX_RECEIPTS - 1, outbox.size());
        assertEquals(List.of(unacknowledged), outbox.read(CONSUMER, 1, 356L),
                "the oldest unacknowledged evidence remains readable");
        assertTrue(outbox.acknowledge(CONSUMER, acknowledged.providerEpoch(), acknowledged.receiptId()),
                "the retired acknowledged row remains an idempotent replay");
    }

    @Test
    void standaloneCompletionsNeverFillOutboxOrBlockNormalQuestProgress() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        for (int i = 0; i < CompletionReceiptOutbox.MAX_RECEIPTS * 2; i++) {
            long now = i + 100L;
            assertFalse(outbox.shouldCapture(now));
            assertTrue(outbox.canAppend(now), "unsubscribed receipt state cannot block completion " + i);
            // QuestManager skips append and continues its existing reward/history pipeline in this case.
        }
        assertEquals(0, outbox.size());
        assertEquals("ready", outbox.status());
    }

    @Test
    void laterConsumerCannotClaimOrBecomeRequiredForEarlierReceipt() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(CONSUMER, 8, 9L);
        QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(receipt.receiptId());

        assertTrue(outbox.read(AUDIT, 8, 91L).isEmpty(), "new add-on gets no pre-subscription credit");
        assertFalse(outbox.acknowledge(AUDIT, receipt.providerEpoch(), receipt.receiptId()));
        assertTrue(outbox.acknowledge(CONSUMER, receipt.providerEpoch(), receipt.receiptId()));
        long expired = 90L + CompletionReceiptOutbox.ACKNOWLEDGED_RETENTION_TICKS + 1L;
        assertTrue(outbox.canAppend(expired));
        assertEquals(0, outbox.size(), "later consumers are not retroactive acknowledgement obligations");
    }

    @Test
    void playerCapabilityRoundTripRestoresReceiptForReplay() {
        PlayerQuestData data = new PlayerQuestData();
        data.readCompletionReceipts(CONSUMER, 8, 9L);
        QuestCompletionReceipt receipt = data.captureCompletionReceipt(PLAYER, quest(10L), 90L);
        data.markCompletionReceiptDurable(receipt.receiptId());

        PlayerQuestData restored = new PlayerQuestData();
        restored.load(data.save());
        assertEquals(List.of(receipt), restored.readCompletionReceipts(CONSUMER, 8, 91L));
    }

    private static final ResourceLocation LEGACY_CIVIC = new ResourceLocation("ultima_kingdoms", "regional_civic_network");
    private static final ResourceLocation CIVIC = new ResourceLocation("mcakingdoms", "regional_civic_network");

    /** An outbox written before schema 4, as Quests 1.7.1 and earlier did. */
    private static CompoundTag asSchema3(CompletionReceiptOutbox outbox) {
        CompoundTag tag = outbox.save();
        tag.putInt("schema", 3);
        return tag;
    }

    private static CompletionReceiptOutbox loadWithLegacyJar(CompoundTag tag, boolean legacyJarInstalled) {
        BooleanSupplier previous = CompletionReceiptOutbox.legacyKingdomsInstalled;
        CompletionReceiptOutbox.legacyKingdomsInstalled = () -> legacyJarInstalled;
        try {
            CompletionReceiptOutbox restored = new CompletionReceiptOutbox();
            restored.load(tag);
            return restored;
        } finally {
            CompletionReceiptOutbox.legacyKingdomsInstalled = previous;
        }
    }

    @Test
    void preRenameKingdomsConsumerMovesToTheNewNamespaceWithItsLeaseAndEvidence() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(LEGACY_CIVIC, 8, 9L);
        outbox.read(AUDIT, 8, 9L);
        QuestCompletionReceipt unread = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(unread.receiptId());

        CompletionReceiptOutbox restored = loadWithLegacyJar(asSchema3(outbox), false);
        assertEquals("ready", restored.status());
        assertTrue(restored.hasActiveConsumer(CIVIC, 91L), "the lease moves with the consumer");
        assertFalse(restored.hasActiveConsumer(LEGACY_CIVIC, 91L));
        assertEquals(List.of(unread), restored.read(CIVIC, 8, 91L), "unread evidence is owed to the renamed consumer");
        assertEquals(List.of(unread), restored.read(AUDIT, 8, 91L), "other consumers are untouched");
        assertTrue(restored.acknowledge(CIVIC, unread.providerEpoch(), unread.receiptId()));
        CompoundTag saved = restored.save();
        assertEquals(CompletionReceiptOutbox.SCHEMA, saved.getInt("schema"));
        assertFalse(saved.toString().contains("ultima_kingdoms"), saved.toString());
    }

    @Test
    void cohortSplitByTheRenameMergesAndAFullOutboxDrains() {
        // The interval between Kingdoms' rename and this fix: Quests renewed the old id (a lease nobody
        // polled) while Kingdoms read and acknowledged the new one, so every receipt waited on a phantom.
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        QuestCompletionReceipt pending = null;
        for (int i = 0; i < CompletionReceiptOutbox.MAX_RECEIPTS; i++) {
            long now = i + 100L;
            outbox.read(LEGACY_CIVIC, 8, now);
            outbox.read(CIVIC, 8, now);
            QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(i + 1L), now);
            outbox.markDurable(receipt.receiptId());
            if (i == 0) pending = receipt;
            else assertTrue(outbox.acknowledge(CIVIC, receipt.providerEpoch(), receipt.receiptId()));
        }
        long now = CompletionReceiptOutbox.MAX_RECEIPTS + 100L;
        assertEquals("full", outbox.status());
        assertFalse(outbox.canAppend(now), "the phantom consumer pins every receipt: the I-2 failure");

        CompletionReceiptOutbox restored = loadWithLegacyJar(asSchema3(outbox), false);
        assertTrue(restored.canAppend(now), "merged cohorts are fully acknowledged and retire under pressure");
        assertEquals(List.of(pending), restored.read(CIVIC, 8, now),
                "the one receipt the real consumer never acknowledged is still owed to it");
        assertTrue(restored.acknowledge(CIVIC, pending.providerEpoch(), pending.receiptId()));
        assertFalse(restored.save().toString().contains("ultima_kingdoms"));
    }

    @Test
    void legacyConsumerIdsStayWhileThePreRenameJarIsInstalled() {
        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        outbox.read(LEGACY_CIVIC, 8, 9L);
        QuestCompletionReceipt receipt = outbox.append(PLAYER, quest(10L), 90L);
        outbox.markDurable(receipt.receiptId());

        CompletionReceiptOutbox restored = loadWithLegacyJar(asSchema3(outbox), true);
        assertTrue(restored.hasActiveConsumer(LEGACY_CIVIC, 91L), "the old jar still polls under its own id");
        assertEquals(List.of(receipt), restored.read(LEGACY_CIVIC, 8, 91L));
        assertFalse(restored.hasActiveConsumer(CIVIC, 91L));
    }

    @Test
    void consumerRenameTouchesOnlyTheLegacyKingdomsNamespace() {
        assertEquals("mcakingdoms:regional_civic_network",
                CompletionReceiptOutbox.renamedConsumer("ultima_kingdoms:regional_civic_network"));
        assertEquals("mcakingdoms:factions", CompletionReceiptOutbox.renamedConsumer("ultima_kingdoms:factions"));
        assertEquals("test:guilds", CompletionReceiptOutbox.renamedConsumer("test:guilds"));
        assertEquals("ultima_kingdomsx:a", CompletionReceiptOutbox.renamedConsumer("ultima_kingdomsx:a"));
    }

    private static ActiveQuest quest(long acceptedAt) {
        ActiveQuest quest = new ActiveQuest(new ResourceLocation("mcaquests", "guild_commission"),
                UUID.fromString("c7d1c8f0-1241-4cd8-b859-f6b6ba7862df"), Component.literal("Giver"),
                new ResourceLocation("minecraft", "librarian"),
                new ResourceLocation("minecraft", "overworld"), acceptedAt,
                OptionalLong.of(acceptedAt), OptionalInt.of(12), List.of(), null, null);
        quest.bindKingdom(new KingdomBindingSnapshot(
                UUID.fromString("41cfe97d-baf2-452e-91fe-ad8654e512fe"),
                new ResourceLocation("mcakingdoms", "madera"), 7L,
                new ResourceLocation("minecraft", "overworld"),
                Optional.of(new ResourceLocation("minecraft", "overworld")), OptionalInt.of(12)));
        quest.bindCivicBuilding(new CivicBuildingBinding(
                UUID.fromString("3d1c4a87-0d42-459d-819d-68a3c5b963db"),
                UUID.fromString("41cfe97d-baf2-452e-91fe-ad8654e512fe"),
                new ResourceLocation("minecraft", "overworld"), 12, 4, "guild_hall", "masonry"));
        return quest;
    }

    @Test
    void externalContractCapturesReceiptWithoutPriorConsumerLeaseAndAdoptsCleanly() throws Exception {
        var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/data/mcaquests/mcaquests/quests/external/contract.json")));
        var def = dev.otectus.mcaquests.quest.QuestDefinition.CODEC
                .parse(com.mojang.serialization.JsonOps.INSTANCE, json)
                .getOrThrow(false, msg -> { throw new AssertionError(msg); });

        CompletionReceiptOutbox outbox = new CompletionReceiptOutbox();
        ActiveQuest external = new ActiveQuest(new ResourceLocation("mcaquests", "external/contract"),
                UUID.randomUUID(), Component.literal("Broker"),
                new ResourceLocation("minecraft", "nitwit"),
                new ResourceLocation("minecraft", "overworld"), 10L,
                OptionalLong.of(10L), OptionalInt.of(1), List.of(), null, null);
        assertTrue(external.bindExternal("ultima_kingdoms:realm_contracts", "job-42", def).isPresent());
        assertTrue(outbox.canAppendFor(external, 50L),
                "external contracts must be capturable even before the owning mod polls read()");

        QuestCompletionReceipt captured = outbox.append(PLAYER, external, 50L);
        assertEquals("external:ultima_kingdoms:realm_contracts|job-42", captured.institutionalBinding());
        outbox.markDurable(captured.receiptId());

        int adopted = outbox.adoptConsumer("ultima_kingdoms:realm_contracts", "mcakingdoms:realm_contracts", 60L);
        assertEquals(1, adopted);
        var newId = new ResourceLocation("mcakingdoms", "realm_contracts");
        var oldId = new ResourceLocation("ultima_kingdoms", "realm_contracts");
        assertEquals(List.of(captured), outbox.read(newId, 8, 60L));
        assertTrue(outbox.read(oldId, 8, 60L).isEmpty(), "retired legacy consumer must no longer receive receipt");
        assertTrue(outbox.acknowledge(newId, captured.providerEpoch(), captured.receiptId()));
        assertTrue(outbox.read(newId, 8, 61L).isEmpty());
    }
}
