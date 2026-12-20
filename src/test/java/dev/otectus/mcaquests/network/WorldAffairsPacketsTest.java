package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.support.TestBootstrap;
import dev.otectus.mcaquests.support.TestRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldAffairsPacketsTest {

    static {
        TestBootstrap.ensureBootstrapped();
    }

    private static RegistryFriendlyByteBuf buf() {
        return TestRegistries.buffer();
    }

    @Test
    @DisplayName("S2CSyncWorldAffairsPacket round-trips all lists and fields cleanly")
    void syncWorldAffairsRoundTrip() {
        UUID cid = UUID.randomUUID();
        UUID oid = UUID.randomUUID();
        UUID rid = UUID.randomUUID();

        var circ = new S2CSyncWorldAffairsPacket.CircumstanceSummary(
                cid, ResourceLocation.fromNamespaceAndPath("mcaquests", "food_shortage"), "agriculture", "active",
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                65, 70, 2, Component.literal("Food Shortage"), Component.literal("Granary is low."));
        var opp = new S2CSyncWorldAffairsPacket.OpportunitySummary(
                oid, cid, ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer/wheat_request"),
                Component.literal("Wheat Request"), Component.literal("Driven by: Food Shortage"),
                "shared_cooperative", "noticeboard", false, "in_progress",
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                70, 96000L, false, 1, 4, 3, true, "");
        var deniedOpp = new S2CSyncWorldAffairsPacket.OpportunitySummary(
                UUID.randomUUID(), cid, ResourceLocation.fromNamespaceAndPath("mcaquests", "farmer/wheat_request"),
                Component.literal("Closed Request"), Component.literal("Driven by: Food Shortage"),
                "personal", "noticeboard", false, "claimed",
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                50, 96000L, false, 1, 1, 4, false, "mcaquests.ui.recovery.intake_closed");
        var choices = new S2CSyncWorldAffairsPacket.PendingQuestChoices(
                "inst-1", ResourceLocation.fromNamespaceAndPath("shortage_arc", "emergency_grain_shipment"), "assess_blight",
                List.of(
                        new S2CSyncWorldAffairsPacket.ChoiceEntry("supply_grain",
                                Component.literal("Supply"), Component.literal("Haul wheat"), true, Component.empty()),
                        new S2CSyncWorldAffairsPacket.ChoiceEntry("negotiate",
                                Component.literal("Negotiate"), Component.empty(), false, Component.literal("Needs charisma 2"))));
        var record = new S2CSyncWorldAffairsPacket.ChronicleSummary(
                rid, 48000L, ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                "notable", "confirmed_fact", "agriculture", Component.literal("Saved the harvest"), "mcaquests");

        S2CSyncWorldAffairsPacket msg = new S2CSyncWorldAffairsPacket(
                List.of(circ), List.of(opp, deniedOpp), List.of(choices), List.of(record));

        RegistryFriendlyByteBuf b = buf();
        S2CSyncWorldAffairsPacket.STREAM_CODEC.encode(b, msg);
        S2CSyncWorldAffairsPacket decoded = S2CSyncWorldAffairsPacket.STREAM_CODEC.decode(b);
        assertEquals(0, b.readableBytes());

        assertEquals(1, decoded.circumstances().size());
        assertEquals(cid, decoded.circumstances().get(0).id());
        assertEquals(2, decoded.opportunities().size());
        assertEquals(oid, decoded.opportunities().get(0).opportunityId());
        assertEquals(3, decoded.opportunities().get(0).revision());
        assertTrue(decoded.opportunities().get(0).canClaim());
        assertEquals("", decoded.opportunities().get(0).reasonKey());
        assertFalse(decoded.opportunities().get(1).canClaim());
        assertEquals("mcaquests.ui.recovery.intake_closed", decoded.opportunities().get(1).reasonKey());
        assertEquals(1, decoded.pendingChoices().size());
        assertEquals(2, decoded.pendingChoices().get(0).choices().size());
        assertFalse(decoded.pendingChoices().get(0).choices().get(1).available());
        assertEquals(1, decoded.chronicle().size());
        assertEquals("confirmed_fact", decoded.chronicle().get(0).reliability());
    }

    @Test
    @DisplayName("Protocol 22 C2S/notification packets round-trip cleanly")
    void controlAndToastPacketsRoundTrip() {
        RegistryFriendlyByteBuf b1 = buf();
        C2SRequestWorldAffairsPacket.STREAM_CODEC.encode(b1, new C2SRequestWorldAffairsPacket());
        assertEquals(new C2SRequestWorldAffairsPacket(), C2SRequestWorldAffairsPacket.STREAM_CODEC.decode(b1));
        assertEquals(0, b1.readableBytes());

        UUID oppId = UUID.randomUUID();
        RegistryFriendlyByteBuf b2 = buf();
        C2SAcceptOpportunityPacket.STREAM_CODEC.encode(b2, new C2SAcceptOpportunityPacket(oppId, 7));
        var c2 = C2SAcceptOpportunityPacket.STREAM_CODEC.decode(b2);
        assertEquals(0, b2.readableBytes());
        assertEquals(oppId, c2.opportunityId());
        assertEquals(7, c2.expectedRevision());

        RegistryFriendlyByteBuf b3 = buf();
        C2SSelectQuestChoicePacket.STREAM_CODEC.encode(b3,
                new C2SSelectQuestChoicePacket("inst-9", "assess_blight", "negotiate_ration"));
        var c3 = C2SSelectQuestChoicePacket.STREAM_CODEC.decode(b3);
        assertEquals(0, b3.readableBytes());
        assertEquals("inst-9", c3.instanceKey());
        assertEquals("assess_blight", c3.expectedNodeId());
        assertEquals("negotiate_ration", c3.choiceId());

        RegistryFriendlyByteBuf b4 = buf();
        S2CNarrativeNotificationPacket.STREAM_CODEC.encode(b4, new S2CNarrativeNotificationPacket(
                Component.literal("Heading"), Component.literal("Body"), "outcome"));
        var c4 = S2CNarrativeNotificationPacket.STREAM_CODEC.decode(b4);
        assertEquals(0, b4.readableBytes());
        assertEquals("outcome", c4.kind());
        assertEquals("Heading", c4.title().getString());
    }
}
