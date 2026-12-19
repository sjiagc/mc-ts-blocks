package com.tsblocks.test;

import java.util.List;
import java.util.function.Consumer;

import com.tsblocks.TsBlocks;
import com.tsblocks.TsContent;
import com.tsblocks.block.SwitchBlock;
import com.tsblocks.block.WireBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** In-game tests for ts:wire. Run with {@code ./gradlew runGameTestServer}; only registered in dev/test environments. */
public final class WireTests {
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, TsBlocks.MODID);
    private static final Identifier STRUCTURE = Identifier.fromNamespaceAndPath(TsBlocks.MODID, "empty_8x4x8");

    private static final List<DeferredHolder<Consumer<GameTestHelper>, Consumer<GameTestHelper>>> TESTS = List.of(
            FUNCTIONS.register("wire_line_no_loss", () -> WireTests::lineNoLoss),
            FUNCTIONS.register("wire_loop_turns_off", () -> WireTests::loopTurnsOff),
            FUNCTIONS.register("wire_no_t_junction", () -> WireTests::noTJunction),
            FUNCTIONS.register("wire_right_click_turns", () -> WireTests::rightClickTurns),
            FUNCTIONS.register("wire_prefers_wire", () -> WireTests::prefersWire),
            FUNCTIONS.register("wire_steps_up", () -> WireTests::stepsUp),
            FUNCTIONS.register("wire_powers_lamp_and_switch_drives_it", () -> WireTests::powersLampAndSwitchDrivesIt));

    private WireTests() {
    }

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        FUNCTIONS.register(modEventBus);
        modEventBus.addListener(WireTests::registerTests);
    }

    private static void registerTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(
                Identifier.fromNamespaceAndPath(TsBlocks.MODID, "wire"), new TestEnvironmentDefinition.AllOf(List.of()));
        for (var fn : TESTS) {
            event.registerTest(fn.getId(), new FunctionGameTestInstance(fn.getKey(), new TestData<>(env, STRUCTURE, 100, 0, true)));
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static void wire(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, TsContent.WIRE.get());
    }

    private static void assertPower(GameTestHelper helper, BlockPos pos, int power) {
        helper.assertBlockProperty(pos, WireBlock.POWER, power);
    }

    private static void assertSide(GameTestHelper helper, BlockPos pos, Direction direction, RedstoneSide side) {
        helper.assertBlockProperty(pos, WireBlock.side(direction), side);
    }

    // ---------------------------------------------------------------- tests

    /** A straight line carries the full signal along its length and goes dark when the source is removed. */
    private static void lineNoLoss(GameTestHelper helper) {
        floor(helper);
        BlockPos source = new BlockPos(1, 1, 2);
        BlockPos w1 = new BlockPos(2, 1, 2);
        BlockPos w2 = new BlockPos(3, 1, 2);
        BlockPos w3 = new BlockPos(4, 1, 2);
        wire(helper, w1);
        wire(helper, w2);
        wire(helper, w3);
        helper.startSequence()
                .thenExecute(() -> helper.setBlock(source, Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(1, () -> {
                    assertPower(helper, w1, 15);
                    assertPower(helper, w2, 15);
                    assertPower(helper, w3, 15);
                })
                .thenExecute(() -> helper.setBlock(source, Blocks.AIR))
                .thenExecuteAfter(1, () -> {
                    assertPower(helper, w1, 0);
                    assertPower(helper, w2, 0);
                    assertPower(helper, w3, 0);
                })
                .thenSucceed();
    }

    /** A wire placed beside the middle of a line cannot link to it: no T junction, and it stays unpowered. */
    private static void noTJunction(GameTestHelper helper) {
        floor(helper);
        BlockPos west = new BlockPos(2, 1, 2);
        BlockPos middle = new BlockPos(3, 1, 2);
        BlockPos east = new BlockPos(4, 1, 2);
        BlockPos branch = middle.south();
        wire(helper, west);
        wire(helper, middle);
        wire(helper, east);
        helper.startSequence()
                .thenExecute(() -> wire(helper, branch))
                .thenExecute(() -> helper.setBlock(west.west(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(1, () -> {
                    assertSide(helper, middle, Direction.WEST, RedstoneSide.SIDE);
                    assertSide(helper, middle, Direction.EAST, RedstoneSide.SIDE);
                    assertSide(helper, middle, Direction.SOUTH, RedstoneSide.NONE);
                    assertSide(helper, branch, Direction.NORTH, RedstoneSide.NONE);
                    assertPower(helper, middle, 15);
                    assertPower(helper, branch, 0);
                })
                .thenSucceed();
    }

    /**
     * Three wires in an L: the bend is straight by default and will not turn the corner; right-clicking
     * it switches to turning mode and it links both ways; right-clicking again straightens it, keeping
     * one of its two links by N, E, S, W order (south, to {@code c}) and dropping the other.
     */
    private static void rightClickTurns(GameTestHelper helper) {
        floor(helper);
        BlockPos a = new BlockPos(2, 1, 2);
        BlockPos bend = new BlockPos(3, 1, 2);
        BlockPos c = new BlockPos(3, 1, 3);
        wire(helper, a);
        wire(helper, bend);
        wire(helper, c);
        helper.setBlock(a.west(), Blocks.REDSTONE_BLOCK);
        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockProperty(bend, WireBlock.TURNING, false);
                    assertSide(helper, bend, Direction.WEST, RedstoneSide.SIDE);
                    assertSide(helper, bend, Direction.SOUTH, RedstoneSide.NONE);
                    assertSide(helper, c, Direction.NORTH, RedstoneSide.NONE);
                    assertPower(helper, c, 0);
                })
                .thenExecute(() -> helper.useBlock(bend))
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockProperty(bend, WireBlock.TURNING, true);
                    assertSide(helper, bend, Direction.WEST, RedstoneSide.SIDE);
                    assertSide(helper, bend, Direction.SOUTH, RedstoneSide.SIDE);
                    assertSide(helper, c, Direction.NORTH, RedstoneSide.SIDE);
                    assertPower(helper, c, 15);
                })
                .thenExecute(() -> helper.useBlock(bend))
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockProperty(bend, WireBlock.TURNING, false);
                    assertSide(helper, bend, Direction.SOUTH, RedstoneSide.SIDE);
                    assertSide(helper, bend, Direction.WEST, RedstoneSide.NONE);
                    assertSide(helper, a, Direction.EAST, RedstoneSide.NONE);
                    assertPower(helper, a, 15);
                    assertPower(helper, c, 0);
                })
                .thenSucceed();
    }

    /**
     * A wire linked to a switch block drops that link for a wire placed next to it (straight mode cannot
     * do both), and keeps the wire link when the switch would fit again.
     */
    private static void prefersWire(GameTestHelper helper) {
        floor(helper);
        BlockPos w = new BlockPos(3, 1, 3);
        BlockPos sw = w.east();
        BlockPos other = w.north();
        helper.setBlock(sw, TsContent.SWITCH_BLOCK.get().defaultBlockState().setValue(SwitchBlock.FACING, Direction.SOUTH));
        wire(helper, w);
        helper.startSequence()
                .thenExecute(() -> assertSide(helper, w, Direction.EAST, RedstoneSide.SIDE))
                .thenExecute(() -> wire(helper, other))
                .thenExecuteAfter(1, () -> {
                    assertSide(helper, w, Direction.NORTH, RedstoneSide.SIDE);
                    assertSide(helper, w, Direction.EAST, RedstoneSide.NONE);
                    assertSide(helper, other, Direction.SOUTH, RedstoneSide.SIDE);
                })
                .thenSucceed();
    }

    /** A wire links to a wire on top of the next block (climbing its side) and passes the signal up. */
    private static void stepsUp(GameTestHelper helper) {
        floor(helper);
        BlockPos low = new BlockPos(2, 1, 2);
        BlockPos step = new BlockPos(3, 1, 2);
        BlockPos high = step.above();
        helper.setBlock(step, Blocks.STONE);
        wire(helper, low);
        wire(helper, high);
        helper.startSequence()
                .thenExecute(() -> helper.setBlock(low.west(), Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(1, () -> {
                    assertSide(helper, low, Direction.EAST, RedstoneSide.UP);
                    assertSide(helper, high, Direction.WEST, RedstoneSide.SIDE);
                    assertPower(helper, low, 15);
                    assertPower(helper, high, 15);
                })
                .thenSucceed();
    }

    /** An active switch block feeds the wire with 15, carried without loss; the wire's open end powers a lamp straight ahead. */
    private static void powersLampAndSwitchDrivesIt(GameTestHelper helper) {
        floor(helper);
        BlockPos sw = new BlockPos(1, 1, 2);
        BlockPos w1 = new BlockPos(2, 1, 2);
        BlockPos w2 = new BlockPos(3, 1, 2);
        BlockPos lamp = new BlockPos(4, 1, 2);
        BlockPos lever = sw.above();
        helper.setBlock(sw, TsContent.SWITCH_BLOCK.get().defaultBlockState().setValue(SwitchBlock.FACING, Direction.NORTH));
        helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        helper.setBlock(lamp, Blocks.REDSTONE_LAMP);
        wire(helper, w1);
        wire(helper, w2);
        helper.startSequence()
                .thenExecute(() -> helper.pullLever(lever))
                .thenExecuteAfter(1, () -> {
                    assertPower(helper, w1, 15);
                    assertPower(helper, w2, 15);
                    helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true);
                    int toLamp = helper.getLevel().getSignal(helper.absolutePos(w2), Direction.WEST);
                    if (toLamp != 15) {
                        helper.fail("Expected the wire to give the lamp 15, got " + toLamp, lamp);
                    }
                })
                .thenExecute(() -> helper.pullLever(lever))
                .thenExecuteAfter(1, () -> assertPower(helper, w2, 0))
                .thenExecuteAfter(6, () -> helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, false))
                .thenSucceed();
    }

    /** A closed ring of wires is powered by a source beside it and goes fully dark once the source is removed. */
    private static void loopTurnsOff(GameTestHelper helper) {
        floor(helper);
        BlockPos[] ring = {new BlockPos(2, 1, 2), new BlockPos(3, 1, 2), new BlockPos(3, 1, 3), new BlockPos(2, 1, 3)};
        for (BlockPos p : ring) {
            helper.setBlock(p, TsContent.WIRE.get().defaultBlockState().setValue(WireBlock.TURNING, true));
        }
        BlockPos source = ring[0].west();
        helper.startSequence()
                .thenExecute(() -> helper.setBlock(source, Blocks.REDSTONE_BLOCK))
                .thenExecuteAfter(1, () -> {
                    for (BlockPos p : ring) {
                        assertPower(helper, p, 15);
                    }
                    assertSide(helper, ring[0], Direction.EAST, RedstoneSide.SIDE);
                    assertSide(helper, ring[0], Direction.SOUTH, RedstoneSide.SIDE);
                })
                .thenExecute(() -> helper.setBlock(source, Blocks.AIR))
                .thenExecuteAfter(1, () -> {
                    for (BlockPos p : ring) {
                        assertPower(helper, p, 0);
                    }
                })
                .thenSucceed();
    }
}
