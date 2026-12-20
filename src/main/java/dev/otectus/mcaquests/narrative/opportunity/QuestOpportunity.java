package dev.otectus.mcaquests.narrative.opportunity;

import dev.otectus.mcaquests.api.narrative.OpportunityView;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Mutable server-side persistent representation of an actionable emergent quest opportunity.
 * Distinguished cleanly from the underlying {@code Circumstance} and accepted {@code ActiveQuest}s.
 */
public final class QuestOpportunity {

    private final UUID opportunityId;
    private final ResourceLocation archetypeId;
    private final UUID circumstanceId;
    private ResourceLocation questDefinitionId;
    private final String approachId;
    private final String competingGroupId;
    private OpportunityOwnership ownership;
    private DiscoveryChannel discoveryChannel;
    private boolean informalInvitation;
    private OpportunityStatus status;
    private final ResourceLocation dimension;
    private final OptionalInt settlementId;
    @Nullable
    private ResourceLocation factionId;
    @Nullable
    private UUID giverNpcUuid;
    @Nullable
    private BlockPos anchorPos;
    private int priority;
    private int urgency;
    private final long createdTick;
    private long updatedTick;
    private long expiresTick;
    private int maxParticipants;
    /** Explicit binding between one claimant player and the active quest instance created for them. */
    public record ClaimBinding(UUID playerId, UUID instanceId) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", playerId);
            tag.putUUID("instance", instanceId);
            return tag;
        }

        @Nullable
        public static ClaimBinding load(CompoundTag tag) {
            if (!tag.hasUUID("player") || !tag.hasUUID("instance")) {
                return null;
            }
            return new ClaimBinding(tag.getUUID("player"), tag.getUUID("instance"));
        }
    }

    private final Set<UUID> claimedByPlayers = new LinkedHashSet<>();
    private final Set<UUID> activeQuestInstances = new LinkedHashSet<>();
    private final List<ClaimBinding> claimBindings = new ArrayList<>();
    private final Map<String, String> contextVariables = new LinkedHashMap<>();
    private final List<String> roleTags = new ArrayList<>();
    private final List<String> consequenceTags = new ArrayList<>();
    private int revision;
    @Nullable
    private String retirementReason;
    @Nullable
    private QuestOutcome terminalOutcome;
    @Nullable
    private String orderId;
    @Nullable
    private UUID deputyReceiverId;

    public QuestOpportunity(UUID opportunityId,
                            ResourceLocation archetypeId,
                            UUID circumstanceId,
                            ResourceLocation questDefinitionId,
                            String approachId,
                            String competingGroupId,
                            OpportunityOwnership ownership,
                            DiscoveryChannel discoveryChannel,
                            boolean informalInvitation,
                            OpportunityStatus status,
                            ResourceLocation dimension,
                            OptionalInt settlementId,
                            @Nullable ResourceLocation factionId,
                            @Nullable UUID giverNpcUuid,
                            @Nullable BlockPos anchorPos,
                            int priority,
                            int urgency,
                            long createdTick,
                            long updatedTick,
                            long expiresTick,
                            int maxParticipants) {
        this.opportunityId = opportunityId;
        this.archetypeId = archetypeId;
        this.circumstanceId = circumstanceId;
        this.questDefinitionId = questDefinitionId;
        this.approachId = approachId == null ? "" : approachId;
        this.competingGroupId = competingGroupId == null ? "" : competingGroupId;
        this.ownership = ownership == null ? OpportunityOwnership.PERSONAL : ownership;
        this.discoveryChannel = discoveryChannel == null ? DiscoveryChannel.DIRECT_OFFER : discoveryChannel;
        this.informalInvitation = informalInvitation;
        this.status = status == null ? OpportunityStatus.AVAILABLE : status;
        this.dimension = dimension;
        this.settlementId = settlementId == null ? OptionalInt.empty() : settlementId;
        this.factionId = factionId;
        this.giverNpcUuid = giverNpcUuid;
        this.anchorPos = anchorPos;
        this.priority = Math.max(0, Math.min(10, priority));
        this.urgency = Math.max(0, Math.min(100, urgency));
        this.createdTick = createdTick;
        this.updatedTick = updatedTick;
        this.expiresTick = expiresTick;
        this.maxParticipants = Math.max(1, maxParticipants);
        this.revision = 1;
    }

    public UUID opportunityId() { return opportunityId; }
    public ResourceLocation archetypeId() { return archetypeId; }
    public UUID circumstanceId() { return circumstanceId; }
    public ResourceLocation questDefinitionId() { return questDefinitionId; }
    public void setQuestDefinitionId(ResourceLocation questDefinitionId, long now) {
        this.questDefinitionId = questDefinitionId;
        touch(now);
    }
    public String approachId() { return approachId; }
    public String competingGroupId() { return competingGroupId; }
    public OpportunityOwnership ownership() { return ownership; }
    public void setOwnership(OpportunityOwnership ownership, long now) {
        if (ownership != null) {
            this.ownership = ownership;
            touch(now);
        }
    }
    public DiscoveryChannel discoveryChannel() { return discoveryChannel; }
    public void setDiscoveryChannel(DiscoveryChannel discoveryChannel, long now) {
        if (discoveryChannel != null) {
            this.discoveryChannel = discoveryChannel;
            touch(now);
        }
    }
    public boolean informalInvitation() { return informalInvitation; }
    public OpportunityStatus status() { return status; }
    public ResourceLocation dimension() { return dimension; }
    public OptionalInt settlementId() { return settlementId; }
    @Nullable public ResourceLocation factionId() { return factionId; }
    public void setFactionId(@Nullable ResourceLocation factionId, long now) {
        this.factionId = factionId;
        touch(now);
    }
    @Nullable public UUID giverNpcUuid() { return giverNpcUuid; }
    public void setGiverNpcUuid(@Nullable UUID giverNpcUuid, long now) {
        this.giverNpcUuid = giverNpcUuid;
        touch(now);
    }
    @Nullable public BlockPos anchorPos() { return anchorPos; }
    public void setAnchorPos(@Nullable BlockPos anchorPos, long now) {
        this.anchorPos = anchorPos;
        touch(now);
    }
    public int priority() { return priority; }
    public int urgency() { return urgency; }
    public void setUrgency(int urgency, long now) {
        this.urgency = Math.max(0, Math.min(100, urgency));
        touch(now);
    }
    public long createdTick() { return createdTick; }
    public long updatedTick() { return updatedTick; }
    public long expiresTick() { return expiresTick; }
    public void setExpiresTick(long expiresTick, long now) {
        this.expiresTick = expiresTick;
        touch(now);
    }
    public int maxParticipants() { return maxParticipants; }
    public void setMaxParticipants(int maxParticipants, long now) {
        this.maxParticipants = Math.max(1, maxParticipants);
        touch(now);
    }
    public int revision() { return revision; }
    @Nullable public String retirementReason() { return retirementReason; }
    @Nullable public QuestOutcome terminalOutcome() { return terminalOutcome; }
    @Nullable public String orderId() { return orderId; }
    @Nullable public UUID deputyReceiverId() { return deputyReceiverId; }

    public void setOrderId(@Nullable String orderId, long now) {
        this.orderId = (orderId == null || orderId.isBlank()) ? null : orderId;
        touch(now);
    }

    public void setDeputyReceiverId(@Nullable UUID deputyReceiverId, long now) {
        this.deputyReceiverId = deputyReceiverId;
        touch(now);
    }

    public boolean closeWithOutcome(QuestOutcome outcome, @Nullable String reason, long now) {
        if (outcome == null) {
            return false;
        }
        OpportunityStatus targetStatus = switch (outcome) {
            case FULFILLED -> OpportunityStatus.COMPLETED;
            case PARTLY_FULFILLED -> OpportunityStatus.COMPLETED;
            case SOLVED_ELSEWHERE, WITHDRAWN -> OpportunityStatus.RETIRED;
            case EXPIRED -> OpportunityStatus.EXPIRED;
            case FAILED_BROKEN_COMMITMENT -> OpportunityStatus.FAILED;
        };
        this.terminalOutcome = outcome;
        return transitionStatus(targetStatus, reason == null ? outcome.serializedName() : reason, now);
    }

    public Set<UUID> claimedByPlayers() { return Collections.unmodifiableSet(claimedByPlayers); }
    public Set<UUID> activeQuestInstances() { return Collections.unmodifiableSet(activeQuestInstances); }
    public List<ClaimBinding> claimBindings() { return Collections.unmodifiableList(claimBindings); }
    public Map<String, String> contextVariables() { return Collections.unmodifiableMap(contextVariables); }
    public List<String> roleTags() { return Collections.unmodifiableList(roleTags); }
    public List<String> consequenceTags() { return Collections.unmodifiableList(consequenceTags); }

    public boolean isExpired(long now) {
        return expiresTick > 0L && now >= expiresTick;
    }

    public boolean canAcceptMoreClaimants(UUID playerId) {
        if (!status.isLive()) {
            return false;
        }
        if (claimedByPlayers.contains(playerId)) {
            return false;
        }
        return switch (ownership) {
            case PERSONAL, COMPETITIVE -> claimedByPlayers.isEmpty();
            case SHARED_COOPERATIVE, SETTLEMENT_WIDE, FACTION -> claimedByPlayers.size() < maxParticipants;
        };
    }

    /** Authoritative intake check that also closes new claims at the expiry tick across every path. */
    public boolean canAcceptMoreClaimants(UUID playerId, long now) {
        return !isExpired(now) && canAcceptMoreClaimants(playerId);
    }

    public boolean tryClaim(UUID playerId, @Nullable UUID questInstanceId, long now) {
        if (!canAcceptMoreClaimants(playerId, now)) {
            return false;
        }
        claimedByPlayers.add(playerId);
        if (questInstanceId != null) {
            activeQuestInstances.add(questInstanceId);
            bindClaim(playerId, questInstanceId);
        }
        status = ownership.allowsMultipleClaimants() && claimedByPlayers.size() < maxParticipants
                ? OpportunityStatus.IN_PROGRESS
                : OpportunityStatus.CLAIMED;
        touch(now);
        return true;
    }

    public void attachQuestInstance(UUID questInstanceId, long now) {
        attachQuestInstance(null, questInstanceId, now);
    }

    public void attachQuestInstance(@Nullable UUID playerId, UUID questInstanceId, long now) {
        if (questInstanceId != null) {
            activeQuestInstances.add(questInstanceId);
            if (playerId != null) {
                bindClaim(playerId, questInstanceId);
            }
            if (status == OpportunityStatus.CLAIMED || status == OpportunityStatus.AVAILABLE) {
                status = OpportunityStatus.IN_PROGRESS;
            }
            touch(now);
        }
    }

    /** Recovers a legacy (pre-claim_bindings) player-instance pair from a verified active quest copy. */
    public boolean reconcileLegacyBinding(UUID playerId, UUID questInstanceId) {
        if (playerId == null || questInstanceId == null || !claimedByPlayers.contains(playerId)) {
            return false;
        }
        if (!activeQuestInstances.contains(questInstanceId)) {
            activeQuestInstances.add(questInstanceId);
        }
        return bindClaim(playerId, questInstanceId);
    }

    private boolean bindClaim(UUID playerId, UUID questInstanceId) {
        for (ClaimBinding b : claimBindings) {
            if (b.playerId().equals(playerId) && b.instanceId().equals(questInstanceId)) {
                return false;
            }
        }
        claimBindings.add(new ClaimBinding(playerId, questInstanceId));
        return true;
    }

    public boolean releaseClaim(UUID playerId, long now) {
        return releaseClaim(playerId, null, now);
    }

    /**
     * Releases only the claim and quest instance owned by {@code playerId} (or the exact
     * {@code (playerId, questInstanceId)} binding when supplied). Works on terminal rows too so
     * lingering bindings from cooperative participants are cleaned cleanly without reopening them.
     */
    public boolean releaseClaim(UUID playerId, @Nullable UUID questInstanceId, long now) {
        return releaseClaim(playerId, questInstanceId, now, true);
    }

    public boolean releaseClaim(UUID playerId, @Nullable UUID questInstanceId, long now, boolean parentLive) {
        boolean changed = false;
        if (questInstanceId != null) {
            if (claimBindings.removeIf(b -> b.playerId().equals(playerId) && b.instanceId().equals(questInstanceId))) {
                changed = true;
            }
            if (activeQuestInstances.remove(questInstanceId)) {
                changed = true;
            }
        } else {
            var it = claimBindings.iterator();
            while (it.hasNext()) {
                ClaimBinding b = it.next();
                if (b.playerId().equals(playerId)) {
                    it.remove();
                    activeQuestInstances.remove(b.instanceId());
                    changed = true;
                }
            }
        }
        boolean playerStillBound = claimBindings.stream().anyMatch(b -> b.playerId().equals(playerId));
        if (!playerStillBound && claimedByPlayers.remove(playerId)) {
            changed = true;
        }
        if (changed) {
            if (status.isLive() && claimedByPlayers.isEmpty()) {
                if (!parentLive) {
                    status = OpportunityStatus.RETIRED;
                    retirementReason = "circumstance_closed";
                } else if (isExpired(now)) {
                    status = OpportunityStatus.EXPIRED;
                    retirementReason = "expired";
                } else {
                    status = OpportunityStatus.AVAILABLE;
                }
            }
            touch(now);
        }
        return changed;
    }

    public boolean transitionStatus(OpportunityStatus next, @Nullable String reason, long now) {
        if (next == null || this.status == next) {
            return false;
        }
        this.status = next;
        if (reason != null && !reason.isBlank()) {
            this.retirementReason = reason;
        }
        touch(now);
        return true;
    }

    public void putContext(String key, String value) {
        if (key != null && !key.isBlank() && value != null && contextVariables.size() < 64) {
            contextVariables.put(key, value.length() > 512 ? value.substring(0, 512) : value);
        }
    }

    public void addRoleTags(List<String> tags) {
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.isBlank() && !roleTags.contains(tag)) {
                    roleTags.add(tag);
                }
            }
        }
    }

    public void addConsequenceTags(List<String> tags) {
        if (tags != null) {
            for (String tag : tags) {
                if (tag != null && !tag.isBlank() && !consequenceTags.contains(tag)) {
                    consequenceTags.add(tag);
                }
            }
        }
    }

    private void touch(long now) {
        this.updatedTick = now;
        this.revision++;
    }

    public OpportunityView toView() {
        return new OpportunityView(
                opportunityId,
                archetypeId,
                circumstanceId,
                questDefinitionId,
                approachId,
                ownership.serializedName(),
                discoveryChannel.serializedName(),
                informalInvitation,
                status.serializedName(),
                dimension,
                settlementId,
                giverNpcUuid,
                anchorPos,
                priority,
                urgency,
                createdTick,
                expiresTick,
                Set.copyOf(claimedByPlayers),
                Map.copyOf(contextVariables),
                revision);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("opportunity_id", opportunityId);
        tag.putString("archetype", archetypeId.toString());
        tag.putUUID("circumstance", circumstanceId);
        tag.putString("quest", questDefinitionId.toString());
        if (!approachId.isEmpty()) tag.putString("approach", approachId);
        if (!competingGroupId.isEmpty()) tag.putString("competing_group", competingGroupId);
        tag.putString("ownership", ownership.serializedName());
        tag.putString("channel", discoveryChannel.serializedName());
        if (informalInvitation) tag.putBoolean("informal", true);
        tag.putString("status", status.serializedName());
        tag.putString("dimension", dimension.toString());
        if (settlementId.isPresent()) tag.putInt("settlement", settlementId.getAsInt());
        if (factionId != null) tag.putString("faction_id", factionId.toString());
        if (giverNpcUuid != null) tag.putUUID("giver_npc", giverNpcUuid);
        if (anchorPos != null) {
            tag.putInt("anchor_x", anchorPos.getX());
            tag.putInt("anchor_y", anchorPos.getY());
            tag.putInt("anchor_z", anchorPos.getZ());
        }
        tag.putInt("priority", priority);
        tag.putInt("urgency", urgency);
        tag.putLong("created", createdTick);
        tag.putLong("updated", updatedTick);
        tag.putLong("expires", expiresTick);
        tag.putInt("max_participants", maxParticipants);
        tag.putInt("revision", revision);
        if (retirementReason != null) tag.putString("retirement_reason", retirementReason);
        if (terminalOutcome != null) tag.putString("terminal_outcome", terminalOutcome.serializedName());
        if (orderId != null && !orderId.isBlank()) tag.putString("order_id", orderId);
        if (deputyReceiverId != null) tag.putUUID("deputy_receiver", deputyReceiverId);

        if (!claimedByPlayers.isEmpty()) {
            ListTag claims = new ListTag();
            claimedByPlayers.forEach(u -> claims.add(StringTag.valueOf(u.toString())));
            tag.put("claimed_by", claims);
        }
        if (!activeQuestInstances.isEmpty()) {
            ListTag inst = new ListTag();
            activeQuestInstances.forEach(u -> inst.add(StringTag.valueOf(u.toString())));
            tag.put("quest_instances", inst);
        }
        if (!claimBindings.isEmpty()) {
            ListTag bindings = new ListTag();
            claimBindings.forEach(b -> bindings.add(b.save()));
            tag.put("claim_bindings", bindings);
        }
        if (!contextVariables.isEmpty()) {
            CompoundTag ctx = new CompoundTag();
            contextVariables.forEach(ctx::putString);
            tag.put("context", ctx);
        }
        if (!roleTags.isEmpty()) {
            ListTag rt = new ListTag();
            roleTags.forEach(s -> rt.add(StringTag.valueOf(s)));
            tag.put("role_tags", rt);
        }
        if (!consequenceTags.isEmpty()) {
            ListTag ct = new ListTag();
            consequenceTags.forEach(s -> ct.add(StringTag.valueOf(s)));
            tag.put("consequence_tags", ct);
        }
        return tag;
    }

    @Nullable
    public static QuestOpportunity load(CompoundTag tag) {
        if (!tag.hasUUID("opportunity_id") || !tag.hasUUID("circumstance")) {
            return null;
        }
        ResourceLocation arch = ResourceLocation.tryParse(tag.getString("archetype"));
        ResourceLocation quest = ResourceLocation.tryParse(tag.getString("quest"));
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (arch == null || quest == null || dim == null) {
            return null;
        }
        OptionalInt settlement = tag.contains("settlement", Tag.TAG_INT)
                ? OptionalInt.of(tag.getInt("settlement")) : OptionalInt.empty();
        ResourceLocation faction = tag.contains("faction_id", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(tag.getString("faction_id")) : null;
        UUID giver = tag.hasUUID("giver_npc") ? tag.getUUID("giver_npc") : null;
        BlockPos anchor = tag.contains("anchor_x", Tag.TAG_INT)
                ? new BlockPos(tag.getInt("anchor_x"), tag.getInt("anchor_y"), tag.getInt("anchor_z"))
                : null;
        QuestOpportunity opp = new QuestOpportunity(
                tag.getUUID("opportunity_id"),
                arch,
                tag.getUUID("circumstance"),
                quest,
                tag.getString("approach"),
                tag.getString("competing_group"),
                OpportunityOwnership.byName(tag.getString("ownership")),
                DiscoveryChannel.byName(tag.getString("channel")),
                tag.getBoolean("informal"),
                OpportunityStatus.byName(tag.getString("status")),
                dim,
                settlement,
                faction,
                giver,
                anchor,
                tag.getInt("priority"),
                tag.getInt("urgency"),
                tag.getLong("created"),
                tag.getLong("updated"),
                tag.getLong("expires"),
                Math.max(1, tag.getInt("max_participants")));
        opp.revision = Math.max(1, tag.getInt("revision"));
        if (tag.contains("retirement_reason", Tag.TAG_STRING)) {
            opp.retirementReason = tag.getString("retirement_reason");
        }
        if (tag.contains("terminal_outcome", Tag.TAG_STRING)) {
            opp.terminalOutcome = QuestOutcome.byName(tag.getString("terminal_outcome"));
        }
        if (tag.contains("order_id", Tag.TAG_STRING)) {
            opp.orderId = tag.getString("order_id");
        }
        if (tag.hasUUID("deputy_receiver")) {
            opp.deputyReceiverId = tag.getUUID("deputy_receiver");
        }
        ListTag claims = tag.getList("claimed_by", Tag.TAG_STRING);
        for (int i = 0; i < claims.size(); i++) {
            try { opp.claimedByPlayers.add(UUID.fromString(claims.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        ListTag inst = tag.getList("quest_instances", Tag.TAG_STRING);
        for (int i = 0; i < inst.size(); i++) {
            try { opp.activeQuestInstances.add(UUID.fromString(inst.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        if (tag.contains("claim_bindings", Tag.TAG_LIST)) {
            ListTag bindings = tag.getList("claim_bindings", Tag.TAG_COMPOUND);
            for (int i = 0; i < bindings.size(); i++) {
                ClaimBinding b = ClaimBinding.load(bindings.getCompound(i));
                if (b != null) {
                    opp.claimBindings.add(b);
                    opp.claimedByPlayers.add(b.playerId());
                    opp.activeQuestInstances.add(b.instanceId());
                }
            }
        }
        if (tag.contains("context", Tag.TAG_COMPOUND)) {
            CompoundTag ctx = tag.getCompound("context");
            for (String k : ctx.getAllKeys()) {
                opp.contextVariables.put(k, ctx.getString(k));
            }
        }
        ListTag rt = tag.getList("role_tags", Tag.TAG_STRING);
        for (int i = 0; i < rt.size(); i++) {
            opp.roleTags.add(rt.getString(i));
        }
        ListTag ct = tag.getList("consequence_tags", Tag.TAG_STRING);
        for (int i = 0; i < ct.size(); i++) {
            opp.consequenceTags.add(ct.getString(i));
        }
        return opp;
    }
}
