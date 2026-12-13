package dev.otectus.mcaquests.narrative.history;

import dev.otectus.mcaquests.api.narrative.HistoricalRecordView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable persisted narrative historical record.
 */
public record HistoricalRecord(
        UUID recordId,
        long gameTime,
        ResourceLocation dimension,
        OptionalInt settlementId,
        HistorySignificance significance,
        KnowledgeReliability reliability,
        String category,
        String summaryKey,
        Set<UUID> playerIds,
        Set<UUID> npcIds,
        @Nullable UUID relatedCircumstanceId,
        @Nullable UUID relatedRecordId,
        Set<String> tags,
        String sourceModId) {

    public HistoricalRecordView toView() {
        return new HistoricalRecordView(
                recordId,
                gameTime,
                dimension,
                settlementId,
                significance.serializedName(),
                reliability.serializedName(),
                category,
                summaryKey,
                Set.copyOf(playerIds),
                Set.copyOf(npcIds),
                Set.copyOf(tags),
                sourceModId);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", recordId);
        tag.putLong("time", gameTime);
        tag.putString("dimension", dimension.toString());
        if (settlementId.isPresent()) tag.putInt("settlement", settlementId.getAsInt());
        tag.putString("significance", significance.serializedName());
        tag.putString("reliability", reliability.serializedName());
        tag.putString("category", category);
        tag.putString("summary_key", summaryKey);
        if (relatedCircumstanceId != null) tag.putUUID("circumstance", relatedCircumstanceId);
        if (relatedRecordId != null) tag.putUUID("related", relatedRecordId);
        tag.putString("source", sourceModId);

        if (!playerIds.isEmpty()) {
            ListTag pl = new ListTag();
            playerIds.forEach(u -> pl.add(StringTag.valueOf(u.toString())));
            tag.put("players", pl);
        }
        if (!npcIds.isEmpty()) {
            ListTag nl = new ListTag();
            npcIds.forEach(u -> nl.add(StringTag.valueOf(u.toString())));
            tag.put("npcs", nl);
        }
        if (!tags.isEmpty()) {
            ListTag tl = new ListTag();
            tags.forEach(s -> tl.add(StringTag.valueOf(s)));
            tag.put("tags", tl);
        }
        return tag;
    }

    @Nullable
    public static HistoricalRecord load(CompoundTag tag) {
        if (!tag.hasUUID("id")) {
            return null;
        }
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null) {
            return null;
        }
        OptionalInt settlement = tag.contains("settlement", Tag.TAG_INT)
                ? OptionalInt.of(tag.getInt("settlement")) : OptionalInt.empty();
        Set<UUID> players = new LinkedHashSet<>();
        ListTag pl = tag.getList("players", Tag.TAG_STRING);
        for (int i = 0; i < pl.size(); i++) {
            try { players.add(UUID.fromString(pl.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        Set<UUID> npcs = new LinkedHashSet<>();
        ListTag nl = tag.getList("npcs", Tag.TAG_STRING);
        for (int i = 0; i < nl.size(); i++) {
            try { npcs.add(UUID.fromString(nl.getString(i))); } catch (IllegalArgumentException ignored) {}
        }
        Set<String> loadedTags = new LinkedHashSet<>();
        ListTag tl = tag.getList("tags", Tag.TAG_STRING);
        for (int i = 0; i < tl.size(); i++) {
            loadedTags.add(tl.getString(i));
        }
        return new HistoricalRecord(
                tag.getUUID("id"),
                tag.getLong("time"),
                dim,
                settlement,
                HistorySignificance.byName(tag.getString("significance")),
                KnowledgeReliability.byName(tag.getString("reliability")),
                tag.getString("category"),
                tag.getString("summary_key"),
                Set.copyOf(players),
                Set.copyOf(npcs),
                tag.hasUUID("circumstance") ? tag.getUUID("circumstance") : null,
                tag.hasUUID("related") ? tag.getUUID("related") : null,
                Set.copyOf(loadedTags),
                tag.getString("source"));
    }
}
