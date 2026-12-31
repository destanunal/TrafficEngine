package com.destan.trafficengine.item;

import com.destan.trafficengine.block.LedPoleNetwork;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class SignalLedBlockItem extends BlockItem {
    public SignalLedBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        if (!super.placeBlock(context, state)) return false;
        LedPoleNetwork.inherit(context);
        return true;
    }
}
