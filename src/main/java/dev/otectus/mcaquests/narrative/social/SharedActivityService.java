package dev.otectus.mcaquests.narrative.social;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side shared-activity encounter coordinator (Runecraft §06).
 *
 * <p>Supports shared meals, fishing, wildlife tracking (with weather turn-back choice), cooking with
 * local ingredient substitutions (recording whose variant the recipe note remembers), tavern rounds
 * with named introductions, chess/dice rivalries, and festival music. Confines rewards strictly to
 * the encounter and reschedules gracefully on missed starts, obstructed tables, disconnects, or skipped nights.
 */
public final class SharedActivityService {

    public enum Status {
        SCHEDULED("scheduled"),
        ACTIVE("active"),
        RESCHEDULED("rescheduled"),
        COMPLETED("completed"),
        TURNED_BACK_SAFELY("turned_back_safely");

        private final String serializedName;

        Status(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() { return serializedName; }

        public static Status byName(String raw) {
            for (Status s : values()) {
                if (s.serializedName.equalsIgnoreCase(raw)) return s;
            }
            return SCHEDULED;
        }
    }

    public static final class ActivitySession {
        private final UUID sessionId;
        private final InvitationKind kind;
        private final UUID hostNpcUuid;
        private final UUID playerUuid;
        private long scheduledDay;
        private Status status;
        private String localSubstitutionNote = "";
        private String variantAuthorName = "";
        private final Set<String> namedIntroductions = new LinkedHashSet<>();
        private boolean rewardsGranted;
        private int rescheduleCount;

        public ActivitySession(UUID sessionId, InvitationKind kind, UUID hostNpcUuid,
                               UUID playerUuid, long scheduledDay) {
            this.sessionId = sessionId;
            this.kind = kind;
            this.hostNpcUuid = hostNpcUuid;
            this.playerUuid = playerUuid;
            this.scheduledDay = scheduledDay;
            this.status = Status.SCHEDULED;
        }

        public UUID sessionId() { return sessionId; }
        public InvitationKind kind() { return kind; }
        public UUID hostNpcUuid() { return hostNpcUuid; }
        public UUID playerUuid() { return playerUuid; }
        public long scheduledDay() { return scheduledDay; }
        public Status status() { return status; }
        public String localSubstitutionNote() { return localSubstitutionNote; }
        public String variantAuthorName() { return variantAuthorName; }
        public Set<String> namedIntroductions() { return Set.copyOf(namedIntroductions); }
        public boolean rewardsGranted() { return rewardsGranted; }
        public int rescheduleCount() { return rescheduleCount; }

        public void recordLocalRecipeVariant(String ingredientUsed, String authorName) {
            this.localSubstitutionNote = ingredientUsed == null ? "" : ingredientUsed;
            this.variantAuthorName = authorName == null ? "" : authorName;
        }

        public void addIntroduction(String npcName) {
            if (npcName != null && !npcName.isBlank()) {
                namedIntroductions.add(npcName.trim());
            }
        }

        /** Handles missed start, obstructed table, disconnect, or skipped night without penalty. */
        public void rescheduleGracefully(long nextBusinessDay, String reason) {
            this.scheduledDay = Math.max(this.scheduledDay + 1L, nextBusinessDay);
            this.status = Status.RESCHEDULED;
            this.rescheduleCount++;
        }

        /** Weather turn-back choice on outdoor activities preserves safety &amp; grants modest encounter bond once. */
        public boolean turnBackForWeather() {
            this.status = Status.TURNED_BACK_SAFELY;
            if (!rewardsGranted) {
                rewardsGranted = true;
                return true;
            }
            return false;
        }

        /** Completes encounter strictly once (material/bond reward confined to encounter itself). */
        public boolean completeEncounterOnce() {
            this.status = Status.COMPLETED;
            if (!rewardsGranted) {
                rewardsGranted = true;
                return true;
            }
            return false;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", sessionId);
            tag.putString("kind", kind.serializedName());
            tag.putUUID("npc", hostNpcUuid);
            tag.putUUID("player", playerUuid);
            tag.putLong("day", scheduledDay);
            tag.putString("status", status.serializedName());
            if (!localSubstitutionNote.isEmpty()) tag.putString("sub_note", localSubstitutionNote);
            if (!variantAuthorName.isEmpty()) tag.putString("variant_author", variantAuthorName);
            tag.putBoolean("rewarded", rewardsGranted);
            tag.putInt("reschedules", rescheduleCount);
            if (!namedIntroductions.isEmpty()) {
                ListTag list = new ListTag();
                namedIntroductions.forEach(s -> list.add(StringTag.valueOf(s)));
                tag.put("intros", list);
            }
            return tag;
        }

        @Nullable
        public static ActivitySession load(CompoundTag tag) {
            if (tag == null || !tag.hasUUID("id")) return null;
            ActivitySession s = new ActivitySession(
                    tag.getUUID("id"),
                    InvitationKind.byName(tag.getString("kind")),
                    tag.getUUID("npc"),
                    tag.getUUID("player"),
                    tag.getLong("day"));
            s.status = Status.byName(tag.getString("status"));
            s.localSubstitutionNote = tag.getString("sub_note");
            s.variantAuthorName = tag.getString("variant_author");
            s.rewardsGranted = tag.getBoolean("rewarded");
            s.rescheduleCount = tag.getInt("reschedules");
            ListTag list = tag.getList("intros", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) s.namedIntroductions.add(list.getString(i));
            return s;
        }
    }

    private final Map<UUID, ActivitySession> sessions = new LinkedHashMap<>();

    public ActivitySession schedule(InvitationKind kind, UUID npcUuid, UUID playerUuid, long day) {
        ActivitySession s = new ActivitySession(UUID.randomUUID(), kind, npcUuid, playerUuid, day);
        sessions.put(s.sessionId(), s);
        return s;
    }

    public ActivitySession get(UUID id) {
        return sessions.get(id);
    }
}
