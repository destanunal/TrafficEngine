package com.destan.trafficengine.block;

import java.util.Map;

import java.util.HashMap;
import com.destan.trafficengine.block.data.ITrafficPostLike;
import com.destan.trafficengine.registry.ModBlockTags;
import com.destan.trafficengine.registry.ModItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TrafficSignPostBlock extends Block implements SimpleWaterloggedBlock, ITrafficPostLike {

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;

    public static final BooleanProperty NORTH = PipeBlock.NORTH;
    public static final BooleanProperty EAST = PipeBlock.EAST;
    public static final BooleanProperty SOUTH = PipeBlock.SOUTH;
    public static final BooleanProperty WEST = PipeBlock.WEST;
    public static final BooleanProperty UP = PipeBlock.UP;
    public static final BooleanProperty DOWN = PipeBlock.DOWN;
    public static final BooleanProperty EXTEND_BOTTOM = BooleanProperty.create("bottom_extension");
    public static final BooleanProperty DIAGONAL = BooleanProperty.create("diagonal");
    public static final BooleanProperty BASE_SUPPORT = BooleanProperty.create("base_support");
    public static final BooleanProperty CEILING_SUPPORT = BooleanProperty.create("ceiling_support");

    protected static final Map<Direction, BooleanProperty> PROPERTY_BY_DIRECTION = PipeBlock.PROPERTY_BY_DIRECTION.entrySet().stream().collect(Util.toMap());
    
    private static final VoxelShape SHAPE_BASE = Block.box(7, 7, 7, 9, 9, 9);
    private static final VoxelShape SHAPE_NORTH = Block.box(7, 7, 0, 9, 9, 7);
    private static final VoxelShape SHAPE_EAST = Block.box(9, 7, 7, 16, 9, 9);
    private static final VoxelShape SHAPE_SOUTH = Block.box(7, 7, 9, 9, 9, 16);
    private static final VoxelShape SHAPE_WEST = Block.box(0, 7, 7, 7, 9, 9);
    private static final VoxelShape SHAPE_UP = Block.box(7, 9, 7, 9, 16, 9);
    private static final VoxelShape SHAPE_DOWN = Block.box(7, 0, 7, 9, 7, 9);
    private static final VoxelShape SHAPE_EXTEND_DOWN = Block.box(7, -16, 7, 9, 0, 9);
    private static final VoxelShape STRAIGHT_POST = Block.box(7, 0, 7, 9, 16, 9);
    private static final VoxelShape SHORT_POST = Block.box(7, 0, 7, 9, 12, 9);
    private static final VoxelShape SHORT_POST_WITH_EXTENSION = Block.box(7, 0, 7, 9, 10, 9);

    private static final VoxelShape SUPPORT_SHAPE = Shapes.or(
        Block.box(5.75, 0, 5.75, 10.25, 1.5, 10.25),
        Block.box(6.5, 1.5, 6.5, 9.5, 3, 9.5)).optimize();

    private static final VoxelShape CEILING_SHAPE = Shapes.or(
        Block.box(5.75, 14.5, 5.75, 10.25, 16, 10.25),
        Block.box(6.5, 13, 6.5, 9.5, 14.5, 9.5)).optimize();

    private static final Map<BlockState, VoxelShape> shapes = new java.util.concurrent.ConcurrentHashMap<>();
    private static VoxelShape createShape(BlockState state) {
        // A diagonal device turns its plate around the same square carrier.
        // Use the normal connection arms; a full-height diagonal carrier would
        // protrude above a junction even when its UP connection is absent.
        VoxelShape shape = SHAPE_BASE;

        if ((state.getValue(AXIS) == Axis.X) && !state.getValue(NORTH) && !state.getValue(SOUTH) && !state.getValue(UP) && !state.getValue(DOWN)) {
            shape = Shapes.or(shape, SHAPE_EAST, SHAPE_WEST);
        } else if ((state.getValue(AXIS) == Axis.Z) && !state.getValue(EAST) && !state.getValue(WEST) && !state.getValue(UP) && !state.getValue(DOWN)) {
            shape = Shapes.or(shape, SHAPE_NORTH, SHAPE_SOUTH);
        } else if ((state.getValue(AXIS) == Axis.Y) && !state.getValue(EAST) && !state.getValue(WEST) && !state.getValue(NORTH) && !state.getValue(SOUTH)) {
            if (state.getValue(UP) || state.getValue(CEILING_SUPPORT)) {
                shape = STRAIGHT_POST;
            } else {
                shape = state.getValue(EXTEND_BOTTOM) ? SHORT_POST_WITH_EXTENSION : SHORT_POST;
            }
        } else {
            if (state.getValue(NORTH)) {
                shape = Shapes.or(shape, SHAPE_NORTH);
            }
            if (state.getValue(EAST)) {
                shape = Shapes.or(shape, SHAPE_EAST);
            }
            if (state.getValue(SOUTH)) {
                shape = Shapes.or(shape, SHAPE_SOUTH);
            }
            if (state.getValue(WEST)) {
                shape = Shapes.or(shape, SHAPE_WEST);
            }
            if (state.getValue(UP)) {
                shape = Shapes.or(shape, SHAPE_UP);
            }
            if (state.getValue(DOWN)) {
                shape = Shapes.or(shape, SHAPE_DOWN);
            }
        }
        if (state.getValue(EXTEND_BOTTOM)) {
            shape = Shapes.or(shape, SHAPE_EXTEND_DOWN);
        }
        if (state.getValue(BASE_SUPPORT) && state.getValue(AXIS) == Axis.Y)
            shape = Shapes.or(shape, SUPPORT_SHAPE).optimize();
        if (state.getValue(CEILING_SUPPORT) && state.getValue(AXIS) == Axis.Y)
            shape = Shapes.or(shape, CEILING_SHAPE).optimize();
        return shape;
    }

    public TrafficSignPostBlock() {
        super(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(1.0f)
            .requiresCorrectToolForDrops()
            .sound(SoundType.LANTERN)
        );
        
        this.registerDefaultState(this.stateDefinition.any()
            .setValue(WATERLOGGED, false)  
            .setValue(AXIS, Axis.Y)
            .setValue(NORTH, false)
            .setValue(SOUTH, false)
            .setValue(WEST, false)
            .setValue(EAST, false)
            .setValue(UP, false)
            .setValue(DOWN, false)
            .setValue(EXTEND_BOTTOM, false)
            .setValue(DIAGONAL, false)
            .setValue(BASE_SUPPORT, false)
            .setValue(CEILING_SUPPORT, false)
        ); 
    }

    @Override
    public VoxelShape getShape(BlockState pState, BlockGetter pLevel, BlockPos pPos, CollisionContext pContext) {
        // Water and diagonal attachment metadata do not change this carrier's geometry.
        BlockState geometry = pState.setValue(WATERLOGGED, false).setValue(DIAGONAL, false);
        if (geometry.getValue(AXIS) != Axis.Y) geometry = geometry.setValue(BASE_SUPPORT, false).setValue(CEILING_SUPPORT, false);
        return shapes.computeIfAbsent(geometry, TrafficSignPostBlock::createShape);
    } 

    public boolean isPathfindable(BlockState pState, PathComputationType pType) {
        return false;
    }

    
    public BlockState rotate(BlockState pState, Rotation pRot) {
        return rotatePillar(pState, pRot);
    }

    public static BlockState rotatePillar(BlockState pState, Rotation pRotation) {
        return switch (pRotation) {
            case COUNTERCLOCKWISE_90, CLOCKWISE_90 -> switch (pState.getValue(AXIS)) {
                case X -> pState.setValue(AXIS, Axis.Z);
                case Z -> pState.setValue(AXIS, Axis.X);
                default -> pState;
            };
            default -> pState;
        };
    }

    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.getItemInHand(hand).is(ModItemTags.WRENCHES)) return InteractionResult.PASS;
        boolean floor = isLowestPole(state, level.getBlockState(pos.below()));
        boolean ceiling = canMountCeiling(state, level, pos);
        // On a short post touching both surfaces, click its upper half for the ceiling plate.
        boolean upper = ceiling && (!floor || hit.getLocation().y - pos.getY() >= .5);
        if (!floor && !ceiling) return InteractionResult.PASS;
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            level.setBlockAndUpdate(pos, state.cycle(upper ? CEILING_SUPPORT : BASE_SUPPORT));
            level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.3F, 0.8F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return com.destan.trafficengine.util.PortingInteractions.forItem(use(state, level, pos, player, hand, hit));
    }
    private static boolean canMountCeiling(BlockState state, BlockGetter world, BlockPos pos) {
        return state.getValue(AXIS) == Axis.Y
            && world.getBlockState(pos.above()).isFaceSturdy(world, pos.above(), Direction.DOWN);
    }
    private static boolean isLowestPole(BlockState state, BlockState below) {
        return state.getValue(AXIS) == Axis.Y && !(below.getBlock() instanceof TrafficPoleBaseBlock)
            && !(below.getBlock() instanceof TrafficSignPostBlock && below.getValue(AXIS) == Axis.Y);
    }
    private static boolean needsBottomExtension(BlockState pState, BlockState belowBlock) {
        return pState.getValue(AXIS).test(Direction.UP) && (belowBlock.getBlock() instanceof PedestrianRailingBlock || belowBlock.getBlock() instanceof SlopedPedestrianRailingBlock || belowBlock.hasProperty(BlockStateProperties.LAYERS) || (belowBlock.getBlock() instanceof SlabBlock && belowBlock.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM) || belowBlock.is(ModBlockTags.POST_EXTENSION));
    }

    @Override
    public BlockState updateShape(BlockState pState, Direction pFacing, BlockState pFacingState, LevelAccessor pLevel, BlockPos pCurrentPos, BlockPos pFacingPos) {
        if (pState.getValue(WATERLOGGED)) {
           pLevel.scheduleTick(pCurrentPos, Fluids.WATER, Fluids.WATER.getTickDelay(pLevel));
        }
  
        BlockState belowBlock = pLevel.getBlockState(pCurrentPos.below());

        BlockState updated = pState
            .setValue(PROPERTY_BY_DIRECTION.get(pFacing), this.connectsTo(pLevel, pCurrentPos, pState, pFacingState, pFacingState.isFaceSturdy(pLevel, pFacingPos, pFacing.getOpposite()), pFacing.getOpposite()))
            .setValue(EXTEND_BOTTOM, needsBottomExtension(pState, belowBlock))
            .setValue(BASE_SUPPORT, pState.getValue(BASE_SUPPORT) && isLowestPole(pState, belowBlock))
            .setValue(CEILING_SUPPORT, pState.getValue(CEILING_SUPPORT) && canMountCeiling(pState, pLevel, pCurrentPos));
        return updated.setValue(DIAGONAL,
            updated.getValue(AXIS) == Axis.Y && hasDiagonalAttachment(pLevel, pCurrentPos));
    }

    @Override
    @SuppressWarnings("deprecation")
    public FluidState getFluidState(BlockState pState) {
        return pState.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(pState);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext pContext) {
        FluidState fluidstate = pContext.getLevel().getFluidState(pContext.getClickedPos());
        boolean flag = fluidstate.getType() == Fluids.WATER;

        BlockGetter blockgetter = pContext.getLevel();
        BlockPos blockpos = pContext.getClickedPos();
        BlockPos blockpos1 = blockpos.north();
        BlockPos blockpos2 = blockpos.east();
        BlockPos blockpos3 = blockpos.south();
        BlockPos blockpos4 = blockpos.west();
        BlockPos blockpos5 = blockpos.above();
        BlockPos blockpos6 = blockpos.below();
        BlockState blockstate1 = blockgetter.getBlockState(blockpos1);
        BlockState blockstate2 = blockgetter.getBlockState(blockpos2);
        BlockState blockstate3 = blockgetter.getBlockState(blockpos3);
        BlockState blockstate4 = blockgetter.getBlockState(blockpos4);
        BlockState blockstate5 = blockgetter.getBlockState(blockpos5);
        BlockState blockstate6 = blockgetter.getBlockState(blockpos6);

        BlockState newState = this.defaultBlockState()
            .setValue(WATERLOGGED, flag)
            .setValue(AXIS, pContext.getClickedFace().getAxis());

        BlockState placed = newState
            .setValue(NORTH, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate1, blockstate1.isFaceSturdy(blockgetter, blockpos1, Direction.SOUTH), Direction.SOUTH.getOpposite()))
            .setValue(EAST, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate2, blockstate2.isFaceSturdy(blockgetter, blockpos2, Direction.WEST), Direction.WEST.getOpposite()))
            .setValue(SOUTH, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate3, blockstate3.isFaceSturdy(blockgetter, blockpos3, Direction.NORTH), Direction.NORTH.getOpposite()))
            .setValue(WEST, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate4, blockstate4.isFaceSturdy(blockgetter, blockpos4, Direction.EAST), Direction.EAST.getOpposite()))
            .setValue(UP, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate5, blockstate5.isFaceSturdy(blockgetter, blockpos3, Direction.DOWN), Direction.DOWN))
            .setValue(DOWN, this.connectsTo(pContext.getLevel(), pContext.getClickedPos(), newState, blockstate6, blockstate6.isFaceSturdy(blockgetter, blockpos4, Direction.UP), Direction.UP))
            .setValue(EXTEND_BOTTOM, needsBottomExtension(newState, blockstate6));
        return placed.setValue(DIAGONAL,
            placed.getValue(AXIS) == Axis.Y && hasDiagonalAttachment(pContext.getLevel(), blockpos));
    }

    private static boolean isDiagonalDevice(BlockState state) {
        if (state.getBlock() instanceof TrafficSignBlock && state.hasProperty(TrafficSignBlock.DIAGONAL)) {
            return state.getValue(TrafficSignBlock.DIAGONAL);
        }
        if (state.getBlock() instanceof TrafficLightBlock && state.hasProperty(TrafficLightBlock.DIAGONAL)) {
            return state.getValue(TrafficLightBlock.DIAGONAL);
        }
        return false;
    }

    public static boolean hasDiagonalAttachment(LevelAccessor level, BlockPos origin) {
        for (Direction vertical : new Direction[]{Direction.UP, Direction.DOWN}) {
            BlockPos cursor = origin;
            while (cursor.getY() >= level.getMinBuildHeight() && cursor.getY() < level.getMaxBuildHeight()) {
                for (Direction horizontal : Direction.Plane.HORIZONTAL) {
                    if (isDiagonalDevice(level.getBlockState(cursor.relative(horizontal)))) return true;
                }

                BlockPos next = cursor.relative(vertical);
                BlockState nextState = level.getBlockState(next);
                if (isDiagonalDevice(nextState)) return true;
                if (!(nextState.getBlock() instanceof TrafficSignPostBlock)) break;
                cursor = next;
            }
        }
        return false;
    }

    private boolean isSameBlock(BlockState pState) {
        return pState.is(this);
    }

    public boolean connectsTo(LevelAccessor level, BlockPos pos, BlockState pState, BlockState pTargetState, boolean pIsSideSolid, Direction pDirection) {
        // The warning head owns its short connector inside this cell. Do not add
        // a second half-block arm through it; vertical traffic-post columns stay unchanged.
        if (pState.getValue(AXIS) != Axis.Y && pDirection.getAxis().isVertical()
                && pTargetState.getBlock() instanceof WarningLightBlock && pTargetState.getValue(WarningLightBlock.COMPACT)) return false;
        if (pTargetState.getBlock() instanceof StreetIslandBlock) return pDirection.getAxis().isVertical();
        boolean flag = this.isSameBlock(pTargetState);
        boolean canConnect = false;

        if (pTargetState.getBlock() instanceof ITrafficPostLike postLike) {
            canConnect = postLike.canConnect(pTargetState, pDirection);
        }
        
        return !isExceptionForConnection(pTargetState) && (canConnect || (pState.getValue(AXIS).test(pDirection) && pIsSideSolid)) || flag || (pDirection == Direction.UP && needsBottomExtension(pState, pTargetState));
    }

    @Override
    protected void createBlockStateDefinition(Builder<Block, BlockState> pBuilder) {
        super.createBlockStateDefinition(pBuilder);
        pBuilder.add(WATERLOGGED, AXIS, NORTH, SOUTH, WEST, EAST, UP, DOWN, EXTEND_BOTTOM, DIAGONAL, BASE_SUPPORT, CEILING_SUPPORT);
    }
    
    @Override
    public boolean canAttach(BlockState pState, BlockPos pPos, Direction pDirection) {
        return ((pState.getValue(AXIS) == Axis.Y) && !pState.getValue(EAST) && !pState.getValue(WEST) && !pState.getValue(NORTH) && !pState.getValue(SOUTH)) || pState.getValue(UP);
    }

    @Override
    public boolean canConnect(BlockState pState, Direction pDirection) {
        return true;
    } 
}
