package ts.mc.blocks.block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A redstone-like wire that links to at most two neighbours, so it forms lines and corners but never
 * T or + junctions.
 *
 * <ul>
 *   <li>Modes, toggled by right-click: in straight mode (the default) the wire is a line along its
 *       {@link #AXIS}, which is set from the placing player's facing and never changes by itself. It
 *       links only along that axis, and always points (and powers) both ways along it. In turning mode
 *       its two links must form a corner, chosen automatically; the axis is kept for when it is
 *       straightened again.</li>
 *   <li>Links: the side properties hold the wire's real links (at most two). Of the link sets the mode
 *       allows, the wire picks the best by, in order: existing wire links kept, wire links, links to
 *       wires already pointing back, existing links to other blocks kept, links in total, and then
 *       N, E, S, W order. So other wires take priority over other blocks, and established wire lines
 *       stay stable.</li>
 *   <li>Links can go to another wire on the same level, one block up or down (like dust), or to a
 *       redstone component that redstone dust would connect to. It does not interact with vanilla
 *       redstone dust.</li>
 *   <li>Power, 0 to 15, without loss: linked wires form a network that all carries the strongest
 *       input any member receives, however long it is.</li>
 *   <li>Output: the wire powers the block below it and the blocks it points into.</li>
 * </ul>
 */
public class WireBlock extends Block {
    public static final EnumProperty<RedstoneSide> NORTH = BlockStateProperties.NORTH_REDSTONE;
    public static final EnumProperty<RedstoneSide> EAST = BlockStateProperties.EAST_REDSTONE;
    public static final EnumProperty<RedstoneSide> SOUTH = BlockStateProperties.SOUTH_REDSTONE;
    public static final EnumProperty<RedstoneSide> WEST = BlockStateProperties.WEST_REDSTONE;
    public static final int MAX_POWER = 15;
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    /** False: straight mode, links on opposite sides. True: turning mode, links form a corner. */
    public static final BooleanProperty TURNING = BooleanProperty.create("turning");
    /** The straight wire's direction: X (east-west) or Z (north-south), from the placing player's facing. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final int MAX_LINKS = 2;
    /** Upper bound on wires walked per network update, to keep huge networks cheap. */
    private static final int MAX_NETWORK_SIZE = 4096;

    private static final Map<Direction, EnumProperty<RedstoneSide>> SIDES = new EnumMap<>(Map.of(
            Direction.NORTH, NORTH, Direction.EAST, EAST, Direction.SOUTH, SOUTH, Direction.WEST, WEST));

    private final Function<BlockState, VoxelShape> shapes;
    /** While false, wires report no signal, so a wire's own output does not count as its input (as vanilla dust does). */
    private boolean shouldSignal = true;

    public WireBlock(BlockBehaviour.Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, RedstoneSide.NONE)
                .setValue(EAST, RedstoneSide.NONE)
                .setValue(SOUTH, RedstoneSide.NONE)
                .setValue(WEST, RedstoneSide.NONE)
                .setValue(POWER, 0)
                .setValue(TURNING, false)
                .setValue(AXIS, Direction.Axis.Z));
        this.shapes = this.getShapeForEachState(WireBlock::makeShape, POWER);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, EAST, SOUTH, WEST, POWER, TURNING, AXIS);
    }

    public static EnumProperty<RedstoneSide> side(Direction direction) {
        return SIDES.get(direction);
    }

    /**
     * Whether the wire points towards {@code direction}: in straight mode, whether {@code direction} is
     * along its axis (linked or not); in turning mode, whether it is linked that way.
     */
    public static boolean pointsTo(BlockState state, Direction direction) {
        if (!state.getValue(TURNING)) {
            return direction.getAxis() == state.getValue(AXIS);
        }
        return state.getValue(side(direction)).isConnected();
    }

    /** Bit for a horizontal direction in a link mask. */
    private static int bit(Direction direction) {
        return 1 << direction.get2DDataValue();
    }

    /** The two sides along an axis, as a mask. */
    private static int axisMask(Direction.Axis axis) {
        return axis == Direction.Axis.X ? bit(Direction.EAST) | bit(Direction.WEST) : bit(Direction.NORTH) | bit(Direction.SOUTH);
    }

    /**
     * Whether a set of links (as a mask) fits the wire's mode: when straight, only sides along its axis;
     * when turning, at most two links, and two must form a corner.
     */
    private static boolean fitsMode(int mask, BlockState state) {
        if (!state.getValue(TURNING)) {
            return (mask & ~axisMask(state.getValue(AXIS))) == 0;
        }
        int count = Integer.bitCount(mask);
        if (count < 2) {
            return true;
        }
        if (count > MAX_LINKS) {
            return false;
        }
        return mask != axisMask(Direction.Axis.X) && mask != axisMask(Direction.Axis.Z);
    }

    // ---------------------------------------------------------------- shape and survival

    private static VoxelShape makeShape(BlockState state) {
        VoxelShape shape = Block.box(6, 0, 6, 10, 1, 10);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (pointsTo(state, direction)) {
                shape = Shapes.or(shape, switch (direction) {
                    case NORTH -> Block.box(6, 0, 0, 10, 1, 6);
                    case SOUTH -> Block.box(6, 0, 10, 10, 1, 16);
                    case WEST -> Block.box(0, 0, 6, 6, 1, 10);
                    default -> Block.box(10, 0, 6, 16, 1, 10);
                });
            }
            if (state.getValue(side(direction)) == RedstoneSide.UP) {
                shape = Shapes.or(shape, switch (direction) {
                    case NORTH -> Block.box(6, 0, 0, 10, 16, 1);
                    case SOUTH -> Block.box(6, 0, 15, 10, 16, 16);
                    case WEST -> Block.box(0, 0, 6, 1, 16, 10);
                    default -> Block.box(15, 0, 6, 16, 16, 10);
                });
            }
        }
        return shape;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return this.shapes.apply(state);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState belowState = level.getBlockState(below);
        return belowState.isFaceSturdy(level, below, Direction.UP) || belowState.is(Blocks.HOPPER);
    }

    // ---------------------------------------------------------------- linking

    /** What a wire at some position could link to in one horizontal direction. */
    private record Candidate(@Nullable BlockPos wirePos, RedstoneSide side) {
        boolean isWire() {
            return this.wirePos != null;
        }
    }

    private @Nullable Candidate candidate(BlockGetter level, BlockPos pos, Direction direction) {
        BlockPos rel = pos.relative(direction);
        BlockState relState = level.getBlockState(rel);
        if (relState.is(this)) {
            return new Candidate(rel, RedstoneSide.SIDE);
        }
        if (!(relState.getBlock() instanceof RedstoneWireBlock) && relState.shouldRedstoneWireConnectTo(level, rel, direction)) {
            return new Candidate(null, RedstoneSide.SIDE);
        }
        BlockPos above = pos.above();
        if (!level.getBlockState(above).isRedstoneConductor(level, above) && level.getBlockState(rel.above()).is(this)) {
            RedstoneSide side = relState.isFaceSturdy(level, rel, direction.getOpposite()) ? RedstoneSide.UP : RedstoneSide.SIDE;
            return new Candidate(rel.above(), side);
        }
        if (!relState.isRedstoneConductor(level, rel) && level.getBlockState(rel.below()).is(this)) {
            return new Candidate(rel.below(), RedstoneSide.SIDE);
        }
        return null;
    }

    /** Whether the wire at {@code wirePos} already links back towards {@code towardsUs}. */
    private static boolean linksBack(BlockGetter level, BlockPos wirePos, Direction towardsUs) {
        return level.getBlockState(wirePos).getValue(side(towardsUs)).isConnected();
    }

    /** The links of the wire at {@code pos} that go to wires linking back, as a mask. */
    private int mutualWireLinks(BlockGetter level, BlockPos pos, BlockState state) {
        int mask = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (!state.getValue(side(direction)).isConnected()) {
                continue;
            }
            Candidate candidate = this.candidate(level, pos, direction);
            if (candidate != null && candidate.isWire() && linksBack(level, candidate.wirePos(), direction.getOpposite())) {
                mask |= bit(direction);
            }
        }
        return mask;
    }

    /**
     * Whether the candidate can be linked. Other blocks always can. A wire can if it already links
     * back, or if adding this link to its wire links still fits its mode: it would drop links to other
     * blocks for a wire, but never another wire link.
     */
    private boolean accepts(BlockGetter level, Candidate candidate, Direction direction) {
        if (!candidate.isWire()) {
            return true;
        }
        Direction towardsUs = direction.getOpposite();
        if (linksBack(level, candidate.wirePos(), towardsUs)) {
            return true;
        }
        BlockState other = level.getBlockState(candidate.wirePos());
        int withUs = this.mutualWireLinks(level, candidate.wirePos(), other) | bit(towardsUs);
        return fitsMode(withUs, other);
    }

    private BlockState computeLinks(BlockGetter level, BlockPos pos, BlockState state) {
        Map<Direction, Candidate> candidates = new EnumMap<>(Direction.class);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            Candidate candidate = this.candidate(level, pos, direction);
            if (candidate != null && this.accepts(level, candidate, direction)) {
                candidates.put(direction, candidate);
            }
        }

        int bestMask = 0;
        long bestScore = -1;
        for (int mask = 0; mask < 16; mask++) {
            if (!fitsMode(mask, state)) {
                continue;
            }
            long score = this.score(level, state, candidates, mask);
            if (score > bestScore) {
                bestScore = score;
                bestMask = mask;
            }
        }

        BlockState result = state;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            boolean linked = (bestMask & bit(direction)) != 0;
            result = result.setValue(side(direction), linked ? candidates.get(direction).side() : RedstoneSide.NONE);
        }
        return result;
    }

    /**
     * Ranks a set of links, or returns -1 if some link has no candidate. Criteria, most important
     * first: existing wire links kept, wire links, wires already linking back, existing links to other
     * blocks kept, links in total; remaining ties go to directions earlier in N, E, S, W order.
     */
    private long score(BlockGetter level, BlockState state, Map<Direction, Candidate> candidates, int mask) {
        int keptWire = 0;
        int wire = 0;
        int linkedBack = 0;
        int keptOther = 0;
        int total = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if ((mask & bit(direction)) == 0) {
                continue;
            }
            Candidate candidate = candidates.get(direction);
            if (candidate == null) {
                return -1;
            }
            boolean kept = state.getValue(side(direction)).isConnected();
            total++;
            if (candidate.isWire()) {
                wire++;
                if (kept) {
                    keptWire++;
                }
                if (linksBack(level, candidate.wirePos(), direction.getOpposite())) {
                    linkedBack++;
                }
            } else if (kept) {
                keptOther++;
            }
        }
        int order = 0; // N=8, E=4, S=2, W=1: unique per mask, so there are no exact ties
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if ((mask & bit(direction)) != 0) {
                order += switch (direction) {
                    case NORTH -> 8;
                    case EAST -> 4;
                    case SOUTH -> 2;
                    default -> 1;
                };
            }
        }
        return keptWire * 1_000_000L + wire * 100_000L + linkedBack * 10_000L + keptOther * 1_000L + total * 100L + order;
    }

    // ---------------------------------------------------------------- power

    /** Every wire connected to {@code start} through mutual links, including itself. */
    private List<BlockPos> findNetwork(Level level, BlockPos start) {
        List<BlockPos> network = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && network.size() < MAX_NETWORK_SIZE) {
            BlockPos current = queue.poll();
            network.add(current);
            BlockState state = level.getBlockState(current);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (!state.getValue(side(direction)).isConnected()) {
                    continue;
                }
                Candidate candidate = this.candidate(level, current, direction);
                if (candidate != null && candidate.isWire()
                        && linksBack(level, candidate.wirePos(), direction.getOpposite())
                        && seen.add(candidate.wirePos())) {
                    queue.add(candidate.wirePos());
                }
            }
        }
        return network;
    }

    /** The strongest signal a wire receives from neighbouring non-wire blocks. Call with {@link #shouldSignal} off. */
    private static int externalInput(Level level, BlockPos pos) {
        int power = 0;
        for (Direction direction : Direction.values()) {
            BlockPos neighborPos = pos.relative(direction);
            BlockState neighbor = level.getBlockState(neighborPos);
            if (neighbor.getBlock() instanceof RedstoneWireBlock) {
                continue; // no interaction with vanilla dust
            }
            power = Math.max(power, level.getSignal(neighborPos, direction));
        }
        return power;
    }

    /** Gives every wire in the network containing {@code pos} the strongest input any of them receives. */
    private void updateNetworkPower(Level level, BlockPos pos) {
        List<BlockPos> network = this.findNetwork(level, pos);

        // Wires report no signal meanwhile, so the network's own output does not feed back in.
        this.shouldSignal = false;
        int power = 0;
        for (BlockPos member : network) {
            power = Math.max(power, externalInput(level, member));
        }
        this.shouldSignal = true;
        power = Math.min(MAX_POWER, power);

        for (BlockPos member : network) {
            BlockState state = level.getBlockState(member);
            if (state.getValue(POWER) != power) {
                level.setBlock(member, state.setValue(POWER, power), Block.UPDATE_CLIENTS);
                this.notifyNeighbors(level, member);
            }
        }
    }

    // ---------------------------------------------------------------- updates

    /** Right-click switches between straight and turning mode, then relinks. The axis stays as placed. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (!player.getAbilities().mayBuild) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            BlockState toggled = state.cycle(TURNING);
            level.setBlock(pos, toggled, Block.UPDATE_CLIENTS);
            this.refresh(level, pos, toggled, false);
            this.notifyNeighbors(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        // A straight wire runs the way the player faces, whatever is around it.
        BlockState state = this.defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getAxis());
        return this.computeLinks(context.getLevel(), context.getClickedPos(), state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (!level.isClientSide() && !oldState.is(this)) {
            this.refresh(level, pos, state, false);
            this.notifyNeighbors(level, pos);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level.isClientSide()) {
            return;
        }
        if (!state.canSurvive(level, pos)) {
            dropResources(state, level, pos);
            level.removeBlock(pos, false);
            return;
        }
        this.refresh(level, pos, state, block == this);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (!movedByPiston) {
            this.notifyNeighbors(level, pos);
        }
    }

    /**
     * Recomputes links, then the network's power.
     *
     * @param causedByWire whether another wire caused this update. Wires never take input from other
     *                     wires, so then the power only needs recomputing if this wire's links changed.
     */
    private void refresh(Level level, BlockPos pos, BlockState state, boolean causedByWire) {
        BlockState linked = this.computeLinks(level, pos, state);
        boolean linksChanged = linked != state;
        if (linksChanged) {
            level.setBlock(pos, linked, Block.UPDATE_CLIENTS);
            this.notifyNeighbors(level, pos);
        }
        if (linksChanged || !causedByWire) {
            this.updateNetworkPower(level, pos);
        }
    }

    /**
     * Notifies the neighbours and their neighbours: this reaches the blocks this wire powers, the
     * components next to them, and wires one block up or down diagonally.
     */
    private void notifyNeighbors(Level level, BlockPos pos) {
        level.updateNeighborsAt(pos, this);
        for (Direction direction : Direction.values()) {
            level.updateNeighborsAt(pos.relative(direction), this);
        }
    }

    // ---------------------------------------------------------------- output

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWER);
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        // `direction` points from the receiving block towards this wire.
        if (!this.shouldSignal || direction == Direction.DOWN) {
            return 0; // nothing for the block above
        }
        int power = state.getValue(POWER);
        if (power == 0 || direction == Direction.UP) {
            return power; // the block below is always powered
        }
        BlockPos receiverPos = pos.relative(direction.getOpposite());
        if (level.getBlockState(receiverPos).getBlock() instanceof RedstoneWireBlock) {
            return 0; // no interaction with vanilla dust
        }
        return pointsTo(state, direction.getOpposite()) ? power : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return this.shouldSignal ? state.getSignal(level, pos, direction) : 0;
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
        return false; // vanilla dust does not connect to this wire
    }

    // ---------------------------------------------------------------- rotation

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState result = state;
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            result = result.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            result = result.setValue(side(rotation.rotate(direction)), state.getValue(side(direction)));
        }
        return result;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState result = state;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            result = result.setValue(side(mirror.mirror(direction)), state.getValue(side(direction)));
        }
        return result;
    }
}
