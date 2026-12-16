package dev.otectus.mcaquests.narrative.epistemic;

import dev.otectus.mcaquests.api.economy.DeliverySettledReceipt;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Persistent epistemic knowledge ledger enforcing 3-tier provenance, single-origin rumor
 * deduplication, and travel-time-gated news propagation across settlements (Runecraft §06 / §08).
 */
public final class EpistemicLedgerSavedData extends SavedData {

    public static final String DATA_NAME = "mcaquests_epistemic_ledger";
    public static final int SCHEMA_VERSION = 1;
    private static final int MAX_FACTS = 1024;
    public static final SavedData.Factory<EpistemicLedgerSavedData> FACTORY =
            new SavedData.Factory<>(EpistemicLedgerSavedData::new, EpistemicLedgerSavedData::load, null);

    private final List<EpistemicFact> facts = new ArrayList<>();
    private final Map<String, EpistemicFact> dedupedByOriginAndTier = new LinkedHashMap<>();

    public static EpistemicLedgerSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Emits a DIRECT_WITNESS memory strictly to the direct receiver / present eyewitnesses
     * from a single-owner {@link DeliverySettledReceipt}.
     */
    public synchronized EpistemicFact recordDirectWitness(
            DeliverySettledReceipt receipt,
            UUID witnessNpcId,
            String witnessNpcName,
            @Nullable UUID subjectPlayerId,
            String subjectPlayerName,
            String messageKey,
            long nowTick) {
        String key = receipt.eventId() + "|direct|" + witnessNpcId;
        EpistemicFact existing = dedupedByOriginAndTier.get(key);
        if (existing != null) {
            return existing;
        }
        Set<UUID> npcs = new LinkedHashSet<>();
        npcs.add(witnessNpcId);
        EpistemicFact fact = new EpistemicFact(
                UUID.randomUUID(),
                receipt.eventId(),
                EpistemicTier.DIRECT_WITNESS,
                witnessNpcId,
                witnessNpcName,
                subjectPlayerId,
                subjectPlayerName,
                receipt.settlementId(),
                receipt.businessDay(),
                nowTick,
                messageKey,
                true,
                "witness_delivery",
                npcs,
                Set.of());
        addFact(key, fact);
        return fact;
    }

    /**
     * Propagates an ATTRIBUTED_RUMOR strictly after a contact speaks with or receives dispatch notes
     * from the witness. Single-origin deduplication guarantees multiple tellings of the same
     * {@code originEventId} remain one attributed account per listener.
     */
    public synchronized Optional<EpistemicFact> propagateAttributedRumor(
            String originEventId,
            UUID sourceSpeakerId,
            String sourceSpeakerName,
            UUID listenerNpcId,
            @Nullable UUID subjectPlayerId,
            String subjectPlayerName,
            String settlementId,
            long businessDay,
            long nowTick,
            String messageKey) {
        if (originEventId == null || originEventId.isBlank() || listenerNpcId == null) {
            return Optional.empty();
        }
        String dedupeKey = originEventId + "|rumor|" + listenerNpcId;
        EpistemicFact existing = dedupedByOriginAndTier.get(dedupeKey);
        if (existing != null) {
            return Optional.of(existing);
        }
        Set<UUID> npcs = new LinkedHashSet<>();
        npcs.add(listenerNpcId);
        EpistemicFact rumor = new EpistemicFact(
                UUID.randomUUID(),
                originEventId,
                EpistemicTier.ATTRIBUTED_RUMOR,
                sourceSpeakerId,
                sourceSpeakerName,
                subjectPlayerId,
                subjectPlayerName,
                settlementId,
                businessDay,
                nowTick,
                messageKey,
                true,
                "attributed_rumor",
                npcs,
                Set.of());
        addFact(dedupeKey, rumor);
        return Optional.of(rumor);
    }

    /**
     * Publishes a PUBLIC_OUTCOME (omitting private player names unless {@code publicNamed}) that becomes
     * legible at {@code targetSettlementId} ONLY once {@code availableAfterTick} is reached.
     */
    public synchronized EpistemicFact publishPublicOutcome(
            String originEventId,
            String targetSettlementId,
            long businessDay,
            long availableAfterTick,
            String messageKey,
            boolean publicNamed,
            @Nullable UUID subjectPlayerId,
            String subjectPlayerName,
            String topicTag) {
        String key = originEventId + "|public|" + targetSettlementId;
        EpistemicFact existing = dedupedByOriginAndTier.get(key);
        if (existing != null) {
            return existing;
        }
        Set<String> settlements = new LinkedHashSet<>();
        settlements.add(targetSettlementId);
        EpistemicFact pub = new EpistemicFact(
                UUID.randomUUID(),
                originEventId,
                EpistemicTier.PUBLIC_OUTCOME,
                null,
                "",
                publicNamed ? subjectPlayerId : null,
                publicNamed ? subjectPlayerName : "",
                targetSettlementId,
                businessDay,
                availableAfterTick,
                messageKey,
                publicNamed,
                topicTag,
                Set.of(),
                settlements);
        addFact(key, pub);
        return pub;
    }

    /** Returns strictly what {@code npcUuid} in {@code settlementId} can plausibly know at {@code nowTick}. */
    public synchronized List<EpistemicFact> queryKnownBySpeaker(UUID npcUuid, String settlementId, long nowTick) {
        List<EpistemicFact> out = new ArrayList<>();
        Set<String> seenOrigins = new LinkedHashSet<>();
        for (int i = facts.size() - 1; i >= 0; i--) {
            EpistemicFact f = facts.get(i);
            if (!f.isAvailableAt(nowTick)) {
                continue;
            }
            boolean speakerKnows = (npcUuid != null && f.knownByNpcs().contains(npcUuid))
                    || (f.tier() == EpistemicTier.PUBLIC_OUTCOME && settlementId != null
                    && !settlementId.isBlank() && f.knownBySettlements().contains(settlementId));
            if (speakerKnows && seenOrigins.add(f.originEventId() + ":" + f.tier().serializedName())) {
                out.add(f);
            }
        }
        return out;
    }

    public synchronized int countRumorAccountsForOrigin(String originEventId, UUID listenerNpcId) {
        int count = 0;
        for (EpistemicFact f : facts) {
            if (f.originEventId().equals(originEventId)
                    && f.tier() == EpistemicTier.ATTRIBUTED_RUMOR
                    && f.knownByNpcs().contains(listenerNpcId)) {
                count++;
            }
        }
        return count;
    }

    public synchronized boolean hasOrigin(String originEventId) {
        if (originEventId == null || originEventId.isBlank()) {
            return false;
        }
        for (EpistemicFact f : facts) {
            if (originEventId.equals(f.originEventId())) {
                return true;
            }
        }
        return false;
    }

    private void addFact(String dedupeKey, EpistemicFact fact) {
        dedupedByOriginAndTier.put(dedupeKey, fact);
        facts.add(fact);
        while (facts.size() > MAX_FACTS) {
            facts.remove(0);
        }
        setDirty();
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    public synchronized CompoundTag save(CompoundTag tag) {
        tag.putInt("schema_version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        facts.forEach(f -> list.add(f.save()));
        tag.put("facts", list);
        return tag;
    }

    public static EpistemicLedgerSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        return load(tag);
    }

    public static EpistemicLedgerSavedData load(CompoundTag tag) {
        EpistemicLedgerSavedData data = new EpistemicLedgerSavedData();
        ListTag list = tag.getList("facts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            EpistemicFact f = EpistemicFact.load(list.getCompound(i));
            if (f != null) {
                data.facts.add(f);
                if (f.tier() == EpistemicTier.PUBLIC_OUTCOME) {
                    for (String s : f.knownBySettlements()) {
                        data.dedupedByOriginAndTier.put(f.originEventId() + "|public|" + s, f);
                    }
                } else {
                    String prefix = f.tier() == EpistemicTier.DIRECT_WITNESS ? "|direct|" : "|rumor|";
                    for (UUID u : f.knownByNpcs()) {
                        data.dedupedByOriginAndTier.put(f.originEventId() + prefix + u, f);
                    }
                }
            }
        }
        return data;
    }
}
