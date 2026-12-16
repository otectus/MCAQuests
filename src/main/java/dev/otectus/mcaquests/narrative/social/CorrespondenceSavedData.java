package dev.otectus.mcaquests.narrative.social;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent correspondence inbox and passed world-milestone tags (Runecraft §06).
 */
public final class CorrespondenceSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_correspondence";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<CorrespondenceSavedData> FACTORY =
            new SavedData.Factory<>(CorrespondenceSavedData::new, CorrespondenceSavedData::load, null);

    private final Map<UUID, LetterRecord> letters = new LinkedHashMap<>();
    private final Set<String> passedMilestones = new LinkedHashSet<>();

    public static CorrespondenceSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized void addLetter(LetterRecord letter) {
        if (letter != null) {
            letters.put(letter.letterId(), letter);
            setDirty();
        }
    }

    public synchronized void recordMilestonePassed(String milestoneTag) {
        if (milestoneTag != null && !milestoneTag.isBlank()) {
            passedMilestones.add(milestoneTag.trim());
            setDirty();
        }
    }

    public synchronized boolean isMilestonePassed(String milestoneTag) {
        return milestoneTag != null && passedMilestones.contains(milestoneTag.trim());
    }

    public synchronized Optional<LetterRecord> openLetter(UUID letterId, String postMilestoneFollowUpKey) {
        LetterRecord rec = letters.get(letterId);
        if (rec == null) {
            return Optional.empty();
        }
        rec.openAndAdaptIfMilestonePassed(this::isMilestonePassed, postMilestoneFollowUpKey);
        setDirty();
        return Optional.of(rec);
    }

    public synchronized boolean claimItemsOnce(UUID letterId) {
        LetterRecord rec = letters.get(letterId);
        if (rec == null) {
            return false;
        }
        boolean claimed = rec.claimAttachedItemsOnce();
        if (claimed) {
            setDirty();
        }
        return claimed;
    }

    public synchronized List<LetterRecord> lettersFor(UUID playerUuid) {
        List<LetterRecord> out = new ArrayList<>();
        for (LetterRecord r : letters.values()) {
            if (r.recipientPlayerUuid().equals(playerUuid)) {
                out.add(r);
            }
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        letters.values().forEach(l -> list.add(l.save()));
        tag.put("letters", list);
        ListTag ms = new ListTag();
        passedMilestones.forEach(s -> ms.add(net.minecraft.nbt.StringTag.valueOf(s)));
        tag.put("milestones", ms);
        return tag;
    }

    public static CorrespondenceSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static CorrespondenceSavedData load(CompoundTag tag) {
        CorrespondenceSavedData data = new CorrespondenceSavedData();
        ListTag list = tag.getList("letters", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            LetterRecord l = LetterRecord.load(list.getCompound(i));
            if (l != null) {
                data.letters.put(l.letterId(), l);
            }
        }
        ListTag ms = tag.getList("milestones", Tag.TAG_STRING);
        for (int i = 0; i < ms.size(); i++) {
            data.passedMilestones.add(ms.getString(i));
        }
        return data;
    }
}
