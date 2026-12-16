package dev.otectus.mcaquests.narrative.social;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Durable dated quest correspondence record (Runecraft §06): preserves original written text
 * across missed milestones while dynamically adapting actionable objectives to present-day follow-ups
 * and preventing duplicate gift claims on reread via {@link #itemsClaimed}.
 */
public final class LetterRecord {

    private final UUID letterId;
    private final UUID senderNpcUuid;
    private final String senderName;
    private final UUID recipientPlayerUuid;
    private final long writtenBusinessDay;
    private final String originPlace;
    private final long deliveryTick;
    private final String subject;
    private final String originalText;
    private final String relatedEventId;
    private final String milestoneTag;
    private final List<String> replyChoices = new ArrayList<>();
    private boolean read;
    private boolean itemsClaimed;
    private String dynamicFollowUpObjectiveKey;

    public LetterRecord(UUID letterId,
                        UUID senderNpcUuid,
                        String senderName,
                        UUID recipientPlayerUuid,
                        long writtenBusinessDay,
                        String originPlace,
                        long deliveryTick,
                        String subject,
                        String originalText,
                        String relatedEventId,
                        String milestoneTag,
                        List<String> replyChoices,
                        String initialObjectiveKey) {
        this.letterId = letterId;
        this.senderNpcUuid = senderNpcUuid;
        this.senderName = senderName == null ? "" : senderName;
        this.recipientPlayerUuid = recipientPlayerUuid;
        this.writtenBusinessDay = writtenBusinessDay;
        this.originPlace = originPlace == null ? "" : originPlace;
        this.deliveryTick = deliveryTick;
        this.subject = subject == null ? "" : subject;
        this.originalText = originalText == null ? "" : originalText;
        this.relatedEventId = relatedEventId == null ? "" : relatedEventId;
        this.milestoneTag = milestoneTag == null ? "" : milestoneTag;
        if (replyChoices != null) {
            this.replyChoices.addAll(replyChoices);
        }
        this.dynamicFollowUpObjectiveKey = initialObjectiveKey == null ? "" : initialObjectiveKey;
    }

    public UUID letterId() { return letterId; }
    public UUID senderNpcUuid() { return senderNpcUuid; }
    public String senderName() { return senderName; }
    public UUID recipientPlayerUuid() { return recipientPlayerUuid; }
    public long writtenBusinessDay() { return writtenBusinessDay; }
    public String originPlace() { return originPlace; }
    public long deliveryTick() { return deliveryTick; }
    public String subject() { return subject; }
    public String originalText() { return originalText; }
    public String relatedEventId() { return relatedEventId; }
    public String milestoneTag() { return milestoneTag; }
    public List<String> replyChoices() { return List.copyOf(replyChoices); }
    public boolean isRead() { return read; }
    public boolean itemsClaimed() { return itemsClaimed; }
    public String dynamicFollowUpObjectiveKey() { return dynamicFollowUpObjectiveKey; }

    /** Opens and converts the objective if the referenced milestone already occurred before reading. */
    public void openAndAdaptIfMilestonePassed(SetPassedChecker milestoneChecker, String postMilestoneFollowUpKey) {
        this.read = true;
        if (milestoneChecker != null && !milestoneTag.isBlank() && milestoneChecker.hasPassed(milestoneTag)) {
            if (postMilestoneFollowUpKey != null && !postMilestoneFollowUpKey.isBlank()) {
                this.dynamicFollowUpObjectiveKey = postMilestoneFollowUpKey;
            }
        }
    }

    /** Idempotent attached-gift claim guard preventing duplicate items on reread. */
    public boolean claimAttachedItemsOnce() {
        if (itemsClaimed) {
            return false;
        }
        itemsClaimed = true;
        return true;
    }

    @FunctionalInterface
    public interface SetPassedChecker {
        boolean hasPassed(String milestoneTag);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("letter_id", letterId);
        tag.putUUID("sender", senderNpcUuid);
        tag.putString("sender_name", senderName);
        tag.putUUID("recipient", recipientPlayerUuid);
        tag.putLong("written_day", writtenBusinessDay);
        tag.putString("origin_place", originPlace);
        tag.putLong("delivery_tick", deliveryTick);
        tag.putString("subject", subject);
        tag.putString("original_text", originalText);
        tag.putString("related_event", relatedEventId);
        tag.putString("milestone_tag", milestoneTag);
        tag.putBoolean("read", read);
        tag.putBoolean("items_claimed", itemsClaimed);
        tag.putString("followup_obj", dynamicFollowUpObjectiveKey);
        if (!replyChoices.isEmpty()) {
            ListTag rc = new ListTag();
            replyChoices.forEach(r -> rc.add(StringTag.valueOf(r)));
            tag.put("replies", rc);
        }
        return tag;
    }

    @Nullable
    public static LetterRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("letter_id")) return null;
        List<String> replies = new ArrayList<>();
        ListTag rc = tag.getList("replies", Tag.TAG_STRING);
        for (int i = 0; i < rc.size(); i++) replies.add(rc.getString(i));
        LetterRecord rec = new LetterRecord(
                tag.getUUID("letter_id"),
                tag.getUUID("sender"),
                tag.getString("sender_name"),
                tag.getUUID("recipient"),
                tag.getLong("written_day"),
                tag.getString("origin_place"),
                tag.getLong("delivery_tick"),
                tag.getString("subject"),
                tag.getString("original_text"),
                tag.getString("related_event"),
                tag.getString("milestone_tag"),
                replies,
                tag.getString("followup_obj"));
        rec.read = tag.getBoolean("read");
        rec.itemsClaimed = tag.getBoolean("items_claimed");
        return rec;
    }
}
