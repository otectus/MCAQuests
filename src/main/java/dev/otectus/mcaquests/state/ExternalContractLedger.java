package dev.otectus.mcaquests.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * External contracts' durable player-side records (1.9.1, {@code api/ExternalContractApi}): delivery receipts for goods
 * an external contract took from this player, and the final state of each contract by binding. Saved in the player's
 * quest data, so a receipt and the inventory change that made it are in the same player file; a receipt is delivered to
 * its consumer only after a save of that file was read back holding it. Pure apart from NBT.
 */
public final class ExternalContractLedger {
    public static final int MAX_DELIVERIES = 256;
    public static final int MAX_OUTCOMES = 256;

    /** Goods one hand-over took for one objective of one contract. */
    public record Delivery(UUID receiptId, String consumer, String binding, UUID instance, int objective, ResourceLocation item,
                           int count, long gameTime) {
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", receiptId);
            tag.putString("consumer", consumer);
            tag.putString("binding", binding);
            tag.putUUID("instance", instance);
            tag.putInt("objective", objective);
            tag.putString("item", item.toString());
            tag.putInt("count", count);
            tag.putLong("time", gameTime);
            return tag;
        }

        @Nullable
        static Delivery load(CompoundTag tag) {
            ResourceLocation item = ResourceLocation.tryParse(tag.getString("item"));
            if (!tag.hasUUID("id") || !tag.hasUUID("instance") || item == null || tag.getInt("count") <= 0) return null;
            return new Delivery(tag.getUUID("id"), tag.getString("consumer"), tag.getString("binding"), tag.getUUID("instance"),
                    tag.getInt("objective"), item, tag.getInt("count"), tag.getLong("time"));
        }
    }

    private final List<Delivery> deliveries = new ArrayList<>();
    private final java.util.Set<UUID> durable = new java.util.HashSet<>();
    /** consumer|binding -> final state ({@code completed}, {@code cancelled}, {@code failed}) and reward states. */
    private final Map<String, String> outcomes = new LinkedHashMap<>();

    public boolean isEmpty() {
        return deliveries.isEmpty() && outcomes.isEmpty();
    }

    public boolean canAppend() {
        return deliveries.size() < MAX_DELIVERIES;
    }

    public boolean canAppend(int count) {
        return count <= 0 || deliveries.size() + count <= MAX_DELIVERIES;
    }

    public Delivery append(String consumer, String binding, UUID instance, int objective, ResourceLocation item, int count, long gameTime) {
        Delivery d = new Delivery(UUID.randomUUID(), consumer, binding, instance, objective, item, count, gameTime);
        deliveries.add(d);
        return d;
    }

    public List<Delivery> pendingDurability() {
        return deliveries.stream().filter(d -> !durable.contains(d.receiptId())).toList();
    }

    public void markDurable(UUID receiptId) {
        durable.add(receiptId);
    }

    public boolean contains(UUID receiptId) {
        return deliveries.stream().anyMatch(d -> d.receiptId().equals(receiptId));
    }

    /** Durable receipts for {@code consumer}, oldest first. */
    public List<Delivery> read(String consumer, int limit) {
        List<Delivery> out = new ArrayList<>();
        for (Delivery d : deliveries) {
            if (out.size() >= limit) break;
            if (d.consumer().equals(consumer) && durable.contains(d.receiptId())) out.add(d);
        }
        return out;
    }

    /** Forgets an accepted receipt; true also when it was already gone (a retried acknowledgement). */
    public boolean acknowledge(String consumer, UUID receiptId) {
        if (consumer == null || receiptId == null) return false;
        if (deliveries.removeIf(d -> d.receiptId().equals(receiptId) && d.consumer().equals(consumer))) {
            durable.remove(receiptId);
        }
        return !contains(receiptId);
    }

    /** Migrates delivery receipts and outcome keys from {@code from} to {@code to}. */
    public int adoptConsumer(String from, String to) {
        if (from == null || to == null || from.isEmpty() || to.isEmpty() || from.equals(to)) {
            return 0;
        }
        int migrated = 0;
        for (int i = 0; i < deliveries.size(); i++) {
            Delivery d = deliveries.get(i);
            if (d.consumer().equals(from)) {
                deliveries.set(i, new Delivery(d.receiptId(), to, d.binding(), d.instance(),
                        d.objective(), d.item(), d.count(), d.gameTime()));
                migrated++;
            }
        }
        String fromPrefix = from + "|";
        String toPrefix = to + "|";
        List<Map.Entry<String, String>> moving = new ArrayList<>();
        for (Map.Entry<String, String> entry : outcomes.entrySet()) {
            if (entry.getKey().startsWith(fromPrefix)) {
                moving.add(entry);
            }
        }
        for (Map.Entry<String, String> entry : moving) {
            outcomes.remove(entry.getKey());
            outcomes.putIfAbsent(toPrefix + entry.getKey().substring(fromPrefix.length()), entry.getValue());
            migrated++;
        }
        return migrated;
    }

    public void outcome(String consumer, String binding, String state) {
        outcomes.remove(consumer + "|" + binding);
        outcomes.put(consumer + "|" + binding, state);
        while (outcomes.size() > MAX_OUTCOMES) outcomes.remove(outcomes.keySet().iterator().next());
    }

    public Optional<String> outcome(String consumer, String binding) {
        return Optional.ofNullable(outcomes.get(consumer + "|" + binding));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Delivery d : deliveries) {
            CompoundTag entry = d.save();
            entry.putBoolean("durable", durable.contains(d.receiptId()));
            list.add(entry);
        }
        tag.put("deliveries", list);
        CompoundTag states = new CompoundTag();
        outcomes.forEach(states::putString);
        tag.put("outcomes", states);
        return tag;
    }

    public void load(CompoundTag tag) {
        load(tag, true);
    }

    public void load(CompoundTag tag, boolean fromDisk) {
        deliveries.clear();
        durable.clear();
        outcomes.clear();
        if (tag == null || tag.isEmpty()) return;
        ListTag list = tag.getList("deliveries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Delivery d = Delivery.load(entry);
            if (d == null) continue;
            deliveries.add(d);
            // A receipt read back from disk is on disk: loading it proves its save; an in-memory
            // copy (player cloning on respawn) keeps each entry's durable flag rather than forging one.
            if (fromDisk || entry.getBoolean("durable")) {
                durable.add(d.receiptId());
            }
        }
        CompoundTag states = tag.getCompound("outcomes");
        for (String key : states.getAllKeys()) outcomes.put(key, states.getString(key));
    }
}
