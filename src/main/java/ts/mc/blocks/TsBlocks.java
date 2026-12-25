package ts.mc.blocks;

import ts.mc.blocks.test.RecipeTests;
import ts.mc.blocks.test.SwitchBlockTests;
import ts.mc.blocks.test.WireTests;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Entry point of the TS Blocks mod. Its blocks and items live in the "ts" namespace, see {@link TsContent}. */
@Mod(TsBlocks.MODID)
public class TsBlocks {
    /** Must match the mod id in META-INF/neoforge.mods.toml. */
    public static final String MODID = "ts_blocks";

    private static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    /** The mod's own creative tab, placed after the combat tab. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.ts_blocks"))
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> TsContent.SWITCH_BLOCK_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(TsContent.SWITCH_BLOCK_ITEM.get());
                output.accept(TsContent.WIRE_ITEM.get());
            })
            .build());

    public TsBlocks(IEventBus modEventBus) {
        TsContent.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        modEventBus.addListener(TsBlocks::addToVanillaTabs);

        // In-game tests; they only register in dev and game test runs.
        SwitchBlockTests.register(modEventBus);
        WireTests.register(modEventBus);
        RecipeTests.register(modEventBus);
    }

    /** Also lists the mod's redstone items in the vanilla Redstone Blocks tab. */
    private static void addToVanillaTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(TsContent.SWITCH_BLOCK_ITEM);
            event.accept(TsContent.WIRE_ITEM);
        }
    }
}
