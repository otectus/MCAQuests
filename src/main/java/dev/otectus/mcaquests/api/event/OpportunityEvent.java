package dev.otectus.mcaquests.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Server-side Forge events for dynamic quest opportunity lifecycle changes.
 */
public abstract class OpportunityEvent extends Event {

    private final UUID opportunityId;
    private final ResourceLocation archetypeId;
    private final UUID circumstanceId;
    private final ResourceLocation dimension;
    private final OptionalInt settlementId;

    protected OpportunityEvent(UUID opportunityId, ResourceLocation archetypeId, UUID circumstanceId,
                               ResourceLocation dimension, OptionalInt settlementId) {
        this.opportunityId = opportunityId;
        this.archetypeId = archetypeId;
        this.circumstanceId = circumstanceId;
        this.dimension = dimension;
        this.settlementId = settlementId;
    }

    public UUID getOpportunityId() { return opportunityId; }
    public ResourceLocation getArchetypeId() { return archetypeId; }
    public UUID getCircumstanceId() { return circumstanceId; }
    public ResourceLocation getDimension() { return dimension; }
    public OptionalInt getSettlementId() { return settlementId; }

    public static final class Created extends OpportunityEvent {
        public Created(UUID opportunityId, ResourceLocation archetypeId, UUID circumstanceId,
                       ResourceLocation dimension, OptionalInt settlementId) {
            super(opportunityId, archetypeId, circumstanceId, dimension, settlementId);
        }
    }

    public static final class Claimed extends OpportunityEvent {
        private final UUID playerId;

        public Claimed(UUID opportunityId, ResourceLocation archetypeId, UUID circumstanceId,
                       ResourceLocation dimension, OptionalInt settlementId, UUID playerId) {
            super(opportunityId, archetypeId, circumstanceId, dimension, settlementId);
            this.playerId = playerId;
        }

        public UUID getPlayerId() { return playerId; }
    }

    public static final class Resolved extends OpportunityEvent {
        private final String outcome;
        @Nullable private final UUID playerId;
        @Nullable private final UUID npcId;

        public Resolved(UUID opportunityId, ResourceLocation archetypeId, UUID circumstanceId,
                        ResourceLocation dimension, OptionalInt settlementId,
                        String outcome, @Nullable UUID playerId, @Nullable UUID npcId) {
            super(opportunityId, archetypeId, circumstanceId, dimension, settlementId);
            this.outcome = outcome == null ? "" : outcome;
            this.playerId = playerId;
            this.npcId = npcId;
        }

        public String getOutcome() { return outcome; }
        @Nullable public UUID getPlayerId() { return playerId; }
        @Nullable public UUID getNpcId() { return npcId; }
    }

    public static final class Retired extends OpportunityEvent {
        private final String reason;

        public Retired(UUID opportunityId, ResourceLocation archetypeId, UUID circumstanceId,
                       ResourceLocation dimension, OptionalInt settlementId, String reason) {
            super(opportunityId, archetypeId, circumstanceId, dimension, settlementId);
            this.reason = reason == null ? "" : reason;
        }

        public String getReason() { return reason; }
    }
}
