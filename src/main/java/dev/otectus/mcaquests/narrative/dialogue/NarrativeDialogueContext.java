package dev.otectus.mcaquests.narrative.dialogue;

import dev.otectus.mcaquests.narrative.circumstance.Circumstance;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Snapshot of who is speaking, what settlement/circumstance is being discussed, and how much
 * that speaker plausibly knows.
 */
public record NarrativeDialogueContext(
        UUID speakerNpcUuid,
        String speakerName,
        String speakerRole,
        @Nullable ResourceLocation speakerProfession,
        String settlementName,
        @Nullable Circumstance circumstance,
        KnowledgeScope knowledgeScope,
        String tone,
        int heartsWithPlayer,
        boolean hasPriorHistoryWithPlayer) {

    public static NarrativeDialogueContext forCircumstance(UUID npcUuid,
                                                           String npcName,
                                                           @Nullable ResourceLocation profession,
                                                           String settlementName,
                                                           @Nullable Circumstance circumstance,
                                                           KnowledgeScope scope,
                                                           int hearts,
                                                           boolean priorHistory) {
        String role = deriveRole(profession);
        String tone = deriveTone(circumstance, hearts);
        return new NarrativeDialogueContext(
                npcUuid,
                npcName == null ? "" : npcName,
                role,
                profession,
                settlementName == null ? "" : settlementName,
                circumstance,
                scope == null ? KnowledgeScope.UNKNOWN : scope,
                tone,
                hearts,
                priorHistory);
    }

    public static String deriveRole(@Nullable ResourceLocation profession) {
        if (profession == null) {
            return "resident";
        }
        String p = profession.getPath();
        if (p.contains("guard") || p.contains("archer") || p.contains("knight")) return "guard";
        if (p.contains("smith") || p.contains("armorer") || p.contains("weaponsmith") || p.contains("toolsmith")) {
            return "artisan";
        }
        if (p.contains("farmer") || p.contains("butcher") || p.contains("shepherd")) return "producer";
        if (p.contains("merchant") || p.contains("trader") || p.contains("cartographer")) return "merchant";
        if (p.contains("cleric") || p.contains("priest")) return "clergy";
        if (p.contains("librarian") || p.contains("scholar")) return "scholar";
        return "resident";
    }

    public static String deriveTone(@Nullable Circumstance c, int hearts) {
        if (c != null && c.urgency() >= 70) {
            return "urgent";
        }
        if (c != null && c.severity() >= 60) {
            return "concerned";
        }
        if (hearts >= 60) {
            return "warm";
        }
        if (hearts < 0) {
            return "guarded";
        }
        return "neutral";
    }
}
