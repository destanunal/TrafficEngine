package com.destan.trafficengine.block;

import com.mojang.serialization.MapCodec;
import com.destan.trafficengine.block.BusShelterDoorControl.Mount;
import com.destan.trafficengine.block.entity.BusShelterDoorBlockEntity;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

import static com.destan.trafficengine.block.BusShelterBlock.NEGATIVE;
import static com.destan.trafficengine.block.BusShelterBlock.POSITIVE;

/** Uses the paired half and redstone behavior of a door with sliding leaves and fixed jambs. */
public final class BusShelterDoorBlock extends DoorBlock implements EntityBlock {
    public static final IntegerProperty JOINT = IntegerProperty.create("joint", 0, 2);
    public static final EnumProperty<Mount> CONTROL = EnumProperty.create("control", Mount.class);
    private static final BlockSetType IRON = BlockSetType.IRON;
    private static final BlockSetType SLIDING = new BlockSetType("trafficengine:bus_shelter_sliding", true,
            false, false, IRON.pressurePlateSensitivity(), SoundType.METAL, IRON.doorClose(), IRON.doorOpen(), IRON.trapdoorClose(), IRON.trapdoorOpen(),
            IRON.pressurePlateClickOff(), IRON.pressurePlateClickOn(), IRON.buttonClickOff(), IRON.buttonClickOn());
    private static final double JAMB_WIDTH = .875;
    private static final VoxelShape[] CLOSED = new VoxelShape[4];
    private static final VoxelShape[][] CLOSED_SELECTION = new VoxelShape[2][4];
    private static final VoxelShape[][] OPEN_JAMBS = new VoxelShape[3][4];
    private static final VoxelShape[][][] OPEN_SELECTION = new VoxelShape[3][2][4];
    private static final MapCodec<BusShelterDoorBlock> CODEC = simpleCodec(BusShelterDoorBlock::new);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int index = facing.get2DDataValue();
            CLOSED[index] = BusShelterBlock.rotateBox(facing, 0, 0, 14.1875, 16, 16, 15.875);
            VoxelShape low = BusShelterBlock.rotateBox(facing, 0, 0, 14.5625, JAMB_WIDTH, 16, 15.875);
            VoxelShape high = BusShelterBlock.rotateBox(facing, 16 - JAMB_WIDTH, 0, 14.5625, 16, 16, 15.875);
            OPEN_JAMBS[0][index] = Shapes.or(low, high);
            OPEN_JAMBS[POSITIVE][index] = low;
            OPEN_JAMBS[NEGATIVE][index] = high;
            VoxelShape threshold = BusShelterBlock.rotateBox(facing, 0, 0, 14.125, 16, .5, 15.9375);
            VoxelShape header = BusShelterBlock.rotateBox(facing, 0, 15, 14.0625, 16, 16, 15.9375);
            CLOSED_SELECTION[0][index] = Shapes.or(CLOSED[index], threshold);
            CLOSED_SELECTION[1][index] = Shapes.or(CLOSED[index], header);
            for (int joint = 0; joint < 3; joint++) {
                OPEN_SELECTION[joint][0][index] = Shapes.or(OPEN_JAMBS[joint][index], threshold);
                OPEN_SELECTION[joint][1][index] = Shapes.or(OPEN_JAMBS[joint][index], header);
            }
        }
    }


    public BusShelterDoorBlock() {
        this(Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL).noOcclusion());
    }

    private BusShelterDoorBlock(Properties properties) {
        super(SLIDING, properties);
        registerDefaultState(defaultBlockState().setValue(JOINT, 0).setValue(CONTROL, Mount.HEADER));
    }

    @Override
    public MapCodec<BusShelterDoorBlock> codec() {
        return CODEC;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        Direction facing = context.getHorizontalDirection().getOpposite();
        return state.setValue(FACING, alignPlacement(context.getLevel(), context.getClickedPos(), facing));
    }

    private Direction alignPlacement(BlockGetter level, BlockPos pos, Direction facing) {
        int alignment = 0;
        for (Direction side : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockPos adjacent = pos.relative(side);
            BlockState lower = level.getBlockState(adjacent);
            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                alignment += facingScore(lower.getValue(FACING), facing) * 5;
            } else if (lower.getBlock() instanceof BusShelterBlock.Panel) {
                alignment += facingScore(lower.getValue(FACING), facing);
            }
            BlockState upper = level.getBlockState(adjacent.above());
            if (upper.getBlock() instanceof BusShelterBlock.Panel)
                alignment += facingScore(upper.getValue(FACING), facing);
        }
        return alignment < 0 ? facing.getOpposite() : facing;
    }

    private static int facingScore(Direction neighbour, Direction facing) {
        if (neighbour == facing) return 1;
        return neighbour == facing.getOpposite() ? -1 : 0;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        int half = state.getValue(HALF) == DoubleBlockHalf.UPPER ? 1 : 0;
        int joint = state.getValue(JOINT);
        return state.getValue(OPEN) ? OPEN_SELECTION[joint][half][facing] : CLOSED_SELECTION[half][facing];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        return state.getValue(OPEN) ? OPEN_JAMBS[state.getValue(JOINT)][facing] : CLOSED[facing];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new BusShelterDoorBlockEntity(pos, state) : null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(HALF) != DoubleBlockHalf.LOWER
                || !state.getValue(OPEN) || state.getValue(POWERED)
                || type != ModBlockEntities.BUS_SHELTER_DOOR.get()) return null;
        return (BlockEntityTicker<T>) CLOSE_TICKER;
    }

    private static final BlockEntityTicker<BusShelterDoorBlockEntity> CLOSE_TICKER =
            (level, pos, state, door) -> ((BusShelterDoorBlock) state.getBlock()).checkClosing(level, pos, state, door);

    private void checkClosing(Level level, BlockPos pos, BlockState state, BusShelterDoorBlockEntity door) {
        long time = level.getGameTime();
        if (!door.shouldCheckClosing(time) || !isComplete(level, pos, state)) return;
        BlockPos beside = partner(level, pos, state);
        if (beside != null && state.getValue(JOINT) == NEGATIVE) return;
        if (!occupied(level, door.passage(beside != null))) changeOpening(level, pos, beside, state, false, null);
    }

    private static boolean occupied(Level level, AABB bounds) {
        return !level.getEntitiesOfClass(LivingEntity.class, bounds,
                living -> living.isAlive() && !living.isSpectator()).isEmpty();
    }

    private void changeOpening(Level level, BlockPos pos, BlockPos beside, BlockState state, boolean open, Entity actor) {
        if (beside == null) {
            if (state.getValue(OPEN) != open) super.setOpen(actor, level, state, pos, open);
        } else {
            applyPair(level, pos, beside, open, state.getValue(POWERED), actor);
        }
    }

    public static BlockPos lowerPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(JOINT, CONTROL);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : super.mirror(state, mirror)
                .setValue(JOINT, BusShelterBlock.mirroredJoins(state.getValue(JOINT)))
                .setValue(CONTROL, state.getValue(CONTROL).mirrored());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
            LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        BlockState next = super.updateShape(state, side, neighbour, level, pos, neighbourPos);
        if (!next.is(this)) return next;
        if (side.getAxis().isHorizontal() && side.getAxis() != state.getValue(FACING).getAxis()
                && level instanceof ServerLevel server)
            server.scheduleTick(lowerPos(pos, state), this, 1);
        Direction otherHalf = state.getValue(HALF) == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN;
        if (side == otherHalf && neighbour.is(this) && neighbour.getValue(HALF) != state.getValue(HALF))
            return next.setValue(JOINT, neighbour.getValue(JOINT));
        int joint = next.getValue(JOINT);
        if (joint != 0 && side == pairedSide(next.getValue(FACING), joint)
                && (!sameColumnState(next, neighbour) || neighbour.getValue(HALF) != next.getValue(HALF))) {
            boolean signal = powered(level, lowerPos(pos, next));
            boolean open = next.getValue(POWERED) == signal ? next.getValue(OPEN) : signal;
            return next.setValue(JOINT, 0).setValue(POWERED, signal).setValue(OPEN, open);
        }
        return next;
    }

    private static Direction pairedSide(Direction facing, int joint) {
        return joint == POSITIVE ? facing.getClockWise() : facing.getCounterClockWise();
    }

    private boolean sameColumnState(BlockState state, BlockState other) {
        return other.is(this) && state.getValue(FACING) == other.getValue(FACING);
    }

    private boolean isComplete(LevelAccessor level, BlockPos pos, BlockState state) {
        BlockState top = level.getBlockState(pos.above());
        return state.is(this) && state.getValue(HALF) == DoubleBlockHalf.LOWER
                && sameColumnState(state, top) && top.getValue(HALF) == DoubleBlockHalf.UPPER;
    }

    private BlockPos partner(LevelAccessor level, BlockPos pos, BlockState state) {
        int joint = state.getValue(JOINT);
        if (joint == 0) return null;
        BlockPos adjacent = pos.relative(pairedSide(state.getValue(FACING), joint));
        if (!level.hasChunkAt(adjacent)) return null;
        BlockState other = level.getBlockState(adjacent);
        return sameColumnState(state, other) && isComplete(level, adjacent, other)
                && other.getValue(JOINT) == BusShelterBlock.mirroredJoins(joint) ? adjacent : null;
    }

    private BlockPos pair(LevelAccessor level, BlockPos pos, BlockState state) {
        BlockPos existing = partner(level, pos, state);
        if (existing != null || !isComplete(level, pos, state)) return existing;
        if (state.getValue(JOINT) != 0 && !level.hasChunkAt(pos.relative(pairedSide(state.getValue(FACING), state.getValue(JOINT)))))
            return null;
        for (int joint = POSITIVE; joint <= NEGATIVE; joint++) {
            BlockPos adjacent = pos.relative(pairedSide(state.getValue(FACING), joint));
            if (!level.hasChunkAt(adjacent)) continue;
            BlockState other = level.getBlockState(adjacent);
            if (!sameColumnState(state, other) || other.getValue(JOINT) != 0 || !isComplete(level, adjacent, other)) continue;
            boolean powered = powered(level, pos) || powered(level, adjacent);
            boolean open = powered || state.getValue(OPEN) || other.getValue(OPEN);
            writeColumn(level, pos, state.setValue(JOINT, joint).setValue(OPEN, open).setValue(POWERED, powered));
            writeColumn(level, adjacent, other.setValue(JOINT, BusShelterBlock.mirroredJoins(joint))
                    .setValue(OPEN, open).setValue(POWERED, powered));
            return adjacent;
        }
        return null;
    }

    private static boolean powered(LevelAccessor level, BlockPos pos) {
        return level.hasNeighborSignal(pos) || level.hasNeighborSignal(pos.above());
    }

    private void writeColumn(LevelAccessor level, BlockPos pos, BlockState lower) {
        level.setBlock(pos, lower, Block.UPDATE_CLIENTS);
        BlockPos top = pos.above();
        if (level.getBlockState(top).is(this))
            level.setBlock(top, lower.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity player, ItemStack stack) {
        super.setPlacedBy(level, pos, state, player, stack);
        if (level instanceof ServerLevel server) {
            pair(level, pos, level.getBlockState(pos));
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER && isComplete(level, pos, state))
            refreshControls(level, pos, state);
    }

    void refreshControls(LevelAccessor level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        // The button is on the left as seen from the facing side of the entrance.
        Direction right = facing.getCounterClockWise();
        BlockPos beside = partner(level, pos, state);
        BlockPos leftDoor = beside != null && state.getValue(JOINT) == POSITIVE ? beside : pos;
        BlockPos rightDoor = beside != null && state.getValue(JOINT) == NEGATIVE ? beside : pos;
        BlockPos leftPane = leftDoor.above().relative(right.getOpposite());
        BlockPos rightPane = rightDoor.above().relative(right);
        if (!level.hasChunkAt(leftPane) || !level.hasChunkAt(rightPane)) return;
        boolean left = BusShelterDoorControl.alignsWithGlass(level.getBlockState(leftPane), facing);
        boolean rightAvailable = BusShelterDoorControl.alignsWithGlass(level.getBlockState(rightPane), facing);
        if (beside == null) {
            updateControl(level, pos, left ? Mount.LEFT_GLASS : rightAvailable ? Mount.RIGHT_GLASS : Mount.HEADER);
        } else {
            updateControl(level, leftDoor, left ? Mount.LEFT_GLASS : rightAvailable ? Mount.RIGHT_LINK : Mount.HEADER);
            updateControl(level, rightDoor, left ? Mount.LEFT_LINK : rightAvailable ? Mount.RIGHT_GLASS : Mount.NONE);
        }
    }

    private static void updateControl(LevelAccessor level, BlockPos door, Mount mount) {
        for (int y = 0; y < 2; y++) {
            BlockPos pos = door.above(y);
            BlockState state = level.getBlockState(pos);
            if (state.getValue(CONTROL) != mount)
                level.setBlock(pos, state.setValue(CONTROL, mount), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private InteractionResult requestOpening(Level level, BlockPos pos, BlockState state, Player player, BlockHitResult hit) {
        return BusShelterDoorControl.headerHit(state, pos, hit.getLocation()) == null ? InteractionResult.PASS
                : BusShelterDoorControl.press(level, pos, pos, state, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return requestOpening(level, pos, state, player, hit);
    }

    @Override
    public void setOpen(Entity actor, Level level, BlockState state, BlockPos pos, boolean open) {
        BlockPos lower = lowerPos(pos, state);
        BlockState first = level.getBlockState(lower);
        if (!first.is(this)) return;
        BlockPos beside = level.isClientSide ? partner(level, lower, first) : pair(level, lower, first);
        BlockState current = level.getBlockState(lower);
        if (open && !level.isClientSide) {
            long time = level.getGameTime();
            if (level.getBlockEntity(lower) instanceof BusShelterDoorBlockEntity sensor) sensor.holdOpen(time);
            if (beside != null && level.getBlockEntity(beside) instanceof BusShelterDoorBlockEntity sensor)
                sensor.holdOpen(time);
        }
        changeOpening(level, lower, beside, current, open, actor);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block source, BlockPos sourcePos, boolean moving) {
        if (level.isClientSide || source == this) return;
        BlockPos lower = lowerPos(pos, state);
        BlockState first = level.getBlockState(lower);
        if (!isComplete(level, lower, first)) return;
        BlockPos beside = pair(level, lower, first);
        first = level.getBlockState(lower);
        boolean signal = powered(level, lower) || beside != null && powered(level, beside);
        if (signal == first.getValue(POWERED)) return;

        if (beside != null) {
            applyPair(level, lower, beside, signal || first.getValue(OPEN), signal, null);
        } else {
            writeColumn(level, lower, first.setValue(POWERED, signal));
            if (signal) changeOpening(level, lower, null, first.setValue(POWERED, true), true, null);
        }
    }

    private void applyPair(LevelAccessor level, BlockPos pos, BlockPos beside, boolean open, boolean powered, Entity actor) {
        BlockState first = level.getBlockState(pos), second = level.getBlockState(beside);
        if (!first.is(this) || !second.is(this)) return;
        boolean changed = first.getValue(OPEN) != open || second.getValue(OPEN) != open;
        writeColumn(level, pos, first.setValue(OPEN, open).setValue(POWERED, powered));
        writeColumn(level, beside, second.setValue(OPEN, open).setValue(POWERED, powered));
        if (changed) {
            level.playSound(null, pos, open ? SLIDING.doorOpen() : SLIDING.doorClose(), SoundSource.BLOCKS, 1, 1);
            level.gameEvent(actor, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        }
    }
}
