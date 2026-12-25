package ts.mc.blocks;

import ts.mc.blocks.block.SwitchBlock;
import ts.mc.blocks.block.WireBlock;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Content registered under the "ts" namespace (e.g. ts:switch_block), separate from the mod id "ts_blocks". */
public final class TsContent {
    public static final String NAMESPACE = "ts";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(NAMESPACE);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(NAMESPACE);

    public static final DeferredBlock<SwitchBlock> SWITCH_BLOCK = BLOCKS.registerBlock("switch_block", SwitchBlock::new, p -> p
            .mapColor(MapColor.METAL)
            .strength(1.5f, 6.0f)
            .sound(SoundType.METAL)
            .lightLevel(state -> state.getValue(SwitchBlock.ACTIVE) ? 9 : 0)
            // Not a conductor, so an attached button's strong power does not pass through to neighbours.
            .isRedstoneConductor((state, level, pos) -> false));
    public static final DeferredItem<BlockItem> SWITCH_BLOCK_ITEM = ITEMS.registerSimpleBlockItem("switch_block", SWITCH_BLOCK);

    /** Redstone-like wire that links to at most two neighbours. Block and item are both ts:wire. */
    public static final DeferredBlock<WireBlock> WIRE = BLOCKS.registerBlock("wire", WireBlock::new, p -> p
            .noCollision()
            .instabreak()
            .pushReaction(PushReaction.POPPED));
    public static final DeferredItem<BlockItem> WIRE_ITEM = ITEMS.registerSimpleBlockItem("wire", WIRE);

    private TsContent() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
    }
}
