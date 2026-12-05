package dev.otectus.mcaquests.state;

import dev.otectus.mcaquests.quest.guidance.GuidanceMode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * What a player has chosen to be guided by (1.9.0): recommendations, one exact task, or nothing.
 *
 * <p>A focus names a quest by the accepted copy's instance id, so it cannot attach itself to a later
 * acceptance of the same quest from the same giver, or a project by its instance key, so two villages
 * restoring libraries are two selections. {@code objectiveKey} narrows it to one objective by the
 * objective's stable key; empty means "the next step within this task".
 *
 * <p>{@code questId} and {@code villagerUuid} are kept beside the instance because a selection migrated
 * from a pre-1.9.0 {@code tracked} entry has no instance yet: it matches by quest and giver once, and
 * is then bound to that copy's instance.
 *
 * @param projectKey the followed project's instance key, or empty when the focus is a quest
 */
public record GuidanceSelection(GuidanceMode mode, @Nullable ResourceLocation questId,
                                @Nullable UUID villagerUuid, @Nullable UUID instance,
                                String objectiveKey, String projectKey) {

    /** The version of the saved shape. */
    public static final int VERSION = 1;

    public static final GuidanceSelection AUTO =
            new GuidanceSelection(GuidanceMode.AUTO, null, null, null, "", "");
    public static final GuidanceSelection OFF =
            new GuidanceSelection(GuidanceMode.OFF, null, null, null, "", "");

    public GuidanceSelection {
        mode = mode == null ? GuidanceMode.AUTO : mode;
        objectiveKey = objectiveKey == null ? "" : objectiveKey;
        projectKey = projectKey == null ? "" : projectKey;
    }

    /** Follow this accepted copy, and this objective of it when {@code objectiveKey} is not empty. */
    public static GuidanceSelection quest(ActiveQuest quest, String objectiveKey) {
        return new GuidanceSelection(GuidanceMode.FOCUS, quest.questId(), quest.villagerUuid(),
                quest.instance(), objectiveKey, "");
    }

    /** A focus carried over from a pre-1.9.0 save, which recorded the quest and its giver only. */
    public static GuidanceSelection legacy(TrackedQuest tracked) {
        return new GuidanceSelection(GuidanceMode.FOCUS, tracked.questId(), tracked.villagerUuid(),
                null, "", "");
    }

    /** Follow this project instance. */
    public static GuidanceSelection project(String projectKey, String objectiveKey) {
        return new GuidanceSelection(GuidanceMode.FOCUS, null, null, null, objectiveKey, projectKey);
    }

    public boolean focusesQuest() {
        return mode == GuidanceMode.FOCUS && questId != null && villagerUuid != null;
    }

    public boolean focusesProject() {
        return mode == GuidanceMode.FOCUS && !projectKey.isEmpty();
    }

    /** Whether this selection is about {@code quest}. */
    public boolean matches(ActiveQuest quest) {
        if (!focusesQuest()) {
            return false;
        }
        if (instance != null) {
            return quest.isInstance(instance);
        }
        return quest.questId().equals(questId) && quest.villagerUuid().equals(villagerUuid);
    }

    /** The same selection with a different objective key. */
    public GuidanceSelection withObjective(String key) {
        return new GuidanceSelection(mode, questId, villagerUuid, instance, key, projectKey);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", VERSION);
        tag.putString("mode", mode.id());
        if (questId != null) {
            tag.putString("quest", questId.toString());
        }
        if (villagerUuid != null) {
            tag.putUUID("villager", villagerUuid);
        }
        if (instance != null) {
            tag.putUUID("instance", instance);
        }
        if (!objectiveKey.isEmpty()) {
            tag.putString("objective", objectiveKey);
        }
        if (!projectKey.isEmpty()) {
            tag.putString("project", projectKey);
        }
        return tag;
    }

    /**
     * Reads a saved selection, or empty when {@code tag} holds none or one this version cannot read.
     * A newer shape is not guessed at: the player falls back to recommendations rather than to a
     * focus on something misread.
     */
    public static Optional<GuidanceSelection> load(CompoundTag tag) {
        if (!tag.contains("mode") || tag.getInt("v") > VERSION) {
            return Optional.empty();
        }
        GuidanceMode mode = GuidanceMode.byId(tag.getString("mode"));
        ResourceLocation quest = tag.contains("quest") ? ResourceLocation.tryParse(tag.getString("quest")) : null;
        UUID villager = tag.hasUUID("villager") ? tag.getUUID("villager") : null;
        UUID instance = tag.hasUUID("instance") ? tag.getUUID("instance") : null;
        GuidanceSelection loaded = new GuidanceSelection(mode, quest, villager, instance,
                tag.getString("objective"), tag.getString("project"));
        if (mode == GuidanceMode.FOCUS && !loaded.focusesQuest() && !loaded.focusesProject()) {
            return Optional.of(AUTO); // a focus on nothing is not a focus
        }
        return Optional.of(loaded);
    }
}
