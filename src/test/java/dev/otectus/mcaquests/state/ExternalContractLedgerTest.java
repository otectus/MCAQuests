package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.quest.external.ExternalContracts;
import dev.otectus.mcaquests.support.TestBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** External contract delivery receipts and outcomes (ExternalContractApi contract 1). */
class ExternalContractLedgerTest {
    static {
        TestBootstrap.ensureBootstrapped();
    }

    static final ResourceLocation BREAD = new ResourceLocation("minecraft", "bread");

    @Test
    void receiptsAreDeliveredOnlyOnceDurableAndAcknowledgedOnce() {
        ExternalContractLedger ledger = new ExternalContractLedger();
        var d = ledger.append("mcakingdoms:realm_contracts", "job-1", UUID.randomUUID(), 0, BREAD, 5, 100);
        assertTrue(ledger.read("mcakingdoms:realm_contracts", 10).isEmpty(), "not durable yet");
        assertEquals(1, ledger.pendingDurability().size());
        ledger.markDurable(d.receiptId());
        assertEquals(1, ledger.read("mcakingdoms:realm_contracts", 10).size());
        assertTrue(ledger.read("other:consumer", 10).isEmpty());
        assertTrue(ledger.acknowledge("mcakingdoms:realm_contracts", d.receiptId()));
        assertTrue(ledger.acknowledge("mcakingdoms:realm_contracts", d.receiptId()), "a retried acknowledgement succeeds");
        assertTrue(ledger.read("mcakingdoms:realm_contracts", 10).isEmpty());
    }

    @Test
    void savedReceiptsAreDurableWhenReadBackAndOutcomesPersist() {
        ExternalContractLedger ledger = new ExternalContractLedger();
        var d = ledger.append("k:c", "job-2", UUID.randomUUID(), 1, BREAD, 3, 7);
        ledger.outcome("k:c", "job-1", "completed");
        CompoundTag saved = ledger.save();
        ExternalContractLedger disk = new ExternalContractLedger();
        disk.load(saved);
        assertTrue(disk.contains(d.receiptId()));
        assertEquals(1, disk.read("k:c", 10).size(), "a receipt read back from disk is durable");
        assertEquals("completed", disk.outcome("k:c", "job-1").orElseThrow());
        assertTrue(disk.outcome("k:c", "job-2").isEmpty());
    }

    @Test
    void appendIsBounded() {
        ExternalContractLedger ledger = new ExternalContractLedger();
        for (int i = 0; i < ExternalContractLedger.MAX_DELIVERIES; i++) ledger.append("k:c", "b", UUID.randomUUID(), 0, BREAD, 1, i);
        assertFalse(ledger.canAppend());
    }

    @Test
    void adoptConsumerMigratesReceiptsAndOutcomesAndCopyFromPreservesDurability() {
        PlayerQuestData source = new PlayerQuestData();
        var receipt = source.externalContracts().append(
                "ultima_kingdoms:realm_contracts", "job-9", UUID.randomUUID(), 0, BREAD, 4, 200L);
        source.externalContracts().outcome("ultima_kingdoms:realm_contracts", "job-failed", "failed");

        PlayerQuestData clone = new PlayerQuestData();
        clone.copyFrom(source);
        assertEquals(1, clone.externalContracts().pendingDurability().size(),
                "copyFrom must preserve pending durability state rather than marking un-flushed receipts durable");
        assertTrue(clone.externalContracts().read("ultima_kingdoms:realm_contracts", 10).isEmpty());

        clone.externalContracts().markDurable(receipt.receiptId());
        assertEquals(1, clone.externalContracts().read("ultima_kingdoms:realm_contracts", 10).size());

        clone.adoptCompletionConsumer(
                new ResourceLocation("ultima_kingdoms", "realm_contracts"),
                new ResourceLocation("mcakingdoms", "realm_contracts"), 300L);
        var migrated = clone.externalContracts().read("mcakingdoms:realm_contracts", 10);
        assertEquals(1, migrated.size());
        assertEquals(receipt.receiptId(), migrated.get(0).receiptId());
        assertTrue(clone.externalContracts().read("ultima_kingdoms:realm_contracts", 10).isEmpty());
        assertEquals("failed", clone.externalContracts().outcome("mcakingdoms:realm_contracts", "job-failed").orElseThrow());
        assertEquals(ExternalContracts.Status.FAILED.name(),
                ExternalContracts.Status.valueOf("FAILED").name());
    }
}
