package dev.otectus.mcaquests.network;

import dev.otectus.mcaquests.client.ClientJournalData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * Server to client: a full snapshot of the player's progression journal (spec 0.7.0), including
 * aggregated historical non-completion outcomes (failed, abandoned, declined) in protocol 23+.
 */
public record JournalSyncS2CPacket(List<Component> globalTitles, List<JournalVillageEntry> villages,
                                   List<JournalArchiveEntry> archive, boolean reputationPresent,
                                   List<JournalOutcomeEntry> outcomes) {

    public JournalSyncS2CPacket {
        outcomes = outcomes == null ? List.of() : List.copyOf(outcomes);
    }

    public JournalSyncS2CPacket(List<Component> globalTitles, List<JournalVillageEntry> villages,
                                List<JournalArchiveEntry> archive, boolean reputationPresent) {
        this(globalTitles, villages, archive, reputationPresent, List.of());
    }

    public static void encode(JournalSyncS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeCollection(msg.globalTitles, FriendlyByteBuf::writeComponent);
        buf.writeCollection(msg.villages, JournalVillageEntry::encode);
        buf.writeCollection(msg.archive, JournalArchiveEntry::encode);
        buf.writeBoolean(msg.reputationPresent);
        buf.writeCollection(msg.outcomes, JournalOutcomeEntry::encode);
    }

    public static JournalSyncS2CPacket decode(FriendlyByteBuf buf) {
        List<Component> globalTitles = PacketCollections.readList(buf, FriendlyByteBuf::readComponent);
        List<JournalVillageEntry> villages = PacketCollections.readList(buf, JournalVillageEntry::decode);
        List<JournalArchiveEntry> archive = PacketCollections.readList(buf, JournalArchiveEntry::decode);
        boolean reputationPresent = buf.readBoolean();
        List<JournalOutcomeEntry> outcomes = PacketCollections.readList(buf, JournalOutcomeEntry::decode);
        return new JournalSyncS2CPacket(globalTitles, villages, archive, reputationPresent, outcomes);
    }

    public static void handle(JournalSyncS2CPacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientJournalData.update(msg)));
        context.setPacketHandled(true);
    }
}
