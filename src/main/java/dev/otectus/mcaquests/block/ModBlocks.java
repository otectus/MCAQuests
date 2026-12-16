package dev.otectus.mcaquests.block;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Physical world blocks and block entities introduced in 2.0.0 (Runecraft §03 / Stage 2 Advertise).
 */
public final class ModBlocks {

    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(McaQuests.MOD_ID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(McaQuests.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, McaQuests.MOD_ID);

    public static final DeferredBlock<NoticeBoardBlock> NOTICE_BOARD = BLOCKS.register(
            "notice_board",
            () -> new NoticeBoardBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).strength(2.0F).noOcclusion()));

    public static final DeferredItem<BlockItem> NOTICE_BOARD_ITEM = ITEMS.register(
            "notice_board",
            () -> new BlockItem(NOTICE_BOARD.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NoticeBoardBlockEntity>> NOTICE_BOARD_BE =
            BLOCK_ENTITIES.register("notice_board",
                    () -> BlockEntityType.Builder.of(NoticeBoardBlockEntity::new, NOTICE_BOARD.get()).build(null));

    private ModBlocks() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(ModBlocks::addCreativeTabContents);
    }

    private static void addCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(NOTICE_BOARD_ITEM.get());
        }
    }
}
