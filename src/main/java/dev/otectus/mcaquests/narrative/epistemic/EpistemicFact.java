package dev.otectus.mcaquests.narrative.epistemic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Provenance-tagged fact held in {@link EpistemicLedgerSavedData} (Runecraft §06).
 * Enforces single-origin deduplication via {@link #originEventId} and travel-time availability via
 * {@link #availableAfterTick}.
 */
public record EpistemicFact(
        UUID factId,
        String originEventId,
        EpistemicTier tier,
        @Nullable UUID sourceSpeakerId,
        String sourceSpeakerName,
        @Nullable UUID subjectPlayerId,
        String subjectPlayerName,
        String settlementId,
        long businessDay,
        long availableAfterTick,
        String messageKey,
        boolean publicNamed,
        String topicTag,
        Set<UUID> knownByNpcs,
        Set<String> knownBySettlements) {

    public EpistemicFact {
        originEventId = originEventId == null ? "" : originEventId;
        tier = tier == null ? EpistemicTier.PUBLIC_OUTCOME : tier;
        sourceSpeakerName = sourceSpeakerName == null ? "" : sourceSpeakerName;
        subjectPlayerName = subjectPlayerName == null ? "" : subjectPlayerName;
        settlementId = settlementId == null ? "" : settlementId;
        messageKey = messageKey == null ? "" : messageKey;
        topicTag = topicTag == null ? "" : topicTag;
        knownByNpcs = knownByNpcs == null ? new LinkedHashSet<>() : new LinkedHashSet<>(knownByNpcs);
        knownBySettlements = knownBySettlements == null ? new LinkedHashSet<>() : new LinkedHashSet<>(knownBySettlements);
    }

    public boolean isAvailableAt(long nowTick) {
        return nowTick >= availableAfterTick;
    }

    /** Formats speaker-safe summary respecting epistemic provenance (strangers never guess private player names). */
    public String renderSafeAttribution() {
        return switch (tier) {
            case DIRECT_WITNESS -> subjectPlayerName.isBlank() ? messageKey : messageKey + " (" + subjectPlayerName + ")";
            case ATTRIBUTED_RUMOR -> {
                String speaker = sourceSpeakerName.isBlank() ? "someone nearby" : sourceSpeakerName;
                yield speaker + ": " + messageKey;
            }
            case PUBLIC_OUTCOME -> publicNamed && !subjectPlayerName.isBlank()
                    ? messageKey + " (" + subjectPlayerName + ")"
                    : messageKey;
        };
    }

    /** Formats a localized, speaker-safe summary respecting epistemic provenance. */
    public Component renderSafeAttributionComponent() {
        Component core = messageKey.isBlank()
                ? Component.translatable("mcaquests.dialogue.narrative.unknown_inquiry")
                : Component.translatable(messageKey);
        return switch (tier) {
            case DIRECT_WITNESS -> subjectPlayerName.isBlank()
                    ? core
                    : Component.translatable("mcaquests.epistemic.attributed_subject", core, subjectPlayerName);
            case ATTRIBUTED_RUMOR -> {
                Component speaker = sourceSpeakerName.isBlank()
                        ? Component.translatable("mcaquests.epistemic.someone_nearby")
                        : Component.literal(sourceSpeakerName);
                yield Component.translatable("mcaquests.epistemic.rumor_attribution", speaker, core);
            }
            case PUBLIC_OUTCOME -> publicNamed && !subjectPlayerName.isBlank()
                    ? Component.translatable("mcaquests.epistemic.attributed_subject", core, subjectPlayerName)
                    : core;
        };
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("fact_id", factId);
        tag.putString("origin_event", originEventId);
        tag.putString("tier", tier.serializedName());
        if (sourceSpeakerId != null) tag.putUUID("source_speaker", sourceSpeakerId);
        if (!sourceSpeakerName.isEmpty()) tag.putString("source_name", sourceSpeakerName);
        if (subjectPlayerId != null) tag.putUUID("subject_player", subjectPlayerId);
        if (!subjectPlayerName.isEmpty()) tag.putString("subject_name", subjectPlayerName);
        tag.putString("settlement", settlementId);
        tag.putLong("business_day", businessDay);
        tag.putLong("available_after", availableAfterTick);
        tag.putString("message_key", messageKey);
        tag.putBoolean("public_named", publicNamed);
        if (!topicTag.isEmpty()) tag.putString("topic", topicTag);
        if (!knownByNpcs.isEmpty()) {
            ListTag nl = new ListTag();
            knownByNpcs.forEach(u -> nl.add(StringTag.valueOf(u.toString())));
            tag.put("npcs", nl);
        }
        if (!knownBySettlements.isEmpty()) {
            ListTag sl = new ListTag();
            knownBySettlements.forEach(s -> sl.add(StringTag.valueOf(s)));
            tag.put("settlements", sl);
        }
        return tag;
    }

    @Nullable
    public static EpistemicFact load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("fact_id")) {
            return null;
        }
        Set<UUID> npcs = new LinkedHashSet<>();
        ListTag nl = tag.getList("npcs", Tag.TAG_STRING);
        for (int i = 0; i < nl.size(); i++) {
            try { npcs.add(UUID.fromString(nl.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        Set<String> settlements = new LinkedHashSet<>();
        ListTag sl = tag.getList("settlements", Tag.TAG_STRING);
        for (int i = 0; i < sl.size(); i++) {
            settlements.add(sl.getString(i));
        }
        return new EpistemicFact(
                tag.getUUID("fact_id"),
                tag.getString("origin_event"),
                EpistemicTier.byName(tag.getString("tier")),
                tag.hasUUID("source_speaker") ? tag.getUUID("source_speaker") : null,
                tag.getString("source_name"),
                tag.hasUUID("subject_player") ? tag.getUUID("subject_player") : null,
                tag.getString("subject_name"),
                tag.getString("settlement"),
                tag.getLong("business_day"),
                tag.getLong("available_after"),
                tag.getString("message_key"),
                tag.getBoolean("public_named"),
                tag.getString("topic"),
                npcs,
                settlements);
    }
}
