package dev.otectus.mcaquests.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Per-player idempotent ledger of individual base and branch reward rows ({@code grant_rows}).
 *
 * <p>Tracks each reward's execution lifecycle ({@link Status#PENDING} &rarr; {@link Status#APPLYING}
 * &rarr; {@link Status#PAID}, {@link Status#UNPAID}, or {@link Status#REVIEW}) so failed grants never
 * falsely report paid on retry, interrupted {@code APPLYING} rows enter {@code REVIEW} on reload,
 * and branch outcome rewards share full recovery semantics with base rewards.
 */
public final class RewardGrantLedger {

    public static final int SOFT_MAX_ROWS = 1024;

    public enum Source {
        BASE("base"),
        NODE("node");

        private final String id;

        Source(String id) {
            this.id = id;
        }

        public String serializedName() {
            return id;
        }

        @Nullable
        public static Source byName(String name) {
            if ("base".equals(name)) return BASE;
            if ("node".equals(name)) return NODE;
            return null;
        }
    }

    public enum Status {
        PENDING("pending"),
        APPLYING("applying"),
        PAID("paid"),
        UNPAID("unpaid"),
        REVIEW("review");

        private final String id;

        Status(String id) {
            this.id = id;
        }

        public String serializedName() {
            return id;
        }

        @Nullable
        public static Status byName(String name) {
            if (name == null) return null;
            for (Status s : values()) {
                if (s.id.equals(name)) return s;
            }
            return null;
        }
    }

    public record RowKey(UUID instance, Source source, String nodeId, int index) {
        public RowKey {
            nodeId = nodeId == null ? "" : nodeId;
        }
    }

    public record Row(UUID instance,
                      Source source,
                      String nodeId,
                      int index,
                      String fingerprint,
                      Status status,
                      OptionalInt frozen,
                      Optional<String> frozenItem) {
        public Row {
            nodeId = nodeId == null ? "" : nodeId;
            fingerprint = fingerprint == null ? "" : fingerprint;
            frozen = frozen == null ? OptionalInt.empty() : frozen;
            frozenItem = frozenItem == null ? Optional.empty() : frozenItem;
        }

        public RowKey key() {
            return new RowKey(instance, source, nodeId, index);
        }

        public Row withStatus(Status nextStatus) {
            return new Row(instance, source, nodeId, index, fingerprint, nextStatus, frozen, frozenItem);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("instance", instance);
            tag.putString("source", source.serializedName());
            tag.putString("node", nodeId);
            tag.putInt("index", index);
            tag.putString("fingerprint", fingerprint);
            tag.putString("status", status.serializedName());
            frozen.ifPresent(v -> tag.putInt("frozen", v));
            frozenItem.ifPresent(v -> tag.putString("frozen_item", v));
            return tag;
        }

        @Nullable
        public static Row load(CompoundTag tag) {
            if (!tag.hasUUID("instance") || !tag.contains("index", Tag.TAG_INT)) {
                return null;
            }
            int index = tag.getInt("index");
            if (index < 0) {
                return null;
            }
            Source source = Source.byName(tag.getString("source"));
            Status status = Status.byName(tag.getString("status"));
            if (source == null || status == null) {
                return null;
            }
            // Any row saved mid-execution (crash/interruption) must enter operator review on reload.
            if (status == Status.APPLYING) {
                status = Status.REVIEW;
            }
            String node = tag.contains("node", Tag.TAG_STRING) ? tag.getString("node") : "";
            String fp = tag.contains("fingerprint", Tag.TAG_STRING) ? tag.getString("fingerprint") : "";
            OptionalInt frozen = tag.contains("frozen", Tag.TAG_INT)
                    ? OptionalInt.of(tag.getInt("frozen")) : OptionalInt.empty();
            Optional<String> frozenItem = tag.contains("frozen_item", Tag.TAG_STRING)
                    ? Optional.of(tag.getString("frozen_item")) : Optional.empty();
            return new Row(tag.getUUID("instance"), source, node, index, fp, status, frozen, frozenItem);
        }
    }

    private final Map<RowKey, Row> rows = new LinkedHashMap<>();

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    public int size() {
        return rows.size();
    }

    public Collection<Row> all() {
        return Collections.unmodifiableCollection(rows.values());
    }

    public Optional<Row> get(UUID instance, Source source, String nodeId, int index) {
        if (instance == null || source == null || index < 0) {
            return Optional.empty();
        }
        return Optional.ofNullable(rows.get(new RowKey(instance, source, nodeId, index)));
    }

    public boolean isPaid(UUID instance, Source source, String nodeId, int index) {
        return get(instance, source, nodeId, index).map(r -> r.status() == Status.PAID).orElse(false);
    }

    public void put(Row row) {
        if (row == null || row.instance() == null || row.source() == null || row.index() < 0) {
            return;
        }
        rows.put(row.key(), row);
    }

    /**
     * Bounds table growth by pruning only {@link Status#PAID} rows whose instance is completely
     * reconciled (not pinned by an active quest, a held reward, or any non-PAID sibling row).
     */
    public int pruneTerminalInstances(Set<UUID> pinnedInstances) {
        if (rows.size() <= SOFT_MAX_ROWS) {
            return 0;
        }
        java.util.Set<UUID> blocked = new java.util.HashSet<>(pinnedInstances == null ? Set.of() : pinnedInstances);
        for (Row row : rows.values()) {
            if (row.status() != Status.PAID) {
                blocked.add(row.instance());
            }
        }
        int removed = 0;
        var it = rows.entrySet().iterator();
        while (it.hasNext() && rows.size() > SOFT_MAX_ROWS) {
            Row row = it.next().getValue();
            if (row.status() == Status.PAID && !blocked.contains(row.instance())) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public void clear() {
        rows.clear();
    }

    public void copyFrom(RewardGrantLedger other) {
        rows.clear();
        rows.putAll(other.rows);
    }

    public ListTag save() {
        ListTag list = new ListTag();
        for (Row row : rows.values()) {
            list.add(row.save());
        }
        return list;
    }

    public void load(ListTag list) {
        rows.clear();
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            Row row = Row.load(list.getCompound(i));
            if (row != null) {
                rows.put(row.key(), row);
            }
        }
    }
}
