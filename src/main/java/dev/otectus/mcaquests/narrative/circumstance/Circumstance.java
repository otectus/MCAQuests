package dev.otectus.mcaquests.narrative.circumstance;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent server-authoritative representation of an ongoing situation or development in the world.
 * Exists independently of any single player quest; multiple opportunities and quests may bind to it.
 */
public final class Circumstance {

    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_METADATA_ENTRIES = 64;
    private static final int MAX_ASSOCIATIONS = 128;

    private final UUID id;
    private final ResourceLocation typeId;
    private final CircumstanceCategory category;
    private CircumstanceProvenance provenance;
    private final CircumstanceScope scope;
    private final ResourceLocation dimension;
    private final OptionalInt settlementId;
    @Nullable
    private UUID externalSettlementUuid;
    @Nullable
    private ResourceLocation factionId;
    @Nullable
    private BlockPos anchorPos;

    private final Set<UUID> affectedNpcs = new LinkedHashSet<>();
    private final Map<ResourceLocation, Integer> involvedResources = new LinkedHashMap<>();

    private int severity;
    private int urgency;
    private int stage;
    private int progress;

    private final long createdTick;
    private long updatedTick;
    private long expiresTick;

    private CircumstanceStatus status;
    @Nullable
    private UUID parentCircumstanceId;
    private final Set<UUID> relatedCircumstanceIds = new LinkedHashSet<>();
    private final Set<UUID> associatedOpportunityIds = new LinkedHashSet<>();
    private final Set<String> potentialConsequences = new LinkedHashSet<>();
    private final Map<String, String> metadata = new LinkedHashMap<>();

    private String sourceModId;
    private String externalKey;
    private String resolvedOutcome = "";
    private int revision = 1;

    public Circumstance(UUID id,
                        ResourceLocation typeId,
                        CircumstanceCategory category,
                        CircumstanceProvenance provenance,
                        CircumstanceScope scope,
                        ResourceLocation dimension,
                        OptionalInt settlementId,
                        int severity,
                        int urgency,
                        long createdTick,
                        long expiresTick,
                        String sourceModId,
                        String externalKey) {
        this.id = id;
        this.typeId = typeId;
        this.category = category;
        this.provenance = provenance;
        this.scope = scope;
        this.dimension = dimension;
        this.settlementId = settlementId;
        this.severity = clamp(severity, 0, 100);
        this.urgency = clamp(urgency, 0, 100);
        this.stage = 1;
        this.progress = 0;
        this.createdTick = createdTick;
        this.updatedTick = createdTick;
        this.expiresTick = expiresTick;
        this.status = CircumstanceStatus.ACTIVE;
        this.sourceModId = sourceModId == null ? "" : sourceModId;
        this.externalKey = externalKey == null ? "" : externalKey;
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    public UUID id() { return id; }
    public ResourceLocation typeId() { return typeId; }
    public CircumstanceCategory category() { return category; }
    public CircumstanceProvenance provenance() { return provenance; }
    public CircumstanceScope scope() { return scope; }
    public ResourceLocation dimension() { return dimension; }
    public OptionalInt settlementId() { return settlementId; }
    public Optional<UUID> externalSettlementUuid() { return Optional.ofNullable(externalSettlementUuid); }
    public Optional<ResourceLocation> factionId() { return Optional.ofNullable(factionId); }
    @Nullable public BlockPos anchorPos() { return anchorPos; }
    public Set<UUID> affectedNpcs() { return Collections.unmodifiableSet(affectedNpcs); }
    public Map<ResourceLocation, Integer> involvedResources() { return Collections.unmodifiableMap(involvedResources); }
    public int severity() { return severity; }
    public int urgency() { return urgency; }
    public int stage() { return stage; }
    public int progress() { return progress; }
    public long createdTick() { return createdTick; }
    public long updatedTick() { return updatedTick; }
    public long expiresTick() { return expiresTick; }
    public CircumstanceStatus status() { return status; }
    public Optional<UUID> parentCircumstanceId() { return Optional.ofNullable(parentCircumstanceId); }
    public Set<UUID> relatedCircumstanceIds() { return Collections.unmodifiableSet(relatedCircumstanceIds); }
    public Set<UUID> associatedOpportunityIds() { return Collections.unmodifiableSet(associatedOpportunityIds); }
    public Set<String> potentialConsequences() { return Collections.unmodifiableSet(potentialConsequences); }
    public Map<String, String> metadata() { return Collections.unmodifiableMap(metadata); }
    public String sourceModId() { return sourceModId; }
    public String externalKey() { return externalKey; }
    public String resolvedOutcome() { return resolvedOutcome; }
    public int revision() { return revision; }

    public boolean isLive() { return status.isLive(); }
    public boolean isExpiredAt(long now) { return expiresTick > 0L && now >= expiresTick; }

    public String scopeKey() {
        return switch (scope) {
            case WORLD -> "world";
            case DIMENSION -> "dim:" + dimension;
            case SETTLEMENT -> settlementId.isPresent()
                    ? "settlement:" + dimension + "|" + settlementId.getAsInt()
                    : (externalSettlementUuid != null ? "ext_settlement:" + externalSettlementUuid : "dim:" + dimension);
            case FACTION -> "faction:" + (factionId != null ? factionId : dimension);
            case FAMILY -> "family:" + metadata.getOrDefault("family_root", id.toString());
            case NPC -> affectedNpcs.isEmpty() ? "npc:" + id : "npc:" + affectedNpcs.iterator().next();
            case REGION -> anchorPos != null ? "region:" + dimension + "@" + (anchorPos.getX() >> 6) + "," + (anchorPos.getZ() >> 6)
                    : "dim:" + dimension;
        };
    }

    public void setExternalSettlementUuid(@Nullable UUID uuid) {
        this.externalSettlementUuid = uuid;
        touchRevision();
    }

    public void setFactionId(@Nullable ResourceLocation factionId) {
        this.factionId = factionId;
        touchRevision();
    }

    public void setAnchorPos(@Nullable BlockPos pos) {
        this.anchorPos = pos == null ? null : pos.immutable();
        touchRevision();
    }

    public void setProvenance(CircumstanceProvenance provenance) {
        if (provenance != null && provenance != this.provenance) {
            this.provenance = provenance;
            touchRevision();
        }
    }

    public void addAffectedNpc(UUID npcUuid) {
        if (npcUuid != null && affectedNpcs.size() < MAX_ASSOCIATIONS && affectedNpcs.add(npcUuid)) {
            touchRevision();
        }
    }

    public void addResource(ResourceLocation itemOrResourceId, int amount) {
        if (itemOrResourceId != null && involvedResources.size() < MAX_ASSOCIATIONS) {
            involvedResources.merge(itemOrResourceId, amount, Integer::sum);
            touchRevision();
        }
    }

    public void setParentCircumstance(@Nullable UUID parentId) {
        this.parentCircumstanceId = parentId;
        touchRevision();
    }

    public void addRelatedCircumstance(UUID relatedId) {
        if (relatedId != null && !relatedId.equals(id) && relatedCircumstanceIds.size() < MAX_ASSOCIATIONS
                && relatedCircumstanceIds.add(relatedId)) {
            touchRevision();
        }
    }

    public void addOpportunityId(UUID oppId) {
        if (oppId != null && associatedOpportunityIds.size() < MAX_ASSOCIATIONS
                && associatedOpportunityIds.add(oppId)) {
            touchRevision();
        }
    }

    public void addPotentialConsequence(String tag) {
        if (tag != null && !tag.isBlank() && potentialConsequences.size() < MAX_METADATA_ENTRIES
                && potentialConsequences.add(tag)) {
            touchRevision();
        }
    }

    public void putMetadata(String key, String value) {
        if (key == null || key.isBlank() || value == null) {
            return;
        }
        if (metadata.containsKey(key) || metadata.size() < MAX_METADATA_ENTRIES) {
            metadata.put(key, value.length() <= 256 ? value : value.substring(0, 256));
            touchRevision();
        }
    }

    public void setSourceModId(String sourceModId) {
        this.sourceModId = sourceModId == null ? "" : sourceModId;
        touchRevision();
    }

    public void applyDelta(int progressDelta, int severityDelta, int urgencyDelta, long now) {
        this.progress = clamp(this.progress + progressDelta, 0, 100);
        this.severity = clamp(this.severity + severityDelta, 0, 100);
        this.urgency = clamp(this.urgency + urgencyDelta, 0, 100);
        this.updatedTick = Math.max(this.updatedTick, now);
        if (this.status == CircumstanceStatus.EMERGING && this.severity >= 20) {
            this.status = CircumstanceStatus.ACTIVE;
        }
        if (this.progress >= 65 && this.status.isLive() && this.status != CircumstanceStatus.RESOLVING) {
            this.status = CircumstanceStatus.RESOLVING;
        }
        touchRevision();
    }

    public void setStage(int stage, long now) {
        this.stage = Math.max(1, stage);
        this.updatedTick = Math.max(this.updatedTick, now);
        touchRevision();
    }

    public void setStatus(CircumstanceStatus status, long now) {
        if (status != null) {
            this.status = status;
            this.updatedTick = Math.max(this.updatedTick, now);
            touchRevision();
        }
    }

    public void extendExpiration(long newExpiresTick, long now) {
        this.expiresTick = newExpiresTick;
        this.updatedTick = Math.max(this.updatedTick, now);
        touchRevision();
    }

    public void markTerminal(CircumstanceStatus terminalStatus, String outcome, long now) {
        this.status = terminalStatus;
        this.resolvedOutcome = outcome == null ? "" : outcome;
        this.updatedTick = Math.max(this.updatedTick, now);
        touchRevision();
    }

    private void touchRevision() {
        revision++;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema_version", SCHEMA_VERSION);
        tag.putUUID("id", id);
        tag.putString("type", typeId.toString());
        tag.putString("category", category.serializedName());
        tag.putString("provenance", provenance.serializedName());
        tag.putString("scope", scope.serializedName());
        tag.putString("dimension", dimension.toString());
        settlementId.ifPresent(v -> tag.putInt("settlement_id", v));
        if (externalSettlementUuid != null) tag.putUUID("external_settlement", externalSettlementUuid);
        if (factionId != null) tag.putString("faction_id", factionId.toString());
        if (anchorPos != null) {
            tag.putInt("ax", anchorPos.getX());
            tag.putInt("ay", anchorPos.getY());
            tag.putInt("az", anchorPos.getZ());
        }
        if (!affectedNpcs.isEmpty()) {
            ListTag npcs = new ListTag();
            affectedNpcs.forEach(u -> npcs.add(StringTag.valueOf(u.toString())));
            tag.put("npcs", npcs);
        }
        if (!involvedResources.isEmpty()) {
            CompoundTag res = new CompoundTag();
            involvedResources.forEach((k, v) -> res.putInt(k.toString(), v));
            tag.put("resources", res);
        }
        tag.putInt("severity", severity);
        tag.putInt("urgency", urgency);
        tag.putInt("stage", stage);
        tag.putInt("progress", progress);
        tag.putLong("created", createdTick);
        tag.putLong("updated", updatedTick);
        tag.putLong("expires", expiresTick);
        tag.putString("status", status.serializedName());
        if (parentCircumstanceId != null) tag.putUUID("parent", parentCircumstanceId);
        if (!relatedCircumstanceIds.isEmpty()) {
            ListTag rel = new ListTag();
            relatedCircumstanceIds.forEach(u -> rel.add(StringTag.valueOf(u.toString())));
            tag.put("related", rel);
        }
        if (!associatedOpportunityIds.isEmpty()) {
            ListTag opps = new ListTag();
            associatedOpportunityIds.forEach(u -> opps.add(StringTag.valueOf(u.toString())));
            tag.put("opportunities", opps);
        }
        if (!potentialConsequences.isEmpty()) {
            ListTag cons = new ListTag();
            potentialConsequences.forEach(c -> cons.add(StringTag.valueOf(c)));
            tag.put("consequences", cons);
        }
        if (!metadata.isEmpty()) {
            CompoundTag meta = new CompoundTag();
            metadata.forEach(meta::putString);
            tag.put("meta", meta);
        }
        if (!sourceModId.isEmpty()) tag.putString("source_mod", sourceModId);
        if (!externalKey.isEmpty()) tag.putString("external_key", externalKey);
        if (!resolvedOutcome.isEmpty()) tag.putString("outcome", resolvedOutcome);
        tag.putInt("revision", revision);
        return tag;
    }

    public static Circumstance load(CompoundTag tag) {
        UUID id = tag.getUUID("id");
        ResourceLocation typeId = ResourceLocation.parse(tag.getString("type"));
        CircumstanceCategory category = parseEnum(CircumstanceCategory.values(),
                tag.getString("category"), CircumstanceCategory.CUSTOM, CircumstanceCategory::serializedName);
        CircumstanceProvenance provenance = parseEnum(CircumstanceProvenance.values(),
                tag.getString("provenance"), CircumstanceProvenance.GENERATED_NARRATIVE, CircumstanceProvenance::serializedName);
        CircumstanceScope scope = parseEnum(CircumstanceScope.values(),
                tag.getString("scope"), CircumstanceScope.SETTLEMENT, CircumstanceScope::serializedName);
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null) {
            dim = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        }
        OptionalInt sid = tag.contains("settlement_id", Tag.TAG_INT)
                ? OptionalInt.of(tag.getInt("settlement_id")) : OptionalInt.empty();
        Circumstance c = new Circumstance(
                id, typeId, category, provenance, scope, dim, sid,
                tag.getInt("severity"), tag.getInt("urgency"),
                tag.getLong("created"), tag.getLong("expires"),
                tag.getString("source_mod"), tag.getString("external_key"));
        c.updatedTick = tag.getLong("updated");
        c.stage = Math.max(1, tag.getInt("stage"));
        c.progress = clamp(tag.getInt("progress"), 0, 100);
        c.status = parseEnum(CircumstanceStatus.values(), tag.getString("status"),
                CircumstanceStatus.ACTIVE, CircumstanceStatus::serializedName);
        if (tag.hasUUID("external_settlement")) c.externalSettlementUuid = tag.getUUID("external_settlement");
        if (tag.contains("faction_id")) c.factionId = ResourceLocation.tryParse(tag.getString("faction_id"));
        if (tag.contains("ax", Tag.TAG_INT)) {
            c.anchorPos = new BlockPos(tag.getInt("ax"), tag.getInt("ay"), tag.getInt("az"));
        }
        readUuidList(tag.getList("npcs", Tag.TAG_STRING), c.affectedNpcs);
        if (tag.contains("resources", Tag.TAG_COMPOUND)) {
            CompoundTag res = tag.getCompound("resources");
            for (String key : res.getAllKeys()) {
                ResourceLocation rl = ResourceLocation.tryParse(key);
                if (rl != null) c.involvedResources.put(rl, res.getInt(key));
            }
        }
        if (tag.hasUUID("parent")) c.parentCircumstanceId = tag.getUUID("parent");
        readUuidList(tag.getList("related", Tag.TAG_STRING), c.relatedCircumstanceIds);
        readUuidList(tag.getList("opportunities", Tag.TAG_STRING), c.associatedOpportunityIds);
        ListTag cons = tag.getList("consequences", Tag.TAG_STRING);
        for (int i = 0; i < cons.size(); i++) c.potentialConsequences.add(cons.getString(i));
        if (tag.contains("meta", Tag.TAG_COMPOUND)) {
            CompoundTag meta = tag.getCompound("meta");
            for (String key : meta.getAllKeys()) c.metadata.put(key, meta.getString(key));
        }
        c.resolvedOutcome = tag.getString("outcome");
        c.revision = Math.max(1, tag.getInt("revision"));
        return c;
    }

    private static void readUuidList(ListTag list, Set<UUID> target) {
        for (int i = 0; i < list.size(); i++) {
            try {
                target.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private static <E extends Enum<E>> E parseEnum(E[] values, String raw, E fallback,
                                                    java.util.function.Function<E, String> nameFn) {
        for (E v : values) {
            if (nameFn.apply(v).equalsIgnoreCase(raw)) {
                return v;
            }
        }
        return fallback;
    }
}
