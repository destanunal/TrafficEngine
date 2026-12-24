package com.destan.trafficengine.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Baked model states for the renderer. Door leaves never occupy separate world cells. */
public final class BusShelterDoorLeafBlock extends Block {
    public static final BooleanProperty RIGHT = BooleanProperty.create("right");
    public static final BooleanProperty WIDE = BooleanProperty.create("wide");
    public static final BooleanProperty GLASS = BooleanProperty.create("glass");

    public BusShelterDoorLeafBlock() {
        super(Properties.of().noCollission().noOcclusion().noLootTable());
        registerDefaultState(defaultBlockState().setValue(RIGHT, false).setValue(WIDE, false).setValue(GLASS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RIGHT, WIDE, GLASS);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }
}
