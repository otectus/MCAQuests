package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Protocol 25 contract tests for T4.1 (`HIGH-11`, `MED-01`, `MED-02`, `MED-08`, `MED-10`):
 * exact wire framing, UTF-16 boundary rejection, surrogate-safe clamping, and shared request-budget
 * coverage across all NeoForge C2S narrative handlers.
 */
class QuestActionContractTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static RegistryFriendlyByteBuf buf() {
        return TestRegistries.buffer();
    }

    @Test
    @DisplayName("Protocol version is bumped cleanly to 26")
    void protocolVersionIs26() {
        assertEquals("26", QuestNetwork.protocolVersion());
    }

    @Test
    @DisplayName("QuestTurnInC2SPacket carries exact active instance UUID with zero trailing bytes")
    void questTurnInRoundTripsExactInstance() {
        UUID villager = UUID.randomUUID();
        ResourceLocation questId = ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer/wheat_request");
        UUID instance = UUID.randomUUID();

        RegistryFriendlyByteBuf b = buf();
        QuestTurnInC2SPacket.STREAM_CODEC.encode(b, new QuestTurnInC2SPacket(villager, questId, instance));
        QuestTurnInC2SPacket decoded = QuestTurnInC2SPacket.STREAM_CODEC.decode(b);

        assertEquals(0, b.readableBytes());
        assertEquals(villager, decoded.villagerUuid());
        assertEquals(questId, decoded.questId());
        assertEquals(instance, decoded.instance());
    }

    @Test
    @DisplayName("C2SAcceptOpportunityPacket carries opportunity UUID and optimistic revision")
    void acceptOpportunityRoundTripsRevision() {
        UUID oppId = UUID.randomUUID();
        RegistryFriendlyByteBuf b = buf();
        C2SAcceptOpportunityPacket.STREAM_CODEC.encode(b, new C2SAcceptOpportunityPacket(oppId, 11));
        C2SAcceptOpportunityPacket decoded = C2SAcceptOpportunityPacket.STREAM_CODEC.decode(b);

        assertEquals(0, b.readableBytes());
        assertEquals(oppId, decoded.opportunityId());
        assertEquals(11, decoded.expectedRevision());
    }

    @Test
    @DisplayName("C2SSelectQuestChoicePacket accepts min and max UTF-16 lengths and rejects 1-over-bound strings")
    void selectQuestChoiceWireBounds() {
        String minKey = "a";
        String maxKey = "k".repeat(QuestWireLimits.MAX_INSTANCE_KEY_CHARS);
        String maxNode = "n".repeat(QuestWireLimits.MAX_NODE_ID_CHARS);
        String maxEmojiChoice = "\uD83C\uDF3E".repeat(QuestWireLimits.MAX_CHOICE_ID_CHARS / 2);
        assertEquals(QuestWireLimits.MAX_CHOICE_ID_CHARS, maxEmojiChoice.length());

        RegistryFriendlyByteBuf bMin = buf();
        C2SSelectQuestChoicePacket.STREAM_CODEC.encode(bMin, new C2SSelectQuestChoicePacket(minKey, "s", "c"));
        C2SSelectQuestChoicePacket decMin = C2SSelectQuestChoicePacket.STREAM_CODEC.decode(bMin);
        assertEquals(0, bMin.readableBytes());
        assertEquals(minKey, decMin.instanceKey());

        RegistryFriendlyByteBuf bMax = buf();
        C2SSelectQuestChoicePacket.STREAM_CODEC.encode(bMax,
                new C2SSelectQuestChoicePacket(maxKey, maxNode, maxEmojiChoice));
        C2SSelectQuestChoicePacket decMax = C2SSelectQuestChoicePacket.STREAM_CODEC.decode(bMax);
        assertEquals(0, bMax.readableBytes());
        assertEquals(maxKey, decMax.instanceKey());
        assertEquals(maxNode, decMax.expectedNodeId());
        assertEquals(maxEmojiChoice, decMax.choiceId());

        RegistryFriendlyByteBuf overNode = buf();
        overNode.writeUtf("inst-1", QuestWireLimits.MAX_INSTANCE_KEY_CHARS);
        overNode.writeUtf("x".repeat(QuestWireLimits.MAX_NODE_ID_CHARS + 1), 512);
        overNode.writeUtf("choice_a", QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertThrows(DecoderException.class, () -> C2SSelectQuestChoicePacket.STREAM_CODEC.decode(overNode));

        RegistryFriendlyByteBuf overKey = buf();
        overKey.writeUtf("k".repeat(QuestWireLimits.MAX_INSTANCE_KEY_CHARS + 1), 512);
        overKey.writeUtf("node_a", QuestWireLimits.MAX_NODE_ID_CHARS);
        overKey.writeUtf("choice_a", QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertThrows(DecoderException.class, () -> C2SSelectQuestChoicePacket.STREAM_CODEC.decode(overKey));
    }

    @Test
    @DisplayName("QuestWireLimits.clampForWire preserves valid UTF-16 surrogate pairs and S2C encoding never throws")
    void clampForWireNeverSplitsSurrogatePair() {
        String overWithSurrogate = "a".repeat(127) + "\uD83D\uDD25";
        String clamped = QuestWireLimits.clampForWire(overWithSurrogate, 128);
        assertEquals(127, clamped.length());
        assertFalse(Character.isHighSurrogate(clamped.charAt(clamped.length() - 1)));

        var opp = new S2CSyncWorldAffairsPacket.OpportunitySummary(
                UUID.randomUUID(), UUID.randomUUID(), ResourceLocation.fromNamespaceAndPath("mcaquests", "test/q"),
                Component.literal("T"), Component.literal("C"),
                "shared_cooperative".repeat(4), "noticeboard".repeat(4), false, "in_progress".repeat(4),
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 1, Component.literal("Oak"),
                50, 12000L, false, 1, 3, 2, false, overWithSurrogate);
        RegistryFriendlyByteBuf b = buf();
        S2CSyncWorldAffairsPacket.STREAM_CODEC.encode(b, new S2CSyncWorldAffairsPacket(
                List.of(), List.of(opp), List.of(), List.of()));
        S2CSyncWorldAffairsPacket decoded = S2CSyncWorldAffairsPacket.STREAM_CODEC.decode(b);
        assertEquals(0, b.readableBytes());
        assertEquals(1, decoded.opportunities().size());
        assertEquals(127, decoded.opportunities().get(0).reasonKey().length());
        assertFalse(decoded.opportunities().get(0).canClaim());
        assertEquals(2, decoded.opportunities().get(0).revision());
    }

    @Test
    @DisplayName("PacketRequests.Budget enforces capacity 20 with 100ms refill and all narrative C2S packets use it")
    void requestBudgetEnforcesBurstAndCoversNarrativePackets() throws IOException {
        PacketRequests.Budget budget = new PacketRequests.Budget();
        long t0 = 10_000L;
        for (int i = 0; i < 20; i++) {
            assertTrue(budget.take(t0), "request #" + (i + 1) + " within burst capacity should succeed");
        }
        assertFalse(budget.take(t0), "21st immediate request should be throttled");
        assertFalse(budget.take(t0 + 99L), "99ms elapsed does not yet refill 1 token");
        assertTrue(budget.take(t0 + 100L), "100ms elapsed refills exactly 1 token");
        assertFalse(budget.take(t0 + 100L), "only 1 token refilled after 100ms");

        Path netDir = dev.otectus.mcaquests.support.TestPaths.of("src/main/java/dev/otectus/mcaquests/network");
        for (String name : List.of(
                "C2SAcceptOpportunityPacket.java",
                "C2SRequestWorldAffairsPacket.java",
                "C2SSelectQuestChoicePacket.java",
                "QuestTurnInC2SPacket.java")) {
            String src = Files.readString(netDir.resolve(name));
            assertTrue(src.contains("PacketRequests.allow("),
                    name + " must route through PacketRequests.allow (MED-01)");
        }
    }
}
