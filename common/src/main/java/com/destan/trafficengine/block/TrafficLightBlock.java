package com.destan.trafficengine.block;

import com.destan.trafficengine.block.data.SignalLayout;
import java.util.Collection;

import com.destan.trafficengine.block.data.compat.TrafficLightDirection;
import com.destan.trafficengine.block.data.compat.TrafficLightMode;
import com.destan.trafficengine.block.data.compat.TrafficLightVariant;
import com.destan.trafficengine.block.data.ColorableBlock;
import com.destan.trafficengine.block.data.DiagonalVoxelShapes;
import com.destan.trafficengine.block.data.ITrafficPostLike;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightModel;
import com.destan.trafficengine.block.data.TrafficLightTrigger;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.client.ClientWrapper;
import com.destan.trafficengine.item.BrushItem;
import com.destan.trafficengine.registry.ModBlockEntities;
import com.destan.trafficengine.registry.ModItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TrafficLightBlock extends ColorableBlock implements SimpleWaterloggedBlock, ITrafficPostLike {

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty DIAGONAL = BooleanProperty.create("diagonal");
    public static final EnumProperty<SignalLayout> LAYOUT = EnumProperty.create("layout", SignalLayout.class);
    public static final EnumProperty<TrafficLightModel> MODEL = EnumProperty.create("model", TrafficLightModel.class);

    @Deprecated public static final EnumProperty<TrafficLightVariant> VARIANT = EnumProperty.create("variant", TrafficLightVariant.class);
    @Deprecated public static final EnumProperty<TrafficLightDirection> DIRECTION = EnumProperty.create("direction", TrafficLightDirection.class);
    @Deprecated public static final EnumProperty<TrafficLightMode> MODE = EnumProperty.create("mode", TrafficLightMode.class);

    public static final VoxelShape SHAPE_COMMON = Block.box(7, 0, 7, 9, 16, 9);

    private static final VoxelShape[][] SHELLS = new VoxelShape[TrafficLightModel.values().length][8];
    static {
        for (TrafficLightModel model : TrafficLightModel.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                int index = facing.get2DDataValue();
                VoxelShape body = SignalLayout.housing(facing, 8, SignalLayout.SHELL_HALF,
                        model.getHitboxBottom(), model.getHitboxTop());
                VoxelShape[] row = SHELLS[model.ordinal()];
                row[index] = Shapes.or(SHAPE_COMMON, body).optimize();
                row[index + 4] = Shapes.or(SHAPE_COMMON, DiagonalVoxelShapes.rotateClockwise45(body)).optimize();
            }
        }
    }

    private static final SoundType LAMP_SOUNDS = new SoundType(SoundType.ANVIL.getVolume(), SoundType.ANVIL.getPitch(),
        SoundType.ANVIL.getBreakSound(), SoundType.ANVIL.getStepSound(), SoundType.COPPER.getPlaceSound(),
        SoundType.ANVIL.getHitSound(), SoundType.ANVIL.getFallSound());

    public TrafficLightBlock() {
        super(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL)
            .strength(5f)
            .requiresCorrectToolForDrops()
            .sound(LAMP_SOUNDS)
        );
        BlockState state = stateDefinition.any().setValue(WATERLOGGED, false).setValue(FACING, Direction.NORTH)
            .setValue(MODEL, TrafficLightModel.THREE_LIGHTS);
        if (state.hasProperty(DIAGONAL)) state = state.setValue(DIAGONAL, false);
        registerDefaultState(state.hasProperty(LAYOUT) ? state.setValue(LAYOUT, SignalLayout.STANDARD) : state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState pState, BlockGetter pLevel, BlockPos pPos) {
        return SHAPE_COMMON;
    }

    protected static VoxelShape getCachedShape(TrafficLightModel model,Direction direction,boolean diagonal) {
        return SHELLS[model.ordinal()][direction.get2DDataValue() + (diagonal ? 4 : 0)];
    }

    @Override
    public VoxelShape getShape(BlockState pState, BlockGetter pLevel, BlockPos pPos, CollisionContext pContext) {
        TrafficLightModel model = pState.getValue(MODEL);
        Direction facing = pState.getValue(FACING);
        SignalLayout layout = SignalLayout.of(pState);
        if (layout != SignalLayout.STANDARD) {
            return layout.shape(facing, pState.getValue(DIAGONAL));
        }
        return getCachedShape(model, facing, pState.getValue(DIAGONAL));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState updateShape(BlockState pState, Direction pFacing, BlockState pFacingState, LevelAccessor pLevel, BlockPos pCurrentPos, BlockPos pFacingPos) {
        if (pState.getValue(WATERLOGGED)) {
           pLevel.scheduleTick(pCurrentPos, Fluids.WATER, Fluids.WATER.getTickDelay(pLevel));
        }
  
        if (pFacing.getAxis().isVertical() && pLevel.isClientSide()) {
            // A footing or second LED on the far side of a lamp can also change the strip length.
            BlockPos pole = SignalLedBlock.isUpright(pState) ? pCurrentPos
                : SignalLedBlock.carriesLamp(pState) ? pCurrentPos.relative(pFacing.getOpposite()) : null;
            if (pole != null && (pole == pCurrentPos || SignalLedBlock.isUpright(pLevel.getBlockState(pole)))
                    && pLevel.getBlockEntity(pole) instanceof TrafficLightBlockEntity light) light.invalidateStrip();
        }
        return super.updateShape(pState, pFacing, pFacingState, pLevel, pCurrentPos, pFacingPos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public FluidState getFluidState(BlockState pState) {
        return pState.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(pState);
    }

    @Override
    public BlockState rotate(BlockState pState, Rotation pRotation) {
        return pState.setValue(FACING, pRotation.rotate(pState.getValue(FACING)));
    }    

    @Override
    public BlockState mirror(BlockState pState, Mirror pMirror) {
        BlockState mirrored = pState.rotate(pMirror.getRotation(pState.getValue(FACING)));
        if (pMirror == Mirror.NONE || !pState.hasProperty(LAYOUT)) return mirrored;
        if (pState.getValue(DIAGONAL)) mirrored = mirrored.rotate(Rotation.COUNTERCLOCKWISE_90);
        return switch (pState.getValue(LAYOUT)) {
            case LEFT -> mirrored.setValue(LAYOUT, SignalLayout.RIGHT);
            case RIGHT -> mirrored.setValue(LAYOUT, SignalLayout.LEFT);
            default -> mirrored;
        };
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext pContext) {
        FluidState fluidstate = pContext.getLevel().getFluidState(pContext.getClickedPos());
        boolean flag = fluidstate.getType() == Fluids.WATER;

        float rotation = pContext.getPlayer() == null
            ? pContext.getHorizontalDirection().toYRot()
            : pContext.getPlayer().getYRot();
        int sector = getPlacementSector(rotation);

        return this.defaultBlockState()
            .setValue(WATERLOGGED, flag)
            .setValue(FACING, getEightWayFacing(sector))
            .setValue(DIAGONAL, (sector & 1) == 1);
    }

    private static int getPlacementSector(float rotation) {
        return Math.floorMod((int)Math.floor((rotation + 22.5f) / 45.0f), 8);
    }

    private static Direction getEightWayFacing(int sector) {
        return switch (sector) {
            case 0, 1 -> Direction.NORTH;
            case 2, 3 -> Direction.EAST;
            case 4, 5 -> Direction.SOUTH;
            default -> Direction.WEST;
        };
    }

    @Override
    protected void createBlockStateDefinition(Builder<Block, BlockState> pBuilder) {
        super.createBlockStateDefinition(pBuilder);
        pBuilder.add(WATERLOGGED, FACING, MODEL);
        if (!(this instanceof SignalLedBlock)) pBuilder.add(DIAGONAL);
        if (getClass() == TrafficLightBlock.class) pBuilder.add(LAYOUT);
    }

    public boolean isPathfindable(BlockState pState, PathComputationType pType) {
        return false;
    }   
    
    
    public InteractionResult use(BlockState pState, Level pLevel, BlockPos pPos, Player pPlayer, InteractionHand pHand, BlockHitResult pHit) {
        
        ItemStack stack = pPlayer.getInventory().getSelected();
        Item item = stack.getItem();

        if (item instanceof BrushItem) {
            return InteractionResult.FAIL;
        }

        if (pLevel.isClientSide && stack.is(ModItemTags.WRENCHES)) {
            if (!pPlayer.isShiftKeyDown())
                ClientWrapper.showTrafficLightConfigScreen(pLevel, pPos);
                
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
        
    }

    public void neighborChanged(BlockState pState, Level pLevel, BlockPos pPos, Block pBlock, BlockPos pFromPos, boolean pIsMoving) {
        if (pLevel.getBlockEntity(pPos) instanceof TrafficLightBlockEntity blockEntity) {
            if (pLevel.hasNeighborSignal(pPos)) {
                if (blockEntity.getSchedule().getTrigger() == TrafficLightTrigger.REDSTONE && !blockEntity.isPowered()) {
                    blockEntity.setPowered(true);
                    blockEntity.startSchedule(true);
                }
            } else {
                blockEntity.setPowered(false);
                if (blockEntity.getSchedule().getTrigger() == TrafficLightTrigger.REDSTONE) {
                    blockEntity.stopSchedule();
                }
            }                    
        }
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState pState) {
        return true;
    }
    
    private static int calcStateFlag(Collection<TrafficLightColor> colors ) {
        int flag = 0;
        
        if (colors.contains(TrafficLightColor.GREEN) || colors.contains(TrafficLightColor.F1_F2_F3_F5)) {
            flag |= 1;
        }
        if (colors.contains(TrafficLightColor.YELLOW) || colors.contains(TrafficLightColor.F4)) {
            flag |= 2;
        }
        if (colors.contains(TrafficLightColor.RED) || colors.contains(TrafficLightColor.F0)) {
            flag |= 4;
        }
        
        return flag;
    }

    @Override
    public int getAnalogOutputSignal(BlockState pState, Level pLevel, BlockPos pPos) {
        if (!(pLevel.getBlockEntity(pPos) instanceof TrafficLightBlockEntity be)) {
            return 0;
        }
        int flag = calcStateFlag(be.getEnabledColors()) * 2;
        return flag;
    }

    /* BLOCK ENTITY */
    @Override
    public RenderShape getRenderShape(BlockState pState) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pPos, BlockState pState) {
        return new TrafficLightBlockEntity(pPos, pState);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level pLevel, BlockState pState, BlockEntityType<T> pBlockEntityType) {
        return createTickerHelper(pBlockEntityType, ModBlockEntities.TRAFFIC_LIGHT_BLOCK_ENTITY.get(), TrafficLightBlockEntity::tick);
    }

    @Override
    public boolean canAttach(BlockState pState, BlockPos pPos, Direction pDirection) {
        return pState.getValue(DIAGONAL) || pDirection != pState.getValue(FACING);
    }
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return com.destan.trafficengine.util.PortingInteractions.forItem(use(state, level, pos, player, hand, hit));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return use(state, level, pos, player, InteractionHand.MAIN_HAND, hit);
    }

}
