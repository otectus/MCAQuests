package dev.otectus.mcaquests.narrative.social;

import dev.otectus.mcaquests.state.PlayerQuestData;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Selects social invitations without punishing declines and without letting the most frequently
 * chunk-loaded villager monopolize prompts (Runecraft §06).
 */
public final class InvitationSelector {

    public record Candidate(
            UUID npcUuid,
            InvitationKind kind,
            int hearts,
            long daysSinceLastSharedEvent,
            int recentLoadedExposureCount,
            boolean closeContact) {

        public double selectionScore() {
            double neglectedBoost = 1.0 + Math.min(30L, Math.max(0L, daysSinceLastSharedEvent)) * 0.25;
            double overexposureDamping = 1.0 / (1.0 + Math.max(0, recentLoadedExposureCount) * 0.35);
            double warmth = 1.0 + Math.max(0, hearts) * 0.02;
            return neglectedBoost * overexposureDamping * warmth;
        }
    }

    public record DeclineResult(boolean declinedCleanly, int standingPenalty, int heartsPenalty, String messageKey) {
    }

    private InvitationSelector() {
    }

    public static boolean isPermittedByPreferences(@Nullable PlayerQuestData prefs,
                                                   Candidate candidate,
                                                   long currentBusinessDay) {
        if (candidate == null) {
            return false;
        }
        if (prefs == null) {
            return true;
        }
        if (prefs.invitationQuietUntilDay() > 0L && currentBusinessDay < prefs.invitationQuietUntilDay()) {
            return false;
        }
        if (prefs.mutedInvitationCategories().contains(candidate.kind().category())
                || prefs.mutedInvitationCategories().contains(candidate.kind().serializedName())) {
            return false;
        }
        if (prefs.invitationCloseContactsOnly() && !candidate.closeContact()) {
            return false;
        }
        return true;
    }

    public static List<Candidate> rankCandidates(@Nullable PlayerQuestData prefs,
                                                 List<Candidate> candidates,
                                                 long currentBusinessDay) {
        return candidates.stream()
                .filter(c -> isPermittedByPreferences(prefs, c, currentBusinessDay))
                .sorted(Comparator.comparingDouble(Candidate::selectionScore).reversed())
                .toList();
    }

    /** Declining any social invitation is strictly non-punitive (0 standing loss, 0 heart loss). */
    public static DeclineResult declinePolitely(UUID npcUuid, InvitationKind kind) {
        return new DeclineResult(true, 0, 0, "mcaquests.social.invitation.declined_politely");
    }
}
