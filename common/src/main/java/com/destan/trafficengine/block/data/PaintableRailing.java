package com.destan.trafficengine.block.data;

import com.destan.trafficengine.block.entity.RailingPaintBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.item.BrushItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public interface PaintableRailing extends IPaintableBlock, EntityBlock {
    static void normalizePaintVariant(Level world, BlockPos pos, BlockState state) {
        if (state.getValue(com.destan.trafficengine.block.PedestrianRailingBlock.GRAY)
                && world.getBlockEntity(pos) instanceof RailingPaintBlockEntity paint
                && paint.hasPaint())
            world.setBlockAndUpdate(pos,state.setValue(com.destan.trafficengine.block.PedestrianRailingBlock.GRAY,false));
    }
    @Override default BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RailingPaintBlockEntity(pos, state);
    }
    @Override default InteractionResult onSetColor(UseOnContext context) {
        Level world = context.getLevel(); Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos();
        if (player == null || !player.mayBuild() || !world.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (!(world.getBlockEntity(pos) instanceof RailingPaintBlockEntity paint)) return InteractionResult.FAIL;
        RailingPaintSection section = player.isShiftKeyDown()
            ? RailingPaintSection.at(world.getBlockState(pos), pos, context.getClickLocation())
            : RailingPaintSection.ALL;
        if (!paint.paint(section, BrushItem.getColor(context.getItemInHand()))) return InteractionResult.SUCCESS;
        world.playSound(null, pos, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_PLACE,
            net.minecraft.sounds.SoundSource.BLOCKS, .8F, 2F);
        return InteractionResult.CONSUME;
    }
    @Override default void onRemoveColor(BlockState state, Level world, BlockPos pos, Player player) {
        if (world.isClientSide || !(player.getMainHandItem().getItem() instanceof BrushItem)) return;
        RailingPaintSection section = RailingPaintSection.ALL;
        if (player.isShiftKeyDown()) {
            var hit = player.pick(player.isCreative() ? 6 : 5, 1, false);
            if (!(hit instanceof net.minecraft.world.phys.BlockHitResult blockHit) || !pos.equals(blockHit.getBlockPos())) return;
            section = RailingPaintSection.at(state, pos, blockHit.getLocation());
        }
        erasePart(world, pos, player, section);
    }

    default void erasePart(Level world, BlockPos pos, Player player, RailingPaintSection section) {
        if (!world.isClientSide && player.getMainHandItem().getItem() instanceof BrushItem && player.mayBuild()
                && world.mayInteract(player, pos)
                && world.getBlockEntity(pos) instanceof RailingPaintBlockEntity paint)
            paint.paint(section, PaintColor.NONE);
    }
}
