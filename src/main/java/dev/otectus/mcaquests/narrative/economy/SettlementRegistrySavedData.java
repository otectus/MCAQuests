package dev.otectus.mcaquests.narrative.economy;

import dev.otectus.mcaquests.api.integration.SettlementIdentityRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Durable settlement identity registry resolving MCA villages, Kingdoms settlements, and Townstead
 * districts across renames, hamlet merges, and minor anchor shifts (Runecraft §04 / §16).
 *
 * <p>Never infers ownership from display names; genuinely ambiguous claims are quarantined for
 * {@code /mcaquests repair claims}.
 */
public final class SettlementRegistrySavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_settlements";
    public static final int SCHEMA_VERSION = 1;
    public static final SavedData.Factory<SettlementRegistrySavedData> FACTORY =
            new SavedData.Factory<>(SettlementRegistrySavedData::new, SettlementRegistrySavedData::load, null);

    public record QuarantinedClaim(String claimId, String rawKey, String reason,
                                   ResourceLocation dimension, long recordedTick) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", claimId);
            tag.putString("raw", rawKey);
            tag.putString("reason", reason);
            tag.putString("dim", dimension.toString());
            tag.putLong("tick", recordedTick);
            return tag;
        }

        @Nullable
        public static QuarantinedClaim load(CompoundTag tag) {
            if (tag == null || !tag.contains("id", Tag.TAG_STRING)) {
                return null;
            }
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dim"));
            return new QuarantinedClaim(
                    tag.getString("id"),
                    tag.getString("raw"),
                    tag.getString("reason"),
                    dim == null ? ResourceLocation.withDefaultNamespace("overworld") : dim,
                    tag.getLong("tick"));
        }
    }

    private final Map<String, SettlementIdentityRef> canonicalRefs = new LinkedHashMap<>();
    private final Map<String, String> aliasToCanonical = new LinkedHashMap<>();
    private final Map<String, QuarantinedClaim> quarantinedClaims = new LinkedHashMap<>();

    public static SettlementRegistrySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Resolves or creates a canonical settlement reference. A center shift within {@code 24} blocks in the
     * same dimension updates the anchor in place rather than creating a duplicate settlement entry.
     */
    public synchronized SettlementIdentityRef resolveOrRegister(ResourceLocation dimension,
                                                                OptionalInt localVillageId,
                                                                @Nullable String externalKey,
                                                                @Nullable BlockPos anchorPos,
                                                                int radius) {
        if (externalKey != null && !externalKey.isBlank()) {
            String mapped = aliasToCanonical.get(externalKey);
            if (mapped != null && canonicalRefs.containsKey(mapped)) {
                return refreshAnchor(canonicalRefs.get(mapped), anchorPos, radius);
            }
        }
        if (localVillageId.isPresent()) {
            String vidKey = dimension + "|" + localVillageId.getAsInt();
            String mapped = aliasToCanonical.get(vidKey);
            if (mapped != null && canonicalRefs.containsKey(mapped)) {
                return refreshAnchor(canonicalRefs.get(mapped), anchorPos, radius);
            }
        }
        if (anchorPos != null) {
            for (SettlementIdentityRef existing : canonicalRefs.values()) {
                if (localVillageId.isEmpty() && existing.localVillageId().isPresent()) continue;
                if (localVillageId.isPresent() && existing.localVillageId().isPresent()
                        && !localVillageId.equals(existing.localVillageId())) continue;
                if (existing.dimension().equals(dimension) && existing.anchorPos() != null
                        && existing.anchorPos().distSqr(anchorPos) <= 24.0D * 24.0D) {
                    Set<String> newAliases = new LinkedHashSet<>(existing.aliases());
                    if (externalKey != null && !externalKey.isBlank()) {
                        newAliases.add(externalKey);
                        aliasToCanonical.put(externalKey, existing.canonicalId());
                    }
                    if (localVillageId.isPresent()) {
                        String vidKey = dimension + "|" + localVillageId.getAsInt();
                        newAliases.add(vidKey);
                        aliasToCanonical.put(vidKey, existing.canonicalId());
                    }
                    SettlementIdentityRef updated = new SettlementIdentityRef(
                            existing.canonicalId(), newAliases, dimension,
                            localVillageId.isPresent() ? localVillageId : existing.localVillageId(),
                            anchorPos, Math.max(radius, existing.extentRadius()));
                    canonicalRefs.put(updated.canonicalId(), updated);
                    setDirty();
                    return updated;
                }
            }
        }
        String canonicalId = externalKey != null && !externalKey.isBlank()
                ? externalKey
                : (localVillageId.isPresent() ? dimension + "|" + localVillageId.getAsInt() : dimension + "|anchor:" + anchorPos);
        Set<String> aliases = new LinkedHashSet<>();
        aliases.add(canonicalId);
        if (externalKey != null && !externalKey.isBlank()) aliases.add(externalKey);
        if (localVillageId.isPresent()) aliases.add(dimension + "|" + localVillageId.getAsInt());
        SettlementIdentityRef created = new SettlementIdentityRef(canonicalId, aliases, dimension, localVillageId, anchorPos, radius);
        canonicalRefs.put(canonicalId, created);
        aliases.forEach(a -> aliasToCanonical.put(a, canonicalId));
        setDirty();
        return created;
    }

    /** Merges {@code absorbedAliasOrCanonical} into {@code targetCanonicalId}, preserving earned titles and order links. */
    public synchronized boolean mergeSettlements(String targetCanonicalId, String absorbedAliasOrCanonical) {
        String target = aliasToCanonical.getOrDefault(targetCanonicalId, targetCanonicalId);
        SettlementIdentityRef targetRef = canonicalRefs.get(target);
        if (targetRef == null || absorbedAliasOrCanonical == null || absorbedAliasOrCanonical.isBlank()) {
            return false;
        }
        String absorbed = aliasToCanonical.getOrDefault(absorbedAliasOrCanonical, absorbedAliasOrCanonical);
        if (target.equals(absorbed)) {
            return true;
        }
        Set<String> mergedAliases = new LinkedHashSet<>(targetRef.aliases());
        mergedAliases.add(absorbedAliasOrCanonical);
        mergedAliases.add(absorbed);
        SettlementIdentityRef oldRef = canonicalRefs.remove(absorbed);
        if (oldRef != null) {
            mergedAliases.addAll(oldRef.aliases());
        }
        SettlementIdentityRef updated = new SettlementIdentityRef(
                targetRef.canonicalId(), mergedAliases, targetRef.dimension(),
                targetRef.localVillageId(), targetRef.anchorPos(), targetRef.extentRadius());
        canonicalRefs.put(target, updated);
        mergedAliases.forEach(a -> aliasToCanonical.put(a, target));
        setDirty();
        return true;
    }

    public synchronized Optional<SettlementIdentityRef> resolve(String idOrAlias) {
        if (idOrAlias == null || idOrAlias.isBlank()) {
            return Optional.empty();
        }
        String canonical = aliasToCanonical.getOrDefault(idOrAlias, idOrAlias);
        return Optional.ofNullable(canonicalRefs.get(canonical));
    }

    public synchronized void quarantineAmbiguousClaim(String claimId, String rawKey, String reason,
                                                     ResourceLocation dimension, long tick) {
        if (claimId != null && !claimId.isBlank()) {
            quarantinedClaims.put(claimId, new QuarantinedClaim(claimId, rawKey, reason, dimension, tick));
            setDirty();
        }
    }

    public synchronized boolean resolveQuarantinedClaim(String claimId, String targetCanonicalId) {
        QuarantinedClaim claim = quarantinedClaims.get(claimId);
        if (claim == null || !canonicalRefs.containsKey(aliasToCanonical.getOrDefault(targetCanonicalId, targetCanonicalId))) {
            return false;
        }
        String target = aliasToCanonical.getOrDefault(targetCanonicalId, targetCanonicalId);
        SettlementIdentityRef ref = canonicalRefs.get(target);
        Set<String> aliases = new LinkedHashSet<>(ref.aliases());
        aliases.add(claim.rawKey());
        canonicalRefs.put(target, new SettlementIdentityRef(
                ref.canonicalId(), aliases, ref.dimension(), ref.localVillageId(), ref.anchorPos(), ref.extentRadius()));
        aliasToCanonical.put(claim.rawKey(), target);
        quarantinedClaims.remove(claimId);
        setDirty();
        return true;
    }

    public synchronized List<QuarantinedClaim> quarantinedClaims() {
        return new ArrayList<>(quarantinedClaims.values());
    }

    public synchronized List<SettlementIdentityRef> allSettlements() {
        return new ArrayList<>(canonicalRefs.values());
    }

    private SettlementIdentityRef refreshAnchor(SettlementIdentityRef ref, @Nullable BlockPos anchorPos, int radius) {
        if (anchorPos == null || (ref.anchorPos() != null && ref.anchorPos().equals(anchorPos) && ref.extentRadius() >= radius)) {
            return ref;
        }
        SettlementIdentityRef updated = new SettlementIdentityRef(
                ref.canonicalId(), ref.aliases(), ref.dimension(), ref.localVillageId(),
                anchorPos, Math.max(radius, ref.extentRadius()));
        canonicalRefs.put(updated.canonicalId(), updated);
        setDirty();
        return updated;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag refs = new ListTag();
        canonicalRefs.values().forEach(r -> refs.add(r.save()));
        tag.put("settlements", refs);
        ListTag q = new ListTag();
        quarantinedClaims.values().forEach(c -> q.add(c.save()));
        tag.put("quarantined_claims", q);
        return tag;
    }

    public static SettlementRegistrySavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static SettlementRegistrySavedData load(CompoundTag tag) {
        SettlementRegistrySavedData data = new SettlementRegistrySavedData();
        ListTag refs = tag.getList("settlements", Tag.TAG_COMPOUND);
        for (int i = 0; i < refs.size(); i++) {
            SettlementIdentityRef ref = SettlementIdentityRef.load(refs.getCompound(i));
            if (ref != null) {
                data.canonicalRefs.put(ref.canonicalId(), ref);
                data.aliasToCanonical.put(ref.canonicalId(), ref.canonicalId());
                ref.aliases().forEach(a -> data.aliasToCanonical.put(a, ref.canonicalId()));
            }
        }
        ListTag q = tag.getList("quarantined_claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < q.size(); i++) {
            QuarantinedClaim claim = QuarantinedClaim.load(q.getCompound(i));
            if (claim != null) {
                data.quarantinedClaims.put(claim.claimId(), claim);
            }
        }
        return data;
    }
}
