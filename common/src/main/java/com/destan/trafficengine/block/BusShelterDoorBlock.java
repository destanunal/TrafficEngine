package com.destan.trafficengine.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;

import static com.destan.trafficengine.block.BusShelterBlock.NEGATIVE;
import static com.destan.trafficengine.block.BusShelterBlock.POSITIVE;

/** Uses the paired half and redstone behavior of a door with sliding leaves and fixed jambs. */
public final class BusShelterDoorBlock extends DoorBlock {
    public static final IntegerProperty JOINT = IntegerProperty.create("joint", 0, 2);
    private static final BlockSetType IRON = BlockSetType.IRON;
    private static final BlockSetType SLIDING = new BlockSetType("trafficengine:bus_shelter_sliding", true,
            false, false, IRON.pressurePlateSensitivity(), SoundType.METAL, IRON.doorClose(), IRON.doorOpen(), IRON.trapdoorClose(), IRON.trapdoorOpen(),
            IRON.pressurePlateClickOff(), IRON.pressurePlateClickOn(), IRON.buttonClickOff(), IRON.buttonClickOn());
    private static final double JAMB_WIDTH = .875;
    private static final VoxelShape[] CLOSED = new VoxelShape[4];
    private static final VoxelShape[][] OPEN_JAMBS = new VoxelShape[3][4];
    private static final VoxelShape[][][] OPEN_SELECTION = new VoxelShape[3][2][4];
    private static final MapCodec<BusShelterDoorBlock> CODEC = simpleCodec(BusShelterDoorBlock::new);

    static {
        CLOSED[Direction.NORTH.get2DDataValue()] = box(0, 0, 14.5, 16, 16, 16);
        CLOSED[Direction.SOUTH.get2DDataValue()] = box(0, 0, 0, 16, 16, 1.5);
        CLOSED[Direction.EAST.get2DDataValue()] = box(0, 0, 0, 1.5, 16, 16);
        CLOSED[Direction.WEST.get2DDataValue()] = box(14.5, 0, 0, 16, 16, 16);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int index = facing.get2DDataValue();
            VoxelShape low = BusShelterBlock.rotateBox(facing, 0, 0, 14.625, JAMB_WIDTH, 16, 15.875);
            VoxelShape high = BusShelterBlock.rotateBox(facing, 16 - JAMB_WIDTH, 0, 14.625, 16, 16, 15.875);
            OPEN_JAMBS[0][index] = Shapes.or(low, high);
            OPEN_JAMBS[POSITIVE][index] = low;
            OPEN_JAMBS[NEGATIVE][index] = high;
            VoxelShape threshold = BusShelterBlock.rotateBox(facing, 0, 0, 14.5, 16, .5, 16);
            VoxelShape header = BusShelterBlock.rotateBox(facing, 0, 15.375, 14.625, 16, 15.96875, 15.875);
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
        registerDefaultState(defaultBlockState().setValue(JOINT, 0));
    }

    @Override
    public MapCodec<BusShelterDoorBlock> codec() {
        return CODEC;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        int half = state.getValue(HALF) == DoubleBlockHalf.UPPER ? 1 : 0;
        return state.getValue(OPEN) ? OPEN_SELECTION[state.getValue(JOINT)][half][facing] : CLOSED[facing];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int facing = state.getValue(FACING).get2DDataValue();
        return state.getValue(OPEN) ? OPEN_JAMBS[state.getValue(JOINT)][facing] : CLOSED[facing];
    }

    public static BlockPos lowerPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(JOINT);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : super.mirror(state, mirror)
                .setValue(JOINT, BusShelterBlock.mirroredJoins(state.getValue(JOINT)));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
            LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        BlockState next = super.updateShape(state, side, neighbour, level, pos, neighbourPos);
        if (!next.is(this)) return next;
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
        if (!level.isClientSide) pair(level, pos, level.getBlockState(pos));
    }

    private InteractionResult toggle(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!level.isClientSide) setOpen(player, level, state, pos, !state.getValue(OPEN));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return toggle(level, pos, state, player);
    }

    @Override
    public void setOpen(Entity actor, Level level, BlockState state, BlockPos pos, boolean open) {
        BlockPos lower = lowerPos(pos, state);
        BlockState first = level.getBlockState(lower);
        if (!first.is(this)) return;
        BlockPos beside = level.isClientSide ? partner(level, lower, first) : pair(level, lower, first);
        if (beside == null) {
            super.setOpen(null, level, state, pos, open);
            return;
        }
        applyPair(level, lower, beside, open, level.getBlockState(lower).getValue(POWERED), actor);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block source, BlockPos sourcePos, boolean moving) {
        BlockPos lower = lowerPos(pos, state);
        BlockState first = level.getBlockState(lower);
        BlockPos beside = first.is(this) ? partner(level, lower, first) : null;
        if (beside == null && !level.isClientSide && source != this && first.is(this)) beside = pair(level, lower, first);
        if (beside == null) {
            super.neighborChanged(state, level, pos, source, sourcePos, moving);
        } else if (!level.isClientSide && source != this) {
            syncPower(level, lower, beside);
        }
    }

    private void syncPower(LevelAccessor level, BlockPos pos, BlockPos beside) {
        boolean signal = powered(level, pos) || powered(level, beside);
        if (signal != level.getBlockState(pos).getValue(POWERED))
            applyPair(level, pos, beside, signal, signal, null);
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
