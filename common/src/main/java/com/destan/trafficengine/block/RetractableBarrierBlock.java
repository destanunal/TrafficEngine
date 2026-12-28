package com.destan.trafficengine.block;

import com.destan.trafficengine.registry.ModItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A portable, expandable scissor barrier. */
public class RetractableBarrierBlock extends HorizontalDirectionalBlock {

    public static final BooleanProperty FOLDED = BooleanProperty.create("folded");
    public static final BooleanProperty LEFT_CONNECTED = BooleanProperty.create("left_connected");
    public static final BooleanProperty RIGHT_CONNECTED = BooleanProperty.create("right_connected");

    // Keep the selection at the visible height and preserve the passage between folded modules.
    private static final double HEIGHT = 23;
    private static final VoxelShape[] OPEN = {box(0, 0, 5.1, 16, HEIGHT, 10.9), box(5.1, 0, 0, 10.9, HEIGHT, 16)};
    private static final VoxelShape FOLDED_BOX = box(5.4, 0, 5.4, 10.6, HEIGHT, 10.6);
    private static final VoxelShape[] BLOCKING = {box(0, 0, 5.1, 16, 24, 10.9), box(5.1, 0, 0, 10.9, 24, 16)};

    public RetractableBarrierBlock() {
        super(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(2.5F)
            .sound(SoundType.METAL)
            .requiresCorrectToolForDrops()
            .noOcclusion());
        registerDefaultState(stateDefinition.any()
            .setValue(FACING, Direction.NORTH)
            .setValue(FOLDED, false)
            .setValue(LEFT_CONNECTED, false)
            .setValue(RIGHT_CONNECTED, false));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return state.getValue(FOLDED) ? FOLDED_BOX : OPEN[facing.getAxis() == Direction.Axis.Z ? 0 : 1];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction facing = state.getValue(FACING);
        return state.getValue(FOLDED) ? FOLDED_BOX : BLOCKING[facing.getAxis() == Direction.Axis.Z ? 0 : 1];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos pos = context.getClickedPos();
        return defaultBlockState()
            .setValue(FACING, facing)
            .setValue(LEFT_CONNECTED, connectsTo(context.getLevel().getBlockState(pos.relative(facing.getCounterClockWise())), facing))
            .setValue(RIGHT_CONNECTED, connectsTo(context.getLevel().getBlockState(pos.relative(facing.getClockWise())), facing));
    }

    private boolean connectsTo(BlockState neighbor, Direction facing) {
        return neighbor.is(this) && !neighbor.getValue(FOLDED) && neighbor.getValue(FACING).getAxis() == facing.getAxis();
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
            LevelAccessor level, BlockPos currentPos, BlockPos neighborPos) {
        Direction facing = state.getValue(FACING);
        if (state.getValue(FOLDED)) return state.setValue(LEFT_CONNECTED, false).setValue(RIGHT_CONNECTED, false);
        if (direction == facing.getCounterClockWise()) {
            return state.setValue(LEFT_CONNECTED, connectsTo(neighborState, facing));
        }
        if (direction == facing.getClockWise()) {
            return state.setValue(RIGHT_CONNECTED, connectsTo(neighborState, facing));
        }
        return super.updateShape(state, direction, neighborState, level, currentPos, neighborPos);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModItemTags.WRENCHES)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!player.mayBuild()) return ItemInteractionResult.FAIL;
        // The server owns the change; clients receive it via normal block-state updates.
        if (!level.isClientSide) {
            boolean folded = !state.getValue(FOLDED);
            Direction facing = state.getValue(FACING);
            BlockState changed = state.setValue(FOLDED, folded)
                .setValue(LEFT_CONNECTED, !folded && connectsTo(level.getBlockState(pos.relative(facing.getCounterClockWise())), facing))
                .setValue(RIGHT_CONNECTED, !folded && connectsTo(level.getBlockState(pos.relative(facing.getClockWise())), facing));
            level.setBlockAndUpdate(pos, changed);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6F, folded ? 0.85F : 1.1F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FOLDED, LEFT_CONNECTED, RIGHT_CONNECTED);
    }
    @Override
    protected com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.block.HorizontalDirectionalBlock> codec() {
        return com.mojang.serialization.MapCodec.unit(this);
    }

}
