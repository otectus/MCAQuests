package dev.otectus.mcaquests.narrative.profession;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Heirloom identity &amp; 5-stage lifecycle ledger ({@code mcaquests_heirlooms}, Runecraft §09).
 *
 * <p>Only commissioned heirloom/artifact works get a tracked {@code artifactUuid}; ordinary batch
 * commodities stay stack-compatible with zero per-item bloat. Supports:
 * <ul>
 *   <li>Five lifecycle stages: {@link LifecycleStage#COMMISSION}, {@link LifecycleStage#SERVICE},
 *       {@link LifecycleStage#REPAIR} (preserving original maker identity), {@link LifecycleStage#INHERITANCE},
 *       and {@link LifecycleStage#REDISCOVERY};</li>
 *   <li>Anti-copy spoofing: copied stacks or stacks flagged {@code Reproduction} resolve as
 *       reproductions and are denied original-artifact rewards/hand-ins;</li>
 *   <li>Recycle retirement: melting in a forge or recycling in an alembic retires the physical token
 *       while preserving town commemorative memory.</li>
 * </ul>
 */
public final class HeirloomLedgerSavedData extends SavedData {

    public static final String DATA_NAME = McaQuests.MOD_ID + "_heirlooms";
    public static final SavedData.Factory<HeirloomLedgerSavedData> FACTORY =
            new SavedData.Factory<>(HeirloomLedgerSavedData::new, HeirloomLedgerSavedData::load, null);
    private static final int MAX_RECORDS = 1024;
    private static final int MAX_STAGES_PER_HEIRLOOM = 16;

    public enum LifecycleStage {
        COMMISSION("commission"),
        SERVICE("service"),
        REPAIR("repair"),
        INHERITANCE("inheritance"),
        REDISCOVERY("rediscovery");

        private final String serializedName;

        LifecycleStage(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static LifecycleStage byName(String name) {
            for (LifecycleStage s : values()) {
                if (s.serializedName.equalsIgnoreCase(name)) return s;
            }
            return SERVICE;
        }
    }

    public record StageEntry(
            LifecycleStage stage,
            long gameTime,
            @Nullable UUID actorUuid,
            String actorName,
            OptionalInt settlementId,
            String noteKey) {

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putString("stage", stage.serializedName());
            nbt.putLong("time", gameTime);
            if (actorUuid != null) nbt.putUUID("actor_uuid", actorUuid);
            nbt.putString("actor_name", actorName == null ? "" : actorName);
            if (settlementId.isPresent()) nbt.putInt("settlement_id", settlementId.getAsInt());
            nbt.putString("note", noteKey == null ? "" : noteKey);
            return nbt;
        }

        public static StageEntry load(CompoundTag nbt) {
            return new StageEntry(
                    LifecycleStage.byName(nbt.getString("stage")),
                    nbt.getLong("time"),
                    nbt.hasUUID("actor_uuid") ? nbt.getUUID("actor_uuid") : null,
                    nbt.getString("actor_name"),
                    nbt.contains("settlement_id", Tag.TAG_INT)
                            ? OptionalInt.of(nbt.getInt("settlement_id"))
                            : OptionalInt.empty(),
                    nbt.getString("note"));
        }
    }

    public static final class HeirloomRecord {
        private final UUID artifactUuid;
        private final String itemId;
        @Nullable private final UUID originalMakerUuid;
        private final String originalMakerName;
        private final List<String> inscriptionLines = new ArrayList<>();
        private final List<StageEntry> stages = new ArrayList<>();
        private String authenticCopyToken;
        private boolean retired;
        private String retireReasonKey = "";
        private long retiredAtTick = 0L;

        public HeirloomRecord(UUID artifactUuid, String itemId,
                              @Nullable UUID originalMakerUuid, String originalMakerName,
                              String authenticCopyToken) {
            this.artifactUuid = artifactUuid;
            this.itemId = itemId;
            this.originalMakerUuid = originalMakerUuid;
            this.originalMakerName = originalMakerName == null ? "" : originalMakerName;
            this.authenticCopyToken = authenticCopyToken == null ? "" : authenticCopyToken;
        }

        public UUID artifactUuid() { return artifactUuid; }
        public String itemId() { return itemId; }
        @Nullable public UUID originalMakerUuid() { return originalMakerUuid; }
        public String originalMakerName() { return originalMakerName; }
        public List<String> inscriptionLines() { return Collections.unmodifiableList(inscriptionLines); }
        public List<StageEntry> stages() { return Collections.unmodifiableList(stages); }
        public String authenticCopyToken() { return authenticCopyToken; }
        public boolean isRetired() { return retired; }
        public String retireReasonKey() { return retireReasonKey; }
        public long retiredAtTick() { return retiredAtTick; }

        public void appendStage(StageEntry entry) {
            if (entry == null) return;
            stages.add(entry);
            while (stages.size() > MAX_STAGES_PER_HEIRLOOM) {
                stages.remove(1); // Keep initial COMMISSION entry while trimming intermediate noise.
            }
        }

        public CompoundTag save() {
            CompoundTag nbt = new CompoundTag();
            nbt.putUUID("artifact_uuid", artifactUuid);
            nbt.putString("item_id", itemId);
            if (originalMakerUuid != null) nbt.putUUID("maker_uuid", originalMakerUuid);
            nbt.putString("maker_name", originalMakerName);
            nbt.putString("copy_token", authenticCopyToken);
            nbt.putBoolean("retired", retired);
            nbt.putString("retire_reason", retireReasonKey);
            nbt.putLong("retired_at", retiredAtTick);
            ListTag ins = new ListTag();
            for (String line : inscriptionLines) ins.add(StringTag.valueOf(line));
            nbt.put("inscriptions", ins);
            ListTag st = new ListTag();
            for (StageEntry e : stages) st.add(e.save());
            nbt.put("stages", st);
            return nbt;
        }

        public static HeirloomRecord load(CompoundTag nbt) {
            HeirloomRecord r = new HeirloomRecord(
                    nbt.getUUID("artifact_uuid"),
                    nbt.getString("item_id"),
                    nbt.hasUUID("maker_uuid") ? nbt.getUUID("maker_uuid") : null,
                    nbt.getString("maker_name"),
                    nbt.getString("copy_token"));
            r.retired = nbt.getBoolean("retired");
            r.retireReasonKey = nbt.getString("retire_reason");
            r.retiredAtTick = nbt.getLong("retired_at");
            ListTag ins = nbt.getList("inscriptions", Tag.TAG_STRING);
            for (int i = 0; i < ins.size(); i++) r.inscriptionLines.add(ins.getString(i));
            ListTag st = nbt.getList("stages", Tag.TAG_COMPOUND);
            for (int i = 0; i < st.size(); i++) r.stages.add(StageEntry.load(st.getCompound(i)));
            return r;
        }
    }

    private final Map<UUID, HeirloomRecord> records = new LinkedHashMap<>();

    public HeirloomLedgerSavedData() {
    }

    public static HeirloomLedgerSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public synchronized HeirloomRecord registerCommission(
            ItemStack stack,
            @Nullable UUID makerUuid,
            @Nullable String makerName,
            OptionalInt settlementId,
            long now,
            List<String> inscriptions) {
        UUID artifactId = UUID.randomUUID();
        String copyToken = UUID.randomUUID().toString();
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putUUID("ArtifactUuid", artifactId);
            tag.putString("AuthenticCopyToken", copyToken);
            tag.remove("Reproduction");
            if (makerUuid != null) tag.putUUID("MakerUUID", makerUuid);
            if (makerName != null && !makerName.isBlank()) tag.putString("MakerName", makerName);
            if (inscriptions != null && !inscriptions.isEmpty()) {
                ListTag list = new ListTag();
                for (int i = 0; i < Math.min(3, inscriptions.size()); i++) {
                    list.add(StringTag.valueOf(inscriptions.get(i)));
                }
                tag.put("Inscriptions", list);
            }
        });

        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String itemId = key == null ? "minecraft:air" : key.toString();
        if (records.size() >= MAX_RECORDS) {
            records.entrySet().stream()
                    .filter(e -> e.getValue().isRetired())
                    .findFirst()
                    .map(Map.Entry::getKey)
                    .ifPresent(records::remove);
        }
        HeirloomRecord rec = new HeirloomRecord(artifactId, itemId, makerUuid,
                makerName == null ? "" : makerName, copyToken);
        if (inscriptions != null) {
            for (int i = 0; i < Math.min(3, inscriptions.size()); i++) {
                rec.inscriptionLines.add(inscriptions.get(i));
            }
        }
        rec.appendStage(new StageEntry(LifecycleStage.COMMISSION, now, makerUuid,
                makerName == null ? "" : makerName, settlementId, "mcaquests.heirloom.stage.commission"));
        records.put(artifactId, rec);
        setDirty();
        return rec;
    }

    public synchronized Optional<HeirloomRecord> get(UUID artifactUuid) {
        return Optional.ofNullable(records.get(artifactUuid));
    }

    /** Makers and repairers are not necessarily the owners of commissioned property. */
    public synchronized List<UUID> propertyOf(UUID owner) {
        List<UUID> result = new ArrayList<>();
        for (var record : records.values()) {
            if (record.isRetired()) continue;
            var stages = record.stages();
            for (int i = stages.size() - 1; i >= 0; --i) {
                var stage = stages.get(i);
                if (stage.stage() == LifecycleStage.INHERITANCE || "mcaquests.heirloom.stage.custody".equals(stage.noteKey())) {
                    if (owner.equals(stage.actorUuid())) result.add(record.artifactUuid());
                    break;
                }
            }
        }
        return result;
    }

    public synchronized boolean recordRepair(UUID artifactUuid, @Nullable UUID repairerUuid,
                                             String repairerName, OptionalInt settlementId, long now) {
        HeirloomRecord rec = records.get(artifactUuid);
        if (rec == null || rec.isRetired()) {
            return false;
        }
        // Repair preserves originalMakerUuid/originalMakerName untouched on the record.
        rec.appendStage(new StageEntry(LifecycleStage.REPAIR, now, repairerUuid,
                repairerName == null ? "" : repairerName, settlementId, "mcaquests.heirloom.stage.repair"));
        setDirty();
        return true;
    }

    public synchronized boolean recordStage(UUID artifactUuid, LifecycleStage stage,
                                            @Nullable UUID actorUuid, String actorName,
                                            OptionalInt settlementId, long now, String noteKey) {
        HeirloomRecord rec = records.get(artifactUuid);
        if (rec == null || (rec.isRetired() && stage != LifecycleStage.REDISCOVERY)) {
            return false;
        }
        rec.appendStage(new StageEntry(stage, now, actorUuid,
                actorName == null ? "" : actorName, settlementId, noteKey));
        setDirty();
        return true;
    }

    /**
     * Retires a physical heirloom when melted in a Forge or recycled in an Alembic, while
     * keeping the record and its history intact for town commemoration.
     */
    public synchronized boolean retireOnRecycle(UUID artifactUuid, String reasonKey, long now) {
        HeirloomRecord rec = records.get(artifactUuid);
        if (rec == null || rec.isRetired()) {
            return false;
        }
        rec.retired = true;
        rec.retireReasonKey = reasonKey == null ? "recycled" : reasonKey;
        rec.retiredAtTick = now;
        rec.authenticCopyToken = "";
        setDirty();
        return true;
    }

    /**
     * Evaluates an ItemStack for anti-copy spoofing: stacks without unique {@code ArtifactUuid},
     * stacked heirloom copies (count &gt; 1), mismatched copy tokens, retired IDs, or explicit
     * {@code Reproduction} flags are treated as non-authentic reproductions.
     */
    public synchronized boolean verifyGenuineArtifact(ItemStack stack, boolean markCopyAsReproduction) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = cd != null ? cd.copyTag() : null;
        if (tag == null || !tag.hasUUID("ArtifactUuid")) {
            return false;
        }
        if (tag.getBoolean("Reproduction") || tag.getBoolean("isReproduction")) {
            return false;
        }
        UUID artifactId = tag.getUUID("ArtifactUuid");
        HeirloomRecord rec = records.get(artifactId);
        if (rec == null || rec.isRetired() || !rec.itemId().equals(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
            if (markCopyAsReproduction) markReproduction(stack);
            return false;
        }
        // Duplicated/stacked heirloom check: a genuine one-of-a-kind heirloom cannot arrive in a stack of >1,
        // nor carry a rotated/invalid token.
        String token = tag.getString("AuthenticCopyToken");
        if (stack.getCount() > 1 || (!rec.authenticCopyToken.isEmpty() && !rec.authenticCopyToken.equals(token))) {
            if (markCopyAsReproduction) markReproduction(stack);
            return false;
        }
        return true;
    }

    /** Consumes the single-hand-in token on original delivery while optionally rotating copy protection. */
    public synchronized boolean claimGenuineHandIn(ItemStack stack) {
        if (!verifyGenuineArtifact(stack, true)) {
            return false;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = cd != null ? cd.copyTag() : null;
        if (tag == null || !tag.hasUUID("ArtifactUuid")) {
            return false;
        }
        UUID artifactId = tag.getUUID("ArtifactUuid");
        HeirloomRecord rec = records.get(artifactId);
        if (rec == null) return false;
        String nextToken = UUID.randomUUID().toString();
        rec.authenticCopyToken = nextToken;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putString("AuthenticCopyToken", nextToken));
        setDirty();
        return true;
    }

    public static void markReproduction(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putBoolean("Reproduction", true);
            tag.putBoolean("mcaquests_reproduction", true);
            tag.remove("AuthenticCopyToken");
        });
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (HeirloomRecord r : records.values()) {
            list.add(r.save());
        }
        tag.put("records", list);
        return tag;
    }

    public static HeirloomLedgerSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static HeirloomLedgerSavedData load(CompoundTag tag) {
        HeirloomLedgerSavedData data = new HeirloomLedgerSavedData();
        ListTag list = tag.getList("records", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            HeirloomRecord r = HeirloomRecord.load(list.getCompound(i));
            data.records.put(r.artifactUuid(), r);
        }
        return data;
    }
}
