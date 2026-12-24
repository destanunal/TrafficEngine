package com.destan.trafficengine.item;

import com.destan.trafficengine.block.BusShelterBlock.Panel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Fits the bench inside the same cell as the glass, or places it as a freestanding block. */
public final class BusShelterBenchItem extends BlockItem {
    public BusShelterBenchItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction face = context.getClickedFace();
        boolean fromFloor = face == Direction.UP;
        if (fromFloor) pos = pos.above();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof Panel) || (!fromFloor && Panel.placementBenchFacing(state, face) != face)
                || state.getValue(Panel.BELOW)
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
            return super.useOn(context);
        }
        if (state.getValue(Panel.BENCH)) return super.useOn(context);
        var player = context.getPlayer();
        var stack = context.getItemInHand();
        if (player == null || !player.mayBuild() || !level.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, face, stack)) return InteractionResult.FAIL;
        Direction preferred = fromFloor ? context.getHorizontalDirection().getOpposite() : face;
        var seated = Panel.withBench(state, level, pos, preferred);
        if (!level.isUnobstructed(seated, pos, CollisionContext.empty())
                || !level.setBlockAndUpdate(pos, seated)) return InteractionResult.FAIL;
        level.playSound(player, pos, SoundType.WOOD.getPlaceSound(), SoundSource.BLOCKS, .8F, 1);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        if (!player.isCreative()) stack.shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
