package com.tsblocks.test;

import java.util.List;
import java.util.function.Consumer;

import com.tsblocks.TsBlocks;
import com.tsblocks.TsContent;
import com.tsblocks.block.SwitchBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** In-game tests for ts:switch_block. Run with {@code ./gradlew runGameTestServer}; only registered in dev/test environments. */
public final class SwitchBlockTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, TsBlocks.MODID);
    private static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath(TsBlocks.MODID, "empty_8x4x8");

    private static final List<DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>>> TESTS = List.of(
            FUNCTIONS.register("switch_ignores_other_redstone", () -> SwitchBlockTests::ignoresOtherRedstone),
            FUNCTIONS.register("switch_button_toggles", () -> SwitchBlockTests::buttonToggles),
            FUNCTIONS.register("switch_lever_holds_state", () -> SwitchBlockTests::leverHoldsState),
            FUNCTIONS.register("switch_cluster_single_active", () -> SwitchBlockTests::clusterSingleActive),
            FUNCTIONS.register("switch_output_all_but_front", () -> SwitchBlockTests::outputAllButFront),
            FUNCTIONS.register("switch_lever_priority_x", () -> SwitchBlockTests::leverPriorityX),
            FUNCTIONS.register("switch_lever_priority_z_then_y", () -> SwitchBlockTests::leverPriorityZThenY));

    private SwitchBlockTests() {
    }

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        FUNCTIONS.register(modEventBus);
        modEventBus.addListener(SwitchBlockTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(
                Identifier.fromNamespaceAndPath(TsBlocks.MODID, "default"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (var fn : TESTS) {
            event.registerTest(fn.getId(), new FunctionGameTestInstance(fn.getKey(), new TestData<>(env, STRUCTURE, 200, 0, true)));
        }
    }

    // ---------------------------------------------------------------- helpers

    /** A button or lever on the wall of the block it faces away from. */
    private static BlockState onWall(Block block, Direction facing) {
        return block.defaultBlockState()
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.WALL)
                .setValue(FaceAttachedHorizontalDirectionalBlock.FACING, facing);
    }

    private static BlockState switchFacing(Direction front) {
        return TsContent.SWITCH_BLOCK.get().defaultBlockState().setValue(SwitchBlock.FACING, front);
    }

    private static void assertActive(GameTestHelper helper, BlockPos pos, boolean active) {
        helper.assertBlockProperty(pos, SwitchBlock.ACTIVE, active);
    }

    // ---------------------------------------------------------------- tests

    /** Redstone that does not come from an attached button or lever leaves the switch alone. */
    private static void ignoresOtherRedstone(GameTestHelper helper) {
        BlockPos sw = new BlockPos(2, 1, 2);
        BlockPos poweredBlock = sw.west();
        helper.setBlock(sw, TsContent.SWITCH_BLOCK.get());
        helper.setBlock(sw.east(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(poweredBlock, Blocks.STONE);
        helper.setBlock(poweredBlock.west(), onWall(Blocks.OAK_BUTTON, Direction.WEST)); // button on a neighbour, not on the switch
        helper.startSequence()
                .thenExecute(() -> helper.pressButton(poweredBlock.west()))
                .thenExecuteAfter(2, () -> assertActive(helper, sw, false))
                .thenSucceed();
    }

    /** A button attached to the switch toggles it on each press; the release does nothing. */
    private static void buttonToggles(GameTestHelper helper) {
        BlockPos sw = new BlockPos(2, 1, 2);
        BlockPos button = sw.east();
        helper.setBlock(sw, TsContent.SWITCH_BLOCK.get());
        helper.setBlock(button, onWall(Blocks.OAK_BUTTON, Direction.EAST));
        helper.startSequence()
                .thenExecute(() -> helper.pressButton(button))
                .thenExecuteAfter(1, () -> assertActive(helper, sw, true))
                .thenIdle(40) // oak button releases after 30 ticks
                .thenExecute(() -> {
                    helper.assertBlockProperty(button, ButtonBlock.POWERED, false);
                    assertActive(helper, sw, true);
                })
                .thenExecute(() -> helper.pressButton(button))
                .thenExecuteAfter(1, () -> assertActive(helper, sw, false))
                .thenSucceed();
    }

    /** A lever attached to the switch: on activates it, off deactivates it. */
    private static void leverHoldsState(GameTestHelper helper) {
        BlockPos sw = new BlockPos(2, 1, 2);
        BlockPos lever = sw.above();
        helper.setBlock(sw, TsContent.SWITCH_BLOCK.get());
        helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        helper.startSequence()
                .thenExecute(() -> helper.pullLever(lever))
                .thenExecuteAfter(1, () -> assertActive(helper, sw, true))
                .thenExecute(() -> helper.pullLever(lever))
                .thenExecuteAfter(1, () -> assertActive(helper, sw, false))
                .thenSucceed();
    }

    /** Only one switch in a connected cluster is active; activating one turns the others off. */
    private static void clusterSingleActive(GameTestHelper helper) {
        BlockPos a = new BlockPos(1, 1, 2);
        BlockPos b = new BlockPos(2, 1, 2);
        BlockPos c = new BlockPos(3, 1, 2);
        BlockPos lone = new BlockPos(6, 1, 2); // separate cluster, unaffected
        for (BlockPos p : new BlockPos[] {a, b, c, lone}) {
            helper.setBlock(p, TsContent.SWITCH_BLOCK.get());
            helper.setBlock(p.north(), onWall(Blocks.OAK_BUTTON, Direction.NORTH));
        }
        BlockPos leverOnB = b.south();
        helper.setBlock(leverOnB, onWall(Blocks.LEVER, Direction.SOUTH));
        helper.startSequence()
                .thenExecute(() -> helper.pressButton(a.north()))
                .thenExecute(() -> helper.pressButton(lone.north()))
                .thenExecuteAfter(1, () -> {
                    assertActive(helper, a, true);
                    assertActive(helper, lone, true);
                })
                .thenExecute(() -> helper.pressButton(c.north()))
                .thenExecuteAfter(1, () -> {
                    assertActive(helper, a, false);
                    assertActive(helper, b, false);
                    assertActive(helper, c, true);
                    assertActive(helper, lone, true);
                })
                .thenExecute(() -> helper.pullLever(leverOnB))
                .thenExecuteAfter(1, () -> {
                    assertActive(helper, a, false);
                    assertActive(helper, b, true);
                    assertActive(helper, c, false);
                })
                .thenSucceed();
    }

    /**
     * Several levers on in one cluster: the block with the largest x wins, regardless of order; buttons
     * are ignored while a lever is on; switching the winner's lever off hands over to the next one.
     */
    private static void leverPriorityX(GameTestHelper helper) {
        BlockPos a = new BlockPos(1, 1, 2);
        BlockPos b = new BlockPos(2, 1, 2);
        BlockPos c = new BlockPos(3, 1, 2);
        for (BlockPos p : new BlockPos[] {a, b, c}) {
            helper.setBlock(p, TsContent.SWITCH_BLOCK.get());
            helper.setBlock(p.north(), onWall(Blocks.LEVER, Direction.NORTH));
            helper.setBlock(p.south(), onWall(Blocks.OAK_BUTTON, Direction.SOUTH));
        }
        helper.startSequence()
                .thenExecute(() -> helper.pullLever(a.north()))
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, a, a, b, c))
                .thenExecute(() -> helper.pullLever(c.north()))
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, c, a, b, c))
                .thenExecute(() -> helper.pullLever(b.north())) // lower x than c: c keeps it
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, c, a, b, c))
                .thenExecute(() -> helper.pressButton(a.south())) // levers win: ignored
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, c, a, b, c))
                .thenIdle(35) // let the button release
                .thenExecute(() -> helper.pullLever(c.north())) // c off: b is next
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, b, a, b, c))
                .thenExecute(() -> helper.pullLever(b.north())) // b off: a is next
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, a, a, b, c))
                .thenExecute(() -> helper.pullLever(a.north())) // last lever off: nothing active
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, null, a, b, c))
                .thenExecute(() -> helper.pressButton(b.south())) // no levers on: buttons work again
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, b, a, b, c))
                .thenSucceed();
    }

    /** With equal x, larger z beats larger y; removing the winning block hands over to the next lever block. */
    private static void leverPriorityZThenY(GameTestHelper helper) {
        BlockPos base = new BlockPos(2, 1, 2);
        BlockPos higherZ = base.south(); // (2, 1, 3)
        BlockPos higherY = base.above(); // (2, 2, 2)
        for (BlockPos p : new BlockPos[] {base, higherZ, higherY}) {
            helper.setBlock(p, TsContent.SWITCH_BLOCK.get());
            helper.setBlock(p.west(), onWall(Blocks.LEVER, Direction.WEST));
        }
        helper.startSequence()
                .thenExecute(() -> {
                    helper.pullLever(base.west());
                    helper.pullLever(higherY.west());
                })
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, higherY, base, higherZ, higherY)) // y breaks the tie
                .thenExecute(() -> helper.pullLever(higherZ.west()))
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, higherZ, base, higherZ, higherY)) // z beats y
                .thenExecute(() -> helper.setBlock(higherZ, Blocks.AIR)) // winner removed
                .thenExecuteAfter(1, () -> assertOnlyActive(helper, higherY, base, higherY))
                .thenSucceed();
    }

    /** Asserts that {@code expected} (or none, if null) is the only active block among {@code members}. */
    private static void assertOnlyActive(GameTestHelper helper, @org.jspecify.annotations.Nullable BlockPos expected, BlockPos... members) {
        for (BlockPos p : members) {
            assertActive(helper, p, p.equals(expected));
        }
    }

    /** An active switch powers neighbours on every face except the front, including redstone dust. */
    private static void outputAllButFront(GameTestHelper helper) {
        BlockPos sw = new BlockPos(2, 1, 2);
        BlockPos frontLamp = sw.north();
        BlockPos sideLamp = sw.west();
        BlockPos dust = sw.east();
        BlockPos button = sw.south();
        helper.setBlock(sw, switchFacing(Direction.NORTH));
        helper.setBlock(frontLamp, Blocks.REDSTONE_LAMP);
        helper.setBlock(sideLamp, Blocks.REDSTONE_LAMP);
        helper.setBlock(dust.below(), Blocks.STONE);
        helper.setBlock(dust, Blocks.REDSTONE_WIRE);
        helper.setBlock(button, onWall(Blocks.OAK_BUTTON, Direction.SOUTH));
        helper.startSequence()
                .thenExecute(() -> helper.pressButton(button))
                .thenExecuteAfter(2, () -> {
                    assertActive(helper, sw, true);
                    helper.assertBlockProperty(sideLamp, RedstoneLampBlock.LIT, true);
                    helper.assertBlockProperty(dust, RedstoneWireBlock.POWER, 15);
                    helper.assertBlockProperty(frontLamp, RedstoneLampBlock.LIT, false);
                })
                .thenSucceed();
    }
}
