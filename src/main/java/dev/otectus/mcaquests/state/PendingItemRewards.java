package dev.otectus.mcaquests.state;

import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Excess plain item/currency payouts, retained by item id even while that item's mod is absent. */
public final class PendingItemRewards {
    /** Reserved save key for the stack ledger; never a valid item id, so the two cannot collide. */
    private static final String STACKS_KEY = "stacks";
    /** Reserved save key for opaque/unreadable stacks retained until their item or converter is available. */
    public static final String UNRESOLVED_STACKS_KEY = "unresolved_stacks";
    /** Source identifier for native NeoForge 1.21.1 stack compounds. */
    public static final String SOURCE_NEOFORGE_1_21_1 = "neoforge_1_21_1";
    /** Source prefix for legacy 1.20.1 Forge stack compounds. */
    public static final String SOURCE_FORGE_1_20_1 = "forge_1_20_1";

    /** An unparseable or missing-mod stack preserved verbatim alongside its source format and failure reason. */
    public record UnresolvedStack(String source, CompoundTag raw, String reason) {
        public UnresolvedStack {
            source = source == null ? "" : source;
            raw = raw == null ? new CompoundTag() : raw.copy();
            reason = reason == null ? "" : reason;
        }

        @Override
        public CompoundTag raw() {
            return raw.copy();
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("source", source);
            tag.put("raw", raw.copy());
            tag.putString("reason", reason);
            return tag;
        }

        @Nullable
        public static UnresolvedStack load(CompoundTag tag) {
            if (!tag.contains("raw", Tag.TAG_COMPOUND)) {
                return null;
            }
            CompoundTag raw = tag.getCompound("raw");
            if (raw.isEmpty()) {
                return null;
            }
            String source = tag.contains("source", Tag.TAG_STRING) ? tag.getString("source") : "";
            String reason = tag.contains("reason", Tag.TAG_STRING) ? tag.getString("reason") : "unresolved";
            return new UnresolvedStack(source, raw, reason);
        }
    }

    private final Map<ResourceLocation, Long> amounts = new LinkedHashMap<>();
    /** Stacks that carry components (enchanted rewards, loot rolls) and so are not an id+count pair. */
    private final Deque<ItemStack> stacks = new ArrayDeque<>();
    /** Stacks that could not be resolved on load (e.g., absent mod item or unconvertible legacy tag). */
    private final List<UnresolvedStack> unresolvedStacks = new ArrayList<>();
    private long lastDeliveryTick = Long.MIN_VALUE;
    private int deliveredStacks;
    private boolean preferNumericNext;

    public void add(ResourceLocation item, long amount) {
        if (amount <= 0) { return; }
        amounts.merge(item, amount, (before, delta) ->
                Long.MAX_VALUE - before < delta ? Long.MAX_VALUE : before + delta);
    }

    public static List<ItemStack> splitStacks(ItemStack stack) {
        if (stack == null || stack.isEmpty()) { return List.of(); }
        int maxStack = Math.max(1, Math.min(64, stack.getMaxStackSize()));
        int remaining = stack.getCount();
        if (remaining <= maxStack) { return List.of(stack.copy()); }
        List<ItemStack> parts = new ArrayList<>();
        while (remaining > 0) {
            int count = Math.min(maxStack, remaining);
            parts.add(stack.copyWithCount(count));
            remaining -= count;
        }
        return parts;
    }

    public void addStack(ItemStack stack) {
        stacks.addAll(splitStacks(stack));
    }

    public Map<ResourceLocation, Long> snapshot() { return new LinkedHashMap<>(amounts); }
    public boolean isEmpty() { return amounts.isEmpty() && stacks.isEmpty() && unresolvedStacks.isEmpty(); }
    public boolean hasAmounts() { return !amounts.isEmpty(); }
    public int amountCount() { return amounts.size(); }
    public boolean hasStacks() { return !stacks.isEmpty(); }
    public boolean hasUnresolvedStacks() { return !unresolvedStacks.isEmpty(); }
    public List<UnresolvedStack> unresolvedStacks() { return Collections.unmodifiableList(unresolvedStacks); }
    public int stackCount() { return stacks.size(); }

    /** O(1) head peek for bounded flush without draining the entire queue (MED-17). */
    @Nullable
    public ItemStack peekStack() {
        return stacks.peekFirst();
    }

    /** Verified head removal: only pops when {@code expected} is still the head element. */
    public boolean removeHeadStack(ItemStack expected) {
        if (expected != null && stacks.peekFirst() == expected) {
            stacks.removeFirst();
            return true;
        }
        return false;
    }

    /** Verified O(1) rotation of a blocked or partially delivered head stack to the tail. */
    public boolean rotateHeadStack(ItemStack expectedHead, ItemStack remainder) {
        if (expectedHead == null || stacks.peekFirst() != expectedHead) {
            return false;
        }
        stacks.removeFirst();
        if (remainder != null && !remainder.isEmpty()) {
            for (ItemStack part : splitStacks(remainder)) {
                stacks.addLast(part);
            }
        }
        return true;
    }

    @Nullable
    public ResourceLocation peekAmountId() {
        var it = amounts.keySet().iterator();
        return it.hasNext() ? it.next() : null;
    }

    public long amountOf(ResourceLocation id) {
        return id == null ? 0L : amounts.getOrDefault(id, 0L);
    }

    /** O(1) rotation of one plain item entry to the tail so absent or blocked items never starve later debt. */
    public void rotateAmount(ResourceLocation id) {
        if (id == null) {
            return;
        }
        Long val = amounts.remove(id);
        if (val != null && val > 0L) {
            amounts.put(id, val);
        }
    }

    /** Alternates queue selection when both exact stacks and plain numeric amounts are queued. */
    public boolean nextPreferNumeric() {
        boolean current = preferNumericNext;
        preferNumericNext = !preferNumericNext;
        return current;
    }

    /** Removes and returns the retained stacks; the caller re-queues whatever it could not deliver. */
    public List<ItemStack> drainStacks() {
        List<ItemStack> drained = new ArrayList<>(stacks);
        stacks.clear();
        return drained;
    }

    public int remainingStackBudget(long tick, int limit) {
        if (lastDeliveryTick != tick) {
            lastDeliveryTick = tick;
            deliveredStacks = 0;
        }
        return Math.max(0, limit - deliveredStacks);
    }

    /** Shared per-player tick budget, including multiple project rewards paid in one login. */
    public int takeStackBudget(long tick, int requested, int limit) {
        if (lastDeliveryTick != tick) {
            lastDeliveryTick = tick;
            deliveredStacks = 0;
        }
        int granted = Math.min(Math.max(0, requested), Math.max(0, limit - deliveredStacks));
        deliveredStacks += granted;
        return granted;
    }

    /** A bounded round-robin batch so absent items cannot starve later restored items. */
    public Map<ResourceLocation, Long> nextBatch(int limit) {
        Map<ResourceLocation, Long> batch = new LinkedHashMap<>();
        for (var entry : amounts.entrySet()) {
            if (batch.size() >= limit) { break; }
            batch.put(entry.getKey(), entry.getValue());
        }
        batch.forEach((item, amount) -> { amounts.remove(item); amounts.put(item, amount); });
        return batch;
    }

    public void delivered(ResourceLocation item, long amount) {
        long remaining = amounts.getOrDefault(item, 0L) - Math.max(0, amount);
        if (remaining <= 0) { amounts.remove(item); }
        else { amounts.put(item, remaining); }
    }

    public void copyFrom(PendingItemRewards other) {
        amounts.clear();
        amounts.putAll(other.amounts);
        stacks.clear();
        other.stacks.forEach(s -> stacks.add(s.copy()));
        unresolvedStacks.clear();
        unresolvedStacks.addAll(other.unresolvedStacks);
        lastDeliveryTick = other.lastDeliveryTick;
        deliveredStacks = other.deliveredStacks;
    }

    /** The ledger, written with the running server's registries; see {@link #save(HolderLookup.Provider)}. */
    public CompoundTag save() {
        return save(ServerRegistries.provider().orElse(RegistryAccess.EMPTY));
    }

    /**
     * PORT: a stack's NBT is registry-bound in 1.21 ({@code ItemStack.save(Provider)}), where 1.20.1
     * wrote it standalone, so the ledger needs a lookup the enclosing {@code PlayerQuestData.save()}
     * does not carry. The id/count half is unaffected and round-trips unchanged either way.
     */
    public CompoundTag save(HolderLookup.Provider registries) {
        HolderLookup.Provider lookup = registries != null ? registries : ServerRegistries.provider().orElse(RegistryAccess.EMPTY);
        CompoundTag tag = new CompoundTag();
        amounts.forEach((item, amount) -> tag.putLong(item.toString(), amount));
        if (!stacks.isEmpty()) {
            ListTag list = new ListTag();
            stacks.forEach(stack -> splitStacks(stack).forEach(part -> list.add(part.save(lookup))));
            tag.put(STACKS_KEY, list);
        }
        if (!unresolvedStacks.isEmpty()) {
            ListTag list = new ListTag();
            unresolvedStacks.forEach(u -> list.add(u.save()));
            tag.put(UNRESOLVED_STACKS_KEY, list);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        load(ServerRegistries.provider().orElse(RegistryAccess.EMPTY), tag);
    }

    public void load(HolderLookup.Provider registries, CompoundTag tag) {
        loadWithSource(registries, tag, SOURCE_NEOFORGE_1_21_1, -1);
    }

    /**
     * Loads pending rewards imported from a legacy 1.20.1 Forge save using a version-aware
     * DataFixer conversion path when {@code legacyDataVersion} is known; any unconvertible or
     * unknown-item stack is retained verbatim in {@code unresolved_stacks} instead of vanishing.
     */
    public void loadLegacyForge(HolderLookup.Provider registries, CompoundTag tag, int legacyDataVersion) {
        String source = legacyDataVersion > 0
                ? SOURCE_FORGE_1_20_1 + ":" + legacyDataVersion
                : SOURCE_FORGE_1_20_1;
        loadWithSource(registries, tag, source, legacyDataVersion);
    }

    private void loadWithSource(HolderLookup.Provider registries, CompoundTag tag,
                                String defaultSource, int legacyDataVersion) {
        HolderLookup.Provider lookup = registries != null ? registries : ServerRegistries.provider().orElse(RegistryAccess.EMPTY);
        amounts.clear();
        stacks.clear();
        unresolvedStacks.clear();
        if (tag.contains(STACKS_KEY, Tag.TAG_LIST)) {
            ListTag list = tag.getList(STACKS_KEY, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                decodeOrRetainStack(lookup, list.getCompound(i), defaultSource, legacyDataVersion);
            }
        }
        if (tag.contains(UNRESOLVED_STACKS_KEY, Tag.TAG_LIST)) {
            ListTag list = tag.getList(UNRESOLVED_STACKS_KEY, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                UnresolvedStack entry = UnresolvedStack.load(list.getCompound(i));
                if (entry == null) {
                    continue;
                }
                retryUnresolvedEntry(lookup, entry);
            }
        }
        for (String key : tag.getAllKeys()) {
            if (STACKS_KEY.equals(key) || UNRESOLVED_STACKS_KEY.equals(key)) { continue; }
            ResourceLocation item = ResourceLocation.tryParse(key);
            if (item != null && tag.getLong(key) > 0) { amounts.put(item, tag.getLong(key)); }
        }
    }

    private void retryUnresolvedEntry(HolderLookup.Provider lookup, UnresolvedStack entry) {
        String source = entry.source();
        if (SOURCE_NEOFORGE_1_21_1.equals(source)) {
            decodeOrRetainStack(lookup, entry.raw(), source, -1);
            return;
        }
        int parsedVersion = parseForgeDataVersion(source);
        if (parsedVersion > 0) {
            decodeOrRetainStack(lookup, entry.raw(), source, parsedVersion);
            return;
        }
        // Unknown or unversioned source: preserve verbatim without guessing.
        unresolvedStacks.add(entry);
    }

    private static int parseForgeDataVersion(String source) {
        if (source == null || !source.startsWith(SOURCE_FORGE_1_20_1 + ":")) {
            return -1;
        }
        try {
            int version = Integer.parseInt(source.substring((SOURCE_FORGE_1_20_1 + ":").length()));
            return version > 0 ? version : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void decodeOrRetainStack(HolderLookup.Provider lookup, CompoundTag raw,
                                     String source, int legacyDataVersion) {
        if (raw == null || raw.isEmpty()) {
            return;
        }
        String rawId = raw.contains("id", Tag.TAG_STRING) ? raw.getString("id") : "";
        if ("minecraft:air".equals(rawId)) {
            return;
        }
        boolean legacyShape = source.startsWith(SOURCE_FORGE_1_20_1)
                || (raw.contains("Count") && !raw.contains("count"))
                || (raw.contains("tag", Tag.TAG_COMPOUND) && !raw.contains("components"));
        if (legacyShape) {
            convertLegacyOrRetain(lookup, raw, source, legacyDataVersion);
            return;
        }
        ResourceLocation itemId = ResourceLocation.tryParse(rawId);
        if (itemId == null) {
            unresolvedStacks.add(new UnresolvedStack(source, raw, "invalid_item_id:" + rawId));
            return;
        }
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            unresolvedStacks.add(new UnresolvedStack(source, raw, "unknown_item:" + itemId));
            return;
        }
        try {
            Optional<ItemStack> parsed = ItemStack.parse(lookup, raw);
            if (parsed.isPresent() && !parsed.get().isEmpty()) {
                stacks.addAll(splitStacks(parsed.get()));
                return;
            }
            unresolvedStacks.add(new UnresolvedStack(source, raw, "parse_failed:" + itemId));
        } catch (RuntimeException failure) {
            unresolvedStacks.add(new UnresolvedStack(source, raw, "parse_error:" + failure.getClass().getSimpleName()));
        }
    }

    private void convertLegacyOrRetain(HolderLookup.Provider lookup, CompoundTag raw,
                                       String source, int legacyDataVersion) {
        int currentVersion = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        if (legacyDataVersion <= 0 || legacyDataVersion >= currentVersion) {
            unresolvedStacks.add(new UnresolvedStack(source, raw, "unknown_source_version"));
            return;
        }
        try {
            Dynamic<Tag> updated = DataFixers.getDataFixer().update(
                    References.ITEM_STACK,
                    new Dynamic<>(NbtOps.INSTANCE, raw.copy()),
                    legacyDataVersion,
                    currentVersion);
            if (!(updated.getValue() instanceof CompoundTag upgraded)) {
                unresolvedStacks.add(new UnresolvedStack(source, raw, "legacy_convert_non_compound"));
                return;
            }
            String upgradedId = upgraded.contains("id", Tag.TAG_STRING) ? upgraded.getString("id") : "";
            ResourceLocation itemId = ResourceLocation.tryParse(upgradedId);
            if (itemId == null || "minecraft:air".equals(upgradedId) || !BuiltInRegistries.ITEM.containsKey(itemId)) {
                unresolvedStacks.add(new UnresolvedStack(source, raw, "unknown_item:" + upgradedId));
                return;
            }
            Optional<ItemStack> parsed = ItemStack.parse(lookup, upgraded);
            if (parsed.isPresent() && !parsed.get().isEmpty()) {
                stacks.addAll(splitStacks(parsed.get()));
                return;
            }
            unresolvedStacks.add(new UnresolvedStack(source, raw, "legacy_parse_failed:" + itemId));
        } catch (RuntimeException failure) {
            unresolvedStacks.add(new UnresolvedStack(source, raw,
                    "legacy_convert_error:" + failure.getClass().getSimpleName()));
        }
    }
}
