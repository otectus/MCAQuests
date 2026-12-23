package dev.otectus.mcaquests.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A controlled village storage for tests (2.0.5): real chest block states and real
 * {@link ChestBlockEntity}s placed at positions, the block maps MCA would report for its storage
 * buildings, and MCA's tax queue. Stands in for a world and MCA, which unit tests cannot load.
 */
public final class FoodStorageFixture implements VillageFoodReader.StorageView {

    private final Map<BlockPos, BlockState> states = new HashMap<>();
    private final Map<BlockPos, BlockEntity> entities = new HashMap<>();
    private final Set<BlockPos> unloaded = new HashSet<>();
    private final Map<Integer, Map<ResourceLocation, List<BlockPos>>> buildings = new LinkedHashMap<>();
    private final List<ItemStack> buffer = new ArrayList<>();

    /** A single chest at {@code pos}, recorded in building {@code buildingId}. */
    public ChestBlockEntity chest(int buildingId, BlockPos pos) {
        BlockState state = Blocks.CHEST.defaultBlockState();
        return place(buildingId, pos, state, true);
    }

    /** A double chest: the left half at {@code pos} facing north, the right half to its west. */
    public ChestBlockEntity[] doubleChest(int buildingId, BlockPos pos, boolean recordBoth) {
        BlockState left = Blocks.CHEST.defaultBlockState()
                .setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT);
        BlockPos partnerPos = pos.relative(ChestBlock.getConnectedDirection(left));
        BlockState right = left.setValue(ChestBlock.TYPE, ChestType.RIGHT);
        ChestBlockEntity a = place(buildingId, pos, left, true);
        ChestBlockEntity b = place(buildingId, partnerPos, right, recordBoth);
        return new ChestBlockEntity[]{a, b};
    }

    public ChestBlockEntity place(int buildingId, BlockPos pos, BlockState state, boolean record) {
        ChestBlockEntity be = new ChestBlockEntity(pos, state);
        states.put(pos, state);
        entities.put(pos, be);
        if (record) {
            record(buildingId, state.getBlock(), pos);
        }
        return be;
    }

    /** A barrel (a container MCA's storage type does not use), optionally recorded in the map. */
    public BarrelBlockEntity barrel(int buildingId, BlockPos pos, boolean record) {
        BlockState state = Blocks.BARREL.defaultBlockState();
        BarrelBlockEntity be = new BarrelBlockEntity(pos, state);
        states.put(pos, state);
        entities.put(pos, be);
        if (record) {
            record(buildingId, Blocks.BARREL, pos);
        }
        return be;
    }

    /** Records a non-container block (a lectern) in the building's map. */
    public void lectern(int buildingId, BlockPos pos) {
        states.put(pos, Blocks.LECTERN.defaultBlockState());
        record(buildingId, Blocks.LECTERN, pos);
    }

    public void record(int buildingId, Block block, BlockPos pos) {
        buildings.computeIfAbsent(buildingId, id -> new LinkedHashMap<>())
                .computeIfAbsent(BuiltInRegistries.BLOCK.getKey(block), id -> new ArrayList<>())
                .add(pos);
    }

    public void building(int buildingId) {
        buildings.computeIfAbsent(buildingId, id -> new LinkedHashMap<>());
    }

    public void removeBuilding(int buildingId) {
        buildings.remove(buildingId);
    }

    public void unload(BlockPos pos) {
        unloaded.add(pos);
    }

    public void reload(BlockPos pos) {
        unloaded.remove(pos);
    }

    /** The block is gone but MCA's map still lists it (MCA has not rescanned yet). */
    public void breakBlock(BlockPos pos) {
        states.put(pos, Blocks.AIR.defaultBlockState());
        entities.remove(pos);
    }

    /** The block is still there but its block entity is missing. */
    public void dropBlockEntity(BlockPos pos) {
        entities.remove(pos);
    }

    public ChestBlockEntity blockEntityAt(BlockPos pos) {
        return (ChestBlockEntity) entities.get(pos);
    }

    public List<ItemStack> buffer() {
        return buffer;
    }

    public static ItemStack bread(int count) {
        return new ItemStack(Items.BREAD, count);
    }

    public static ItemStack emeralds(int count) {
        return new ItemStack(Items.EMERALD, count);
    }

    public VillageFoodReading read() {
        List<VillageFoodReader.StorageBuilding> list = new ArrayList<>();
        buildings.forEach((id, map) -> list.add(new VillageFoodReader.StorageBuilding(id, map)));
        return VillageFoodReader.read(this, list, buffer);
    }

    @Override
    public boolean isLoaded(BlockPos pos) {
        return !unloaded.contains(pos);
    }

    @Override
    public BlockState state(BlockPos pos) {
        return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    @Override
    public BlockEntity blockEntity(BlockPos pos) {
        return entities.get(pos);
    }
}
