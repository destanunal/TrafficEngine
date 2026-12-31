package com.destan.trafficengine.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Round only exposed corners. Each adjacent median opens its shared edge. */
public final class StreetIslandBlock extends Block {
    private static final BooleanProperty STEM = BooleanProperty.create("stem");
    private static final BooleanProperty[] SIDES = { BlockStateProperties.NORTH, BlockStateProperties.EAST,
        BlockStateProperties.SOUTH, BlockStateProperties.WEST };
    private static final VoxelShape[] SHAPES = new VoxelShape[32];

    static {
        for (int mask = 0; mask < SHAPES.length; mask++) {
            VoxelShape shape = box(0, 0, 4, 16, 6, 12);
            for (int z = 0; z < 4; z++) {
                int trim = z == 0 ? 4 : z == 1 ? 2 : 1;
                shape = Shapes.or(shape,
                    box((mask & 9) == 0 ? trim : 0, 0, z, (mask & 3) == 0 ? 16 - trim : 16, 6, z + 1),
                    box((mask & 12) == 0 ? trim : 0, 0, 15 - z, (mask & 6) == 0 ? 16 - trim : 16, 6, 16 - z));
            }
            SHAPES[mask] = ((mask & 16) == 0 ? shape : Shapes.or(shape, box(7, 6, 7, 9, 16, 9))).optimize();
        }
    }

    public StreetIslandBlock() {
        super(Properties.of().mapColor(MapColor.STONE).strength(1.5f).requiresCorrectToolForDrops());
        BlockState state = defaultBlockState();
        for (BooleanProperty side : SIDES) state = state.setValue(side, false);
        registerDefaultState(state.setValue(STEM, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIDES);
        builder.add(STEM);
    }

    private static BooleanProperty side(Direction direction) {
        return SIDES[(direction.get2DDataValue() + 2) & 3];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            state = state.setValue(side(dir), context.getLevel().getBlockState(context.getClickedPos().relative(dir)).is(this));
        }
        return state.setValue(STEM, needsStem(context.getLevel().getBlockState(context.getClickedPos().above())));
    }

    private static boolean needsStem(BlockState above) {
        return above.getBlock() instanceof TrafficSignPostBlock || above.getBlock() instanceof GuardrailBlock
            || SignalLedBlock.isUpright(above) || SignalLedBlock.carriesLamp(above);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos other) {
        if (dir == Direction.UP) return state.setValue(STEM, needsStem(neighbor));
        return dir.getAxis().isVertical() ? state : state.setValue(side(dir), neighbor.is(this));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = state.getValue(STEM) ? 16 : 0;
        for (int i = 0; i < SIDES.length; i++) if (state.getValue(SIDES[i])) mask |= 1 << i;
        return SHAPES[mask];
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState result = state;
        for (Direction dir : Direction.Plane.HORIZONTAL)
            result = result.setValue(side(rotation.rotate(dir)), state.getValue(side(dir)));
        return result;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState result = state;
        for (Direction dir : Direction.Plane.HORIZONTAL)
            result = result.setValue(side(mirror.mirror(dir)), state.getValue(side(dir)));
        return result;
    }
}
