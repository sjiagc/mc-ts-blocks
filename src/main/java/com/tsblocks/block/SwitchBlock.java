package com.tsblocks.block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;

/**
 * A switch that is active or inactive, with a front face.
 *
 * <ul>
 *   <li>Only buttons and levers attached to the block change its state; other redstone is ignored.</li>
 *   <li>Adjacent switch blocks form a cluster; at most one block in a cluster is active.</li>
 *   <li>Levers win: while any block in the cluster has its lever on, the active block is the
 *       lever-on block with the largest x, then largest z, then largest y. Buttons do nothing then.</li>
 *   <li>With every lever in the cluster off, a button toggles its block; activating it deactivates
 *       the rest of the cluster.</li>
 *   <li>An active block emits a redstone signal of 15 from every face except its front.</li>
 *   <li>When placed, the front faces the player.</li>
 * </ul>
 */
public class SwitchBlock extends Block {
    /** The front face: the one face that does not emit a signal. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    /** Whether an attached lever was on at the last update, for edge detection. */
    public static final BooleanProperty LEVER = BooleanProperty.create("lever");
    /** Whether an attached button was pressed at the last update, for edge detection. */
    public static final BooleanProperty PRESSED = BooleanProperty.create("pressed");

    /** Upper bound on cluster size walked by the flood fill, to keep huge structures cheap. */
    private static final int MAX_CLUSTER_SIZE = 4096;

    public SwitchBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ACTIVE, false)
                .setValue(LEVER, false)
                .setValue(PRESSED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE, LEVER, PRESSED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    // ---------------------------------------------------------------- inputs

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (!level.isClientSide()) {
            this.updateInputs(state, level, pos);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        // Placing this block may merge clusters that each had an active block.
        this.resolveCluster(level, pos);
        this.updateInputs(level.getBlockState(pos), level, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // Removing a block may split its cluster or remove the lever block that was winning it.
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = pos.relative(direction);
            if (level.getBlockState(neighborPos).is(this)) {
                this.resolveCluster(level, neighborPos);
            }
        }
    }

    private void updateInputs(BlockState state, Level level, BlockPos pos) {
        boolean lever = false;
        boolean pressed = false;

        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = pos.relative(direction);
            BlockState neighbor = level.getBlockState(neighborPos);
            if (!isAttachedTo(neighbor, neighborPos, pos)) {
                continue;
            }
            if (neighbor.getBlock() instanceof LeverBlock) {
                lever |= neighbor.getValue(LeverBlock.POWERED);
            } else if (neighbor.getBlock() instanceof ButtonBlock) {
                pressed |= neighbor.getValue(ButtonBlock.POWERED);
            }
        }

        boolean leverChanged = lever != state.getValue(LEVER);
        boolean buttonPressed = pressed && !state.getValue(PRESSED);

        // Record the inputs first: the cluster logic below reads LEVER back from the level.
        BlockState newState = state.setValue(LEVER, lever).setValue(PRESSED, pressed);
        if (newState != state) {
            level.setBlock(pos, newState, Block.UPDATE_ALL);
        }

        if (leverChanged || buttonPressed) {
            List<BlockPos> cluster = this.findCluster(level, pos);
            if (this.applyLeverWinner(level, cluster)) {
                return; // a lever is on somewhere in the cluster: levers win, buttons are ignored
            }
            if (leverChanged) {
                setActive(level, pos, false); // this block's lever was the last one on and just went off
            }
            if (buttonPressed) {
                boolean activate = !level.getBlockState(pos).getValue(ACTIVE);
                setActive(level, pos, activate);
                if (activate) {
                    deactivateAllBut(level, cluster, pos);
                }
            }
        }
    }

    /** Whether {@code state} at {@code attachedPos} is a button or lever mounted on the block at {@code target}. */
    private static boolean isAttachedTo(BlockState state, BlockPos attachedPos, BlockPos target) {
        if (!(state.getBlock() instanceof ButtonBlock || state.getBlock() instanceof LeverBlock)) {
            return false;
        }
        Direction towardsSupport = switch (state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE)) {
            case FLOOR -> Direction.DOWN;
            case CEILING -> Direction.UP;
            case WALL -> state.getValue(FaceAttachedHorizontalDirectionalBlock.FACING).getOpposite();
        };
        return attachedPos.relative(towardsSupport).equals(target);
    }

    // ---------------------------------------------------------------- cluster

    /** Every switch block connected to {@code start} through face-adjacent switch blocks, including itself. */
    private List<BlockPos> findCluster(Level level, BlockPos start) {
        List<BlockPos> cluster = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && cluster.size() < MAX_CLUSTER_SIZE) {
            BlockPos current = queue.poll();
            cluster.add(current);
            for (Direction direction : Direction.values()) {
                BlockPos next = current.relative(direction);
                if (seen.add(next) && level.getBlockState(next).is(this)) {
                    queue.add(next);
                }
            }
        }
        return cluster;
    }

    /** Priority among lever-held blocks: largest x, then largest z, then largest y. */
    private static final Comparator<BlockPos> LEVER_PRIORITY = Comparator
            .<BlockPos>comparingInt(p -> p.getX())
            .thenComparingInt(p -> p.getZ())
            .thenComparingInt(p -> p.getY());

    /**
     * If any block in the cluster has its lever on, makes the highest-priority one the only active block.
     *
     * @return whether a lever was on, i.e. whether levers decided the cluster's state
     */
    private boolean applyLeverWinner(Level level, List<BlockPos> cluster) {
        BlockPos winner = cluster.stream()
                .filter(p -> level.getBlockState(p).getValue(LEVER))
                .max(LEVER_PRIORITY)
                .orElse(null);
        if (winner == null) {
            return false;
        }
        deactivateAllBut(level, cluster, winner);
        setActive(level, winner, true);
        return true;
    }

    /** Restores the cluster rules for the cluster containing {@code pos}, after it was merged or split. */
    private void resolveCluster(Level level, BlockPos pos) {
        List<BlockPos> cluster = this.findCluster(level, pos);
        if (this.applyLeverWinner(level, cluster)) {
            return;
        }
        // No levers on: keep at most one (button-activated) block active.
        cluster.stream()
                .filter(p -> level.getBlockState(p).getValue(ACTIVE))
                .findFirst()
                .ifPresent(keep -> deactivateAllBut(level, cluster, keep));
    }

    private static void deactivateAllBut(Level level, List<BlockPos> cluster, BlockPos keep) {
        for (BlockPos member : cluster) {
            if (!member.equals(keep)) {
                setActive(level, member, false);
            }
        }
    }

    private static void setActive(Level level, BlockPos pos, boolean active) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SwitchBlock && state.getValue(ACTIVE) != active) {
            level.setBlock(pos, state.setValue(ACTIVE, active), Block.UPDATE_ALL);
        }
    }

    // ---------------------------------------------------------------- output

    /**
     * Whether a signal query with this {@code direction} comes from the neighbour on the front face.
     * Vanilla passes a direction pointing from the receiving block towards this one, so the front
     * neighbour asks with {@code FACING.getOpposite()}.
     */
    private static boolean isFront(BlockState state, @Nullable Direction direction) {
        return direction == state.getValue(FACING).getOpposite();
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(ACTIVE) ? 15 : 0;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return isFront(state, direction) ? 0 : this.ownSignal(state, level, pos);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
        return direction != null && !isFront(state, direction);
    }
}
