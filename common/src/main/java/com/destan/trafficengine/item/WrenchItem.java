package com.destan.trafficengine.item;

import com.destan.trafficengine.block.BusShelterBlock.Panel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;

public class WrenchItem extends Item {

    public WrenchItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof Panel panel) || state.getValue(Panel.TURN) == Panel.Turn.STRAIGHT)
            return InteractionResult.PASS;
        var hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos, false);
        if (Panel.benchOutline(state, pos, hit) == null) return InteractionResult.PASS;
        return panel.use(state, level, pos, player, context.getHand(), hit);
    }
}
