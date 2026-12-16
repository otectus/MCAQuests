package dev.otectus.mcaquests.block;

import com.mojang.serialization.MapCodec;
import dev.otectus.mcaquests.compat.McaCompat;
import dev.otectus.mcaquests.narrative.economy.SettlementRegistrySavedData;
import dev.otectus.mcaquests.network.S2COpenNoticeBoardPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.OptionalInt;

/**
 * Physical settlement Notice Board block (Runecraft §03): surfaces live uncovered demand locally or
 * dated remote board summaries without requiring villager menus. Strictly common/server-safe.
 */
public class NoticeBoardBlock extends BaseEntityBlock {

    public static final MapCodec<NoticeBoardBlock> CODEC = simpleCodec(NoticeBoardBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(1.0D, 0.0D, 1.0D, 15.0D, 16.0D, 15.0D);

    public NoticeBoardBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NoticeBoardBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer) || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.CONSUME;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof NoticeBoardBlockEntity board) {
            refresh(serverLevel, pos, board);
            var data = serverPlayer.getPersistentData();
            data.putLong("mcaquests:board_pos", pos.asLong());
            data.putString("mcaquests:board_key", board.settlementKey());
            data.remove("mcaquests:board_order");
            dev.otectus.mcaquests.narrative.economy.OrderSettlementLedger.get(serverLevel.getServer())
                    .orderByCause("pantry:" + board.settlementKey()).ifPresent(order -> {
                        data.putString("mcaquests:board_order", order.orderId());
                        data.putInt("McaQuestsBoardRevision", order.revision());
                    });
            var entries = board.buildEntries(serverLevel.getServer(), serverPlayer.getUUID());
            var corrections = board.buildBreadcrumbCorrections(serverLevel.getServer());
            PacketDistributor.sendToPlayer(serverPlayer,
                    S2COpenNoticeBoardPacket.fromBoard(board, entries, corrections));
        }
        return InteractionResult.CONSUME;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlocks.NOTICE_BOARD_BE.get(), (world, pos, current, board) -> {
            // Stagger village lookups. Unloaded boards do not force chunks or simulate attendance.
            if (Math.floorMod(world.getGameTime() + pos.hashCode(), 1200L) == 0L
                    && world instanceof ServerLevel serverLevel
                    && (!dev.otectus.mcaquests.McaQuestsConfig.COMMON.pauseCivicSimulationWhenEmpty.get()
                    || serverLevel.getServer().getPlayerCount() > 0)) {
                refresh(serverLevel, pos, board);
            }
        });
    }

    private static void refresh(ServerLevel serverLevel, BlockPos pos, NoticeBoardBlockEntity board) {
        if (board.boardMode() == NoticeBoardBlockEntity.BoardMode.LIVE_LOCAL) {
            OptionalInt nearest = McaCompat.findNearestVillageId(serverLevel, pos, 64);
            var ref = SettlementRegistrySavedData.get(serverLevel.getServer()).resolveOrRegister(
                    serverLevel.dimension().location(), nearest, null, pos, 64);
            String name = nearest.isPresent()
                    ? McaCompat.villageName(serverLevel, nearest.getAsInt()).orElse("")
                    : "";
            long day = dev.otectus.mcaquests.narrative.simulation.BusinessClockSavedData
                    .get(serverLevel.getServer()).currentBusinessDay();
            board.bindSettlement(ref.canonicalId(), name, NoticeBoardBlockEntity.BoardMode.LIVE_LOCAL, day);
            dev.otectus.mcaquests.narrative.economy.VillageEconomy.observe(serverLevel, pos, board.settlementKey());
        }
    }
}
