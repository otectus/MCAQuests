package dev.otectus.mcaquests.narrative.event;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Immutable, versioned narrative event flowing through {@link NarrativeEventBus}.
 * Carries bounded context references without duplicating external authoritative state.
 */
public record NarrativeEvent(
        UUID eventId,
        ResourceLocation typeId,
        int schemaVersion,
        String sourceModId,
        boolean authoritative,
        long gameTime,
        ResourceLocation dimension,
        OptionalInt settlementId,
        Optional<ResourceLocation> factionId,
        @Nullable BlockPos pos,
        List<UUID> actorNpcs,
        List<UUID> subjectPlayers,
        Map<String, String> payload,
        UUID correlationId,
        @Nullable UUID causeEventId,
        String dedupeKey,
        long expiresTick) {

    public static final int CURRENT_SCHEMA = 1;
    private static final int MAX_PAYLOAD_ENTRIES = 32;

    public NarrativeEvent {
        eventId = eventId == null ? UUID.randomUUID() : eventId;
        sourceModId = sourceModId == null ? "mcaquests" : sourceModId;
        dimension = dimension == null ? ResourceLocation.fromNamespaceAndPath("minecraft", "overworld") : dimension;
        settlementId = settlementId == null ? OptionalInt.empty() : settlementId;
        factionId = factionId == null ? Optional.empty() : factionId;
        actorNpcs = actorNpcs == null ? List.of() : List.copyOf(actorNpcs);
        subjectPlayers = subjectPlayers == null ? List.of() : List.copyOf(subjectPlayers);
        if (payload == null || payload.isEmpty()) {
            payload = Map.of();
        } else {
            Map<String, String> bounded = new LinkedHashMap<>();
            for (var e : payload.entrySet()) {
                if (bounded.size() >= MAX_PAYLOAD_ENTRIES) break;
                if (e.getKey() != null && e.getValue() != null) {
                    String v = e.getValue();
                    bounded.put(e.getKey(), v.length() <= 256 ? v : v.substring(0, 256));
                }
            }
            payload = Map.copyOf(bounded);
        }
        correlationId = correlationId == null ? eventId : correlationId;
        dedupeKey = dedupeKey == null ? "" : dedupeKey;
    }

    public static Builder builder(ResourceLocation typeId) {
        return new Builder(typeId);
    }

    public boolean isExpiredAt(long now) {
        return expiresTick > 0L && now >= expiresTick;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("event_id", eventId);
        tag.putString("type", typeId.toString());
        tag.putInt("schema", schemaVersion);
        tag.putString("source_mod", sourceModId);
        tag.putBoolean("authoritative", authoritative);
        tag.putLong("game_time", gameTime);
        tag.putString("dimension", dimension.toString());
        settlementId.ifPresent(v -> tag.putInt("settlement_id", v));
        factionId.ifPresent(f -> tag.putString("faction_id", f.toString()));
        if (pos != null) {
            tag.putInt("x", pos.getX());
            tag.putInt("y", pos.getY());
            tag.putInt("z", pos.getZ());
        }
        if (!actorNpcs.isEmpty()) {
            ListTag npcs = new ListTag();
            actorNpcs.forEach(u -> npcs.add(StringTag.valueOf(u.toString())));
            tag.put("npcs", npcs);
        }
        if (!subjectPlayers.isEmpty()) {
            ListTag players = new ListTag();
            subjectPlayers.forEach(u -> players.add(StringTag.valueOf(u.toString())));
            tag.put("players", players);
        }
        if (!payload.isEmpty()) {
            CompoundTag pl = new CompoundTag();
            payload.forEach(pl::putString);
            tag.put("payload", pl);
        }
        tag.putUUID("correlation", correlationId);
        if (causeEventId != null) tag.putUUID("cause", causeEventId);
        if (!dedupeKey.isEmpty()) tag.putString("dedupe_key", dedupeKey);
        tag.putLong("expires", expiresTick);
        return tag;
    }

    public static NarrativeEvent load(CompoundTag tag) {
        UUID eventId = tag.getUUID("event_id");
        ResourceLocation typeId = ResourceLocation.parse(tag.getString("type"));
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        OptionalInt sid = tag.contains("settlement_id", Tag.TAG_INT)
                ? OptionalInt.of(tag.getInt("settlement_id")) : OptionalInt.empty();
        Optional<ResourceLocation> fid = tag.contains("faction_id")
                ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("faction_id"))) : Optional.empty();
        BlockPos pos = tag.contains("x", Tag.TAG_INT)
                ? new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z")) : null;
        List<UUID> npcs = readUuids(tag.getList("npcs", Tag.TAG_STRING));
        List<UUID> players = readUuids(tag.getList("players", Tag.TAG_STRING));
        Map<String, String> payload = new LinkedHashMap<>();
        if (tag.contains("payload", Tag.TAG_COMPOUND)) {
            CompoundTag pl = tag.getCompound("payload");
            for (String k : pl.getAllKeys()) payload.put(k, pl.getString(k));
        }
        UUID corr = tag.hasUUID("correlation") ? tag.getUUID("correlation") : eventId;
        UUID cause = tag.hasUUID("cause") ? tag.getUUID("cause") : null;
        return new NarrativeEvent(
                eventId,
                typeId,
                Math.max(1, tag.getInt("schema")),
                tag.getString("source_mod"),
                tag.getBoolean("authoritative"),
                tag.getLong("game_time"),
                dim,
                sid,
                fid,
                pos,
                npcs,
                players,
                payload,
                corr,
                cause,
                tag.getString("dedupe_key"),
                tag.getLong("expires"));
    }

    private static List<UUID> readUuids(ListTag list) {
        List<UUID> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            try {
                out.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    public static final class Builder {
        private final ResourceLocation typeId;
        private UUID eventId = UUID.randomUUID();
        private int schemaVersion = CURRENT_SCHEMA;
        private String sourceModId = "mcaquests";
        private boolean authoritative = true;
        private long gameTime;
        private ResourceLocation dimension = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        private OptionalInt settlementId = OptionalInt.empty();
        private Optional<ResourceLocation> factionId = Optional.empty();
        @Nullable private BlockPos pos;
        private final List<UUID> actorNpcs = new ArrayList<>();
        private final List<UUID> subjectPlayers = new ArrayList<>();
        private final Map<String, String> payload = new LinkedHashMap<>();
        @Nullable private UUID correlationId;
        @Nullable private UUID causeEventId;
        private String dedupeKey = "";
        private long expiresTick = -1L;

        private Builder(ResourceLocation typeId) {
            this.typeId = typeId;
        }

        public Builder eventId(UUID id) { this.eventId = id; return this; }
        public Builder schemaVersion(int v) { this.schemaVersion = v; return this; }
        public Builder sourceModId(String mod) { this.sourceModId = mod; return this; }
        public Builder authoritative(boolean auth) { this.authoritative = auth; return this; }
        public Builder gameTime(long time) { this.gameTime = time; return this; }
        public Builder dimension(ResourceLocation dim) { this.dimension = dim; return this; }
        public Builder settlementId(int id) { this.settlementId = OptionalInt.of(id); return this; }
        public Builder settlementId(OptionalInt id) { this.settlementId = id; return this; }
        public Builder factionId(ResourceLocation id) { this.factionId = Optional.ofNullable(id); return this; }
        public Builder pos(@Nullable BlockPos pos) { this.pos = pos == null ? null : pos.immutable(); return this; }
        public Builder addNpc(@Nullable UUID npc) { if (npc != null) this.actorNpcs.add(npc); return this; }
        public Builder addPlayer(@Nullable UUID player) { if (player != null) this.subjectPlayers.add(player); return this; }
        public Builder put(String key, String value) { if (key != null && value != null) this.payload.put(key, value); return this; }
        public Builder correlationId(@Nullable UUID corr) { this.correlationId = corr; return this; }
        public Builder causeEventId(@Nullable UUID cause) { this.causeEventId = cause; return this; }
        public Builder dedupeKey(String key) { this.dedupeKey = key; return this; }
        public Builder expiresTick(long tick) { this.expiresTick = tick; return this; }

        public NarrativeEvent build() {
            long exp = expiresTick;
            if (exp < 0L) {
                long ttl = NarrativeEventTypes.get(typeId).map(NarrativeEventType::defaultTtlTicks).orElse(24000L);
                exp = gameTime + ttl;
            }
            return new NarrativeEvent(
                    eventId, typeId, schemaVersion, sourceModId, authoritative, gameTime, dimension,
                    settlementId, factionId, pos, actorNpcs, subjectPlayers, payload,
                    correlationId != null ? correlationId : eventId, causeEventId, dedupeKey, exp);
        }
    }
}
