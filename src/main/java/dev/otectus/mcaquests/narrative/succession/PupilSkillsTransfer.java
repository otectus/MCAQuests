package dev.otectus.mcaquests.narrative.succession;

import dev.otectus.mcaquests.narrative.npc.NpcMemoryEntry;
import dev.otectus.mcaquests.narrative.npc.NpcProfileSavedData;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Pathway 4 of 4: transmits craft techniques, field notes, and discipline mentorship to pupils
 * without transferring town office or personal inheritance property.
 */
public final class PupilSkillsTransfer {

    public record SkillTransferOutcome(
            boolean transferred,
            @Nullable UUID mentorUuid,
            @Nullable UUID pupilUuid,
            List<String> transmittedNoteKeys) {
    }

    private PupilSkillsTransfer() {
    }

    public static SkillTransferOutcome passTechniquesToPupil(
            @Nullable MinecraftServer server,
            @Nullable UUID mentorUuid,
            @Nullable UUID pupilUuid,
            List<String> taughtTechniqueKeys,
            long nowTick) {
        List<String> keys = taughtTechniqueKeys == null ? List.of() : List.copyOf(taughtTechniqueKeys);
        if (pupilUuid == null || keys.isEmpty()) {
            return new SkillTransferOutcome(false, mentorUuid, pupilUuid, List.of());
        }
        if (server != null) {
            var profile = NpcProfileSavedData.get(server).getOrCreate(pupilUuid);
            for (String k : keys) {
                profile.recordMemory(new NpcMemoryEntry(nowTick, null, "pupil_skill:" + k, 2,
                        "mcaquests.succession.pupil_skill." + k));
            }
            NpcProfileSavedData.get(server).markDirty();
        }
        return new SkillTransferOutcome(true, mentorUuid, pupilUuid, keys);
    }
}
