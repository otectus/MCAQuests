package dev.otectus.mcaquests.network;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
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
 * coverage across all Forge C2S narrative handlers.
 */
class QuestActionContractTest {

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    @Test
    @DisplayName("Protocol version is bumped cleanly to 25")
    void protocolVersionIs25() throws IOException {
        String source = Files.readString(Path.of("src/main/java/dev/otectus/mcaquests/network/QuestNetwork.java"));
        assertTrue(source.contains("PROTOCOL_VERSION = \"25\""));
    }

    @Test
    @DisplayName("QuestTurnInC2SPacket carries exact active instance UUID with zero trailing bytes")
    void questTurnInRoundTripsExactInstance() {
        UUID villager = UUID.randomUUID();
        ResourceLocation questId = new ResourceLocation("mcaquests", "farmer/wheat_request");
        UUID instance = UUID.randomUUID();

        FriendlyByteBuf b = buf();
        QuestTurnInC2SPacket.encode(new QuestTurnInC2SPacket(villager, questId, instance), b);
        QuestTurnInC2SPacket decoded = QuestTurnInC2SPacket.decode(b);

        assertEquals(0, b.readableBytes());
        assertEquals(villager, decoded.villagerUuid());
        assertEquals(questId, decoded.questId());
        assertEquals(instance, decoded.instance());
    }

    @Test
    @DisplayName("C2SAcceptOpportunityPacket carries opportunity UUID and optimistic revision")
    void acceptOpportunityRoundTripsRevision() {
        UUID oppId = UUID.randomUUID();
        FriendlyByteBuf b = buf();
        C2SAcceptOpportunityPacket.encode(new C2SAcceptOpportunityPacket(oppId, 11), b);
        C2SAcceptOpportunityPacket decoded = C2SAcceptOpportunityPacket.decode(b);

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
        // 64 supplementary emoji characters == 128 UTF-16 code units.
        String maxEmojiChoice = "\uD83C\uDF3E".repeat(QuestWireLimits.MAX_CHOICE_ID_CHARS / 2);
        assertEquals(QuestWireLimits.MAX_CHOICE_ID_CHARS, maxEmojiChoice.length());

        FriendlyByteBuf bMin = buf();
        C2SSelectQuestChoicePacket.encode(new C2SSelectQuestChoicePacket(minKey, "s", "c"), bMin);
        C2SSelectQuestChoicePacket decMin = C2SSelectQuestChoicePacket.decode(bMin);
        assertEquals(0, bMin.readableBytes());
        assertEquals(minKey, decMin.instanceKey());

        FriendlyByteBuf bMax = buf();
        C2SSelectQuestChoicePacket.encode(new C2SSelectQuestChoicePacket(maxKey, maxNode, maxEmojiChoice), bMax);
        C2SSelectQuestChoicePacket decMax = C2SSelectQuestChoicePacket.decode(bMax);
        assertEquals(0, bMax.readableBytes());
        assertEquals(maxKey, decMax.instanceKey());
        assertEquals(maxNode, decMax.expectedNodeId());
        assertEquals(maxEmojiChoice, decMax.choiceId());

        // Malicious peer sending 129-char expectedNodeId must fail decode cleanly with DecoderException.
        FriendlyByteBuf overNode = buf();
        overNode.writeUtf("inst-1", QuestWireLimits.MAX_INSTANCE_KEY_CHARS);
        overNode.writeUtf("x".repeat(QuestWireLimits.MAX_NODE_ID_CHARS + 1), 512);
        overNode.writeUtf("choice_a", QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertThrows(DecoderException.class, () -> C2SSelectQuestChoicePacket.decode(overNode));

        // Malicious peer sending 257-char instanceKey must fail decode cleanly.
        FriendlyByteBuf overKey = buf();
        overKey.writeUtf("k".repeat(QuestWireLimits.MAX_INSTANCE_KEY_CHARS + 1), 512);
        overKey.writeUtf("node_a", QuestWireLimits.MAX_NODE_ID_CHARS);
        overKey.writeUtf("choice_a", QuestWireLimits.MAX_CHOICE_ID_CHARS);
        assertThrows(DecoderException.class, () -> C2SSelectQuestChoicePacket.decode(overKey));
    }

    @Test
    @DisplayName("QuestWireLimits.clampForWire preserves valid UTF-16 surrogate pairs and S2C encoding never throws")
    void clampForWireNeverSplitsSurrogatePair() {
        // 127 ASCII chars + 1 supplementary emoji (2 UTF-16 code units -> length 129).
        String overWithSurrogate = "a".repeat(127) + "\uD83D\uDD25";
        String clamped = QuestWireLimits.clampForWire(overWithSurrogate, 128);
        assertEquals(127, clamped.length());
        assertFalse(Character.isHighSurrogate(clamped.charAt(clamped.length() - 1)));

        // Overlong S2C summary strings clamp cleanly instead of disconnecting clients.
        var opp = new S2CSyncWorldAffairsPacket.OpportunitySummary(
                UUID.randomUUID(), UUID.randomUUID(), new ResourceLocation("mcaquests", "test/q"),
                Component.literal("T"), Component.literal("C"),
                "shared_cooperative".repeat(4), "noticeboard".repeat(4), false, "in_progress".repeat(4),
                new ResourceLocation("minecraft", "overworld"), 1, Component.literal("Oak"),
                50, 12000L, false, 1, 3, 2, false, overWithSurrogate);
        FriendlyByteBuf b = buf();
        S2CSyncWorldAffairsPacket.encode(new S2CSyncWorldAffairsPacket(
                List.of(), List.of(opp), List.of(), List.of()), b);
        S2CSyncWorldAffairsPacket decoded = S2CSyncWorldAffairsPacket.decode(b);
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

        // MED-01 static regression guard: Forge narrative C2S handlers must enqueue via PacketRequests.
        Path netDir = Path.of("src/main/java/dev/otectus/mcaquests/network");
        for (String name : List.of(
                "C2SAcceptOpportunityPacket.java",
                "C2SRequestWorldAffairsPacket.java",
                "C2SSelectQuestChoicePacket.java",
                "QuestTurnInC2SPacket.java")) {
            String src = Files.readString(netDir.resolve(name));
            assertTrue(src.contains("PacketRequests.enqueue("),
                    name + " must route through PacketRequests.enqueue (MED-01)");
            assertFalse(src.contains("context.enqueueWork("),
                    name + " must not bypass PacketRequests with direct context.enqueueWork");
        }
    }
}
