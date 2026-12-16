package dev.otectus.mcaquests.narrative.social;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Ambition-driven peaceful NPC retirement and proprietorship continuity ("The Last Shift at the Lantern",
 * Runecraft §06). Transfers establishment proprietorship and menu specialty while keeping the retiree
 * visitable even when material rewards are zero.
 */
public final class NpcRetirementService extends SavedData {

    public static final String DATA_NAME = "mcaquests_npc_retirements";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<NpcRetirementService> FACTORY =
            new SavedData.Factory<>(NpcRetirementService::new, NpcRetirementService::load, null);

    public record RetirementRecord(
            String establishmentId,
            UUID retireeUuid,
            String retireeName,
            UUID successorUuid,
            String successorName,
            String previousSpecialty,
            String newSpecialty,
            long retiredBusinessDay,
            boolean retireeVisitable) {

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("establishment", establishmentId);
            tag.putUUID("retiree", retireeUuid);
            tag.putString("retiree_name", retireeName);
            tag.putUUID("successor", successorUuid);
            tag.putString("successor_name", successorName);
            tag.putString("prev_spec", previousSpecialty);
            tag.putString("new_spec", newSpecialty);
            tag.putLong("day", retiredBusinessDay);
            tag.putBoolean("visitable", retireeVisitable);
            return tag;
        }

        @Nullable
        public static RetirementRecord load(CompoundTag tag) {
            if (tag == null || !tag.contains("establishment", Tag.TAG_STRING) || !tag.hasUUID("retiree")) {
                return null;
            }
            return new RetirementRecord(
                    tag.getString("establishment"),
                    tag.getUUID("retiree"),
                    tag.getString("retiree_name"),
                    tag.getUUID("successor"),
                    tag.getString("successor_name"),
                    tag.getString("prev_spec"),
                    tag.getString("new_spec"),
                    tag.getLong("day"),
                    !tag.contains("visitable") || tag.getBoolean("visitable"));
        }
    }

    private final Map<String, RetirementRecord> records = new LinkedHashMap<>();

    public static NpcRetirementService get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized RetirementRecord executePeacefulRetirement(
            String establishmentId,
            UUID retireeUuid,
            String retireeName,
            UUID successorUuid,
            String successorName,
            String previousSpecialty,
            String newSpecialty,
            long businessDay) {
        RetirementRecord rec = new RetirementRecord(
                establishmentId, retireeUuid, retireeName,
                successorUuid, successorName,
                previousSpecialty, newSpecialty,
                businessDay, true);
        records.put(establishmentId, rec);
        setDirty();
        return rec;
    }

    public synchronized Optional<RetirementRecord> forEstablishment(String establishmentId) {
        return Optional.ofNullable(records.get(establishmentId));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        records.values().forEach(r -> list.add(r.save()));
        tag.put("retirements", list);
        return tag;
    }

    public static NpcRetirementService load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static NpcRetirementService load(CompoundTag tag) {
        NpcRetirementService svc = new NpcRetirementService();
        ListTag list = tag.getList("retirements", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            RetirementRecord rec = RetirementRecord.load(list.getCompound(i));
            if (rec != null) {
                svc.records.put(rec.establishmentId(), rec);
            }
        }
        return svc;
    }
}
