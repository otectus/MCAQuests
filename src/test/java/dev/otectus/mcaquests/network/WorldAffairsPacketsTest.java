package dev.otectus.mcaquests.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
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

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    @Test
    @DisplayName("S2CSyncWorldAffairsPacket round-trips all lists and fields cleanly")
    void syncWorldAffairsRoundTrip() {
        UUID cid = UUID.randomUUID();
        UUID oid = UUID.randomUUID();
        UUID rid = UUID.randomUUID();

        var circ = new S2CSyncWorldAffairsPacket.CircumstanceSummary(
                cid, new ResourceLocation("mcaquests", "food_shortage"), "agriculture", "active",
                new ResourceLocation("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                65, 70, 2, Component.literal("Food Shortage"), Component.literal("Granary is low."));
        var opp = new S2CSyncWorldAffairsPacket.OpportunitySummary(
                oid, cid, new ResourceLocation("mcaquests", "farmer/wheat_request"),
                Component.literal("Wheat Request"), Component.literal("Driven by: Food Shortage"),
                "shared_cooperative", "noticeboard", false, "available",
                new ResourceLocation("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                70, 96000L, true, 1, 4);
        var choices = new S2CSyncWorldAffairsPacket.PendingQuestChoices(
                "inst-1", new ResourceLocation("shortage_arc", "emergency_grain_shipment"), "assess_blight",
                List.of(
                        new S2CSyncWorldAffairsPacket.ChoiceEntry("supply_grain",
                                Component.literal("Supply"), Component.literal("Haul wheat"), true, Component.empty()),
                        new S2CSyncWorldAffairsPacket.ChoiceEntry("negotiate",
                                Component.literal("Negotiate"), Component.empty(), false, Component.literal("Needs charisma 2"))));
        var record = new S2CSyncWorldAffairsPacket.ChronicleSummary(
                rid, 48000L, new ResourceLocation("minecraft", "overworld"), 7, Component.literal("Oakvale"),
                "notable", "confirmed_fact", "agriculture", Component.literal("Saved the harvest"), "mcaquests");

        S2CSyncWorldAffairsPacket msg = new S2CSyncWorldAffairsPacket(
                List.of(circ), List.of(opp), List.of(choices), List.of(record));

        FriendlyByteBuf b = buf();
        S2CSyncWorldAffairsPacket.encode(msg, b);
        S2CSyncWorldAffairsPacket decoded = S2CSyncWorldAffairsPacket.decode(b);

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
        FriendlyByteBuf b1 = buf();
        C2SRequestWorldAffairsPacket.encode(new C2SRequestWorldAffairsPacket(), b1);
        assertEquals(new C2SRequestWorldAffairsPacket(), C2SRequestWorldAffairsPacket.decode(b1));

        UUID oppId = UUID.randomUUID();
        FriendlyByteBuf b2 = buf();
        C2SAcceptOpportunityPacket.encode(new C2SAcceptOpportunityPacket(oppId), b2);
        assertEquals(oppId, C2SAcceptOpportunityPacket.decode(b2).opportunityId());

        FriendlyByteBuf b3 = buf();
        C2SSelectQuestChoicePacket.encode(new C2SSelectQuestChoicePacket("inst-9", "negotiate_ration"), b3);
        var c3 = C2SSelectQuestChoicePacket.decode(b3);
        assertEquals("inst-9", c3.instanceKey());
        assertEquals("negotiate_ration", c3.choiceId());

        FriendlyByteBuf b4 = buf();
        S2CNarrativeNotificationPacket.encode(new S2CNarrativeNotificationPacket(
                Component.literal("Heading"), Component.literal("Body"), "outcome"), b4);
        var c4 = S2CNarrativeNotificationPacket.decode(b4);
        assertEquals("outcome", c4.kind());
        assertEquals("Heading", c4.title().getString());
    }
}
