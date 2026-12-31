package com.destan.trafficengine.block;

import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.client.ClientWrapper;
import com.destan.trafficengine.registry.ModBlockEntities;
import com.destan.trafficengine.registry.ModItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;

/** All arm cells share a single signal at the mounting point. */
public final class LedCurvedPoleBlock extends CurvedTrafficPoleBlock implements EntityBlock {
    public LedCurvedPoleBlock(boolean twin) {
        super(twin);
        registerDefaultState(defaultBlockState().setValue(SignalLedBlock.LOCAL_SCHEDULE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SignalLedBlock.LOCAL_SCHEDULE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == 0 ? new TrafficLightBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(PART) != 0 || !state.getValue(SignalLedBlock.LOCAL_SCHEDULE)
                || type != ModBlockEntities.TRAFFIC_LIGHT_BLOCK_ENTITY.get()) return null;
        return (world, pos, current, entity) -> TrafficLightBlockEntity.tick(world, pos, current, (TrafficLightBlockEntity) entity);
    }

    @Override protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.isShiftKeyDown() && player.getItemInHand(hand).is(ModItemTags.WRENCHES)) {
            if (level.isClientSide) ClientWrapper.showTrafficLightConfigScreen(level, masterPos(pos, state));
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
}
