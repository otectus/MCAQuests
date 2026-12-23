package dev.otectus.mcaquests.compat;

import dev.otectus.mcaquests.compat.VillageFoodReading.Status;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads a village's food stores from the block maps of its MCA {@code storage} buildings (2.0.5).
 *
 * <p>Pure with respect to MCA: the caller hands in what MCA reported, and the world is reached only
 * through {@link StorageView}, so the whole reading — real chest block states, real block entities,
 * real item stacks — runs in unit tests without MCA or a server.
 *
 * <h2>What counts</h2>
 *
 * <p>MCA's {@code storage} type requires a lectern and four {@code #mca:chests}; its building maps are
 * keyed by block id and also record any other block another building type cares about. MCA's own tax
 * delivery only ever fills positions whose block is a {@link ChestBlock}, so those — plus anything else
 * in {@code #mca:chests} that has a block entity — are the expected containers. The lectern, beds,
 * furnaces and other workstations recorded in the same map are ignored, and nothing outside the map is
 * scanned.
 *
 * <h2>What makes a reading complete</h2>
 *
 * <p>Every expected position must be in a loaded chunk, still hold the block MCA recorded, and carry a
 * container block entity; a double chest's partner must be loaded, be the matching other half, and
 * carry its own container. Any miss makes the reading {@link Status#PARTIAL} — a subtotal of the
 * remaining chests is never reported as the village's food. Nothing is force-loaded, a chest with an
 * unrolled loot table is counted as empty without rolling it, and no inventory is touched.
 */
public final class VillageFoodReader {

    /** MCA's tag for storage chests ({@code data/mca/tags/blocks/chests.json}). */
    public static final TagKey<Block> MCA_CHESTS =
            TagKey.create(Registries.BLOCK, new ResourceLocation("mca", "chests"));

    private VillageFoodReader() {
    }

    /** The world, as far as a reading needs it. Implementations must never load a chunk. */
    public interface StorageView {
        boolean isLoaded(BlockPos pos);

        BlockState state(BlockPos pos);

        @Nullable
        BlockEntity blockEntity(BlockPos pos);
    }

    /**
     * One storage building as MCA reported it.
     *
     * @param id     MCA's building id, or {@code Integer.MIN_VALUE} when it did not bind
     * @param blocks the building's block map (block id to positions), or {@code null} when unreadable
     */
    public record StorageBuilding(int id, @Nullable Map<?, ?> blocks) {
    }

    /**
     * Reads one village.
     *
     * @param buildings the village's storage buildings, or {@code null} when MCA could not be asked
     * @param buffer    MCA's tax queue, or {@code null} when it did not bind
     */
    public static VillageFoodReading read(StorageView view, @Nullable List<StorageBuilding> buildings,
                                          @Nullable List<ItemStack> buffer) {
        int queued = buffer == null ? -1 : (int) Math.min(Integer.MAX_VALUE, countEdible(buffer));
        if (buildings == null) {
            return new VillageFoodReading(Status.UNAVAILABLE, 0, queued, 0, 0, 0, 0L, "building_lookup_failed");
        }
        if (buildings.isEmpty()) {
            return new VillageFoodReading(Status.ABSENT, 0, queued, 0, 0, 0, 0L, "no_storage_building");
        }
        Fingerprint fingerprint = new Fingerprint();
        List<BlockPos> expected = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        List<Block> recorded = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        for (StorageBuilding building : buildings) {
            if (building == null || building.blocks() == null) {
                return new VillageFoodReading(Status.UNAVAILABLE, 0, queued, buildings.size(), 0, 0, 0L,
                        "building_blocks_unbound");
            }
            ids.add(building.id());
            for (Map.Entry<?, ?> entry : building.blocks().entrySet()) {
                Block block = blockFor(entry.getKey());
                if (block == null || !isStorageContainer(block)) {
                    continue; // the lectern, beds, workstations, unknown ids: not food storage
                }
                if (!(entry.getValue() instanceof Iterable<?> positions)) {
                    continue;
                }
                for (Object raw : positions) {
                    if (raw instanceof BlockPos pos && seen.add(pos.immutable())) {
                        expected.add(pos.immutable());
                        recorded.add(block);
                    }
                }
            }
        }
        ids.stream().sorted().forEach(fingerprint::add);
        if (expected.isEmpty()) {
            return new VillageFoodReading(Status.ABSENT, 0, queued, buildings.size(), 0, 0, 0L,
                    "no_storage_containers");
        }

        Set<BlockPos> counted = new HashSet<>();
        List<BlockPos> identity = new ArrayList<>();
        long food = 0L;
        int expectedCount = expected.size();
        for (int i = 0; i < expected.size(); i++) {
            BlockPos pos = expected.get(i);
            if (counted.contains(pos)) {
                continue; // already read as the other half of a double chest
            }
            if (!view.isLoaded(pos)) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "unloaded_chunk");
            }
            BlockState state = view.state(pos);
            if (state == null || state.getBlock() != recorded.get(i)) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "container_replaced");
            }
            Container container = containerAt(view, pos);
            if (container == null) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "missing_block_entity");
            }
            counted.add(pos);
            identity.add(pos);
            food += countContainer(container);

            Optional<BlockPos> partnerPos = partnerOf(state, pos);
            if (partnerPos.isEmpty()) {
                continue;
            }
            BlockPos partner = partnerPos.get();
            if (!view.isLoaded(partner)) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "partner_unloaded");
            }
            if (!isMatchingHalf(state, view.state(partner))) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "partner_mismatch");
            }
            if (counted.contains(partner)) {
                continue;
            }
            Container other = containerAt(view, partner);
            if (other == null) {
                return partial(queued, buildings.size(), expectedCount, counted.size(), "partner_missing_block_entity");
            }
            if (!seen.contains(partner)) {
                expectedCount++; // a half MCA did not record, read because the chest is one inventory
            }
            counted.add(partner);
            identity.add(partner);
            food += countContainer(other);
        }
        identity.stream().sorted().forEach(pos -> fingerprint.add(pos.asLong()));
        return new VillageFoodReading(Status.COMPLETE, (int) Math.min(Integer.MAX_VALUE, food), queued,
                buildings.size(), expectedCount, counted.size(), fingerprint.value(), "ok");
    }

    private static VillageFoodReading partial(int queued, int buildings, int expected, int read, String reason) {
        return new VillageFoodReading(Status.PARTIAL, 0, queued, buildings, expected, read, 0L, reason);
    }

    @Nullable
    private static Block blockFor(Object key) {
        ResourceLocation id = key instanceof ResourceLocation rl ? rl
                : key == null ? null : ResourceLocation.tryParse(key.toString());
        if (id == null) {
            return null;
        }
        return BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
    }

    /** A block MCA's storage type stores things in: a {@link ChestBlock}, or a container in {@code #mca:chests}. */
    public static boolean isStorageContainer(Block block) {
        if (block instanceof ChestBlock) {
            return true;
        }
        try {
            return block instanceof EntityBlock && block.defaultBlockState().is(MCA_CHESTS);
        } catch (RuntimeException e) {
            return false; // tags not bound yet
        }
    }

    @Nullable
    private static Container containerAt(StorageView view, BlockPos pos) {
        BlockEntity be = view.blockEntity(pos);
        return be instanceof Container container && !be.isRemoved() ? container : null;
    }

    private static Optional<BlockPos> partnerOf(BlockState state, BlockPos pos) {
        if (!(state.getBlock() instanceof ChestBlock) || !state.hasProperty(ChestBlock.TYPE)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
            return Optional.empty();
        }
        return Optional.of(pos.relative(ChestBlock.getConnectedDirection(state)));
    }

    /** The partner must be the same chest block, facing the same way, as the opposite half. */
    static boolean isMatchingHalf(BlockState half, @Nullable BlockState partner) {
        if (partner == null || partner.getBlock() != half.getBlock() || !partner.hasProperty(ChestBlock.TYPE)) {
            return false;
        }
        return partner.getValue(ChestBlock.TYPE) == half.getValue(ChestBlock.TYPE).getOpposite()
                && partner.getValue(ChestBlock.FACING) == half.getValue(ChestBlock.FACING);
    }

    /** Edible items in a container, without rolling a pending loot table or touching a slot. */
    static long countContainer(Container container) {
        if (container instanceof RandomizableContainerBlockEntity randomizable && hasPendingLoot(randomizable)) {
            return 0L; // nothing is stored until somebody opens it; reading it must not roll the loot
        }
        long total = 0L;
        int size = container.getContainerSize();
        for (int i = 0; i < size; i++) {
            total += edibleCount(container.getItem(i));
        }
        return total;
    }

    private static boolean hasPendingLoot(RandomizableContainerBlockEntity be) {
        if (be instanceof dev.otectus.mcaquests.mixin.RandomizableContainerAccessor accessor) {
            return accessor.mcaquests$getLootTable() != null;
        }
        try {
            // Plain-JVM unit tests run without Mixin class transformation; fall back safely there.
            return be.saveWithoutMetadata().contains(RandomizableContainerBlockEntity.LOOT_TABLE_TAG, Tag.TAG_STRING);
        } catch (RuntimeException e) {
            return true; // cannot tell: do not risk unpacking it
        }
    }

    static long countEdible(Iterable<ItemStack> stacks) {
        long total = 0L;
        for (ItemStack stack : stacks) {
            total += edibleCount(stack);
        }
        return total;
    }

    /** Forge food semantics: vanilla food, or an item whose stack-aware food properties say it is food. */
    static long edibleCount(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0L;
        }
        boolean edible;
        try {
            edible = stack.isEdible() || stack.getFoodProperties(null) != null;
        } catch (RuntimeException e) {
            edible = stack.isEdible();
        }
        return edible ? stack.getCount() : 0L;
    }

    /** FNV-1a over longs: stable across restarts and JVMs, unlike {@code hashCode}. */
    private static final class Fingerprint {
        private long hash = 0xcbf29ce484222325L;

        void add(long value) {
            for (int i = 0; i < 8; i++) {
                hash ^= (value >>> (i * 8)) & 0xFF;
                hash *= 0x100000001b3L;
            }
        }

        long value() {
            return hash == 0L ? 1L : hash;
        }
    }
}
