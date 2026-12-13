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
                "shared_cooperative", "noticeboard", false, "available",
                ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                70, 96000L, true, 1, 4);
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
                List.of(circ), List.of(opp), List.of(choices), List.of(record));

        RegistryFriendlyByteBuf b = buf();
        S2CSyncWorldAffairsPacket.STREAM_CODEC.encode(b, msg);
        S2CSyncWorldAffairsPacket decoded = S2CSyncWorldAffairsPacket.STREAM_CODEC.decode(b);
        assertEquals(0, b.readableBytes());

        assertEquals(1, decoded.circumstances().size());
        assertEquals(cid, decoded.circumstances().get(0).id());
        assertEquals(1, decoded.opportunities().size());
        assertEquals(oid, decoded.opportunities().get(0).opportunityId());
        assertTrue(decoded.opportunities().get(0).claimedByMe());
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
        C2SAcceptOpportunityPacket.STREAM_CODEC.encode(b2, new C2SAcceptOpportunityPacket(oppId));
        assertEquals(oppId, C2SAcceptOpportunityPacket.STREAM_CODEC.decode(b2).opportunityId());
        assertEquals(0, b2.readableBytes());

        RegistryFriendlyByteBuf b3 = buf();
        C2SSelectQuestChoicePacket.STREAM_CODEC.encode(b3, new C2SSelectQuestChoicePacket("inst-9", "negotiate_ration"));
        var c3 = C2SSelectQuestChoicePacket.STREAM_CODEC.decode(b3);
        assertEquals(0, b3.readableBytes());
        assertEquals("inst-9", c3.instanceKey());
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
