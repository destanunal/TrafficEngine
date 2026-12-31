package com.destan.trafficengine.block;

import com.destan.trafficengine.block.data.TrafficLightModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The four model states select physical LED modules. The controller sees one signal. */
public class SignalLedBlock extends TrafficLightBlock {
    public static final BooleanProperty LOCAL_SCHEDULE = BooleanProperty.create("local_schedule");
    public static final class Pole extends SignalLedBlock {
        public Pole() { super(false); }
    }

    private static final IntegerProperty ARMS = IntegerProperty.create("arms", 0, 63);
    private static final IntegerProperty PATH = IntegerProperty.create("path", 0, 15);
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST,
        Direction.UP, Direction.DOWN};
    private static final VoxelShape[] POSTS = new VoxelShape[64], STRIPS = new VoxelShape[16];
    private static final VoxelShape[] EDGES = new VoxelShape[4];
    private static final VoxelShape PAD = box(5, 0, 5, 11, .5, 11);
    private final boolean ground;

    static {
        for (int i = 0; i < 64; i++) {
            POSTS[i] = shape(i, false);
            if (i < 16) STRIPS[i] = shape(i, true);
            if (i < 4) EDGES[i] = RailingGeometry.rotate(box(0, 0, .5, 16, .5, 3.5), SIDES[i]);
        }
    }

    private static VoxelShape shape(int mask, boolean flat) {
        double a = flat ? 6.5 : 7, b = 16 - a, y = flat ? 0 : 7, h = flat ? .5 : 9;
        VoxelShape across = box((mask & 8) != 0 ? 0 : a, y, a, (mask & 2) != 0 ? 16 : b, h, b);
        VoxelShape along = box(a, y, (mask & 1) != 0 ? 0 : a, b, h, (mask & 4) != 0 ? 16 : b);
        if (flat) return Shapes.or(across, along).optimize();
        return Shapes.or(across, along, box(a, (mask & 32) != 0 ? 0 : 7, a, b,
            (mask & 16) != 0 ? 16 : 9, b)).optimize();
    }

    public static boolean carriesLamp(BlockState state) {
        if (state.getBlock() instanceof TrafficLightRequestButtonBlock) return true;
        return state.getBlock() instanceof TrafficLightBlock && !(state.getBlock() instanceof SignalLedBlock)
            && !(state.getBlock() instanceof HorizontalTrafficLightBlock) && !(state.getBlock() instanceof WarningLightBlock);
    }

    public SignalLedBlock(boolean ground) {
        this.ground = ground;
        registerDefaultState(defaultBlockState().setValue(ground ? PATH : ARMS, 0).setValue(LOCAL_SCHEDULE, false).setValue(MODEL, ground
            ? TrafficLightModel.THREE_LIGHTS : TrafficLightModel.ONE_LIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LOCAL_SCHEDULE, this instanceof Pole ? ARMS : PATH);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        // Remote modules receive phases from the controller.
        if (!state.getValue(LOCAL_SCHEDULE) || level.isClientSide) return null;
        return super.getTicker(level, state, type);
    }

    public boolean isGround() {
        return ground;
    }

    public static boolean isUpright(BlockState state) {
        return state.getBlock() instanceof SignalLedBlock module && !module.ground
            && state.getValue(MODEL).getLightsCount() <= 2;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace();
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        BlockState from = level.getBlockState(pos.relative(side.getOpposite()));
        Direction facing = context.getHorizontalDirection().getOpposite();
        TrafficLightModel model = defaultBlockState().getValue(MODEL);
        if (!ground) {
            boolean wide = false;
            if (from.getBlock() instanceof Pole) {
                facing = from.getValue(FACING);
                wide = (from.getValue(MODEL).ordinal() & 1) != 0;
            }
            if (side.getAxis().isHorizontal()) {
                if (facing.getAxis() == side.getAxis()) facing = side.getClockWise();
                model = wide ? TrafficLightModel.FOUR_LIGHTS : TrafficLightModel.THREE_LIGHTS;
            } else if (wide) model = TrafficLightModel.TWO_LIGHTS;
        }
        BlockState state = defaultBlockState().setValue(FACING, facing).setValue(MODEL, model)
            .setValue(WATERLOGGED, !ground && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER));
        return refreshConnections(state, level, pos);
    }

    BlockState refreshConnections(BlockState state, Level level, BlockPos pos) {
        for (Direction d : SIDES) {
            if (!ground || d.getAxis().isHorizontal()) state = connect(state, d, level.getBlockState(pos.relative(d)));
        }
        return state;
    }

    private static int turn(int mask, int steps) {
        return (mask & 48) | (((mask & 15) << steps | (mask & 15) >> (4 - steps)) & 15);
    }

    private BlockState connect(BlockState state, Direction side, BlockState neighbor) {
        if (ground && side.getAxis().isVertical()) return state;
        boolean joins = ground ? neighbor.is(this) && neighbor.getValue(MODEL) == TrafficLightModel.THREE_LIGHTS
            : neighbor.getBlock() instanceof Pole || neighbor.getBlock() instanceof TrafficSignPostBlock
                || neighbor.getBlock() instanceof TrafficPoleBaseBlock || carriesLamp(neighbor)
                || neighbor.getBlock() instanceof CurvedTrafficPoleBlock && side.getAxis().isVertical()
                || side == Direction.DOWN && (neighbor.getBlock() instanceof StreetIslandBlock || !neighbor.isAir()
                    && !neighbor.liquid());
        int bit = side == Direction.UP ? 16 : side == Direction.DOWN ? 32 :
            1 << ((side.get2DDataValue() - state.getValue(FACING).get2DDataValue()) & 3);
        IntegerProperty key = ground ? PATH : ARMS;
        int current = state.getValue(key);
        return state.setValue(key, joins ? current | bit : current & ~bit);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos other) {
        return connect(super.updateShape(state, side, neighbor, level, pos, other), side, neighbor);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        IntegerProperty key = ground ? PATH : ARMS;
        int m = state.getValue(key);
        return super.mirror(state, mirror).setValue(key, (m & ~10) | ((m & 2) << 2) | ((m & 8) >> 2));
    }

    // Bits N,E,S,W,up,down in local model coordinates. Isolated runs span their placement axis.
    public static int arms(BlockState state) {
        boolean pole = state.getBlock() instanceof Pole;
        int m = state.getValue(pole ? ARMS : PATH);
        if (m == 0) return pole && isUpright(state) ? 48 : 10;
        if ((m & ~48) == 0) return 48;
        if ((m & ~10) == 0) return 10;
        if ((m & ~5) == 0) return 5;
        return m;
    }

    @Override
    public boolean canPlaceLiquid(net.minecraft.world.entity.player.Player player, BlockGetter level, BlockPos pos, BlockState state, net.minecraft.world.level.material.Fluid fluid) {
        return !ground && super.canPlaceLiquid(player, level, pos, state, fluid);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int rotation = (state.getValue(FACING).get2DDataValue() + 2) & 3;
        int mask = turn(arms(state), rotation);
        if (!ground) return POSTS[mask];
        return switch (state.getValue(MODEL).ordinal()) {
            case 0, 1 -> PAD;
            case 2 -> STRIPS[mask];
            default -> EDGES[rotation];
        };
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ground ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override
    public boolean canConnect(BlockState state, Direction side) {
        return !ground;
    }

    @Override
    public boolean canAttach(BlockState state, BlockPos pos, Direction side) {
        if (ground) return false;
        return state.getValue(MODEL).getLightsCount() <= 2
            || side.getAxis() == state.getValue(FACING).getClockWise().getAxis();
    }
}
