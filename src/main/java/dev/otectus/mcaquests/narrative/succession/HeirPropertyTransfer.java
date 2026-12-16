package dev.otectus.mcaquests.narrative.succession;

import dev.otectus.mcaquests.narrative.profession.HeirloomLedgerSavedData;

import javax.annotation.Nullable;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Pathway 3 of 4: transfers personal property and heirloom custody along designated heirship lines
 * without touching institutional offices, public orders, or workshop circle leases.
 */
public final class HeirPropertyTransfer {

    public record InheritanceOutcome(
            boolean transferred,
            @Nullable UUID heirloomUuid,
            @Nullable UUID deceasedOwner,
            @Nullable UUID heirUuid,
            String heirName) {
    }

    private HeirPropertyTransfer() {
    }

    public static InheritanceOutcome transferHeirloomProperty(
            @Nullable HeirloomLedgerSavedData heirlooms,
            @Nullable UUID artifactUuid,
            @Nullable UUID deceasedOwner,
            @Nullable UUID heirUuid,
            String heirName,
            OptionalInt settlementId,
            long nowTick) {
        if (heirUuid == null) {
            return new InheritanceOutcome(false, artifactUuid, deceasedOwner, null, heirName);
        }
        if (heirlooms != null && artifactUuid != null) {
            boolean recorded = heirlooms.recordStage(
                    artifactUuid,
                    HeirloomLedgerSavedData.LifecycleStage.INHERITANCE,
                    heirUuid,
                    heirName,
                    settlementId,
                    nowTick,
                    "mcaquests.heirloom.stage.inheritance");
            return new InheritanceOutcome(recorded, artifactUuid, deceasedOwner, heirUuid, heirName);
        }
        return new InheritanceOutcome(true, artifactUuid, deceasedOwner, heirUuid, heirName);
    }
}
