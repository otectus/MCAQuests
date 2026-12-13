package dev.otectus.mcaquests.narrative.npc;

import dev.otectus.mcaquests.api.narrative.NpcProfileView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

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
 * Lightweight, bounded narrative context profile for an NPC (derived from MCA traits rather than
 * duplicating MCA's own authoritative family/mood/profession data).
 */
public final class NpcNarrativeProfile {

    public static final int MAX_MOTIVATIONS = 6;
    public static final int MAX_MEMORIES = 12;

    private final UUID npcUuid;
    private String lastKnownName = "";
    @Nullable
    private ResourceLocation lastKnownProfession;
    private OptionalInt lastKnownSettlement = OptionalInt.empty();
    private final List<NpcMotivation> motivations = new ArrayList<>();
    private final List<NpcMemoryEntry> memories = new ArrayList<>();
    private final Map<UUID, Integer> playerTrust = new LinkedHashMap<>();
    private long lastDerivedTick = -1L;

    public NpcNarrativeProfile(UUID npcUuid) {
        this.npcUuid = npcUuid;
    }

    public UUID npcUuid() { return npcUuid; }
    public String lastKnownName() { return lastKnownName; }
    public Optional<ResourceLocation> lastKnownProfession() { return Optional.ofNullable(lastKnownProfession); }
    public OptionalInt lastKnownSettlement() { return lastKnownSettlement; }
    public List<NpcMotivation> motivations() { return Collections.unmodifiableList(motivations); }
    public List<NpcMemoryEntry> memories() { return Collections.unmodifiableList(memories); }
    public Map<UUID, Integer> playerTrust() { return Collections.unmodifiableMap(playerTrust); }
    public long lastDerivedTick() { return lastDerivedTick; }

    public void updateIdentity(String name, @Nullable ResourceLocation profession,
                               OptionalInt settlementId, long now) {
        if (name != null && !name.isBlank()) this.lastKnownName = name;
        this.lastKnownProfession = profession;
        this.lastKnownSettlement = settlementId == null ? OptionalInt.empty() : settlementId;
        this.lastDerivedTick = now;
    }

    public void upsertMotivation(NpcMotivation m) {
        if (m == null || m.goalKey().isBlank()) return;
        motivations.removeIf(existing -> existing.goalKey().equals(m.goalKey()));
        motivations.add(m);
        if (motivations.size() > MAX_MOTIVATIONS) {
            motivations.remove(0);
        }
    }

    public void pruneExpiredMotivations(long now) {
        motivations.removeIf(m -> m.isExpiredAt(now));
    }

    public void recordMemory(NpcMemoryEntry entry) {
        if (entry == null) return;
        memories.add(entry);
        while (memories.size() > MAX_MEMORIES) {
            memories.remove(0);
        }
        if (entry.playerUuid() != null && entry.sentimentDelta() != 0) {
            int next = Math.max(-100, Math.min(100,
                    playerTrust.getOrDefault(entry.playerUuid(), 0) + entry.sentimentDelta()));
            playerTrust.put(entry.playerUuid(), next);
        }
    }

    public int trustFor(@Nullable UUID playerUuid) {
        return playerUuid == null ? 0 : playerTrust.getOrDefault(playerUuid, 0);
    }

    public NpcProfileView toView(@Nullable String activeEndeavorSummary) {
        return new NpcProfileView(
                npcUuid,
                lastKnownName,
                lastKnownProfession(),
                lastKnownSettlement,
                motivations.stream().map(m -> m.category().serializedName() + ":" + m.goalKey()).toList(),
                memories.stream().map(NpcMemoryEntry::summaryKey).toList(),
                Map.copyOf(playerTrust),
                Optional.ofNullable(activeEndeavorSummary));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("npc", npcUuid);
        if (!lastKnownName.isEmpty()) tag.putString("name", lastKnownName);
        if (lastKnownProfession != null) tag.putString("profession", lastKnownProfession.toString());
        if (lastKnownSettlement.isPresent()) tag.putInt("settlement", lastKnownSettlement.getAsInt());
        tag.putLong("derived_at", lastDerivedTick);

        if (!motivations.isEmpty()) {
            ListTag motList = new ListTag();
            motivations.forEach(m -> motList.add(m.save()));
            tag.put("motivations", motList);
        }
        if (!memories.isEmpty()) {
            ListTag memList = new ListTag();
            memories.forEach(m -> memList.add(m.save()));
            tag.put("memories", memList);
        }
        if (!playerTrust.isEmpty()) {
            CompoundTag trust = new CompoundTag();
            playerTrust.forEach((k, v) -> trust.putInt(k.toString(), v));
            tag.put("trust", trust);
        }
        return tag;
    }

    @Nullable
    public static NpcNarrativeProfile load(CompoundTag tag) {
        if (!tag.hasUUID("npc")) {
            return null;
        }
        NpcNarrativeProfile p = new NpcNarrativeProfile(tag.getUUID("npc"));
        p.lastKnownName = tag.getString("name");
        if (tag.contains("profession", Tag.TAG_STRING)) {
            p.lastKnownProfession = ResourceLocation.tryParse(tag.getString("profession"));
        }
        if (tag.contains("settlement", Tag.TAG_INT)) {
            p.lastKnownSettlement = OptionalInt.of(tag.getInt("settlement"));
        }
        p.lastDerivedTick = tag.getLong("derived_at");

        ListTag motList = tag.getList("motivations", Tag.TAG_COMPOUND);
        for (int i = 0; i < motList.size(); i++) {
            p.motivations.add(NpcMotivation.load(motList.getCompound(i)));
        }
        ListTag memList = tag.getList("memories", Tag.TAG_COMPOUND);
        for (int i = 0; i < memList.size(); i++) {
            p.memories.add(NpcMemoryEntry.load(memList.getCompound(i)));
        }
        if (tag.contains("trust", Tag.TAG_COMPOUND)) {
            CompoundTag trust = tag.getCompound("trust");
            for (String key : trust.getAllKeys()) {
                try {
                    p.playerTrust.put(UUID.fromString(key), trust.getInt(key));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        return p;
    }
}
