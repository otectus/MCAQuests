package dev.otectus.mcaquests.narrative.justice;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Jurisdiction-validated persistent jail cell resolver (Runecraft §08 / §15):
 * prevents spawning duplicate jail structures beside detainees and blocks endless login detention loops.
 */
public final class JurisdictionJailResolver {

    public record JailCellBinding(
            String jurisdictionId,
            ResourceLocation dimension,
            BlockPos cellPos,
            int structureCount) {

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("jurisdiction", jurisdictionId);
            tag.putString("dimension", dimension.toString());
            tag.putInt("x", cellPos.getX());
            tag.putInt("y", cellPos.getY());
            tag.putInt("z", cellPos.getZ());
            tag.putInt("structures", structureCount);
            return tag;
        }

        @Nullable
        public static JailCellBinding load(CompoundTag tag) {
            if (tag == null || !tag.contains("jurisdiction", Tag.TAG_STRING)) return null;
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
            return new JailCellBinding(
                    tag.getString("jurisdiction"),
                    dim == null ? ResourceLocation.withDefaultNamespace("overworld") : dim,
                    new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")),
                    Math.max(1, tag.getInt("structures")));
        }
    }

    public record DetentionEntry(UUID detaineeUuid, String jurisdictionId, UUID caseId,
                                 long servedUntilTick, boolean released) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("detainee", detaineeUuid);
            tag.putString("jurisdiction", jurisdictionId);
            tag.putUUID("case_id", caseId);
            tag.putLong("until", servedUntilTick);
            tag.putBoolean("released", released);
            return tag;
        }

        @Nullable
        public static DetentionEntry load(CompoundTag tag) {
            if (tag == null || !tag.hasUUID("detainee") || !tag.hasUUID("case_id")) return null;
            return new DetentionEntry(
                    tag.getUUID("detainee"),
                    tag.getString("jurisdiction"),
                    tag.getUUID("case_id"),
                    tag.getLong("until"),
                    tag.getBoolean("released"));
        }
    }

    private final Map<String, JailCellBinding> cellsByJurisdiction = new LinkedHashMap<>();
    private final Map<UUID, DetentionEntry> activeDetentions = new LinkedHashMap<>();

    /**
     * Resolves the single authoritative jail cell for {@code jurisdictionId}. Never generates a second
     * duplicate jail structure once a valid cell exists for that jurisdiction.
     */
    public JailCellBinding resolveOrBindCell(String jurisdictionId, ResourceLocation dimension, BlockPos candidatePos) {
        JailCellBinding existing = cellsByJurisdiction.get(jurisdictionId);
        if (existing != null) {
            return existing;
        }
        JailCellBinding created = new JailCellBinding(jurisdictionId, dimension,
                candidatePos == null ? BlockPos.ZERO : candidatePos, 1);
        cellsByJurisdiction.put(jurisdictionId, created);
        return created;
    }

    public boolean detain(UUID detaineeUuid, String jurisdictionId, UUID caseId, long servedUntilTick) {
        DetentionEntry cur = activeDetentions.get(detaineeUuid);
        if (cur != null && cur.released() && cur.caseId().equals(caseId)) {
            return false; // Already released for this case — block endless login detention loop!
        }
        activeDetentions.put(detaineeUuid, new DetentionEntry(detaineeUuid, jurisdictionId, caseId, servedUntilTick, false));
        return true;
    }

    public boolean releaseDetainee(UUID detaineeUuid, UUID caseId) {
        DetentionEntry cur = activeDetentions.get(detaineeUuid);
        if (cur == null || !cur.caseId().equals(caseId) || cur.released()) {
            return false;
        }
        activeDetentions.put(detaineeUuid, new DetentionEntry(
                cur.detaineeUuid(), cur.jurisdictionId(), cur.caseId(), cur.servedUntilTick(), true));
        return true;
    }

    public Optional<DetentionEntry> detentionOf(UUID detaineeUuid) {
        return Optional.ofNullable(activeDetentions.get(detaineeUuid));
    }

    public int totalJailStructuresFor(String jurisdictionId) {
        JailCellBinding b = cellsByJurisdiction.get(jurisdictionId);
        return b == null ? 0 : b.structureCount();
    }

    public void saveInto(CompoundTag root) {
        ListTag cells = new ListTag();
        cellsByJurisdiction.values().forEach(c -> cells.add(c.save()));
        root.put("jail_cells", cells);

        ListTag det = new ListTag();
        activeDetentions.values().forEach(d -> det.add(d.save()));
        root.put("detentions", det);
    }

    public void loadFrom(CompoundTag root) {
        cellsByJurisdiction.clear();
        activeDetentions.clear();
        ListTag cells = root.getList("jail_cells", Tag.TAG_COMPOUND);
        for (int i = 0; i < cells.size(); i++) {
            JailCellBinding b = JailCellBinding.load(cells.getCompound(i));
            if (b != null) cellsByJurisdiction.put(b.jurisdictionId(), b);
        }
        ListTag det = root.getList("detentions", Tag.TAG_COMPOUND);
        for (int i = 0; i < det.size(); i++) {
            DetentionEntry d = DetentionEntry.load(det.getCompound(i));
            if (d != null) activeDetentions.put(d.detaineeUuid(), d);
        }
    }
}
