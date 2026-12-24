package com.destan.trafficengine.block;

import com.destan.trafficengine.entity.BenchSeat;
import com.destan.trafficengine.registry.ModBlocks;
import com.destan.trafficengine.registry.ModItemTags;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static shelter pieces with precomputed shapes in all four placement directions. */
public class BusShelterBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty JOINS = IntegerProperty.create("joins", 0, 7);
    public static final int POSITIVE = 1;
    public static final int NEGATIVE = 2;
    private static final int BOTH_ENDS = POSITIVE | NEGATIVE;
    public static final int SUPPORTED_BENCH = 4;
    private static final int RETURN_BENCH = 5;
    private static final int SUPPORT_UPDATE_RADIUS = 7;
    private static final int SUPPORT_SPACING = 4;
    private static final VoxelShape[][] BENCH_SHAPES = new VoxelShape[5][4];
    private static final AABB[][][] BENCH_BOXES = new AABB[5][4][];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int index = facing.get2DDataValue();
            VoxelShape lowSupport = benchSupport(facing, 3);
            VoxelShape highSupport = benchSupport(facing, 11.625);
            for (int joins = 0; joins <= BOTH_ENDS; joins++) {
                double left = (joins & NEGATIVE) == 0 ? 1.75 : 0;
                double right = (joins & POSITIVE) == 0 ? 14.25 : 16;
                VoxelShape shape = benchSeat(facing, left, right);
                if ((joins & NEGATIVE) == 0) shape = Shapes.or(shape, lowSupport);
                if ((joins & POSITIVE) == 0) shape = Shapes.or(shape, highSupport);
                BENCH_SHAPES[joins][index] = shape;
                BENCH_BOXES[joins][index] = hitBoxes(shape);
            }
            VoxelShape supported = Shapes.or(BENCH_SHAPES[BOTH_ENDS][index], benchSupport(facing, 7.3125));
            BENCH_SHAPES[SUPPORTED_BENCH][index] = supported;
            BENCH_BOXES[SUPPORTED_BENCH][index] = hitBoxes(supported);
        }
    }

    private static AABB[] hitBoxes(VoxelShape shape) {
        return shape.toAabbs().stream().map(box -> box.inflate(.001)).toArray(AABB[]::new);
    }

    private static VoxelShape benchSeat(Direction facing, double left, double right) {
        return Shapes.or(rotateBox(facing, left, 6.25, 3, right, 8, 11),
                rotateBox(facing, left, 10.5, 11.5, right, 13.25, 12.5));
    }

    private static VoxelShape benchSupport(Direction facing, double left) {
        double right = left + 1.375;
        return Shapes.or(rotateBox(facing, left, 0, 5, right, 6.25, 9.5),
                rotateBox(facing, left, 5.25, 9.5, right, 6.25, 13.625),
                rotateBox(facing, left, 6.25, 12.5, right, 13, 13.625));
    }

    static VoxelShape rotateBox(Direction facing, double x, double y, double z, double endX, double endY, double endZ) {
        return switch (facing) {
            case EAST -> box(16-endZ, y, x, 16-z, endY, endX);
            case SOUTH -> box(16-endX, y, 16-endZ, 16-x, endY, 16-z);
            case WEST -> box(z, y, 16-endX, endZ, endY, 16-x);
            default -> box(x, y, z, endX, endY, endZ);
        };
    }

    public enum Part {
        ROOF(MapColor.COLOR_GRAY, SoundType.METAL, 1.5F, new double[][] {{0, 0, 0, 16, 3.25, 16}}),
        BACK(MapColor.COLOR_LIGHT_BLUE, SoundType.GLASS, .6F, new double[][] {{0, 0, 14.5, 16, 16, 16}}),
        LEFT_END(MapColor.COLOR_LIGHT_BLUE, SoundType.GLASS, .6F,
                new double[][] {{0, 0, 14.5, 16, 16, 16}, {14.5, 0, 0, 16, 16, 14.5}}),
        RIGHT_END(MapColor.COLOR_LIGHT_BLUE, SoundType.GLASS, .6F,
                new double[][] {{0, 0, 14.5, 16, 16, 16}, {0, 0, 0, 1.5, 16, 14.5}}),
        BENCH(MapColor.WOOD, SoundType.WOOD, 1.5F, new double[0][]);

        private final MapColor color;
        private final SoundType sound;
        private final float strength;
        private final VoxelShape[] shapes = new VoxelShape[4];

        Part(MapColor color, SoundType sound, float strength, double[][] boxes) {
            this.color = color;
            this.sound = sound;
            this.strength = strength;
            Direction facing = Direction.NORTH;
            for (int turns = 0; turns < 4; turns++, facing = facing.getClockWise()) {
                VoxelShape result = Shapes.empty();
                for (double[] bounds : boxes) {
                    double minX = bounds[0], maxX = bounds[3], minZ = bounds[2], maxZ = bounds[5];
                    for (int turn = 0; turn < turns; turn++) {
                        double oldMinX = minX, oldMaxX = maxX;
                        minX = 16 - maxZ;
                        maxX = 16 - minZ;
                        minZ = oldMinX;
                        maxZ = oldMaxX;
                    }
                    result = Shapes.or(result, box(minX, bounds[1], minZ, maxX, bounds[4], maxZ));
                }
                shapes[facing.get2DDataValue()] = result;
            }
        }
    }

    final Part part;
    private static final VoxelShape[] BENCH_PARTICLES = {
        box(2, 6.5, 5, 14, 8, 13), box(3, 6.5, 2, 11, 8, 14),
        box(2, 6.5, 3, 14, 8, 11), box(5, 6.5, 2, 13, 8, 14)
    };

    public BusShelterBlock(Part part) {
        super(Properties.of().mapColor(part.color).sound(part.sound).strength(part.strength).noOcclusion());
        this.part = part;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        Direction facing = mirror.mirror(state.getValue(FACING));
        if (part == Part.LEFT_END || part == Part.RIGHT_END) {
            Block opposite = (part == Part.LEFT_END ? ModBlocks.BUS_SHELTER_RIGHT_END : ModBlocks.BUS_SHELTER_LEFT_END).get();
            return opposite.defaultBlockState().setValue(FACING, facing)
                    .setValue(Panel.ABOVE, state.getValue(Panel.ABOVE))
                    .setValue(Panel.BELOW, state.getValue(Panel.BELOW));
        }
        return state.setValue(FACING, facing);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        return part == Part.BENCH ? BENCH_SHAPES[0][facing] : part.shapes[facing];
    }

    public int breakParticleDivisor() {
        return part == Part.BENCH ? 8 : 4;
    }

    public VoxelShape destructionShape(BlockState state) {
        int facing = state.getValue(FACING).get2DDataValue();
        return part == Part.BENCH ? BENCH_PARTICLES[facing] : (this instanceof Panel ? Part.BACK : part).shapes[facing];
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighbour, Direction side) {
        if (matches(state, neighbour)) {
            if (this instanceof Panel && side.getAxis().isVertical()
                    && state.getValue(Panel.TURN) == neighbour.getValue(Panel.TURN)) return true;
        }
        if (part == Part.ROOF && state.getBlock() == neighbour.getBlock() && side.getAxis().isHorizontal()) return true;
        return super.skipRendering(state, neighbour, side);
    }

    private static boolean matches(BlockState first, BlockState second) {
        return first.getBlock() == second.getBlock() && first.getValue(FACING) == second.getValue(FACING);
    }

    static int mirroredJoins(int mask) {
        if (mask >= RETURN_BENCH) return RETURN_BENCH + mirroredJoins(mask - RETURN_BENCH);
        return mask == SUPPORTED_BENCH ? mask : ((mask & POSITIVE) << 1) | ((mask & NEGATIVE) >> 1);
    }

    public static boolean hasBench(BlockState state) {
        return state.getBlock() instanceof Bench || state.getBlock() instanceof Panel && state.getValue(Panel.BENCH);
    }

    private static boolean usesReturn(BlockState state) {
        return state.getBlock() instanceof Panel && state.getValue(Panel.TURN) != Panel.Turn.STRAIGHT
                && state.getValue(JOINS) >= RETURN_BENCH;
    }

    public static Direction benchFacing(BlockState state) {
        Direction facing = state.getValue(FACING);
        return usesReturn(state) ? Panel.returnFacing(facing, state.getValue(Panel.TURN)) : facing;
    }

    private static boolean roomAtEnd(BlockState state, Direction side) {
        if (!(state.getBlock() instanceof Panel)) return true;
        if (usesReturn(state)) return side == state.getValue(FACING);
        return Panel.returnFacing(state.getValue(FACING), state.getValue(Panel.TURN)) != side.getOpposite();
    }

    private static int benchVariant(int value) {
        return value >= RETURN_BENCH ? value - RETURN_BENCH : value;
    }

    public static int benchConnections(BlockState state) {
        int value = benchVariant(state.getValue(JOINS));
        return value == SUPPORTED_BENCH ? BOTH_ENDS : value;
    }

    public static VoxelShape benchShape(BlockState state) {
        return BENCH_SHAPES[benchVariant(state.getValue(JOINS))][benchFacing(state).get2DDataValue()];
    }

    static boolean benchHit(BlockState state, BlockPos pos, BlockHitResult hit) {
        if (hit == null || !hit.getBlockPos().equals(pos)) return false;
        var point = hit.getLocation();
        for (AABB box : BENCH_BOXES[benchVariant(state.getValue(JOINS))][benchFacing(state).get2DDataValue()]) {
            if (box.contains(point.x - pos.getX(), point.y - pos.getY(), point.z - pos.getZ())) return true;
        }
        return false;
    }

    private static boolean canJoinBench(BlockState state, BlockState neighbour, Direction side) {
        return hasBench(neighbour) && benchFacing(neighbour) == benchFacing(state)
                && roomAtEnd(state, side) && roomAtEnd(neighbour, side.getOpposite());
    }

    private static BlockState benchJoin(BlockState state, Direction side, BlockState neighbour) {
        Direction facing = benchFacing(state);
        if (!side.getAxis().isHorizontal() || side.getAxis() == facing.getAxis()) return state;
        int bit = side == facing.getClockWise() ? POSITIVE : NEGATIVE;
        int mask = benchConnections(state);
        int next = canJoinBench(state, neighbour, side) ? mask | bit : mask & ~bit;
        if (next == mask) return state;
        return state.setValue(JOINS, usesReturn(state) ? RETURN_BENCH + next : next);
    }

    private static BlockState scheduleBenchSupports(LevelAccessor level, BlockPos pos, BlockState before, BlockState after) {
        if (level instanceof ServerLevel server && benchConnections(before) != benchConnections(after)) {
            server.scheduleTick(pos, after.getBlock(), 1);
        }
        return after;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (hasBench(state)) refreshBenchSupports(level, pos, state);
    }

    static void refreshBenchSupports(LevelAccessor level, BlockPos pos, BlockState state) {
        Direction right = benchFacing(state).getClockWise();
        int leftCount = benchReach(level, pos, state, right.getOpposite());
        int rightCount = benchReach(level, pos, state, right);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int offset = -Math.min(leftCount, SUPPORT_UPDATE_RADIUS);
                offset <= Math.min(rightCount, SUPPORT_UPDATE_RADIUS); offset++) {
            cursor.setWithOffset(pos, right.getStepX() * offset, 0, right.getStepZ() * offset);
            var current = level.getBlockState(cursor);
            int mask = benchConnections(current);
            int coordinate = right.getAxis().choose(cursor.getX(), cursor.getY(), cursor.getZ());
            int value = mask == BOTH_ENDS && needsBenchSupport(leftCount + offset, rightCount - offset, coordinate)
                    ? SUPPORTED_BENCH : usesReturn(current) ? RETURN_BENCH + mask : mask;
            if (current.getValue(JOINS) != value) {
                level.setBlock(cursor.immutable(), current.setValue(JOINS, value), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    private static int benchReach(LevelAccessor level, BlockPos pos, BlockState state, Direction side) {
        BlockPos.MutableBlockPos cursor = pos.mutable();
        // The extra radius lets each affected module see far enough to classify its own span.
        for (int depth = 0; depth < 2 * SUPPORT_UPDATE_RADIUS; depth++) {
            cursor.move(side);
            if (!level.hasChunkAt(cursor)) return depth;
            var neighbour = level.getBlockState(cursor);
            if (!canJoinBench(state, neighbour, side)) return depth;
            state = neighbour;
        }
        return 2 * SUPPORT_UPDATE_RADIUS;
    }

    static boolean needsBenchSupport(int left, int right, int coordinate) {
        if (left < 2 || right < 2) return false;
        int length = left + right + 1;
        if (length < 2 * SUPPORT_SPACING) return left == (length - 1) / 2;
        return Math.floorMod(coordinate, SUPPORT_SPACING) == 0;
    }


    private static BlockState benchJoins(BlockState state, BlockGetter level, BlockPos pos) {
        Direction side = benchFacing(state).getClockWise();
        return benchJoin(benchJoin(state, side, level.getBlockState(pos.relative(side))),
                side.getOpposite(), level.getBlockState(pos.relative(side.getOpposite())));
    }

    public static final class Bench extends BusShelterBlock {
        public Bench() {
            super(Part.BENCH);
            registerDefaultState(defaultBlockState().setValue(JOINS, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(JOINS);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return benchJoins(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
                LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
            return scheduleBenchSupports(level, pos, state, benchJoin(state, side, neighbour));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return mirror == Mirror.NONE ? state
                    : super.mirror(state, mirror).setValue(JOINS, mirroredJoins(state.getValue(JOINS)));
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                BlockHitResult hit) {
            return player.getMainHandItem().isEmpty() ? BenchSeat.sit(state, level, pos, player) : InteractionResult.PASS;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return benchShape(state);
        }
    }

    /** Only the open top and bottom of a glass column get a horizontal rail. */
    public static class Panel extends BusShelterBlock {
        public static final BooleanProperty ABOVE = BooleanProperty.create("joined_above");
        public static final BooleanProperty BELOW = BooleanProperty.create("joined_below");
        public static final BooleanProperty BENCH = BooleanProperty.create("bench");
        public static final EnumProperty<Turn> TURN = EnumProperty.create("turn", Turn.class);
        private static final VoxelShape[][][] BENCHED_SHAPES = new VoxelShape[Turn.values().length][8][4];
        public static final IntegerProperty OPEN_SEAMS = IntegerProperty.create("open_seams", 0, 3);
        private static final int MAX_JOIN_HEIGHT = 32;

        public enum Turn implements StringRepresentable {
            STRAIGHT("straight", Part.BACK), LEFT("left", Part.LEFT_END), RIGHT("right", Part.RIGHT_END);

            private final String id;
            private final Part shape;

            Turn(String id, Part shape) { this.id = id; this.shape = shape; }

            @Override public String getSerializedName() { return id; }

            Turn mirrored() {
                return this == LEFT ? RIGHT : this == RIGHT ? LEFT : STRAIGHT;
            }
        }

        static {
            for (Turn turn : Turn.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
                int index = facing.get2DDataValue();
                for (int value = 0; value < 8; value++) {
                    Direction bench = value >= RETURN_BENCH ? returnFacing(facing, turn) : facing;
                    BENCHED_SHAPES[turn.ordinal()][value][index] = Shapes.or(turn.shape.shapes[index],
                            BENCH_SHAPES[benchVariant(value)][bench.get2DDataValue()]);
                }
            }
        }

        public Panel(Part part) {
            super(part);
            registerDefaultState(defaultBlockState().setValue(ABOVE, false).setValue(BELOW, false)
                    .setValue(BENCH, false).setValue(TURN, legacyTurn(part)).setValue(JOINS, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(ABOVE, BELOW, BENCH, TURN, JOINS);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            Direction face = context.getClickedFace();
            BlockPos clicked = context.replacingClickedOnBlock() ? pos : pos.relative(face.getOpposite());
            BlockState supporting = level.getBlockState(clicked);
            Direction facing = context.getHorizontalDirection().getOpposite();
            if (supporting.getBlock() instanceof Panel) {
                Direction previous = supporting.getValue(FACING);
                if (face == previous) {
                    var point = context.getClickLocation();
                    double along = previous.getAxis() == Direction.Axis.Z
                            ? point.x - clicked.getX() : point.z - clicked.getZ();
                    facing = sideFacing(previous, along);
                } else if (face.getAxis() != previous.getAxis()) {
                    facing = previous;
                }
            }
            BlockState state = defaultBlockState().setValue(FACING, facing);
            BlockState front = level.getBlockState(pos.relative(facing));
            return withConnections(state.setValue(TURN, turnToward(state, front)), level, pos);
        }

        static Direction sideFacing(Direction entrance, double along) {
            Direction positive = entrance.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH;
            return along >= .5 ? positive.getOpposite() : positive;
        }

        private static Direction returnFacing(Direction facing, Turn turn) {
            return switch (turn) {
                case LEFT -> facing.getCounterClockWise();
                case RIGHT -> facing.getClockWise();
                case STRAIGHT -> facing;
            };
        }

        public static Direction placementBenchFacing(BlockState state, Direction preferred) {
            Direction facing = state.getValue(FACING);
            return preferred == returnFacing(facing, state.getValue(TURN)) ? preferred : facing;
        }

        private static Turn legacyTurn(Part part) {
            return part == Part.LEFT_END ? Turn.LEFT : part == Part.RIGHT_END ? Turn.RIGHT : Turn.STRAIGHT;
        }

        private Turn turnToward(BlockState state, BlockState front) {
            if (part != Part.BACK) return legacyTurn(part);
            if (!(front.getBlock() instanceof Panel)) return Turn.STRAIGHT;
            Direction facing = state.getValue(FACING);
            Direction side = front.getValue(FACING);
            if (side == facing.getCounterClockWise()) return Turn.LEFT;
            return side == facing.getClockWise() ? Turn.RIGHT : Turn.STRAIGHT;
        }

        private static boolean stacks(BlockState state, BlockState neighbour) {
            return neighbour.getBlock() instanceof Panel && state.getValue(FACING) == neighbour.getValue(FACING)
                    && state.getValue(TURN) == neighbour.getValue(TURN);
        }

        private static boolean continuousBelow(BlockState state, BlockState below) {
            return stacks(state, below) || below.getBlock() instanceof BusShelterDoorBlock
                    && below.getValue(BusShelterDoorBlock.HALF)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER
                    && state.getValue(FACING) == below.getValue(FACING);
        }

        private static BlockState withConnections(BlockState state, BlockGetter level, BlockPos pos) {
            BlockState below = level.getBlockState(pos.below());
            state = state.setValue(ABOVE, stacks(state, level.getBlockState(pos.above())))
                    .setValue(BELOW, continuousBelow(state, below));
            return state.getValue(BENCH) ? benchJoins(state, level, pos)
                    : state.setValue(JOINS, transomJoin(state, below));
        }

        private static int transomJoin(BlockState state, BlockState below) {
            if (!below.hasProperty(FACING) || below.getValue(FACING) != state.getValue(FACING)) return 0;
            if (below.getBlock() instanceof BusShelterDoorBlock) return below.getValue(BusShelterDoorBlock.JOINT);
            if (below.getBlock() instanceof Panel && !below.getValue(BENCH)) return benchVariant(below.getValue(JOINS)) & BOTH_ENDS;
            return 0;
        }

        public static BlockState withBench(BlockState state, BlockGetter level, BlockPos pos) {
            return withBench(state, level, pos, state.getValue(FACING));
        }

        public static BlockState withBench(BlockState state, BlockGetter level, BlockPos pos, Direction preferred) {
            Direction facing = placementBenchFacing(state, preferred);
            int value = facing == state.getValue(FACING) ? 0 : RETURN_BENCH;
            return benchJoins(state.setValue(BENCH, true).setValue(JOINS, value), level, pos);
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
                LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
            if (side == Direction.UP) return state.setValue(ABOVE, stacks(state, neighbour));
            if (side == Direction.DOWN) {
                BlockState next = state.setValue(BELOW, continuousBelow(state, neighbour));
                return next.getValue(BENCH) ? next : next.setValue(JOINS, transomJoin(next, neighbour));
            }
            Direction facing = state.getValue(FACING);
            if (side.getAxis() != facing.getAxis()) {
                int bit = side == facing.getClockWise() ? POSITIVE : NEGATIVE;
                if (seamDirection(state, bit) == side) state = validateSeam(state, neighbour, bit, side);
                return state.getValue(BENCH)
                        ? scheduleBenchSupports(level, pos, state, benchJoin(state, side, neighbour)) : state;
            }
            if (side != facing) return state;
            Turn turn = turnToward(state, neighbour);
            if (turn == state.getValue(TURN)) {
                int corner = cornerBit(turn);
                BlockState next = corner == 0 ? state : validateSeam(state, neighbour, corner, side);
                return usesReturn(next) ? scheduleBenchSupports(level, pos, next, benchJoin(next, side, neighbour)) : next;
            }
            BlockState next = state.setValue(TURN, turn);
            if (next.hasProperty(OPEN_SEAMS)) {
                int moved = cornerBit(state.getValue(TURN)) | cornerBit(turn);
                next = next.setValue(OPEN_SEAMS, next.getValue(OPEN_SEAMS) & ~moved);
            }
            if (usesReturn(state)) next = next.setValue(JOINS, 0);
            BlockState connected = withConnections(next, level, pos);
            return state.getValue(BENCH) ? scheduleBenchSupports(level, pos, state, connected) : connected;
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            BlockState mirrored = super.mirror(state, mirror);
            if (mirror == Mirror.NONE) return mirrored;
            mirrored = mirrored.setValue(TURN, state.getValue(TURN).mirrored())
                    .setValue(BENCH, state.getValue(BENCH)).setValue(JOINS, mirroredJoins(state.getValue(JOINS)));
            return mirrored.hasProperty(OPEN_SEAMS)
                    ? mirrored.setValue(OPEN_SEAMS, mirroredJoins(state.getValue(OPEN_SEAMS))) : mirrored;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            int facing = state.getValue(FACING).get2DDataValue();
            Turn turn = state.getValue(TURN);
            return state.getValue(BENCH) ? BENCHED_SHAPES[turn.ordinal()][state.getValue(JOINS)][facing]
                    : turn.shape.shapes[facing];
        }

        public static VoxelShape benchOutline(BlockState state, BlockPos pos, BlockHitResult hit) {
            return state.getValue(BENCH) && benchHit(state, pos, hit) ? benchShape(state) : null;
        }

        public static int visibleSeams(BlockState state) {
            int manual = state.hasProperty(OPEN_SEAMS) ? state.getValue(OPEN_SEAMS) : 0;
            return state.getValue(BENCH) ? manual
                    : manual | (benchVariant(state.getValue(JOINS)) & BOTH_ENDS & ~cornerBit(state.getValue(TURN)));
        }

        static int preferredSeam(Direction facing, double x, double z) {
            double along = switch (facing) {
                case EAST -> z;
                case SOUTH -> 1 - x;
                case WEST -> 1 - z;
                default -> x;
            };
            return along >= .5 ? POSITIVE : NEGATIVE;
        }

        private static int cornerBit(Turn turn) {
            return switch (turn) {
                case LEFT -> POSITIVE;
                case RIGHT -> NEGATIVE;
                case STRAIGHT -> 0;
            };
        }

        private static Direction seamDirection(BlockState state, int bit) {
            Direction facing = state.getValue(FACING);
            if (cornerBit(state.getValue(TURN)) == bit) return facing;
            return bit == POSITIVE ? facing.getClockWise() : facing.getCounterClockWise();
        }

        private static boolean seamPair(BlockState state, BlockState other, int bit, Direction side) {
            if (!state.hasProperty(OPEN_SEAMS) || !other.hasProperty(OPEN_SEAMS)) return false;
            int reciprocal = mirroredJoins(bit);
            if (seamDirection(state, bit) != side || seamDirection(other, reciprocal) != side.getOpposite()) return false;
            boolean corner = cornerBit(state.getValue(TURN)) == bit;
            boolean otherCorner = cornerBit(other.getValue(TURN)) == reciprocal;
            // A return meets the edge of a perpendicular pane. Parallel panes meet edge to edge.
            return corner != otherCorner || !corner && state.getValue(FACING) == other.getValue(FACING);
        }

        private static BlockState validateSeam(BlockState state, BlockState other, int bit, Direction side) {
            if (!state.hasProperty(OPEN_SEAMS)) return state;
            int seams = state.getValue(OPEN_SEAMS);
            return (seams & bit) != 0 && !seamPair(state, other, bit, side)
                    ? state.setValue(OPEN_SEAMS, seams & ~bit) : state;
        }

        private static boolean hasSeamPair(LevelAccessor level, BlockPos pos, Direction side, int bit) {
            BlockPos other = pos.relative(side);
            return level.hasChunkAt(pos) && level.hasChunkAt(other)
                    && seamPair(level.getBlockState(pos), level.getBlockState(other), bit, side);
        }


        static boolean openSeam(LevelAccessor level, BlockPos clicked, Direction side, int bit,
                BlockState clickedState, Predicate<BlockPos> mayEdit) {
            if ((clickedState.getValue(OPEN_SEAMS) & bit) != 0) return true;
            // Scan just the two loaded columns and validate the whole edit before applying it.
            int lower = 0;
            int upper = 0;
            while (upper < MAX_JOIN_HEIGHT - 1 && hasSeamPair(level, clicked.above(upper + 1), side, bit)) upper++;
            while (upper - lower < MAX_JOIN_HEIGHT - 1 && hasSeamPair(level, clicked.above(lower - 1), side, bit)) lower--;
            for (int dy = lower; dy <= upper; dy++) {
                BlockPos pos = clicked.above(dy);
                BlockPos other = pos.relative(side);
                if (!mayEdit.test(pos) || !mayEdit.test(other)) return false;
            }

            int otherBit = mirroredJoins(bit);
            for (int dy = lower; dy <= upper; dy++) {
                BlockPos pos = clicked.above(dy);
                setSeam(level, pos, bit);
                setSeam(level, pos.relative(side), otherBit);
            }
            return true;
        }

        private static void setSeam(LevelAccessor level, BlockPos pos, int bit) {
            BlockState state = level.getBlockState(pos);
            int seams = state.getValue(OPEN_SEAMS);
            int updated = seams | bit;
            if (updated != seams) level.setBlock(pos, state.setValue(OPEN_SEAMS, updated),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        public static boolean removeBench(BlockState state, Level level, BlockPos pos, Player player) {
            Direction facing = benchFacing(state);
            BlockState glass = state.setValue(BENCH, false).setValue(JOINS, transomJoin(state, level.getBlockState(pos.below())));
            if (!level.setBlockAndUpdate(pos, glass)) return false;
            Block bench = ModBlocks.BUS_SHELTER_BENCH.get();
            if (!player.isCreative()) popResource(level, pos, new ItemStack(bench));
            level.levelEvent(2001, pos, Block.getId(bench.defaultBlockState().setValue(FACING, facing)));
            return true;
        }

        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                InteractionHand hand, BlockHitResult hit) {
            ItemStack tool = player.getItemInHand(hand);
            if (!tool.is(ModItemTags.WRENCHES)) return InteractionResult.PASS;
            boolean bench = benchOutline(state, pos, hit) != null;
            if (!bench && !state.hasProperty(OPEN_SEAMS)) return InteractionResult.PASS;
            if (!player.mayBuild() || !level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, hit.getDirection(), tool)) return InteractionResult.FAIL;
            if (bench) {
                if (!level.isClientSide) {
                    Direction facing = state.getValue(FACING);
                    Direction alternate = returnFacing(facing, state.getValue(TURN));
                    if (player.isShiftKeyDown() && facing != alternate) {
                        BlockState turned = withBench(state, level, pos, usesReturn(state) ? facing : alternate);
                        if (level.isUnobstructed(turned, pos, CollisionContext.empty())) level.setBlockAndUpdate(pos, turned);
                    } else {
                        removeBench(state, level, pos, player);
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            Direction facing = state.getValue(FACING);
            int bit = preferredSeam(facing, hit.getLocation().x - pos.getX(), hit.getLocation().z - pos.getZ());
            Direction side = seamDirection(state, bit);
            if (!hasSeamPair(level, pos, side, bit)) {
                bit = mirroredJoins(bit);
                side = seamDirection(state, bit);
                if (!hasSeamPair(level, pos, side, bit)) return InteractionResult.PASS;
            }
            if (!level.isClientSide && !openSeam(level, pos, side, bit, state,
                    target -> level.mayInteract(player, target) && player.mayUseItemAt(target, hit.getDirection(), tool))) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                BlockHitResult hit) {
            InteractionResult control = BusShelterDoorControl.useGlass(state, level, pos, player, hit);
            if (control != InteractionResult.PASS) return control;
            return player.getMainHandItem().isEmpty() && benchOutline(state, pos, hit) != null
                    ? BenchSeat.sit(state, level, pos, player) : InteractionResult.PASS;
        }

        @Override
        protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return com.destan.trafficengine.util.PortingInteractions.forItem(use(state, level, pos, player, hand, hit));
        }
    }

    public static final class JoiningPanel extends Panel {
        public JoiningPanel() {
            super(Part.BACK);
            registerDefaultState(defaultBlockState().setValue(OPEN_SEAMS, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN_SEAMS);
        }
    }
}
