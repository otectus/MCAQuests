package dev.otectus.mcaquests.narrative.civic;

import dev.otectus.mcaquests.McaQuests;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import dev.otectus.mcaquests.narrative.simulation.RegionalSimulationEngine;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Competing settlement council proposals and bridge/ford route completion callbacks
 * ({@code mcaquests_council_proposals}, Runecraft §13 / T13).
 *
 * <p>Allows multiple competing proposals on the same council docket (e.g., North Bridge vs South Ford):
 * resolving one marks it winner and cleanly closes rival proposals without double-awarding, then updates
 * {@link RegionalSimulationEngine} public route travel times when infrastructure connects settlements.
 */
public final class CouncilProposalSavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_council_proposals";
    public static final SavedData.Factory<CouncilProposalSavedData> FACTORY =
            new SavedData.Factory<>(CouncilProposalSavedData::new, CouncilProposalSavedData::load, null);

    public enum ProposalStatus {
        OPEN,
        ADOPTED,
        SUPERSEDED_BY_RIVAL,
        COMPLETED
    }

    public static final class CouncilProposal {
        private final String proposalId;
        private final String docketId;
        private final String settlementId;
        private final String titleKey;
        private final String routeFrom;
        private final String routeTo;
        private final long completedTravelTicks;
        private ProposalStatus status;
        private int votesFor;
        private WorkOrderBinding workOrder;
        private final java.util.Set<UUID> voters = new java.util.HashSet<>();
        private long updatedAtTick;

        public CouncilProposal(String proposalId, String docketId, String settlementId, String titleKey,
                               String routeFrom, String routeTo, long completedTravelTicks) {
            this.proposalId = proposalId;
            this.docketId = docketId;
            this.settlementId = settlementId;
            this.titleKey = titleKey;
            this.routeFrom = routeFrom == null ? "" : routeFrom;
            this.routeTo = routeTo == null ? "" : routeTo;
            this.completedTravelTicks = Math.max(1L, completedTravelTicks);
            this.status = ProposalStatus.OPEN;
            this.workOrder = new WorkOrderBinding("road:" + proposalId, proposalId, "mcaquests", settlementId,
                    docketId, false);
        }

        public String proposalId() { return proposalId; }
        public String docketId() { return docketId; }
        public String settlementId() { return settlementId; }
        public String titleKey() { return titleKey; }
        public String routeFrom() { return routeFrom; }
        public String routeTo() { return routeTo; }
        public long completedTravelTicks() { return completedTravelTicks; }
        public ProposalStatus status() { return status; }
        public WorkOrderBinding workOrder() { return workOrder; }
        public int votesFor() { return votesFor; }
        public long updatedAtTick() { return updatedAtTick; }

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putString("id", proposalId);
            nbt.putString("docket", docketId);
            nbt.putString("settlement", settlementId);
            nbt.putString("title_key", titleKey);
            nbt.putString("route_from", routeFrom);
            nbt.putString("route_to", routeTo);
            nbt.putLong("travel_ticks", completedTravelTicks);
            nbt.putString("status", status.name());
            nbt.putInt("votes", votesFor);
            nbt.putBoolean("work_settled", workOrder.singlePayoutSettled());
            ListTag ids = new ListTag();
            voters.forEach(id -> ids.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
            nbt.put("voters", ids);
            nbt.putLong("updated", updatedAtTick);
            return nbt;
        }

        public static CouncilProposal load(CompoundTag nbt) {
            CouncilProposal p = new CouncilProposal(
                    nbt.getString("id"),
                    nbt.getString("docket"),
                    nbt.getString("settlement"),
                    nbt.getString("title_key"),
                    nbt.getString("route_from"),
                    nbt.getString("route_to"),
                    nbt.getLong("travel_ticks"));
            try {
                p.status = ProposalStatus.valueOf(nbt.getString("status"));
            } catch (IllegalArgumentException ignored) {
                p.status = ProposalStatus.OPEN;
            }
            if (p.status == ProposalStatus.COMPLETED || nbt.getBoolean("work_settled")) {
                p.workOrder = p.workOrder.markSettled();
                p.status = ProposalStatus.COMPLETED;
            }
            p.votesFor = nbt.getInt("votes");
            for (Tag id : nbt.getList("voters", Tag.TAG_INT_ARRAY)) {
                if (((net.minecraft.nbt.IntArrayTag) id).getAsIntArray().length == 4) {
                    p.voters.add(net.minecraft.nbt.NbtUtils.loadUUID(id));
                }
            }
            p.updatedAtTick = nbt.getLong("updated");
            return p;
        }
    }

    private final Map<String, CouncilProposal> proposals = new LinkedHashMap<>();

    public CouncilProposalSavedData() {
    }

    public static CouncilProposalSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized CouncilProposal submitCompetingProposal(
            String proposalId, String docketId, String settlementId, String titleKey,
            String routeFrom, String routeTo, long completedTravelTicks, long nowTick) {
        CouncilProposal existing = proposals.get(proposalId);
        if (existing != null) return existing;
        CouncilProposal p = new CouncilProposal(proposalId, docketId, settlementId, titleKey,
                routeFrom, routeTo, completedTravelTicks);
        p.updatedAtTick = nowTick;
        proposals.put(proposalId, p);
        setDirty();
        return p;
    }

    public synchronized boolean voteOnce(String proposalId, UUID player, long nowTick) {
        var proposal = proposals.get(proposalId);
        if (proposal == null || proposal.status != ProposalStatus.OPEN || !proposal.voters.add(player)) return false;
        castSupportVote(proposalId, 1, nowTick);
        return true;
    }

    public synchronized void castSupportVote(String proposalId, int weight, long nowTick) {
        CouncilProposal p = proposals.get(proposalId);
        if (p != null && p.status == ProposalStatus.OPEN) {
            p.votesFor += Math.max(1, weight);
            p.updatedAtTick = nowTick;
            setDirty();
        }
    }

    public synchronized Optional<CouncilProposal> adoptWinningProposal(String docketId, String winningProposalId, long nowTick) {
        CouncilProposal winner = proposals.get(winningProposalId);
        if (winner == null || winner.status != ProposalStatus.OPEN || !winner.docketId().equals(docketId)
                || proposals.values().stream().anyMatch(p -> p.docketId().equals(docketId)
                        && (p.status == ProposalStatus.ADOPTED || p.workOrder.singlePayoutSettled()))) {
            return Optional.empty();
        }
        for (CouncilProposal p : proposals.values()) {
            if (!p.docketId().equals(docketId)) continue;
            if (p.proposalId().equals(winningProposalId)) {
                p.status = ProposalStatus.ADOPTED;
            } else if (p.status == ProposalStatus.OPEN) {
                p.status = ProposalStatus.SUPERSEDED_BY_RIVAL;
            }
            p.updatedAtTick = nowTick;
        }
        setDirty();
        return Optional.of(winner);
    }

    /**
     * Completes a council bridge/ford proposal and invokes the route verification callback updating
     * {@link RegionalSimulationEngine} public travel speed + {@link EpistemicLedgerSavedData}.
     */
    public synchronized boolean completeInfrastructureProposal(
            @Nullable MinecraftServer server,
            String proposalId,
            @Nullable UUID leadActorPlayerId,
            long nowTick) {
        CouncilProposal p = proposals.get(proposalId);
        if (p == null || p.status != ProposalStatus.ADOPTED || p.workOrder.singlePayoutSettled()) {
            return false;
        }
        p.workOrder = p.workOrder.markSettled();
        p.status = ProposalStatus.COMPLETED;
        p.updatedAtTick = nowTick;
        setDirty();

        if (server != null && !p.routeFrom().isBlank() && !p.routeTo().isBlank()) {
            RegionalSimulationEngine.get(server).registerRoute(
                    p.routeFrom(), p.routeTo(), p.completedTravelTicks(), true);
            EpistemicLedgerSavedData.get(server).publishPublicOutcome(
                    "council_route:" + proposalId,
                    p.settlementId(),
                    dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(server).currentBusinessDay(),
                    nowTick,
                    p.titleKey(),
                    leadActorPlayerId != null,
                    leadActorPlayerId,
                    "",
                    "council_infrastructure");
        }
        return true;
    }

    public synchronized Optional<CouncilProposal> proposal(String proposalId) {
        return Optional.ofNullable(proposals.get(proposalId));
    }

    public synchronized List<CouncilProposal> docketProposals(String docketId) {
        List<CouncilProposal> out = new ArrayList<>();
        for (CouncilProposal p : proposals.values()) {
            if (p.docketId().equals(docketId)) out.add(p);
        }
        return out;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (CouncilProposal p : proposals.values()) list.add(p.save());
        tag.put("proposals", list);
        return tag;
    }

    public static CouncilProposalSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static CouncilProposalSavedData load(CompoundTag tag) {
        CouncilProposalSavedData data = new CouncilProposalSavedData();
        ListTag list = tag.getList("proposals", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CouncilProposal p = CouncilProposal.load(list.getCompound(i));
            data.proposals.put(p.proposalId(), p);
        }
        return data;
    }
}
