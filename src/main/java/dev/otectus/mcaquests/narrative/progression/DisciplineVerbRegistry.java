package dev.otectus.mcaquests.narrative.progression;

import dev.otectus.mcaquests.narrative.epistemic.EpistemicLedgerSavedData;
import dev.otectus.mcaquests.narrative.epistemic.EpistemicTier;
import dev.otectus.mcaquests.narrative.npc.NpcMemoryEntry;
import dev.otectus.mcaquests.narrative.npc.NpcProfileSavedData;
import dev.otectus.mcaquests.state.PlayerQuestData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Non-combat career disciplines & interaction verbs (Runecraft §11).
 *
 * <p>7 disciplines, 13 named interaction verbs, non-punitive Medicine care visits & aftercare
 * referrals, Performance song attribution without claiming solo player authorship when NPCs act
 * alone, and zero boss/guild gates on learning or switching disciplines.
 */
public final class DisciplineVerbRegistry {

    public enum Discipline {
        DIPLOMACY("diplomacy"),
        COMMERCE("commerce"),
        SCHOLARSHIP("scholarship"),
        MEDICINE("medicine"),
        LEADERSHIP("leadership"),
        PERFORMANCE("performance"),
        CRAFTSMANSHIP("craftsmanship");

        private final String serializedName;

        Discipline(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    public enum InteractionVerb {
        PARLEY("parley", Discipline.DIPLOMACY),
        MEDIATE("mediate", Discipline.DIPLOMACY),
        GUARANTEE("guarantee", Discipline.DIPLOMACY),
        APPRAISE("appraise", Discipline.COMMERCE),
        UNDERWRITE("underwrite", Discipline.COMMERCE),
        DECIPHER("decipher", Discipline.SCHOLARSHIP),
        SURVEY("survey", Discipline.SCHOLARSHIP),
        DIAGNOSE("diagnose", Discipline.MEDICINE),
        PRESCRIBE("prescribe", Discipline.MEDICINE),
        DEPUTIZE("deputize", Discipline.LEADERSHIP),
        MUSTER("muster", Discipline.LEADERSHIP),
        PERFORM("perform", Discipline.PERFORMANCE),
        COMMISSION_WORK("commission_work", Discipline.CRAFTSMANSHIP);

        private final String id;
        private final Discipline discipline;

        InteractionVerb(String id, Discipline discipline) {
            this.id = id;
            this.discipline = discipline;
        }

        public String id() {
            return id;
        }

        public Discipline discipline() {
            return discipline;
        }

        public static Optional<InteractionVerb> byId(String raw) {
            if (raw == null || raw.isBlank()) return Optional.empty();
            for (InteractionVerb v : values()) {
                if (v.id.equalsIgnoreCase(raw)) return Optional.of(v);
            }
            return Optional.empty();
        }
    }

    public record MedicineCareOutcome(
            boolean careRecorded,
            boolean referralIssued,
            boolean zeroPunishmentApplied,
            int patientTrustDelta,
            String noteKey) {
    }

    private DisciplineVerbRegistry() {
    }

    public static List<InteractionVerb> verbsForDiscipline(Discipline discipline) {
        return Arrays.stream(InteractionVerb.values())
                .filter(v -> v.discipline() == discipline)
                .toList();
    }

    public static boolean isValidVerb(String verbId) {
        return InteractionVerb.byId(verbId).isPresent();
    }

    /**
     * Unlocks an interaction verb without boss or guild gates. Returns true when newly unlocked.
     */
    public static boolean unlockVerb(PlayerQuestData data, InteractionVerb verb) {
        if (data == null || verb == null) return false;
        boolean newly = data.unlockVerb(verb.id());
        if (newly) {
            data.addKnowledgeFlag("verb:" + verb.id());
        }
        return newly;
    }

    /**
     * Career pivot preserves all previously learned verbs across discipline changes.
     */
    public static void pivotCareerPreservingVerbs(PlayerQuestData data, Discipline newFocus) {
        if (data == null || newFocus == null) return;
        data.addKnowledgeFlag("focus:" + newFocus.serializedName());
        // Never removes data.unlockedVerbs().
    }

    public static boolean requiresBossOrGuildGate(InteractionVerb verb) {
        return false;
    }

    /**
     * Non-punitive medical care visit & aftercare referral (§11 Medicine).
     * Never fines, confiscates, or inflicts reputation penalties even when stabilization takes multiple visits.
     */
    public static MedicineCareOutcome recordMedicineCareVisit(
            @Nullable MinecraftServer server,
            @Nullable ServerPlayer healer,
            @Nullable UUID patientNpcId,
            @Nullable String referralTarget,
            long gameTime) {
        boolean hasReferral = referralTarget != null && !referralTarget.isBlank();
        if (server != null && patientNpcId != null) {
            var profile = NpcProfileSavedData.get(server).getOrCreate(patientNpcId);
            profile.recordMemory(new NpcMemoryEntry(
                    gameTime,
                    healer == null ? null : healer.getUUID(),
                    "medicine_care",
                    hasReferral ? 3 : 2,
                    hasReferral ? "mcaquests.medicine.care_with_referral" : "mcaquests.medicine.care_visit"));
            NpcProfileSavedData.get(server).markDirty();
        }
        return new MedicineCareOutcome(true, hasReferral, true, hasReferral ? 3 : 2,
                hasReferral ? "mcaquests.medicine.care_with_referral" : "mcaquests.medicine.care_visit");
    }

    /**
     * Publishes a regional performance song spreading town news with honest player attribution
     * (player omitted when NPCs performed/acted alone).
     */
    public static void recordRegionalSong(
            MinecraftServer server,
            String songId,
            String originSettlementId,
            @Nullable UUID originatorNpcId,
            @Nullable ServerPlayer player,
            boolean playerParticipated,
            long gameTime) {
        if (server == null || songId == null || songId.isBlank()) return;
        EpistemicLedgerSavedData.get(server).publishPublicOutcome(
                "song:" + songId,
                originSettlementId == null ? "" : originSettlementId,
                dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData.get(server).currentBusinessDay(),
                gameTime,
                playerParticipated ? "mcaquests.performance.song.player_named" : "mcaquests.performance.song.npc_only",
                playerParticipated,
                playerParticipated && player != null ? player.getUUID() : null,
                playerParticipated && player != null ? player.getGameProfile().getName() : "",
                "performance_song");
    }
}
