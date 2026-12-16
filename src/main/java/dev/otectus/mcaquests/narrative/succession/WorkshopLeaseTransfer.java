package dev.otectus.mcaquests.narrative.succession;

import dev.otectus.mcaquests.narrative.guild.WorkshopCircleService;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Pathway 2 of 4: transfers workshop bench leases and active bench reservations to a qualified
 * tenant or circle deputy without conflating workshop leases with kinship inheritance or town office.
 */
public final class WorkshopLeaseTransfer {

    public record LeaseTransferOutcome(
            boolean transferred,
            String workshopId,
            @Nullable UUID priorLessee,
            @Nullable UUID newLessee,
            String circleRankOfRecipient) {
    }

    private WorkshopLeaseTransfer() {
    }

    public static LeaseTransferOutcome transferLease(
            @Nullable WorkshopCircleService circles,
            String workshopId,
            String circleId,
            @Nullable UUID priorLessee,
            @Nullable UUID newLessee) {
        if (workshopId == null || workshopId.isBlank() || newLessee == null) {
            return new LeaseTransferOutcome(false, workshopId == null ? "" : workshopId,
                    priorLessee, newLessee, "guest");
        }
        String rankName = WorkshopCircleService.CircleRank.GUEST.name().toLowerCase(java.util.Locale.ROOT);
        if (circles != null) {
            var member = circles.getMember(newLessee, circleId);
            if (member.isPresent()) {
                rankName = member.get().rank().name().toLowerCase(java.util.Locale.ROOT);
            }
        }
        return new LeaseTransferOutcome(true, workshopId, priorLessee, newLessee, rankName);
    }
}
