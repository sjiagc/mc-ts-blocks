package ts.mc.blocks;

import java.util.List;
import java.util.Set;

import ts.mc.blocks.block.WireBlock;

import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Client-only setup. Never loaded on a dedicated server. */
@EventBusSubscriber(modid = TsBlocks.MODID, value = Dist.CLIENT)
public final class TsBlocksClient {
    private TsBlocksClient() {
    }

    /** Tints ts:wire by its power, with the same colours as redstone dust. */
    @SubscribeEvent
    static void registerBlockTints(RegisterColorHandlersEvent.BlockTintSources event) {
        event.register(List.of(new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return RedstoneWireBlock.getColorForPower(state.getValue(WireBlock.POWER));
            }

            @Override
            public Set<Property<?>> relevantProperties() {
                return Set.of(WireBlock.POWER);
            }
        }), TsContent.WIRE.get());
    }
}
