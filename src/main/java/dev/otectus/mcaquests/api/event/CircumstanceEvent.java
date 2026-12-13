package dev.otectus.mcaquests.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.Event;

import java.util.OptionalInt;
import java.util.UUID;

/**
 * Server-side Forge events fired for persistent world circumstance lifecycle transitions.
 */
public abstract class CircumstanceEvent extends Event {

    private final UUID circumstanceId;
    private final ResourceLocation typeId;
    private final String category;
    private final String provenance;
    private final ResourceLocation dimension;
    private final OptionalInt settlementId;

    protected CircumstanceEvent(UUID circumstanceId, ResourceLocation typeId, String category,
                                String provenance, ResourceLocation dimension, OptionalInt settlementId) {
        this.circumstanceId = circumstanceId;
        this.typeId = typeId;
        this.category = category;
        this.provenance = provenance;
        this.dimension = dimension;
        this.settlementId = settlementId;
    }

    public UUID getCircumstanceId() { return circumstanceId; }
    public ResourceLocation getTypeId() { return typeId; }
    public String getCategory() { return category; }
    public String getProvenance() { return provenance; }
    public ResourceLocation getDimension() { return dimension; }
    public OptionalInt getSettlementId() { return settlementId; }

    public static final class Opened extends CircumstanceEvent {
        private final int severity;

        public Opened(UUID circumstanceId, ResourceLocation typeId, String category,
                      String provenance, ResourceLocation dimension, OptionalInt settlementId, int severity) {
            super(circumstanceId, typeId, category, provenance, dimension, settlementId);
            this.severity = severity;
        }

        public int getSeverity() { return severity; }
    }

    public static final class Escalated extends CircumstanceEvent {
        private final int previousStage;
        private final int newStage;
        private final int severity;

        public Escalated(UUID circumstanceId, ResourceLocation typeId, String category,
                         String provenance, ResourceLocation dimension, OptionalInt settlementId,
                         int previousStage, int newStage, int severity) {
            super(circumstanceId, typeId, category, provenance, dimension, settlementId);
            this.previousStage = previousStage;
            this.newStage = newStage;
            this.severity = severity;
        }

        public int getPreviousStage() { return previousStage; }
        public int getNewStage() { return newStage; }
        public int getSeverity() { return severity; }
    }

    public static final class Resolved extends CircumstanceEvent {
        private final String terminalStatus;
        private final String outcomeTag;

        public Resolved(UUID circumstanceId, ResourceLocation typeId, String category,
                        String provenance, ResourceLocation dimension, OptionalInt settlementId,
                        String terminalStatus, String outcomeTag) {
            super(circumstanceId, typeId, category, provenance, dimension, settlementId);
            this.terminalStatus = terminalStatus == null ? "" : terminalStatus;
            this.outcomeTag = outcomeTag == null ? "" : outcomeTag;
        }

        public String getTerminalStatus() { return terminalStatus; }
        public String getOutcomeTag() { return outcomeTag; }
    }
}
