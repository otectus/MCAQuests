package dev.otectus.mcaquests.block;

import dev.otectus.mcaquests.McaQuests;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Physical world blocks and block entities introduced in 2.0.0 (Runecraft §03 / Stage 2 Advertise).
 */
public final class ModBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, McaQuests.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, McaQuests.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, McaQuests.MOD_ID);

    public static final RegistryObject<NoticeBoardBlock> NOTICE_BOARD = BLOCKS.register(
            "notice_board",
            () -> new NoticeBoardBlock(BlockBehaviour.Properties.copy(Blocks.OAK_PLANKS).strength(2.0F).noOcclusion()));

    public static final RegistryObject<Item> NOTICE_BOARD_ITEM = ITEMS.register(
            "notice_board",
            () -> new BlockItem(NOTICE_BOARD.get(), new Item.Properties()));

    public static final RegistryObject<BlockEntityType<NoticeBoardBlockEntity>> NOTICE_BOARD_BE =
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
            event.accept(NOTICE_BOARD_ITEM);
        }
    }
}
