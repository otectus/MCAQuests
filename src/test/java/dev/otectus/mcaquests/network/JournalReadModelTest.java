package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.ClientQuestData;
import dev.otectus.mcaquests.client.ClientRevision;
import dev.otectus.mcaquests.quest.QuestLogEntry;
import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a journal outside this mod reads (1.8.2): the log entry's new fields survive the wire, the archive keeps
 * its quest id, and the change token is stable until something changes and then replaced once.
 */
class JournalReadModelTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    @AfterEach
    void tearDown() {
        ClientQuestData.clear();
    }

    private static QuestLogEntry entry(String key, ItemStack icon) {
        return new QuestLogEntry(ResourceLocation.fromNamespaceAndPath("mcaquests", "test"), UUID.fromString("00000000-0000-0000-0000-000000000001"),
                Component.literal("Title"), Component.literal("Giver"), Component.empty(),
                List.of(new CardObjective(Component.literal("Do it"), 1, 3, CardObjective.State.PENDING, icon)),
                false, true, false, OptionalLong.of(1200L), List.of(), List.of(), false, key,
                Component.literal("Please help"), List.of(Component.literal("3x Emerald")),
                Optional.of(Component.literal("paused")));
    }

    @Test
    @DisplayName("a log entry's key, description, rewards and pause reason round-trip")
    void logEntryRoundTrip() {
        QuestLogEntry original = entry("mcaquests:test@x#5", ItemStack.EMPTY);
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        QuestLogEntry.encode(buf, original);
        QuestLogEntry decoded = QuestLogEntry.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals("mcaquests:test@x#5", decoded.instanceKey());
        assertEquals("Please help", decoded.description().getString());
        assertEquals(List.of("3x Emerald"), decoded.rewards().stream().map(Component::getString).toList());
        assertEquals("paused", decoded.suspensionReason().orElseThrow().getString());
    }

    @Test
    @DisplayName("the older constructor still yields a usable key and empty journal fields")
    void olderShape() {
        QuestLogEntry legacy = new QuestLogEntry(ResourceLocation.fromNamespaceAndPath("mcaquests", "test"), UUID.randomUUID(),
                Component.literal("T"), Component.literal("G"), Component.empty(), List.of(), false, false, false,
                OptionalLong.empty(), List.of());
        assertTrue(legacy.instanceKey().startsWith("mcaquests:test@"));
        assertTrue(legacy.rewards().isEmpty());
        assertTrue(legacy.suspensionReason().isEmpty());
    }

    @Test
    @DisplayName("an archive line keeps the quest id it aggregates")
    void archiveIdentity() {
        JournalArchiveEntry line = new JournalArchiveEntry(Component.literal("Bread"), 3, ResourceLocation.fromNamespaceAndPath("mcaquests", "bread"));
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        JournalArchiveEntry.encode(buf, line);
        assertEquals(ResourceLocation.fromNamespaceAndPath("mcaquests", "bread"), JournalArchiveEntry.decode(buf).questId());
    }

    @Test
    @DisplayName("the change token is the same object until the log changes, then one new object")
    void revisionToken() {
        ClientQuestData.update(List.of(entry("k", new ItemStack(Items.BREAD))));
        Object first = ClientRevision.token();
        List<QuestLogEntry> firstList = ClientQuestData.active();
        // The server resends the same log every second, with freshly decoded item stacks.
        ClientQuestData.update(List.of(entry("k", new ItemStack(Items.BREAD))));
        assertSame(first, ClientRevision.token(), "an unchanged resend is not a change");
        assertSame(firstList, ClientQuestData.active(), "and keeps the list a journal compares by identity");
        ClientQuestData.update(List.of(entry("k2", new ItemStack(Items.BREAD))));
        Object second = ClientRevision.token();
        assertNotSame(first, second);
        assertSame(second, ClientRevision.token(), "stable again until the next change");
    }

    @Test
    @DisplayName("protocol 24 JournalSyncS2CPacket and buildOutcomes round-trip non-completion history")
    void outcomeHistoryRoundTrip() {
        java.util.Map<String, Integer> raw = new java.util.LinkedHashMap<>();
        raw.put("mcaquests:bakery_run|FAILED", 2);
        raw.put("mcaquests:patrol|ABANDONED", 1);
        raw.put("mcaquests:ignored|DECLINED", 3);
        raw.put("mcaquests:bad|COMPLETED", 9);

        List<JournalOutcomeEntry> outcomes = dev.otectus.mcaquests.quest.JournalService.buildOutcomes(
                raw, id -> Component.literal(id.getPath()), 10);
        assertEquals(3, outcomes.size());

        JournalSyncS2CPacket packet = new JournalSyncS2CPacket(
                List.of(Component.literal("Hero")),
                List.of(),
                List.of(new JournalArchiveEntry(Component.literal("Bread"), 1,
                        ResourceLocation.fromNamespaceAndPath("mcaquests", "bread"))),
                true,
                outcomes);
        RegistryFriendlyByteBuf buf = TestRegistries.buffer();
        JournalSyncS2CPacket.STREAM_CODEC.encode(buf, packet);
        JournalSyncS2CPacket decoded = JournalSyncS2CPacket.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes());
        assertEquals(3, decoded.outcomes().size());
        assertEquals(dev.otectus.mcaquests.state.QuestHistory.Outcome.DECLINED, decoded.outcomes().get(0).outcome());
        assertEquals(3, decoded.outcomes().get(0).count());
    }
}
